package com.beixiaoguo.domain.v2

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

interface FollowUpCatalogSourceV2 {
    suspend fun getSeriesSeasons(seriesId: String): List<SeriesSeasonV2>
    suspend fun getSeriesDetailModel(card: WorkCardV2, forceRefresh: Boolean = false): WorkDetailV2
    suspend fun searchPage(query: String, cursor: String = "", pageSize: Int = 20): CatalogPageV2
    suspend fun newReleasePage(date: String, cursor: String = ""): CatalogPageV2
}

data class FollowUpScanSummaryV2(
    val checkedCount: Int,
    val failedCount: Int,
    val newNoticeCount: Int,
    val scannedAll: Boolean,
    val skippedReason: String = "",
)

private val explicitDateRegex = Regex(
    """(\d{4}[-/.年]\d{1,2}[-/.月]\d{1,2}|\d{8}|\d{1,2}月\d{1,2}日|今日|今晚|明天|明日|明晚|后天)"""
)
private val explicitScheduleRegex = Regex("""(定档|档期)""")

/**
 * Distinguishes explicit scheduled-release announcements from generic offline placeholders
 * such as "待上线", "敬请期待", "全60集", or heat-only metadata.
 */
internal fun isExplicitReleaseAnnouncementV2(note: String, publishAt: String): Boolean {
    val cleanPublishAt = publishAt.trim().takeUnless { it.startsWith("0001-01-01") }.orEmpty()
    if (cleanPublishAt.isNotEmpty() &&
        (explicitDateRegex.containsMatchIn(cleanPublishAt) || explicitScheduleRegex.containsMatchIn(cleanPublishAt))
    ) return true

    val cleanNote = note.trim()
    if (cleanNote.isEmpty()) return false
    val genericPlaceholders = listOf("待上线", "未上线", "敬请期待", "即将到来", "即将上线", "即将开播", "近期上线", "近日上线")
    if (genericPlaceholders.any { cleanNote == it || cleanNote.endsWith(it) }) return false
    return explicitDateRegex.containsMatchIn(cleanNote) ||
        explicitScheduleRegex.containsMatchIn(cleanNote)
}

/**
 * Foreground-only follow-up scanner powered purely by Core V2 ABI v2 catalog endpoints.
 * Separates attempt timestamps from success timestamps so transient failures retry promptly,
 * requires explicit scheduled-release text or publish date (never heat or generic placeholders),
 * advances calendar cooldown only when all queried dates succeed, and supports full manual scans.
 */
class FollowUpScannerV2(
    private val catalog: FollowUpCatalogSourceV2,
    private val store: FollowUpStoreV2,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    private val scanMutex = Mutex()
    @Volatile private var lastScanStartedAtMs = 0L

    suspend fun scan(force: Boolean = false, scanAll: Boolean = false): FollowUpScanSummaryV2 {
        val snapshot = store.items.value
        if (snapshot.isEmpty()) {
            return FollowUpScanSummaryV2(0, 0, 0, scanAll, "暂无追更作品")
        }
        val startedAt = nowMs()
        if (!force && lastScanStartedAtMs > 0L && startedAt - lastScanStartedAtMs < MIN_INTERVAL_MS) {
            return FollowUpScanSummaryV2(0, 0, 0, scanAll, "距离上次检查间隔过短")
        }
        if (!scanMutex.tryLock()) {
            return FollowUpScanSummaryV2(0, 0, 0, scanAll, "正在检查追更中")
        }
        lastScanStartedAtMs = startedAt
        store.setScanning(true)
        val discovered = mutableListOf<FollowUpNoticeV2>()
        var checkedCount = 0
        var failedCount = 0
        try {
            val ordered = store.items.value.sortedBy { it.lastAttemptAtMs }
            val batch = if (scanAll) ordered else ordered.take(BATCH_SIZE)
            for (stored in batch) {
                val current = store.items.value.firstOrNull { it.workId == stored.workId } ?: continue
                val checkedAt = nowMs()
                val deepSearchCooldownMet = current.lastSuccessfulDeepSearchAtMs <= 0L ||
                    checkedAt - current.lastSuccessfulDeepSearchAtMs >= DEEP_SEARCH_COOLDOWN_MS
                val deepSearchFailureBackoffMet = current.lastDeepSearchAttemptAtMs <= 0L ||
                    checkedAt - current.lastDeepSearchAttemptAtMs >= DEEP_SEARCH_FAILURE_BACKOFF_MS
                val deepSearchDue = force || (deepSearchCooldownMet && deepSearchFailureBackoffMet)

                checkedCount++
                var primarySucceeded = false
                var deepSearchSucceeded = false
                var deepSearchAttempted = false
                val observed = mutableListOf<FollowUpSeasonV2>()

                val seasonsResult = runCatchingCancellable { catalog.getSeriesSeasons(current.seriesId) }
                if (seasonsResult.isSuccess) {
                    val seasons = seasonsResult.getOrNull().orEmpty()
                    if (seasons.isNotEmpty()) {
                        primarySucceeded = true
                        observed += seasons.map { season ->
                            FollowUpSeasonV2(
                                seriesId = season.seriesId,
                                title = season.title,
                                number = season.index.takeIf { it > 0 } ?: followUpSeasonNumberV2(season.title) ?: 1,
                                episodeCount = season.episodeCount.coerceAtLeast(0),
                            )
                        }
                    }
                }
                if (!primarySucceeded) {
                    val card = WorkCardV2(
                        id = current.seriesId,
                        title = current.title,
                        coverUrl = current.coverUrl,
                        sourceId = current.sourceId,
                    )
                    val detailResult = runCatchingCancellable {
                        catalog.getSeriesDetailModel(card, forceRefresh = true)
                    }
                    val detail = detailResult.getOrNull()
                    if (detail != null) {
                        primarySucceeded = true
                        val total = maxOf(detail.card.episodeCount, detail.episodes.size)
                        observed += FollowUpSeasonV2(
                            seriesId = detail.card.id.ifBlank { current.seriesId },
                            title = detail.card.title.ifBlank { current.title },
                            number = followUpSeasonNumberV2(detail.card.title) ?: 1,
                            episodeCount = total.coerceAtLeast(0),
                        )
                    }
                }

                if (deepSearchDue) {
                    val root = followUpRootTitleV2(current.title)
                    if (root.isNotBlank()) {
                        deepSearchAttempted = true
                        val searchResult = runCatchingCancellable { catalog.searchPage(root, pageSize = 20) }
                        if (searchResult.isSuccess) {
                            deepSearchSucceeded = true
                            searchResult.getOrNull()?.items.orEmpty().forEach { summary ->
                                val number = followUpSeasonNumberV2(summary.title) ?: return@forEach
                                if (number > 0 && followUpSameSeriesTitleV2(current.title, summary.title)) {
                                    observed += FollowUpSeasonV2(
                                        seriesId = summary.id,
                                        title = summary.title,
                                        number = number,
                                        episodeCount = summary.episodeCount.coerceAtLeast(0),
                                    )
                                }
                            }
                        }
                    }
                }

                if (!primarySucceeded) failedCount++
                if (!primarySucceeded && !deepSearchSucceeded) {
                    store.updateItem(
                        current.copy(
                            lastAttemptAtMs = checkedAt,
                            lastDeepSearchAttemptAtMs = if (deepSearchAttempted) checkedAt else current.lastDeepSearchAttemptAtMs,
                        )
                    )
                    continue
                }

                if (observed.isEmpty()) {
                    store.updateItem(
                        current.copy(
                            lastAttemptAtMs = checkedAt,
                            lastSuccessfulCheckAtMs = if (primarySucceeded) checkedAt else current.lastSuccessfulCheckAtMs,
                            lastDeepSearchAttemptAtMs = if (deepSearchAttempted) checkedAt else current.lastDeepSearchAttemptAtMs,
                            lastSuccessfulDeepSearchAtMs = if (deepSearchSucceeded) checkedAt else current.lastSuccessfulDeepSearchAtMs,
                        )
                    )
                    continue
                }

                val previous = current.seasons.associateBy { it.seriesId }
                val merged = current.seasons.associateBy { it.seriesId }.toMutableMap()
                val mergedObserved = observed.groupBy { it.seriesId }.values.map { group ->
                    group.reduce { acc, item ->
                        acc.copy(
                            title = acc.title.ifBlank { item.title },
                            number = maxOf(acc.number, item.number),
                            episodeCount = maxOf(acc.episodeCount, item.episodeCount),
                        )
                    }
                }

                for (candidate in mergedObserved) {
                    val old = previous[candidate.seriesId]
                    if (!current.initialized) {
                        merged[candidate.seriesId] = if (old == null) candidate else candidate.copy(
                            episodeCount = maxOf(old.episodeCount, candidate.episodeCount),
                            title = candidate.title.ifBlank { old.title },
                            number = candidate.number.takeIf { it > 0 } ?: old.number,
                        )
                    } else if (old == null) {
                        if (candidate.number > current.maxSeasonNumber) {
                            val seasonLabel = "第 ${candidate.number} 季"
                            val message = if (candidate.episodeCount > 0) {
                                "${seasonLabel}已上线，共 ${candidate.episodeCount} 集"
                            } else {
                                "发现${seasonLabel}，目前还没有可播放集数"
                            }
                            discovered += FollowUpNoticeV2(
                                key = if (candidate.episodeCount > 0) "online:${candidate.seriesId}" else "season:${candidate.seriesId}:appeared",
                                rootSeriesId = current.seriesId,
                                targetSeriesId = candidate.seriesId,
                                sourceId = current.sourceId,
                                title = candidate.title.ifBlank { current.title },
                                coverUrl = current.coverUrl,
                                message = message,
                                createdAtMs = checkedAt,
                            )
                        }
                        merged[candidate.seriesId] = candidate
                    } else {
                        if (candidate.episodeCount > old.episodeCount) {
                            val seasonLabel = "第 ${candidate.number} 季"
                            val (key, message) = if (old.episodeCount <= 0 && candidate.episodeCount > 0) {
                                "online:${candidate.seriesId}" to "${seasonLabel}已上线，共 ${candidate.episodeCount} 集"
                            } else {
                                "episodes:${candidate.seriesId}:${candidate.episodeCount}" to
                                    "${seasonLabel}新增剧集，目前共 ${candidate.episodeCount} 集"
                            }
                            discovered += FollowUpNoticeV2(
                                key = key,
                                rootSeriesId = current.seriesId,
                                targetSeriesId = candidate.seriesId,
                                sourceId = current.sourceId,
                                title = candidate.title.ifBlank { old.title.ifBlank { current.title } },
                                coverUrl = current.coverUrl,
                                message = message,
                                createdAtMs = checkedAt,
                            )
                        }
                        merged[candidate.seriesId] = candidate.copy(
                            episodeCount = maxOf(old.episodeCount, candidate.episodeCount),
                            title = candidate.title.ifBlank { old.title },
                            number = candidate.number.takeIf { it > 0 } ?: old.number,
                        )
                    }
                }

                store.updateItem(
                    current.copy(
                        seasons = merged.values.sortedWith(compareBy<FollowUpSeasonV2> { it.number }.thenBy { it.seriesId }),
                        initialized = current.initialized || primarySucceeded,
                        lastAttemptAtMs = checkedAt,
                        lastSuccessfulCheckAtMs = if (primarySucceeded) checkedAt else current.lastSuccessfulCheckAtMs,
                        lastDeepSearchAttemptAtMs = if (deepSearchAttempted) checkedAt else current.lastDeepSearchAttemptAtMs,
                        lastSuccessfulDeepSearchAtMs = if (deepSearchSucceeded) checkedAt else current.lastSuccessfulDeepSearchAtMs,
                    )
                )
            }

            val lastCalScan = store.lastAnnouncementScanAtMs.value
            val calAge = nowMs() - lastCalScan
            val needsCalendar = force || lastCalScan <= 0L ||
                (calAge >= 10L * 60_000L && store.items.value.any { it.addedAtMs > lastCalScan })
            discovered += scanReleaseCalendar(force = needsCalendar)

            val announcedIds = discovered.filter { it.key.startsWith("preannounce:") }
                .mapTo(HashSet()) { it.targetSeriesId }
            val deliverable = discovered.filterNot { it.key.endsWith(":appeared") && it.targetSeriesId in announcedIds }
            val addedCount = store.queueNotices(deliverable)
            return FollowUpScanSummaryV2(checkedCount, failedCount, addedCount, scanAll)
        } finally {
            store.setScanning(false)
            scanMutex.unlock()
        }
    }

    private suspend fun scanReleaseCalendar(force: Boolean): List<FollowUpNoticeV2> {
        val now = nowMs()
        val last = store.lastAnnouncementScanAtMs.value
        if (!force && last > 0L && now - last < DEEP_SEARCH_COOLDOWN_MS) return emptyList()

        val fmt = SimpleDateFormat("yyyyMMdd", Locale.ROOT)
        val today = fmt.format(Date(now))
        val firstPage = runCatchingCancellable { catalog.newReleasePage(today) }.getOrNull() ?: return emptyList()
        val pages = mutableListOf(firstPage)
        var allPagesSucceeded = true
        val futureDates = firstPage.dates.filter { it > today }.distinct().sorted().take(7).ifEmpty {
            val cal = Calendar.getInstance().apply { timeInMillis = now }
            (1..7).map {
                cal.add(Calendar.DAY_OF_MONTH, 1)
                fmt.format(cal.time)
            }
        }
        for (date in futureDates) {
            val page = runCatchingCancellable { catalog.newReleasePage(date) }.getOrNull()
            if (page != null) pages += page else allPagesSucceeded = false
        }

        val found = mutableListOf<FollowUpNoticeV2>()
        val followed = store.items.value
        for (release in pages.flatMap { it.items }.distinctBy { it.id }) {
            val isOnline = release.online.trim().lowercase(Locale.ROOT) in setOf("1", "true", "online", "已上线")
            val explicitNote = release.note.trim()
            val explicitPublishAt = release.publishAt.trim().takeUnless { it.startsWith("0001-01-01") }.orEmpty()
            for (item in followed) {
                val knownSeason = item.seasons.firstOrNull { it.seriesId == release.id }
                if (knownSeason == null && !followUpSameSeriesTitleV2(item.title, release.title)) continue
                val number = followUpSeasonNumberV2(release.title) ?: knownSeason?.number
                if (number == null || (knownSeason == null && number <= item.maxSeasonNumber)) continue
                val label = "第 $number 季"
                if (isOnline) {
                    if (!item.initialized || knownSeason?.episodeCount?.let { it > 0 } == true) continue
                    found += FollowUpNoticeV2(
                        key = "online:${release.id}",
                        rootSeriesId = item.seriesId,
                        targetSeriesId = release.id,
                        sourceId = item.sourceId,
                        title = release.title.ifBlank { item.title },
                        coverUrl = release.coverUrl.ifBlank { item.coverUrl },
                        message = "${label}已上线，可以开始观看",
                        createdAtMs = now,
                    )
                } else if (isExplicitReleaseAnnouncementV2(explicitNote, explicitPublishAt)) {
                    val detail = listOfNotNull(
                        explicitNote.takeIf { it.isNotEmpty() },
                        explicitPublishAt.takeIf { it.isNotEmpty() }?.let { "预计上线：$it" },
                    ).joinToString(" · ")
                    found += FollowUpNoticeV2(
                        key = "preannounce:${release.id}:$explicitPublishAt:$explicitNote",
                        rootSeriesId = item.seriesId,
                        targetSeriesId = release.id,
                        sourceId = item.sourceId,
                        title = release.title.ifBlank { item.title },
                        coverUrl = release.coverUrl.ifBlank { item.coverUrl },
                        message = "$label：$detail",
                        createdAtMs = now,
                    )
                }
            }
        }
        // Only advance the 6-hour announcement cooldown when every queried date succeeded.
        if (allPagesSucceeded) {
            store.markAnnouncementScanAt(nowMs())
        }
        return found.distinctBy { it.key }
    }

    private suspend inline fun <T> runCatchingCancellable(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Result.failure(error)
    }

    companion object {
        const val BATCH_SIZE = 5
        private const val MIN_INTERVAL_MS = 2L * 60_000L
        const val DEEP_SEARCH_COOLDOWN_MS = 6L * 60L * 60_000L
        const val DEEP_SEARCH_FAILURE_BACKOFF_MS = 10L * 60_000L
    }
}
