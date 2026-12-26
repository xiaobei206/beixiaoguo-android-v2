package com.beixiaoguo.domain.v2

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

/**
 * Asynchronous catalog-only library persistence. Its schema stores stable ids,
 * title/progress/favorite metadata only; never pass URLs, headers, keys or media here.
 */
data class LibraryRecord(
    val workId: String,
    val title: String,
    val lastEpisodeId: String = "",
    val positionMs: Long = 0L,
    val isFavorite: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis(),
)

class LibraryStoreV2(
    private val file: File,
    private val debounceMs: Long = 3_000L,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    parentScope: CoroutineScope? = null,
) {
    private val ownsScope = parentScope == null
    private val scope = parentScope ?: CoroutineScope(SupervisorJob() + ioDispatcher)
    private val stateMutex = Mutex()
    private val writeMutex = Mutex()
    private val mutableRecords = MutableStateFlow<Map<String, LibraryRecord>>(emptyMap())
    private var revision = 0L
    private var persistedRevision = 0L
    private var pendingWrite: Job? = null

    val records: StateFlow<Map<String, LibraryRecord>> = mutableRecords.asStateFlow()

    init {
        require(debounceMs >= 0L) { "debounceMs must not be negative." }
    }

    suspend fun restore() {
        val loaded = withContext(ioDispatcher) {
            if (!file.isFile) emptyMap() else decode(file.readText(Charsets.UTF_8))
        }
        stateMutex.withLock {
            mutableRecords.value = loaded
            revision += 1
            persistedRevision = revision
        }
    }

    suspend fun upsert(record: LibraryRecord) {
        require(record.workId.isNotBlank()) { "workId must not be blank." }
        val safeRecord = record.copy(positionMs = record.positionMs.coerceAtLeast(0L))
        stateMutex.withLock {
            mutableRecords.value = mutableRecords.value + (safeRecord.workId to safeRecord)
            revision += 1
            scheduleWriteLocked()
        }
    }

    suspend fun remove(workId: String) {
        stateMutex.withLock {
            if (workId !in mutableRecords.value) return@withLock
            mutableRecords.value = mutableRecords.value - workId
            revision += 1
            scheduleWriteLocked()
        }
    }

    suspend fun flushNow() {
        writeMutex.withLock writeLock@{
            while (true) {
                val snapshot = stateMutex.withLock stateLock@{
                    if (persistedRevision >= revision) return@stateLock null
                    revision to encode(mutableRecords.value)
                } ?: return@writeLock

                withContext(ioDispatcher) { atomicWrite(snapshot.second) }

                val isLatest = stateMutex.withLock {
                    if (revision == snapshot.first) {
                        persistedRevision = snapshot.first
                        true
                    } else {
                        false
                    }
                }
                if (isLatest) return@writeLock
            }
        }
    }

    suspend fun closeAndFlush() {
        flushNow()
        if (ownsScope) scope.cancel()
    }

    private fun scheduleWriteLocked() {
        pendingWrite?.cancel()
        pendingWrite = scope.launch {
            delay(debounceMs)
            flushNow()
        }
    }

    private fun atomicWrite(content: String) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(content, Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
        }
    }

    private fun encode(records: Map<String, LibraryRecord>): String {
        val array = JSONArray()
        records.values.sortedBy { it.workId }.forEach { record ->
            array.put(
                JSONObject()
                    .put("workId", record.workId)
                    .put("title", record.title)
                    .put("lastEpisodeId", record.lastEpisodeId)
                    .put("positionMs", record.positionMs.coerceAtLeast(0L))
                    .put("isFavorite", record.isFavorite)
                    .put("updatedAtMs", record.updatedAtMs),
            )
        }
        return JSONObject().put("schema_version", 1).put("records", array).toString()
    }

    private fun decode(raw: String): Map<String, LibraryRecord> {
        val root = JSONObject(raw)
        require(root.optInt("schema_version", 0) == 1) { "Unsupported library schema." }
        val array = root.optJSONArray("records") ?: JSONArray()
        val result = LinkedHashMap<String, LibraryRecord>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val id = item.optString("workId").takeIf { it.isNotBlank() } ?: continue
            result[id] = LibraryRecord(
                workId = id,
                title = item.optString("title"),
                lastEpisodeId = item.optString("lastEpisodeId"),
                positionMs = item.optLong("positionMs", 0L).coerceAtLeast(0L),
                isFavorite = item.optBoolean("isFavorite", false),
                updatedAtMs = item.optLong("updatedAtMs", 0L).coerceAtLeast(0L),
            )
        }
        return result
    }
}
