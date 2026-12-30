package com.beixiaoguo.mobile.v2

import android.content.Context
import android.content.SharedPreferences
import com.beixiaoguo.domain.v2.EpisodeV2
import com.beixiaoguo.domain.v2.WorkCardV2
import com.beixiaoguo.domain.v2.WorkDetailV2
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

internal data class HomeFeedStarterV2(
    val variantLabel: String,
    val file: File,
    val lengthBytes: Long,
)

internal data class HomeFeedSnapshotV2(
    val cards: List<WorkCardV2>,
    val details: Map<String, WorkDetailV2>,
)

internal object HomeFeedSnapshotPolicyV2 {
    fun prioritize(
        cards: List<WorkCardV2>,
        currentIndex: Int,
        unviewedKeys: Set<String>,
        maxCount: Int = 24,
    ): List<WorkCardV2> {
        val unique = cards.distinctBy { it.hardKey }
        val limit = maxCount.coerceIn(0, 24)
        if (unique.isEmpty() || limit == 0) return emptyList()
        val current = unique.getOrNull(currentIndex.coerceIn(0, unique.lastIndex))
        val after = unique.drop((currentIndex + 1).coerceAtMost(unique.size))
        val nextUnviewed = after.filter { it.hardKey in unviewedKeys }.take(2)
        val excluded = (listOfNotNull(current) + nextUnviewed).mapTo(HashSet()) { it.hardKey }
        val fallback = (after + unique.take(currentIndex.coerceAtLeast(0)).asReversed())
            .filterNot { it.hardKey in excluded }
        return (listOfNotNull(current) + nextUnviewed + fallback).distinctBy { it.hardKey }.take(limit)
    }
}

/**
 * Metadata-only home-feed snapshots plus optional clear-media starter fragments.
 *
 * Playback addresses, Core capability URLs, authentication headers, CENC keys and
 * protected media bytes are never serialized. Starter files are produced only by
 * exporting bytes already resident in the RAM cache, and callers must reject protected
 * streams before exporting them.
 */
internal class HomeFeedSnapshotCacheV2(context: Context) {
    private val appContext = context.applicationContext
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences("beixiaoguo-home-feed-v2", Context.MODE_PRIVATE)
    private val starterDirectory = File(appContext.cacheDir, "beixiaoguo-home-cold-start-starters-v2")

    @Synchronized
    fun restoreSnapshot(channel: String, mode: String): HomeFeedSnapshotV2 {
        if (mode == "off") return HomeFeedSnapshotV2(emptyList(), emptyMap())
        val raw = prefs.getString(cardsKey(channel), null) ?: return HomeFeedSnapshotV2(emptyList(), emptyMap())
        val cards = runCatching {
            val rows = JSONArray(raw)
            buildList {
                for (index in 0 until minOf(rows.length(), 24)) {
                    val row = rows.optJSONObject(index) ?: continue
                    val id = row.optString("id").trim().take(256)
                    val title = row.optString("title").trim().take(300)
                    if (id.isBlank() || title.isBlank()) continue
                    add(
                        WorkCardV2(
                            id = id,
                            title = title,
                            description = row.optString("description").take(2_000),
                            coverUrl = row.optString("coverUrl").take(2_048),
                            episodeCount = row.optInt("episodeCount").coerceIn(0, 100_000),
                            sourceId = row.optString("sourceId").ifBlank { "beixiaoguo-core" }.take(128),
                            online = row.optString("online").take(80),
                            publishAt = row.optString("publishAt").take(80),
                            heat = row.optString("heat").take(80),
                            note = row.optString("note").take(500),
                        )
                    )
                }
            }.distinctBy { it.hardKey }
        }.getOrDefault(emptyList())
        if (cards.isEmpty()) return HomeFeedSnapshotV2(emptyList(), emptyMap())

        val hintRoot = runCatching { JSONObject(prefs.getString(hintsKey(channel), "{}").orEmpty()) }
            .getOrDefault(JSONObject())
        val details = LinkedHashMap<String, WorkDetailV2>()
        cards.take(3).forEach { card ->
            val rows = hintRoot.optJSONArray(card.hardKey) ?: return@forEach
            val episodes = buildList {
                for (index in 0 until rows.length()) {
                    val row = rows.optJSONObject(index) ?: continue
                    val id = row.optString("episodeId").trim().take(256)
                    if (id.isBlank()) continue
                    add(
                        EpisodeV2(
                            id = id,
                            title = row.optString("episodeTitle").ifBlank { "第${index + 1}集" }.take(160),
                            index = row.optInt("episodeIndex", index).coerceAtLeast(0),
                            durationMs = row.optLong("durationMs").coerceAtLeast(0L),
                            playable = true,
                        ),
                    )
                }
            }
            if (episodes.isNotEmpty()) {
                details[card.hardKey] = WorkDetailV2(card = card, episodes = episodes, synopsis = card.description)
            }
        }
        return HomeFeedSnapshotV2(cards, details)
    }

    @Synchronized
    fun persistSnapshot(
        channel: String,
        cards: List<WorkCardV2>,
        currentIndex: Int,
        mode: String,
        maxCards: Int,
        details: Map<String, WorkDetailV2> = emptyMap(),
        unviewedKeys: Set<String> = emptySet(),
        resumeEpisodeIndices: Map<String, Int> = emptyMap(),
    ) {
        val cardKey = cardsKey(channel)
        val hintKey = hintsKey(channel)
        if (mode == "off" || maxCards <= 0) {
            prefs.edit().remove(cardKey).remove(hintKey).apply()
            return
        }
        val selected = HomeFeedSnapshotPolicyV2.prioritize(cards, currentIndex, unviewedKeys, maxCards)
        val rows = JSONArray()
        selected.forEach { card ->
            rows.put(
                JSONObject()
                    .put("id", card.id.take(256))
                    .put("title", card.title.take(300))
                    .put("description", card.description.take(2_000))
                    .put("coverUrl", card.coverUrl.take(2_048))
                    .put("episodeCount", card.episodeCount.coerceIn(0, 100_000))
                    .put("sourceId", card.sourceId.take(128))
                    .put("online", card.online.take(80))
                    .put("publishAt", card.publishAt.take(80))
                    .put("heat", card.heat.take(80))
                    .put("note", card.note.take(500)),
            )
        }
        val hintRoot = JSONObject()
        selected.take(3).forEach { card ->
            val detail = details[card.hardKey]?.takeIf { it.episodes.isNotEmpty() } ?: return@forEach
            val episode = detail.episodes.firstOrNull { it.index == resumeEpisodeIndices[card.hardKey] }
                ?: detail.episodes.firstOrNull()
                ?: return@forEach
            if (episode.id.isBlank()) return@forEach
            hintRoot.put(
                card.hardKey,
                JSONArray().put(
                    JSONObject()
                        .put("episodeId", episode.id.take(256))
                        .put("episodeIndex", episode.index.coerceAtLeast(0))
                        .put("episodeTitle", episode.title.take(160))
                        .put("durationMs", episode.durationMs.coerceAtLeast(0L)),
                ),
            )
        }
        prefs.edit()
            .putString(cardKey, rows.toString())
            .putString(hintKey, hintRoot.toString())
            .apply()
    }

    @Synchronized
    fun saveClearStarter(
        workId: String,
        episodeId: String,
        episodeIndex: Int,
        variantLabel: String,
        sourceFile: File,
        maxTotalBytes: Long,
    ): Boolean {
        if (workId.isBlank() || episodeId.isBlank() || variantLabel.isBlank() ||
            !sourceFile.isFile || sourceFile.length() <= 0L || maxTotalBytes <= 0L
        ) {
            sourceFile.delete()
            return false
        }
        val count = sourceFile.length()
        val sha = sha256File(sourceFile) ?: run {
            sourceFile.delete()
            return false
        }
        val identity = starterIdentity(workId, episodeId, episodeIndex)
        val fileName = sha256("$identity|$variantLabel|$sha") + ".bin"
        if (!fileName.matches(Regex("[0-9a-f]{64}\\.bin"))) {
            sourceFile.delete()
            return false
        }
        starterDirectory.mkdirs()
        val target = File(starterDirectory, fileName)
        if (target.exists()) {
            sourceFile.delete()
        } else if (!sourceFile.renameTo(target)) {
            runCatching { sourceFile.copyTo(target, overwrite = true) }.onFailure {
                sourceFile.delete()
                target.delete()
            }
            sourceFile.delete()
        }
        if (!target.isFile || target.length() != count || sha256File(target) != sha) {
            target.delete()
            return false
        }

        val existingRows = readStarterRows()
        existingRows.filter {
            it.optString("identity") == identity && it.optString("fileName") != fileName
        }.forEach { stale ->
            safeStarterFile(stale.optString("fileName"))?.delete()
        }
        val rows = existingRows.filterNot { it.optString("identity") == identity }.toMutableList()
        rows.add(
            JSONObject()
                .put("identity", identity)
                .put("variantLabel", variantLabel.take(160))
                .put("fileName", fileName)
                .put("lengthBytes", count)
                .put("sha256", sha)
                .put("createdAtMs", System.currentTimeMillis()),
        )
        var total = rows.sumOf { it.optLong("lengthBytes").coerceAtLeast(0L) }
        while (total > maxTotalBytes && rows.isNotEmpty()) {
            val oldestIndex = rows.indices.minByOrNull { rows[it].optLong("createdAtMs", 0L) } ?: break
            val removed = rows.removeAt(oldestIndex)
            total = (total - removed.optLong("lengthBytes").coerceAtLeast(0L)).coerceAtLeast(0L)
            safeStarterFile(removed.optString("fileName"))?.delete()
        }
        prefs.edit().putString(STARTERS_KEY, JSONArray(rows).toString()).apply()
        return true
    }

    @Synchronized
    fun findClearStarter(
        workId: String,
        episodeId: String,
        episodeIndex: Int,
        variantLabel: String,
        maxBytes: Long,
    ): HomeFeedStarterV2? {
        if (workId.isBlank() || episodeId.isBlank() || variantLabel.isBlank() || maxBytes <= 0L) return null
        val identity = starterIdentity(workId, episodeId, episodeIndex)
        val row = readStarterRows().firstOrNull {
            it.optString("identity") == identity && it.optString("variantLabel") == variantLabel
        } ?: return null
        val file = safeStarterFile(row.optString("fileName")) ?: return null
        val expectedBytes = row.optLong("lengthBytes", -1L)
        if (!file.isFile || expectedBytes <= 0L || expectedBytes > maxBytes || file.length() != expectedBytes) {
            file.delete()
            return null
        }
        if (sha256File(file) != row.optString("sha256")) {
            file.delete()
            return null
        }
        return HomeFeedStarterV2(variantLabel, file, expectedBytes)
    }

    @Synchronized
    fun clear() {
        prefs.edit().clear().apply()
        if (starterDirectory.exists()) {
            starterDirectory.walkBottomUp().forEach { file -> runCatching { file.delete() } }
        }
    }

    private fun readStarterRows(): MutableList<JSONObject> {
        val raw = prefs.getString(STARTERS_KEY, "[]").orEmpty()
        return runCatching {
            val array = JSONArray(raw)
            MutableList(array.length()) { index -> array.optJSONObject(index) ?: JSONObject() }
                .filter { it.optString("identity").isNotBlank() && it.optString("fileName").matches(Regex("[0-9a-f]{64}\\.bin")) }
                .toMutableList()
        }.getOrDefault(mutableListOf())
    }

    private fun safeStarterFile(fileName: String): File? {
        if (!fileName.matches(Regex("[0-9a-f]{64}\\.bin"))) return null
        val canonicalRoot = starterDirectory.canonicalFile
        val file = File(starterDirectory, fileName).canonicalFile
        return file.takeIf { it.parentFile == canonicalRoot }
    }

    private fun cardsKey(channel: String): String = "cards:" + sha256(channel.trim().take(80))
    private fun hintsKey(channel: String): String = "episodes:" + sha256(channel.trim().take(80))
    private fun starterIdentity(workId: String, episodeId: String, episodeIndex: Int): String =
        sha256(workId.take(256) + "|" + episodeId.take(256) + "|" + episodeIndex.coerceAtLeast(0))

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun sha256File(file: File): String? = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count <= 0) break
                digest.update(buffer, 0, count)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }.getOrNull()

    companion object {
        private const val STARTERS_KEY = "clear_starters_v2"
    }
}
