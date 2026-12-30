package com.beixiaoguo.player.v2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackMediaCacheV2Test {
    @Test
    fun protectedMediaNeverWritesToDisk() {
        assertFalse(canWriteMediaToDisk(isProtected = true, diskCachingEnabled = true))
        assertFalse(canWriteMediaToDisk(isProtected = true, diskCachingEnabled = false))
    }

    @Test
    fun clearMediaDiskCacheRequiresExplicitEnablement() {
        assertTrue(canWriteMediaToDisk(isProtected = false, diskCachingEnabled = true))
        assertFalse(canWriteMediaToDisk(isProtected = false, diskCachingEnabled = false))
    }

    @Test
    fun wholeResourcePrefetchMustFitAvailableRamBudget() {
        assertTrue(canPrefetchWholeResource(8L * 1024L * 1024L, 16L * 1024L * 1024L))
        assertFalse(canPrefetchWholeResource(16L * 1024L * 1024L, 8L * 1024L * 1024L))
        assertFalse(canPrefetchWholeResource(-1L, 8L * 1024L * 1024L))
    }

    @Test
    fun largeMemoryBudgetUses35PercentTotalAnd60PercentAvailableCaps() {
        val gib = 1024L * 1024L * 1024L
        assertEquals(5_600L * 1024L * 1024L, computeEffectiveRamBudgetBytes(8L * gib, 16L * gib, 10L * gib, true))
        assertEquals(2_400L * 1024L * 1024L, computeEffectiveRamBudgetBytes(8L * gib, 24L * gib, 4L * gib, true))
    }

    @Test
    fun disabledOrInvalidRamBudgetIsZero() {
        val gib = 1024L * 1024L * 1024L
        assertEquals(0L, computeEffectiveRamBudgetBytes(8L * gib, 24L * gib, 16L * gib, false))
        assertEquals(0L, computeEffectiveRamBudgetBytes(0L, 24L * gib, 16L * gib, true))
    }
}
