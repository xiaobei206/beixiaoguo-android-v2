package com.beixiaoguo.player.v2

import androidx.media3.common.Player
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DualPlayerPauseBehaviorV2Test {
    @Test
    fun pausesWhenBufferingWithPlayRequested() {
        assertTrue(
            shouldPausePlayerForToggleV2(
                isPlaying = false,
                playWhenReady = true,
                playbackState = Player.STATE_BUFFERING,
            ),
        )
    }

    @Test
    fun pausesWhenActuallyPlaying() {
        assertTrue(
            shouldPausePlayerForToggleV2(
                isPlaying = true,
                playWhenReady = true,
                playbackState = Player.STATE_READY,
            ),
        )
    }

    @Test
    fun resumesWhenPausedAndNotBuffering() {
        assertFalse(
            shouldPausePlayerForToggleV2(
                isPlaying = false,
                playWhenReady = false,
                playbackState = Player.STATE_READY,
            ),
        )
    }

    @Test
    fun doesNotTreatIdleOrEndedPausedPlayerAsBuffering() {
        assertFalse(
            shouldPausePlayerForToggleV2(
                isPlaying = false,
                playWhenReady = false,
                playbackState = Player.STATE_ENDED,
            ),
        )
    }
}
