@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.beixiaoguo.player.v2

import android.content.Context
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.SystemClock
import android.view.TextureView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import okhttp3.OkHttpClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Low-frequency lifecycle snapshot. High-frequency position is kept in PlaybackPosition separately. */
data class PlayerPoolSnapshot(
    val activeKey: String = "",
    val warmupKey: String = "",
    val activeFirstFrameRendered: Boolean = false,
    val warmupFirstFrameRendered: Boolean = false,
    val activeState: Int = Player.STATE_IDLE,
    val errorClass: String = "",
)

object Media3CodecCapabilitiesV2 {
    fun playbackOptionsJson(): String {
        val codecs = runCatching {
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
        }.getOrDefault(listOf("h264"))
        val preferred = listOf("h264", "hevc", "av1", "vp9").filter { it in codecs }
        val capabilities = org.json.JSONObject()
            .put("supported_codecs", org.json.JSONArray(codecs))
            .put("preferred_codecs", org.json.JSONArray(preferred))
        return org.json.JSONObject().put("quality", "").put("capabilities", capabilities).toString()
    }
}

/**
 * Phone Active + Warmup ExoPlayer pool. TV uses enableDualCore=false to stay
 * within older device decoder limits. Media bytes/ranges are cached only in Core.
 */
class DualPlayerPool(
    context: Context,
    val enableDualCore: Boolean,
    private val httpClient: OkHttpClient = LoopbackOkHttpFactory.client,
) : AutoCloseable {
    private val appContext = context.applicationContext
    private val mutableSnapshot = MutableStateFlow(PlayerPoolSnapshot())
    val snapshot: StateFlow<PlayerPoolSnapshot> = mutableSnapshot.asStateFlow()

    class Slot internal constructor(val id: String, val player: ExoPlayer) {
        var boundKey: String = ""
            internal set
        var boundStreamId: String = ""
            internal set
        var texture: TextureView? = null
            internal set
        var firstFrameRendered: Boolean = false
            internal set
        var preparedAtElapsedMs: Long = 0L
            internal set
        var isActiveRole: Boolean = false
            internal set
        var errorClass: String = ""
            internal set
    }

    var activeSlot: Slot = createSlot("slot-A", true)
        private set
    var warmupSlot: Slot? = if (enableDualCore) createSlot("slot-B", false) else null
        private set

    private fun createSlot(id: String, active: Boolean): Slot {
        val renderers = DefaultRenderersFactory(appContext)
            .forceEnableMediaCodecAsynchronousQueueing()
            .setEnableDecoderFallback(true)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 60_000, 250, 1_000)
            .setBackBuffer(15_000, true)
            .build()
        val audio = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .setUsage(C.USAGE_MEDIA)
            .build()
        val player = ExoPlayer.Builder(appContext, renderers)
            .setLoadControl(loadControl)
            .setAudioAttributes(audio, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
        val slot = Slot(id, player).apply { isActiveRole = active }
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                publishSnapshot()
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                slot.errorClass = error.javaClass.simpleName.take(80)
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
                if (!slot.isActiveRole) {
                    // Decode the adjacent page silently, then hold its TextureView frame.
                    player.volume = 0f
                    player.playWhenReady = false
                    player.pause()
                }
                publishSnapshot()
            }
        })
        return slot
    }

    fun attachActiveTexture(key: String, view: TextureView) = attach(activeSlot, view)

    fun attachWarmupTexture(key: String, view: TextureView) {
        warmupSlot?.let { attach(it, view) }
    }

    private fun attach(slot: Slot, view: TextureView) {
        if (slot.texture === view) return
        slot.texture?.let { old -> runCatching { slot.player.clearVideoTextureView(old) } }
        slot.texture = view
        runCatching { slot.player.setVideoTextureView(view) }
        publishSnapshot()
    }

    fun detachTexture(view: TextureView) {
        listOfNotNull(activeSlot, warmupSlot).forEach { slot ->
            if (slot.texture === view) {
                runCatching { slot.player.clearVideoTextureView(view) }
                slot.texture = null
            }
        }
        publishSnapshot()
    }

    fun startActive(key: String, media: PreparedMediaStream, speed: Float = 1f): Boolean {
        val slot = activeSlot
        if (slot.boundKey == key && slot.boundStreamId == media.streamId) {
            slot.texture?.let { runCatching { slot.player.setVideoTextureView(it) } }
            slot.player.volume = 1f
            slot.player.setPlaybackParameters(PlaybackParameters(speed.coerceIn(0.25f, 3f)))
            slot.player.playWhenReady = true
            slot.player.play()
            publishSnapshot()
            return true
        }
        resetSlot(slot, key, media)
        slot.player.volume = 1f
        slot.player.setPlaybackParameters(PlaybackParameters(speed.coerceIn(0.25f, 3f)))
        slot.player.playWhenReady = true
        slot.player.prepare()
        slot.player.play()
        publishSnapshot()
        return true
    }

    /** Render the neighbor's first frame in silence. False means TV/single-player mode. */
    fun prepareWarmup(key: String, media: PreparedMediaStream): Boolean {
        val slot = warmupSlot ?: return false
        if (slot.boundKey == key && slot.boundStreamId == media.streamId) return true
        resetSlot(slot, key, media)
        slot.player.volume = 0f
        slot.player.playWhenReady = true
        slot.player.prepare()
        slot.player.play()
        publishSnapshot()
        return true
    }

    private fun resetSlot(slot: Slot, key: String, media: PreparedMediaStream) {
        slot.player.playWhenReady = false
        slot.player.pause()
        slot.player.stop()
        slot.player.clearMediaItems()
        slot.boundKey = key
        slot.boundStreamId = media.streamId
        slot.firstFrameRendered = false
        slot.errorClass = ""
        slot.preparedAtElapsedMs = SystemClock.elapsedRealtime()
        val item = MediaItem.Builder().setMediaId(key).setUri(media.playbackUrl).build()
        val dataSource = DefaultDataSource.Factory(appContext, OkHttpDataSource.Factory(httpClient))
        val source: MediaSource = DefaultMediaSourceFactory(dataSource).createMediaSource(item)
        slot.player.setMediaSource(source)
        slot.texture?.let { runCatching { slot.player.setVideoTextureView(it) } }
    }

    /** Promote the prepared player without releasing its decoder, media source or TextureView. */
    fun promoteWarmupIfMatches(expectedKey: String, speed: Float = 1f): Boolean {
        val warm = warmupSlot ?: return false
        if (warm.boundKey != expectedKey) return false
        val oldActive = activeSlot
        oldActive.player.playWhenReady = false
        oldActive.player.pause()
        oldActive.player.volume = 0f
        oldActive.isActiveRole = false
        warm.isActiveRole = true
        activeSlot = warm
        warmupSlot = oldActive
        activeSlot.player.volume = 1f
        activeSlot.player.setPlaybackParameters(PlaybackParameters(speed.coerceIn(0.25f, 3f)))
        activeSlot.player.playWhenReady = true
        activeSlot.player.play()
        publishSnapshot()
        return true
    }

    /** Clear only a non-active slot; the caller unregisters its matching Core stream. */
    fun discardIfBound(key: String) {
        val slot = warmupSlot ?: return
        if (slot.boundKey == key) {
            slot.player.playWhenReady = false
            slot.player.pause()
            slot.player.stop()
            slot.player.clearMediaItems()
            slot.boundKey = ""
            slot.boundStreamId = ""
            slot.firstFrameRendered = false
            slot.errorClass = ""
            publishSnapshot()
        }
    }

    fun pauseOrResume() {
        if (activeSlot.player.isPlaying) activeSlot.player.pause() else activeSlot.player.play()
        publishSnapshot()
    }

    fun setSpeed(speed: Float) {
        activeSlot.player.setPlaybackParameters(PlaybackParameters(speed.coerceIn(0.25f, 3f)))
    }

    private fun publishSnapshot() {
        mutableSnapshot.value = PlayerPoolSnapshot(
            activeKey = activeSlot.boundKey,
            warmupKey = warmupSlot?.boundKey.orEmpty(),
            activeFirstFrameRendered = activeSlot.firstFrameRendered,
            warmupFirstFrameRendered = warmupSlot?.firstFrameRendered ?: false,
            activeState = activeSlot.player.playbackState,
            errorClass = activeSlot.errorClass.ifBlank { warmupSlot?.errorClass.orEmpty() },
        )
    }

    override fun close() {
        runCatching { activeSlot.player.release() }
        runCatching { warmupSlot?.player?.release() }
        LoopbackOkHttpFactory.evictIdleConnections()
    }
}
