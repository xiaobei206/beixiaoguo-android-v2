package com.beixiaoguo.mobile.v2

import com.beixiaoguo.domain.v2.WorkCardV2
import com.beixiaoguo.mobile.v2.ui.AppTab
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class MobileSessionStoreV2Test {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun blocksAutoSaveUntilRestorePhaseIsReadyAndPreservesPosition() = runBlocking {
        val file = File(tempFolder.root, "session-v2.json")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val writer = MobileSessionStoreV2(file, scope, debounceMs = 0L)
        writer.restorePhase = SessionRestorePhaseV2.READY
        val saved = MobileSessionV2(
            tab = AppTab.RANK,
            fullscreenPlayer = MobileSessionPlayerV2(
                card = WorkCardV2(id = "s-99", title = "测试短剧"),
                episodeId = "ep-12",
                episodeIndex = 11,
                positionMs = 45_000L,
                wasPlaying = true,
                savedAtMs = 2_000L,
            ),
        )
        assertTrue(writer.flushNow(saved))

        val reader = MobileSessionStoreV2(file, scope, debounceMs = 0L)
        reader.restorePhase = SessionRestorePhaseV2.RESTORING
        assertFalse(reader.saveDebounced(MobileSessionV2(tab = AppTab.FEED, fullscreenPlayer = null)))
        assertFalse(reader.flushNow(MobileSessionV2(tab = AppTab.FEED, fullscreenPlayer = null)))

        val reloaded = reader.load()
        assertEquals(AppTab.RANK, reloaded.tab)
        assertEquals("ep-12", reloaded.fullscreenPlayer?.episodeId)
        assertEquals(45_000L, reloaded.fullscreenPlayer?.positionMs)
        assertEquals(true, reloaded.fullscreenPlayer?.wasPlaying)
        assertFalse(file.readText().contains("127.0.0.1"))
    }

    @Test
    fun debouncedSaveWritesToDiskWithoutSelfCancelling() = runBlocking {
        val file = File(tempFolder.root, "debounced-session.json")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val store = MobileSessionStoreV2(file, scope, debounceMs = 40L)
        store.restorePhase = SessionRestorePhaseV2.READY

        assertTrue(store.saveDebounced(MobileSessionV2(tab = AppTab.MINE)))
        delay(250L)

        assertTrue(file.isFile)
        assertEquals(AppTab.MINE, store.load().tab)
    }

    @Test
    fun flushReturnsFalseWhenDestinationCannotBeWritten() = runBlocking {
        val parentThatIsAFile = tempFolder.newFile("not-a-directory")
        val impossibleDestination = File(parentThatIsAFile, "session.json")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val store = MobileSessionStoreV2(impossibleDestination, scope, debounceMs = 0L)
        store.restorePhase = SessionRestorePhaseV2.READY

        assertFalse(store.flushNow(MobileSessionV2(tab = AppTab.RANK)))
    }

    @Test
    fun supersededRestoreTokenCannotUnlockAutoSavePrematurely() {
        val file = File(tempFolder.root, "gate-session.json")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val store = MobileSessionStoreV2(file, scope)
        val gate = SessionRestoreGateV2(store)

        val restoreToken = gate.beginExclusiveOperation()
        assertFalse(store.canPersistNow())

        val deepLinkToken = gate.beginExclusiveOperation()
        assertFalse(gate.completeIfCurrent(restoreToken))
        assertFalse(store.canPersistNow())

        assertTrue(gate.completeIfCurrent(deepLinkToken))
        assertTrue(store.canPersistNow())
    }

    @Test
    fun prefersFresherResumePositionBetweenSessionAndLibrary() {
        assertEquals(
            62_000L,
            resolveRestoredPositionMsV2(
                sessionPositionMs = 50_000L, sessionSavedAtMs = 1_000L,
                libraryPositionMs = 62_000L, libraryUpdatedAtMs = 2_000L,
                libraryEpisodeMatches = true,
            ),
        )
        assertEquals(
            50_000L,
            resolveRestoredPositionMsV2(
                sessionPositionMs = 50_000L, sessionSavedAtMs = 3_000L,
                libraryPositionMs = 40_000L, libraryUpdatedAtMs = 2_000L,
                libraryEpisodeMatches = true,
            ),
        )
    }
}
