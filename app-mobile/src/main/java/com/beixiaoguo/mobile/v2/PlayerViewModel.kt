package com.beixiaoguo.mobile.v2

import android.view.TextureView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beixiaoguo.player.v2.DualPlayerPool
import com.beixiaoguo.player.v2.Media3CodecCapabilitiesV2
import com.beixiaoguo.player.v2.PlaybackOrchestrator
import com.beixiaoguo.player.v2.PlaybackPosition
import com.beixiaoguo.player.v2.PlaybackStatus
import com.beixiaoguo.player.v2.PlaybackUiState
import com.beixiaoguo.player.v2.PlayerPoolSnapshot
import com.beixiaoguo.player.v2.PreparedMediaStream
import com.beixiaoguo.domain.v2.PlaybackVariantV2
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.StateFlow

/** Owns player controls and flows; the feed observes only low-frequency state. */
class PlayerViewModel(
    private val playback: PlaybackOrchestrator,
    private val pool: DualPlayerPool,
) : ViewModel() {
    val uiState: StateFlow<PlaybackUiState> = playback.uiState
    val position: StateFlow<PlaybackPosition> = playback.position
    val snapshot: StateFlow<PlayerPoolSnapshot> = pool.snapshot
    val supportsWarmup: Boolean get() = pool.enableDualCore
    private val episodeByStreamId = ConcurrentHashMap<String, String>()
    private val preparedByStreamId = ConcurrentHashMap<String, PreparedMediaStream>()

    init {
        viewModelScope.launch {
            while (isActive) {
                delay(250L)
                val slot = pool.activeSlot
                val streamId = slot.boundStreamId
                if (streamId.isNotBlank() && slot.player.isPlaying) {
                    playback.publishPosition(
                        PlaybackPosition(
                            episodeId = episodeByStreamId[streamId].orEmpty(),
                            positionMs = slot.player.currentPosition.coerceAtLeast(0L),
                            bufferedPositionMs = slot.player.bufferedPosition.coerceAtLeast(0L),
                            durationMs = slot.player.duration.takeIf { it > 0L } ?: 0L,
                        )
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
        episodeByStreamId[prepared.streamId] = episodeId
        preparedByStreamId[prepared.streamId] = prepared
        return prepared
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
    fun isActiveBinding(key: String, streamId: String): Boolean = pool.isActiveBinding(key, streamId)
    fun bindTextureForKey(key: String, texture: TextureView) = pool.bindTextureForKey(key, texture)
    fun attachActiveTexture(key: String, texture: TextureView) = pool.attachActiveTexture(key, texture)
    fun attachWarmupTexture(key: String, texture: TextureView) = pool.attachWarmupTexture(key, texture)
    fun detachTexture(texture: TextureView) = pool.detachTexture(texture)
    fun pauseForBackground() {
        pool.pauseAll()
        playback.updateUiState { it.copy(status = PlaybackStatus.PAUSED, isPlaying = false) }
    }

    fun startActive(key: String, media: PreparedMediaStream, resumePositionMs: Long = 0L) {
        pool.startActive(key, media, startPositionMs = resumePositionMs)
        playback.updateUiState {
            it.copy(
                status = PlaybackStatus.PLAYING,
                episodeId = media.episodeId,
                variantTitle = media.definition,
                decoderName = media.codec,
                videoWidth = media.width,
                videoHeight = media.height,
                availableVariants = media.variants.map { it.label },
                isPlaying = true,
                errorMessage = "",
            )
        }
    }

    fun prepareWarmup(key: String, media: PreparedMediaStream, resumePositionMs: Long = 0L): Boolean =
        pool.prepareWarmup(key, media, startPositionMs = resumePositionMs)

    fun promoteWarmupIfMatches(key: String): Boolean {
        val promoted = pool.promoteWarmupIfMatches(key)
        if (promoted) {
            val streamId = pool.activeSlot.boundStreamId
            playback.updateUiState {
                it.copy(
                    status = PlaybackStatus.PLAYING,
                    episodeId = episodeByStreamId[streamId].orEmpty(),
                    availableVariants = preparedByStreamId[streamId]?.variants?.map { it.label }.orEmpty(),
                    variantTitle = preparedByStreamId[streamId]?.definition.orEmpty(),
                    isPlaying = true,
                    errorMessage = "",
                )
            }
        }
        return promoted
    }

    fun discardIfBound(key: String) = pool.discardIfBound(key)
    fun stopActiveIfBound(key: String) = pool.stopActiveIfBound(key)

    fun togglePlayback() {
        val wasPlaying = pool.activeSlot.player.isPlaying
        pool.pauseOrResume()
        playback.updateUiState {
            it.copy(status = if (wasPlaying) PlaybackStatus.PAUSED else PlaybackStatus.PLAYING, isPlaying = !wasPlaying)
        }
    }
}
