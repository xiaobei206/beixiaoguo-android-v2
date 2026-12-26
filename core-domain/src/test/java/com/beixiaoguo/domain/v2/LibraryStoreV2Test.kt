package com.beixiaoguo.domain.v2

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LibraryStoreV2Test {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun coalescesUpdatesAndRestoresOnlyCatalogMetadata() = runBlocking {
        val file = File(temporaryFolder.root, "library-v2.json")
        val store = LibraryStoreV2(file, debounceMs = 60_000L, ioDispatcher = Dispatchers.IO)
        store.upsert(LibraryRecord(workId = "work-1", title = "Old title", positionMs = -10L))
        store.upsert(
            LibraryRecord(
                workId = "work-1",
                title = "New title",
                lastEpisodeId = "episode-8",
                positionMs = 42_000L,
                isFavorite = true,
            ),
        )
        assertEquals(1, store.records.value.size)
        assertEquals(42_000L, store.records.value.getValue("work-1").positionMs)

        store.flushNow()
        assertTrue(file.isFile)
        val serialized = file.readText()
        assertFalse(serialized.contains("http://"))
        assertFalse(serialized.contains("path_token"))
        assertFalse(serialized.contains("media_bytes"))

        val restored = LibraryStoreV2(file, debounceMs = 60_000L, ioDispatcher = Dispatchers.IO)
        restored.restore()
        val record = restored.records.value.getValue("work-1")
        assertEquals("New title", record.title)
        assertEquals("episode-8", record.lastEpisodeId)
        assertEquals(42_000L, record.positionMs)
        assertTrue(record.isFavorite)

        store.closeAndFlush()
        restored.closeAndFlush()
    }
}
