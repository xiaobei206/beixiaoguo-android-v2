package com.beixiaoguo.mobile.v2

import android.content.Context
import android.view.TextureView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beixiaoguo.player.v2.DebugCrashRecorderV2
import com.beixiaoguo.player.v2.DualPlayerPool
import com.beixiaoguo.player.v2.Media3CodecCapabilitiesV2
import com.beixiaoguo.player.v2.PlaybackOrchestrator
import com.beixiaoguo.player.v2.PlaybackLabStats
import com.beixiaoguo.player.v2.PlaybackLabStore
import com.beixiaoguo.player.v2.PlaybackPosition
import com.beixiaoguo.player.v2.PlaybackStatus
import com.beixiaoguo.player.v2.PlaybackUiState
import com.beixiaoguo.player.v2.PlayerPoolSnapshot
import com.beixiaoguo.player.v2.PreparedMediaStream
import com.beixiaoguo.domain.v2.PlaybackVariantV2
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.CancellationException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.StateFlow

/** Owns player controls and flows; the feed observes only low-frequency state. */
class PlayerViewModel(
    internal val playback: PlaybackOrchestrator,
    internal val pool: DualPlayerPool,
) : ViewModel() {
    val uiState: StateFlow<PlaybackUiState> = playback.uiState
    val position: StateFlow<PlaybackPosition> = playback.position
    val snapshot: StateFlow<PlayerPoolSnapshot> = pool.snapshot
    val supportsWarmup: Boolean get() = pool.enableDualCore
    val playbackLabStore: PlaybackLabStore get() = pool.playbackLabStore
    val applicationContext: Context get() = pool.applicationContext

    fun playbackLabStats(): PlaybackLabStats = pool.playbackLabStats()
    fun hasCachedWorkStartBytes(workId: String): Boolean = pool.hasCachedWorkStartBytes(workId)
    fun clearMediaRamCache() = pool.clearMediaRamCache()
    fun clearMediaDiskCache() = pool.clearMediaDiskCache()
    fun updateFeedCacheWindow(keepWorkIds: Set<String>, unlimitedBack: Boolean) =
        pool.updateFeedCacheWindow(keepWorkIds, unlimitedBack)
    suspend fun prefetchMediaPrefix(media: PreparedMediaStream, maxBytes: Long): Long =
        pool.prefetchMediaPrefix(media, maxBytes)
    fun exportClearMediaStarter(media: PreparedMediaStream, maxBytes: Long, destination: java.io.File): Long =
        pool.exportClearMediaStarter(media, maxBytes, destination)
    fun seedClearMediaStarter(media: PreparedMediaStream, sourceFile: java.io.File, maxBytes: Long): Long =
        pool.seedClearMediaStarter(media, sourceFile, maxBytes)
    private val episodeByStreamId = ConcurrentHashMap<String, String>()
    private val preparedByStreamId = ConcurrentHashMap<String, PreparedMediaStream>()
    private var fallbackAttemptedKey: String? = null
    private var fallbackInProgressKey: String? = null
    @Volatile private var currentSpeed: Float = 1.0f
    private var mediaReplacementJob: Job? = null
    private var replacementGeneration = 0L

    /** The feed must replace its cached stream after a new Core stream becomes active. */
    @Volatile
    var onActiveMediaReplaced: ((key: String, replacement: PreparedMediaStream) -> Unit)? = null

    init {
        viewModelScope.launch {
            pool.snapshot.collect { snapshot ->
                if (snapshot.activeKey.isNotBlank()) {
                    val activePlaying = snapshot.activeIsPlaying
                    val nextStatus = when {
                        snapshot.activeErrorClass.isNotBlank() -> PlaybackStatus.FAILED
                        snapshot.activeState == androidx.media3.common.Player.STATE_ENDED -> PlaybackStatus.ENDED
                        activePlaying -> PlaybackStatus.PLAYING
                        snapshot.activePlayWhenReady &&
                            snapshot.activeState == androidx.media3.common.Player.STATE_BUFFERING -> PlaybackStatus.BUFFERING
                        snapshot.activePlayWhenReady &&
                            snapshot.activeState == androidx.media3.common.Player.STATE_READY -> PlaybackStatus.PLAYING
                        else -> PlaybackStatus.PAUSED
                    }
                    val currentState = uiState.value
                    if (currentState.isPlaying != activePlaying || currentState.status != nextStatus) {
                        playback.updateUiState { it.copy(status = nextStatus, isPlaying = activePlaying) }
                    }
                }
                maybeStartAvcFallback(snapshot)
            }
        }
        viewModelScope.launch {
            while (isActive) {
                delay(250L)
                val slot = pool.activeSlot
                val streamId = slot.boundStreamId
                if (streamId.isNotBlank() && slot.player.isPlaying) {
                    val positionMs = slot.player.currentPosition.coerceAtLeast(0L)
                    val bufferedPositionMs = slot.player.bufferedPosition.coerceAtLeast(0L)
                    val durationMs = slot.player.duration.takeIf { it > 0L } ?: 0L
                    playback.publishPosition(
                        PlaybackPosition(
                            episodeId = episodeByStreamId[streamId].orEmpty(),
                            positionMs = positionMs,
                            bufferedPositionMs = bufferedPositionMs,
                            durationMs = durationMs,
                        )
                    )
                    DebugCrashRecorderV2.updatePlaybackProgress(
                        positionMs = positionMs,
                        bufferedPositionMs = bufferedPositionMs,
                        durationMs = durationMs,
                        codec = slot.sourceCodec,
                    )
                }
            }
        }
    }

    suspend fun prepareEpisode(
        episodeId: String,
        optionsJson: String = Media3CodecCapabilitiesV2.playbackOptionsJson(),
    ): PreparedMediaStream {
        // Resolution may be a background warmup and must never mutate foreground UI/position.
        val prepared = playback.prepareEpisode(
            episodeId = episodeId,
            optionsJson = optionsJson,
            updateForegroundState = false,
        )
        registerPreparedStream(prepared)
        return prepared
    }

    suspend fun prepareEpisodePreferred(
        episodeId: String,
        preferredQuality: String = "",
        preferredCodecs: List<String>? = null,
        contentType: Int = 0,
    ): PreparedMediaStream {
        val prepared = playback.prepareEpisodePreferred(
            episodeId = episodeId,
            preferredQuality = preferredQuality,
            preferredCodecs = preferredCodecs,
            updateForegroundState = false,
            contentType = contentType,
        )
        registerPreparedStream(prepared)
        return prepared
    }

    /** Register stream metadata resolved by Core or inserted into the seamless queue. */
    fun registerPreparedStream(media: PreparedMediaStream) {
        episodeByStreamId[media.streamId] = media.episodeId
        preparedByStreamId[media.streamId] = media
    }

    suspend fun releaseMediaStream(streamId: String) {
        try {
            playback.releaseMediaStream(streamId)
        } finally {
            episodeByStreamId.remove(streamId)
            preparedByStreamId.remove(streamId)
        }
    }

    fun activeKey(): String = pool.activeKey()
    fun activePlaybackSpeed(): Float = pool.activeSlot.player.playbackParameters.speed
    fun isActiveBinding(key: String, streamId: String): Boolean = pool.isActiveBinding(key, streamId)
    fun rebindActiveKey(oldKey: String, newKey: String): Boolean = pool.rebindActiveKey(oldKey, newKey)
    fun aliasTextureKey(oldKey: String, newKey: String) = pool.aliasTextureKey(oldKey, newKey)
    fun activeTextureView(): TextureView? = pool.activeTextureView()
    fun bindTextureForKey(key: String, texture: TextureView) = pool.bindTextureForKey(key, texture)
    fun attachActiveTexture(key: String, texture: TextureView) = pool.attachActiveTexture(key, texture)
    fun attachWarmupTexture(key: String, texture: TextureView) = pool.attachWarmupTexture(key, texture)
    fun detachTexture(texture: TextureView) = pool.detachTexture(texture)
    fun clearSlotTextures() = pool.clearSlotTextures()
    fun pauseForBackground() {
        pool.pauseAll()
        playback.updateUiState { it.copy(status = PlaybackStatus.PAUSED, isPlaying = false) }
    }

    fun startActive(
        key: String,
        media: PreparedMediaStream,
        resumePositionMs: Long = 0L,
        resetFallbackBudget: Boolean = true,
        autoPlay: Boolean = true,
    ) {
        val alreadyBound = pool.isActiveBinding(key, media.streamId)
        if (resetFallbackBudget && !alreadyBound &&
            !media.codec.isAvcCodec() && fallbackInProgressKey != key
        ) fallbackAttemptedKey = null
        pool.startActive(key, media, speed = currentSpeed, startPositionMs = resumePositionMs, autoPlay = autoPlay)
        val activePlayer = pool.activeSlot.player
        val initialPositionMs = if (alreadyBound) activePlayer.currentPosition.coerceAtLeast(0L)
            else resumePositionMs.coerceAtLeast(0L)
        playback.publishPosition(
            PlaybackPosition(
                episodeId = media.episodeId,
                positionMs = initialPositionMs,
                bufferedPositionMs = if (alreadyBound) activePlayer.bufferedPosition.coerceAtLeast(0L) else initialPositionMs,
                durationMs = activePlayer.duration.takeIf { it > 0L } ?: media.durationMs.coerceAtLeast(0L),
            )
        )
        playback.updateUiState {
            it.copy(
                status = if (autoPlay) PlaybackStatus.PLAYING else PlaybackStatus.PAUSED,
                episodeId = media.episodeId,
                variantTitle = media.variantLabel,
                decoderName = media.codec,
                videoWidth = media.width,
                videoHeight = media.height,
                availableVariants = media.variants.map { it.label },
                isPlaying = autoPlay,
                errorMessage = "",
            )
        }
    }

    fun prepareWarmup(key: String, media: PreparedMediaStream, resumePositionMs: Long = 0L): Boolean =
        pool.prepareWarmup(key, media, startPositionMs = resumePositionMs, speed = currentSpeed)

    fun promoteWarmupIfMatches(key: String): Boolean {
        val promoted = pool.promoteWarmupIfMatches(key, speed = currentSpeed)
        if (promoted) {
            val streamId = pool.activeSlot.boundStreamId
            val activePlayer = pool.activeSlot.player
            val prepared = preparedByStreamId[streamId]
            playback.publishPosition(
                PlaybackPosition(
                    episodeId = episodeByStreamId[streamId].orEmpty(),
                    positionMs = activePlayer.currentPosition.coerceAtLeast(0L),
                    bufferedPositionMs = activePlayer.bufferedPosition.coerceAtLeast(0L),
                    durationMs = activePlayer.duration.takeIf { it > 0L } ?: (prepared?.durationMs ?: 0L),
                )
            )
            playback.updateUiState {
                it.copy(
                    status = PlaybackStatus.PLAYING,
                    episodeId = episodeByStreamId[streamId].orEmpty(),
                    availableVariants = preparedByStreamId[streamId]?.variants?.map { it.label }.orEmpty(),
                    variantTitle = preparedByStreamId[streamId]?.variantLabel.orEmpty(),
                    decoderName = preparedByStreamId[streamId]?.codec.orEmpty(),
                    videoWidth = preparedByStreamId[streamId]?.width ?: 0,
                    videoHeight = preparedByStreamId[streamId]?.height ?: 0,
                    isPlaying = true,
                    errorMessage = "",
                )
            }
        }
        return promoted
    }

    fun discardIfBound(key: String) = pool.discardIfBound(key)
    fun stopActiveIfBound(key: String) {
        val wasActive = key.isNotBlank() && pool.activeKey() == key
        pool.stopActiveIfBound(key)
        if (wasActive) {
            playback.publishPosition(PlaybackPosition())
            playback.updateUiState {
                it.copy(
                    status = PlaybackStatus.IDLE,
                    isPlaying = false,
                    errorMessage = "",
                )
            }
        }
    }

    /** Re-resolve through Core with a requested quality/codec; never proxy a candidate URL directly. */
    fun switchVariant(label: String) {
        val slot = pool.activeSlot
        val key = slot.boundKey
        val oldStreamId = slot.boundStreamId
        val current = preparedByStreamId[oldStreamId] ?: return
        val target = current.variants.firstOrNull { it.label == label } ?: return
        if (target.label == current.variantLabel) return

        mediaReplacementJob?.cancel()
        fallbackInProgressKey = null
        val token = ++replacementGeneration
        mediaReplacementJob = viewModelScope.launch {
            val quality = target.definition.ifBlank { target.quality }
            val codecs = target.codec.takeIf { it.isNotBlank() }?.let(::listOf)
            val replacement = try {
                prepareEpisodePreferred(current.episodeId, quality, codecs, current.contentType)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (token == replacementGeneration) playback.updateUiState {
                    it.copy(errorMessage = "清晰度切换失败（" + error.javaClass.simpleName + "）")
                }
                return@launch
            }
            if (token != replacementGeneration || !pool.isActiveBinding(key, oldStreamId)) {
                runCatching { releaseMediaStream(replacement.streamId) }
                return@launch
            }
            replacement.inheritCacheScopeFrom(current)
            fallbackAttemptedKey = null
            // Re-check at commit time: the user may pause or background the app while Core
            // resolves the replacement. A stale true intent must not restart playback afterward.
            val resumePlayback = pool.activeSlot.player.playWhenReady
            // Resolve may take seconds; sample immediately before swapping to avoid jumping backward.
            val resumePosition = pool.activeSlot.player.currentPosition.coerceAtLeast(0L)
            pool.stopActiveIfBound(key)
            startActive(key, replacement, resumePosition, autoPlay = resumePlayback)
            onActiveMediaReplaced?.invoke(key, replacement)
            if (oldStreamId != replacement.streamId) runCatching { releaseMediaStream(oldStreamId) }
        }
    }

    private fun maybeStartAvcFallback(snapshot: PlayerPoolSnapshot) {
        val code = snapshot.activeErrorCode
        val key = snapshot.activeKey
        if (code !in 4000..4999 || key.isBlank() ||
            fallbackAttemptedKey == key || fallbackInProgressKey == key
        ) return
        val slot = pool.activeSlot
        if (slot.boundKey != key) return
        val oldStreamId = slot.boundStreamId
        val episodeId = episodeByStreamId[oldStreamId] ?: return
        val previous = preparedByStreamId[oldStreamId] ?: return
        if (previous.codec.isAvcCodec()) {
            fallbackAttemptedKey = key
            return
        }
        mediaReplacementJob?.cancel()
        val token = ++replacementGeneration
        fallbackAttemptedKey = key
        fallbackInProgressKey = key
        mediaReplacementJob = viewModelScope.launch {
            try {
                val quality = previous.definition
                val fallback = prepareEpisodePreferred(
                    episodeId = episodeId,
                    preferredQuality = quality,
                    preferredCodecs = listOf("h264"),
                    contentType = previous.contentType,
                )
                if (token != replacementGeneration || !pool.isActiveBinding(key, oldStreamId)) {
                    if (fallback.streamId != oldStreamId) runCatching { releaseMediaStream(fallback.streamId) }
                    return@launch
                }
                if (!fallback.codec.isAvcCodec()) {
                    if (fallback.streamId != oldStreamId) runCatching { releaseMediaStream(fallback.streamId) }
                    playback.updateUiState { it.copy(errorMessage = "Core 未提供可用的 AVC 降级变体。") }
                    return@launch
                }
                fallback.inheritCacheScopeFrom(previous)
                // Do not restart sound if the user paused or the app went to background while
                // the fallback stream was being prepared. Also sample position after resolution.
                val resumePosition = pool.activeSlot.player.currentPosition.coerceAtLeast(0L)
                val resumePlayback = pool.activeSlot.player.playWhenReady
                pool.stopActiveIfBound(key)
                startActive(
                    key,
                    fallback,
                    resumePosition,
                    resetFallbackBudget = false,
                    autoPlay = resumePlayback,
                )
                onActiveMediaReplaced?.invoke(key, fallback)
                if (oldStreamId != fallback.streamId) runCatching { releaseMediaStream(oldStreamId) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (token == replacementGeneration) {
                    playback.updateUiState { it.copy(errorMessage = "AVC 自动降级失败（" + error.javaClass.simpleName + "）") }
                }
            } finally {
                if (fallbackInProgressKey == key) fallbackInProgressKey = null
            }
        }
    }

    private fun String.isAvcCodec(): Boolean = lowercase() in setOf("h264", "avc", "avc1")

    fun togglePlayback() {
        val willPlay = pool.pauseOrResume()
        val playerState = pool.activeSlot.player.playbackState
        val nextStatus = when {
            !willPlay -> PlaybackStatus.PAUSED
            playerState == androidx.media3.common.Player.STATE_BUFFERING -> PlaybackStatus.BUFFERING
            else -> PlaybackStatus.PLAYING
        }
        playback.updateUiState {
            it.copy(status = nextStatus, isPlaying = pool.activeSlot.player.isPlaying)
        }
    }

    fun setSpeed(speed: Float) {
        val normalized = speed.coerceIn(0.5f, 5.0f)
        currentSpeed = normalized
        pool.setSpeed(normalized)
    }

    /** Temporary gesture speed; must not overwrite the persisted user preference. */
    fun setTemporarySpeed(speed: Float) = pool.setSpeed(speed.coerceIn(0.5f, 5.0f))

    fun resumePlayback() {
        val slot = pool.activeSlot
        if (slot.boundKey.isBlank()) return
        slot.player.setPlaybackParameters(androidx.media3.common.PlaybackParameters(currentSpeed))
        slot.player.playWhenReady = true
        slot.player.play()
        playback.updateUiState { it.copy(status = PlaybackStatus.PLAYING, isPlaying = true) }
    }

    fun isActuallyPlaying(): Boolean = pool.activeSlot.player.isPlaying

    fun seekTo(positionMs: Long) {
        val slot = pool.activeSlot
        val targetPlayer = slot.player
        val streamId = slot.boundStreamId
        val prepared = preparedByStreamId[streamId]
        val duration = targetPlayer.duration.takeIf { it > 0L } ?: (prepared?.durationMs ?: 0L)
        val clamped = if (duration > 0L) positionMs.coerceIn(0L, duration) else positionMs.coerceAtLeast(0L)
        targetPlayer.seekTo(clamped)
        if (streamId.isNotBlank()) {
            playback.publishPosition(
                PlaybackPosition(
                    episodeId = episodeByStreamId[streamId].orEmpty(),
                    positionMs = clamped,
                    bufferedPositionMs = targetPlayer.bufferedPosition.coerceAtLeast(0L),
                    durationMs = duration.coerceAtLeast(0L),
                )
            )
        }
    }

    fun seekBy(deltaMs: Long) {
        val targetPlayer = pool.activeSlot.player
        val duration = targetPlayer.duration.takeIf { it > 0L }
            ?: (preparedByStreamId[pool.activeSlot.boundStreamId]?.durationMs ?: Long.MAX_VALUE)
        seekTo((targetPlayer.currentPosition + deltaMs).coerceIn(0L, duration))
    }

    fun setScrubbingSeekMode(scrubbing: Boolean) = pool.setScrubbingSeekMode(scrubbing)

    fun currentPositionMs(): Long = pool.activeSlot.player.currentPosition.coerceAtLeast(0L)

    fun pausePlayback() {
        pool.activeSlot.player.pause()
        playback.updateUiState { it.copy(status = PlaybackStatus.PAUSED, isPlaying = false) }
    }

    fun forgetMediaStreamRecord(streamId: String) {
        episodeByStreamId.remove(streamId)
        preparedByStreamId.remove(streamId)
    }

    fun activeStreamId(): String = pool.activeSlot.boundStreamId

    fun warmupStreamId(): String = pool.warmupSlot?.boundStreamId.orEmpty()

    fun currentDecoderName(): String = uiState.value.decoderName.take(80)
}
