package com.beixiaoguo.mobile.v2.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerScreenV2Test {
    @Test
    fun speedFormattingPreservesHundredthsWithoutSignificantDigitRounding() {
        assertEquals("1.25", formatSpeedV2(1.25f))
        assertEquals("0.75", formatSpeedV2(0.75f))
        assertEquals("1.5", formatSpeedV2(1.5f))
        assertEquals("2", formatSpeedV2(2.0f))
    }

    @Test
    fun verticalEpisodeSwipeNeedsDistanceOrAConsistentFastFling() {
        assertEquals(false, shouldCommitEpisodeSwipeV2(100f, 100f, 1000f, 700f))
        assertEquals(true, shouldCommitEpisodeSwipeV2(-180f, -100f, 1000f, 700f))
        assertEquals(true, shouldCommitEpisodeSwipeV2(100f, 800f, 1000f, 700f))
        assertEquals(false, shouldCommitEpisodeSwipeV2(100f, -800f, 1000f, 700f))
    }

    @Test
    fun holdGestureSwipesDownToLockAndUpToUnlockDoubleSpeed() {
        assertEquals(true, shouldToggleDoubleSpeedGestureV2(false, 50f, 40f))
        assertEquals(false, shouldToggleDoubleSpeedGestureV2(false, -50f, 40f))
        assertEquals(true, shouldToggleDoubleSpeedGestureV2(true, -50f, 40f))
        assertEquals(false, shouldToggleDoubleSpeedGestureV2(true, 50f, 40f))
    }

    @Test
    fun upperHalfBrightnessSwipeUsesHorizontalDistance() {
        assertEquals(0.75f, brightnessFromSwipeV2(0.5f, 250f, 1000f), 0.0001f)
        assertEquals(1f, brightnessFromSwipeV2(0.5f, 1000f, 1000f), 0.0001f)
        assertEquals(0.05f, brightnessFromSwipeV2(0.5f, -1000f, 1000f), 0.0001f)
    }
    @Test
    fun seasonSelectorUsesCompactOrdinalLabels() {
        assertEquals("第一季", seasonLabelV2(0))
        assertEquals("第二季", seasonLabelV2(1))
        assertEquals("第三季", seasonLabelV2(2))
        assertEquals("第11季", seasonLabelV2(10))
    }

    @Test
    fun episodePickerSegmentFollowsEpisodeIndexAndClampsToAvailableEpisodes() {
        assertEquals(0, episodeSegmentIndexV2(0, 250))
        assertEquals(0, episodeSegmentIndexV2(99, 250))
        assertEquals(1, episodeSegmentIndexV2(100, 250))
        assertEquals(1, episodeSegmentIndexV2(199, 250))
        assertEquals(2, episodeSegmentIndexV2(200, 250))
        assertEquals(1, episodeSegmentIndexV2(200, 150))
        assertEquals(0, episodeSegmentIndexV2(0, 0))
    }
}

