package com.beixiaoguo.player.v2

import com.beixiaoguo.ffi.v2.CoreV2Gateway
import com.beixiaoguo.ffi.v2.ProxyStreamRegistration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * M1 playback coordination boundary. M2 adds Media3 player slots and surface
 * ownership here; this layer tracks each Core media stream by its real streamId.
 */
class PlaybackOrchestrator(
    private val gateway: CoreV2Gateway,
    private val nowMs: () -> Long = System::currentTimeMillis,
) : PlaybackController {
    private val mutableUiState = MutableStateFlow(PlaybackUiState())
    private val mutablePosition = MutableStateFlow(PlaybackPosition())

    override val uiState = mutableUiState.asStateFlow()
    override val position = mutablePosition.asStateFlow()

    suspend fun resolveEpisode(episodeId: String, optionsJson: String = "{}"): PlaybackResolution {
        mutableUiState.value = mutableUiState.value.copy(
            status = PlaybackStatus.RESOLVING,
            episodeId = episodeId,
            errorMessage = "",
        )
        return try {
            val response = gateway.resolvePlayback(episodeId, optionsJson)
            val resolution = PlaybackResolution(episodeId, response, nowMs())
            mutablePosition.value = PlaybackPosition(episodeId = episodeId)
            mutableUiState.value = mutableUiState.value.copy(
                status = PlaybackStatus.READY,
                episodeId = episodeId,
                errorMessage = "",
            )
            resolution
        } catch (cancelled: CancellationException) {
            mutableUiState.value = mutableUiState.value.copy(
                status = PlaybackStatus.IDLE,
                episodeId = episodeId,
            )
            throw cancelled
        } catch (error: Exception) {
            mutableUiState.value = mutableUiState.value.copy(
                status = PlaybackStatus.FAILED,
                episodeId = episodeId,
                errorMessage = error.javaClass.simpleName.take(80),
            )
            throw error
        }
    }

    suspend fun registerMediaStream(upstreamHttpsUrl: String): ProxyStreamRegistration =
        gateway.registerMediaProxyStream(upstreamHttpsUrl, includePathTokenUrl = true)

    suspend fun releaseMediaStream(streamId: String) {
        gateway.unregisterMediaProxyStream(streamId)
    }

    suspend fun cancelPlaybackResolution() {
        gateway.cancelPlaybackResolution()
    }

    fun publishPosition(position: PlaybackPosition) {
        mutablePosition.value = position.copy(
            positionMs = position.positionMs.coerceAtLeast(0L),
            bufferedPositionMs = position.bufferedPositionMs.coerceAtLeast(0L),
            durationMs = position.durationMs.coerceAtLeast(0L),
        )
    }

    fun updateUiState(transform: (PlaybackUiState) -> PlaybackUiState) {
        mutableUiState.value = transform(mutableUiState.value)
    }
}
