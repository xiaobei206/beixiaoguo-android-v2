package com.beixiaoguo.domain.v2

data class WorkCardV2(
    val id: String,
    val title: String,
    val description: String = "",
    val coverUrl: String = "",
    val episodeCount: Int = 0,
    val sourceId: String = "beixiaoguo-core",
    val online: String = "",
    val publishAt: String = "",
    val heat: String = "",
    val note: String = "",
) {
    val hardKey: String get() = "$sourceId:$id"
}

data class RankedWorkV2(
    val card: WorkCardV2,
    val rank: Int,
    val score: String = "",
)

data class HotBoardV2(
    val name: String,
    val items: List<RankedWorkV2>,
)

data class RankBoardOptionV2(val id: String, val label: String, val selected: Boolean = false)
data class RankContentGroupV2(val id: String, val label: String, val selected: Boolean = false, val boards: List<RankBoardOptionV2> = emptyList())

data class EpisodeV2(
    val id: String,
    val title: String,
    val index: Int,
    val durationMs: Long = 0L,
    val playable: Boolean = true,
)

data class WorkDetailV2(
    val card: WorkCardV2,
    val episodes: List<EpisodeV2>,
    val synopsis: String = "",
)

data class CatalogPageV2(
    val items: List<WorkCardV2>,
    val cursor: String = "",
    val hasMore: Boolean = false,
    /** Dates advertised by the release-calendar endpoint, normalized to yyyyMMdd. */
    val dates: List<String> = emptyList(),
)

/**
 * A search-box suggestion keeps the visible title separate from the keyword
 * submitted by the service. Numeric keywords may directly identify a series.
 */
data class SearchSuggestionV2(
    val text: String,
    val keyword: String,
    val kind: Int = 0,
) {
    val directSeriesId: String?
        get() = keyword.takeIf {
            it != text && it.length in 4..25 && it.all { character -> character in '0'..'9' }
        }
}

/** Adds a precise suggestion target when the normal search endpoint omitted that work. */
fun CatalogPageV2.withExactSuggestionFallback(
    query: String,
    suggestion: SearchSuggestionV2?,
): CatalogPageV2 {
    val normalized = query.trim()
    if (normalized.isBlank() || suggestion == null ||
        !suggestion.text.equals(normalized, ignoreCase = true)
    ) return this
    val seriesId = suggestion.directSeriesId ?: return this
    if (items.any { it.id == seriesId }) return this
    return copy(items = items + WorkCardV2(
        id = seriesId,
        title = suggestion.text,
        sourceId = "beixiaoguo-core",
    ))
}

data class SeriesSeasonV2(
    val seriesId: String,
    val title: String,
    val index: Int,
    val coverUrl: String = "",
    val episodeCount: Int = 0,
    val status: Int = 0,
)

/** Non-secret metadata only. The Core-owned URL and any CENC material are never copied into this model. */
data class PlaybackVariantV2(
    val definition: String,
    val quality: String,
    val codec: String,
    val width: Int,
    val height: Int,
    val bitrate: Long,
    val isProtected: Boolean,
    val isHls: Boolean,
    val isDash: Boolean,
) {
    /** Compact resolution label for top-level menus; detailed codec/bitrate stays in label. */
    val shortLabel: String
        get() {
            val raw = definition.ifBlank { quality }.trim()
            val dimension = Regex("""(\d{3,4})""").find(raw)?.groupValues?.get(1)?.toIntOrNull()
                ?: minOf(width, height).takeIf { it > 0 }
                ?: maxOf(width, height).takeIf { it > 0 }
            return dimension?.let { "${it}P" }
                ?: raw.takeIf { it.isNotBlank() }?.uppercase(java.util.Locale.ROOT)
                ?: "自动"
        }

    val label: String
        get() {
            val qualityLabel = definition.ifBlank { quality }.ifBlank {
                val maximumDimension = maxOf(width, height)
                if (maximumDimension > 0) "${maximumDimension}p" else "自动"
            }
            val codecLabel = when (codec.lowercase()) {
                "h264", "avc", "avc1" -> "AVC"
                "h265", "hevc", "hev1", "hvc1" -> "HEVC"
                "av1" -> "AV1"
                "vp9" -> "VP9"
                else -> codec.uppercase().takeIf { it.isNotBlank() }
            }
            val resolution = if (width > 0 && height > 0) "${width}×${height}" else ""
            val rate = if (bitrate > 0L) " %.1f Mbps".format(java.util.Locale.ROOT, bitrate / 1_000_000.0) else ""
            return listOf(qualityLabel, codecLabel, resolution).filter { !it.isNullOrBlank() }.joinToString(" · ") + rate
        }
}

/** Transient selected media variant. URL is memory-only and always redacted from toString(). */
class PlaybackSourceV2 internal constructor(
    val episodeId: String,
    val upstreamUrl: String,
    val isProtected: Boolean,
    val definition: String,
    val codec: String,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val variants: List<PlaybackVariantV2>,
) {
    override fun toString(): String =
        "PlaybackSourceV2(episodeId=$episodeId, upstreamUrl=[REDACTED], protected=$isProtected, definition=$definition, codec=$codec, size=" +
            width + "x" + height + ", durationMs=$durationMs, variants=${variants.size})"
}
