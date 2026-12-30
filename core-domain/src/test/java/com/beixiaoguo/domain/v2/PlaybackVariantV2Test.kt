package com.beixiaoguo.domain.v2

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackVariantV2Test {
    @Test
    fun shortLabelUsesDefinitionResolutionWithoutCodecNoise() {
        val variant = PlaybackVariantV2(
            definition = "1080p",
            quality = "high",
            codec = "hevc",
            width = 1920,
            height = 1080,
            bitrate = 3_200_000L,
            isProtected = false,
            isHls = true,
            isDash = false,
        )
        assertEquals("1080P", variant.shortLabel)
        assertEquals(true, variant.label.contains("HEVC"))
        assertEquals(true, variant.label.contains("1920×1080"))
    }

    @Test
    fun shortLabelFallsBackToDimensionsThenQualityThenAuto() {
        val byDimensions = PlaybackVariantV2("", "", "", 1280, 720, 0L, false, true, false)
        val byQuality = PlaybackVariantV2("", "super", "", 0, 0, 0L, false, true, false)
        val automatic = PlaybackVariantV2("", "", "", 0, 0, 0L, false, true, false)

        assertEquals("720P", byDimensions.shortLabel)
        assertEquals("SUPER", byQuality.shortLabel)
        assertEquals("自动", automatic.shortLabel)
    }
}
