package com.beixiaoguo.mobile.v2

import androidx.media3.common.Player
import com.beixiaoguo.player.v2.PlaybackStatus
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedScreenV2Test {
    @Test
    fun coverDoesNotReappearAfterTheCurrentCardHasRenderedAFrame() {
        assertTrue(
            shouldShowFeedCoverV2(
                coverAvailable = true,
                firstFrameRendered = false,
                hasEverRenderedFirstFrame = false,
                hideFeedChrome = false,
            ),
        )
        assertFalse(
            shouldShowFeedCoverV2(
                coverAvailable = true,
                firstFrameRendered = false,
                hasEverRenderedFirstFrame = true,
                hideFeedChrome = false,
            ),
        )
        assertFalse(
            shouldShowFeedCoverV2(
                coverAvailable = true,
                firstFrameRendered = true,
                hasEverRenderedFirstFrame = false,
                hideFeedChrome = false,
            ),
        )
    }


    @Test
    fun coverStaysHiddenDuringMediaReadyGraceAndMayReturnAfterGrace() {
        assertFalse(
            shouldShowFeedCoverV2(
                coverAvailable = true,
                firstFrameRendered = false,
                hasEverRenderedFirstFrame = false,
                hideFeedChrome = false,
                isMediaReady = true,
                mediaReadyGraceElapsed = false,
            ),
        )
        assertTrue(
            shouldShowFeedCoverV2(
                coverAvailable = true,
                firstFrameRendered = false,
                hasEverRenderedFirstFrame = false,
                hideFeedChrome = false,
                isMediaReady = true,
                mediaReadyGraceElapsed = true,
            ),
        )
        assertTrue(
            shouldShowFeedCoverV2(
                coverAvailable = true,
                firstFrameRendered = false,
                hasEverRenderedFirstFrame = false,
                hideFeedChrome = false,
                isMediaReady = false,
                mediaReadyGraceElapsed = false,
            ),
        )
    }

    @Test
    fun coverIsNeverShownWhenTheCardHasNoArtworkOrChromeIsSuppressed() {
        assertFalse(
            shouldShowFeedCoverV2(
                coverAvailable = false,
                firstFrameRendered = false,
                hasEverRenderedFirstFrame = false,
                hideFeedChrome = false,
            ),
        )
        assertFalse(
            shouldShowFeedCoverV2(
                coverAvailable = true,
                firstFrameRendered = false,
                hasEverRenderedFirstFrame = false,
                hideFeedChrome = true,
            ),
        )
    }

    @Test
    fun pausedPlayButtonOnlyShowsForTheActiveExplicitlyPausedCard() {
        assertTrue(shouldShowFeedPausedPlayButtonV2(true, false, PlaybackStatus.PAUSED, Player.STATE_READY, true, false))
        assertFalse(shouldShowFeedPausedPlayButtonV2(false, false, PlaybackStatus.PAUSED, Player.STATE_READY, true, false))
        assertFalse(shouldShowFeedPausedPlayButtonV2(true, true, PlaybackStatus.PAUSED, Player.STATE_READY, true, false))
        assertFalse(shouldShowFeedPausedPlayButtonV2(true, false, PlaybackStatus.PLAYING, Player.STATE_READY, true, false))
        assertFalse(shouldShowFeedPausedPlayButtonV2(true, false, PlaybackStatus.PAUSED, Player.STATE_READY, true, true))
    }
}
