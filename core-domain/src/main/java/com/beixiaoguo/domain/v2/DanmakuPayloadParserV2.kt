package com.beixiaoguo.domain.v2

import org.json.JSONArray
import org.json.JSONObject
import java.util.Collections
import java.util.IdentityHashMap
import kotlin.math.roundToLong

/** Converts Core danmaku JSON to a small, bounded UI model without retaining the raw payload. */
data class DanmakuMessageV2(
    val id: String,
    val text: String,
    val timeMs: Long,
    val colorArgb: Int = 0xFFFFFFFF.toInt(),
)

object DanmakuPayloadParserV2 {
    private val textKeys = listOf("text", "content", "message", "danmaku", "body", "comment")
    private val timeMsKeys = listOf("time_ms", "timeMs", "start_ms", "startMs", "position_ms", "positionMs", "offset_ms")
    private val timeSecondsKeys = listOf("time_seconds", "timeSeconds", "start_time", "startTime", "time", "timestamp")
    private val arrayKeys = listOf("items", "list", "data", "messages", "danmaku", "comments", "results", "records")

    fun parse(raw: String, maximum: Int = 500): List<DanmakuMessageV2> {
        val root = runCatching { JSONObject(raw) }.getOrNull()
            ?: runCatching { JSONArray(raw) }?.getOrNull()?.let { JSONObject().put("items", it) }
            ?: return emptyList()
        val cap = maximum.coerceIn(1, 2000)
        val visited = Collections.newSetFromMap(IdentityHashMap<Any, Boolean>())
        val candidates = ArrayList<JSONObject>()
        fun visit(value: Any?, depth: Int) {
            if (depth > 8 || candidates.size >= cap * 4) return
            when (value) {
                is JSONObject -> {
                    if (!visited.add(value)) return
                    if (textKeys.any { !value.optString(it).isNullOrBlank() }) candidates.add(value)
                    val iterator = value.keys()
                    while (iterator.hasNext()) visit(value.opt(iterator.next()), depth + 1)
                }
                is JSONArray -> {
                    if (!visited.add(value)) return
                    for (i in 0 until minOf(value.length(), cap * 4)) visit(value.opt(i), depth + 1)
                }
            }
        }
        visit(root, 0)
        return candidates.mapIndexedNotNull { index, item ->
            val text = textKeys.asSequence()
                .map { key -> item.opt(key) }
                .firstOrNull { it is String && it.isNotBlank() }
                ?.toString()?.trim()?.take(240) ?: return@mapIndexedNotNull null
            val timeMs = firstDouble(item, timeMsKeys)?.roundToLong()?.coerceAtLeast(0L)
                ?: firstDouble(item, timeSecondsKeys)?.let { seconds ->
                    if (seconds > 10_000_000.0) seconds.roundToLong() else (seconds * 1000.0).roundToLong()
                }?.coerceAtLeast(0L)
                ?: return@mapIndexedNotNull null
            val color = parseColorArgb(item, listOf("color_argb", "colorArgb", "color", "color_value"))
                ?: 0xFFFFFFFF.toInt()
            val id = item.optString("id").takeIf { it.isNotBlank() }
                ?: item.optString("danmaku_id").takeIf { it.isNotBlank() }
                ?: "d" + index + "-" + timeMs
            DanmakuMessageV2(id.take(96), text, timeMs, color)
        }.distinctBy { it.id }.sortedBy { it.timeMs }.take(cap)
    }

    private fun firstDouble(item: JSONObject, keys: List<String>): Double? {
        for (key in keys) {
            when (val value = item.opt(key)) {
                is Number -> value.toDouble().takeIf { it.isFinite() }?.let { return it }
                is String -> value.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { return it }
            }
        }
        return null
    }

    private fun parseColorArgb(item: JSONObject, keys: List<String>): Int? {
        for (key in keys) {
            val value = item.opt(key)
            val raw = when (value) {
                is Number -> value.toLong()
                is String -> {
                    val trimmed = value.trim()
                    when {
                        trimmed.startsWith("#") -> trimmed.drop(1).toLongOrNull(16)
                        trimmed.startsWith("0x", ignoreCase = true) -> trimmed.drop(2).toLongOrNull(16)
                        else -> trimmed.toLongOrNull()
                    }
                }
                else -> null
            } ?: continue
            if (raw <= 0L) continue
            return if (raw <= 0x00FFFFFFL) (0xFF000000L or raw).toInt() else raw.toInt()
        }
        return null
    }
}
