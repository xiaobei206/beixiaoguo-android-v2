package com.beixiaoguo.domain.v2

import com.beixiaoguo.ffi.v2.CoreV2Gateway
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap
import java.util.LinkedHashMap
import java.util.concurrent.atomic.AtomicInteger

/** Catalog/detail facade; cached models contain no response blobs or playback URLs. */
class CoreCatalogV2(
    private val gateway: CoreV2Gateway,
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val detailTtlMs: Long = DEFAULT_DETAIL_TTL_MS,
    private val maxCachedDetails: Int = DEFAULT_MAX_CACHED_DETAILS,
) : FollowUpCatalogSourceV2 {
    private data class CachedDetail(val detail: WorkDetailV2, val cachedAtMs: Long)
    private data class LockEntry(val mutex: Mutex = Mutex(), val users: AtomicInteger = AtomicInteger(0))
    private val cacheLock = Any()
    private val details = LinkedHashMap<String, CachedDetail>(32, 0.75f, true)
    private val detailLocks = ConcurrentHashMap<String, LockEntry>()

    init {
        require(detailTtlMs > 0L) { "detailTtlMs must be positive." }
        require(maxCachedDetails > 0) { "maxCachedDetails must be positive." }
    }

    suspend fun discoverPage(channel: String = "推荐", cursor: String = ""): CatalogPageV2 {
        require(channel.isNotBlank()) { "channel must not be blank." }
        return CatalogPayloadParserV2.parseCatalogPage(gateway.discoverCatalog(channel, cursor))
    }

    override suspend fun searchPage(query: String, cursor: String, pageSize: Int): CatalogPageV2 {
        val normalized = query.trim()
        if (normalized.isEmpty()) return CatalogPageV2(emptyList())
        require(normalized.length <= 256) { "Search text is too long." }
        require(cursor.length <= 1024) { "Search cursor is too long." }

        // Keep default paged search on SearchCatalog. The Rust client also maps
        // documented camelCase argument aliases (including optionsJSON) to snake_case.
        return CatalogPayloadParserV2.parseCatalogPage(
            gateway.searchCatalog(normalized, cursor, pageSize.coerceIn(1, 50))
        )
    }

    /** Kept for integrations that explicitly require Core's raw JSON response. */
    suspend fun search(query: String, cursor: String = "", pageSize: Int = 20): String =
        gateway.searchCatalog(query, cursor, pageSize.coerceIn(1, 50))

    /** Raw ShortRank payload for its own dynamic contents/boards taxonomy. */
    suspend fun shortRankRawJson(content: String, board: String = "", cursor: String = ""): String =
        gateway.shortRank(content, board, cursor)

    /** Typed ranking page from the pinned ABI v2 ShortRank operation. */
    suspend fun shortRankPage(content: String, board: String = "", cursor: String = ""): CatalogPageV2 =
        CatalogPayloadParserV2.parseCatalogPage(gateway.shortRank(content, board, cursor))

    /** Typed release-calendar page from the pinned ABI v2 NewReleases operation. */
    override suspend fun newReleasePage(date: String, cursor: String): CatalogPageV2 =
        CatalogPayloadParserV2.parseCatalogPage(gateway.newReleases(date, cursor))

    suspend fun hotSearchJson(): String = gateway.hotSearch()

    suspend fun searchSuggestionsJson(prefix: String): String =
        gateway.searchSuggestions(prefix.trim().take(128))

    suspend fun getCatalogAlbum(albumId: String): CatalogAlbumV2 {
        require(albumId.isNotBlank()) { "albumId must not be blank." }
        return CatalogPayloadParserV2.parseCatalogAlbum(gateway.catalogAlbum(albumId), albumId)
    }

    suspend fun catalogRankGroupsJson(): String = gateway.catalogRankGroups()

    suspend fun catalogRankRowsJson(cellId: String, offset: Int = 0): String =
        gateway.catalogRankRows(cellId, offset)

    suspend fun replaceAnonymousDeviceProfile(): String = gateway.replaceAnonymousDeviceProfile()

    suspend fun getSeriesDetail(seriesId: String, forceRefresh: Boolean = false): String {
        require(seriesId.isNotBlank()) { "seriesId must not be blank." }
        return gateway.getSeriesDetail(seriesId)
    }

    override suspend fun getSeriesSeasons(seriesId: String): List<SeriesSeasonV2> {
        require(seriesId.isNotBlank()) { "seriesId must not be blank." }
        return CatalogPayloadParserV2.parseSeriesSeasons(gateway.seriesSeasons(seriesId))
    }

    override suspend fun getSeriesDetailModel(card: WorkCardV2, forceRefresh: Boolean): WorkDetailV2 {
        require(card.id.isNotBlank()) { "seriesId must not be blank." }
        val key = card.hardKey
        val entry = detailLocks.compute(key) { _, existing ->
            (existing ?: LockEntry()).also { it.users.incrementAndGet() }
        } ?: error("Could not acquire detail cache lock.")
        return try {
            entry.mutex.withLock {
                val now = nowMs()
                if (!forceRefresh) {
                    val cached = synchronized(cacheLock) { details[key] }
                    if (cached != null && now >= cached.cachedAtMs && now - cached.cachedAtMs < detailTtlMs) {
                        return@withLock cached.detail
                    }
                }
                val freshDetail = if (card.isAlbum) {
                    val album = CatalogPayloadParserV2.parseCatalogAlbum(gateway.catalogAlbum(card.id), card.id)
                    if (!album.isEpisodeCollection || album.seasons.isEmpty()) {
                        throw IllegalStateException("Core V2 did not return the full user-uploaded episode list.")
                    }
                    val episodes = album.seasons.distinctBy { it.seriesId }.sortedBy { it.index }
                        .mapIndexed { position, episode ->
                            val number = episode.index.takeIf { it > 0 } ?: position + 1
                            EpisodeV2(
                                id = episode.seriesId,
                                title = "第 ${number} 集",
                                index = (number - 1).coerceAtLeast(0),
                                durationMs = 0L,
                                playable = true,
                            )
                        }
                    if (episodes.isEmpty()) throw IllegalStateException("合集没有可识别的分集。")
                    val resolvedCard = card.copy(
                        title = album.title.ifBlank { card.title },
                        description = album.description.ifBlank { card.description },
                        coverUrl = album.coverUrl.ifBlank { card.coverUrl },
                        episodeCount = maxOf(card.episodeCount, album.seasonCount, episodes.size),
                        isAlbum = true,
                    )
                    WorkDetailV2(resolvedCard, episodes, album.description.ifBlank { card.description })
                } else {
                    CatalogPayloadParserV2.parseSeriesDetail(gateway.getSeriesDetail(card.id), fallback = card)
                }
                freshDetail.also { parsed ->
                        synchronized(cacheLock) {
                            details[key] = CachedDetail(parsed, nowMs())
                            while (details.size > maxCachedDetails) {
                                val iterator = details.entries.iterator()
                                if (iterator.hasNext()) {
                                    iterator.next()
                                    iterator.remove()
                                } else break
                            }
                        }
                    }
            }
        } finally {
            detailLocks.computeIfPresent(key) { _, current ->
                if (current === entry && current.users.decrementAndGet() == 0) null else current
            }
        }
    }

    fun invalidateSeriesDetail(seriesId: String) {
        synchronized(cacheLock) { details.keys.removeIf { it.endsWith(":$seriesId") } }
    }

    fun clearMemoryCaches() {
        synchronized(cacheLock) { details.clear() }
    }

    companion object {
        const val DEFAULT_DETAIL_TTL_MS: Long = 15L * 60L * 1000L
        const val DEFAULT_MAX_CACHED_DETAILS: Int = 128
    }
}
