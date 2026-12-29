package com.beixiaoguo.player.v2

import org.json.JSONArray
import org.json.JSONObject

/**
 * Removes URL/token/header-like values from Core media-proxy status before it is exported in diagnostics.
 * This intentionally keeps numeric counters and non-sensitive state useful for troubleshooting.
 */
object DiagnosticsSanitizerV2 {
    private val sensitiveKeyMarkers = listOf(
        "url", "uri", "token", "cookie", "secret", "password", "passwd",
        "authorization", "header", "key", "sign", "sig", "capability",
        "session", "passport", "auth", "raw", "body", "payload",
    )

    fun sanitizeJsonObject(raw: String): JSONObject {
        val parsed = runCatching { JSONObject(raw) }.getOrNull()
            ?: return JSONObject().put("status", if (raw.isBlank()) "unavailable" else "unparsed")
        return sanitizeObject(parsed, depth = 0)
    }

    private fun sanitizeObject(source: JSONObject, depth: Int): JSONObject {
        val output = JSONObject()
        if (depth > MAX_DEPTH) return output.put("truncated", true)
        val keys = source.keys()
        var count = 0
        while (keys.hasNext() && count < MAX_OBJECT_KEYS) {
            val key = keys.next()
            val value = source.opt(key)
            val safeTelemetryScalar = key.lowercase() in safeTelemetryKeys &&
                (value is Boolean || value is Number)
            if (!safeTelemetryScalar && sensitiveKeyMarkers.any { key.contains(it, ignoreCase = true) }) {
                output.put(key, REDACTED)
            } else {
                output.put(key, sanitizeValue(value, depth + 1))
            }
            count++
        }
        if (keys.hasNext()) output.put("truncated", true)
        return output
    }

    private fun sanitizeValue(value: Any?, depth: Int): Any? = when (value) {
        null, JSONObject.NULL -> JSONObject.NULL
        is JSONObject -> sanitizeObject(value, depth)
        is JSONArray -> {
            if (depth > MAX_DEPTH) {
                JSONArray().put(JSONObject().put("truncated", true))
            } else {
                JSONArray().apply {
                    for (index in 0 until minOf(value.length(), MAX_ARRAY_ITEMS)) {
                        put(sanitizeValue(value.opt(index), depth + 1))
                    }
                    if (value.length() > MAX_ARRAY_ITEMS) put(JSONObject().put("truncated", true))
                }
            }
        }
        is String -> {
            val trimmed = value.trim()
            if (trimmed.contains("://", ignoreCase = true) ||
                trimmed.contains("Bearer ", ignoreCase = true) ||
                trimmed.contains("token=", ignoreCase = true) ||
                trimmed.contains("signature=", ignoreCase = true)
            ) REDACTED else trimmed.take(MAX_STRING_LENGTH)
        }
        else -> value
    }

    private val safeTelemetryKeys = setOf("cenc_key_registered", "cenc_index_ready")

    private const val REDACTED = "[REDACTED]"
    private const val MAX_DEPTH = 5
    private const val MAX_OBJECT_KEYS = 64
    private const val MAX_ARRAY_ITEMS = 32
    private const val MAX_STRING_LENGTH = 160
}
