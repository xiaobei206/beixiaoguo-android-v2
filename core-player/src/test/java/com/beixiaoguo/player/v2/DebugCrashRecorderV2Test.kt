package com.beixiaoguo.player.v2

import android.content.ComponentCallbacks2
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DebugCrashRecorderV2Test {
    @Test
    fun sanitizeForLogRedactsLoopbackAndUpstreamUrls() {
        val source = "open http://127.0.0.1:43127/media/abc?token=secret and https://cdn.example/video?id=7"
        val result = DebugCrashRecorderV2.sanitizeForLog(source)

        assertFalse(result.contains("127.0.0.1"))
        assertFalse(result.contains("cdn.example"))
        assertFalse(result.contains("secret"))
        assertTrue(result.contains("[URL_REDACTED]"))
    }

    @Test
    fun sanitizeForLogRedactsCredentialsAndTokens() {
        val source = "Authorization: Bearer bearer-secret\nCookie: session=private-cookie\nplain token=token-secret&sig=signature-secret"
        val result = DebugCrashRecorderV2.sanitizeForLog(source)

        assertFalse(result.contains("bearer-secret"))
        assertFalse(result.contains("private-cookie"))
        assertFalse(result.contains("token-secret"))
        assertFalse(result.contains("signature-secret"))
        assertTrue(result.contains("[REDACTED]"))
    }
    @Test
    fun diagnosticsAreDisabledByDefaultAndMemorySnapshotSaysDisabled() {
        assertFalse(DebugCrashRecorderV2.isEnabled)
        assertTrue(DebugCrashRecorderV2.currentMemorySnapshot().contains("disabled"))
    }

    @Test
    fun trimPressureExcludesUiHiddenAndCapturesActualMemoryPressure() {
        assertFalse(DebugCrashRecorderV2.isMemoryPressureTrimLevel(ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE))
        assertFalse(DebugCrashRecorderV2.isMemoryPressureTrimLevel(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN))
        assertTrue(DebugCrashRecorderV2.isMemoryPressureTrimLevel(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW))
        assertTrue(DebugCrashRecorderV2.isMemoryPressureTrimLevel(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL))
        assertTrue(DebugCrashRecorderV2.isMemoryPressureTrimLevel(ComponentCallbacks2.TRIM_MEMORY_COMPLETE))
    }
}
