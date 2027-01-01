package com.beixiaoguo.player.v2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class PlayerBufferPolicyV2Test {
    @Test
    fun dualPlayerPoolHasAnExplicitCombined64MiBBudget() {
        val policy = PlayerBufferPolicyV2.forPool(enableDualCore = true)

        assertEquals(32 * 1024 * 1024, policy.targetBufferBytes)
        assertEquals(64 * 1024 * 1024, policy.targetBufferBytes * 2)
        assertEquals(15_000, policy.minBufferMs)
        assertEquals(60_000, policy.maxBufferMs)
        assertEquals(2_000, policy.backBufferMs)
        assertFalse(policy.retainBackBufferFromKeyframe)
        assertFalse(policy.prioritizeTimeOverSizeThresholds)
    }

    @Test
    fun singlePlayerPoolGetsOne64MiBBudget() {
        val policy = PlayerBufferPolicyV2.forPool(enableDualCore = false)

        assertEquals(64 * 1024 * 1024, policy.targetBufferBytes)
        assertEquals(60_000, policy.maxBufferMs)
    }
}
