package com.beixiaoguo.domain.v2

import com.beixiaoguo.ffi.v2.CoreV2Gateway
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/** Catalog/detail facade; cached models contain no response blobs or playback URLs. */
class CoreCatalogV2(
    private val gateway: CoreV2Gateway,
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val detailTtlMs: Long = DEFAULT_DETAIL_TTL_MS,
) {
    private data class CachedDetail(val detail: WorkDetailV2, val cachedAtMs: Long)
    private val details = ConcurrentHashMap<String, CachedDetail>()
    private val detailLocks = ConcurrentHashMap<String, Mutex>()

    init { require(detailTtlMs > 0L) { "detailTtlMs must be positive." } }

    suspend fun discoverPage(channel: String = "推荐", cursor: String = ""): CatalogPageV2 {
        require(channel.isNotBlank()) { "channel must not be blank." }
        return CatalogPayloadParserV2.parseCatalogPage(gateway.discoverCatalog(channel, cursor))
    }

    suspend fun searchPage(query: String, cursor: String = "", pageSize: Int = 20): CatalogPageV2 {
        val normalized = query.trim()
        if (normalized.isEmpty()) return CatalogPageV2(emptyList())
        require(normalized.length <= 256) { "Search text is too long." }
        require(cursor.length <= 1024) { "Search cursor is too long." }
        val options = JSONObject().put("Query", normalized).put("Cursor", cursor)
            .put("PageSize", pageSize.coerceIn(1, 50)).toString()
        return CatalogPayloadParserV2.parseCatalogPage(gateway.searchCatalogWithOptions(options))
    }

    /** Kept for integrations that explicitly require Core's raw JSON response. */
    suspend fun search(query: String, cursor: String = "", pageSize: Int = 20): String =
        gateway.searchCatalog(query, cursor, pageSize.coerceIn(1, 100))

    suspend fun getSeriesDetail(seriesId: String, forceRefresh: Boolean = false): String {
        require(seriesId.isNotBlank()) { "seriesId must not be blank." }
        return gateway.getSeriesDetail(seriesId)
    }

    suspend fun getSeriesDetailModel(card: WorkCardV2, forceRefresh: Boolean = false): WorkDetailV2 {
        require(card.id.isNotBlank()) { "seriesId must not be blank." }
        val key = card.hardKey
        val lock = detailLocks.getOrPut(key) { Mutex() }
        return lock.withLock {
            val now = nowMs()
            if (!forceRefresh) {
                details[key]?.let { cached ->
                    if (now >= cached.cachedAtMs && now - cached.cachedAtMs < detailTtlMs) return@withLock cached.detail
                }
            }
            CatalogPayloadParserV2.parseSeriesDetail(gateway.getSeriesDetail(card.id), fallback = card)
                .also { details[key] = CachedDetail(it, nowMs()) }
        }
    }

    fun invalidateSeriesDetail(seriesId: String) {
        details.keys.removeIf { it.endsWith(":$seriesId") }
    }

    fun clearMemoryCaches() {
        details.clear()
        detailLocks.clear()
    }

    companion object { const val DEFAULT_DETAIL_TTL_MS: Long = 15L * 60L * 1000L }
}
