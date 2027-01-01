@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.beixiaoguo.player.v2

import android.content.Context
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.SystemClock
import android.os.Handler
import android.os.Looper
import android.view.TextureView
import android.app.ActivityManager
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import okhttp3.OkHttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

data class PlayerPoolSnapshot(
    val activeKey: String = "",
    val warmupKey: String = "",
    val activeFirstFrameRendered: Boolean = false,
    val warmupFirstFrameRendered: Boolean = false,
    val activeState: Int = Player.STATE_IDLE,
    val activePlayWhenReady: Boolean = false,
    val activeIsPlaying: Boolean = false,
    val activeVideoWidth: Int = 0,
    val activeVideoHeight: Int = 0,
    val warmupVideoWidth: Int = 0,
    val warmupVideoHeight: Int = 0,
    val errorClass: String = "",
    val activeErrorClass: String = "",
    val activeErrorCode: Int = 0,
    val activeSlotId: String = "slot-A",
    val warmupSlotId: String = "",
    val warmupState: Int = Player.STATE_IDLE,
    val lastSwitchLatencyMs: Long? = null,
)

/** True when the toggle button should pause the current playback request. */
internal fun shouldPausePlayerForToggleV2(
    isPlaying: Boolean,
    playWhenReady: Boolean,
    playbackState: Int,
): Boolean = isPlaying || (playWhenReady && playbackState == Player.STATE_BUFFERING)

object Media3CodecCapabilitiesV2 {
    @Volatile private var cachedOptionsJson: String? = null

    fun playbackOptionsJson(
        quality: String = "",
        preferredCodecs: List<String>? = null,
    ): String {
        val normalizedQuality = quality.trim().take(80)
        if (preferredCodecs.isNullOrEmpty() && normalizedQuality.isEmpty()) {
            cachedOptionsJson?.let { return it }
        }
        val detectedCodecs = runCatching {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
                .filterNot { it.isEncoder }
                .flatMap { it.supportedTypes.asList() }
                .mapNotNull { mime ->
                    when (mime.lowercase()) {
                        MediaFormat.MIMETYPE_VIDEO_AVC -> "h264"
                        MediaFormat.MIMETYPE_VIDEO_HEVC -> "hevc"
                        "video/av01" -> "av1"
                        "video/x-vnd.on2.vp9" -> "vp9"
                        else -> null
                    }
                }.distinct()
        }.getOrDefault(emptyList()).ifEmpty { listOf("h264") }

        val requested = preferredCodecs.orEmpty().mapNotNull { value ->
            when (value.trim().lowercase()) {
                "h264", "avc", "avc1" -> "h264"
                "hevc", "h265", "hev1", "hvc1" -> "hevc"
                "av1" -> "av1"
                "vp9" -> "vp9"
                else -> null
            }
        }.distinct().take(4)
        val supported = if (requested.isNotEmpty()) requested else detectedCodecs
        val preferred = if (requested.isNotEmpty()) requested
            else listOf("h264", "hevc", "av1", "vp9").filter { it in detectedCodecs }
        val result = org.json.JSONObject()
            .put("quality", normalizedQuality)
            .put(
                "capabilities",
                org.json.JSONObject()
                    .put("supported_codecs", org.json.JSONArray(supported))
                    .put("preferred_codecs", org.json.JSONArray(preferred)),
            )
            .toString()
        if (preferredCodecs.isNullOrEmpty() && normalizedQuality.isEmpty()) cachedOptionsJson = result
        return result
    }
}

/** Phone Active + Warmup pool; TV uses a single ExoPlayer by setting enableDualCore=false. */
class DualPlayerPool(
    context: Context,
    val enableDualCore: Boolean,
    private val httpClient: OkHttpClient = LoopbackOkHttpFactory.client,
) : AutoCloseable {
    private val appContext = context.applicationContext
    val applicationContext: Context get() = appContext
    private val mutableSnapshot = MutableStateFlow(PlayerPoolSnapshot())
    val snapshot: StateFlow<PlayerPoolSnapshot> = mutableSnapshot.asStateFlow()
    private val texturesByKey = HashMap<String, TextureView>()
    private val texturesBySlotId = HashMap<String, TextureView>()
    @Volatile private var lastSwitchLatencyMs: Long? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    /** Notifies MediaSessionService when dual-slot relay promotes the standby ExoPlayer. */
    @Volatile var onActivePlayerChanged: ((ExoPlayer) -> Unit)? = null
    /** Synchronous visual swap for the native dual-slot host. */
    @Volatile var onActiveSlotVisualSwap: ((activeSlotId: String) -> Unit)? = null

    private val mediaAudioAttributes = AudioAttributes.Builder()
        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
        .setUsage(C.USAGE_MEDIA)
        .build()
    // The phone runs two ExoPlayers concurrently. Keep each allocator within a fixed budget
    // instead of accepting Media3's per-video-track default, which can be ~125 MiB per player.
    private val bufferPolicy = PlayerBufferPolicyV2.forPool(enableDualCore)

    val playbackLabStore = PlaybackLabStore(appContext)
    private val mediaCache = PlaybackMediaCacheV2(appContext)
    private val cacheScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    // Active episode and cross-season retention changes must execute in FIFO order.
    private val cacheWindowOps = Channel<() -> Unit>(Channel.UNLIMITED)

    init {
        mediaCache.configure(playbackLabStore.activeConfig)
        cacheScope.launch {
            playbackLabStore.state.collect { state -> mediaCache.configure(state.activeConfig) }
        }
        cacheScope.launch {
            for (op in cacheWindowOps) runCatching { op() }
        }
    }

    class Slot internal constructor(val id: String, val player: ExoPlayer) {
        var boundKey: String = ""
            internal set
        var boundStreamId: String = ""
            internal set
        var boundEpisodeId: String = ""
            internal set
        var cacheWorkId: String = ""
            internal set
        var cacheEpisodeIndex: Int = 0
            internal set
        var texture: TextureView? = null
            internal set
        var firstFrameRendered: Boolean = false
            internal set
        var preparedAtElapsedMs: Long = 0L
            internal set
        var requestedStartPositionMs: Long = 0L
            internal set
        var isActiveRole: Boolean = false
            internal set
        var errorClass: String = ""
            internal set
        var errorCode: Int = 0
            internal set
        var videoWidth: Int = 0
            internal set
        var videoHeight: Int = 0
            internal set
        var sourceCodec: String = ""
            internal set
        var sourceProtected: Boolean = false
            internal set
        var initializedDecoderName: String = ""
            internal set
        var initializedVideoFormat: androidx.media3.common.Format? = null
            internal set
        var initializedAudioFormat: androidx.media3.common.Format? = null
            internal set
    }

    var activeSlot: Slot = createSlot("slot-A", true)
        private set
    var warmupSlot: Slot? = if (enableDualCore) createSlot("slot-B", false) else null
        private set

    /** Both persistent ExoPlayer instances, independent of which one currently owns the active role. */
    val allPlayers: List<ExoPlayer> get() = listOfNotNull(activeSlot.player, warmupSlot?.player)

    fun playbackLabStats(): PlaybackLabStats {
        val resourceEntries = listOf(activeSlot.boundStreamId, warmupSlot?.boundStreamId.orEmpty())
            .count { it.isNotBlank() }
        val manager = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memory = ActivityManager.MemoryInfo()
        runCatching { manager?.getMemoryInfo(memory) }
        return mediaCache.snapshot(resourceEntries, 0L).copy(
            deviceTotalMemoryBytes = memory.totalMem,
            deviceAvailableMemoryBytes = memory.availMem,
        )
    }

    fun clearMediaDiskCache() {
        cacheScope.launch { mediaCache.clear() }
    }

    fun clearMediaRamCache() = mediaCache.clearRam()

    fun exportClearMediaStarter(media: PreparedMediaStream, maxBytes: Long, destination: java.io.File): Long =
        if (media.isProtected) {
            runCatching { destination.delete() }
            0L
        } else {
            mediaCache.writeCachedPlainHttpsPrefix(media.playbackUrl, media.cacheScopeKey, maxBytes, destination)
        }

    fun seedClearMediaStarter(media: PreparedMediaStream, sourceFile: java.io.File, maxBytes: Long): Long =
        if (media.isProtected) 0L else mediaCache.seedPlainHttpsPrefixFromFile(media.playbackUrl, media.cacheScopeKey, sourceFile, maxBytes)

    fun setPlaybackLabNetworkIsWifi(isWifi: Boolean) {
        playbackLabStore.setNetworkMode(isWifi)
    }

    fun updateFeedCacheWindow(keepWorkIds: Set<String>, unlimitedBack: Boolean) {
        // Queue a stable copy so trimming runs off-main and in FIFO order with episode changes.
        val keepIds = keepWorkIds.toSet()
        cacheWindowOps.trySend { mediaCache.setFeedWindow(keepIds, unlimitedBack) }
    }

    fun retainCrossSeasonCacheWorkId(anchorWorkId: String, nextSeasonWorkId: String) {
        cacheWindowOps.trySend { mediaCache.setCrossSeasonWorkId(anchorWorkId, nextSeasonWorkId) }
    }

    fun isEpisodeFullyCachedInRam(workId: String, episodeIndex: Int): Boolean =
        mediaCache.isEpisodeFullyCached(workId, episodeIndex)

    fun hasCachedWorkStartBytes(workId: String): Boolean =
        mediaCache.hasCachedWorkStartBytes(workId)

    suspend fun prefetchMediaPrefix(media: PreparedMediaStream, maxBytes: Long): Long =
        mediaCache.prefetchRamPrefix(
            sourceUrl = media.playbackUrl,
            scopeKey = media.cacheScopeKey,
            maxBytes = maxBytes,
            protected = media.isProtected,
            headers = emptyMap(),
        )

    private fun createSlot(id: String, active: Boolean): Slot {
        val renderers = DefaultRenderersFactory(appContext)
            .forceEnableMediaCodecAsynchronousQueueing()
            .setEnableDecoderFallback(true)
        val policy = bufferPolicy
        DebugCrashRecorderV2.record(
            "player.buffer_policy",
            "slot=$id; dualCore=$enableDualCore; targetBufferBytes=${policy.targetBufferBytes}; " +
                "minBufferMs=${policy.minBufferMs}; maxBufferMs=${policy.maxBufferMs}; " +
                "backBufferMs=${policy.backBufferMs}; prioritizeTimeOverSize=${policy.prioritizeTimeOverSizeThresholds}",
            durable = true,
        )
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                policy.minBufferMs,
                policy.maxBufferMs,
                policy.bufferForPlaybackMs,
                policy.bufferForPlaybackAfterRebufferMs,
            )
            .setTargetBufferBytes(policy.targetBufferBytes)
            // Stop loading when the byte budget is reached, even if the duration target is not.
            .setPrioritizeTimeOverSizeThresholds(policy.prioritizeTimeOverSizeThresholds)
            .setBackBuffer(policy.backBufferMs, policy.retainBackBufferFromKeyframe)
            .build()
        val player = ExoPlayer.Builder(appContext, renderers)
            .setLoadControl(loadControl)
            .setAudioAttributes(mediaAudioAttributes, active)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        val slot = Slot(id, player).apply { isActiveRole = active }
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (slot.isActiveRole) LivePlaybackMetricsV2.onPlaybackStateChanged(playbackState)
                DebugCrashRecorderV2.record(
                    "player.state",
                    "slot=${slot.id}; state=$playbackState; active=${slot.isActiveRole}",
                )
                publishSnapshot()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                DebugCrashRecorderV2.record(
                    "player.is_playing",
                    "slot=${slot.id}; value=$isPlaying; active=${slot.isActiveRole}",
                )
                publishSnapshot()
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                DebugCrashRecorderV2.record(
                    "player.play_when_ready",
                    "slot=${slot.id}; value=$playWhenReady; reason=$reason; active=${slot.isActiveRole}",
                )
                publishSnapshot()
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    slot.videoWidth = videoSize.width
                    slot.videoHeight = videoSize.height
                    publishSnapshot()
                }
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                slot.errorClass = error.javaClass.simpleName.take(80)
                slot.errorCode = error.errorCode
                DebugCrashRecorderV2.record(
                    "player.error",
                    "slot=${slot.id}; active=${slot.isActiveRole}; class=${slot.errorClass}; " +
                        "code=${slot.errorCode}; cause=${error.cause?.javaClass?.simpleName.orEmpty()}; " +
                        "message=${error.message.orEmpty()}",
                    durable = true,
                )
                publishSnapshot()
            }
        })
        player.addAnalyticsListener(object : AnalyticsListener {
            override fun onRenderedFirstFrame(
                eventTime: AnalyticsListener.EventTime,
                output: Any,
                renderTimeMs: Long,
            ) {
                slot.firstFrameRendered = true
                DebugCrashRecorderV2.record(
                    "player.first_frame",
                    "slot=${slot.id}; active=${slot.isActiveRole}; width=${slot.videoWidth}; height=${slot.videoHeight}",
                    durable = true,
                )
                publishSnapshot()
            }

            override fun onVideoDecoderInitialized(
                eventTime: AnalyticsListener.EventTime,
                decoderName: String,
                initializedTimestampMs: Long,
                initializationDurationMs: Long,
            ) {
                slot.initializedDecoderName = decoderName
                if (slot.isActiveRole) LivePlaybackMetricsV2.onDecoderInitialized(decoderName)
                DebugCrashRecorderV2.record(
                    "decoder.initialized",
                    "slot=${slot.id}; active=${slot.isActiveRole}; decoder=${decoderName.take(120)}",
                    durable = true,
                )
            }

            override fun onBandwidthEstimate(
                eventTime: AnalyticsListener.EventTime,
                totalLoadTimeMs: Int,
                totalBytesLoaded: Long,
                bitrateEstimate: Long,
            ) {
                if (slot.isActiveRole) LivePlaybackMetricsV2.onBandwidthEstimate(bitrateEstimate)
            }

            override fun onVideoInputFormatChanged(
                eventTime: AnalyticsListener.EventTime,
                format: androidx.media3.common.Format,
                decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?,
            ) {
                slot.initializedVideoFormat = format
                if (slot.isActiveRole) LivePlaybackMetricsV2.onVideoFormat(format)
                DebugCrashRecorderV2.record(
                    "decoder.video_format",
                    "slot=${slot.id}; active=${slot.isActiveRole}; codec=${format.codecs.orEmpty().take(100)}; " +
                        "mime=${format.sampleMimeType.orEmpty().take(80)}; size=${format.width}x${format.height}; " +
                        "fps=${format.frameRate}; bitrate=${format.bitrate}",
                )
            }

            override fun onAudioInputFormatChanged(
                eventTime: AnalyticsListener.EventTime,
                format: androidx.media3.common.Format,
                decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?,
            ) {
                slot.initializedAudioFormat = format
                if (slot.isActiveRole) LivePlaybackMetricsV2.onAudioFormat(format)
            }

            override fun onDroppedVideoFrames(
                eventTime: AnalyticsListener.EventTime,
                droppedFrames: Int,
                elapsedMs: Long,
            ) {
                if (slot.isActiveRole) LivePlaybackMetricsV2.onDroppedVideoFrames(droppedFrames)
            }
        })
        return slot
    }

    fun activeKey(): String = activeSlot.boundKey

    fun isWarmupReady(expectedKey: String): Boolean {
        val slot = warmupSlot ?: return false
        return slot.boundKey == expectedKey && slot.player.playbackState == Player.STATE_READY
    }

    fun isWarmupFirstFrameRendered(expectedKey: String): Boolean {
        val slot = warmupSlot ?: return false
        return slot.boundKey == expectedKey && slot.firstFrameRendered
    }

    fun isActiveBinding(key: String, streamId: String): Boolean =
        activeSlot.boundKey == key && activeSlot.boundStreamId == streamId

    fun activeTextureView(): TextureView? = activeSlot.texture

    /** Alias an already mounted surface to a new logical key without creating a second Surface. */
    fun aliasTextureKey(existingKey: String, newKey: String) {
        if (existingKey.isBlank() || newKey.isBlank() || existingKey == newKey) return
        val texture = texturesByKey[existingKey] ?: activeSlot.texture ?: return
        texturesByKey[newKey] = texture
    }

    /** Transfer the active player to a new logical owner without reloading its media item. */
    fun rebindActiveKey(oldKey: String, newKey: String): Boolean {
        if (oldKey.isBlank() || newKey.isBlank() || oldKey == newKey) return false
        val slot = activeSlot
        if (slot.boundKey != oldKey) return false
        val oldTexture = texturesByKey.remove(oldKey)
        slot.boundKey = newKey
        if (oldTexture != null && texturesByKey[newKey] == null) texturesByKey[newKey] = oldTexture
        texturesByKey[newKey]?.let { attachExclusively(slot, it) }
        publishSnapshot()
        return true
    }

    /** Register TextureView ownership by feed key, never by transient current/next index. */
    fun bindTextureForKey(key: String, view: TextureView) {
        if (key.isBlank()) return
        texturesByKey[key] = view
        val owner = listOfNotNull(activeSlot, warmupSlot).firstOrNull { it.boundKey == key }
        if (owner != null) attachExclusively(owner, view)
    }

    fun attachActiveTexture(key: String, view: TextureView) = bindTextureForKey(key, view)

    fun attachWarmupTexture(key: String, view: TextureView) = bindTextureForKey(key, view)

    /**
     * Forget transient slot-level TextureViews before a fullscreen surface is released.
     * If a slot has already been rebound to the shared feed surface, leave that new view attached.
     */
    fun clearSlotTextures() {
        val staleBySlot = texturesBySlotId.toMap()
        texturesBySlotId.clear()
        val slots = listOfNotNull(activeSlot, warmupSlot)
        staleBySlot.forEach { (slotId, staleView) ->
            val slot = slots.firstOrNull { it.id == slotId }
            if (slot != null && slot.texture === staleView) detachSlotTexture(slot)
        }
        val staleViews = staleBySlot.values.toList()
        texturesByKey.entries.removeIf { entry ->
            staleViews.any { it === entry.value } &&
                slots.none { it.texture === entry.value }
        }
        publishSnapshot()
    }

    /** Bind one persistent TextureView to a physical slot; slot roles may swap during relay. */
    fun bindTextureForSlot(slotId: String, view: TextureView) {
        val slot = listOfNotNull(activeSlot, warmupSlot).firstOrNull { it.id == slotId } ?: return
        texturesBySlotId[slotId] = view
        slot.boundKey.takeIf { it.isNotBlank() }?.let { texturesByKey[it] = view }
        attachExclusively(slot, view)
    }

    private fun attachExclusively(slot: Slot, view: TextureView) {
        // Remove any stale cross-slot ownership before the same-slot fast path.
        var detachedOther = false
        listOfNotNull(activeSlot, warmupSlot).forEach { other ->
            if (other !== slot && other.texture === view) {
                runCatching { other.player.clearVideoTextureView(view) }
                other.texture = null
                detachedOther = true
            }
        }
        // AndroidView.update can run on every Compose recomposition. Reusing the same already
        // attached TextureView is not a player-state change and must not publish/write a snapshot.
        if (slot.texture === view) {
            if (detachedOther) publishSnapshot()
            return
        }
        slot.texture?.let { old -> runCatching { slot.player.clearVideoTextureView(old) } }
        slot.texture = view
        runCatching { slot.player.setVideoTextureView(view) }
        DebugCrashRecorderV2.record(
            "surface.attach",
            "slot=${slot.id}; active=${slot.isActiveRole}; available=${view.isAvailable}; " +
                "sourceCodec=${slot.sourceCodec}; sourceBound=${slot.boundKey.isNotBlank()}",
            durable = true,
        )
        publishSnapshot()
    }

    private fun detachSlotTexture(slot: Slot) {
        val hadTexture = slot.texture != null
        slot.texture?.let { view -> runCatching { slot.player.clearVideoTextureView(view) } }
        slot.texture = null
        if (hadTexture) {
            DebugCrashRecorderV2.record(
                "surface.detach",
                "slot=${slot.id}; active=${slot.isActiveRole}; sourceBound=${slot.boundKey.isNotBlank()}",
                durable = true,
            )
        }
    }

    fun detachTexture(view: TextureView) {
        texturesByKey.entries.removeIf { it.value === view }
        texturesBySlotId.entries.removeIf { it.value === view }
        listOfNotNull(activeSlot, warmupSlot).forEach { slot ->
            if (slot.texture === view) detachSlotTexture(slot)
        }
        publishSnapshot()
    }

    fun startActive(
        key: String,
        media: PreparedMediaStream,
        speed: Float = 1f,
        startPositionMs: Long = 0L,
        autoPlay: Boolean = true,
    ): Boolean {
        val slot = activeSlot
        DebugCrashRecorderV2.record(
            "player.start_requested",
            "slot=${slot.id}; codec=${media.codec.take(100)}; protected=${media.isProtected}; " +
                "size=${media.width}x${media.height}; resumeMs=${startPositionMs.coerceAtLeast(0L)}; " +
                "speed=$speed; autoPlay=$autoPlay; dualCore=$enableDualCore",
            durable = true,
        )
        val cacheWorkId = media.cacheWorkId
        val cacheEpisodeIndex = media.cacheEpisodeIndex
        val backCacheEpisodes = playbackLabStore.activeConfig.backCacheEpisodes
        cacheWindowOps.trySend { mediaCache.setActiveEpisode(cacheWorkId, cacheEpisodeIndex, backCacheEpisodes) }
        slot.requestedStartPositionMs = startPositionMs.coerceAtLeast(0L)
        // Core Range cache remains in Core; optional bounded Kotlin cache obeys Playback Lab policy.
        if (slot.boundKey == key && slot.boundStreamId == media.streamId) {
            texturesByKey[key]?.let { attachExclusively(slot, it) }
            slot.player.setAudioAttributes(mediaAudioAttributes, true)
            slot.player.volume = 1f
            slot.player.setPlaybackParameters(PlaybackParameters(speed.coerceIn(0.5f, 5f)))
            slot.player.playWhenReady = autoPlay
            if (autoPlay) slot.player.play() else slot.player.pause()
            publishSnapshot()
            return true
        }
        resetSlot(slot, key, media)
        if (startPositionMs > 0L) slot.player.seekTo(startPositionMs)
        slot.player.setAudioAttributes(mediaAudioAttributes, true)
        slot.player.volume = 1f
        slot.player.setPlaybackParameters(PlaybackParameters(speed.coerceIn(0.5f, 5f)))
        slot.player.playWhenReady = autoPlay
        slot.player.prepare()
        if (autoPlay) slot.player.play()
        publishSnapshot()
        return true
    }

    /** Prepares silently without play() or requesting audio focus from the active slot. */
    /** Prepares the standby player without requesting audio focus or producing audible output. */
    fun prepareWarmup(
        key: String,
        media: PreparedMediaStream,
        startPositionMs: Long = 0L,
        speed: Float = 1f,
    ): Boolean {
        val slot = warmupSlot ?: return false
        DebugCrashRecorderV2.record(
            "player.warmup_requested",
            "slot=${slot.id}; codec=${media.codec.take(100)}; protected=${media.isProtected}; " +
                "size=${media.width}x${media.height}; resumeMs=${startPositionMs.coerceAtLeast(0L)}",
        )
        slot.requestedStartPositionMs = startPositionMs.coerceAtLeast(0L)
        val normalizedSpeed = speed.coerceIn(0.5f, 5f)
        if (slot.boundKey == key && slot.boundStreamId == media.streamId) {
            (texturesBySlotId[slot.id] ?: texturesByKey[key])?.let { attachExclusively(slot, it) }
            if (kotlin.math.abs(slot.player.playbackParameters.speed - normalizedSpeed) > 0.001f) {
                slot.player.setPlaybackParameters(PlaybackParameters(normalizedSpeed))
            }
            return true
        }
        resetSlot(slot, key, media)
        if (startPositionMs > 0L) slot.player.seekTo(startPositionMs)
        slot.player.setAudioAttributes(mediaAudioAttributes, false)
        slot.player.setPlaybackParameters(PlaybackParameters(normalizedSpeed))
        slot.player.volume = 0f
        slot.player.playWhenReady = false
        slot.player.prepare()
        publishSnapshot()
        return true
    }

    /**
     * Briefly starts the READY standby player muted so AudioTrack initialization can happen
     * before handoff, without taking audio focus away from the currently playing slot.
     */
    fun preStartWarmupForHandoff(expectedKey: String, speed: Float = 1f): Boolean {
        val warm = warmupSlot ?: return false
        if (warm.boundKey != expectedKey || warm.player.playbackState != Player.STATE_READY) return false
        val normalizedSpeed = speed.coerceIn(0.5f, 5f)
        if (kotlin.math.abs(warm.player.playbackParameters.speed - normalizedSpeed) > 0.001f) {
            warm.player.setPlaybackParameters(PlaybackParameters(normalizedSpeed))
        }
        warm.player.volume = 0f
        warm.player.playWhenReady = true
        warm.player.play()
        return true
    }

    fun warmupCurrentPositionMs(expectedKey: String): Long {
        val warm = warmupSlot ?: return 0L
        if (warm.boundKey != expectedKey) return 0L
        return warm.player.currentPosition.coerceAtLeast(0L)
    }

    fun abortWarmupPreStart(expectedKey: String) {
        val warm = warmupSlot ?: return
        if (warm.boundKey != expectedKey) return
        warm.player.volume = 0f
        warm.player.playWhenReady = false
        warm.player.pause()
        if (warm.requestedStartPositionMs == 0L && warm.player.currentPosition > 0L) {
            warm.player.seekTo(0L)
        }
    }

    private fun buildMediaItem(mediaId: String, media: PreparedMediaStream): MediaItem {
        val metadata = MediaMetadata.Builder().apply {
            if (media.displayTitle.isNotBlank()) {
                setTitle(media.displayTitle)
                setDisplayTitle(media.displayTitle)
            }
            if (media.displaySubtitle.isNotBlank()) {
                setArtist(media.displaySubtitle)
                setSubtitle(media.displaySubtitle)
            }
            val bytes = media.artworkBytes
            if (bytes != null && bytes.isNotEmpty()) {
                setArtworkData(bytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
            } else if (media.safeArtworkUrl.isNotBlank()) {
                runCatching { android.net.Uri.parse(media.safeArtworkUrl) }.getOrNull()?.let(::setArtworkUri)
            }
        }.build()
        return MediaItem.Builder()
            .setMediaId(mediaId)
            .setUri(media.playbackUrl)
            .setMediaMetadata(metadata)
            .build()
    }

    private fun resetSlot(slot: Slot, key: String, media: PreparedMediaStream) {
        slot.player.playWhenReady = false
        slot.player.pause()
        slot.player.stop()
        slot.player.clearMediaItems()
        val nextTexture = texturesBySlotId[slot.id] ?: texturesByKey[key]
        if (nextTexture == null || slot.texture !== nextTexture) detachSlotTexture(slot)
        slot.boundKey = key
        slot.boundStreamId = media.streamId
        slot.boundEpisodeId = media.episodeId
        slot.sourceCodec = media.codec.take(120)
        slot.sourceProtected = media.isProtected
        slot.initializedDecoderName = ""
        slot.initializedVideoFormat = null
        slot.initializedAudioFormat = null
        slot.cacheWorkId = media.cacheWorkId
        slot.cacheEpisodeIndex = media.cacheEpisodeIndex
        slot.firstFrameRendered = false
        slot.errorClass = ""
        slot.errorCode = 0
        slot.videoWidth = media.width
        slot.videoHeight = media.height
        slot.preparedAtElapsedMs = SystemClock.elapsedRealtime()
        val item = buildMediaItem(key, media)
        val httpFactory = OkHttpDataSource.Factory(httpClient).apply {
            setTransferListener(object : androidx.media3.datasource.TransferListener {
                override fun onTransferInitializing(source: androidx.media3.datasource.DataSource, dataSpec: androidx.media3.datasource.DataSpec, isNetwork: Boolean) {
                    if (slot.isActiveRole) LivePlaybackMetricsV2.onTransferInitializing(source, dataSpec, isNetwork)
                }
                override fun onTransferStart(source: androidx.media3.datasource.DataSource, dataSpec: androidx.media3.datasource.DataSpec, isNetwork: Boolean) {
                    if (slot.isActiveRole) LivePlaybackMetricsV2.onTransferStart(source, dataSpec, isNetwork)
                }
                override fun onBytesTransferred(source: androidx.media3.datasource.DataSource, dataSpec: androidx.media3.datasource.DataSpec, isNetwork: Boolean, bytesTransferred: Int) {
                    if (slot.isActiveRole) LivePlaybackMetricsV2.onBytesTransferred(source, dataSpec, isNetwork, bytesTransferred)
                }
                override fun onTransferEnd(source: androidx.media3.datasource.DataSource, dataSpec: androidx.media3.datasource.DataSpec, isNetwork: Boolean) {
                    if (slot.isActiveRole) LivePlaybackMetricsV2.onTransferEnd(source, dataSpec, isNetwork)
                }
            })
        }
        if (slot.isActiveRole) LivePlaybackMetricsV2.beginEpisode(media.episodeId)
        val upstreamFactory = DefaultDataSource.Factory(appContext, httpFactory)
        val cachedFactory = mediaCache.wrap(upstreamFactory, media.playbackUrl, media.isProtected, emptyMap(), media.cacheScopeKey)
        val source: MediaSource = DefaultMediaSourceFactory(cachedFactory).createMediaSource(item)
        slot.player.setMediaSource(source)
        (texturesBySlotId[slot.id] ?: texturesByKey[key])?.let { attachExclusively(slot, it) }
    }

    fun enqueueNextOnActive(mediaIdTag: String, media: PreparedMediaStream) {
        val item = buildMediaItem(mediaIdTag, media)
        val httpFactory = OkHttpDataSource.Factory(httpClient).setTransferListener(LivePlaybackMetricsV2)
        val upstreamFactory = DefaultDataSource.Factory(appContext, httpFactory)
        val cachedFactory = mediaCache.wrap(upstreamFactory, media.playbackUrl, media.isProtected, emptyMap(), media.cacheScopeKey)
        val source = DefaultMediaSourceFactory(cachedFactory).createMediaSource(item)
        activeSlot.player.addMediaSource(source)
    }

    /** Updates only the logical binding after a queued item transition; the same ExoPlayer/source keeps running. */
    fun adoptQueuedMedia(key: String, media: PreparedMediaStream) {
        val slot = activeSlot
        slot.boundKey = key
        slot.boundStreamId = media.streamId
        slot.boundEpisodeId = media.episodeId
        slot.cacheWorkId = media.cacheWorkId
        slot.cacheEpisodeIndex = media.cacheEpisodeIndex
        // Keep the active first-frame state across same-player playlist transitions.
        // Media3 does not guarantee another onRenderedFirstFrame callback for every item advance.
        slot.errorClass = ""
        slot.errorCode = 0
        slot.videoWidth = media.width
        slot.videoHeight = media.height
        LivePlaybackMetricsV2.beginEpisode(media.episodeId, media.width, media.height, preserveDecoder = true)
        val cacheWorkId = media.cacheWorkId
        val cacheEpisodeIndex = media.cacheEpisodeIndex
        val backCacheEpisodes = playbackLabStore.activeConfig.backCacheEpisodes
        cacheWindowOps.trySend { mediaCache.setActiveEpisode(cacheWorkId, cacheEpisodeIndex, backCacheEpisodes) }
        publishSnapshot()
    }

    fun promoteWarmupIfMatches(
        expectedKey: String,
        speed: Float = 1f,
        requireReady: Boolean = false,
        requireFirstFrame: Boolean = false,
    ): Boolean {
        val warm = warmupSlot ?: return false
        if (warm.boundKey != expectedKey) return false
        if (requireReady && warm.player.playbackState != Player.STATE_READY) return false
        if (requireFirstFrame && !warm.firstFrameRendered) return false

        val normalizedSpeed = speed.coerceIn(0.5f, 5f)
        val maxPreRollDriftMs = maxOf(250L, (300.0 * normalizedSpeed).toLong())
        val switchStartedNanos = System.nanoTime()
        val oldActive = activeSlot
        DebugCrashRecorderV2.record(
            "player.promote_begin",
            "from=${oldActive.id}; to=${warm.id}; ready=${warm.player.playbackState == Player.STATE_READY}; " +
                "firstFrame=${warm.firstFrameRendered}; oldBound=${oldActive.boundKey.isNotBlank()}; newCodec=${warm.sourceCodec}",
            durable = true,
        )
        oldActive.player.playWhenReady = false
        oldActive.player.pause()
        oldActive.player.volume = 0f
        oldActive.isActiveRole = false
        oldActive.firstFrameRendered = false
        // Retire the old binding before delayed stop so rapid back/forward gestures cannot promote it.
        oldActive.boundKey = ""
        oldActive.boundStreamId = ""
        oldActive.boundEpisodeId = ""
        oldActive.cacheWorkId = ""
        oldActive.cacheEpisodeIndex = 0
        oldActive.errorClass = ""
        oldActive.errorCode = 0
        oldActive.videoWidth = 0
        oldActive.videoHeight = 0
        oldActive.sourceCodec = ""
        oldActive.sourceProtected = false

        warm.isActiveRole = true
        activeSlot = warm
        warmupSlot = oldActive
        runCatching { onActiveSlotVisualSwap?.invoke(activeSlot.id) }

        if (warm.requestedStartPositionMs == 0L && warm.player.currentPosition > maxPreRollDriftMs) {
            warm.player.seekTo(0L)
        }
        LivePlaybackMetricsV2.beginEpisode(
            warm.boundEpisodeId,
            warm.videoWidth,
            warm.videoHeight,
            preserveDecoder = true,
        )
        // Warmup listeners deliberately avoid polluting active metrics. Apply the ready slot's
        // actual decoder/formats now so a relay never reports the previous slot's codec forever.
        warm.initializedDecoderName.takeIf { it.isNotBlank() }?.let {
            LivePlaybackMetricsV2.onDecoderInitialized(it)
        }
        warm.initializedVideoFormat?.let { LivePlaybackMetricsV2.onVideoFormat(it) }
        warm.initializedAudioFormat?.let { LivePlaybackMetricsV2.onAudioFormat(it) }
        (texturesBySlotId[activeSlot.id] ?: activeSlot.texture ?: texturesByKey[expectedKey])
            ?.let { attachExclusively(activeSlot, it) }

        if (kotlin.math.abs(activeSlot.player.playbackParameters.speed - normalizedSpeed) > 0.001f) {
            activeSlot.player.setPlaybackParameters(PlaybackParameters(normalizedSpeed))
        }
        activeSlot.player.volume = 1f
        if (!activeSlot.player.playWhenReady) {
            activeSlot.player.playWhenReady = true
            activeSlot.player.play()
        }

        lastSwitchLatencyMs = ((System.nanoTime() - switchStartedNanos) / 1_000_000L).coerceAtLeast(0L)
        DebugCrashRecorderV2.record(
            "player.promote_complete",
            "activeSlot=${activeSlot.id}; latencyMs=${lastSwitchLatencyMs}; codec=${activeSlot.sourceCodec}",
            durable = true,
        )

        val cacheWorkId = warm.cacheWorkId
        val cacheEpisodeIndex = warm.cacheEpisodeIndex
        val backCacheEpisodes = playbackLabStore.activeConfig.backCacheEpisodes
        cacheWindowOps.trySend { mediaCache.setActiveEpisode(cacheWorkId, cacheEpisodeIndex, backCacheEpisodes) }
        mainHandler.post {
            if (activeSlot === warm && warm.boundKey == expectedKey) {
                warm.player.setAudioAttributes(mediaAudioAttributes, true)
                onActivePlayerChanged?.invoke(warm.player)
            }
        }
        cacheScope.launch(Dispatchers.Main) {
            delay(350L)
            if (warmupSlot === oldActive && oldActive.boundKey.isBlank()) {
                oldActive.player.setAudioAttributes(mediaAudioAttributes, false)
                oldActive.player.stop()
                oldActive.player.clearMediaItems()
                publishSnapshot()
            }
        }
        publishSnapshot()
        return true
    }

    fun discardIfBound(key: String) {
        val slot = warmupSlot ?: return
        if (slot.boundKey == key) {
            slot.player.playWhenReady = false
            slot.player.pause()
            slot.player.stop()
            slot.player.clearMediaItems()
            detachSlotTexture(slot)
            slot.boundKey = ""
            slot.boundStreamId = ""
            slot.firstFrameRendered = false
            slot.errorClass = ""
            slot.errorCode = 0
            slot.videoWidth = 0
            slot.videoHeight = 0
            slot.sourceCodec = ""
            slot.sourceProtected = false
            DebugCrashRecorderV2.record("player.discard_warmup", "slot=${slot.id}", durable = true)
            publishSnapshot()
        }
    }

    fun stopActiveIfBound(key: String) {
        val slot = activeSlot
        if (slot.boundKey != key) return
        DebugCrashRecorderV2.record(
            "player.stop_active",
            "slot=${slot.id}; codec=${slot.sourceCodec}; positionMs=${slot.player.currentPosition.coerceAtLeast(0L)}",
            durable = true,
        )
        slot.player.playWhenReady = false
        slot.player.pause()
        slot.player.stop()
        slot.player.clearMediaItems()
        slot.boundKey = ""
        slot.boundStreamId = ""
        slot.firstFrameRendered = false
        slot.errorClass = ""
        slot.errorCode = 0
        slot.videoWidth = 0
        slot.videoHeight = 0
        slot.sourceCodec = ""
        slot.sourceProtected = false
        publishSnapshot()
    }

    fun pauseAll() {
        DebugCrashRecorderV2.record("player.pause_all", "activeSlot=${activeSlot.id}; warmupPresent=${warmupSlot != null}", durable = true)
        activeSlot.player.playWhenReady = false
        activeSlot.player.pause()
        warmupSlot?.player?.apply {
            playWhenReady = false
            pause()
        }
        publishSnapshot()
    }

    /** Returns true when playback is requested to play/buffer, false when paused. */
    fun pauseOrResume(): Boolean {
        val player = activeSlot.player
        val shouldPause = shouldPausePlayerForToggleV2(
            isPlaying = player.isPlaying,
            playWhenReady = player.playWhenReady,
            playbackState = player.playbackState,
        )
        DebugCrashRecorderV2.record(
            "player.pause_or_resume",
            "slot=${activeSlot.id}; beforePlaying=${player.isPlaying}; playWhenReady=${player.playWhenReady}; state=${player.playbackState}; positionMs=${player.currentPosition.coerceAtLeast(0L)}",
            durable = true,
        )
        if (shouldPause) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0L)
            player.play()
        }
        publishSnapshot()
        return !shouldPause
    }

    fun setSpeed(speed: Float) {
        val params = PlaybackParameters(speed.coerceIn(0.5f, 5f))
        activeSlot.player.setPlaybackParameters(params)
        warmupSlot?.player?.setPlaybackParameters(params)
    }

    fun setScrubbingSeekMode(scrubbing: Boolean) {
        activeSlot.player.setSeekParameters(if (scrubbing) SeekParameters.CLOSEST_SYNC else SeekParameters.EXACT)
    }

    private fun publishSnapshot() {
        mutableSnapshot.value = PlayerPoolSnapshot(
            activeKey = activeSlot.boundKey,
            warmupKey = warmupSlot?.boundKey.orEmpty(),
            activeFirstFrameRendered = activeSlot.firstFrameRendered,
            warmupFirstFrameRendered = warmupSlot?.firstFrameRendered ?: false,
            activeState = activeSlot.player.playbackState,
            activePlayWhenReady = activeSlot.player.playWhenReady,
            activeIsPlaying = activeSlot.player.isPlaying,
            activeVideoWidth = activeSlot.videoWidth,
            activeVideoHeight = activeSlot.videoHeight,
            warmupVideoWidth = warmupSlot?.videoWidth ?: 0,
            warmupVideoHeight = warmupSlot?.videoHeight ?: 0,
            errorClass = activeSlot.errorClass.ifBlank { warmupSlot?.errorClass.orEmpty() },
            activeErrorClass = activeSlot.errorClass,
            activeErrorCode = activeSlot.errorCode,
            activeSlotId = activeSlot.id,
            warmupSlotId = warmupSlot?.id.orEmpty(),
            warmupState = warmupSlot?.player?.playbackState ?: Player.STATE_IDLE,
            lastSwitchLatencyMs = lastSwitchLatencyMs,
        )
        if (!DebugCrashRecorderV2.isEnabled) return
        runCatching {
            val active = activeSlot
            val warmup = warmupSlot
            DebugCrashRecorderV2.updatePlayerSnapshot(
                buildString {
                    appendLine("dualCore=$enableDualCore")
                    appendLine(
                        "bufferBudgetPerPlayerBytes=${bufferPolicy.targetBufferBytes}; " +
                            "maxBufferMs=${bufferPolicy.maxBufferMs}; backBufferMs=${bufferPolicy.backBufferMs}; " +
                            "prioritizeTimeOverSize=${bufferPolicy.prioritizeTimeOverSizeThresholds}",
                    )
                    appendLine(
                        "active: slot=${active.id}; bound=${active.boundKey.isNotBlank()}; " +
                            "state=${active.player.playbackState}; playWhenReady=${active.player.playWhenReady}; " +
                            "isPlaying=${active.player.isPlaying}; positionMs=${active.player.currentPosition.coerceAtLeast(0L)}; " +
                            "durationMs=${active.player.duration.coerceAtLeast(0L)}; firstFrame=${active.firstFrameRendered}; " +
                            "codec=${active.sourceCodec}; protected=${active.sourceProtected}; " +
                            "size=${active.videoWidth}x${active.videoHeight}; error=${active.errorClass}; " +
                            "errorCode=${active.errorCode}; textureAttached=${active.texture != null}; " +
                            "textureAvailable=${active.texture?.isAvailable ?: false}",
                    )
                    appendLine(
                        if (warmup == null) "warmup: absent"
                        else "warmup: slot=${warmup.id}; bound=${warmup.boundKey.isNotBlank()}; " +
                            "state=${warmup.player.playbackState}; playWhenReady=${warmup.player.playWhenReady}; " +
                            "isPlaying=${warmup.player.isPlaying}; firstFrame=${warmup.firstFrameRendered}; " +
                            "codec=${warmup.sourceCodec}; protected=${warmup.sourceProtected}; " +
                            "size=${warmup.videoWidth}x${warmup.videoHeight}; error=${warmup.errorClass}; " +
                            "errorCode=${warmup.errorCode}; textureAttached=${warmup.texture != null}; " +
                            "textureAvailable=${warmup.texture?.isAvailable ?: false}",
                    )
                    appendLine("lastSwitchLatencyMs=${lastSwitchLatencyMs ?: -1L}")
                },
            )
        }
    }

    override fun close() {
        DebugCrashRecorderV2.record("player_pool.close", "dualCore=$enableDualCore", durable = true)
        runCatching { activeSlot.player.release() }
        runCatching { warmupSlot?.player?.release() }
        cacheWindowOps.close()
        cacheScope.cancel()
        mediaCache.release()
        LoopbackOkHttpFactory.evictIdleConnections()
    }
}
