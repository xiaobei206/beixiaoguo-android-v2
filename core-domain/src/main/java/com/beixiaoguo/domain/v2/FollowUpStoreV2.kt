package com.beixiaoguo.domain.v2

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class FollowUpSeasonV2(
    val seriesId: String,
    val title: String,
    val number: Int,
    val episodeCount: Int,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("seriesId", seriesId.take(256))
        .put("title", title.take(300))
        .put("number", number.coerceAtLeast(1))
        .put("episodeCount", episodeCount.coerceAtLeast(0))

    companion object {
        fun fromJson(json: JSONObject): FollowUpSeasonV2? {
            val id = json.optString("seriesId").trim()
            if (id.isBlank()) return null
            return FollowUpSeasonV2(
                seriesId = id.take(256),
                title = json.optString("title").take(300),
                number = json.optInt("number", 1).coerceAtLeast(1),
                episodeCount = json.optInt("episodeCount", 0).coerceAtLeast(0),
            )
        }
    }
}

data class FollowUpItemV2(
    val workId: String,
    val seriesId: String,
    val sourceId: String = "beixiaoguo-core",
    val title: String,
    val coverUrl: String = "",
    val seasons: List<FollowUpSeasonV2> = emptyList(),
    /** False until the first successful scan builds a baseline, avoiding stale false alerts. */
    val initialized: Boolean = false,
    val addedAtMs: Long = System.currentTimeMillis(),
    /** Updated on every attempt for round-robin rotation; does not suppress retries. */
    val lastAttemptAtMs: Long = 0L,
    /** Advanced only when season/detail check succeeded. */
    val lastSuccessfulCheckAtMs: Long = 0L,
    /** Updated when deep title search was attempted (short failure backoff). */
    val lastDeepSearchAttemptAtMs: Long = 0L,
    /** Advanced only when deep title search succeeded (controls the 6-hour cooldown). */
    val lastSuccessfulDeepSearchAtMs: Long = 0L,
) {
    val maxSeasonNumber: Int
        get() = seasons.maxOfOrNull { it.number } ?: followUpSeasonNumberV2(title) ?: 1

    fun toJson(): JSONObject = JSONObject()
        .put("workId", workId.take(512))
        .put("seriesId", seriesId.take(256))
        .put("sourceId", sourceId.take(128))
        .put("title", title.take(300))
        .put("coverUrl", coverUrl.take(2048))
        .put("seasons", JSONArray().apply { seasons.forEach { put(it.toJson()) } })
        .put("initialized", initialized)
        .put("addedAtMs", addedAtMs.coerceAtLeast(0L))
        .put("lastAttemptAtMs", lastAttemptAtMs.coerceAtLeast(0L))
        .put("lastSuccessfulCheckAtMs", lastSuccessfulCheckAtMs.coerceAtLeast(0L))
        .put("lastDeepSearchAttemptAtMs", lastDeepSearchAttemptAtMs.coerceAtLeast(0L))
        .put("lastSuccessfulDeepSearchAtMs", lastSuccessfulDeepSearchAtMs.coerceAtLeast(0L))

    companion object {
        fun fromJson(json: JSONObject): FollowUpItemV2? {
            val seriesId = json.optString("seriesId").trim()
            if (seriesId.isBlank()) return null
            val sourceId = json.optString("sourceId").trim().ifBlank { "beixiaoguo-core" }
            val workId = json.optString("workId").trim().ifBlank { "$sourceId:$seriesId" }
            val seasonsArray = json.optJSONArray("seasons") ?: JSONArray()
            val seasons = (0 until minOf(seasonsArray.length(), 64)).mapNotNull {
                seasonsArray.optJSONObject(it)?.let(FollowUpSeasonV2::fromJson)
            }
            val legacyChecked = json.optLong("lastCheckedAtMs", 0L).coerceAtLeast(0L)
            val legacyDeep = json.optLong("lastDeepSearchAtMs", 0L).coerceAtLeast(0L)
            return FollowUpItemV2(
                workId = workId.take(512),
                seriesId = seriesId.take(256),
                sourceId = sourceId.take(128),
                title = json.optString("title", seriesId).take(300),
                coverUrl = json.optString("coverUrl").take(2048),
                seasons = seasons,
                initialized = json.optBoolean("initialized", false),
                addedAtMs = json.optLong("addedAtMs", 0L).coerceAtLeast(0L),
                lastAttemptAtMs = json.optLong("lastAttemptAtMs", legacyChecked).coerceAtLeast(0L),
                lastSuccessfulCheckAtMs = json.optLong("lastSuccessfulCheckAtMs", legacyChecked).coerceAtLeast(0L),
                lastDeepSearchAttemptAtMs = json.optLong("lastDeepSearchAttemptAtMs", legacyDeep).coerceAtLeast(0L),
                lastSuccessfulDeepSearchAtMs = json.optLong("lastSuccessfulDeepSearchAtMs", legacyDeep).coerceAtLeast(0L),
            )
        }
    }
}

data class FollowUpNoticeV2(
    val key: String,
    val rootSeriesId: String,
    val targetSeriesId: String,
    val sourceId: String = "beixiaoguo-core",
    val title: String,
    val coverUrl: String = "",
    val message: String,
    val createdAtMs: Long = System.currentTimeMillis(),
) {
    fun toJson(): JSONObject = JSONObject()
        .put("key", key.take(256))
        .put("rootSeriesId", rootSeriesId.take(256))
        .put("targetSeriesId", targetSeriesId.take(256))
        .put("sourceId", sourceId.take(128))
        .put("title", title.take(300))
        .put("coverUrl", coverUrl.take(2048))
        .put("message", message.take(500))
        .put("createdAtMs", createdAtMs.coerceAtLeast(0L))

    companion object {
        fun fromJson(json: JSONObject): FollowUpNoticeV2? {
            val key = json.optString("key").trim()
            val target = json.optString("targetSeriesId").trim()
            if (key.isBlank() || target.isBlank()) return null
            return FollowUpNoticeV2(
                key = key.take(256),
                rootSeriesId = json.optString("rootSeriesId").take(256),
                targetSeriesId = target.take(256),
                sourceId = json.optString("sourceId").ifBlank { "beixiaoguo-core" }.take(128),
                title = json.optString("title").take(300),
                coverUrl = json.optString("coverUrl").take(2048),
                message = json.optString("message").take(500),
                createdAtMs = json.optLong("createdAtMs", 0L).coerceAtLeast(0L),
            )
        }
    }
}

private data class DecodedFollowUpStateV2(
    val items: List<FollowUpItemV2> = emptyList(),
    val notices: List<FollowUpNoticeV2> = emptyList(),
    val seenNoticeKeys: List<String> = emptyList(),
    val lastAnnouncementScanAtMs: Long = 0L,
)

class FollowUpStoreV2(
    private val file: File,
    private val debounceMs: Long = 1_500L,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    parentScope: CoroutineScope? = null,
) {
    private val ownsScope = parentScope == null
    private val scope = parentScope ?: CoroutineScope(SupervisorJob() + ioDispatcher)
    private val stateMutex = Mutex()
    private val writeMutex = Mutex()

    private val mutableItems = MutableStateFlow<List<FollowUpItemV2>>(emptyList())
    private val mutableNotices = MutableStateFlow<List<FollowUpNoticeV2>>(emptyList())
    private val mutableScanning = MutableStateFlow(false)
    private val mutableLastAnnouncementScanAtMs = MutableStateFlow(0L)
    private var seenNoticeKeys: List<String> = emptyList()
    private var revision = 0L
    private var persistedRevision = 0L
    private var pendingWrite: Job? = null

    val items: StateFlow<List<FollowUpItemV2>> = mutableItems.asStateFlow()
    val notices: StateFlow<List<FollowUpNoticeV2>> = mutableNotices.asStateFlow()
    val scanning: StateFlow<Boolean> = mutableScanning.asStateFlow()
    val lastAnnouncementScanAtMs: StateFlow<Long> = mutableLastAnnouncementScanAtMs.asStateFlow()

    suspend fun restore() {
        val decoded = withContext(ioDispatcher) {
            if (!file.isFile) DecodedFollowUpStateV2() else decode(file.readText(Charsets.UTF_8))
        }
        stateMutex.withLock {
            mutableItems.value = decoded.items
            mutableNotices.value = decoded.notices
            seenNoticeKeys = decoded.seenNoticeKeys
            mutableLastAnnouncementScanAtMs.value = decoded.lastAnnouncementScanAtMs
            revision += 1L
            persistedRevision = revision
        }
    }

    /** Adopts new/imported LibraryStoreV2 isFollowing rows and removes unfollowed entries. */
    suspend fun syncWithLibraryRecords(records: Map<String, LibraryRecord>) {
        val followedRecords = records.values.filter { it.isFollowing }
        val followedWorkIds = followedRecords.mapTo(HashSet()) { it.workId }
        stateMutex.withLock {
            val current = mutableItems.value.toMutableList()
            var changed = current.removeAll { it.workId !in followedWorkIds }
            val existingWorkIds = current.mapTo(HashSet()) { it.workId }
            val existingSeriesIds = current.flatMapTo(HashSet()) { item ->
                listOf(item.seriesId) + item.seasons.map { it.seriesId }
            }
            for (record in followedRecords) {
                if (current.size >= MAX_ITEMS) break
                val separator = record.workId.indexOf(':')
                val sourceId = if (separator > 0) record.workId.substring(0, separator) else "beixiaoguo-core"
                val seriesId = if (separator > 0) record.workId.substring(separator + 1) else record.workId
                if (seriesId.isBlank() || record.workId in existingWorkIds || seriesId in existingSeriesIds) continue
                current += FollowUpItemV2(
                    workId = record.workId,
                    seriesId = seriesId,
                    sourceId = sourceId,
                    title = record.title.ifBlank { seriesId },
                    coverUrl = record.coverUrl,
                    seasons = listOf(
                        FollowUpSeasonV2(
                            seriesId = seriesId,
                            title = record.title.ifBlank { seriesId },
                            number = followUpSeasonNumberV2(record.title) ?: 1,
                            episodeCount = record.episodeCount.coerceAtLeast(0),
                        )
                    ),
                    initialized = false,
                    addedAtMs = record.updatedAtMs.takeIf { it > 0L } ?: System.currentTimeMillis(),
                )
                existingWorkIds += record.workId
                existingSeriesIds += seriesId
                changed = true
            }
            if (changed) {
                mutableItems.value = current
                val remainingRoots = current.mapTo(HashSet()) { it.seriesId }
                mutableNotices.value = mutableNotices.value.filter { it.rootSeriesId in remainingRoots }
                revision += 1L
                scheduleWriteLocked()
            }
        }
    }

    suspend fun updateItem(updated: FollowUpItemV2) {
        stateMutex.withLock {
            if (mutableItems.value.none { it.workId == updated.workId }) return@withLock
            mutableItems.value = mutableItems.value.map { if (it.workId == updated.workId) updated else it }
            revision += 1L
            scheduleWriteLocked()
        }
    }

    /** Returns the exact count of newly deduplicated notices added (independent of MAX_NOTICES cap). */
    suspend fun queueNotices(incoming: List<FollowUpNoticeV2>): Int {
        if (incoming.isEmpty()) return 0
        return stateMutex.withLock {
            val seen = seenNoticeKeys.toMutableSet()
            val additions = incoming.distinctBy { it.key }.filter { it.key.isNotBlank() && seen.add(it.key) }
            if (additions.isEmpty()) return@withLock 0
            seenNoticeKeys = (seenNoticeKeys + additions.map { it.key }).distinct().takeLast(MAX_SEEN_KEYS)
            mutableNotices.value = (mutableNotices.value + additions).takeLast(MAX_NOTICES)
            revision += 1L
            scheduleWriteLocked()
            additions.size
        }
    }

    suspend fun dismissNotices(keys: Collection<String>) {
        if (keys.isEmpty()) return
        val wanted = keys.toSet()
        stateMutex.withLock {
            val next = mutableNotices.value.filterNot { it.key in wanted }
            if (next.size == mutableNotices.value.size) return@withLock
            mutableNotices.value = next
            revision += 1L
            scheduleWriteLocked()
        }
    }

    suspend fun markAnnouncementScanAt(timestampMs: Long) {
        stateMutex.withLock {
            mutableLastAnnouncementScanAtMs.value = timestampMs.coerceAtLeast(0L)
            revision += 1L
            scheduleWriteLocked()
        }
    }

    internal fun setScanning(active: Boolean) {
        mutableScanning.value = active
    }

    suspend fun flushNow() {
        writeMutex.withLock writeLock@{
            while (true) {
                val snapshot = stateMutex.withLock stateLock@{
                    if (persistedRevision >= revision) return@stateLock null
                    revision to encode(
                        mutableItems.value,
                        mutableNotices.value,
                        seenNoticeKeys,
                        mutableLastAnnouncementScanAtMs.value,
                    )
                } ?: return@writeLock
                withContext(ioDispatcher) { atomicWrite(snapshot.second) }
                val latest = stateMutex.withLock {
                    if (revision == snapshot.first) {
                        persistedRevision = snapshot.first
                        true
                    } else false
                }
                if (latest) return@writeLock
            }
        }
    }

    suspend fun closeAndFlush() {
        pendingWrite?.cancel()
        flushNow()
        if (ownsScope) scope.cancel()
    }

    private fun scheduleWriteLocked() {
        pendingWrite?.cancel()
        pendingWrite = scope.launch {
            if (debounceMs > 0L) delay(debounceMs)
            try {
                flushNow()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Leave persistedRevision behind revision so a later flush retries safely.
            }
        }
    }

    private fun atomicWrite(content: String) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(content, Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
        }
    }

    private fun encode(
        items: List<FollowUpItemV2>,
        notices: List<FollowUpNoticeV2>,
        seenKeys: List<String>,
        lastAnnouncementScanAtMs: Long,
    ): String = JSONObject()
        .put("schema_version", 2)
        .put("items", JSONArray().apply { items.forEach { put(it.toJson()) } })
        .put("notices", JSONArray().apply { notices.forEach { put(it.toJson()) } })
        .put("seenNoticeKeys", JSONArray(seenKeys.takeLast(MAX_SEEN_KEYS)))
        .put("lastAnnouncementScanAtMs", lastAnnouncementScanAtMs.coerceAtLeast(0L))
        .toString()

    private fun decode(raw: String): DecodedFollowUpStateV2 = runCatching {
        val json = JSONObject(raw)
        val itemsArr = json.optJSONArray("items") ?: JSONArray()
        val noticesArr = json.optJSONArray("notices") ?: JSONArray()
        val seenArr = json.optJSONArray("seenNoticeKeys") ?: JSONArray()
        DecodedFollowUpStateV2(
            items = (0 until minOf(itemsArr.length(), MAX_ITEMS)).mapNotNull {
                itemsArr.optJSONObject(it)?.let(FollowUpItemV2::fromJson)
            },
            notices = (0 until minOf(noticesArr.length(), MAX_NOTICES)).mapNotNull {
                noticesArr.optJSONObject(it)?.let(FollowUpNoticeV2::fromJson)
            },
            seenNoticeKeys = (0 until minOf(seenArr.length(), MAX_SEEN_KEYS * 2))
                .map { seenArr.optString(it).trim() }
                .filter { it.isNotBlank() }
                .takeLast(MAX_SEEN_KEYS),
            lastAnnouncementScanAtMs = json.optLong("lastAnnouncementScanAtMs", 0L).coerceAtLeast(0L),
        )
    }.getOrDefault(DecodedFollowUpStateV2())

    companion object {
        const val MAX_ITEMS = 200
        const val MAX_NOTICES = 100
        const val MAX_SEEN_KEYS = 500
    }
}

private const val CN_NUMERALS = "[0-9一二两三四五六七八九十百零〇]+"
private val followUpSeasonSuffixRegex = Regex("(?:第\\s*)?($CN_NUMERALS)\\s*(?:季|部)\\s*$")

internal fun parseChineseNumberV2(raw: String): Int {
    raw.toIntOrNull()?.let { return it }
    val digits = mapOf(
        '零' to 0, '〇' to 0, '一' to 1, '二' to 2, '两' to 2, '三' to 3,
        '四' to 4, '五' to 5, '六' to 6, '七' to 7, '八' to 8, '九' to 9,
    )
    var total = 0
    var current = 0
    for (ch in raw) {
        when (ch) {
            '十' -> { total += maxOf(current, 1) * 10; current = 0 }
            '百' -> { total += maxOf(current, 1) * 100; current = 0 }
            else -> current = digits[ch] ?: 0
        }
    }
    return total + current
}

fun followUpSeasonNumberV2(title: String): Int? =
    followUpSeasonSuffixRegex.find(title.trim())?.groupValues?.getOrNull(1)
        ?.let(::parseChineseNumberV2)?.takeIf { it > 0 }

fun followUpRootTitleV2(title: String): String {
    val clean = title.trim().trim { it in "《》〈〉「」『』【】\"' " }
    val match = followUpSeasonSuffixRegex.find(clean)
    val root = if (match == null) clean else clean.substring(0, match.range.first)
    return root.trim().trimEnd('：', ':', ' ', '-', '—', '_', '·', '|')
}

fun followUpSameSeriesTitleV2(first: String, second: String): Boolean {
    fun normalize(value: String) = followUpRootTitleV2(value).lowercase()
        .filterNot { it.isWhitespace() || it in "《》〈〉「」『』【】()（）:：-_—·|\"'" }
    val a = normalize(first)
    return a.isNotEmpty() && a == normalize(second)
}
