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

/** Catalog metadata only: URLs are artwork-only; playback URLs/headers/keys/media are never stored. */
data class LibraryRecord(
    val workId: String,
    val title: String,
    val lastEpisodeId: String = "",
    val lastEpisodeNumber: Int = 0,
    val positionMs: Long = 0L,
    val isFavorite: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis(),
    val isFollowing: Boolean = false,
    val watchedEpisodeIndices: Set<Int> = emptySet(),
    val episodeCount: Int = 0,
    val coverUrl: String = "",
)

/**
 * Merge playback progress without erasing existing library metadata such as following,
 * favorites, watched episodes, artwork, or the known episode count.
 */
fun LibraryRecord.withPlaybackProgress(
    title: String,
    episodeId: String,
    episodeNumber: Int = 0,
    positionMs: Long,
    coverUrl: String,
    episodeCount: Int,
    updatedAtMs: Long = System.currentTimeMillis(),
): LibraryRecord = copy(
    title = title,
    lastEpisodeId = episodeId,
    lastEpisodeNumber = episodeNumber.takeIf { it > 0 } ?: if (episodeId == this.lastEpisodeId) this.lastEpisodeNumber else 0,
    positionMs = positionMs.coerceAtLeast(0L),
    coverUrl = coverUrl.ifBlank { this.coverUrl },
    episodeCount = episodeCount.takeIf { it > 0 } ?: this.episodeCount,
    updatedAtMs = updatedAtMs,
)

/** Persisted per-network playback behavior. Resource prewarm resolves streams; it never downloads full media. */
data class PlaybackLabProfileV2(
    val speed: Float = 1.0f,
    val autoplay: Boolean = true,
    val danmakuEnabled: Boolean = true,
    val suppressControlsOnAutoNext: Boolean = true,
    val preferredVariantLabel: String = "",
    /** Core V2 native per-stream Range cache cap (DirectRAM keeps this at metadata-only 4 MiB). */
    val coreRangeCacheLimitMiB: Int = 4,
    val coreNativeTotalCacheMiB: Int = 256,
    val coreProxyMaxActiveStreams: Int = 16,
    val prewarmEnabled: Boolean = true,
    val resourcePrewarmDepth: Int = 1,
    val resourcePrewarmDelaySeconds: Int = 0,
    val warmupFirstFrameEnabled: Boolean = true,
    val seamlessQueueEnabled: Boolean = true,
    val queueLeadSeconds: Int = 15,
) {
    fun normalized(): PlaybackLabProfileV2 = copy(
        speed = speed.takeIf { it.isFinite() }?.coerceIn(0.5f, 5.0f) ?: 1.0f,
        preferredVariantLabel = preferredVariantLabel.trim().take(120),
        coreRangeCacheLimitMiB = coreRangeCacheLimitMiB.coerceIn(0, 64),
        coreNativeTotalCacheMiB = if (coreRangeCacheLimitMiB <= 0) 0 else coreNativeTotalCacheMiB.coerceIn(64, 1024),
        coreProxyMaxActiveStreams = coreProxyMaxActiveStreams.coerceIn(4, 64),
        resourcePrewarmDepth = resourcePrewarmDepth.coerceIn(0, 3),
        resourcePrewarmDelaySeconds = resourcePrewarmDelaySeconds.coerceIn(0, 60),
        queueLeadSeconds = queueLeadSeconds.coerceIn(0, 120),
    )
}

data class LibraryPlaybackSettingsV2(
    val speed: Float = 1.0f,
    val autoplay: Boolean = true,
    val danmakuEnabled: Boolean = true,
    val suppressControlsOnAutoNext: Boolean = true,
    val preferredVariantLabel: String = "",
    /** Core V2 native per-stream Range cache cap (DirectRAM keeps this at metadata-only 4 MiB). */
    val coreRangeCacheLimitMiB: Int = 4,
    val coreNativeTotalCacheMiB: Int = 256,
    val coreProxyMaxActiveStreams: Int = 16,
    val prewarmEnabled: Boolean = true,
    val resourcePrewarmDepth: Int = 1,
    val resourcePrewarmDelaySeconds: Int = 0,
    val activeNetworkIsWifi: Boolean = false,
    val wifiProfile: PlaybackLabProfileV2 = PlaybackLabProfileV2(),
    val mobileProfile: PlaybackLabProfileV2 = PlaybackLabProfileV2(),
    val warmupFirstFrameEnabled: Boolean = true,
    val seamlessQueueEnabled: Boolean = true,
    val queueLeadSeconds: Int = 15,
) {
    fun normalized(): LibraryPlaybackSettingsV2 = copy(
        speed = speed.takeIf { it.isFinite() }?.coerceIn(0.5f, 5.0f) ?: 1.0f,
        preferredVariantLabel = preferredVariantLabel.trim().take(120),
        coreRangeCacheLimitMiB = coreRangeCacheLimitMiB.coerceIn(0, 64),
        coreNativeTotalCacheMiB = if (coreRangeCacheLimitMiB <= 0) 0 else coreNativeTotalCacheMiB.coerceIn(64, 1024),
        coreProxyMaxActiveStreams = coreProxyMaxActiveStreams.coerceIn(4, 64),
        resourcePrewarmDepth = resourcePrewarmDepth.coerceIn(0, 3),
        resourcePrewarmDelaySeconds = resourcePrewarmDelaySeconds.coerceIn(0, 60),
        queueLeadSeconds = queueLeadSeconds.coerceIn(0, 120),
        wifiProfile = wifiProfile.normalized(),
        mobileProfile = mobileProfile.normalized(),
    )

    fun profileFor(wifi: Boolean): PlaybackLabProfileV2 =
        (if (wifi) wifiProfile else mobileProfile).normalized()

    fun withActiveProfile(wifi: Boolean): LibraryPlaybackSettingsV2 {
        val profile = profileFor(wifi)
        return copy(
            speed = profile.speed,
            autoplay = profile.autoplay,
            danmakuEnabled = profile.danmakuEnabled,
            suppressControlsOnAutoNext = profile.suppressControlsOnAutoNext,
            preferredVariantLabel = profile.preferredVariantLabel,
            coreRangeCacheLimitMiB = profile.coreRangeCacheLimitMiB,
            coreNativeTotalCacheMiB = profile.coreNativeTotalCacheMiB,
            coreProxyMaxActiveStreams = profile.coreProxyMaxActiveStreams,
            prewarmEnabled = profile.prewarmEnabled,
            resourcePrewarmDepth = profile.resourcePrewarmDepth,
            resourcePrewarmDelaySeconds = profile.resourcePrewarmDelaySeconds,
            warmupFirstFrameEnabled = profile.warmupFirstFrameEnabled,
            seamlessQueueEnabled = profile.seamlessQueueEnabled,
            queueLeadSeconds = profile.queueLeadSeconds,
            activeNetworkIsWifi = wifi,
        ).normalized()
    }

    fun withProfileFor(wifi: Boolean, profile: PlaybackLabProfileV2): LibraryPlaybackSettingsV2 {
        val safe = profile.normalized()
        val withSavedProfile = if (wifi) copy(wifiProfile = safe) else copy(mobileProfile = safe)
        return if (activeNetworkIsWifi == wifi) {
            withSavedProfile.copy(
                speed = safe.speed,
                autoplay = safe.autoplay,
                danmakuEnabled = safe.danmakuEnabled,
                suppressControlsOnAutoNext = safe.suppressControlsOnAutoNext,
                preferredVariantLabel = safe.preferredVariantLabel,
                coreRangeCacheLimitMiB = safe.coreRangeCacheLimitMiB,
                coreNativeTotalCacheMiB = safe.coreNativeTotalCacheMiB,
                coreProxyMaxActiveStreams = safe.coreProxyMaxActiveStreams,
                prewarmEnabled = safe.prewarmEnabled,
                resourcePrewarmDepth = safe.resourcePrewarmDepth,
                resourcePrewarmDelaySeconds = safe.resourcePrewarmDelaySeconds,
                warmupFirstFrameEnabled = safe.warmupFirstFrameEnabled,
                seamlessQueueEnabled = safe.seamlessQueueEnabled,
                queueLeadSeconds = safe.queueLeadSeconds,
            ).normalized().withStoredActiveProfile()
        } else withSavedProfile.normalized()
    }

    fun activeProfile(): PlaybackLabProfileV2 = PlaybackLabProfileV2(
        speed = speed,
        autoplay = autoplay,
        danmakuEnabled = danmakuEnabled,
        suppressControlsOnAutoNext = suppressControlsOnAutoNext,
        preferredVariantLabel = preferredVariantLabel,
        coreRangeCacheLimitMiB = coreRangeCacheLimitMiB,
        coreNativeTotalCacheMiB = coreNativeTotalCacheMiB,
        coreProxyMaxActiveStreams = coreProxyMaxActiveStreams,
        prewarmEnabled = prewarmEnabled,
        resourcePrewarmDepth = resourcePrewarmDepth,
        resourcePrewarmDelaySeconds = resourcePrewarmDelaySeconds,
        warmupFirstFrameEnabled = warmupFirstFrameEnabled,
        seamlessQueueEnabled = seamlessQueueEnabled,
        queueLeadSeconds = queueLeadSeconds,
    ).normalized()

    /** Keep legacy active fields and the matching Wi-Fi/mobile profile in sync on every settings edit. */
    fun withStoredActiveProfile(): LibraryPlaybackSettingsV2 {
        val active = activeProfile()
        return if (activeNetworkIsWifi) copy(wifiProfile = active).normalized()
        else copy(mobileProfile = active).normalized()
    }
}

private fun PlaybackLabProfileV2.toJsonObject(): JSONObject = JSONObject()
    .put("speed", speed.coerceIn(0.5f, 5.0f).toDouble())
    .put("autoplay", autoplay)
    .put("danmakuEnabled", danmakuEnabled)
    .put("suppressControlsOnAutoNext", suppressControlsOnAutoNext)
    .put("preferredVariantLabel", preferredVariantLabel.trim().take(120))
    .put("coreRangeCacheLimitMiB", coreRangeCacheLimitMiB.coerceIn(0, 64))
    .put("coreNativeTotalCacheMiB", coreNativeTotalCacheMiB)
    .put("coreProxyMaxActiveStreams", coreProxyMaxActiveStreams)
    .put("prewarmEnabled", prewarmEnabled)
    .put("resourcePrewarmDepth", resourcePrewarmDepth.coerceIn(0, 3))
    .put("resourcePrewarmDelaySeconds", resourcePrewarmDelaySeconds.coerceIn(0, 60))
    .put("warmupFirstFrameEnabled", warmupFirstFrameEnabled)
    .put("seamlessQueueEnabled", seamlessQueueEnabled)
    .put("queueLeadSeconds", queueLeadSeconds.coerceIn(0, 120))

private fun JSONObject.toPlaybackLabProfile(fallback: PlaybackLabProfileV2): PlaybackLabProfileV2 {
    val speed = optDouble("speed", fallback.speed.toDouble()).toFloat()
    return PlaybackLabProfileV2(
        speed = speed,
        autoplay = optBoolean("autoplay", fallback.autoplay),
        danmakuEnabled = optBoolean("danmakuEnabled", fallback.danmakuEnabled),
        suppressControlsOnAutoNext = optBoolean("suppressControlsOnAutoNext", fallback.suppressControlsOnAutoNext),
        preferredVariantLabel = optString("preferredVariantLabel", fallback.preferredVariantLabel).take(120),
        coreRangeCacheLimitMiB = optInt("coreRangeCacheLimitMiB", fallback.coreRangeCacheLimitMiB),
        coreNativeTotalCacheMiB = optInt("coreNativeTotalCacheMiB", fallback.coreNativeTotalCacheMiB),
        coreProxyMaxActiveStreams = optInt("coreProxyMaxActiveStreams", fallback.coreProxyMaxActiveStreams),
        prewarmEnabled = optBoolean("prewarmEnabled", fallback.prewarmEnabled),
        resourcePrewarmDepth = optInt("resourcePrewarmDepth", fallback.resourcePrewarmDepth),
        resourcePrewarmDelaySeconds = optInt("resourcePrewarmDelaySeconds", fallback.resourcePrewarmDelaySeconds),
        warmupFirstFrameEnabled = optBoolean("warmupFirstFrameEnabled", fallback.warmupFirstFrameEnabled),
        seamlessQueueEnabled = optBoolean("seamlessQueueEnabled", fallback.seamlessQueueEnabled),
        queueLeadSeconds = optInt("queueLeadSeconds", fallback.queueLeadSeconds),
    ).normalized()
}

private data class DecodedLibraryV2(
    val records: Map<String, LibraryRecord> = emptyMap(),
    val searchHistory: List<String> = emptyList(),
    val notInterestedWorkIds: Set<String> = emptySet(),
    val settings: LibraryPlaybackSettingsV2 = LibraryPlaybackSettingsV2(),
    val schemaVersion: Int = LibraryStoreV2.CURRENT_SCHEMA_VERSION,
)

/**
 * Versioned, debounced single-writer persistence for the anonymous local library.
 * Schema v2 reads v1 files and adds following/watched/search/ignored/playback preferences.
 * It never stores stream IDs, playback capability URLs, auth headers, CENC keys or media bytes.
 */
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
    private val mutableSearchHistory = MutableStateFlow<List<String>>(emptyList())
    private val mutableNotInterested = MutableStateFlow<Set<String>>(emptySet())
    private val mutablePlaybackSettings = MutableStateFlow(LibraryPlaybackSettingsV2())
    private var revision = 0L
    private var persistedRevision = 0L
    private var pendingWrite: Job? = null

    val records: StateFlow<Map<String, LibraryRecord>> = mutableRecords.asStateFlow()
    val searchHistory: StateFlow<List<String>> = mutableSearchHistory.asStateFlow()
    val notInterestedWorkIds: StateFlow<Set<String>> = mutableNotInterested.asStateFlow()
    val playbackSettings: StateFlow<LibraryPlaybackSettingsV2> = mutablePlaybackSettings.asStateFlow()

    init {
        require(debounceMs >= 0L) { "debounceMs must not be negative." }
    }

    suspend fun restore() {
        val decoded = withContext(ioDispatcher) {
            if (!file.isFile) DecodedLibraryV2() else decode(file.readText(Charsets.UTF_8))
        }
        stateMutex.withLock {
            mutableRecords.value = decoded.records
            mutableSearchHistory.value = decoded.searchHistory
            mutableNotInterested.value = decoded.notInterestedWorkIds
            mutablePlaybackSettings.value = decoded.settings
            revision += 1L
            persistedRevision = if (decoded.schemaVersion >= CURRENT_SCHEMA_VERSION) revision else revision - 1L
            if (decoded.schemaVersion < CURRENT_SCHEMA_VERSION) scheduleWriteLocked()
        }
    }

    suspend fun upsert(record: LibraryRecord) {
        require(record.workId.isNotBlank()) { "workId must not be blank." }
        val safeRecord = sanitizeRecord(record)
        stateMutex.withLock {
            mutableRecords.value = mutableRecords.value + (safeRecord.workId to safeRecord)
            revision += 1L
            scheduleWriteLocked()
        }
    }

    suspend fun remove(workId: String) {
        stateMutex.withLock {
            if (workId !in mutableRecords.value) return@withLock
            mutableRecords.value = mutableRecords.value - workId
            revision += 1L
            scheduleWriteLocked()
        }
    }

    suspend fun setFollowing(workId: String, title: String, following: Boolean, coverUrl: String = "", episodeCount: Int = 0) {
        require(workId.isNotBlank()) { "workId must not be blank." }
        stateMutex.withLock {
            val existing = mutableRecords.value[workId]
            val record = sanitizeRecord(
                (existing ?: LibraryRecord(workId, title)).copy(
                    title = title.take(512),
                    isFollowing = following,
                    coverUrl = coverUrl.ifBlank { existing?.coverUrl.orEmpty() }.take(2048),
                    episodeCount = episodeCount.takeIf { it > 0 } ?: (existing?.episodeCount ?: 0),
                    updatedAtMs = System.currentTimeMillis(),
                )
            )
            mutableRecords.value = mutableRecords.value + (workId to record)
            revision += 1L
            scheduleWriteLocked()
        }
    }

    suspend fun setEpisodeWatched(workId: String, title: String, episodeIndex: Int, watched: Boolean, coverUrl: String = "", episodeCount: Int = 0) {
        require(workId.isNotBlank()) { "workId must not be blank." }
        require(episodeIndex in 0..100_000) { "episodeIndex is out of range." }
        stateMutex.withLock {
            val existing = mutableRecords.value[workId]
            val watchedIndices = (existing?.watchedEpisodeIndices ?: emptySet()).toMutableSet()
            if (watched) watchedIndices += episodeIndex else watchedIndices -= episodeIndex
            val record = sanitizeRecord(
                (existing ?: LibraryRecord(workId, title)).copy(
                    title = title.take(512),
                    watchedEpisodeIndices = watchedIndices,
                    coverUrl = coverUrl.ifBlank { existing?.coverUrl.orEmpty() }.take(2048),
                    episodeCount = episodeCount.takeIf { it > 0 } ?: (existing?.episodeCount ?: 0),
                    updatedAtMs = System.currentTimeMillis(),
                )
            )
            mutableRecords.value = mutableRecords.value + (workId to record)
            revision += 1L
            scheduleWriteLocked()
        }
    }

    suspend fun setNotInterested(workId: String, notInterested: Boolean) {
        require(workId.isNotBlank()) { "workId must not be blank." }
        stateMutex.withLock {
            val next = mutableNotInterested.value.toMutableSet()
            if (notInterested) next += workId else next -= workId
            mutableNotInterested.value = next.toSet()
            revision += 1L
            scheduleWriteLocked()
        }
    }

    suspend fun addSearchHistory(query: String) {
        val normalized = query.trim().take(128)
        if (normalized.isBlank()) return
        stateMutex.withLock {
            mutableSearchHistory.value = (listOf(normalized) + mutableSearchHistory.value.filterNot { it == normalized })
                .take(MAX_SEARCH_HISTORY)
            revision += 1L
            scheduleWriteLocked()
        }
    }

    suspend fun clearSearchHistory() {
        stateMutex.withLock {
            if (mutableSearchHistory.value.isEmpty()) return@withLock
            mutableSearchHistory.value = emptyList()
            revision += 1L
            scheduleWriteLocked()
        }
    }

    /** Remove one work's resume position without deleting its favorite/following/watched state. */
    suspend fun clearHistoryEntry(workId: String) {
        stateMutex.withLock {
            val existing = mutableRecords.value[workId] ?: return@withLock
            val next = if (!existing.isFavorite && !existing.isFollowing && existing.watchedEpisodeIndices.isEmpty()) {
                mutableRecords.value - workId
            } else {
                mutableRecords.value + (workId to existing.copy(
                    lastEpisodeId = "",
                    lastEpisodeNumber = 0,
                    positionMs = 0L,
                ))
            }
            mutableRecords.value = next
            revision += 1L
            scheduleWriteLocked()
        }
    }

    suspend fun updatePlaybackSettings(settings: LibraryPlaybackSettingsV2) {
        stateMutex.withLock {
            mutablePlaybackSettings.value = settings.normalized().withStoredActiveProfile()
            revision += 1L
            scheduleWriteLocked()
        }
    }

    suspend fun updateNetworkProfile(forWifi: Boolean, profile: PlaybackLabProfileV2) {
        stateMutex.withLock {
            mutablePlaybackSettings.value = mutablePlaybackSettings.value.withProfileFor(forWifi, profile)
            revision += 1L
            scheduleWriteLocked()
        }
    }

    suspend fun setCurrentNetworkIsWifi(wifi: Boolean) {
        stateMutex.withLock {
            val current = mutablePlaybackSettings.value
            if (current.activeNetworkIsWifi == wifi) return@withLock
            mutablePlaybackSettings.value = current.withActiveProfile(wifi).withStoredActiveProfile()
            revision += 1L
            scheduleWriteLocked()
        }
    }

    suspend fun exportBackupJson(): String = stateMutex.withLock {
        encode(mutableRecords.value, mutableSearchHistory.value, mutableNotInterested.value, mutablePlaybackSettings.value)
            .also { require(it.toByteArray(Charsets.UTF_8).size <= MAX_BACKUP_BYTES) { "Library backup exceeds 8 MiB." } }
    }

    /** Merge a validated backup; importing never clears local-only data. */
    suspend fun importBackupJson(raw: String) {
        require(raw.toByteArray(Charsets.UTF_8).size <= MAX_BACKUP_BYTES) { "Library backup exceeds 8 MiB." }
        val incoming = decode(raw)
        stateMutex.withLock {
            val merged = mutableRecords.value.toMutableMap()
            incoming.records.forEach { (key, record) ->
                val existing = merged[key]
                if (existing == null || record.updatedAtMs >= existing.updatedAtMs) merged[key] = record
            }
            require(merged.size <= MAX_RECORDS) { "Backup would exceed the local library limit." }
            mutableRecords.value = merged
            mutableSearchHistory.value = (incoming.searchHistory + mutableSearchHistory.value).distinct().take(MAX_SEARCH_HISTORY)
            mutableNotInterested.value = (mutableNotInterested.value + incoming.notInterestedWorkIds)
                .take(MAX_NOT_INTERESTED).toSet()
            mutablePlaybackSettings.value = incoming.settings
            revision += 1L
            scheduleWriteLocked()
        }
    }

    suspend fun flushNow() {
        writeMutex.withLock writeLock@{
            while (true) {
                val snapshot = stateMutex.withLock stateLock@{
                    if (persistedRevision >= revision) return@stateLock null
                    revision to encode(
                        mutableRecords.value,
                        mutableSearchHistory.value,
                        mutableNotInterested.value,
                        mutablePlaybackSettings.value,
                    )
                } ?: return@writeLock
                withContext(ioDispatcher) { atomicWrite(snapshot.second) }
                val isLatest = stateMutex.withLock {
                    if (revision == snapshot.first) {
                        persistedRevision = snapshot.first
                        true
                    } else false
                }
                if (isLatest) return@writeLock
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
            delay(debounceMs)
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

    private fun sanitizeRecord(record: LibraryRecord): LibraryRecord = record.copy(
        title = record.title.take(512),
        lastEpisodeId = record.lastEpisodeId.take(256),
        lastEpisodeNumber = record.lastEpisodeNumber.coerceIn(0, 100_000),
        positionMs = record.positionMs.coerceAtLeast(0L),
        updatedAtMs = record.updatedAtMs.coerceAtLeast(0L),
        watchedEpisodeIndices = record.watchedEpisodeIndices.asSequence().filter { it in 0..100_000 }.take(2000).toSet(),
        episodeCount = record.episodeCount.coerceIn(0, 100_000),
        coverUrl = record.coverUrl.take(2048),
    )

    private fun encode(records: Map<String, LibraryRecord>, history: List<String>, ignored: Set<String>, settings: LibraryPlaybackSettingsV2): String {
        val array = JSONArray()
        records.values.sortedBy { it.workId }.forEach { record ->
            array.put(
                JSONObject()
                    .put("workId", record.workId.take(512))
                    .put("title", record.title.take(512))
                    .put("lastEpisodeId", record.lastEpisodeId.take(256))
                    .put("lastEpisodeNumber", record.lastEpisodeNumber.coerceIn(0, 100_000))
                    .put("positionMs", record.positionMs.coerceAtLeast(0L))
                    .put("isFavorite", record.isFavorite)
                    .put("updatedAtMs", record.updatedAtMs.coerceAtLeast(0L))
                    .put("isFollowing", record.isFollowing)
                    .put("watchedEpisodeIndices", JSONArray(record.watchedEpisodeIndices.sorted()))
                    .put("episodeCount", record.episodeCount.coerceIn(0, 100_000))
                    .put("coverUrl", record.coverUrl.take(2048)),
            )
        }
        return JSONObject()
            .put("schema_version", CURRENT_SCHEMA_VERSION)
            .put("records", array)
            .put("searchHistory", JSONArray(history.take(MAX_SEARCH_HISTORY)))
            .put("notInterestedWorkIds", JSONArray(ignored.take(MAX_NOT_INTERESTED)))
            .put("playbackSettings", JSONObject()
                .put("speed", settings.speed.coerceIn(0.5f, 5.0f).toDouble())
                .put("autoplay", settings.autoplay)
                .put("danmakuEnabled", settings.danmakuEnabled)
                .put("suppressControlsOnAutoNext", settings.suppressControlsOnAutoNext)
                .put("preferredVariantLabel", settings.preferredVariantLabel.trim().take(120))
                .put("coreRangeCacheLimitMiB", settings.coreRangeCacheLimitMiB.coerceIn(0, 64))
                .put("coreNativeTotalCacheMiB", settings.coreNativeTotalCacheMiB)
                .put("coreProxyMaxActiveStreams", settings.coreProxyMaxActiveStreams)
                .put("prewarmEnabled", settings.prewarmEnabled)
                .put("resourcePrewarmDepth", settings.resourcePrewarmDepth.coerceIn(0, 3))
                .put("resourcePrewarmDelaySeconds", settings.resourcePrewarmDelaySeconds.coerceIn(0, 60))
                .put("warmupFirstFrameEnabled", settings.warmupFirstFrameEnabled)
                .put("seamlessQueueEnabled", settings.seamlessQueueEnabled)
                .put("queueLeadSeconds", settings.queueLeadSeconds.coerceIn(0, 120))
                .put("activeNetworkIsWifi", settings.activeNetworkIsWifi)
                .put("wifiProfile", settings.wifiProfile.normalized().toJsonObject())
                .put("mobileProfile", settings.mobileProfile.normalized().toJsonObject()))
            .toString()
    }

    private fun decode(raw: String): DecodedLibraryV2 {
        require(raw.toByteArray(Charsets.UTF_8).size <= MAX_BACKUP_BYTES) { "Library file exceeds 8 MiB." }
        val root = JSONObject(raw)
        val schema = root.optInt("schema_version", 0)
        require(schema in 1..CURRENT_SCHEMA_VERSION) { "Unsupported library schema." }
        val array = root.optJSONArray("records") ?: JSONArray()
        require(array.length() <= MAX_RECORDS) { "Library contains too many records." }
        val result = LinkedHashMap<String, LibraryRecord>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val id = item.optString("workId").trim().takeIf { it.isNotBlank() } ?: continue
            if (id.length > 512) continue
            val watched = linkedSetOf<Int>()
            val watchedArray = item.optJSONArray("watchedEpisodeIndices") ?: JSONArray()
            for (at in 0 until minOf(watchedArray.length(), 2000)) {
                val value = watchedArray.optInt(at, -1)
                if (value in 0..100_000) watched += value
            }
            result[id] = sanitizeRecord(
                LibraryRecord(
                    workId = id,
                    title = item.optString("title").take(512),
                    lastEpisodeId = item.optString("lastEpisodeId").take(256),
                    lastEpisodeNumber = item.optInt("lastEpisodeNumber", 0).coerceIn(0, 100_000),
                    positionMs = item.optLong("positionMs", 0L).coerceAtLeast(0L),
                    isFavorite = item.optBoolean("isFavorite", false),
                    updatedAtMs = item.optLong("updatedAtMs", 0L).coerceAtLeast(0L),
                    isFollowing = item.optBoolean("isFollowing", false),
                    watchedEpisodeIndices = watched,
                    episodeCount = item.optInt("episodeCount", 0).coerceIn(0, 100_000),
                    coverUrl = item.optString("coverUrl").take(2048),
                )
            )
        }
        val history = readStringList(root.optJSONArray("searchHistory"), MAX_SEARCH_HISTORY, 128)
        val ignored = readStringList(root.optJSONArray("notInterestedWorkIds"), MAX_NOT_INTERESTED, 512).toSet()
        val settingsJson = root.optJSONObject("playbackSettings")
        val speed = settingsJson?.optDouble("speed", 1.0)?.toFloat()?.takeIf { it.isFinite() } ?: 1f
        val baseSettings = LibraryPlaybackSettingsV2(
            speed = speed.coerceIn(0.5f, 5.0f),
            autoplay = settingsJson?.optBoolean("autoplay", true) ?: true,
            danmakuEnabled = settingsJson?.optBoolean("danmakuEnabled", true) ?: true,
            suppressControlsOnAutoNext = settingsJson?.optBoolean("suppressControlsOnAutoNext", true) ?: true,
            preferredVariantLabel = settingsJson?.optString("preferredVariantLabel", "").orEmpty().trim().take(120),
            coreRangeCacheLimitMiB = settingsJson?.optInt("coreRangeCacheLimitMiB", 4) ?: 4,
            coreNativeTotalCacheMiB = settingsJson?.optInt("coreNativeTotalCacheMiB", 256) ?: 256,
            coreProxyMaxActiveStreams = settingsJson?.optInt("coreProxyMaxActiveStreams", 16) ?: 16,
            prewarmEnabled = settingsJson?.optBoolean("prewarmEnabled", true) ?: true,
            resourcePrewarmDepth = settingsJson?.optInt("resourcePrewarmDepth", 1) ?: 1,
            resourcePrewarmDelaySeconds = settingsJson?.optInt("resourcePrewarmDelaySeconds", 0) ?: 0,
            warmupFirstFrameEnabled = settingsJson?.optBoolean("warmupFirstFrameEnabled", true) ?: true,
            seamlessQueueEnabled = settingsJson?.optBoolean("seamlessQueueEnabled", true) ?: true,
            queueLeadSeconds = settingsJson?.optInt("queueLeadSeconds", 15) ?: 15,
            activeNetworkIsWifi = settingsJson?.optBoolean("activeNetworkIsWifi", false) ?: false,
        ).normalized()
        val legacyProfile = baseSettings.activeProfile()
        val wifiProfile = settingsJson?.optJSONObject("wifiProfile")?.toPlaybackLabProfile(legacyProfile) ?: legacyProfile
        val mobileProfile = settingsJson?.optJSONObject("mobileProfile")?.toPlaybackLabProfile(legacyProfile) ?: legacyProfile
        return DecodedLibraryV2(
            records = result,
            searchHistory = history,
            notInterestedWorkIds = ignored,
            settings = baseSettings.copy(wifiProfile = wifiProfile, mobileProfile = mobileProfile)
                .withStoredActiveProfile(),
            schemaVersion = schema,
        )
    }

    private fun readStringList(array: JSONArray?, limit: Int, maxLength: Int): List<String> {
        if (array == null) return emptyList()
        val output = LinkedHashSet<String>()
        for (index in 0 until minOf(array.length(), limit * 2)) {
            val value = array.optString(index).trim()
            if (value.isNotBlank() && value.length <= maxLength && value.none { Character.isISOControl(it) }) output += value
            if (output.size >= limit) break
        }
        return output.toList()
    }

    companion object {
        const val CURRENT_SCHEMA_VERSION = 2
        const val MAX_RECORDS = 5_000
        const val MAX_SEARCH_HISTORY = 30
        const val MAX_NOT_INTERESTED = 2_000
        const val MAX_BACKUP_BYTES = 8 * 1024 * 1024
    }
}
