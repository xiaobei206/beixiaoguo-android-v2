package com.beixiaoguo.player.v2

import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [35])
class DebugCrashRecorderLifecycleV2Test {
    @After
    fun tearDown() {
        val app = RuntimeEnvironment.getApplication()
        DebugCrashRecorderV2.setEnabled(app, false)
        DebugCrashRecorderV2.clearRecords(app)
    }

    @Test
    fun clearRecordsWhileEnabledDoesNotReportDisabledAndPreservesExitMarker() {
        val app = RuntimeEnvironment.getApplication()
        val dir = File(app.filesDir, DebugCrashRecorderV2.DIRECTORY_NAME).apply { mkdirs() }
        val marker = File(dir, "last-imported-exit-ms.txt").apply { writeText("123456789") }
        val events = File(dir, "events.log").apply { writeText("stale-event\n") }

        DebugCrashRecorderV2.setEnabled(app, true)
        assertTrue(DebugCrashRecorderV2.isEnabled)

        assertTrue(DebugCrashRecorderV2.clearRecords(app))
        assertFalse(events.exists())
        assertTrue(marker.isFile)
        assertFalse(DebugCrashRecorderV2.currentMemorySnapshot().contains("disabled"))

        DebugCrashRecorderV2.setEnabled(app, false)
        assertFalse(DebugCrashRecorderV2.isEnabled)
        assertTrue(DebugCrashRecorderV2.currentMemorySnapshot().contains("disabled"))
    }
}
