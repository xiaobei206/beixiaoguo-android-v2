package com.beixiaoguo.player.v2

import kotlinx.coroutines.flow.StateFlow

enum class PlaybackStatus {
    IDLE,
    RESOLVING,
    READY,
    BUFFERING,
    PLAYING,
    PAUSED,
    ENDED,
    FAILED,
}

/** Low-frequency UI state; do not put position/buffer timestamps here. */
data class PlaybackUiState(
    val status: PlaybackStatus = PlaybackStatus.IDLE,
    val workId: String = "",
    val workTitle: String = "",
    val episodeId: String = "",
    val episodeTitle: String = "",
    val episodeIndex: Int = 0,
    val isPlaying: Boolean = false,
    val speed: Float = 1.0f,
    val autoPlayNext: Boolean = true,
    val variantTitle: String = "",
    val availableVariants: List<String> = emptyList(),
    val decoderName: String = "",
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val firstFrameMs: Long = 0L,
    val switchLatencyMs: Long? = null,
    val errorMessage: String = "",
    val dualCoreActive: Boolean = false,
)

/** High-frequency stream: only a progress bar/danmaku layer should collect this. */
data class PlaybackPosition(
    val episodeId: String = "",
    val positionMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val durationMs: Long = 0L,
)

interface PlaybackController {
    val uiState: StateFlow<PlaybackUiState>
    val position: StateFlow<PlaybackPosition>
}

data class PlaybackResolution(
    val episodeId: String,
    /** Preserve Core JSON until the resolver schema has a verified typed adapter. */
    val rawJson: String,
    val resolvedAtMs: Long,
)
