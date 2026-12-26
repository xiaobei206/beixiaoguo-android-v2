package com.beixiaoguo.domain.v2

import com.beixiaoguo.ffi.v2.CoreV2Gateway
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

/** In-memory catalog/detail facade; Core response JSON is retained losslessly. */
class CoreCatalogV2(
    private val gateway: CoreV2Gateway,
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val detailTtlMs: Long = DEFAULT_DETAIL_TTL_MS,
) {
    private data class CachedDetail(val json: String, val cachedAtMs: Long)

    private val details = ConcurrentHashMap<String, CachedDetail>()
    private val detailLocks = ConcurrentHashMap<String, Mutex>()

    init {
        require(detailTtlMs > 0L) { "detailTtlMs must be positive." }
    }

    suspend fun search(query: String, cursor: String = "", pageSize: Int = 20): String =
        gateway.searchCatalog(query, cursor, pageSize.coerceIn(1, 100))

    suspend fun getSeriesDetail(seriesId: String, forceRefresh: Boolean = false): String {
        require(seriesId.isNotBlank()) { "seriesId must not be blank." }
        val lock = detailLocks.getOrPut(seriesId) { Mutex() }
        return lock.withLock {
            val now = nowMs()
            if (!forceRefresh) {
                details[seriesId]?.let { cached ->
                    if (now - cached.cachedAtMs in 0 until detailTtlMs) return@withLock cached.json
                }
            }
            gateway.getSeriesDetail(seriesId).also { raw ->
                details[seriesId] = CachedDetail(raw, nowMs())
            }
        }
    }

    fun invalidateSeriesDetail(seriesId: String) {
        details.remove(seriesId)
    }

    fun clearMemoryCaches() {
        details.clear()
        detailLocks.clear()
    }

    companion object {
        const val DEFAULT_DETAIL_TTL_MS: Long = 15L * 60L * 1000L
    }
}
