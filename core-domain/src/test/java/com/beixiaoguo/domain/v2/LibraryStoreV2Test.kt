package com.beixiaoguo.domain.v2

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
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
    fun coalescesUpdatesAndRestoresSchemaV2Metadata() = runBlocking {
        val file = File(temporaryFolder.root, "library-v2.json")
        val store = LibraryStoreV2(file, debounceMs = 60_000L, ioDispatcher = Dispatchers.IO)
        store.upsert(LibraryRecord(workId = "work-1", title = "Old title", positionMs = -10L))
        store.upsert(
            LibraryRecord(
                workId = "work-1",
                title = "New title",
                lastEpisodeId = "episode-8",
                lastEpisodeNumber = 8,
                positionMs = 42_000L,
                isFavorite = true,
                isFollowing = true,
                watchedEpisodeIndices = setOf(0, 2, 5),
                episodeCount = 12,
                coverUrl = "https://covers.example/work.jpg",
            ),
        )
        store.addSearchHistory("search term")
        store.setNotInterested("work-2", true)
        store.updatePlaybackSettings(LibraryPlaybackSettingsV2(speed = 2.5f, autoplay = false, danmakuEnabled = false, suppressControlsOnAutoNext = false, preferredVariantLabel = "1080p"))
        assertEquals(1, store.records.value.size)
        assertEquals(42_000L, store.records.value.getValue("work-1").positionMs)
        store.flushNow()

        val serialized = file.readText()
        assertEquals(2, JSONObject(serialized).optInt("schema_version"))
        assertFalse(serialized.contains("path_token"))
        assertFalse(serialized.contains("media_bytes"))
        assertEquals(8, JSONObject(serialized).getJSONArray("records").getJSONObject(0).optInt("lastEpisodeNumber"))
        val restored = LibraryStoreV2(file, debounceMs = 60_000L, ioDispatcher = Dispatchers.IO)
        restored.restore()
        val record = restored.records.value.getValue("work-1")
        assertEquals("New title", record.title)
        assertEquals("episode-8", record.lastEpisodeId)
        assertEquals(8, record.lastEpisodeNumber)
        assertEquals(42_000L, record.positionMs)
        assertTrue(record.isFavorite)
        assertTrue(record.isFollowing)
        assertEquals(setOf(0, 2, 5), record.watchedEpisodeIndices)
        assertEquals(12, record.episodeCount)
        assertEquals(listOf("search term"), restored.searchHistory.value)
        assertTrue("work-2" in restored.notInterestedWorkIds.value)
        assertEquals(2.5f, restored.playbackSettings.value.speed)
        assertFalse(restored.playbackSettings.value.autoplay)
        assertFalse(restored.playbackSettings.value.danmakuEnabled)
        assertFalse(restored.playbackSettings.value.suppressControlsOnAutoNext)
        assertEquals("1080p", restored.playbackSettings.value.preferredVariantLabel)
        store.closeAndFlush()
        restored.closeAndFlush()
    }

    @Test
    fun playbackLabProfilesPersistIndependentlyForWifiAndMobileData() = runBlocking {
        val file = File(temporaryFolder.root, "playback-lab-profiles.json")
        val store = LibraryStoreV2(file, debounceMs = 60_000L, ioDispatcher = Dispatchers.IO)

        store.updatePlaybackSettings(
            LibraryPlaybackSettingsV2(
                speed = 1.5f,
                preferredVariantLabel = "720p",
                coreRangeCacheLimitMiB = 2,
                coreNativeTotalCacheMiB = 128,
                coreProxyMaxActiveStreams = 24,
                prewarmEnabled = true,
                resourcePrewarmDepth = 1,
                resourcePrewarmDelaySeconds = 0,
                activeNetworkIsWifi = false,
            ),
        )
        store.updatePlaybackSettings(
            store.playbackSettings.value.withActiveProfile(true).copy(
                speed = 2.75f,
                preferredVariantLabel = "1080p",
                coreRangeCacheLimitMiB = 7,
                coreNativeTotalCacheMiB = 1024,
                coreProxyMaxActiveStreams = 32,
                prewarmEnabled = true,
                resourcePrewarmDepth = 3,
                resourcePrewarmDelaySeconds = 7,
                warmupFirstFrameEnabled = false,
                seamlessQueueEnabled = true,
                queueLeadSeconds = 32,
            ),
        )
        assertTrue(store.playbackSettings.value.activeNetworkIsWifi)
        assertEquals(2.75f, store.playbackSettings.value.speed)
        assertEquals(7, store.playbackSettings.value.coreRangeCacheLimitMiB)
        assertEquals(1024, store.playbackSettings.value.coreNativeTotalCacheMiB)
        assertEquals(32, store.playbackSettings.value.coreProxyMaxActiveStreams)
        assertEquals(3, store.playbackSettings.value.resourcePrewarmDepth)
        assertFalse(store.playbackSettings.value.warmupFirstFrameEnabled)
        assertTrue(store.playbackSettings.value.seamlessQueueEnabled)
        assertEquals(32, store.playbackSettings.value.queueLeadSeconds)

        val mobile = store.playbackSettings.value.withActiveProfile(false)
        assertFalse(mobile.activeNetworkIsWifi)
        assertEquals(1.5f, mobile.speed)
        assertEquals("720p", mobile.preferredVariantLabel)
        assertEquals(2, mobile.coreRangeCacheLimitMiB)
        assertEquals(128, mobile.coreNativeTotalCacheMiB)
        assertEquals(24, mobile.coreProxyMaxActiveStreams)
        assertEquals(1, mobile.resourcePrewarmDepth)
        assertEquals(0, mobile.resourcePrewarmDelaySeconds)
        store.updatePlaybackSettings(mobile)
        store.flushNow()

        val restored = LibraryStoreV2(file, debounceMs = 60_000L, ioDispatcher = Dispatchers.IO)
        restored.restore()
        assertFalse(restored.playbackSettings.value.activeNetworkIsWifi)
        assertEquals(1.5f, restored.playbackSettings.value.speed)
        assertEquals(2, restored.playbackSettings.value.coreRangeCacheLimitMiB)
        assertEquals(128, restored.playbackSettings.value.coreNativeTotalCacheMiB)
        assertEquals(24, restored.playbackSettings.value.coreProxyMaxActiveStreams)
        val restoredWifi = restored.playbackSettings.value.withActiveProfile(true)
        assertTrue(restoredWifi.activeNetworkIsWifi)
        assertEquals(2.75f, restoredWifi.speed)
        assertEquals("1080p", restoredWifi.preferredVariantLabel)
        assertEquals(7, restoredWifi.coreRangeCacheLimitMiB)
        assertEquals(1024, restoredWifi.coreNativeTotalCacheMiB)
        assertEquals(32, restoredWifi.coreProxyMaxActiveStreams)
        assertEquals(3, restoredWifi.resourcePrewarmDepth)
        assertEquals(7, restoredWifi.resourcePrewarmDelaySeconds)
        assertTrue(restoredWifi.prewarmEnabled)
        assertFalse(restoredWifi.warmupFirstFrameEnabled)
        assertTrue(restoredWifi.seamlessQueueEnabled)
        assertEquals(32, restoredWifi.queueLeadSeconds)

        val mobileAfterRestore = restored.playbackSettings.value
        assertTrue(mobileAfterRestore.warmupFirstFrameEnabled)
        // Profile switches must restore the mobile profile's own defaults, not keep Wi-Fi overrides.
        assertEquals(15, mobileAfterRestore.queueLeadSeconds)

        store.closeAndFlush()
        restored.closeAndFlush()
    }

    @Test
    fun playbackProgressUpdatePreservesExistingLibraryMetadata() {
        val original = LibraryRecord(
            workId = "source:work-1",
            title = "Old title",
            lastEpisodeId = "episode-1",
            lastEpisodeNumber = 1,
            positionMs = 12_000L,
            isFavorite = true,
            isFollowing = true,
            watchedEpisodeIndices = setOf(0, 2, 4),
            episodeCount = 12,
            coverUrl = "https://covers.example/original.jpg",
        )

        val updated = original.withPlaybackProgress(
            title = "New title",
            episodeId = "episode-2",
            episodeNumber = 2,
            positionMs = 34_000L,
            coverUrl = "",
            episodeCount = 0,
        )

        assertEquals("New title", updated.title)
        assertEquals("episode-2", updated.lastEpisodeId)
        assertEquals(2, updated.lastEpisodeNumber)
        assertEquals(34_000L, updated.positionMs)
        assertTrue(updated.isFavorite)
        assertTrue(updated.isFollowing)
        assertEquals(setOf(0, 2, 4), updated.watchedEpisodeIndices)
        assertEquals(12, updated.episodeCount)
        assertEquals("https://covers.example/original.jpg", updated.coverUrl)
    }

    @Test
    fun playbackProgressKeepsKnownNumberOnlyWhenEpisodeIdentityMatches() {
        val original = LibraryRecord(
            workId = "source:work-1",
            title = "Example",
            lastEpisodeId = "episode-4",
            lastEpisodeNumber = 4,
        )
        val sameEpisode = original.withPlaybackProgress(
            title = "Example",
            episodeId = "episode-4",
            positionMs = 10_000L,
            coverUrl = "",
            episodeCount = 0,
        )
        assertEquals(4, sameEpisode.lastEpisodeNumber)

        val nextEpisodeWithoutOrdinal = sameEpisode.withPlaybackProgress(
            title = "Example",
            episodeId = "episode-5",
            positionMs = 0L,
            coverUrl = "",
            episodeCount = 0,
        )
        assertEquals(0, nextEpisodeWithoutOrdinal.lastEpisodeNumber)

        val knownNextEpisode = nextEpisodeWithoutOrdinal.withPlaybackProgress(
            title = "Example",
            episodeId = "episode-5",
            episodeNumber = 5,
            positionMs = 0L,
            coverUrl = "",
            episodeCount = 0,
        )
        assertEquals(5, knownNextEpisode.lastEpisodeNumber)
    }


    @Test
    fun clearingHistoryKeepsFavoriteAndFollowingMetadataAndRemovesPlainHistory() = runBlocking {
        val store = LibraryStoreV2(File(temporaryFolder.root, "clear-history.json"), debounceMs = 60_000L)
        store.upsert(
            LibraryRecord(
                workId = "source:favorite", title = "Favorite", lastEpisodeId = "episode-7",
                lastEpisodeNumber = 7, positionMs = 42_000L, isFavorite = true, isFollowing = true,
                watchedEpisodeIndices = setOf(0, 6), episodeCount = 10,
            ),
        )
        store.upsert(
            LibraryRecord(workId = "source:history-only", title = "History only",
                lastEpisodeId = "episode-2", lastEpisodeNumber = 2, positionMs = 12_000L),
        )
        store.clearHistoryEntry("source:favorite")
        store.clearHistoryEntry("source:history-only")
        val retained = store.records.value.getValue("source:favorite")
        assertEquals("", retained.lastEpisodeId)
        assertEquals(0, retained.lastEpisodeNumber)
        assertEquals(0L, retained.positionMs)
        assertTrue(retained.isFavorite)
        assertTrue(retained.isFollowing)
        assertEquals(setOf(0, 6), retained.watchedEpisodeIndices)
        assertFalse("source:history-only" in store.records.value)
        store.closeAndFlush()
    }

    @Test
    fun readsSchemaOneAndMergesBackupWithoutDeletingLocalRows() = runBlocking {
        val file = File(temporaryFolder.root, "library-v1.json")
        file.writeText("""{"schema_version":1,"records":[{"workId":"work-v1","title":"Legacy","positionMs":9000,"isFavorite":true}]}""")
        val store = LibraryStoreV2(file, debounceMs = 60_000L)
        store.restore()
        assertTrue(store.records.value.getValue("work-v1").isFavorite)
        assertFalse(store.records.value.getValue("work-v1").isFollowing)
        assertTrue(store.records.value.getValue("work-v1").watchedEpisodeIndices.isEmpty())
        store.addSearchHistory("local")
        val backup = store.exportBackupJson()
        val importedFile = File(temporaryFolder.root, "imported.json")
        val imported = LibraryStoreV2(importedFile, debounceMs = 60_000L)
        imported.restore()
        imported.upsert(LibraryRecord(workId = "local-only", title = "Local"))
        imported.importBackupJson(backup)
        assertTrue("work-v1" in imported.records.value)
        assertTrue("local-only" in imported.records.value)
        assertEquals(listOf("local"), imported.searchHistory.value)
        imported.flushNow()
        assertEquals(2, JSONObject(importedFile.readText()).optInt("schema_version"))
        store.closeAndFlush()
        imported.closeAndFlush()
    }
}
