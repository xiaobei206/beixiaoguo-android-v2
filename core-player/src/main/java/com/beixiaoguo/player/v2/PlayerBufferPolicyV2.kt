package com.beixiaoguo.player.v2

/** Memory budget for ExoPlayer sample queues. Every slot owns a separate allocator. */
internal data class PlayerBufferPolicyV2(
    val targetBufferBytes: Int,
    val minBufferMs: Int,
    val maxBufferMs: Int,
    val bufferForPlaybackMs: Int,
    val bufferForPlaybackAfterRebufferMs: Int,
    val backBufferMs: Int,
    val retainBackBufferFromKeyframe: Boolean,
    val prioritizeTimeOverSizeThresholds: Boolean,
) {
    companion object {
        private const val MIB = 1024 * 1024

        // Two targets total 64 MiB while the phone's two-player mode is active.
        private val DUAL_PLAYER = PlayerBufferPolicyV2(
            targetBufferBytes = 32 * MIB,
            minBufferMs = 15_000,
            maxBufferMs = 60_000,
            bufferForPlaybackMs = 500,
            bufferForPlaybackAfterRebufferMs = 1_500,
            backBufferMs = 2_000,
            retainBackBufferFromKeyframe = false,
            prioritizeTimeOverSizeThresholds = false,
        )

        private val SINGLE_PLAYER = DUAL_PLAYER.copy(
            targetBufferBytes = 64 * MIB,
        )

        fun forPool(enableDualCore: Boolean): PlayerBufferPolicyV2 =
            if (enableDualCore) DUAL_PLAYER else SINGLE_PLAYER
    }
}
