package com.beixiaoguo.player.v2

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
}
