package com.beixiaoguo.tv.v2

import android.view.TextureView
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beixiaoguo.domain.v2.CatalogPageV2
import com.beixiaoguo.domain.v2.CoreCatalogV2
import com.beixiaoguo.domain.v2.DanmakuMessageV2
import com.beixiaoguo.domain.v2.DanmakuPayloadParserV2
import com.beixiaoguo.domain.v2.EpisodeV2
import com.beixiaoguo.domain.v2.LibraryRecord
import com.beixiaoguo.domain.v2.LibraryStoreV2
import com.beixiaoguo.domain.v2.WorkCardV2
import com.beixiaoguo.domain.v2.withPlaybackProgress
import com.beixiaoguo.domain.v2.WorkDetailV2
import com.beixiaoguo.ffi.v2.CoreV2Gateway
import com.beixiaoguo.player.v2.DualPlayerPool
import com.beixiaoguo.player.v2.Media3CodecCapabilitiesV2
import com.beixiaoguo.player.v2.PlaybackOrchestrator
import com.beixiaoguo.player.v2.PlaybackPosition
import com.beixiaoguo.player.v2.PlaybackStatus
import com.beixiaoguo.player.v2.PreparedMediaStream
import com.beixiaoguo.player.v2.SeamlessEpisodeQueueController
import com.beixiaoguo.player.v2.HandoffPlayReplyV2
import com.beixiaoguo.player.v2.HandoffPlayRequestV2
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class TvUiState(
    val cards: List<WorkCardV2> = emptyList(),
    val selectedCard: WorkCardV2? = null,
    val detail: WorkDetailV2? = null,
    val selectedEpisodeIndex: Int = -1,
    val loading: Boolean = true,
    val playing: Boolean = false,
    val autoPlayNext: Boolean = true,
    val hasMore: Boolean = false,
    val speed: Float = 1f,
    val query: String = "",
    val searchResults: List<WorkCardV2> = emptyList(),
    val searchLoading: Boolean = false,
    val searchHasMore: Boolean = false,
    val searchError: String = "",
    val searchSubmittedQuery: String = "",
    val searchSuggestions: List<String> = emptyList(),
    val hotSearchTerms: List<String> = emptyList(),
    val searchHistory: List<String> = emptyList(),
    val error: String = "",
    val playbackError: String = "",
    val playbackNotice: String = "",
    val danmaku: List<DanmakuMessageV2> = emptyList(),
    val favoriteKeys: Set<String> = emptySet(),
    val followingKeys: Set<String> = emptySet(),
    val continueWatchingCards: List<WorkCardV2> = emptyList(),
    val favoriteCards: List<WorkCardV2> = emptyList(),
    val followingCards: List<WorkCardV2> = emptyList(),
    val rankCards: List<WorkCardV2> = emptyList(),
    val newReleaseCards: List<WorkCardV2> = emptyList(),
    val danmakuEnabled: Boolean = true,
    val availableVariants: List<String> = emptyList(),
    val selectedVariantLabel: String = "",
)

class TvViewModel(
    private val catalog: CoreCatalogV2,
    private val gateway: CoreV2Gateway,
    private val playback: PlaybackOrchestrator,
    private val pool: DualPlayerPool,
    private val libraryStore: LibraryStoreV2,
    private val awaitLibraryReady: suspend () -> Unit,
) : ViewModel() {
    private val mutableState = MutableStateFlow(TvUiState())
    val state: StateFlow<TvUiState> = mutableState.asStateFlow()
    val position: StateFlow<PlaybackPosition> = playback.position
    val playerSnapshot = pool.snapshot
    private var currentMedia: PreparedMediaStream? = null
    private var currentMediaWorkCard: WorkCardV2? = null
    private var currentPlayerKey = ""
    private var autoNextHandledKey = ""
    private var fallbackAttemptedStreamId: String? = null
    private var fallbackInProgressStreamId: String? = null
    private var queryCursor = ""
    private var searchCursor = ""
    private var refreshJob: Job? = null
    private var refreshGeneration: Long = 0L
    private var searchSuggestionJob: Job? = null
    private var searchJob: Job? = null
    private var searchGeneration: Long = 0L
    private var detailJob: kotlinx.coroutines.Job? = null
    private var mediaChangeJob: Job? = null
    private var playGeneration: Long = 0L
    private var activeTextureView: TextureView? = null
    @Volatile private var appInBackground = false
    private var secondaryShelvesReloadJob: Job? = null
    private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val seamlessQueueHolder = lazy(LazyThreadSafetyMode.NONE) {
        SeamlessEpisodeQueueController(
            scope = viewModelScope,
            orchestrator = playback,
            pool = pool,
            keyPrefix = "tv:",
            preferredQualityProvider = {
                libraryStore.playbackSettings.value.preferredVariantLabel
            },
            onAutoAdvanced = ::onQueuedEpisodeAdvanced,
            crossSeasonEnabledProvider = { pool.playbackLabStore.activeConfig.queueCrossSeason },
            nextSeasonEpisodeProvider = ::resolveNextSeasonFirstEpisode,
        )
    }
    private val seamlessQueue by seamlessQueueHolder

    private val playerListener = object : androidx.media3.common.Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                val snapshot = mutableState.value
                val card = snapshot.selectedCard ?: return
                val detail = snapshot.detail ?: return
                val episode = detail.episodes.getOrNull(snapshot.selectedEpisodeIndex) ?: return
                val handled = card.hardKey + "#" + episode.id
                if (playbackState != androidx.media3.common.Player.STATE_ENDED) {
                    if (autoNextHandledKey == handled) autoNextHandledKey = ""
                    return
                }
                if (!snapshot.autoPlayNext || autoNextHandledKey == handled) return
                if (appInBackground || !pool.activeSlot.player.playWhenReady) return
                if (seamlessQueueHolder.isInitialized() && seamlessQueue.hasPendingRelayFor(currentPlayerKey)) return
                autoNextHandledKey = handled
                val expectedGeneration = playGeneration
                viewModelScope.launch {
                    val nextIndex = ((snapshot.selectedEpisodeIndex + 1) until detail.episodes.size)
                        .firstOrNull { detail.episodes[it].playable }
                    if (nextIndex != null) {
                        playEpisode(nextIndex)
                    } else {
                        val seasons = try {
                            catalog.getSeriesSeasons(card.id)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            emptyList()
                        }
                        if (playGeneration != expectedGeneration) return@launch
                        val currentSeasonIndex = seasons.indexOfFirst { it.seriesId == card.id }
                        val nextSeason = if (currentSeasonIndex >= 0) seasons.getOrNull(currentSeasonIndex + 1) else null
                        if (nextSeason != null) {
                            selectWork(
                                WorkCardV2(
                                    id = nextSeason.seriesId,
                                    title = nextSeason.title,
                                    coverUrl = nextSeason.coverUrl,
                                    episodeCount = nextSeason.episodeCount,
                                    sourceId = card.sourceId,
                                ),
                                autoplay = true,
                            )
                        } else {
                            mutableState.value = mutableState.value.copy(playing = false, playbackNotice = "本剧已播放完毕。")
                        }
                    }
                }
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                mutableState.value = mutableState.value.copy(playing = isPlaying)
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                if (error.errorCode in 4000..4999) tryAvcFallback()
            }
    }

    init {
        refresh()
        pool.activeSlot.player.addListener(playerListener)
        viewModelScope.launch {
            awaitLibraryReady()
            libraryStore.records.collect { records ->
                val rows = records.values.sortedByDescending { it.updatedAtMs }
                val favoriteRows = rows.filter { it.isFavorite }
                val followingRows = rows.filter { it.isFollowing }
                val continueRows = rows.filter { it.lastEpisodeId.isNotBlank() || it.positionMs > 0L }
                mutableState.value = mutableState.value.copy(
                    favoriteKeys = favoriteRows.mapTo(LinkedHashSet()) { it.workId },
                    followingKeys = followingRows.mapTo(LinkedHashSet()) { it.workId },
                    continueWatchingCards = continueRows.map(::cardFromLibraryRecordV2),
                    favoriteCards = favoriteRows.map(::cardFromLibraryRecordV2),
                    followingCards = followingRows.map(::cardFromLibraryRecordV2),
                )
            }
        }
        viewModelScope.launch {
            awaitLibraryReady()
            libraryStore.searchHistory.collect { history ->
                mutableState.value = mutableState.value.copy(searchHistory = history)
            }
        }
        viewModelScope.launch {
            awaitLibraryReady()
            libraryStore.playbackSettings.collect { settings ->
                val previous = mutableState.value
                pool.setSpeed(settings.speed)
                mutableState.value = previous.copy(
                    speed = settings.speed.coerceIn(0.5f, 5.0f),
                    autoPlayNext = settings.autoplay,
                    danmakuEnabled = settings.danmakuEnabled,
                )
                if (previous.autoPlayNext && !settings.autoplay && seamlessQueueHolder.isInitialized()) {
                    seamlessQueue.cancelPendingQueue()
                } else if (!previous.autoPlayNext && settings.autoplay) {
                    restartQueueTrackingIfPossible()
                }
            }
        }
        reloadSecondaryShelvesIfEmpty()
        viewModelScope.launch {
            awaitLibraryReady()
            while (isActive) {
                delay(5_000L)
                persistCurrentProgress()
            }
        }
        viewModelScope.launch {
            while (isActive) {
                delay(250L)
                val slot = pool.activeSlot
                if (slot.boundKey.isNotBlank() && slot.player.isPlaying) {
                    playback.publishPosition(
                        PlaybackPosition(
                            episodeId = currentMedia?.episodeId.orEmpty(),
                            positionMs = slot.player.currentPosition.coerceAtLeast(0L),
                            bufferedPositionMs = slot.player.bufferedPosition.coerceAtLeast(0L),
                            durationMs = slot.player.duration.takeIf { it > 0L } ?: 0L,
                        )
                    )
                }
            }
        }
    }

    fun refresh() {
        refreshJob?.cancel()
        val generation = ++refreshGeneration
        val requestedQuery = mutableState.value.query.trim()
        if (requestedQuery.isEmpty()) queryCursor = ""
        refreshJob = viewModelScope.launch {
            mutableState.value = mutableState.value.copy(loading = true, error = "")
            try {
                awaitLibraryReady()
                val page = catalog.discoverPage("推荐")
                if (generation != refreshGeneration) return@launch
                if (mutableState.value.query.trim() != requestedQuery) {
                    mutableState.value = mutableState.value.copy(loading = false)
                    return@launch
                }
                applyPage(page, append = false)
                reloadSecondaryShelvesIfEmpty()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (generation == refreshGeneration) {
                    mutableState.value = mutableState.value.copy(
                        loading = false,
                        error = if (mutableState.value.query.trim() == requestedQuery)
                            "推荐加载失败（" + error.javaClass.simpleName + "）"
                        else mutableState.value.error,
                    )
                }
            }
        }
    }

    private fun reloadSecondaryShelvesIfEmpty() {
        if (mutableState.value.rankCards.isNotEmpty() && mutableState.value.newReleaseCards.isNotEmpty()) return
        if (secondaryShelvesReloadJob?.isActive == true) return
        secondaryShelvesReloadJob = viewModelScope.launch {
            awaitLibraryReady()
            val ignored = libraryStore.notInterestedWorkIds.value
            val current = mutableState.value
            val ranking = current.rankCards.ifEmpty {
                runCatching { catalog.shortRankPage("all", "").items }.getOrDefault(emptyList())
                    .filterNot { it.hardKey in ignored }
            }
            val today = SimpleDateFormat("yyyyMMdd", Locale.ROOT).format(Date())
            val releases = current.newReleaseCards.ifEmpty {
                runCatching { catalog.newReleasePage(today).items }.getOrDefault(emptyList())
                    .filterNot { it.hardKey in ignored }
            }
            // Re-filter at commit time too, so a simultaneous "not interested" action cannot be
            // undone by a slower refresh response.
            val latestIgnored = libraryStore.notInterestedWorkIds.value
            val latestState = mutableState.value
            mutableState.value = latestState.copy(
                rankCards = latestState.rankCards.ifEmpty { ranking }.filterNot { it.hardKey in latestIgnored },
                newReleaseCards = latestState.newReleaseCards.ifEmpty { releases }.filterNot { it.hardKey in latestIgnored },
            )
        }
    }

    suspend fun exportLocalLibraryBackup(): String {
        awaitLibraryReady()
        return libraryStore.exportBackupJson()
    }

    suspend fun importLocalLibraryBackup(raw: String) {
        awaitLibraryReady()
        libraryStore.importBackupJson(raw)
    }

    fun setQuery(query: String) {
        val normalized = query.take(128)
        if (mutableState.value.query == normalized) return
        mutableState.value = mutableState.value.copy(query = normalized)
    }

    fun loadSearchSuggestions(prefix: String) {
        searchSuggestionJob?.cancel()
        val normalized = prefix.trim().take(128)
        if (normalized.isNotEmpty() && normalized == mutableState.value.searchSubmittedQuery) {
            if (mutableState.value.searchSuggestions.isNotEmpty()) {
                mutableState.value = mutableState.value.copy(searchSuggestions = emptyList())
            }
            return
        }
        searchSuggestionJob = viewModelScope.launch {
            if (normalized.isNotBlank()) delay(180L)
            val raw = try {
                if (normalized.isBlank()) catalog.hotSearchJson() else catalog.searchSuggestionsJson(normalized)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                ""
            }
            val terms = com.beixiaoguo.domain.v2.CatalogPayloadParserV2.parseHotTerms(
                raw,
                preferred = if (normalized.isBlank()) null else "suggestions",
            )
            if (normalized.isBlank()) {
                if (mutableState.value.query.trim().isEmpty()) {
                    mutableState.value = mutableState.value.copy(hotSearchTerms = terms, searchSuggestions = emptyList())
                }
            } else if (mutableState.value.query.trim() == normalized &&
                mutableState.value.searchSubmittedQuery != normalized
            ) {
                mutableState.value = mutableState.value.copy(searchSuggestions = terms)
            }
        }
    }

    fun clearSearchHistory() {
        viewModelScope.launch {
            runCatching {
                awaitLibraryReady()
                libraryStore.clearSearchHistory()
            }
        }
    }

    fun search() {
        val query = mutableState.value.query.trim()
        searchSuggestionJob?.cancel()
        searchJob?.cancel()
        val generation = ++searchGeneration
        if (query.isEmpty()) {
            mutableState.value = mutableState.value.copy(
                searchResults = emptyList(),
                searchLoading = false,
                searchHasMore = false,
                searchError = "",
                searchSubmittedQuery = "",
                searchSuggestions = emptyList(),
            )
            searchCursor = ""
            return
        }
        mutableState.value = mutableState.value.copy(
            searchLoading = true,
            searchHasMore = false,
            searchResults = emptyList(),
            searchError = "",
            searchSubmittedQuery = query,
            searchSuggestions = emptyList(),
        )
        searchCursor = ""
        searchJob = viewModelScope.launch {
            try {
                awaitLibraryReady()
                libraryStore.addSearchHistory(query)
                val page = catalog.searchPage(query)
                if (generation != searchGeneration) return@launch
                searchCursor = page.cursor
                mutableState.value = mutableState.value.copy(
                    searchResults = page.items.filterNot { it.hardKey in libraryStore.notInterestedWorkIds.value },
                    searchLoading = false,
                    searchHasMore = page.hasMore && page.cursor.isNotBlank(),
                    searchError = "",
                    searchSubmittedQuery = query,
                    searchSuggestions = emptyList(),
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (generation == searchGeneration) {
                    searchCursor = ""
                    mutableState.value = mutableState.value.copy(
                        searchLoading = false, searchHasMore = false,
                        searchError = "搜索失败（" + error.javaClass.simpleName + "）",
                    )
                }
            }
        }
    }

    fun loadMoreSearch() {
        val snapshot = mutableState.value
        val query = snapshot.searchSubmittedQuery
        val cursor = searchCursor
        if (snapshot.searchLoading || !snapshot.searchHasMore || query.isBlank() || cursor.isBlank()) return
        val generation = searchGeneration
        searchJob = viewModelScope.launch {
            mutableState.value = mutableState.value.copy(searchLoading = true, searchError = "")
            try {
                val page = catalog.searchPage(query, cursor)
                if (generation != searchGeneration || mutableState.value.searchSubmittedQuery != query) return@launch
                val current = mutableState.value
                val ignored = libraryStore.notInterestedWorkIds.value
                val known = current.searchResults.map { it.hardKey }.toMutableSet()
                val appended = page.items.filterNot { it.hardKey in ignored }.filter { known.add(it.hardKey) }
                val nextCursor = page.cursor.takeIf { it.isNotBlank() && it != cursor }.orEmpty()
                searchCursor = nextCursor
                mutableState.value = current.copy(
                    searchResults = current.searchResults + appended,
                    searchLoading = false,
                    searchHasMore = page.hasMore && nextCursor.isNotBlank() && appended.isNotEmpty(),
                    searchError = "",
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (generation == searchGeneration && mutableState.value.searchSubmittedQuery == query) {
                    mutableState.value = mutableState.value.copy(
                        searchLoading = false,
                        searchError = "继续加载失败（" + error.javaClass.simpleName + "）",
                    )
                }
            }
        }
    }

    fun loadMore() {
        val snapshot = mutableState.value
        val cursor = queryCursor
        if (snapshot.loading || !snapshot.hasMore || cursor.isBlank()) return
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(loading = true)
            try {
                val page = if (snapshot.query.isBlank()) catalog.discoverPage("推荐", cursor)
                    else catalog.searchPage(snapshot.query, cursor)
                applyPage(page, append = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableState.value = mutableState.value.copy(loading = false, error = "继续加载失败（" + error.javaClass.simpleName + "）")
            }
        }
    }

    private fun applyPage(page: CatalogPageV2, append: Boolean) {
        val old = mutableState.value
        val ignored = libraryStore.notInterestedWorkIds.value
        val visibleItems = page.items.filterNot { it.hardKey in ignored }
        val cards = if (!append) visibleItems else {
            val known = old.cards.mapTo(HashSet()) { it.hardKey }
            old.cards + visibleItems.filter { known.add(it.hardKey) }
        }
        val keepSelection = append ||
            old.playing ||
            currentPlayerKey.isNotBlank() ||
            detailJob?.isActive == true ||
            mediaChangeJob?.isActive == true ||
            (old.selectedCard != null && (old.detail != null || old.selectedEpisodeIndex >= 0))
        queryCursor = page.cursor.takeIf { it.isNotBlank() && it != queryCursor }.orEmpty()
        mutableState.value = old.copy(
            cards = cards,
            loading = false,
            error = "",
            selectedCard = if (keepSelection) old.selectedCard else null,
            detail = if (keepSelection) old.detail else null,
            selectedEpisodeIndex = if (keepSelection) old.selectedEpisodeIndex else -1,
            hasMore = page.hasMore && queryCursor.isNotBlank(),
        )
    }

    fun selectWork(card: WorkCardV2, autoplay: Boolean = false) {
        if (seamlessQueueHolder.isInitialized()) seamlessQueue.cancelPendingQueue()
        detailJob?.cancel()
        if (autoplay) {
            mediaChangeJob?.cancel()
            playGeneration += 1L
        }
        mutableState.value = mutableState.value.copy(
            selectedCard = card,
            detail = null,
            selectedEpisodeIndex = -1,
            error = "",
            playbackError = if (autoplay) "" else mutableState.value.playbackError,
            playbackNotice = "",
        )
        detailJob = viewModelScope.launch {
            try {
                awaitLibraryReady()
                val detail = catalog.getSeriesDetailModel(card)
                if (mutableState.value.selectedCard?.hardKey == card.hardKey) {
                    mutableState.value = mutableState.value.copy(detail = detail, error = "")
                    if (autoplay) playFirstEpisode()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val message = "详情加载失败（" + error.javaClass.simpleName + "）"
                if (mutableState.value.selectedCard?.hardKey == card.hardKey) {
                    mutableState.value = mutableState.value.copy(
                        error = message,
                        playbackError = if (autoplay) message else mutableState.value.playbackError,
                    )
                }
            }
        }
    }

    fun playFirstEpisode() {
        val detail = mutableState.value.detail ?: return
        val saved = libraryStore.records.value[detail.card.hardKey]
        val savedIndex = detail.episodes.indexOfFirst { it.playable && it.id == saved?.lastEpisodeId }
        val index = savedIndex.takeIf { it >= 0 } ?: detail.episodes.indexOfFirst { it.playable }
        if (index < 0) {
            val error = "该短剧暂时没有可播放分集。"
            mutableState.value = mutableState.value.copy(playing = false, playbackError = error)
            playback.updateUiState { it.copy(status = PlaybackStatus.FAILED, isPlaying = false, errorMessage = error) }
            return
        }
        val episode = detail.episodes[index]
        val position = saved?.positionMs ?: 0L
        val resume = if (
            saved?.lastEpisodeId == episode.id && position > 5_000L &&
            (episode.durationMs <= 0L || position < episode.durationMs - 10_000L)
        ) (position - 3_000L).coerceAtLeast(0L) else 0L
        playEpisode(index, resume)
    }

    fun playEpisode(index: Int, resumePositionMs: Long = 0L) {
        seamlessQueue.cancelPendingQueue()
        mediaChangeJob?.cancel()
        val token = ++playGeneration
        val snapshot = mutableState.value
        val detail = snapshot.detail ?: return
        val episode = detail.episodes.getOrNull(index) ?: return
        if (!episode.playable) return
        mediaChangeJob = viewModelScope.launch {
            var resolved: PreparedMediaStream? = null
            val previousMedia = currentMedia
            try {
                mutableState.value = mutableState.value.copy(
                    selectedEpisodeIndex = index,
                    playbackError = "",
                    playbackNotice = "",
                    danmaku = emptyList(),
                )
                val intendedPositionMs = resumePositionMs.coerceAtLeast(0L)
                playback.publishPosition(
                    PlaybackPosition(
                        episodeId = episode.id,
                        positionMs = intendedPositionMs,
                        bufferedPositionMs = intendedPositionMs,
                        durationMs = episode.durationMs.coerceAtLeast(0L),
                    )
                )
                val preferred = libraryStore.playbackSettings.value.preferredVariantLabel.trim()
                val requestedQuality = preferred.substringBefore(" · ").trim()
                val media = playback.prepareEpisodePreferred(
                    episodeId = episode.id,
                    preferredQuality = requestedQuality,
                    updateForegroundState = false,
                )
                resolved = media
                if (token != playGeneration) {
                    runCatching { playback.releaseMediaStream(media.streamId) }
                    return@launch
                }
                val workCard = snapshot.selectedCard ?: detail.card
                val cardKey = workCard.hardKey
                media.setCacheScope(cardKey, episode.index)
                val key = "tv:" + cardKey + "#" + episode.id
                val oldKey = currentPlayerKey
                if (oldKey.isNotBlank()) pool.stopActiveIfBound(oldKey)
                currentMedia = media
                currentMediaWorkCard = workCard
                currentPlayerKey = key
                autoNextHandledKey = ""
                fallbackAttemptedStreamId = null
                // A request still resolving when the TV app is backgrounded must not start audio.
                val autoPlay = !appInBackground
                mutableState.value = mutableState.value.copy(
                    playing = autoPlay,
                    availableVariants = media.variants.map { it.label },
                    selectedVariantLabel = media.variantLabel,
                )
                activeTextureView?.let { pool.bindTextureForKey(key, it) }
                pool.startActive(key, media, mutableState.value.speed, resumePositionMs, autoPlay = autoPlay)
                activeTextureView?.let { pool.bindTextureForKey(key, it) }
                val activePlayer = pool.activeSlot.player
                playback.publishPosition(
                    PlaybackPosition(
                        episodeId = episode.id,
                        positionMs = resumePositionMs.coerceAtLeast(0L),
                        bufferedPositionMs = activePlayer.bufferedPosition.coerceAtLeast(0L),
                        durationMs = activePlayer.duration.takeIf { it > 0L } ?: media.durationMs.coerceAtLeast(0L),
                    )
                )
                playback.updateUiState {
                    it.copy(
                        status = if (autoPlay) PlaybackStatus.PLAYING else PlaybackStatus.PAUSED,
                        workId = detail.card.id,
                        workTitle = detail.card.title,
                        episodeId = episode.id,
                        episodeTitle = episode.title,
                        episodeIndex = index,
                        isPlaying = autoPlay,
                        dualCoreActive = false,
                        variantTitle = media.variantLabel,
                        decoderName = media.codec,
                        videoWidth = media.width,
                        videoHeight = media.height,
                        availableVariants = media.variants.map { it.label },
                        errorMessage = "",
                    )
                }
                if (previousMedia != null && previousMedia.streamId != media.streamId) {
                    runCatching { playback.releaseMediaStream(previousMedia.streamId) }
                }
                resolved = null
                loadDanmaku(media, detail.card.id)
                if (token != playGeneration) return@launch
                seamlessQueue.startTracking(
                    card = workCard,
                    detail = detail,
                    currentIndex = index,
                    logicalKey = key,
                    currentMedia = media,
                    enabled = mutableState.value.autoPlayNext,
                )
            } catch (cancelled: CancellationException) {
                resolved?.let { media ->
                    if (currentMedia?.streamId != media.streamId) {
                        withContext(NonCancellable) {
                            runCatching { playback.releaseMediaStream(media.streamId) }
                        }
                    }
                }
                throw cancelled
            } catch (error: Exception) {
                resolved?.let { media ->
                    if (currentMedia?.streamId != media.streamId) runCatching { playback.releaseMediaStream(media.streamId) }
                }
                if (token == playGeneration) mutableState.value = mutableState.value.copy(
                    playing = false,
                    playbackError = "播放失败（" + error.javaClass.simpleName + "）",
                )
            }
        }
    }

    fun markNotInterested(card: WorkCardV2) {
        viewModelScope.launch {
            awaitLibraryReady()
            libraryStore.setNotInterested(card.hardKey, true)
            val old = mutableState.value
            mutableState.value = old.copy(
                cards = old.cards.filterNot { it.hardKey == card.hardKey },
                rankCards = old.rankCards.filterNot { it.hardKey == card.hardKey },
                newReleaseCards = old.newReleaseCards.filterNot { it.hardKey == card.hardKey },
                searchResults = old.searchResults.filterNot { it.hardKey == card.hardKey },
            )
        }
    }

    fun setQuality(label: String) = switchQuality(label)

    fun cycleQuality() {
        val media = currentMedia ?: return
        val variants = media.variants
        if (variants.size < 2) return
        val currentIndex = variants.indexOfFirst { it.label == media.variantLabel }
        val next = variants[(currentIndex + 1).mod(variants.size)]
        switchQuality(next.label)
    }

    private fun switchQuality(label: String) {
        val oldMedia = currentMedia ?: return
        val card = currentMediaWorkCard ?: return
        val detail = mutableState.value.detail ?: return
        val key = currentPlayerKey
        val target = oldMedia.variants.firstOrNull { it.label == label } ?: return
        if (target.label == oldMedia.variantLabel) return

        seamlessQueue.cancelPendingQueue()
        mediaChangeJob?.cancel()
        val token = ++playGeneration
        mediaChangeJob = viewModelScope.launch {
            var resolved: PreparedMediaStream? = null
            try {
                val quality = target.definition.ifBlank { target.quality }
                val codecs = target.codec.takeIf { it.isNotBlank() }?.let(::listOf)
                val replacement = playback.prepareEpisodePreferred(
                    episodeId = oldMedia.episodeId,
                    preferredQuality = quality,
                    preferredCodecs = codecs,
                    updateForegroundState = false,
                )
                resolved = replacement
                val requestedCodec = target.codec
                val resolvedCodec = replacement.codec
                val codecMatches = requestedCodec.isBlank() ||
                    requestedCodec.equals(resolvedCodec, ignoreCase = true) ||
                    (requestedCodec.isAvcCodec() && resolvedCodec.isAvcCodec())
                if (!codecMatches) {
                    runCatching { playback.releaseMediaStream(replacement.streamId) }
                    resolved = null
                    if (token == playGeneration) mutableState.value = mutableState.value.copy(
                        playbackError = "Core 未返回请求的编码档位，已保留当前播放。",
                    )
                    return@launch
                }
                if (token != playGeneration || currentMedia?.streamId != oldMedia.streamId || currentPlayerKey != key) {
                    runCatching { playback.releaseMediaStream(replacement.streamId) }
                    resolved = null
                    return@launch
                }
                replacement.inheritCacheScopeFrom(oldMedia)
                // Read the position after Core resolves the new stream; never rewind by network latency.
                val resumePosition = pool.activeSlot.player.currentPosition.coerceAtLeast(0L)
                val resumePlayback = !appInBackground && pool.activeSlot.player.playWhenReady
                pool.stopActiveIfBound(key)
                currentMedia = replacement
                activeTextureView?.let { pool.bindTextureForKey(key, it) }
                pool.startActive(key, replacement, mutableState.value.speed, resumePosition, autoPlay = resumePlayback)
                mutableState.value = mutableState.value.copy(
                    playing = resumePlayback,
                    availableVariants = replacement.variants.map { it.label },
                    selectedVariantLabel = replacement.variantLabel,
                    playbackError = "",
                )
                playback.updateUiState {
                    it.copy(
                        status = if (resumePlayback) PlaybackStatus.PLAYING else PlaybackStatus.PAUSED,
                        episodeId = replacement.episodeId,
                        variantTitle = replacement.variantLabel,
                        decoderName = replacement.codec,
                        videoWidth = replacement.width,
                        videoHeight = replacement.height,
                        availableVariants = replacement.variants.map { variant -> variant.label },
                        isPlaying = resumePlayback,
                        errorMessage = "",
                    )
                }
                if (oldMedia.streamId != replacement.streamId) runCatching { playback.releaseMediaStream(oldMedia.streamId) }
                resolved = null
                loadDanmaku(replacement, card.id)
                libraryStore.updatePlaybackSettings(
                    libraryStore.playbackSettings.value.copy(preferredVariantLabel = target.label),
                )
                if (token == playGeneration && mutableState.value.autoPlayNext) {
                    seamlessQueue.startTracking(card, detail, mutableState.value.selectedEpisodeIndex, key, replacement, enabled = true)
                }
            } catch (cancelled: CancellationException) {
                resolved?.let { media ->
                    if (currentMedia?.streamId != media.streamId) {
                        withContext(NonCancellable) {
                            runCatching { playback.releaseMediaStream(media.streamId) }
                        }
                    }
                }
                throw cancelled
            } catch (error: Exception) {
                resolved?.let { media ->
                    if (currentMedia?.streamId != media.streamId) runCatching { playback.releaseMediaStream(media.streamId) }
                }
                if (token == playGeneration) mutableState.value = mutableState.value.copy(
                    playbackError = "清晰度切换失败（" + error.javaClass.simpleName + "）",
                )
            }
        }
    }

    private fun tryAvcFallback() {
        val oldMedia = currentMedia ?: return
        if (oldMedia.codec.isAvcCodec() ||
            fallbackAttemptedStreamId == oldMedia.streamId ||
            fallbackInProgressStreamId == oldMedia.streamId
        ) return
        val key = currentPlayerKey
        val card = currentMediaWorkCard ?: return
        val detail = mutableState.value.detail ?: return
        mediaChangeJob?.cancel()
        val token = ++playGeneration
        fallbackAttemptedStreamId = oldMedia.streamId
        fallbackInProgressStreamId = oldMedia.streamId
        seamlessQueue.cancelPendingQueue()

        mediaChangeJob = viewModelScope.launch {
            var resolved: PreparedMediaStream? = null
            try {
                val quality = oldMedia.definition
                val fallback = playback.prepareEpisodePreferred(
                    episodeId = oldMedia.episodeId,
                    preferredQuality = quality,
                    preferredCodecs = listOf("h264"),
                    updateForegroundState = false,
                )
                resolved = fallback
                if (!fallback.codec.isAvcCodec()) {
                    runCatching { playback.releaseMediaStream(fallback.streamId) }
                    resolved = null
                    if (token == playGeneration) mutableState.value = mutableState.value.copy(
                        playbackError = "解码失败，Core 未提供可用的 AVC 降级档位。",
                    )
                    return@launch
                }
                if (token != playGeneration || currentMedia?.streamId != oldMedia.streamId || currentPlayerKey != key) {
                    runCatching { playback.releaseMediaStream(fallback.streamId) }
                    resolved = null
                    return@launch
                }
                fallback.inheritCacheScopeFrom(oldMedia)
                val resumePosition = pool.activeSlot.player.currentPosition.coerceAtLeast(0L)
                val resumePlayback = !appInBackground && pool.activeSlot.player.playWhenReady
                pool.stopActiveIfBound(key)
                currentMedia = fallback
                activeTextureView?.let { pool.bindTextureForKey(key, it) }
                pool.startActive(key, fallback, mutableState.value.speed, resumePosition, autoPlay = resumePlayback)
                mutableState.value = mutableState.value.copy(
                    playing = resumePlayback,
                    availableVariants = fallback.variants.map { it.label },
                    selectedVariantLabel = fallback.variantLabel,
                    playbackError = "",
                )
                playback.updateUiState {
                    it.copy(
                        status = if (resumePlayback) PlaybackStatus.PLAYING else PlaybackStatus.PAUSED,
                        episodeId = fallback.episodeId,
                        variantTitle = fallback.variantLabel,
                        decoderName = fallback.codec,
                        videoWidth = fallback.width,
                        videoHeight = fallback.height,
                        availableVariants = fallback.variants.map { variant -> variant.label },
                        isPlaying = resumePlayback,
                        errorMessage = "",
                    )
                }
                if (oldMedia.streamId != fallback.streamId) runCatching { playback.releaseMediaStream(oldMedia.streamId) }
                resolved = null
                loadDanmaku(fallback, card.id)
                if (token == playGeneration && mutableState.value.autoPlayNext) {
                    seamlessQueue.startTracking(card, detail, mutableState.value.selectedEpisodeIndex, key, fallback, enabled = true)
                }
            } catch (cancelled: CancellationException) {
                resolved?.let { media ->
                    if (currentMedia?.streamId != media.streamId) {
                        withContext(NonCancellable) {
                            runCatching { playback.releaseMediaStream(media.streamId) }
                        }
                    }
                }
                throw cancelled
            } catch (error: Exception) {
                resolved?.let { media ->
                    if (currentMedia?.streamId != media.streamId) runCatching { playback.releaseMediaStream(media.streamId) }
                }
                if (token == playGeneration) mutableState.value = mutableState.value.copy(
                    playbackError = "AVC 自动降级失败（" + error.javaClass.simpleName + "）",
                )
            } finally {
                if (fallbackInProgressStreamId == oldMedia.streamId) fallbackInProgressStreamId = null
            }
        }
    }

    private fun String.isAvcCodec(): Boolean = lowercase() in setOf("h264", "avc", "avc1")

    private suspend fun loadDanmaku(media: PreparedMediaStream, seriesId: String) {
        val raw = runCatching {
            gateway.listDanmaku(seriesId, media.episodeId, pageSize = 200, durationMs = media.durationMs)
        }.getOrNull() ?: return
        if (currentMedia?.streamId != media.streamId) return
        val parsed = DanmakuPayloadParserV2.parse(raw)
        mutableState.value = mutableState.value.copy(danmaku = parsed)
    }

    fun attachTexture(texture: TextureView) {
        activeTextureView = texture
        val key = currentPlayerKey
        if (key.isBlank()) return
        pool.bindTextureForKey(key, texture)
        currentMedia?.let { media ->
            if (!pool.isActiveBinding(key, media.streamId)) {
                pool.startActive(key, media, mutableState.value.speed, playback.position.value.positionMs)
                pool.bindTextureForKey(key, texture)
            }
        }
    }

    fun detachTexture(texture: TextureView) {
        if (activeTextureView === texture) activeTextureView = null
        pool.detachTexture(texture)
    }

    fun currentPlaybackPositionMs(): Long = pool.activeSlot.player.currentPosition.coerceAtLeast(0L)

    fun seekTo(positionMs: Long) {
        val player = pool.activeSlot.player
        val duration = player.duration.takeIf { it > 0L } ?: (currentMedia?.durationMs ?: 0L)
        val clamped = if (duration > 0L) positionMs.coerceIn(0L, duration) else positionMs.coerceAtLeast(0L)
        player.seekTo(clamped)
        playback.publishPosition(
            PlaybackPosition(
                episodeId = currentMedia?.episodeId.orEmpty(),
                positionMs = clamped,
                bufferedPositionMs = player.bufferedPosition.coerceAtLeast(0L),
                durationMs = duration.coerceAtLeast(0L),
            )
        )
    }

    fun seekBy(deltaMs: Long) {
        val player = pool.activeSlot.player
        val duration = player.duration.takeIf { it > 0L } ?: (currentMedia?.durationMs ?: Long.MAX_VALUE)
        seekTo((player.currentPosition + deltaMs).coerceIn(0L, duration))
    }

    suspend fun buildDiagnosticsReport(): String {
        val proxy = runCatching { gateway.mediaProxyStatusJson() }
            .getOrElse { "{\"unavailable\":\"" + it.javaClass.simpleName + "\"}" }
        return JSONObject()
            .put("app", "beixiaoguo-android-tv-v2")
            .put("createdAtMs", System.currentTimeMillis())
            .put("deviceModel", Build.MODEL.take(100))
            .put("playing", pool.activeSlot.player.isPlaying)
            .put("seriesId", currentMediaWorkCard?.id.orEmpty().take(256))
            .put("episodeId", currentMedia?.episodeId.orEmpty().take(256))
            .put("positionMs", currentPlaybackPositionMs())
            .put("speed", mutableState.value.speed.toDouble())
            .put("mediaProxyStatus", com.beixiaoguo.player.v2.DiagnosticsSanitizerV2.sanitizeJsonObject(proxy))
            .toString()
            .take(48 * 1024)
    }

    suspend fun acceptHandoff(request: HandoffPlayRequestV2): HandoffPlayReplyV2 {
        return try {
            awaitLibraryReady()
            val record = libraryStore.records.value.values.firstOrNull { it.workId.endsWith(":" + request.seriesId) }
            val sourceId = record?.workId?.substringBefore(':')?.takeIf { it.isNotBlank() } ?: "beixiaoguo-core"
            val card = WorkCardV2(
                id = request.seriesId,
                title = request.seriesTitle.ifBlank { record?.title.orEmpty() }.ifBlank { "接力短剧" },
                coverUrl = record?.coverUrl.orEmpty(),
                episodeCount = record?.episodeCount ?: 0,
                sourceId = sourceId,
            )
            val detail = catalog.getSeriesDetailModel(card)
            val index = request.episode - 1
            val episode = detail.episodes.getOrNull(index)
                ?: return HandoffPlayReplyV2(false, "failed", "目标剧集不存在")
            if (!episode.playable) return HandoffPlayReplyV2(false, "failed", "目标剧集暂不可播放")
            var expectedGeneration = 0L
            withContext(Dispatchers.Main.immediate) {
                detailJob?.cancel()
                detailJob = null
                mutableState.value = mutableState.value.copy(
                    selectedCard = card, detail = detail, selectedEpisodeIndex = index,
                    playbackError = "", playbackNotice = "",
                )
                playEpisode(index, request.positionMs)
                expectedGeneration = playGeneration
            }
            repeat(150) {
                delay(200L)
                val outcome = withContext(Dispatchers.Main.immediate) {
                    if (playGeneration != expectedGeneration) {
                        return@withContext HandoffPlayReplyV2(false, "failed", "接力播放已被新操作替代")
                    }
                    val media = currentMedia
                    if (currentMediaWorkCard?.id == card.id && media?.episodeId == episode.id &&
                        currentPlayerKey.isNotBlank() && pool.activeSlot.boundKey == currentPlayerKey &&
                        pool.activeSlot.player.isPlaying &&
                        (pool.snapshot.value.activeFirstFrameRendered || media.width <= 0 || media.height <= 0)
                    ) return@withContext HandoffPlayReplyV2(true, "playing", "已在 TV 开始播放")
                    val errorText = mutableState.value.playbackError
                    if (mutableState.value.selectedCard?.id == card.id && errorText.isNotBlank()) {
                        return@withContext HandoffPlayReplyV2(false, "failed", errorText.take(200))
                    }
                    null
                }
                if (outcome != null) return outcome
            }
            HandoffPlayReplyV2(false, "failed", "TV 未能在时限内进入实际播放态")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            HandoffPlayReplyV2(false, "failed", "接力播放失败：" + error.javaClass.simpleName)
        }
    }

    fun togglePlayback() {
        val willPlay = pool.pauseOrResume()
        mutableState.value = mutableState.value.copy(playing = willPlay)
    }

    fun setSpeed(speed: Float) {
        val normalized = speed.coerceIn(0.5f, 5.0f)
        pool.setSpeed(normalized)
        mutableState.value = mutableState.value.copy(speed = normalized)
        viewModelScope.launch {
            val settings = libraryStore.playbackSettings.value
            libraryStore.updatePlaybackSettings(settings.copy(speed = normalized))
        }
    }

    fun toggleAutoNext() {
        val enabled = !mutableState.value.autoPlayNext
        mutableState.value = mutableState.value.copy(autoPlayNext = enabled)
        viewModelScope.launch {
            val settings = libraryStore.playbackSettings.value
            libraryStore.updatePlaybackSettings(settings.copy(autoplay = enabled))
        }
        if (!enabled) seamlessQueue.cancelPendingQueue() else restartQueueTrackingIfPossible()
    }

    fun toggleDanmaku() {
        val enabled = !mutableState.value.danmakuEnabled
        mutableState.value = mutableState.value.copy(danmakuEnabled = enabled)
        viewModelScope.launch {
            val settings = libraryStore.playbackSettings.value
            libraryStore.updatePlaybackSettings(settings.copy(danmakuEnabled = enabled))
        }
    }

    private fun restartQueueTrackingIfPossible() {
        val card = currentMediaWorkCard
        val detail = mutableState.value.detail
        val media = currentMedia
        if (card != null && detail != null && media != null && currentPlayerKey.isNotBlank()) {
            seamlessQueue.startTracking(card, detail, mutableState.value.selectedEpisodeIndex, currentPlayerKey, media, enabled = true)
        }
    }

    fun toggleFavorite(card: WorkCardV2) {
        viewModelScope.launch {
            awaitLibraryReady()
            val existing = libraryStore.records.value[card.hardKey]
            val updated = (existing ?: LibraryRecord(workId = card.hardKey, title = card.title)).copy(
                title = card.title,
                coverUrl = card.coverUrl,
                episodeCount = card.episodeCount,
                isFavorite = !(existing?.isFavorite ?: false),
                updatedAtMs = System.currentTimeMillis(),
            )
            libraryStore.upsert(updated)
        }
    }

    fun toggleFollowing(card: WorkCardV2) {
        viewModelScope.launch {
            awaitLibraryReady()
            val existing = libraryStore.records.value[card.hardKey]
            val updated = (existing ?: LibraryRecord(workId = card.hardKey, title = card.title)).copy(
                title = card.title,
                coverUrl = card.coverUrl,
                episodeCount = card.episodeCount,
                isFollowing = !(existing?.isFollowing ?: false),
                updatedAtMs = System.currentTimeMillis(),
            )
            libraryStore.upsert(updated)
        }
    }

    private suspend fun persistCurrentProgress(force: Boolean = false) {
        val card = currentMediaWorkCard ?: return
        val media = currentMedia ?: return
        if (!pool.isActiveBinding(currentPlayerKey, media.streamId)) return
        val position = playback.position.value
        if (position.episodeId != media.episodeId || position.positionMs <= 0L) return
        val existing = libraryStore.records.value[card.hardKey]
        if (!force && existing?.lastEpisodeId == media.episodeId &&
            kotlin.math.abs(position.positionMs - existing.positionMs) < 8_000L
        ) return
        val updated = (existing ?: LibraryRecord(workId = card.hardKey, title = card.title))
            .withPlaybackProgress(
                title = card.title,
                episodeId = media.episodeId,
                episodeNumber = (mutableState.value.selectedEpisodeIndex + 1).coerceAtLeast(0),
                positionMs = position.positionMs,
                coverUrl = card.coverUrl,
                episodeCount = card.episodeCount,
            )
        libraryStore.upsert(updated)
    }

    fun flushLibraryForBackground() {
        appInBackground = true
        pool.pauseAll()
        viewModelScope.launch {
            runCatching {
                awaitLibraryReady()
                persistCurrentProgress(force = true)
                libraryStore.flushNow()
            }
        }
    }

    fun onAppReturnedToForeground() {
        appInBackground = false
    }

    fun playNext() {
        val snapshot = mutableState.value
        val episodes = snapshot.detail?.episodes ?: return
        val next = ((snapshot.selectedEpisodeIndex + 1) until episodes.size)
            .firstOrNull { episodes[it].playable } ?: return
        playEpisode(next)
    }

    fun playPrevious() {
        val snapshot = mutableState.value
        val episodes = snapshot.detail?.episodes ?: return
        val previous = (snapshot.selectedEpisodeIndex - 1 downTo 0)
            .firstOrNull { episodes[it].playable } ?: return
        playEpisode(previous)
    }

    private suspend fun resolveNextSeasonFirstEpisode(
        currentCard: WorkCardV2,
    ): Triple<WorkCardV2, WorkDetailV2, Int>? {
        val seasons = try {
            catalog.getSeriesSeasons(currentCard.id)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return null
        }
        val currentSeasonIndex = seasons.indexOfFirst { it.seriesId == currentCard.id }
        val nextSeason = (if (currentSeasonIndex >= 0) seasons.getOrNull(currentSeasonIndex + 1) else null)
            ?: return null
        val nextSeed = WorkCardV2(
            id = nextSeason.seriesId,
            title = nextSeason.title,
            coverUrl = nextSeason.coverUrl,
            episodeCount = nextSeason.episodeCount,
            sourceId = currentCard.sourceId,
        )
        val nextDetail = try {
            catalog.getSeriesDetailModel(nextSeed)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return null
        }
        val firstPlayable = nextDetail.episodes.indexOfFirst { it.playable }
        if (firstPlayable < 0) return null
        return Triple(nextDetail.card, nextDetail, firstPlayable)
    }

    private fun onQueuedEpisodeAdvanced(
        card: WorkCardV2,
        detail: WorkDetailV2,
        index: Int,
        logicalKey: String,
        media: PreparedMediaStream,
    ) {
        val episode = detail.episodes.getOrNull(index) ?: return
        val activePlayer = pool.activeSlot.player
        playback.publishPosition(
            PlaybackPosition(
                episodeId = episode.id,
                positionMs = activePlayer.currentPosition.coerceAtLeast(0L),
                bufferedPositionMs = activePlayer.bufferedPosition.coerceAtLeast(0L),
                durationMs = activePlayer.duration.takeIf { it > 0L } ?: media.durationMs.coerceAtLeast(0L),
            )
        )
        currentMedia = media
        currentMediaWorkCard = card
        currentPlayerKey = logicalKey
        autoNextHandledKey = ""
        mutableState.value = mutableState.value.copy(
            selectedCard = card,
            detail = detail,
            selectedEpisodeIndex = index,
            playing = true,
            playbackError = "",
            playbackNotice = "",
            danmaku = emptyList(),
            availableVariants = media.variants.map { it.label },
            selectedVariantLabel = media.variantLabel,
        )
        viewModelScope.launch {
            val existing = libraryStore.records.value[card.hardKey]
            libraryStore.upsert(
                (existing ?: LibraryRecord(workId = card.hardKey, title = card.title))
                    .withPlaybackProgress(
                        title = card.title, episodeId = episode.id, episodeNumber = index + 1,
                        positionMs = 0L, coverUrl = card.coverUrl, episodeCount = card.episodeCount,
                    )
            )
        }
        playback.updateUiState {
            it.copy(
                status = PlaybackStatus.PLAYING,
                workId = card.id,
                workTitle = card.title,
                episodeId = episode.id,
                episodeTitle = episode.title,
                episodeIndex = index,
                isPlaying = true,
                dualCoreActive = false,
                variantTitle = media.variantLabel,
                decoderName = media.codec,
                videoWidth = media.width,
                videoHeight = media.height,
                availableVariants = media.variants.map { it.label },
                errorMessage = "",
            )
        }
        viewModelScope.launch { loadDanmaku(media, card.id) }
        if (mutableState.value.autoPlayNext) {
            seamlessQueue.startTracking(card, detail, index, logicalKey, media, enabled = true)
        }
    }

    fun exitFullscreenPlayback() {
        detailJob?.cancel()
        detailJob = null
        mediaChangeJob?.cancel()
        mediaChangeJob = null
        playGeneration += 1L
        if (seamlessQueueHolder.isInitialized()) seamlessQueue.cancelPendingQueue()
        pool.pauseAll()
        mutableState.value = mutableState.value.copy(playing = false, playbackNotice = "")
    }

    fun pauseForBackground() = pool.pauseAll()

    override fun onCleared() {
        refreshJob?.cancel()
        searchSuggestionJob?.cancel()
        searchJob?.cancel()
        detailJob?.cancel()
        mediaChangeJob?.cancel()
        if (seamlessQueueHolder.isInitialized()) seamlessQueue.close()
        pool.activeSlot.player.removeListener(playerListener)
        pool.pauseAll()
        val media = currentMedia
        val key = currentPlayerKey
        if (key.isNotBlank()) pool.stopActiveIfBound(key)
        currentMedia = null
        currentMediaWorkCard = null
        cleanupScope.launch {
            try {
                if (media != null) runCatching { playback.releaseMediaStream(media.streamId) }
            } finally {
                cleanupScope.cancel()
            }
        }
        super.onCleared()
    }
}

private fun cardFromLibraryRecordV2(record: LibraryRecord): WorkCardV2 {
    val separator = record.workId.indexOf(':')
    return if (separator > 0) {
        WorkCardV2(
            id = record.workId.substring(separator + 1),
            title = record.title,
            coverUrl = record.coverUrl,
            episodeCount = record.episodeCount,
            sourceId = record.workId.substring(0, separator),
        )
    } else {
        WorkCardV2(id = record.workId, title = record.title, coverUrl = record.coverUrl, episodeCount = record.episodeCount)
    }
}
