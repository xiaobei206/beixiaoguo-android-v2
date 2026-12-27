package com.beixiaoguo.tv.v2

import android.view.TextureView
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
import com.beixiaoguo.domain.v2.WorkDetailV2
import com.beixiaoguo.ffi.v2.CoreV2Gateway
import com.beixiaoguo.player.v2.DualPlayerPool
import com.beixiaoguo.player.v2.Media3CodecCapabilitiesV2
import com.beixiaoguo.player.v2.PlaybackOrchestrator
import com.beixiaoguo.player.v2.PlaybackPosition
import com.beixiaoguo.player.v2.PlaybackStatus
import com.beixiaoguo.player.v2.PreparedMediaStream
import com.beixiaoguo.player.v2.SeamlessEpisodeQueueController
import kotlinx.coroutines.CancellationException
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
    val error: String = "",
    val playbackError: String = "",
    val danmaku: List<DanmakuMessageV2> = emptyList(),
    val favoriteKeys: Set<String> = emptySet(),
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
    private var detailJob: kotlinx.coroutines.Job? = null
    private var mediaChangeJob: Job? = null
    private var playGeneration: Long = 0L
    private var activeTextureView: TextureView? = null
    private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val seamlessQueueHolder = lazy(LazyThreadSafetyMode.NONE) {
        SeamlessEpisodeQueueController(
            scope = viewModelScope,
            orchestrator = playback,
            pool = pool,
            keyPrefix = "tv:",
            onAutoAdvanced = ::onQueuedEpisodeAdvanced,
        )
    }
    private val seamlessQueue by seamlessQueueHolder

    private val playerListener = object : androidx.media3.common.Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState != androidx.media3.common.Player.STATE_ENDED) return
                val snapshot = mutableState.value
                val card = snapshot.selectedCard ?: return
                val detail = snapshot.detail ?: return
                val episode = detail.episodes.getOrNull(snapshot.selectedEpisodeIndex) ?: return
                val handled = card.hardKey + "#" + episode.id
                if (!snapshot.autoPlayNext || autoNextHandledKey == handled) return
                autoNextHandledKey = handled
                viewModelScope.launch {
                    val nextIndex = snapshot.selectedEpisodeIndex + 1
                    if (nextIndex < detail.episodes.size) {
                        playEpisode(nextIndex)
                    } else {
                        val seasons = runCatching { catalog.getSeriesSeasons(card.id) }.getOrDefault(emptyList())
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
                            mutableState.value = mutableState.value.copy(playing = false, error = "本剧已播放完毕。")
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
                val favoriteKeys = records.values.asSequence().filter { it.isFavorite }.map { it.workId }.toSet()
                mutableState.value = mutableState.value.copy(favoriteKeys = favoriteKeys)
            }
        }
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
        queryCursor = ""
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(loading = true, error = "")
            try {
                awaitLibraryReady()
                val page = catalog.discoverPage("推荐")
                applyPage(page, append = false)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableState.value = mutableState.value.copy(
                    loading = false,
                    error = "推荐加载失败（" + error.javaClass.simpleName + "）",
                )
            }
        }
    }

    fun setQuery(query: String) {
        mutableState.value = mutableState.value.copy(query = query.take(128))
    }

    fun search() {
        val query = mutableState.value.query.trim()
        if (query.isEmpty()) {
            refresh()
            return
        }
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(loading = true, error = "")
            try {
                queryCursor = ""
                val page = catalog.searchPage(query)
                applyPage(page, append = false)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableState.value = mutableState.value.copy(loading = false, error = "搜索失败（" + error.javaClass.simpleName + "）")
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
        val cards = if (!append) page.items else {
            val known = old.cards.mapTo(HashSet()) { it.hardKey }
            old.cards + page.items.filter { known.add(it.hardKey) }
        }
        queryCursor = page.cursor.takeIf { it.isNotBlank() && it != queryCursor }.orEmpty()
        mutableState.value = old.copy(
            cards = cards,
            loading = false,
            error = "",
            selectedCard = if (append) old.selectedCard else null,
            detail = if (append) old.detail else null,
            selectedEpisodeIndex = if (append) old.selectedEpisodeIndex else -1,
            hasMore = page.hasMore && queryCursor.isNotBlank(),
        )
    }

    fun selectWork(card: WorkCardV2, autoplay: Boolean = false) {
        seamlessQueue.cancelPendingQueue()
        detailJob?.cancel()
        mutableState.value = mutableState.value.copy(selectedCard = card, detail = null, selectedEpisodeIndex = -1, error = "")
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
                mutableState.value = mutableState.value.copy(error = "详情加载失败（" + error.javaClass.simpleName + "）")
            }
        }
    }

    fun playFirstEpisode() {
        val detail = mutableState.value.detail ?: return
        val saved = libraryStore.records.value[detail.card.hardKey]
        val savedIndex = detail.episodes.indexOfFirst { it.playable && it.id == saved?.lastEpisodeId }
        val index = savedIndex.takeIf { it >= 0 } ?: detail.episodes.indexOfFirst { it.playable }
        if (index < 0) return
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
                    danmaku = emptyList(),
                )
                val media = playback.prepareEpisode(
                    episode.id,
                    Media3CodecCapabilitiesV2.playbackOptionsJson(),
                    updateForegroundState = false,
                )
                resolved = media
                if (token != playGeneration) {
                    runCatching { playback.releaseMediaStream(media.streamId) }
                    return@launch
                }
                val workCard = snapshot.selectedCard ?: detail.card
                val cardKey = workCard.hardKey
                val key = "tv:" + cardKey + "#" + episode.id
                val oldKey = currentPlayerKey
                if (oldKey.isNotBlank()) pool.stopActiveIfBound(oldKey)
                currentMedia = media
                currentMediaWorkCard = workCard
                currentPlayerKey = key
                autoNextHandledKey = ""
                fallbackAttemptedStreamId = null
                mutableState.value = mutableState.value.copy(
                    availableVariants = media.variants.map { it.label },
                    selectedVariantLabel = media.variantLabel,
                )
                activeTextureView?.let { pool.bindTextureForKey(key, it) }
                pool.startActive(key, media, mutableState.value.speed, resumePositionMs)
                activeTextureView?.let { pool.bindTextureForKey(key, it) }
                playback.updateUiState {
                    it.copy(
                        status = PlaybackStatus.PLAYING,
                        workId = detail.card.id,
                        workTitle = detail.card.title,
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
                    if (currentMedia?.streamId != media.streamId) runCatching { playback.releaseMediaStream(media.streamId) }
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
                val resumePosition = pool.activeSlot.player.currentPosition.coerceAtLeast(0L)
                val quality = target.definition.ifBlank { target.quality }.ifBlank { "1080p" }
                val codecs = target.codec.takeIf { it.isNotBlank() }?.let(::listOf)
                val replacement = playback.prepareEpisode(
                    oldMedia.episodeId,
                    Media3CodecCapabilitiesV2.playbackOptionsJson(quality, codecs),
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
                pool.stopActiveIfBound(key)
                currentMedia = replacement
                activeTextureView?.let { pool.bindTextureForKey(key, it) }
                pool.startActive(key, replacement, mutableState.value.speed, resumePosition)
                mutableState.value = mutableState.value.copy(
                    availableVariants = replacement.variants.map { it.label },
                    selectedVariantLabel = replacement.variantLabel,
                    playbackError = "",
                )
                playback.updateUiState {
                    it.copy(
                        status = PlaybackStatus.PLAYING,
                        episodeId = replacement.episodeId,
                        variantTitle = replacement.variantLabel,
                        decoderName = replacement.codec,
                        videoWidth = replacement.width,
                        videoHeight = replacement.height,
                        availableVariants = replacement.variants.map { variant -> variant.label },
                        isPlaying = true,
                        errorMessage = "",
                    )
                }
                if (oldMedia.streamId != replacement.streamId) runCatching { playback.releaseMediaStream(oldMedia.streamId) }
                resolved = null
                loadDanmaku(replacement, card.id)
                if (token == playGeneration && mutableState.value.autoPlayNext) {
                    seamlessQueue.startTracking(card, detail, mutableState.value.selectedEpisodeIndex, key, replacement, enabled = true)
                }
            } catch (cancelled: CancellationException) {
                resolved?.let { media ->
                    if (currentMedia?.streamId != media.streamId) runCatching { playback.releaseMediaStream(media.streamId) }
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
                val resumePosition = pool.activeSlot.player.currentPosition.coerceAtLeast(0L)
                val quality = oldMedia.definition.ifBlank { "1080p" }
                val fallback = playback.prepareEpisode(
                    oldMedia.episodeId,
                    Media3CodecCapabilitiesV2.playbackOptionsJson(quality, listOf("h264")),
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
                pool.stopActiveIfBound(key)
                currentMedia = fallback
                activeTextureView?.let { pool.bindTextureForKey(key, it) }
                pool.startActive(key, fallback, mutableState.value.speed, resumePosition)
                mutableState.value = mutableState.value.copy(
                    availableVariants = fallback.variants.map { it.label },
                    selectedVariantLabel = fallback.variantLabel,
                    playbackError = "",
                )
                playback.updateUiState {
                    it.copy(
                        status = PlaybackStatus.PLAYING,
                        episodeId = fallback.episodeId,
                        variantTitle = fallback.variantLabel,
                        decoderName = fallback.codec,
                        videoWidth = fallback.width,
                        videoHeight = fallback.height,
                        availableVariants = fallback.variants.map { variant -> variant.label },
                        isPlaying = true,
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
                    if (currentMedia?.streamId != media.streamId) runCatching { playback.releaseMediaStream(media.streamId) }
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
            gateway.listDanmaku(seriesId, media.episodeId, pageSize = 500, durationMs = media.durationMs)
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

    fun togglePlayback() {
        pool.pauseOrResume()
        mutableState.value = mutableState.value.copy(playing = pool.activeSlot.player.isPlaying)
    }

    fun setSpeed(speed: Float) {
        val normalized = speed.coerceIn(0.5f, 5.0f)
        pool.setSpeed(normalized)
        mutableState.value = mutableState.value.copy(speed = normalized)
    }

    fun toggleAutoNext() {
        val enabled = !mutableState.value.autoPlayNext
        mutableState.value = mutableState.value.copy(autoPlayNext = enabled)
        if (!enabled) {
            seamlessQueue.cancelPendingQueue()
        } else {
            val card = currentMediaWorkCard
            val detail = mutableState.value.detail
            val media = currentMedia
            if (card != null && detail != null && media != null && currentPlayerKey.isNotBlank()) {
                seamlessQueue.startTracking(card, detail, mutableState.value.selectedEpisodeIndex, currentPlayerKey, media, enabled = true)
            }
        }
    }

    fun toggleFavorite(card: WorkCardV2) {
        viewModelScope.launch {
            awaitLibraryReady()
            val existing = libraryStore.records.value[card.hardKey]
            libraryStore.upsert(
                LibraryRecord(
                    workId = card.hardKey,
                    title = card.title,
                    lastEpisodeId = existing?.lastEpisodeId.orEmpty(),
                    positionMs = existing?.positionMs ?: 0L,
                    isFavorite = !(existing?.isFavorite ?: false),
                    updatedAtMs = System.currentTimeMillis(),
                )
            )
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
        libraryStore.upsert(
            LibraryRecord(
                workId = card.hardKey,
                title = card.title,
                lastEpisodeId = media.episodeId,
                positionMs = position.positionMs.coerceAtLeast(0L),
                isFavorite = existing?.isFavorite ?: false,
                updatedAtMs = System.currentTimeMillis(),
            )
        )
    }

    fun flushLibraryForBackground() {
        viewModelScope.launch {
            runCatching {
                awaitLibraryReady()
                persistCurrentProgress(force = true)
                pool.pauseAll()
                libraryStore.flushNow()
            }
        }
    }

    fun playNext() {
        val snapshot = mutableState.value
        val next = snapshot.selectedEpisodeIndex + 1
        if (next >= 0) playEpisode(next)
    }

    fun playPrevious() {
        val previous = mutableState.value.selectedEpisodeIndex - 1
        if (previous >= 0) playEpisode(previous)
    }

    private fun onQueuedEpisodeAdvanced(
        card: WorkCardV2,
        detail: WorkDetailV2,
        index: Int,
        logicalKey: String,
        media: PreparedMediaStream,
    ) {
        val episode = detail.episodes.getOrNull(index) ?: return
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
            danmaku = emptyList(),
            availableVariants = media.variants.map { it.label },
            selectedVariantLabel = media.variantLabel,
        )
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
                variantTitle = media.definition,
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

    fun pauseForBackground() = pool.pauseAll()

    override fun onCleared() {
        detailJob?.cancel()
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
