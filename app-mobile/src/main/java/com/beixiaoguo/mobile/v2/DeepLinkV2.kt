package com.beixiaoguo.mobile.v2

import android.net.Uri
import com.beixiaoguo.mobile.v2.ui.AppTab
import java.net.URI
import java.net.URLDecoder
import java.util.Locale

/**
 * Validated beixiaoguo:// deep links.
 * Pure JVM URI parsing so local JUnit tests run without Android framework stubs.
 * Accepts only non-secret IDs, positive 1-based episode numbers, search terms, or tab names.
 */
sealed interface DeepLinkV2 {
    data class OpenTab(val tab: AppTab) : DeepLinkV2
    data class OpenSeries(val seriesId: String) : DeepLinkV2
    data class PlaySeries(val seriesId: String, val episodeNumber: Int? = null) : DeepLinkV2
    data class Search(val query: String) : DeepLinkV2

    companion object {
        const val SCHEME = "beixiaoguo"

        fun parse(uri: Uri?): DeepLinkV2? = parse(uri?.toString())

        fun parse(rawUrl: String?): DeepLinkV2? {
            val cleaned = rawUrl?.trim()?.takeIf { it.isNotEmpty() && it.length <= 2048 } ?: return null
            val parsed = runCatching { URI(cleaned) }.getOrNull() ?: return null
            if (!parsed.scheme.equals(SCHEME, ignoreCase = true)) return null
            if (parsed.userInfo != null) return null
            val host = parsed.host?.trim()?.lowercase(Locale.ROOT).orEmpty()
            val segments = parsed.rawPath.orEmpty()
                .split('/')
                .filter { it.isNotEmpty() }
                .map { decodeUtf8(it).trim() }
            val firstSegment = segments.firstOrNull().orEmpty()
            val queryParams = parseQuery(parsed.rawQuery.orEmpty())

            fun validId(raw: String): String? =
                raw.takeIf { it.isNotBlank() && it.length <= 256 && it.none(Character::isISOControl) }

            return when (host) {
                "feed", "discover" -> OpenTab(AppTab.FEED)
                "rank" -> OpenTab(AppTab.RANK)
                "new" -> OpenTab(AppTab.NEW)
                "mine" -> OpenTab(AppTab.MINE)
                "search" -> {
                    val q = queryParams["q"]?.trim().orEmpty()
                        .filterNot(Character::isISOControl).take(128)
                    if (q.isNotBlank()) Search(q) else OpenTab(AppTab.SEARCH)
                }
                "series" -> validId(firstSegment)?.let(::OpenSeries)
                "play" -> {
                    val id = validId(firstSegment) ?: return null
                    val rawEp = queryParams["episode"]
                    if (rawEp == null) {
                        PlaySeries(id, null)
                    } else {
                        val ep = rawEp.trim().toIntOrNull()?.takeIf { it in 1..100_000 } ?: return null
                        PlaySeries(id, ep)
                    }
                }
                else -> null
            }
        }

        private fun parseQuery(rawQuery: String): Map<String, String> {
            if (rawQuery.isEmpty()) return emptyMap()
            val out = LinkedHashMap<String, String>()
            rawQuery.split('&').forEach { pair ->
                if (pair.isEmpty()) return@forEach
                val eq = pair.indexOf('=')
                val key = decodeUtf8(if (eq >= 0) pair.substring(0, eq) else pair)
                val value = if (eq >= 0) decodeUtf8(pair.substring(eq + 1)) else ""
                if (key.isNotEmpty() && key !in out) out[key] = value
            }
            return out
        }

        private fun decodeUtf8(value: String): String =
            runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
    }
}
