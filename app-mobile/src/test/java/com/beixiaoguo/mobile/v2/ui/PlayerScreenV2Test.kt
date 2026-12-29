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
}
