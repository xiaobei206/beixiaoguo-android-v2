package com.beixiaoguo.mobile.v2.ui

import android.content.pm.ActivityInfo
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerUiPoliciesV2Test {
    @Test
    fun batteryPercentageUsesExpectedThresholds() {
        assertEquals(Color(0xFFF44336), batteryLevelColorV2(0))
        assertEquals(Color(0xFFF44336), batteryLevelColorV2(19))
        assertEquals(Color(0xFFFFC107), batteryLevelColorV2(20))
        assertEquals(Color(0xFFFFC107), batteryLevelColorV2(39))
        assertEquals(Color(0xFF4CAF50), batteryLevelColorV2(40))
        assertEquals(Color(0xFF4CAF50), batteryLevelColorV2(100))
        assertEquals(Color(0xFFF44336), batteryLevelColorV2(-1))
        assertEquals(Color(0xFF4CAF50), batteryLevelColorV2(101))
    }

    @Test
    fun chargingIconUsesDedicatedBlueWithoutChangingPercentageColor() {
        assertEquals(Color(0xFF29B6F6), batteryIconColorV2(5, charging = true))
        assertEquals(Color(0xFFF44336), batteryIconColorV2(5, charging = false))
        assertEquals(Color(0xFF29B6F6), batteryIconColorV2(100, charging = true))
    }

    @Test
    fun manualRotationPolicyPreservesLockSemantics() {
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE,
            requestedOrientationForManualTurnV2(landscape = true, dualLocked = false),
        )
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
            requestedOrientationForManualTurnV2(landscape = false, dualLocked = false),
        )
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,
            requestedOrientationForManualTurnV2(landscape = true, dualLocked = true),
        )
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
            requestedOrientationForManualTurnV2(landscape = false, dualLocked = true),
        )
    }

    @Test
    fun orientationListenerOnlyRunsForAnUnpinnedManualTurn() {
        assertFalse(shouldListenForManualOrientationV2(held = null, dualLocked = false))
        assertTrue(shouldListenForManualOrientationV2(held = true, dualLocked = false))
        assertTrue(shouldListenForManualOrientationV2(held = false, dualLocked = false))
        assertFalse(shouldListenForManualOrientationV2(held = true, dualLocked = true))
        assertFalse(shouldListenForManualOrientationV2(held = false, dualLocked = true))
    }
}
