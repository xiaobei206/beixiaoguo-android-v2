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
import java.io.IOException

class FollowUpScannerV2Test {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun offlineHeatAndGenericPlaceholdersDoNotAlertWhileExplicitScheduleDoes() = runBlocking {
        assertFalse(isExplicitReleaseAnnouncementV2("待上线", ""))
        assertFalse(isExplicitReleaseAnnouncementV2("敬请期待", ""))
        assertFalse(isExplicitReleaseAnnouncementV2("全60集", ""))
        assertFalse(isExplicitReleaseAnnouncementV2("第二季即将上线", ""))
        assertFalse(isExplicitReleaseAnnouncementV2("第二季近期上线", ""))
        assertFalse(isExplicitReleaseAnnouncementV2("", "0001-01-01T00:00:00Z"))
        assertTrue(isExplicitReleaseAnnouncementV2("1月5日上线", ""))
        assertTrue(isExplicitReleaseAnnouncementV2("", "2027-01-05"))

        var now = 1_767_000_000_000L
        val store = FollowUpStoreV2(File(tempFolder.root, "follow.json"), debounceMs = 0L, ioDispatcher = Dispatchers.IO)
        store.syncWithLibraryRecords(
            mapOf(
                "beixiaoguo-core:s1" to LibraryRecord(
                    workId = "beixiaoguo-core:s1",
                    title = "测试剧：第一季",
                    isFollowing = true,
                    episodeCount = 60,
                    updatedAtMs = now,
                ),
            )
        )
        var calendarItems = listOf(
            WorkCardV2(id = "s2", title = "测试剧：第二季", online = "false", heat = "999万", note = "待上线", publishAt = ""),
        )
        val catalog = object : FollowUpCatalogSourceV2 {
            override suspend fun getSeriesSeasons(seriesId: String) =
                listOf(SeriesSeasonV2("s1", "测试剧：第一季", 1, episodeCount = 60))
            override suspend fun getSeriesDetailModel(card: WorkCardV2, forceRefresh: Boolean) =
                WorkDetailV2(card, emptyList())
            override suspend fun searchPage(query: String, cursor: String, pageSize: Int) = CatalogPageV2(emptyList())
            override suspend fun newReleasePage(date: String, cursor: String) = CatalogPageV2(calendarItems)
        }
        val scanner = FollowUpScannerV2(catalog, store, nowMs = { now })

        val first = scanner.scan(force = true, scanAll = true)
        assertEquals(0, first.newNoticeCount)
        assertTrue(store.notices.value.isEmpty())

        now += FollowUpScannerV2.DEEP_SEARCH_COOLDOWN_MS + 1_000L
        calendarItems = listOf(
            WorkCardV2(id = "s2", title = "测试剧：第二季", online = "false", heat = "1200万", note = "1月5日上线", publishAt = ""),
        )
        val second = scanner.scan(force = false, scanAll = true)
        assertEquals(1, second.newNoticeCount)
        assertTrue(store.notices.value.single().message.contains("1月5日上线"))
        store.closeAndFlush()
    }

    @Test
    fun failedDeepSearchRetriesAfterBackoffAndManualScanChecksAllItems() = runBlocking {
        var now = 1_767_000_000_000L
        val store = FollowUpStoreV2(File(tempFolder.root, "follow-retry.json"), debounceMs = 0L, ioDispatcher = Dispatchers.IO)
        val records = (1..7).associate { idx ->
            "beixiaoguo-core:s$idx" to LibraryRecord(
                workId = "beixiaoguo-core:s$idx",
                title = "短剧$idx",
                isFollowing = true,
                episodeCount = 20,
                updatedAtMs = now,
            )
        }
        store.syncWithLibraryRecords(records)

        var failSearch = true
        var searchCalls = 0
        val catalog = object : FollowUpCatalogSourceV2 {
            override suspend fun getSeriesSeasons(seriesId: String) =
                listOf(SeriesSeasonV2(seriesId, "短剧", 1, episodeCount = 20))
            override suspend fun getSeriesDetailModel(card: WorkCardV2, forceRefresh: Boolean) =
                WorkDetailV2(card, emptyList())
            override suspend fun searchPage(query: String, cursor: String, pageSize: Int): CatalogPageV2 {
                searchCalls++
                if (failSearch) throw IOException("timeout")
                return CatalogPageV2(emptyList())
            }
            override suspend fun newReleasePage(date: String, cursor: String) = CatalogPageV2(emptyList())
        }
        val scanner = FollowUpScannerV2(catalog, store, nowMs = { now })

        val manual = scanner.scan(force = true, scanAll = true)
        assertEquals(7, manual.checkedCount)
        assertTrue(store.items.value.all { it.lastSuccessfulDeepSearchAtMs == 0L })

        failSearch = false
        now += FollowUpScannerV2.DEEP_SEARCH_FAILURE_BACKOFF_MS + 60_000L
        val beforeCalls = searchCalls
        scanner.scan(force = false, scanAll = true)
        assertEquals(beforeCalls + 7, searchCalls)
        assertTrue(store.items.value.all { it.lastSuccessfulDeepSearchAtMs == now })
        store.closeAndFlush()
    }

    @Test
    fun partialCalendarFailureDoesNotAdvanceCooldownAndNoticeCountIgnoresCap() = runBlocking {
        val now = 1_767_000_000_000L
        val store = FollowUpStoreV2(File(tempFolder.root, "partial-cal.json"), debounceMs = 0L, ioDispatcher = Dispatchers.IO)
        store.syncWithLibraryRecords(
            mapOf(
                "beixiaoguo-core:s1" to LibraryRecord(
                    workId = "beixiaoguo-core:s1", title = "剧甲", isFollowing = true, episodeCount = 20, updatedAtMs = now,
                ),
            )
        )
        val catalog = object : FollowUpCatalogSourceV2 {
            override suspend fun getSeriesSeasons(seriesId: String) = listOf(SeriesSeasonV2("s1", "剧甲", 1, episodeCount = 20))
            override suspend fun getSeriesDetailModel(card: WorkCardV2, forceRefresh: Boolean) = WorkDetailV2(card, emptyList())
            override suspend fun searchPage(query: String, cursor: String, pageSize: Int) = CatalogPageV2(emptyList())
            override suspend fun newReleasePage(date: String, cursor: String): CatalogPageV2 {
                if (date == "20261231") throw IOException("transient failure")
                return CatalogPageV2(emptyList(), dates = listOf("20261230", "20261231"))
            }
        }
        FollowUpScannerV2(catalog, store, nowMs = { now }).scan(force = true, scanAll = true)
        assertEquals(0L, store.lastAnnouncementScanAtMs.value)

        val initial = (1..FollowUpStoreV2.MAX_NOTICES).map { idx ->
            FollowUpNoticeV2("key-$idx", "s1", "target-$idx", title = "剧", message = "更新$idx")
        }
        assertEquals(FollowUpStoreV2.MAX_NOTICES, store.queueNotices(initial))
        val addedAtCap = store.queueNotices(
            listOf(FollowUpNoticeV2("key-extra", "s1", "target-extra", title = "剧", message = "额外更新"))
        )
        assertEquals(1, addedAtCap)
        assertEquals(FollowUpStoreV2.MAX_NOTICES, store.notices.value.size)
        store.closeAndFlush()
    }

    @Test
    fun countsPrimaryFailureEvenWhenSupplementalSearchReturnsEmpty() = runBlocking {
        val now = 1_767_000_000_000L
        val store = FollowUpStoreV2(File(tempFolder.root, "primary-fail.json"), debounceMs = 0L, ioDispatcher = Dispatchers.IO)
        store.syncWithLibraryRecords(
            mapOf(
                "beixiaoguo-core:s1" to LibraryRecord(
                    workId = "beixiaoguo-core:s1", title = "剧甲", isFollowing = true, episodeCount = 20, updatedAtMs = now,
                ),
            )
        )
        val catalog = object : FollowUpCatalogSourceV2 {
            override suspend fun getSeriesSeasons(seriesId: String): List<SeriesSeasonV2> = throw IOException("seasons timeout")
            override suspend fun getSeriesDetailModel(card: WorkCardV2, forceRefresh: Boolean): WorkDetailV2 = throw IOException("detail timeout")
            override suspend fun searchPage(query: String, cursor: String, pageSize: Int) = CatalogPageV2(emptyList())
            override suspend fun newReleasePage(date: String, cursor: String) = CatalogPageV2(emptyList())
        }
        val summary = FollowUpScannerV2(catalog, store, nowMs = { now }).scan(force = true, scanAll = true)

        assertEquals(1, summary.checkedCount)
        assertEquals(1, summary.failedCount)
        store.closeAndFlush()
    }

}
