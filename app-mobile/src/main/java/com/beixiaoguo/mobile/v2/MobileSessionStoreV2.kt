package com.beixiaoguo.mobile.v2

import com.beixiaoguo.domain.v2.WorkCardV2
import com.beixiaoguo.mobile.v2.ui.AppTab
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext

enum class SessionRestorePhaseV2 {
    PENDING,
    RESTORING,
    READY,
}

/**
 * Monotonic ownership gate for cold-start restoration vs. incoming deep links.
 * Only the currently active token may transition the store to READY; a cancelled
 * restore coroutine can never unlock auto-save prematurely.
 */
class SessionRestoreGateV2(
    private val store: MobileSessionStoreV2,
) {
    private val sequence = AtomicLong(0L)

    fun beginExclusiveOperation(): Long {
        val token = sequence.incrementAndGet()
        store.restorePhase = SessionRestorePhaseV2.RESTORING
        return token
    }

    fun isCurrent(token: Long): Boolean = sequence.get() == token

    fun completeIfCurrent(token: Long): Boolean {
        if (sequence.get() != token) return false
        store.restorePhase = SessionRestorePhaseV2.READY
        return true
    }
}

data class MobileSessionPlayerV2(
    val card: WorkCardV2,
    val episodeId: String = "",
    val episodeIndex: Int,
    val positionMs: Long = 0L,
    val wasPlaying: Boolean,
    val savedAtMs: Long = System.currentTimeMillis(),
)

data class MobileSessionV2(
    val tab: AppTab = AppTab.FEED,
    val seriesStacks: Map<AppTab, List<WorkCardV2>> = emptyMap(),
    val fullscreenPlayer: MobileSessionPlayerV2? = null,
)

internal fun resolveRestoredPositionMsV2(
    sessionPositionMs: Long,
    sessionSavedAtMs: Long,
    libraryPositionMs: Long,
    libraryUpdatedAtMs: Long,
    libraryEpisodeMatches: Boolean,
): Long {
    val safeSession = sessionPositionMs.coerceAtLeast(0L)
    val safeLibrary = if (libraryEpisodeMatches) libraryPositionMs.coerceAtLeast(0L) else 0L
    return when {
        safeLibrary > 0L && safeSession > 0L ->
            if (libraryUpdatedAtMs >= sessionSavedAtMs) safeLibrary else safeSession
        safeLibrary > 0L -> safeLibrary
        else -> safeSession
    }
}

/**
 * Lightweight UI session persistence (tab, series stacks, last fullscreen drama/episode/position).
 * Never persists playback URLs, proxy tokens, CENC keys, or media bytes.
 */
class MobileSessionStoreV2(
    private val file: File,
    private val scope: CoroutineScope,
    private val debounceMs: Long = 400L,
) {
    private val writeLock = Any()
    @Volatile private var latestSession: MobileSessionV2? = null
    @Volatile private var pendingJob: Job? = null
    @Volatile var restorePhase: SessionRestorePhaseV2 = SessionRestorePhaseV2.PENDING

    fun canPersistNow(): Boolean = restorePhase == SessionRestorePhaseV2.READY

    fun load(): MobileSessionV2 = runCatching {
        if (!file.isFile) return@runCatching MobileSessionV2()
        val root = JSONObject(file.readText(Charsets.UTF_8))
        val tab = AppTab.entries.firstOrNull { it.name == root.optString("tab") } ?: AppTab.FEED
        val stacksJson = root.optJSONObject("stacks")
        val stacks = LinkedHashMap<AppTab, List<WorkCardV2>>()
        if (stacksJson != null) {
            for (t in AppTab.entries) {
                val arr = stacksJson.optJSONArray(t.name) ?: continue
                val cards = (0 until minOf(arr.length(), MAX_STACK_DEPTH)).mapNotNull {
                    arr.optJSONObject(it)?.let(::decodeCard)
                }
                if (cards.isNotEmpty()) stacks[t] = cards
            }
        }
        val player = root.optJSONObject("player")?.let { p ->
            val card = p.optJSONObject("card")?.let(::decodeCard) ?: return@let null
            val index = p.optInt("episodeIndex", -1).takeIf { it in 0..100_000 } ?: return@let null
            MobileSessionPlayerV2(
                card = card,
                episodeId = p.optString("episodeId").trim().take(256),
                episodeIndex = index,
                positionMs = p.optLong("positionMs", 0L).coerceAtLeast(0L),
                wasPlaying = p.optBoolean("wasPlaying", false),
                savedAtMs = p.optLong("savedAtMs", 0L).coerceAtLeast(0L),
            )
        }
        MobileSessionV2(tab = tab, seriesStacks = stacks, fullscreenPlayer = player)
    }.getOrDefault(MobileSessionV2())

    fun saveDebounced(session: MobileSessionV2): Boolean {
        if (!canPersistNow()) return false
        latestSession = session
        pendingJob?.cancel()
        val job = scope.launch(Dispatchers.IO) {
            if (debounceMs > 0L) delay(debounceMs)
            if (!canPersistNow()) return@launch
            val snapshot = latestSession ?: return@launch
            writeSnapshot(snapshot)
        }
        pendingJob = job
        job.invokeOnCompletion { if (pendingJob === job) pendingJob = null }
        return true
    }

    suspend fun flushNow(overrideSession: MobileSessionV2? = null): Boolean {
        if (!canPersistNow()) return false
        if (overrideSession != null) latestSession = overrideSession
        val target = latestSession ?: return false
        val currentJob = coroutineContext[Job]
        val scheduled = pendingJob
        if (scheduled != null && scheduled !== currentJob) {
            scheduled.cancel()
            pendingJob = null
        }
        return writeSnapshot(target)
    }

    private suspend fun writeSnapshot(target: MobileSessionV2): Boolean =
        withContext(Dispatchers.IO) {
            synchronized(writeLock) {
                try {
                    file.parentFile?.mkdirs()
                    val tmp = File(file.parentFile, file.name + ".tmp")
                    tmp.writeText(encode(target), Charsets.UTF_8)
                    if (!tmp.renameTo(file)) {
                        tmp.copyTo(file, overwrite = true)
                        tmp.delete()
                    }
                    true
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    false
                }
            }
        }

    private fun encode(session: MobileSessionV2): String {
        val stacks = JSONObject()
        session.seriesStacks.forEach { (tab, cards) ->
            if (cards.isNotEmpty()) {
                stacks.put(tab.name, JSONArray().apply {
                    cards.takeLast(MAX_STACK_DEPTH).forEach { put(encodeCard(it)) }
                })
            }
        }
        return JSONObject()
            .put("schema_version", 2)
            .put("tab", session.tab.name)
            .put("stacks", stacks)
            .apply {
                session.fullscreenPlayer?.let { p ->
                    put(
                        "player",
                        JSONObject()
                            .put("card", encodeCard(p.card))
                            .put("episodeId", p.episodeId.take(256))
                            .put("episodeIndex", p.episodeIndex)
                            .put("positionMs", p.positionMs.coerceAtLeast(0L))
                            .put("wasPlaying", p.wasPlaying)
                            .put("savedAtMs", p.savedAtMs.coerceAtLeast(0L)),
                    )
                }
            }
            .toString()
    }

    private fun encodeCard(card: WorkCardV2): JSONObject = JSONObject()
        .put("id", card.id.take(256))
        .put("title", card.title.take(300))
        .put("coverUrl", card.coverUrl.take(2048))
        .put("episodeCount", card.episodeCount.coerceIn(0, 100_000))
        .put("sourceId", card.sourceId.take(128))

    private fun decodeCard(json: JSONObject): WorkCardV2? {
        val id = json.optString("id").trim()
        if (id.isBlank()) return null
        return WorkCardV2(
            id = id.take(256),
            title = json.optString("title").take(300).ifBlank { id },
            coverUrl = json.optString("coverUrl").take(2048),
            episodeCount = json.optInt("episodeCount", 0).coerceIn(0, 100_000),
            sourceId = json.optString("sourceId").ifBlank { "beixiaoguo-core" }.take(128),
        )
    }

    companion object {
        private const val MAX_STACK_DEPTH = 12
    }
}
