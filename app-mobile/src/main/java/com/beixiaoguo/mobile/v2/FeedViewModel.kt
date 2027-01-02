package com.beixiaoguo.mobile.v2

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.view.TextureView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beixiaoguo.domain.v2.CatalogPayloadParserV2
import com.beixiaoguo.domain.v2.CoreCatalogV2
import com.beixiaoguo.domain.v2.DanmakuMessageV2
import com.beixiaoguo.domain.v2.DanmakuPayloadParserV2
import com.beixiaoguo.domain.v2.EpisodeV2
import com.beixiaoguo.domain.v2.LibraryPlaybackSettingsV2
import com.beixiaoguo.domain.v2.LibraryRecord
import com.beixiaoguo.domain.v2.LibraryStoreV2
import com.beixiaoguo.domain.v2.WorkCardV2
import com.beixiaoguo.domain.v2.WorkDetailV2
import com.beixiaoguo.domain.v2.withPlaybackProgress
import com.beixiaoguo.ffi.v2.CoreV2Gateway
import com.beixiaoguo.player.v2.LivePlaybackMetricsV2
import com.beixiaoguo.player.v2.HandoffPlayReplyV2
import com.beixiaoguo.player.v2.HandoffPlayRequestV2
import com.beixiaoguo.player.v2.MediaSessionNavigationDelegateV2
import com.beixiaoguo.player.v2.PlayerPoolSnapshot
import com.beixiaoguo.player.v2.PreparedMediaStream
import com.beixiaoguo.player.v2.PlaybackLabStats
import com.beixiaoguo.player.v2.PlaybackLabStore
import com.beixiaoguo.player.v2.EpisodeTransitionMode
import com.beixiaoguo.player.v2.PlaybackStatus
import com.beixiaoguo.player.v2.SeamlessEpisodeQueueController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap

private const val MAX_HOME_FEED_SNAPSHOT_DETAILS = 64

data class FeedUiState(
    val cards: List<WorkCardV2> = emptyList(),
    val currentIndex: Int = 0,
    val listRevision: Long = 0L,
    val loading: Boolean = false,
    val error: String = "",
    val playbackError: String = "",
    val fullscreenNotice: String = "",
    val failedFullscreenEpisodeIndex: Int? = null,
    val coreRangeCacheWarning: String = "",
    val cursor: String = "",
    val hasMore: Boolean = false,
    val favoriteKeys: Set<String> = emptySet(),
    val followingKeys: Set<String> = emptySet(),
    val danmaku: List<DanmakuMessageV2> = emptyList(),
    val selectedChannel: String = "推荐",
    val playbackSettings: LibraryPlaybackSettingsV2 = LibraryPlaybackSettingsV2(),
    val availableVariants: List<String> = emptyList(),
    val selectedVariantLabel: String = "",
    val playerSnapshot: PlayerPoolSnapshot = PlayerPoolSnapshot(),
    val lastTransitionWasAuto: Boolean = false,
    val stopAtEndOfEpisode: Boolean = false,
)

private data class PreparedFeedEpisode(
    val card: WorkCardV2,
    val episode: EpisodeV2,
    val media: PreparedMediaStream,
    val resumePositionMs: Long = 0L,
)

data class MobileEpisodeSessionV2(
    val card: WorkCardV2,
    val detail: WorkDetailV2,
    val episodeIndex: Int,
    val logicalKey: String,
    val media: PreparedMediaStream,
    val resumePositionMs: Long = 0L,
    val seamlessFromFeed: Boolean = false,
    val feedCardKey: String = "",
    val startPaused: Boolean = false,
) {
    val episode: EpisodeV2 get() = detail.episodes[episodeIndex]
}

/** Low-frequency catalog/feed state. PlayerViewModel owns playback and position flows. */
class FeedViewModel(
    private val catalog: CoreCatalogV2,
    private val player: PlayerViewModel,
    private val gateway: CoreV2Gateway,
    private val libraryStore: LibraryStoreV2,
    private val awaitLibraryReady: suspend () -> Unit,
    private val onNavigationStateChanged: () -> Unit = {},
) : ViewModel(), MediaSessionNavigationDelegateV2 {
    private val mutableState = MutableStateFlow(FeedUiState(loading = true))
    val state: StateFlow<FeedUiState> = mutableState.asStateFlow()
    val position = player.position
    val playbackUiState = player.uiState
    private val mutableFullscreenPlayback = MutableStateFlow<MobileEpisodeSessionV2?>(null)
    val fullscreenPlayback: StateFlow<MobileEpisodeSessionV2?> = mutableFullscreenPlayback.asStateFlow()
    private val preparedByKey = linkedMapOf<String, PreparedFeedEpisode>()
    private val preparingByKey = linkedMapOf<String, kotlinx.coroutines.Job>()
    private val textureByKey = linkedMapOf<String, TextureView>()
    private var selectedChannel = "推荐"
    private var feedRefreshJob: Job? = null
    private var feedRefreshGeneration = 0L
    private var loadMoreJob: Job? = null
    private var loadMoreGeneration = 0L
    private var loadMoreInProgress = false
    private var fullscreenJob: Job? = null
    private var loadDetailJob: Job? = null
    private var fullscreenGeneration = 0L
    private var resourcePrewarmJob: Job? = null
    private var resourcePrewarmTargetKey: String = ""
    private var homeFeedBodyPrefetchJob: Job? = null
    private var homeFeedBodyPrefetchTargetKey: String = ""
    @Volatile private var feedVisible = false
    private var feedWasPlayingBeforeHidden = false
    @Volatile private var appInBackground = false
    @Volatile private var resumeFullscreenOnReturn = false
    @Volatile private var backgroundPausedStreamId = ""
    @Volatile private var pendingFullscreenStartPaused = false
    /** Prevents Activity recreation from restoring an old disk snapshot over a live session. */
    @Volatile var coldStartSessionRestored: Boolean = false
    private val requestedDanmakuStreams = LinkedHashSet<String>()
    private val mobileQueueLazy = lazy(LazyThreadSafetyMode.NONE) {
        SeamlessEpisodeQueueController(
            scope = viewModelScope,
            orchestrator = player.playback,
            pool = player.pool,
            keyPrefix = "mobile:",
            preferredQualityProvider = { libraryStore.playbackSettings.value.preferredVariantLabel },
            onAutoAdvanced = ::onMobileQueueAdvanced,
            transitionModeProvider = { player.playbackLabStore.activeConfig.transitionModeId },
            leadBeforeEndMsProvider = {
                val lab = player.playbackLabStore.activeConfig
                if (lab.transitionModeId == EpisodeTransitionMode.DUAL_RELAY.id) {
                    (lab.relayLeadSeconds.coerceIn(3, 60) * 1_000L + lab.relayHandoffLeadMs.coerceIn(0, 300).toLong())
                        .coerceIn(0L, 120_000L)
                } else {
                    val lead = if (lab.transitionModeId == EpisodeTransitionMode.QUEUE.id) {
                        lab.queueLeadSeconds
                    } else libraryStore.playbackSettings.value.queueLeadSeconds
                    lead.coerceIn(0, 120) * 1_000L
                }
            },
            crossSeasonEnabledProvider = { player.playbackLabStore.activeConfig.queueCrossSeason },
            nextSeasonEpisodeProvider = ::resolveNextSeasonFirstEpisode,
        )
    }
    private val mobileQueue by mobileQueueLazy
    private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val homeFeedSnapshotCache = HomeFeedSnapshotCacheV2(player.applicationContext)
    private val homeFeedSnapshotDetails = linkedMapOf<String, WorkDetailV2>()
    private val mediaPrefetchJobs = ConcurrentHashMap<String, Job>()
    private val starterPersistJobs = ConcurrentHashMap<String, Job>()

    val playbackLabStore: PlaybackLabStore get() = player.playbackLabStore
    fun playbackLabStats(): PlaybackLabStats = player.playbackLabStats()
    fun clearMediaRamCache() = player.clearMediaRamCache()
    fun clearMediaDiskCache() = player.clearMediaDiskCache()
    fun clearHomeFeedCache() {
        viewModelScope.launch(Dispatchers.IO) { homeFeedSnapshotCache.clear() }
    }

    internal fun effectiveCoreRangeCacheBytes(config: com.beixiaoguo.player.v2.PlaybackLabConfig): Long =
        config.normalized().effectiveCoreRangeCacheLimitBytes

    private suspend fun applyCoreNativeCacheConfig(
        config: com.beixiaoguo.player.v2.PlaybackLabConfig,
    ): Result<Unit> = runCatching {
        val safe = config.normalized()
        gateway.setMediaProxyCacheLimits(
            effectiveCoreRangeCacheBytes(safe),
            safe.effectiveCoreNativeTotalCacheBytes,
        )
        gateway.setMediaProxyStreamLimit(safe.coreProxyMaxActiveStreams)
        Unit
    }

    /** Single Playback Lab entry point; daily playback preferences remain in the library profile. */
    fun applyUnifiedPlaybackLabConfig(forWifi: Boolean, config: com.beixiaoguo.player.v2.PlaybackLabConfig) {
        val safe = config.copy(settingsMigrationComplete = true).normalized()
        playbackLabStore.update(safe, forWifi = forWifi)
        viewModelScope.launch {
            awaitLibraryReady()
            if (forWifi == libraryStore.playbackSettings.value.activeNetworkIsWifi) {
                val rangeCacheResult = applyCoreNativeCacheConfig(safe)
                mutableState.value = mutableState.value.copy(
                    coreRangeCacheWarning = rangeCacheResult.exceptionOrNull()?.let {
                        "Core Range 缓存设置失败（${it.javaClass.simpleName}）"
                    }.orEmpty(),
                )
                if (safe.cacheEngine == com.beixiaoguo.player.v2.CacheEngineMode.CORE_DIRECT) {
                    player.clearMediaRamCache()
                }
            }
            val existing = libraryStore.playbackSettings.value.profileFor(forWifi)
            val synced = existing.copy(
                coreRangeCacheLimitMiB = (effectiveCoreRangeCacheBytes(safe) / (1024L * 1024L)).toInt(),
                coreNativeTotalCacheMiB = safe.coreNativeTotalCacheMiB,
                coreProxyMaxActiveStreams = safe.coreProxyMaxActiveStreams,
                preferredVariantLabel = safe.preferredVariantLabel,
                prewarmEnabled = safe.prewarmEnabled,
                resourcePrewarmDepth = if (safe.prewarmEnabled) safe.resourceDepth.coerceIn(1, 3) else 0,
                resourcePrewarmDelaySeconds = safe.delaySeconds.coerceIn(0, 60),
                warmupFirstFrameEnabled = safe.relayPrerenderFirstFrame && safe.prewarmEnabled,
                seamlessQueueEnabled = safe.transitionModeId in setOf(
                    com.beixiaoguo.player.v2.EpisodeTransitionMode.QUEUE.id,
                    com.beixiaoguo.player.v2.EpisodeTransitionMode.DUAL_RELAY.id,
                ),
                queueLeadSeconds = safe.queueLeadSeconds.coerceIn(0, 120),
                suppressControlsOnAutoNext = safe.suppressControlsOnAutoNext,
            ).normalized()
            libraryStore.updateNetworkProfile(forWifi, synced)
            if (forWifi == libraryStore.playbackSettings.value.activeNetworkIsWifi) {
                resourcePrewarmTargetKey = ""
                homeFeedBodyPrefetchTargetKey = ""
                ensureWindow()
                val session = mutableFullscreenPlayback.value
                if (session != null) {
                    val latestSettings = libraryStore.playbackSettings.value
                    if (!latestSettings.autoplay || !latestSettings.seamlessQueueEnabled || mutableState.value.stopAtEndOfEpisode) {
                        if (mobileQueueLazy.isInitialized()) mobileQueue.cancelPendingQueue()
                    } else {
                        mobileQueue.startTracking(
                            session.card, session.detail, session.episodeIndex, session.logicalKey, session.media,
                            enabled = true,
                        )
                    }
                }
            }
        }
    }

    init {
        player.onActiveMediaReplaced = { key, replacement -> onActiveMediaReplaced(key, replacement) }
        refresh()
        viewModelScope.launch {
            awaitLibraryReady()
            libraryStore.records.collect { records ->
                val favoriteKeys = records.values.asSequence().filter { it.isFavorite }.map { it.workId }.toSet()
                val followingKeys = records.values.asSequence().filter { it.isFollowing }.map { it.workId }.toSet()
                mutableState.value = mutableState.value.copy(favoriteKeys = favoriteKeys, followingKeys = followingKeys)
            }
        }
        viewModelScope.launch {
            awaitLibraryReady()
            while (isActive) {
                delay(5_000L)
                val position = player.position.value
                val full = mutableFullscreenPlayback.value
                if (full != null) {
                    if (!player.isActiveBinding(full.logicalKey, full.media.streamId)) continue
                    if (position.episodeId != full.episode.id || position.positionMs <= 0L) continue
                    val existing = libraryStore.records.value[full.card.hardKey]
                    val sameEpisode = existing?.lastEpisodeId == full.episode.id
                    if (!sameEpisode || kotlin.math.abs(position.positionMs - (existing?.positionMs ?: 0L)) >= 8_000L) {
                        persistProgress(full.card, full.episode, position.positionMs, existing)
                    }
                    val duration = position.durationMs.takeIf { it > 0L } ?: full.episode.durationMs
                    if (duration > 0L && position.positionMs >= (duration * 0.9f).toLong() &&
                        full.episodeIndex !in (existing?.watchedEpisodeIndices ?: emptySet())
                    ) {
                        libraryStore.setEpisodeWatched(
                            full.card.hardKey, full.card.title, full.episodeIndex, true,
                            full.card.coverUrl, full.card.episodeCount,
                        )
                    }
                    continue
                }

                // Home-feed playback is preview-only. Persist watch history only after
                // the user opens the full-screen episode session above.
            }
        }
        viewModelScope.launch {
            awaitLibraryReady()
            var previousSettings: LibraryPlaybackSettingsV2? = null
            libraryStore.playbackSettings.collect { settings ->
                val previous = previousSettings
                previousSettings = settings
                player.playbackLabStore.setNetworkMode(settings.activeNetworkIsWifi)
                val cacheConfigChanged = previous == null ||
                    previous.activeNetworkIsWifi != settings.activeNetworkIsWifi ||
                    previous.coreRangeCacheLimitMiB != settings.coreRangeCacheLimitMiB ||
                    previous.coreNativeTotalCacheMiB != settings.coreNativeTotalCacheMiB ||
                    previous.coreProxyMaxActiveStreams != settings.coreProxyMaxActiveStreams
                val rangeCacheWarning = if (cacheConfigChanged) {
                    val activeLab = player.playbackLabStore.state.value.configFor(settings.activeNetworkIsWifi).normalized()
                    applyCoreNativeCacheConfig(activeLab).exceptionOrNull()?.let {
                        "Core Range 缓存设置失败（${it.javaClass.simpleName}）"
                    }.orEmpty()
                } else mutableState.value.coreRangeCacheWarning
                mutableState.value = mutableState.value.copy(
                    playbackSettings = settings,
                    coreRangeCacheWarning = rangeCacheWarning,
                )
                player.setSpeed(settings.speed)
                val prewarmChanged = previous == null ||
                    previous.activeNetworkIsWifi != settings.activeNetworkIsWifi ||
                    previous.prewarmEnabled != settings.prewarmEnabled ||
                    previous.warmupFirstFrameEnabled != settings.warmupFirstFrameEnabled ||
                    previous.resourcePrewarmDepth != settings.resourcePrewarmDepth ||
                    previous.resourcePrewarmDelaySeconds != settings.resourcePrewarmDelaySeconds ||
                    previous.preferredVariantLabel != settings.preferredVariantLabel
                if (prewarmChanged) {
                    if (!settings.prewarmEnabled || !settings.warmupFirstFrameEnabled || settings.resourcePrewarmDepth == 0) {
                        player.snapshot.value.warmupKey.takeIf { it.isNotBlank() }?.let(player::discardIfBound)
                    }
                    resourcePrewarmTargetKey = ""
                    ensureWindow()
                }
                val queueConfigChanged = previous == null ||
                    previous.activeNetworkIsWifi != settings.activeNetworkIsWifi ||
                    previous.autoplay != settings.autoplay ||
                    previous.seamlessQueueEnabled != settings.seamlessQueueEnabled ||
                    previous.queueLeadSeconds != settings.queueLeadSeconds ||
                    previous.preferredVariantLabel != settings.preferredVariantLabel
                val session = mutableFullscreenPlayback.value
                if (session != null && queueConfigChanged) {
                    if (!settings.autoplay || !settings.seamlessQueueEnabled || mutableState.value.stopAtEndOfEpisode) {
                        if (mobileQueueLazy.isInitialized()) mobileQueue.cancelPendingQueue()
                    } else {
                        mobileQueue.startTracking(
                            session.card, session.detail, session.episodeIndex, session.logicalKey, session.media,
                            enabled = true,
                        )
                    }
                }
            }
        }
        viewModelScope.launch {
            player.snapshot.collect { snapshot ->
                mutableState.value = mutableState.value.copy(playerSnapshot = snapshot)
                // A notification/headset play request is authoritative even if the fullscreen session was pending.
                if (appInBackground && snapshot.activeIsPlaying) {
                    appInBackground = false
                    resumeFullscreenOnReturn = false
                    backgroundPausedStreamId = ""
                }
                if (snapshot.activeState == androidx.media3.common.Player.STATE_ENDED) {
                    maybeAdvanceFullscreenOnEnded(snapshot.activeKey)
                } else {
                    // A replay of the same logical episode must leave ENDED before its next end may advance.
                    val currentKey = mutableFullscreenPlayback.value?.logicalKey.orEmpty()
                    if (currentKey.isNotBlank() && snapshot.activeKey == currentKey && endedFullscreenKey == currentKey) {
                        endedFullscreenKey = ""
                    }
                }
            }
        }
        viewModelScope.launch {
            player.uiState.collect { playbackState ->
                val currentKey = mutableState.value.cards.getOrNull(mutableState.value.currentIndex)?.hardKey
                val recovered = playbackState.errorMessage.isBlank() &&
                    playbackState.status == PlaybackStatus.PLAYING &&
                    !currentKey.isNullOrBlank() && currentKey == player.activeKey()
                mutableState.value = mutableState.value.copy(
                    availableVariants = playbackState.availableVariants,
                    selectedVariantLabel = playbackState.variantTitle,
                    playbackError = when {
                        playbackState.errorMessage.isNotBlank() -> playbackState.errorMessage
                        recovered -> ""
                        else -> mutableState.value.playbackError
                    },
                )
            }
        }
    }

    private fun fullscreenOwnsPlaybackSurface(): Boolean =
        mutableFullscreenPlayback.value != null ||
            fullscreenJob?.isActive == true ||
            loadDetailJob?.isActive == true

    fun hasActiveOrPendingFullscreen(): Boolean = fullscreenOwnsPlaybackSurface()

    fun refresh(resetPool: Boolean = false) {
        feedRefreshJob?.cancel()
        val generation = ++feedRefreshGeneration
        val requestedChannel = selectedChannel
        loadMoreJob?.cancel()
        ++loadMoreGeneration
        loadMoreInProgress = false
        if (mutableState.value.cards.isEmpty()) restoreCachedSnapshot(requestedChannel)
        feedRefreshJob = viewModelScope.launch {
            val inFullscreenBefore = fullscreenOwnsPlaybackSurface()
            mutableState.value = mutableState.value.copy(
                loading = true,
                error = "",
                playbackError = if (inFullscreenBefore) mutableState.value.playbackError else "",
                danmaku = if (inFullscreenBefore) mutableState.value.danmaku else emptyList(),
            )
            try {
                awaitLibraryReady()
                if (resetPool) runCatching { gateway.resetNetworkPool() }
                val page = catalog.discoverPage(requestedChannel)
                if (generation != feedRefreshGeneration || requestedChannel != selectedChannel) return@launch
                val visibleItems = page.items.filter { it.hardKey !in libraryStore.notInterestedWorkIds.value }
                persistHomeSnapshot(requestedChannel, visibleItems, 0)
                val inFullscreen = fullscreenOwnsPlaybackSurface()
                if (!inFullscreen) {
                    val activeKey = player.activeKey()
                    if (activeKey.isNotBlank()) player.stopActiveIfBound(activeKey)
                }
                releaseEverythingExcept(emptySet())
                mutableState.value = mutableState.value.copy(
                    cards = visibleItems,
                    selectedChannel = requestedChannel,
                    currentIndex = 0,
                    listRevision = mutableState.value.listRevision + 1L,
                    loading = false,
                    error = if (visibleItems.isEmpty()) "当前频道暂无可展示的短剧。" else "",
                    playbackError = if (inFullscreen) mutableState.value.playbackError else "",
                    danmaku = if (inFullscreen) mutableState.value.danmaku else emptyList(),
                    cursor = page.cursor,
                    hasMore = page.hasMore && page.cursor.isNotBlank(),
                )
                ensureWindow()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (generation == feedRefreshGeneration && requestedChannel == selectedChannel) {
                    mutableState.value = mutableState.value.copy(
                        loading = false,
                        error = "目录加载失败（" + safeCatalogFailureSummary(error) + "）",
                    )
                }
            }
        }
    }

    fun setChannel(channel: String) {
        val normalized = channel.trim().takeIf { it in setOf("推荐", "真人剧", "漫剧", "找剧") } ?: "推荐"
        if (normalized == selectedChannel) return
        selectedChannel = normalized
        val cached = homeFeedSnapshotCache.restoreSnapshot(
            normalized, playbackLabStore.activeConfig.homeColdStartCacheModeId,
        )
        restoreHomeFeedDetails(cached.details)
        mutableState.value = mutableState.value.copy(
            cards = cached.cards,
            selectedChannel = normalized,
            currentIndex = 0,
            listRevision = mutableState.value.listRevision + 1L,
            loading = true,
            error = "",
            cursor = "",
            hasMore = false,
            danmaku = emptyList(),
        )
        ensureWindow()
        refresh()
    }

    fun loadDifferentBatch() {
        val snapshot = mutableState.value
        val cursor = snapshot.cursor
        if (!snapshot.hasMore || cursor.isBlank()) {
            refresh()
            return
        }
        feedRefreshJob?.cancel()
        val generation = ++feedRefreshGeneration
        val requestedChannel = selectedChannel
        loadMoreJob?.cancel()
        ++loadMoreGeneration
        loadMoreInProgress = false
        feedRefreshJob = viewModelScope.launch {
            val inFullscreenBefore = fullscreenOwnsPlaybackSurface()
            mutableState.value = mutableState.value.copy(
                loading = true,
                error = "",
                danmaku = if (inFullscreenBefore) mutableState.value.danmaku else emptyList(),
            )
            try {
                awaitLibraryReady()
                val page = catalog.discoverPage(requestedChannel, cursor)
                if (generation != feedRefreshGeneration || requestedChannel != selectedChannel) return@launch
                val visibleItems = page.items.filter { it.hardKey !in libraryStore.notInterestedWorkIds.value }
                persistHomeSnapshot(requestedChannel, visibleItems, 0)
                val inFullscreen = fullscreenOwnsPlaybackSurface()
                if (!inFullscreen) {
                    val activeKey = player.activeKey()
                    if (activeKey.isNotBlank()) player.stopActiveIfBound(activeKey)
                }
                releaseEverythingExcept(emptySet())
                mutableState.value = mutableState.value.copy(
                    cards = visibleItems,
                    currentIndex = 0,
                    listRevision = mutableState.value.listRevision + 1L,
                    loading = false,
                    error = if (visibleItems.isEmpty()) "没有更多内容，刷新试试。" else "",
                    playbackError = if (inFullscreen) mutableState.value.playbackError else "",
                    danmaku = if (inFullscreen) mutableState.value.danmaku else emptyList(),
                    cursor = page.cursor,
                    hasMore = page.hasMore && page.cursor.isNotBlank(),
                )
                ensureWindow()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (generation == feedRefreshGeneration && requestedChannel == selectedChannel) {
                    mutableState.value = mutableState.value.copy(
                        loading = false,
                        error = "换一批失败（" + safeCatalogFailureSummary(error) + "）",
                    )
                }
            }
        }
    }

    fun onPageSettled(index: Int) {
        if (fullscreenOwnsPlaybackSurface() || !feedVisible) return
        val snapshot = mutableState.value
        if (snapshot.cards.isEmpty()) return
        val nextIndex = index.coerceIn(0, snapshot.cards.lastIndex)
        val card = snapshot.cards[nextIndex]
        val wasPromoted = player.promoteWarmupIfMatches(card.hardKey)
        mutableState.value = snapshot.copy(currentIndex = nextIndex, playbackError = "", danmaku = emptyList())
        preparedByKey[card.hardKey]?.let { loadDanmakuForMedia(card, it.media) }
        if (!wasPromoted) {
            val previousActiveKey = player.activeKey()
            if (previousActiveKey.isNotBlank() && previousActiveKey != card.hardKey) {
                player.stopActiveIfBound(previousActiveKey)
            }
            preparedByKey[card.hardKey]?.let { prepared ->
                textureByKey[card.hardKey]?.let { texture ->
                    player.bindTextureForKey(card.hardKey, texture)
                    if (!player.isActiveBinding(card.hardKey, prepared.media.streamId)) {
                        player.startActive(card.hardKey, prepared.media, prepared.resumePositionMs)
                    }
                    cleanupOutsideWindow()
                }
            }
        }
        ensureWindow()
        maybeLoadMore()
    }

    fun onTextureAvailable(card: WorkCardV2, texture: TextureView, isCurrent: Boolean, isNext: Boolean) {
        textureByKey[card.hardKey] = texture
        if (fullscreenOwnsPlaybackSurface() || !feedVisible) return
        player.bindTextureForKey(card.hardKey, texture)
        if (isCurrent) {
            preparedByKey[card.hardKey]?.let { prepared ->
                if (mutableState.value.cards.getOrNull(mutableState.value.currentIndex)?.hardKey == card.hardKey &&
                    !player.isActiveBinding(card.hardKey, prepared.media.streamId)
                ) {
                    player.startActive(card.hardKey, prepared.media, prepared.resumePositionMs)
                    cleanupOutsideWindow()
                }
            }
        } else if (
            isNext && player.supportsWarmup &&
            libraryStore.playbackSettings.value.prewarmEnabled &&
            libraryStore.playbackSettings.value.warmupFirstFrameEnabled &&
            playbackLabStore.activeConfig.homeFeedPrewarmEnabled &&
            libraryStore.playbackSettings.value.resourcePrewarmDepth > 0
        ) {
            preparedByKey[card.hardKey]?.let { prepared -> player.prepareWarmup(card.hardKey, prepared.media, prepared.resumePositionMs) }
        }
    }

    fun onTextureReleased(card: WorkCardV2, texture: TextureView) {
        if (textureByKey[card.hardKey] === texture) textureByKey.remove(card.hardKey)
        player.detachTexture(texture)
    }

    fun togglePlayback() = player.togglePlayback()

    fun pauseFeedPlayback() = player.pausePlayback()

    fun resumeFeedPlayback() = player.resumePlayback()

    fun cycleQuality() {
        val snapshot = mutableState.value
        val options = snapshot.availableVariants
        if (options.size < 2) return
        val currentIndex = options.indexOf(snapshot.selectedVariantLabel)
        val next = options[(currentIndex + 1).mod(options.size)]
        player.switchVariant(next)
    }

    fun toggleFavorite(card: WorkCardV2) {
        viewModelScope.launch {
            awaitLibraryReady()
            val existing = libraryStore.records.value[card.hardKey]
            libraryStore.upsert(
                (existing ?: LibraryRecord(workId = card.hardKey, title = card.title)).copy(
                    title = card.title,
                    coverUrl = card.coverUrl,
                    episodeCount = card.episodeCount,
                    isFavorite = !(existing?.isFavorite ?: false),
                    updatedAtMs = System.currentTimeMillis(),
                )
            )
        }
    }

    fun toggleFollowing(card: WorkCardV2) {
        viewModelScope.launch {
            awaitLibraryReady()
            val existing = libraryStore.records.value[card.hardKey]
            libraryStore.setFollowing(
                workId = card.hardKey,
                title = card.title,
                following = !(existing?.isFollowing ?: false),
                coverUrl = card.coverUrl,
                episodeCount = card.episodeCount,
            )
        }
    }

    fun markNotInterested(card: WorkCardV2) {
        viewModelScope.launch {
            awaitLibraryReady()
            if (libraryStore.records.value[card.hardKey] == null) {
                libraryStore.upsert(
                    LibraryRecord(
                        workId = card.hardKey,
                        title = card.title,
                        coverUrl = card.coverUrl,
                        episodeCount = card.episodeCount,
                        updatedAtMs = System.currentTimeMillis(),
                    )
                )
            }
            libraryStore.setNotInterested(card.hardKey, true)
            val snapshot = mutableState.value
            val remaining = snapshot.cards.filterNot { it.hardKey == card.hardKey }
            val nextIndex = snapshot.currentIndex.coerceAtMost((remaining.size - 1).coerceAtLeast(0))
            mutableState.value = snapshot.copy(cards = remaining, currentIndex = nextIndex, playbackError = "", danmaku = emptyList())
            preparingByKey.remove(card.hardKey)?.cancel()
            player.stopActiveIfBound(card.hardKey)
            player.discardIfBound(card.hardKey)
            preparedByKey.remove(card.hardKey)?.let { prepared ->
                viewModelScope.launch { runCatching { player.releaseMediaStream(prepared.media.streamId) } }
            }
            ensureWindow()
        }
    }

    fun toggleEpisodeWatched(card: WorkCardV2, index: Int, watched: Boolean) {
        viewModelScope.launch {
            awaitLibraryReady()
            libraryStore.setEpisodeWatched(card.hardKey, card.title, index, watched, card.coverUrl, card.episodeCount)
        }
    }

    fun addSearchHistory(query: String) {
        viewModelScope.launch { libraryStore.addSearchHistory(query) }
    }

    fun toggleFavoriteFromSaved(card: WorkCardV2) = toggleFavorite(card)

    fun clearPlaybackError() {
        if (mutableState.value.playbackError.isNotBlank()) {
            mutableState.value = mutableState.value.copy(playbackError = "")
        }
    }

    /** Clears pre-resolved feed streams but leaves the active playback stream untouched. */
    fun clearPrewarmedResources() {
        cancelFeedPrefetchJobs()
        mediaPrefetchJobs.values.forEach { it.cancel() }
        mediaPrefetchJobs.clear()
        starterPersistJobs.values.forEach { it.cancel() }
        starterPersistJobs.clear()
        val snapshot = mutableState.value
        val currentKey = if (mutableFullscreenPlayback.value == null) {
            snapshot.cards.getOrNull(snapshot.currentIndex)?.hardKey
        } else null
        player.snapshot.value.warmupKey.takeIf { it.isNotBlank() && it != currentKey }
            ?.let(player::discardIfBound)
        releaseEverythingExcept(setOfNotNull(currentKey))
    }

    fun seekFeed(positionMs: Long) = player.seekTo(positionMs)
    fun setFeedScrubbing(scrubbing: Boolean) = player.setScrubbingSeekMode(scrubbing)
    fun currentPlaybackPositionMs(): Long = player.currentPositionMs()
    fun isPlayingFeed(cardKey: String): Boolean = player.activeKey() == cardKey && player.uiState.value.isPlaying
    fun hasCachedFeedStartBytes(workId: String): Boolean = player.hasCachedWorkStartBytes(workId)

    fun retrySelected() {
        val card = mutableState.value.cards.getOrNull(mutableState.value.currentIndex) ?: return
        val key = card.hardKey
        val pending = preparingByKey.remove(key)
        pending?.cancel()
        val previous = preparedByKey.remove(key)
        if (previous != null) {
            player.stopActiveIfBound(key)
            player.discardIfBound(key)
        }
        mutableState.value = mutableState.value.copy(playbackError = "")
        viewModelScope.launch {
            pending?.join()
            if (previous != null) runCatching { player.releaseMediaStream(previous.media.streamId) }
            if (mutableState.value.cards.getOrNull(mutableState.value.currentIndex)?.hardKey == key) {
                requestPrepared(card)
            }
        }
    }

    fun flushLibraryForBackground() {
        viewModelScope.launch {
            runCatching {
                awaitLibraryReady()
                val full = mutableFullscreenPlayback.value
                val currentPosition = player.position.value
                if (full != null && player.isActiveBinding(full.logicalKey, full.media.streamId) &&
                    currentPosition.episodeId == full.media.episodeId && currentPosition.positionMs > 0L
                ) {
                    persistProgress(full.card, full.episode, currentPosition.positionMs)
                }
                // Deliberately do not flush the current home-feed preview into watch history.
                libraryStore.flushNow()
            }
        }
    }

    /** Persists active progress to LibraryStoreV2 first, then flushes the session snapshot in order. */
    fun flushLibraryAndSessionForBackground(
        sessionStore: MobileSessionStoreV2,
        sessionSnapshot: MobileSessionV2?,
        followUpStore: com.beixiaoguo.domain.v2.FollowUpStoreV2? = null,
    ) {
        viewModelScope.launch {
            runCatching {
                awaitLibraryReady()
                val full = mutableFullscreenPlayback.value
                val currentPosition = player.position.value
                if (full != null && player.isActiveBinding(full.logicalKey, full.media.streamId) &&
                    currentPosition.episodeId == full.media.episodeId && currentPosition.positionMs > 0L
                ) {
                    runCatching {
                        persistProgress(full.card, full.episode, currentPosition.positionMs)
                    }
                }
            }
            // Attempt each durable store independently: one corrupt/write-failing store must not
            // prevent the follow-up notice state or fullscreen session snapshot from being flushed.
            runCatching { libraryStore.flushNow() }
            runCatching { followUpStore?.flushNow() }
            if (sessionSnapshot != null) {
                runCatching { sessionStore.flushNow(sessionSnapshot) }
            }
        }
    }

    /** Cancels any in-flight cold-start restore or detail/fullscreen playback load. */
    fun cancelPendingFullscreenLoad() {
        loadDetailJob?.cancel()
        loadDetailJob = null
        fullscreenJob?.cancel()
        fullscreenJob = null
        fullscreenGeneration++
    }

    /** Mirrors V1 Player.playing so background pause never overwrites the intended resume state. */
    fun isFullscreenEffectivelyPlaying(): Boolean = when {
        !hasActiveOrPendingFullscreen() -> false
        appInBackground -> resumeFullscreenOnReturn
        fullscreenJob?.isActive == true -> !pendingFullscreenStartPaused
        else -> player.uiState.value.isPlaying || player.uiState.value.status == PlaybackStatus.BUFFERING
    }

    fun onFullscreenBackgrounded() {
        appInBackground = true
        val session = mutableFullscreenPlayback.value
        val pendingAutoPlay = (fullscreenJob?.isActive == true || loadDetailJob?.isActive == true) &&
            !pendingFullscreenStartPaused
        val activePlaying = session != null &&
            (player.uiState.value.isPlaying || player.uiState.value.status == PlaybackStatus.BUFFERING)
        if (activePlaying || pendingAutoPlay) {
            resumeFullscreenOnReturn = true
            backgroundPausedStreamId = session?.media?.streamId.orEmpty()
        } else {
            resumeFullscreenOnReturn = false
            backgroundPausedStreamId = ""
        }
        player.pauseForBackground()
    }

    fun onAppReturnedToForeground(suppressAutoResume: Boolean = false) {
        val shouldResume = !suppressAutoResume && appInBackground && resumeFullscreenOnReturn
        val expectedStreamId = backgroundPausedStreamId
        appInBackground = false
        resumeFullscreenOnReturn = false
        backgroundPausedStreamId = ""
        val session = mutableFullscreenPlayback.value
        if (shouldResume && session != null &&
            (expectedStreamId.isBlank() || session.media.streamId == expectedStreamId)
        ) {
            player.resumePlayback()
        }
    }

    override fun isFullscreenSessionActive(): Boolean = mutableFullscreenPlayback.value != null

    override fun hasNextEpisode(): Boolean {
        val session = mutableFullscreenPlayback.value ?: return false
        return ((session.episodeIndex + 1) until session.detail.episodes.size)
            .any { session.detail.episodes[it].playable }
    }

    override fun hasPreviousEpisode(): Boolean {
        val session = mutableFullscreenPlayback.value ?: return false
        return (session.episodeIndex - 1 downTo 0)
            .any { session.detail.episodes[it].playable }
    }

    override fun stepEpisode(delta: Int) {
        val session = mutableFullscreenPlayback.value ?: return
        val target = if (delta > 0) {
            ((session.episodeIndex + 1) until session.detail.episodes.size)
                .firstOrNull { session.detail.episodes[it].playable }
        } else {
            (session.episodeIndex - 1 downTo 0)
                .firstOrNull { session.detail.episodes[it].playable }
        } ?: return
        playEpisodeFromFullscreen(target)
    }

    fun startFullscreenPlayback(
        card: WorkCardV2,
        detail: WorkDetailV2,
        episodeIndex: Int,
        resumePositionMs: Long = 0L,
        cancelDetailLoad: Boolean = true,
        startPaused: Boolean = false,
    ) {
        rememberHomeFeedDetail(card.hardKey, detail)
        val episode = detail.episodes.getOrNull(episodeIndex) ?: return
        if (!episode.playable) return
        val previous = mutableFullscreenPlayback.value
        val previousPositionMs = if (previous != null &&
            player.isActiveBinding(previous.logicalKey, previous.media.streamId)
        ) player.currentPositionMs() else 0L
        val enteringFullscreenFromFeed = previous == null
        player.pauseForBackground()
        cancelFeedPrefetchJobs()
        if (enteringFullscreenFromFeed) releaseHomeFeedPlaybackResourcesForFullscreenEntry()
        if (mobileQueueLazy.isInitialized()) mobileQueue.cancelPendingQueue()
        fullscreenJob?.cancel()
        if (cancelDetailLoad) {
            loadDetailJob?.cancel()
            loadDetailJob = null
        }
        val generation = ++fullscreenGeneration
        pendingFullscreenStartPaused = startPaused
        mutableState.value = mutableState.value.copy(
            stopAtEndOfEpisode = false,
            fullscreenNotice = "",
            failedFullscreenEpisodeIndex = null,
            danmaku = emptyList(),
        )
        player.playback.updateUiState { it.copy(errorMessage = "") }
        val intendedPositionMs = resumePositionMs.coerceAtLeast(0L)
        player.playback.publishPosition(
            com.beixiaoguo.player.v2.PlaybackPosition(
                episodeId = episode.id,
                positionMs = intendedPositionMs,
                bufferedPositionMs = intendedPositionMs,
                durationMs = episode.durationMs.coerceAtLeast(0L),
            )
        )
        fullscreenJob = viewModelScope.launch {
            var resolved: PreparedMediaStream? = null
            try {
                awaitLibraryReady()
                if (previous != null && previousPositionMs > 0L) {
                    persistProgress(previous.card, previous.episode, previousPositionMs)
                }
                val playbackSettings = libraryStore.playbackSettings.value
                val preferred = playbackSettings.preferredVariantLabel.trim()
                val requestedQuality = preferred.substringBefore(" · ").trim()
                val artworkDeferred = async(Dispatchers.IO) { loadLockScreenArtworkBytes(card.coverUrl) }
                val media = player.prepareEpisodePreferred(
                    episodeId = episode.id,
                    preferredQuality = requestedQuality,
                    contentType = episode.contentType,
                )
                media.setCacheScope(card.hardKey, episode.index)
                media.setDisplayMetadata(
                    title = card.title,
                    subtitle = "第 ${episode.index + 1} 集",
                    artworkUrl = card.coverUrl,
                    artworkJpegBytes = withTimeoutOrNull(300L) { artworkDeferred.await() },
                )
                resolved = media
                if (generation != fullscreenGeneration) {
                    if (!isMediaStreamInUse(media.streamId)) runCatching { player.releaseMediaStream(media.streamId) }
                    return@launch
                }
                val previousActiveKey = player.activeKey()
                val previousSession = previous
                val keepFeedSurface = previousSession?.seamlessFromFeed == true &&
                    previousSession.feedCardKey == card.hardKey &&
                    player.isActiveBinding(previousSession.logicalKey, previousSession.media.streamId)
                val logicalKey = "mobile:" + card.hardKey + "#" + episode.id
                if (keepFeedSurface) player.aliasTextureKey(previousSession!!.logicalKey, logicalKey)
                if (previousActiveKey.isNotBlank()) player.stopActiveIfBound(previousActiveKey)
                player.setSpeed(playbackSettings.speed)
                // Resolve quietly when the user backgrounds the app before this episode becomes playable.
                val deferUntilForeground = appInBackground && !startPaused
                if (deferUntilForeground) {
                    resumeFullscreenOnReturn = true
                    backgroundPausedStreamId = media.streamId
                }
                val effectiveAutoPlay = !startPaused && !deferUntilForeground
                player.startActive(logicalKey, media, resumePositionMs.coerceAtLeast(0L), autoPlay = effectiveAutoPlay)
                // The former feed active stream was intentionally kept alive while the new
                // full-screen stream resolved. Now the binding has switched, release its proxy.
                if (enteringFullscreenFromFeed) releaseEverythingExcept(emptySet())
                val preferredIncludesVariantDetails = preferred.contains(" · ")
                val alreadyMatchesPreferred = preferred.isBlank() ||
                    media.variantLabel.equals(preferred, ignoreCase = true) ||
                    (!preferredIncludesVariantDetails && media.definition.equals(requestedQuality, ignoreCase = true))
                val matchedVariant = if (preferred.isNotBlank() && !alreadyMatchesPreferred) {
                    media.variants.firstOrNull {
                        it.label.equals(preferred, ignoreCase = true) ||
                            it.definition.equals(preferred, ignoreCase = true) ||
                            it.quality.equals(preferred, ignoreCase = true)
                    }
                } else null
                val session = MobileEpisodeSessionV2(
                    card = card,
                    detail = detail,
                    episodeIndex = episodeIndex,
                    logicalKey = logicalKey,
                    media = media,
                    resumePositionMs = resumePositionMs.coerceAtLeast(0L),
                    seamlessFromFeed = keepFeedSurface,
                    feedCardKey = if (keepFeedSurface) previousSession!!.feedCardKey else "",
                    startPaused = !effectiveAutoPlay,
                )
                mutableFullscreenPlayback.value = session
                onNavigationStateChanged()
                scheduleMediaPrefetch(card, detail, episodeIndex, media.streamId)
                mutableState.value = mutableState.value.copy(playbackError = "")
                if (matchedVariant != null && matchedVariant.label != media.variantLabel) {
                    player.switchVariant(matchedVariant.label)
                }
                if (previous != null && previous.media.streamId != media.streamId) {
                    player.forgetMediaStreamRecord(previous.media.streamId)
                    runCatching { player.releaseMediaStream(previous.media.streamId) }
                }
                resolved = null
                loadDanmakuForMedia(card, media)
                mobileQueue.startTracking(
                    card, detail, episodeIndex, logicalKey, media,
                    enabled = libraryStore.playbackSettings.value.autoplay &&
                        libraryStore.playbackSettings.value.seamlessQueueEnabled,
                )
            } catch (cancelled: CancellationException) {
                resolved?.let { stream ->
                    if (!isMediaStreamInUse(stream.streamId)) {
                        withContext(NonCancellable) { runCatching { player.releaseMediaStream(stream.streamId) } }
                    }
                }
                throw cancelled
            } catch (error: Exception) {
                resolved?.let { stream ->
                    if (!isMediaStreamInUse(stream.streamId)) runCatching { player.releaseMediaStream(stream.streamId) }
                }
                if (generation == fullscreenGeneration) {
                    val summary = "正片起播失败（" + safeCatalogFailureSummary(error) + "）"
                    mutableState.value = mutableState.value.copy(
                        playbackError = summary,
                        failedFullscreenEpisodeIndex = episodeIndex,
                    )
                    player.playback.updateUiState {
                        it.copy(status = PlaybackStatus.FAILED, isPlaying = false, errorMessage = summary)
                    }
                }
            }
        }
    }

    /** Stop the home feed whenever another tab or the detail/player surface owns the UI. */
    fun onFeedVisibilityChanged(visible: Boolean) {
        feedVisible = visible
        if (!visible) cancelFeedPrefetchJobs()
        if (fullscreenOwnsPlaybackSurface()) return
        if (!visible) {
            feedWasPlayingBeforeHidden = player.uiState.value.isPlaying ||
                player.uiState.value.status == PlaybackStatus.BUFFERING
            player.pauseForBackground()
        } else {
            val snapshot = mutableState.value
            val currentCard = snapshot.cards.getOrNull(snapshot.currentIndex)
            val activeKey = player.activeKey()
            if (feedWasPlayingBeforeHidden && currentCard != null && activeKey == currentCard.hardKey) {
                player.resumePlayback()
            }
            // Visibility changes cancel delayed prewarm jobs; recreate the resource window
            // even when the active player could resume without resolving the current item.
            if (currentCard != null) ensureWindow()
            feedWasPlayingBeforeHidden = false
        }
    }

    /** Receives protocol-v1 handoff; replies success only after the requested episode is actually playing. */
    suspend fun acceptHandoff(request: HandoffPlayRequestV2): HandoffPlayReplyV2 {
        return try {
            // A handoff supersedes an earlier catalog detail request before network waits.
            withContext(Dispatchers.Main.immediate) {
                loadDetailJob?.cancel()
                loadDetailJob = null
            }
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
                mutableState.value = mutableState.value.copy(playbackError = "")
                startFullscreenPlayback(card, detail, index, request.positionMs.coerceAtLeast(0L))
                expectedGeneration = fullscreenGeneration
            }
            repeat(150) {
                delay(200L)
                val outcome = withContext(Dispatchers.Main.immediate) {
                    if (fullscreenGeneration != expectedGeneration) {
                        return@withContext HandoffPlayReplyV2(false, "failed", "接力播放已被新操作替代")
                    }
                    val session = mutableFullscreenPlayback.value
                    if (session?.card?.id == card.id && session.episode.id == episode.id &&
                        player.isActiveBinding(session.logicalKey, session.media.streamId) &&
                        player.isActuallyPlaying() &&
                        (player.snapshot.value.activeFirstFrameRendered || session.media.width <= 0 || session.media.height <= 0)
                    ) return@withContext HandoffPlayReplyV2(true, "playing", "已开始播放")
                    val playerError = player.uiState.value.errorMessage.ifBlank { mutableState.value.playbackError }
                    if (playerError.isNotBlank()) {
                        return@withContext HandoffPlayReplyV2(false, "failed", playerError.take(200))
                    }
                    null
                }
                if (outcome != null) return outcome
            }
            HandoffPlayReplyV2(false, "failed", "手机未能在时限内进入实际播放态")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            HandoffPlayReplyV2(false, "failed", "接力失败：" + safeCatalogFailureSummary(error))
        }
    }

    fun closeFullscreenPlayback(allowHandBackToFeed: Boolean = false) {
        fullscreenJob?.cancel()
        loadDetailJob?.cancel()
        loadDetailJob = null
        fullscreenGeneration += 1L
        if (mobileQueueLazy.isInitialized()) mobileQueue.cancelPendingQueue()
        mutableState.value = mutableState.value.copy(
            stopAtEndOfEpisode = false,
            fullscreenNotice = "",
            failedFullscreenEpisodeIndex = null,
            danmaku = emptyList(),
        )
        val session = mutableFullscreenPlayback.value
        if (session == null) {
            player.clearSlotTextures()
            return
        }
        val lastPositionMs = if (player.isActiveBinding(session.logicalKey, session.media.streamId)) {
            player.currentPositionMs()
        } else 0L
        val currentFeedCard = mutableState.value.cards.getOrNull(mutableState.value.currentIndex)
        val sharedFeedTexture = textureByKey[session.feedCardKey]
        val canHandBackToFeed = allowHandBackToFeed &&
            session.seamlessFromFeed &&
            sharedFeedTexture != null &&
            currentFeedCard?.hardKey == session.feedCardKey &&
            player.isActiveBinding(session.logicalKey, session.media.streamId) &&
            player.rebindActiveKey(session.logicalKey, session.feedCardKey)
        if (canHandBackToFeed) {
            // If the player was rotated into the temporary fullscreen TextureView, restore
            // the still-mounted Feed TextureView before that temporary view is disposed.
            player.bindTextureForKey(session.feedCardKey, requireNotNull(sharedFeedTexture))
        }
        // Drop slot references before Compose releases the temporary fullscreen view.
        player.clearSlotTextures()
        mutableFullscreenPlayback.value = null
        onNavigationStateChanged()
        if (canHandBackToFeed) {
            val feedCard = requireNotNull(currentFeedCard)
            preparedByKey[feedCard.hardKey] = PreparedFeedEpisode(
                card = feedCard,
                episode = session.episode,
                media = session.media,
                resumePositionMs = lastPositionMs,
            )
            viewModelScope.launch {
                if (lastPositionMs > 0L) runCatching {
                    persistProgress(session.card, session.episode, lastPositionMs)
                }
                ensureWindow()
            }
            return
        }
        player.stopActiveIfBound(session.logicalKey)
        player.forgetMediaStreamRecord(session.media.streamId)
        viewModelScope.launch {
            if (lastPositionMs > 0L) runCatching {
                persistProgress(session.card, session.episode, lastPositionMs)
            }
            runCatching { player.releaseMediaStream(session.media.streamId) }
            if (feedVisible) ensureWindow()
        }
    }

    fun activeTextureView(): TextureView? = player.activeTextureView()

    fun reattachSharedFeedTexture(session: MobileEpisodeSessionV2) {
        if (!session.seamlessFromFeed || session.feedCardKey.isBlank()) return
        val texture = textureByKey[session.feedCardKey] ?: return
        player.bindTextureForKey(session.logicalKey, texture)
    }

    fun attachFullscreenTexture(session: MobileEpisodeSessionV2, texture: TextureView) {
        player.bindTextureForKey(session.logicalKey, texture)
        if (!player.isActiveBinding(session.logicalKey, session.media.streamId)) {
            player.startActive(session.logicalKey, session.media, session.resumePositionMs, autoPlay = !session.startPaused)
            player.bindTextureForKey(session.logicalKey, texture)
        }
    }

    fun attachFullscreenSlotTexture(slotId: String, texture: TextureView) =
        player.pool.bindTextureForSlot(slotId, texture)

    fun setDualSlotVisualSwapHandler(handler: ((String) -> Unit)?) {
        player.pool.onActiveSlotVisualSwap = handler
    }

    /** Read the active role synchronously during native dual-slot Z-order updates. */
    fun currentActiveSlotId(): String = player.pool.activeSlot.id

    fun currentWarmupSlotId(): String = player.pool.warmupSlot?.id.orEmpty()

    fun detachFullscreenTexture(texture: TextureView) = player.detachTexture(texture)

    fun toggleFullscreenPlayback() = player.togglePlayback()
    fun pauseFullscreenPlayback() = player.pausePlayback()
    fun resumeFullscreenPlayback() = player.resumePlayback()
    fun isFullscreenPlaying(): Boolean = player.uiState.value.isPlaying

    fun setFullscreenSpeed(speed: Float) {
        val next = speed.coerceIn(0.5f, 5.0f)
        player.setSpeed(next)
        viewModelScope.launch {
            libraryStore.updatePlaybackSettings(libraryStore.playbackSettings.value.copy(speed = next))
        }
    }

    fun setTemporaryFullscreenSpeed(speed: Float) = player.setTemporarySpeed(speed)

    fun setStopAtEndOfEpisode(enabled: Boolean) {
        mutableState.value = mutableState.value.copy(stopAtEndOfEpisode = enabled)
        if (enabled) {
            if (mobileQueueLazy.isInitialized()) mobileQueue.cancelPendingQueue()
        } else {
            val session = mutableFullscreenPlayback.value
            if (session != null && libraryStore.playbackSettings.value.autoplay) {
                mobileQueue.startTracking(session.card, session.detail, session.episodeIndex, session.logicalKey, session.media, enabled = libraryStore.playbackSettings.value.autoplay && libraryStore.playbackSettings.value.seamlessQueueEnabled)
            }
        }
    }

    fun seekFullscreen(positionMs: Long) = player.seekTo(positionMs)
    fun seekFullscreenBy(deltaMs: Long) = player.seekBy(deltaMs)
    fun setScrubbingSeekMode(scrubbing: Boolean) = player.setScrubbingSeekMode(scrubbing)

    fun toggleFullscreenAutoplay() {
        viewModelScope.launch {
            val settings = libraryStore.playbackSettings.value
            val updated = settings.copy(autoplay = !settings.autoplay)
            libraryStore.updatePlaybackSettings(updated)
            val session = mutableFullscreenPlayback.value
            if (!updated.autoplay || mutableState.value.stopAtEndOfEpisode) {
                if (mobileQueueLazy.isInitialized()) mobileQueue.cancelPendingQueue()
            } else if (session != null) {
                mobileQueue.startTracking(
                    session.card, session.detail, session.episodeIndex, session.logicalKey, session.media,
                    enabled = libraryStore.playbackSettings.value.autoplay &&
                        libraryStore.playbackSettings.value.seamlessQueueEnabled,
                )
            }
        }
    }

    fun toggleDanmaku() {
        viewModelScope.launch {
            val settings = libraryStore.playbackSettings.value
            libraryStore.updatePlaybackSettings(settings.copy(danmakuEnabled = !settings.danmakuEnabled))
        }
    }

    fun cycleFullscreenQuality() {
        val session = mutableFullscreenPlayback.value ?: return
        val variants = session.media.variants
        if (variants.size < 2) return
        val index = variants.indexOfFirst { it.label == session.media.variantLabel }.coerceAtLeast(0)
        val label = variants[(index + 1) % variants.size].label
        player.switchVariant(label)
        syncPreferredVariantToLab(label)
        viewModelScope.launch {
            libraryStore.updatePlaybackSettings(libraryStore.playbackSettings.value.copy(preferredVariantLabel = label))
        }
    }

    fun selectFullscreenVariant(label: String) {
        val session = mutableFullscreenPlayback.value ?: return
        if (session.media.variants.none { it.label == label }) return
        player.switchVariant(label)
        syncPreferredVariantToLab(label)
        viewModelScope.launch {
            libraryStore.updatePlaybackSettings(libraryStore.playbackSettings.value.copy(preferredVariantLabel = label))
        }
    }

    private fun syncPreferredVariantToLab(label: String) {
        val normalizedQuality = label.substringBefore(" · ").trim()
        val isWifi = libraryStore.playbackSettings.value.activeNetworkIsWifi
        val currentLab = playbackLabStore.state.value.configFor(isWifi)
        if (!currentLab.preferredVariantLabel.equals(normalizedQuality, ignoreCase = true)) {
            playbackLabStore.update(currentLab.copy(preferredVariantLabel = normalizedQuality), forWifi = isWifi)
        }
    }

    fun playEpisodeFromFullscreen(index: Int) {
        mutableState.value = mutableState.value.copy(
            lastTransitionWasAuto = false,
            stopAtEndOfEpisode = false,
            fullscreenNotice = "",
            failedFullscreenEpisodeIndex = null,
        )
        val session = mutableFullscreenPlayback.value ?: return
        val episode = session.detail.episodes.getOrNull(index) ?: return
        if (!episode.playable) return
        val saved = libraryStore.records.value[session.card.hardKey]
        val savedPosition = if (saved?.lastEpisodeId == episode.id) saved.positionMs else 0L
        val resume = if (savedPosition > 5_000L &&
            (episode.durationMs <= 0L || savedPosition < episode.durationMs - 10_000L)
        ) (savedPosition - 3_000L).coerceAtLeast(0L) else 0L
        startFullscreenPlayback(session.card, session.detail, index, resume)
    }

    fun loadDetailAndStartFullscreen(card: WorkCardV2) {
        // Preserve the active prepared stream when the tapped card is already playing in the feed.
        loadDetailJob?.cancel()
        cancelFeedPrefetchJobs()
        val initialPrepared = preparedByKey[card.hardKey]
        val canHandoffWithoutRestart = initialPrepared != null &&
            player.isActiveBinding(card.hardKey, initialPrepared.media.streamId)
        if (!canHandoffWithoutRestart) player.pauseForBackground()

        loadDetailJob = viewModelScope.launch {
            try {
                awaitLibraryReady()
                val detail = catalog.getSeriesDetailModel(card)
                val livePrepared = preparedByKey[card.hardKey]
                if (livePrepared != null &&
                    player.isActiveBinding(card.hardKey, livePrepared.media.streamId)
                ) {
                    val playingIndex = detail.episodes.indexOfFirst {
                        it.playable && it.id == livePrepared.episode.id
                    }
                    if (playingIndex >= 0) {
                        val logicalKey = "mobile:" + card.hardKey + "#" + livePrepared.episode.id
                        if (player.rebindActiveKey(card.hardKey, logicalKey)) {
                            preparedByKey.remove(card.hardKey)
                            releaseHomeFeedPlaybackResourcesForFullscreenEntry()
                            if (mobileQueueLazy.isInitialized()) mobileQueue.cancelPendingQueue()
                            fullscreenJob?.cancel()
                            fullscreenGeneration++
                            val livePosition = player.currentPositionMs()
                            mutableFullscreenPlayback.value = MobileEpisodeSessionV2(
                                card = card,
                                detail = detail,
                                episodeIndex = playingIndex,
                                logicalKey = logicalKey,
                                media = livePrepared.media,
                                resumePositionMs = livePosition,
                                seamlessFromFeed = true,
                                feedCardKey = card.hardKey,
                            )
                            onNavigationStateChanged()
                            scheduleMediaPrefetch(card, detail, playingIndex, livePrepared.media.streamId)
                            mutableState.value = mutableState.value.copy(
                                playbackError = "",
                                stopAtEndOfEpisode = false,
                                fullscreenNotice = "",
                                failedFullscreenEpisodeIndex = null,
                            )
                            loadDanmakuForMedia(card, livePrepared.media)
                            mobileQueue.startTracking(
                                card, detail, playingIndex, logicalKey, livePrepared.media,
                                enabled = libraryStore.playbackSettings.value.autoplay &&
                        libraryStore.playbackSettings.value.seamlessQueueEnabled,
                            )
                            return@launch
                        }
                    }
                }

                val record = libraryStore.records.value[card.hardKey]
                val index = detail.episodes.indexOfFirst { it.playable && it.id == record?.lastEpisodeId }
                    .takeIf { it >= 0 } ?: detail.episodes.indexOfFirst { it.playable }
                if (index >= 0) {
                    val episode = detail.episodes[index]
                    val savedPosition = if (record?.lastEpisodeId == episode.id) record.positionMs else 0L
                    val livePosition = if (player.activeKey() == card.hardKey) player.currentPositionMs() else 0L
                    val position = maxOf(livePosition, savedPosition)
                    val resume = when {
                        livePosition > 0L -> livePosition
                        position > 5_000L &&
                            (episode.durationMs <= 0L || position < episode.durationMs - 10_000L) ->
                            (position - 3_000L).coerceAtLeast(0L)
                        else -> 0L
                    }
                    startFullscreenPlayback(card, detail, index, resume, cancelDetailLoad = false)
                } else {
                    val summary = "该短剧暂时没有可播放分集。"
                    mutableState.value = mutableState.value.copy(playbackError = summary)
                    if (mutableFullscreenPlayback.value != null) {
                        player.playback.updateUiState {
                            it.copy(status = PlaybackStatus.FAILED, isPlaying = false, errorMessage = summary)
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val summary = "详情加载失败（" + safeCatalogFailureSummary(error) + "）"
                mutableState.value = mutableState.value.copy(playbackError = summary)
                if (mutableFullscreenPlayback.value != null) {
                    player.playback.updateUiState {
                        it.copy(status = PlaybackStatus.FAILED, isPlaying = false, errorMessage = summary)
                    }
                }
            }
        }
    }

    /** Opens fullscreen playback by ID for beixiaoguo:// deep links. */
    fun loadSeriesAndPlay(
        seriesId: String,
        fallbackCard: WorkCardV2? = null,
        episodeIndexOverride: Int? = null,
        startPaused: Boolean = false,
    ) {
        cancelPendingFullscreenLoad()
        loadDetailJob = viewModelScope.launch {
            loadSeriesAndPlaySuspending(seriesId, fallbackCard, episodeIndexOverride, "", 0L, 0L, startPaused)
        }
    }

    /** Keep the cold-start restore gate locked until a play deep link has settled. */
    suspend fun playDeepLinkSeries(
        seriesId: String,
        episodeIndexOverride: Int? = null,
    ): Boolean {
        cancelPendingFullscreenLoad()
        val job = viewModelScope.launch {
            loadSeriesAndPlaySuspending(
                seriesId = seriesId,
                fallbackCard = null,
                episodeIndexOverride = episodeIndexOverride,
                fallbackEpisodeId = "",
                fallbackPositionMs = 0L,
                fallbackSavedAtMs = 0L,
                startPaused = false,
            )
        }
        loadDetailJob = job
        try {
            job.join()
        } catch (cancelled: CancellationException) {
            if (loadDetailJob === job) cancelPendingFullscreenLoad() else job.cancel()
            throw cancelled
        }
        return mutableFullscreenPlayback.value?.card?.id == seriesId
    }

    /**
     * Suspends until saved fullscreen playback has either started or failed.
     * Cancelling the caller immediately cancels both loadDetailJob and fullscreenJob.
     */
    suspend fun restoreSavedFullscreenSession(saved: MobileSessionPlayerV2): Boolean {
        cancelPendingFullscreenLoad()
        val job = viewModelScope.launch {
            loadSeriesAndPlaySuspending(
                seriesId = saved.card.id,
                fallbackCard = saved.card,
                episodeIndexOverride = saved.episodeIndex,
                fallbackEpisodeId = saved.episodeId,
                fallbackPositionMs = saved.positionMs,
                fallbackSavedAtMs = saved.savedAtMs,
                startPaused = !saved.wasPlaying,
            )
        }
        loadDetailJob = job
        try {
            job.join()
        } catch (cancelled: CancellationException) {
            if (loadDetailJob === job) {
                cancelPendingFullscreenLoad()
            } else {
                job.cancel()
            }
            throw cancelled
        }
        return mutableFullscreenPlayback.value?.card?.id == saved.card.id
    }

    private suspend fun loadSeriesAndPlaySuspending(
        seriesId: String,
        fallbackCard: WorkCardV2?,
        episodeIndexOverride: Int?,
        fallbackEpisodeId: String,
        fallbackPositionMs: Long,
        fallbackSavedAtMs: Long,
        startPaused: Boolean,
    ) {
        cancelFeedPrefetchJobs()
        player.pauseForBackground()
        try {
            awaitLibraryReady()
            val record = fallbackCard?.hardKey?.let { libraryStore.records.value[it] }
                ?: libraryStore.records.value.values.firstOrNull { it.workId.endsWith(":$seriesId") }
            val sourceId = fallbackCard?.sourceId
                ?: record?.workId?.substringBefore(':')?.takeIf { it.isNotBlank() }
                ?: "beixiaoguo-core"
            val seed = fallbackCard ?: WorkCardV2(
                id = seriesId,
                title = record?.title.orEmpty().ifBlank { "加载中…" },
                coverUrl = record?.coverUrl.orEmpty(),
                episodeCount = record?.episodeCount ?: 0,
                sourceId = sourceId,
            )
            val detail = catalog.getSeriesDetailModel(seed)
            val index = fallbackEpisodeId.takeIf { it.isNotBlank() }
                ?.let { targetId -> detail.episodes.indexOfFirst { it.playable && it.id == targetId }.takeIf { it >= 0 } }
                ?: episodeIndexOverride?.takeIf { it in detail.episodes.indices && detail.episodes[it].playable }
                ?: detail.episodes.indexOfFirst { it.playable && it.id == record?.lastEpisodeId }.takeIf { it >= 0 }
                ?: detail.episodes.indexOfFirst { it.playable }
            if (index < 0) {
                mutableState.value = mutableState.value.copy(playbackError = "该短剧暂时没有可播放分集。")
                return
            }
            val episode = detail.episodes[index]
            val effectivePosition = resolveRestoredPositionMsV2(
                sessionPositionMs = if (fallbackEpisodeId.isBlank() || fallbackEpisodeId == episode.id) fallbackPositionMs else 0L,
                sessionSavedAtMs = fallbackSavedAtMs,
                libraryPositionMs = record?.positionMs ?: 0L,
                libraryUpdatedAtMs = record?.updatedAtMs ?: 0L,
                libraryEpisodeMatches = record?.lastEpisodeId == episode.id,
            )
            val resume = if (effectivePosition > 5_000L &&
                (episode.durationMs <= 0L || effectivePosition < episode.durationMs - 10_000L)
            ) (effectivePosition - 3_000L).coerceAtLeast(0L) else 0L
            startFullscreenPlayback(detail.card, detail, index, resume, cancelDetailLoad = false, startPaused = startPaused)
            fullscreenJob?.join()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            mutableState.value = mutableState.value.copy(
                playbackError = "详情加载失败（" + safeCatalogFailureSummary(error) + "）",
            )
        }
    }

    /** Uses internal fun secureArtworkUrl() from FeedScreen.kt (same package com.beixiaoguo.mobile.v2). */
    private suspend fun loadLockScreenArtworkBytes(coverUrl: String): ByteArray? {
        val safeUrl = secureArtworkUrl(coverUrl)
        if (safeUrl.isBlank()) return null
        return runCatching {
            val request = coil.request.ImageRequest.Builder(player.applicationContext)
                .data(safeUrl)
                .size(256)
                .allowHardware(false)
                .build()
            val result = coil.Coil.imageLoader(player.applicationContext).execute(request)
            val bitmap = (result.drawable as? BitmapDrawable)?.bitmap ?: return@runCatching null
            ByteArrayOutputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
                out.toByteArray().takeIf { it.size <= PreparedMediaStream.MAX_ARTWORK_BYTES }
            }
        }.getOrNull()
    }

    suspend fun resetNetworkPool() {
        gateway.resetNetworkPool()
    }

    suspend fun runDiagnosticsSelfCheck(onProgress: (String) -> Unit = {}): String {
        val lines = mutableListOf<String>()
        var sampleCard: WorkCardV2? = null
        suspend fun step(name: String, block: suspend () -> String) {
            val start = android.os.SystemClock.elapsedRealtime()
            val result = runCatching { block() }
            val elapsed = (android.os.SystemClock.elapsedRealtime() - start).coerceAtLeast(0L)
            result.fold(
                onSuccess = { detail ->
                    val status = when {
                        detail.startsWith("INFO:") -> "INFO"
                        detail.startsWith("WARN:") -> "WARN"
                        else -> "PASS"
                    }
                    val message = if (status == "PASS") detail else detail.substringAfter(':').trimStart()
                    lines += "[$status] $name (${elapsed}ms): $message"
                },
                onFailure = { lines += "[FAIL] $name (${elapsed}ms): ${it.javaClass.simpleName}: ${it.message.orEmpty().take(120)}" },
            )
        }

        onProgress("1/6 检查双槽播放器状态…")
        step("player_pool") {
            val snap = player.snapshot.value
            val stateName = when (snap.activeState) {
                androidx.media3.common.Player.STATE_IDLE -> "IDLE"
                androidx.media3.common.Player.STATE_BUFFERING -> "BUFFERING"
                androidx.media3.common.Player.STATE_READY -> "READY"
                androidx.media3.common.Player.STATE_ENDED -> "ENDED"
                else -> "UNKNOWN"
            }
            val summary = "activeState=$stateName(${snap.activeState}); activeKeyBound=${snap.activeKey.isNotBlank()}; playWhenReady=${snap.activePlayWhenReady}; activeIsPlaying=${snap.activeIsPlaying}; activeFirstFrame=${snap.activeFirstFrameRendered}; warmupFirstFrame=${snap.warmupFirstFrameRendered}; activeErrorClass=${snap.activeErrorClass.ifBlank { "none" }}; activeErrorCode=${snap.activeErrorCode}"
            when {
                snap.activeErrorClass.isNotBlank() ->
                    "WARN: active player has reported an error; $summary"
                snap.activeKey.isBlank() && snap.activeState == androidx.media3.common.Player.STATE_IDLE ->
                    "INFO: no active playback session; this step observes state and does not start media playback; $summary"
                snap.activeState == androidx.media3.common.Player.STATE_IDLE ->
                    "WARN: an active player binding exists while the player is IDLE; inspect playback start/cleanup; $summary"
                !snap.activeFirstFrameRendered && snap.activeState != androidx.media3.common.Player.STATE_ENDED ->
                    "INFO: no first frame is recorded yet; this is a point-in-time snapshot, not a playback pass; $summary"
                else -> summary
            }
        }
        onProgress("2/6 检查推荐目录与封面字段…")
        step("catalog_discover") {
            val page = catalog.discoverPage("推荐")
            sampleCard = page.items.firstOrNull()
            val emptyCovers = page.items.count { it.coverUrl.isBlank() }
            when {
                page.items.isEmpty() -> "WARN: discovery returned no cards; items=0; emptyCovers=$emptyCovers"
                emptyCovers > 0 -> "WARN: some discovery cards have no cover; items=${page.items.size}; emptyCovers=$emptyCovers"
                else -> "items=${page.items.size}; emptyCovers=$emptyCovers"
            }
        }
        onProgress("3/6 检查热搜榜与搜索词解析…")
        step("hot_search") {
            val raw = catalog.hotSearchJson()
            val parsedBoards = CatalogPayloadParserV2.parseHotBoards(raw)
            if (sampleCard == null) sampleCard = parsedBoards.firstOrNull()?.items?.firstOrNull()?.card
            val boards = parsedBoards.size
            val terms = CatalogPayloadParserV2.parseHotTerms(raw).size
            val schema = CatalogPayloadParserV2.summarizePayloadSchema(raw)
            if (boards == 0 || terms == 0) {
                "WARN: hot-search response is missing boards or terms; boards=$boards; terms=$terms; schema=$schema"
            } else {
                "boards=$boards; terms=$terms; schema=$schema"
            }
        }
        onProgress("4/6 检查搜索联想…")
        step("search_suggestions") {
            val probe = sampleCard?.title?.trim()?.take(2).orEmpty().ifBlank { "总裁" }
            val raw = catalog.searchSuggestionsJson(probe)
            val count = CatalogPayloadParserV2.parseHotTerms(raw, "suggestions").size
            if (count > 0) "probe=$probe; suggestions=$count"
            else "WARN: no search suggestions returned; probe=$probe; suggestions=0; schema=${CatalogPayloadParserV2.summarizePayloadSchema(raw)}"
        }
        onProgress("5/6 检查详情分集解析…")
        step("series_detail") {
            val card = sampleCard
            if (card == null) {
                // Discovery is the upstream dependency for this sample detail check.
                // Do not report a second failure when discovery did not return a card.
                "INFO: skipped because catalog_discover produced no sample card; inspect that step for the root result"
            } else {
                val detail = catalog.getSeriesDetailModel(card)
                val playable = detail.episodes.count { it.playable }
                when {
                    detail.episodes.isEmpty() -> "WARN: series detail contains no episodes; workId=${card.id.take(80)}"
                    playable == 0 -> "WARN: series detail contains no playable episodes; workId=${card.id.take(80)}; episodes=${detail.episodes.size}"
                    else -> "workId=${card.id.take(80)}; episodes=${detail.episodes.size}; playable=$playable"
                }
            }
        }
        onProgress("6/6 检查 Core V2 媒体代理…")
        step("media_proxy") {
            val safe = com.beixiaoguo.player.v2.DiagnosticsSanitizerV2.sanitizeJsonObject(gateway.mediaProxyStatusJson())
            val active = safe.optBoolean("active", false)
            val activeStreams = safe.optInt("active_streams", 0)
            val streamEntries = safe.optJSONArray("streams")?.length() ?: 0
            "INFO: status endpoint and sanitization succeeded; this check does not request media bytes or validate playback; active=$active; active_streams=$activeStreams; streamEntries=$streamEntries; sanitizedStatusLength=${safe.toString().length}"
        }
        return lines.joinToString("\n")
    }

    suspend fun buildDiagnosticsReport(): String {
        val proxyStatus = runCatching { gateway.mediaProxyStatusJson() }
            .getOrElse { "{\"unavailable\":\"" + it.javaClass.simpleName + "\"}" }
        val session = mutableFullscreenPlayback.value
        val poolSnap = player.snapshot.value
        val position = player.position.value
        val metrics = LivePlaybackMetricsV2.snapshot()
        val bufferedAheadMs = (position.bufferedPositionMs - position.positionMs).coerceAtLeast(0L)
        return org.json.JSONObject()
            .put("app", "beixiaoguo-android-v2")
            .put("createdAtMs", System.currentTimeMillis())
            .put("playing", player.uiState.value.isPlaying)
            .put("playbackStatus", player.uiState.value.status.name)
            .put("episodeId", position.episodeId.take(256))
            .put("positionMs", position.positionMs.coerceAtLeast(0L))
            .put("durationMs", position.durationMs.coerceAtLeast(0L))
            .put("decoder", metrics.decoderName.ifBlank { "unknown" }.take(80))
            .put("decoderHardware", metrics.decoderHardware ?: org.json.JSONObject.NULL)
            .put("codec", metrics.videoCodec.ifBlank { player.uiState.value.decoderName }.take(80))
            .put("playbackSpeed", player.activePlaybackSpeed().toDouble())
            .put("bufferedAheadMs", bufferedAheadMs)
            .put("droppedVideoFrames", metrics.droppedFrames)
            .put("rebufferCount", metrics.rebufferCount)
            .put(
                "coreRangeCacheLimitConfiguredBytes",
                effectiveCoreRangeCacheBytes(playbackLabStore.activeConfig),
            )
            .put("coreRangeCacheWarning", mutableState.value.coreRangeCacheWarning)
            .put("memorySnapshot", com.beixiaoguo.player.v2.DebugCrashRecorderV2.currentMemorySnapshot().take(2_000))
            .put(
                "playerPool",
                org.json.JSONObject()
                    .put("dualCore", player.supportsWarmup)
                    .put("activeKeyBound", poolSnap.activeKey.isNotBlank())
                    .put("activePlayWhenReady", poolSnap.activePlayWhenReady)
                    .put("activeIsPlaying", poolSnap.activeIsPlaying)
                    .put("activeErrorClass", poolSnap.activeErrorClass.take(80))
                    .put("activeErrorCode", poolSnap.activeErrorCode)
                    .put(
                        "activePlaybackStateName",
                        when (poolSnap.activeState) {
                            androidx.media3.common.Player.STATE_IDLE -> "IDLE"
                            androidx.media3.common.Player.STATE_BUFFERING -> "BUFFERING"
                            androidx.media3.common.Player.STATE_READY -> "READY"
                            androidx.media3.common.Player.STATE_ENDED -> "ENDED"
                            else -> "UNKNOWN"
                        },
                    )
                    .put("fullscreenSessionPresent", session != null)
                    .put(
                        "fullscreenSessionMatchesActiveBinding",
                        session?.let { player.isActiveBinding(it.logicalKey, it.media.streamId) } ?: false,
                    )
                    .put("activeFirstFrame", poolSnap.activeFirstFrameRendered)
                    .put("warmupState", if (poolSnap.warmupFirstFrameRendered) "ready" else if (poolSnap.warmupKey.isBlank()) "idle" else "warming")
                    .put("lastSwitchLatencyMs", poolSnap.lastSwitchLatencyMs ?: -1L)
                    .put("activePlaybackState", poolSnap.activeState),
            )
            .put("mediaProxyStatus", com.beixiaoguo.player.v2.DiagnosticsSanitizerV2.sanitizeJsonObject(proxyStatus))
            .toString()
            .take(48 * 1024)
    }

    private fun onActiveMediaReplaced(key: String, replacement: PreparedMediaStream) {
        val session = mutableFullscreenPlayback.value
        if (session != null && session.logicalKey == key) {
            if (appInBackground && resumeFullscreenOnReturn &&
                (backgroundPausedStreamId.isBlank() || backgroundPausedStreamId == session.media.streamId)
            ) {
                // Follow the active logical session when a stream is replaced in the background.
                backgroundPausedStreamId = replacement.streamId
            }
            if (mobileQueueLazy.isInitialized()) mobileQueue.cancelPendingQueue()
            val updated = session.copy(media = replacement)
            mutableFullscreenPlayback.value = updated
            if (libraryStore.playbackSettings.value.autoplay && !mutableState.value.stopAtEndOfEpisode) {
                mobileQueue.startTracking(
                    updated.card, updated.detail, updated.episodeIndex, key, replacement,
                    enabled = libraryStore.playbackSettings.value.autoplay &&
                        libraryStore.playbackSettings.value.seamlessQueueEnabled &&
                        !mutableState.value.stopAtEndOfEpisode,
                )
            }
        } else {
            val existing = preparedByKey[key]
            if (existing != null) preparedByKey[key] = existing.copy(media = replacement)
            if (mutableState.value.cards.getOrNull(mutableState.value.currentIndex)?.hardKey == key &&
                player.activeKey() == key
            ) mutableState.value = mutableState.value.copy(playbackError = "")
        }
    }

    private fun onMobileQueueAdvanced(card: WorkCardV2, detail: WorkDetailV2, index: Int, logicalKey: String, media: PreparedMediaStream) {
        val previous = mutableFullscreenPlayback.value
        if (index !in detail.episodes.indices) return
        if (previous != null) {
            viewModelScope.launch {
                persistProgress(card, detail.episodes[index], 0L)
                libraryStore.setEpisodeWatched(
                    previous.card.hardKey, previous.card.title, previous.episodeIndex, true,
                    previous.card.coverUrl, previous.card.episodeCount,
                )
            }
            if (previous.media.streamId != media.streamId) player.forgetMediaStreamRecord(previous.media.streamId)
        } else {
            viewModelScope.launch { persistProgress(card, detail.episodes[index], 0L) }
        }
        player.registerPreparedStream(media)
        val keepFeedSurface = previous?.seamlessFromFeed == true && previous.feedCardKey == card.hardKey
        if (keepFeedSurface) player.aliasTextureKey(previous!!.logicalKey, logicalKey)
        val session = MobileEpisodeSessionV2(
            card = card,
            detail = detail,
            episodeIndex = index,
            logicalKey = logicalKey,
            media = media,
            seamlessFromFeed = keepFeedSurface,
            feedCardKey = if (keepFeedSurface) previous!!.feedCardKey else "",
        )
        mutableFullscreenPlayback.value = session
        onNavigationStateChanged()
        val activePlayer = player.pool.activeSlot.player
        player.playback.publishPosition(
            com.beixiaoguo.player.v2.PlaybackPosition(
                episodeId = media.episodeId,
                positionMs = activePlayer.currentPosition.coerceAtLeast(0L),
                bufferedPositionMs = activePlayer.bufferedPosition.coerceAtLeast(0L),
                durationMs = activePlayer.duration.takeIf { it > 0L } ?: media.durationMs.coerceAtLeast(0L),
            )
        )
        mutableState.value = mutableState.value.copy(
            lastTransitionWasAuto = true,
            playbackError = "",
            fullscreenNotice = "",
            failedFullscreenEpisodeIndex = null,
            danmaku = emptyList(),
        )
        player.playback.updateUiState {
            it.copy(
                status = PlaybackStatus.PLAYING,
                episodeId = media.episodeId,
                variantTitle = media.variantLabel,
                decoderName = media.codec,
                videoWidth = media.width,
                videoHeight = media.height,
                availableVariants = media.variants.map { variant -> variant.label },
                isPlaying = true,
                errorMessage = "",
            )
        }
        viewModelScope.launch {
            delay(120L)
            if (mutableFullscreenPlayback.value?.media?.streamId != media.streamId) return@launch
            scheduleMediaPrefetch(card, detail, index, media.streamId)
            loadDanmakuForMedia(card, media)
        }
        if (libraryStore.playbackSettings.value.autoplay && !mutableState.value.stopAtEndOfEpisode) {
            mobileQueue.startTracking(
                card, detail, index, logicalKey, media,
                enabled = libraryStore.playbackSettings.value.autoplay &&
                    libraryStore.playbackSettings.value.seamlessQueueEnabled &&
                    !mutableState.value.stopAtEndOfEpisode,
            )
        }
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

    private var endedFullscreenKey = ""

    private fun maybeAdvanceFullscreenOnEnded(activeKey: String) {
        val session = mutableFullscreenPlayback.value ?: return
        if (session.logicalKey != activeKey || activeKey.isBlank() || endedFullscreenKey == activeKey) return
        if (!player.snapshot.value.activePlayWhenReady) return
        if (mutableState.value.stopAtEndOfEpisode) {
            endedFullscreenKey = activeKey
            if (mobileQueueLazy.isInitialized()) mobileQueue.cancelPendingQueue()
            mutableState.value = mutableState.value.copy(
                stopAtEndOfEpisode = false,
                fullscreenNotice = "已播放完本集，定时停止生效。",
            )
            return
        }
        if (!libraryStore.playbackSettings.value.autoplay) return
        if (playbackLabStore.activeConfig.transitionModeId == EpisodeTransitionMode.DUAL_RELAY.id &&
            mobileQueueLazy.isInitialized() && mobileQueue.hasPendingRelayFor(activeKey)
        ) return
        endedFullscreenKey = activeKey
        mutableState.value = mutableState.value.copy(lastTransitionWasAuto = true)
        val expectedGeneration = fullscreenGeneration
        viewModelScope.launch {
            val nextIndex = ((session.episodeIndex + 1) until session.detail.episodes.size)
                .firstOrNull { session.detail.episodes[it].playable }
            if (nextIndex != null) {
                startFullscreenPlayback(session.card, session.detail, nextIndex, 0L)
                return@launch
            }
            val seasons = try {
                catalog.getSeriesSeasons(session.card.id)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                emptyList()
            }
            if (fullscreenGeneration != expectedGeneration ||
                mutableFullscreenPlayback.value?.logicalKey != activeKey
            ) return@launch
            val currentSeasonIndex = seasons.indexOfFirst { it.seriesId == session.card.id }
            val nextSeason = if (currentSeasonIndex >= 0) seasons.getOrNull(currentSeasonIndex + 1) else null
            if (nextSeason != null) {
                loadDetailAndStartFullscreen(
                    WorkCardV2(
                        id = nextSeason.seriesId,
                        title = nextSeason.title,
                        coverUrl = nextSeason.coverUrl,
                        episodeCount = nextSeason.episodeCount,
                        sourceId = session.card.sourceId,
                    )
                )
            } else {
                mutableState.value = mutableState.value.copy(fullscreenNotice = "本剧已播放完毕。")
            }
        }
    }

    private fun scheduleMediaPrefetch(
        card: WorkCardV2,
        detail: WorkDetailV2,
        currentIndex: Int,
        currentStreamId: String,
    ) {
        mediaPrefetchJobs.values.forEach { it.cancel() }
        mediaPrefetchJobs.clear()
        val lab = playbackLabStore.activeConfig.normalized()
        if (lab.cacheEngine != com.beixiaoguo.player.v2.CacheEngineMode.DIRECT_RAM ||
            !lab.mediaPrefetchEnabled || lab.mediaPrefetchDepth <= 0
        ) return
        val depth = lab.mediaPrefetchDepth.coerceIn(0, 50)
        val upcoming = detail.episodes.drop(currentIndex + 1)
            .filter { it.playable }
            .take(depth)
        val wantsCrossSeasonPrefetch = upcoming.size < depth && lab.queueCrossSeason
        if (upcoming.isEmpty() && !wantsCrossSeasonPrefetch) return
        val key = "${card.hardKey}#${currentStreamId}"
        val job = viewModelScope.launch {
            delay(lab.delaySeconds.coerceIn(0, 60) * 1_000L)
            suspend fun prefetchOne(targetCardKey: String, episode: EpisodeV2) {
                if (!isActive || mutableFullscreenPlayback.value?.media?.streamId != currentStreamId) return
                if (player.pool.isEpisodeFullyCachedInRam(targetCardKey, episode.index)) return
                var media: PreparedMediaStream? = null
                try {
                    val preferred = libraryStore.playbackSettings.value.preferredVariantLabel.trim()
                    val requestedQuality = preferred.substringBefore(" · ").trim()
                    media = player.prepareEpisodePreferred(
                        episodeId = episode.id,
                        preferredQuality = requestedQuality,
                        contentType = episode.contentType,
                    )
                    media.setCacheScope(targetCardKey, episode.index)
                    val maxBytes = lab.prefetchLimitMiB.coerceAtLeast(0).toLong() * 1024L * 1024L
                    player.pool.prefetchMediaPrefix(media, maxBytes)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Optional prefetch must never interrupt active playback.
                } finally {
                    media?.let { stream ->
                        if (!isMediaStreamInUse(stream.streamId)) {
                            withContext(NonCancellable) {
                                runCatching { player.releaseMediaStream(stream.streamId) }
                            }
                        }
                    }
                }
            }
            for (episode in upcoming) {
                if (!isActive || mutableFullscreenPlayback.value?.media?.streamId != currentStreamId) break
                prefetchOne(card.hardKey, episode)
            }
            if (wantsCrossSeasonPrefetch && isActive &&
                mutableFullscreenPlayback.value?.media?.streamId == currentStreamId
            ) {
                val nextSeason = resolveNextSeasonFirstEpisode(card)
                val firstEpisode = nextSeason?.second?.episodes?.getOrNull(nextSeason.third)
                if (nextSeason != null && firstEpisode != null) {
                    player.pool.retainCrossSeasonCacheWorkId(card.hardKey, nextSeason.first.hardKey)
                    prefetchOne(nextSeason.first.hardKey, firstEpisode)
                }
            }
        }
        mediaPrefetchJobs[key] = job
        job.invokeOnCompletion { mediaPrefetchJobs.remove(key, job) }
    }

    private fun loadDanmakuForMedia(card: WorkCardV2, media: PreparedMediaStream) {
        if (!requestedDanmakuStreams.add(media.streamId)) return
        while (requestedDanmakuStreams.size > 32) requestedDanmakuStreams.remove(requestedDanmakuStreams.first())
        viewModelScope.launch {
            try {
                val raw = gateway.listDanmaku(card.id, media.episodeId, pageSize = 200, durationMs = media.durationMs)
                val parsed = DanmakuPayloadParserV2.parse(raw)
                val session = mutableFullscreenPlayback.value
                val currentCard = mutableState.value.cards.getOrNull(mutableState.value.currentIndex)
                if (session?.media?.streamId == media.streamId ||
                    (currentCard?.hardKey == card.hardKey && preparedByKey[card.hardKey]?.media?.streamId == media.streamId)
                ) mutableState.value = mutableState.value.copy(danmaku = parsed)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Comments are optional and must not break playback.
            }
        }
    }

    private suspend fun persistProgress(card: WorkCardV2, episode: EpisodeV2, positionMs: Long, existing: LibraryRecord? = libraryStore.records.value[card.hardKey]) {
        val updated = (existing ?: LibraryRecord(workId = card.hardKey, title = card.title))
            .withPlaybackProgress(
                title = card.title,
                episodeId = episode.id,
                episodeNumber = episode.index + 1,
                positionMs = positionMs,
                coverUrl = card.coverUrl,
                episodeCount = card.episodeCount,
            )
        libraryStore.upsert(updated)
    }

    private fun ensureWindow() {
        if (fullscreenOwnsPlaybackSurface() || !feedVisible) return
        val snapshot = mutableState.value
        val current = snapshot.cards.getOrNull(snapshot.currentIndex) ?: return
        val settings = libraryStore.playbackSettings.value
        val lab = playbackLabStore.activeConfig.normalized()
        val depth = effectiveFeedResourceDepth(settings)
        val backDepth = lab.homeFeedBackCacheWorks.coerceIn(0, 20)
        val startIndex = if (backDepth == 0) 0 else (snapshot.currentIndex - backDepth).coerceAtLeast(0)
        val forwardDepth = maxOf(depth, lab.homeFeedBufferCount, lab.homeFeedBodyDepth.coerceIn(0, 8))
        val endIndex = (snapshot.currentIndex + forwardDepth + 1).coerceAtMost(snapshot.cards.size)
        val cacheWindow = snapshot.cards.subList(startIndex, endIndex).mapTo(LinkedHashSet()) { it.hardKey }
        player.pool.updateFeedCacheWindow(cacheWindow, unlimitedBack = backDepth == 0)
        scheduleHomeFeedBodyPrefetch(snapshot.cards, snapshot.currentIndex, current.hardKey, lab)
        requestPrepared(current)
        if (depth == 0) {
            resourcePrewarmJob?.cancel()
            resourcePrewarmJob = null
            resourcePrewarmTargetKey = ""
            player.snapshot.value.warmupKey.takeIf { it.isNotBlank() }?.let(player::discardIfBound)
        } else {
            val upcoming = snapshot.cards.drop(snapshot.currentIndex + 1).take(depth)
            val targetKey = buildString {
                append(current.hardKey).append('|').append(depth).append('|')
                append(settings.resourcePrewarmDelaySeconds.coerceIn(0, 60)).append('|')
                upcoming.forEach { append(it.hardKey).append('|') }
            }
            if (targetKey != resourcePrewarmTargetKey) {
                resourcePrewarmJob?.cancel()
                resourcePrewarmTargetKey = targetKey
                resourcePrewarmJob = viewModelScope.launch {
                    // The adjacent card is always warmed promptly: wait for the current first
                    // frame, but never block this step longer than 250 ms.
                    val adjacent = upcoming.firstOrNull()
                    if (adjacent != null) {
                        withTimeoutOrNull(250L) {
                            player.snapshot.first {
                                it.activeKey == current.hardKey && it.activeFirstFrameRendered
                            }
                        }
                        val latest = mutableState.value
                        if (
                            !fullscreenOwnsPlaybackSurface() &&
                            feedVisible &&
                            latest.cards.getOrNull(latest.currentIndex)?.hardKey == current.hardKey &&
                            latest.cards.getOrNull(latest.currentIndex + 1)?.hardKey == adjacent.hardKey
                        ) {
                            requestPrepared(adjacent)
                        }
                    }
                    // Preserve the user's stagger delay for deeper items, not for the adjacent card.
                    val staggerDelayMs = settings.resourcePrewarmDelaySeconds.coerceIn(0, 60) * 1_000L
                    if (staggerDelayMs > 0L) delay(staggerDelayMs)
                    val latest = mutableState.value
                    val latestSettings = libraryStore.playbackSettings.value
                    if (
                        !fullscreenOwnsPlaybackSurface() &&
                        feedVisible &&
                        latest.cards.getOrNull(latest.currentIndex)?.hardKey == current.hardKey &&
                        effectiveFeedResourceDepth(latestSettings) > 1
                    ) {
                        latest.cards.drop(latest.currentIndex + 2)
                            .take((effectiveFeedResourceDepth(latestSettings) - 1).coerceAtLeast(0))
                            .forEach(::requestPrepared)
                    }
                }
            }
        }
        cleanupOutsideWindow()
    }

    private fun scheduleHomeFeedBodyPrefetch(
        cards: List<WorkCardV2>,
        currentIndex: Int,
        currentKey: String,
        lab: com.beixiaoguo.player.v2.PlaybackLabConfig,
    ) {
        val depth = if (
            lab.cacheEngine == com.beixiaoguo.player.v2.CacheEngineMode.DIRECT_RAM &&
            lab.ramCacheEnabled
        ) lab.homeFeedBodyDepth.coerceIn(0, 8) else 0
        val capMiB = lab.homeFeedBodyCapMiB.coerceIn(0, 128)
        val upcoming = cards.drop(currentIndex + 1).take(depth)
        if (depth == 0 || upcoming.isEmpty()) {
            homeFeedBodyPrefetchJob?.cancel()
            homeFeedBodyPrefetchJob = null
            homeFeedBodyPrefetchTargetKey = ""
            return
        }
        val target = buildString {
            append(currentKey).append('|').append(depth).append('|').append(capMiB).append('|')
            upcoming.forEach { append(it.hardKey).append('|') }
        }
        if (target == homeFeedBodyPrefetchTargetKey) return
        homeFeedBodyPrefetchJob?.cancel()
        homeFeedBodyPrefetchTargetKey = target
        homeFeedBodyPrefetchJob = viewModelScope.launch {
            val maxBytes = capMiB.toLong() * 1024L * 1024L
            for (card in upcoming) {
                if (!isActive || fullscreenOwnsPlaybackSurface() || !feedVisible) break
                val latest = mutableState.value
                if (latest.cards.getOrNull(latest.currentIndex)?.hardKey != currentKey) break
                requestPrepared(card)
                val item = withTimeoutOrNull(10_000L) {
                    var found: PreparedFeedEpisode? = null
                    while (found == null && isActive) {
                        found = preparedByKey[card.hardKey]
                        if (found == null) delay(100L)
                    }
                    found
                } ?: continue
                if (item.media.streamId.isNotBlank() && isActive) {
                    runCatching { player.prefetchMediaPrefix(item.media, maxBytes) }
                }
            }
        }
    }

    private fun requestPrepared(card: WorkCardV2) {
        val key = card.hardKey
        preparedByKey[key]?.let { applyPrepared(it); return }
        if (preparingByKey.containsKey(key)) return
        val job = viewModelScope.launch {
            try {
                awaitLibraryReady()
                val detail = cachedHomeFeedDetail(key)
                    ?: catalog.getSeriesDetailModel(card).also { rememberHomeFeedDetail(key, it) }
                val saved = libraryStore.records.value[key]
                val episode = detail.episodes.firstOrNull { it.playable && it.id == saved?.lastEpisodeId }
                    ?: detail.episodes.firstOrNull { it.playable }
                    ?: throw IllegalStateException("该短剧暂时没有可播放分集。")
                val savedPosition = saved?.positionMs ?: 0L
                val resumePositionMs = if (
                    saved?.lastEpisodeId == episode.id &&
                    savedPosition > 5_000L &&
                    (episode.durationMs <= 0L || savedPosition < episode.durationMs - 10_000L)
                ) (savedPosition - 3_000L).coerceAtLeast(0L) else 0L
                val preferred = libraryStore.playbackSettings.value.preferredVariantLabel.trim()
                val requestedQuality = preferred.substringBefore(" · ").trim()
                val media = player.prepareEpisodePreferred(
                    episodeId = episode.id,
                    preferredQuality = requestedQuality,
                    contentType = episode.contentType,
                )
                val episodeIndex = episode.index.coerceAtLeast(0)
                media.setCacheScope(card.hardKey, episodeIndex)
                media.setDisplayMetadata(card.title, "第 ${episodeIndex + 1} 集", card.coverUrl)
                val prepared = PreparedFeedEpisode(card, episode, media, resumePositionMs)
                if (!isWithinWindow(key)) {
                    player.discardIfBound(key)
                    if (!isMediaStreamInUse(media.streamId)) runCatching { player.releaseMediaStream(media.streamId) }
                    return@launch
                }
                preparedByKey[key] = prepared
                applyPrepared(prepared)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val currentKey = mutableState.value.cards.getOrNull(mutableState.value.currentIndex)?.hardKey
                if (key == currentKey) {
                    mutableState.value = mutableState.value.copy(
                        playbackError = "播放准备失败（" + safeCatalogFailureSummary(error) + "）",
                    )
                }
            } finally {
                preparingByKey.remove(key)
            }
        }
        preparingByKey[key] = job
    }

    private fun applyPrepared(prepared: PreparedFeedEpisode) {
        if (fullscreenOwnsPlaybackSurface() || !feedVisible) return
        val key = prepared.card.hardKey
        val snapshot = mutableState.value
        val currentKey = snapshot.cards.getOrNull(snapshot.currentIndex)?.hardKey
        val nextKey = snapshot.cards.getOrNull(snapshot.currentIndex + 1)?.hardKey
        val texture = textureByKey[key]
        if (key == currentKey && texture != null) {
            player.bindTextureForKey(key, texture)
            seedHomeStarterIfAvailable(prepared)
            if (!player.isActiveBinding(key, prepared.media.streamId) && !player.promoteWarmupIfMatches(key)) {
                player.startActive(key, prepared.media, prepared.resumePositionMs)
            }
            loadDanmakuForMedia(prepared.card, prepared.media)
            scheduleHomeStarterPersist(prepared)
            mutableState.value = mutableState.value.copy(playbackError = "")
            cleanupOutsideWindow()
        } else if (
            key == nextKey && player.supportsWarmup && texture != null &&
            libraryStore.playbackSettings.value.prewarmEnabled &&
            libraryStore.playbackSettings.value.warmupFirstFrameEnabled &&
            playbackLabStore.activeConfig.homeFeedPrewarmEnabled &&
            libraryStore.playbackSettings.value.resourcePrewarmDepth > 0
        ) {
            player.bindTextureForKey(key, texture)
            player.prepareWarmup(key, prepared.media, prepared.resumePositionMs)
        }
    }

    private fun seedHomeStarterIfAvailable(prepared: PreparedFeedEpisode) {
        val lab = playbackLabStore.activeConfig
        val media = prepared.media
        if (lab.homeColdStartCacheModeId != "metadata_and_starter" || media.isProtected) return
        val maxBytes = lab.homeColdStartStarterLimitMiB.toLong() * 1024L * 1024L
        val starter = homeFeedSnapshotCache.findClearStarter(
            workId = prepared.card.hardKey,
            episodeId = media.episodeId,
            episodeIndex = prepared.episode.index,
            variantLabel = media.variantLabel,
            maxBytes = maxBytes,
        ) ?: return
        player.pool.seedClearMediaStarter(media, starter.file, maxBytes)
    }

    private fun scheduleHomeStarterPersist(prepared: PreparedFeedEpisode) {
        val lab = playbackLabStore.activeConfig
        val media = prepared.media
        if (lab.homeColdStartCacheModeId != "metadata_and_starter" || media.isProtected) return
        val key = prepared.card.hardKey
        starterPersistJobs.remove(key)?.cancel()
        val maxBytes = lab.homeColdStartStarterLimitMiB.toLong() * 1024L * 1024L
        val job = viewModelScope.launch {
            delay(lab.delaySeconds.coerceIn(0, 60) * 1_000L)
            if (mutableFullscreenPlayback.value != null ||
                mutableState.value.cards.getOrNull(mutableState.value.currentIndex)?.hardKey != key ||
                !player.isActiveBinding(key, media.streamId)
            ) return@launch
            val temp = runCatching {
                java.io.File.createTempFile("bxg-home-starter-", ".tmp", player.applicationContext.cacheDir)
            }.getOrNull() ?: return@launch
            try {
                val written = player.pool.exportClearMediaStarter(media, maxBytes, temp)
                if (written > 0L) {
                    homeFeedSnapshotCache.saveClearStarter(
                        workId = prepared.card.hardKey,
                        episodeId = media.episodeId,
                        episodeIndex = prepared.episode.index,
                        variantLabel = media.variantLabel,
                        sourceFile = temp,
                        maxTotalBytes = maxBytes,
                    )
                } else {
                    temp.delete()
                }
            } catch (cancelled: CancellationException) {
                temp.delete()
                throw cancelled
            } catch (_: Exception) {
                temp.delete()
            }
        }
        starterPersistJobs[key] = job
        job.invokeOnCompletion { starterPersistJobs.remove(key, job) }
    }

    private fun effectiveFeedResourceDepth(
        settings: LibraryPlaybackSettingsV2 = libraryStore.playbackSettings.value,
    ): Int {
        val lab = playbackLabStore.activeConfig
        if (!settings.prewarmEnabled || !lab.prewarmEnabled || !lab.homeFeedPrewarmEnabled) return 0
        return minOf(settings.resourcePrewarmDepth.coerceIn(0, 3), lab.resourceDepth.coerceIn(1, 3))
    }

    private fun rememberHomeFeedDetail(key: String, detail: WorkDetailV2) {
        // Refresh insertion order and evict oldest entries to keep endless feed scrolling bounded.
        homeFeedSnapshotDetails.remove(key)
        homeFeedSnapshotDetails[key] = detail
        while (homeFeedSnapshotDetails.size > MAX_HOME_FEED_SNAPSHOT_DETAILS) {
            val oldestKey = homeFeedSnapshotDetails.entries.firstOrNull()?.key ?: break
            homeFeedSnapshotDetails.remove(oldestKey)
        }
    }

    private fun cachedHomeFeedDetail(key: String): WorkDetailV2? {
        val detail = homeFeedSnapshotDetails.remove(key) ?: return null
        homeFeedSnapshotDetails[key] = detail
        return detail
    }

    private fun restoreHomeFeedDetails(details: Map<String, WorkDetailV2>) {
        homeFeedSnapshotDetails.clear()
        details.forEach { (key, detail) -> rememberHomeFeedDetail(key, detail) }
    }

    /** Drop the one home-feed warmup decoder and prepared previews before full-screen playback. */
    private fun releaseHomeFeedPlaybackResourcesForFullscreenEntry() {
        preparingByKey.values.forEach { it.cancel() }
        preparingByKey.clear()
        player.snapshot.value.warmupKey
            .takeIf { it.isNotBlank() }
            ?.let(player::discardIfBound)
        // Keep the active feed stream alive only until startActive swaps it.
        releaseEverythingExcept(emptySet())
    }

    private fun persistHomeSnapshot(channel: String, cards: List<WorkCardV2>, currentIndex: Int) {
        val lab = playbackLabStore.activeConfig
        val details = cards.mapNotNull { card ->
            homeFeedSnapshotDetails[card.hardKey]?.let { card.hardKey to it }
        }.toMap()
        val unviewedKeys = cards.filter { card ->
            val record = libraryStore.records.value[card.hardKey]
            record == null || record.watchedEpisodeIndices.isEmpty() ||
                (record.episodeCount > 0 && record.watchedEpisodeIndices.size < record.episodeCount)
        }.mapTo(LinkedHashSet()) { it.hardKey }
        val resumeEpisodeIndices = details.mapNotNull { (workKey, detail) ->
            val lastEpisodeId = libraryStore.records.value[workKey]?.lastEpisodeId
            detail.episodes.firstOrNull { it.id == lastEpisodeId }?.let { workKey to it.index }
        }.toMap()
        homeFeedSnapshotCache.persistSnapshot(
            channel = channel,
            cards = cards,
            currentIndex = currentIndex,
            mode = lab.homeColdStartCacheModeId,
            maxCards = lab.homeFeedMetaDepth.coerceIn(0, 24),
            details = details,
            unviewedKeys = unviewedKeys,
            resumeEpisodeIndices = resumeEpisodeIndices,
        )
    }

    private fun restoreCachedSnapshot(channel: String) {
        val lab = playbackLabStore.activeConfig
        val cached = homeFeedSnapshotCache.restoreSnapshot(channel, lab.homeColdStartCacheModeId)
        if (cached.cards.isEmpty()) return
        restoreHomeFeedDetails(cached.details)
        mutableState.value = mutableState.value.copy(
            cards = cached.cards,
            selectedChannel = channel,
            currentIndex = 0,
            listRevision = mutableState.value.listRevision + 1L,
            loading = true,
            error = "",
            cursor = "",
            hasMore = false,
            danmaku = emptyList(),
        )
        ensureWindow()
    }

    private fun isWithinWindow(key: String): Boolean {
        if (fullscreenOwnsPlaybackSurface() || !feedVisible) return false
        val snapshot = mutableState.value
        val current = snapshot.cards.getOrNull(snapshot.currentIndex)?.hardKey
        val depth = retainedFeedForwardDepth()
        val upcomingKeys = snapshot.cards.drop(snapshot.currentIndex + 1).take(depth).map { it.hardKey }.toSet()
        return key == current || key in upcomingKeys
    }

    private fun retainedFeedForwardDepth(): Int {
        val lab = playbackLabStore.activeConfig.normalized()
        val bodyDepth = if (
            lab.cacheEngine == com.beixiaoguo.player.v2.CacheEngineMode.DIRECT_RAM &&
            lab.ramCacheEnabled
        ) lab.homeFeedBodyDepth.coerceIn(0, 8) else 0
        return maxOf(effectiveFeedResourceDepth(), bodyDepth)
    }

    private fun cancelFeedPrefetchJobs() {
        resourcePrewarmJob?.cancel()
        resourcePrewarmJob = null
        resourcePrewarmTargetKey = ""
        homeFeedBodyPrefetchJob?.cancel()
        homeFeedBodyPrefetchJob = null
        homeFeedBodyPrefetchTargetKey = ""
    }

    private fun maybeLoadMore() {
        val snapshot = mutableState.value
        if (loadMoreInProgress || !snapshot.hasMore || snapshot.cursor.isBlank()) return
        if (snapshot.currentIndex < snapshot.cards.size - 3) return
        loadMoreInProgress = true
        val requestedCursor = snapshot.cursor
        val requestedChannel = selectedChannel
        val generation = ++loadMoreGeneration
        loadMoreJob = viewModelScope.launch {
            try {
                val page = catalog.discoverPage(requestedChannel, requestedCursor)
                val latest = mutableState.value
                if (generation != loadMoreGeneration || selectedChannel != requestedChannel ||
                    latest.selectedChannel != requestedChannel || latest.cursor != requestedCursor
                ) return@launch
                val ignored = libraryStore.notInterestedWorkIds.value
                val known = latest.cards.mapTo(HashSet()) { it.hardKey }
                val added = page.items.filter { it.hardKey !in ignored && known.add(it.hardKey) }
                val nextCursor = page.cursor.takeIf { it.isNotBlank() && it != requestedCursor }.orEmpty()
                val mergedCards = latest.cards + added
                mutableState.value = latest.copy(
                    cards = mergedCards,
                    cursor = nextCursor,
                    hasMore = page.hasMore && nextCursor.isNotBlank() && added.isNotEmpty(),
                )
                persistHomeSnapshot(requestedChannel, mergedCards, mutableState.value.currentIndex)
                ensureWindow()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (generation == loadMoreGeneration && selectedChannel == requestedChannel) {
                    mutableState.value = mutableState.value.copy(
                        error = "继续加载失败（" + safeCatalogFailureSummary(error) + "）",
                    )
                }
            } finally {
                if (generation == loadMoreGeneration) loadMoreInProgress = false
            }
        }
    }

    private fun cleanupOutsideWindow() {
        val snapshot = mutableState.value
        val currentKey = snapshot.cards.getOrNull(snapshot.currentIndex)?.hardKey
        val depth = retainedFeedForwardDepth()
        val upcomingKeys = snapshot.cards.drop(snapshot.currentIndex + 1).take(depth).map { it.hardKey }
        releaseEverythingExcept(setOfNotNull(currentKey) + upcomingKeys)
    }

    override fun onCleared() {
        player.onActiveMediaReplaced = null
        feedRefreshJob?.cancel()
        loadMoreJob?.cancel()
        fullscreenJob?.cancel()
        loadDetailJob?.cancel()
        if (mobileQueueLazy.isInitialized()) runCatching { mobileQueue.close() }
        preparingByKey.values.forEach { it.cancel() }
        preparingByKey.clear()
        mediaPrefetchJobs.values.forEach { it.cancel() }
        mediaPrefetchJobs.clear()
        starterPersistJobs.values.forEach { it.cancel() }
        starterPersistJobs.clear()
        player.pauseForBackground()
        val activeKey = player.activeKey()
        if (activeKey.isNotBlank()) player.stopActiveIfBound(activeKey)
        preparedByKey.keys.forEach { player.discardIfBound(it) }
        textureByKey.values.distinct().forEach { texture -> player.detachTexture(texture) }
        val fullscreenStreamId = mutableFullscreenPlayback.value?.media?.streamId
        mutableFullscreenPlayback.value = null
        val streamIds = (preparedByKey.values.map { it.media.streamId } + listOfNotNull(fullscreenStreamId)).distinct()
        preparedByKey.clear()
        textureByKey.clear()
        cleanupScope.launch {
            try {
                streamIds.forEach { streamId -> runCatching { player.releaseMediaStream(streamId) } }
            } finally {
                cleanupScope.cancel()
            }
        }
        super.onCleared()
    }

    private fun isMediaStreamInUse(streamId: String): Boolean =
        streamId.isNotBlank() && (
            streamId == player.activeStreamId() ||
                streamId == player.warmupStreamId() ||
                streamId == mutableFullscreenPlayback.value?.media?.streamId ||
                (mobileQueueLazy.isInitialized() && streamId == mobileQueue.queuedStreamId()) ||
                preparedByKey.values.any { it.media.streamId == streamId }
            )

    private fun releaseEverythingExcept(keep: Set<String>) {
        val activeKey = player.activeKey()
        val keysToRelease = preparedByKey.keys.filter { it !in keep && it != activeKey }
        for (key in keysToRelease) {
            player.discardIfBound(key)
            val prepared = preparedByKey.remove(key) ?: continue
            val streamId = prepared.media.streamId
            if (!isMediaStreamInUse(streamId)) {
                viewModelScope.launch { runCatching { player.releaseMediaStream(streamId) } }
            }
        }
    }
}
