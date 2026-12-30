package com.beixiaoguo.mobile.v2.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackLabControlsV2Test {
    @Test
    fun directRamLimitOptionsAreExactRequestedTiers() {
        assertEquals(
            listOf(64, 128, 256, 384, 512, 768, 1024, 1536, 2048, 3072, 4096, 5120, 6144, 7168, 8192),
            DIRECT_RAM_LIMIT_OPTIONS_MIB,
        )
        DIRECT_RAM_LIMIT_OPTIONS_MIB.forEachIndexed { index, valueMiB ->
            assertEquals(index, directRamLimitIndexFor(valueMiB))
        }
    }

    @Test
    fun directRamLimitLabelsUseReadableGiBAndMiB() {
        assertEquals("6.0 GiB (6144 MiB)", directRamLimitLabel(6144))
        assertEquals("8.0 GiB (8192 MiB)", directRamLimitLabel(8192))
    }
}
