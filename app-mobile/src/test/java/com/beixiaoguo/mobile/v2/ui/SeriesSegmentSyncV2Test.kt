package com.beixiaoguo.mobile.v2.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeriesSegmentSyncV2Test {
    @Test
    fun asyncWatchRecordMovesToResumeSegmentWithoutSnappingBackAfterManualSwitch() {
        val afterAsyncLoad = resolveSeriesEpisodeSegmentSyncV2(
            currentSegment = 0, lastSyncedEpisodeId = "", manualSegmentChosen = false,
            recordEpisodeId = "ep-125", resumeEpisodeIndex = 124, segmentCount = 3,
        )
        assertEquals(1, afterAsyncLoad.segment)
        assertEquals("ep-125", afterAsyncLoad.syncedEpisodeId)
        assertFalse(afterAsyncLoad.manualSegmentChosen)

        val afterManualPick = resolveSeriesEpisodeSegmentSyncV2(
            currentSegment = 2, lastSyncedEpisodeId = "ep-125", manualSegmentChosen = true,
            recordEpisodeId = "ep-125", resumeEpisodeIndex = 124, segmentCount = 3,
        )
        assertEquals(2, afterManualPick.segment)
        assertTrue(afterManualPick.manualSegmentChosen)

        val afterNewEpisode = resolveSeriesEpisodeSegmentSyncV2(
            currentSegment = 0, lastSyncedEpisodeId = "ep-125", manualSegmentChosen = true,
            recordEpisodeId = "ep-205", resumeEpisodeIndex = 204, segmentCount = 3,
        )
        assertEquals(2, afterNewEpisode.segment)
        assertEquals("ep-205", afterNewEpisode.syncedEpisodeId)
        assertFalse(afterNewEpisode.manualSegmentChosen)
    }

    @Test
    fun manualSegmentPickBeforeAsyncLoadIsRespected() {
        val result = resolveSeriesEpisodeSegmentSyncV2(
            currentSegment = 2, lastSyncedEpisodeId = "", manualSegmentChosen = true,
            recordEpisodeId = "ep-125", resumeEpisodeIndex = 124, segmentCount = 3,
        )
        assertEquals(2, result.segment)
        assertEquals("ep-125", result.syncedEpisodeId)
        assertTrue(result.manualSegmentChosen)
    }
}
