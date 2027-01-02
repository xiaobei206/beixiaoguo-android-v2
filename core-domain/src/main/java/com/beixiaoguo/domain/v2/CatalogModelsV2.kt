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
    val isAlbum: Boolean = false,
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
    /** Upstream playback protocol type (e.g. 1001 for UGC short episodes). */
    val contentType: Int = 0,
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

data class CatalogAlbumSeasonV2(
    val seriesId: String,
    val title: String,
    val index: Int,
    val coverUrl: String = "",
    val episodeCount: Int = 0,
    val status: Int = 0,
)

data class CatalogAlbumV2(
    val id: String,
    val title: String,
    val description: String = "",
    val coverUrl: String = "",
    val seasonCount: Int = 0,
    val seasons: List<CatalogAlbumSeasonV2> = emptyList(),
    val isEpisodeCollection: Boolean = false,
)

/**
 * A search-box suggestion keeps the visible title separate from the keyword
 * submitted by the service. A numeric keyword may target a collection, not a series.
 */
data class SearchSuggestionV2(
    val text: String,
    val keyword: String,
    val kind: Int = 0,
) {
    val directContentId: String?
        get() = keyword.takeIf {
            it != text && it.length in 4..25 && it.all { character -> character in '0'..'9' }
        }
}

/**
 * Expands a suggestion target only after the Core album endpoint confirms it is a
 * real collection. Never manufacture a playable-series card from an untyped ID.
 */
fun CatalogPageV2.withAlbumSuggestionFallback(
    query: String,
    suggestion: SearchSuggestionV2?,
    album: CatalogAlbumV2?,
): CatalogPageV2 {
    val normalized = query.trim()
    val contentId = suggestion?.directContentId
    if (normalized.isBlank() || suggestion == null || album == null ||
        !suggestion.text.equals(normalized, ignoreCase = true) ||
        contentId == null || album.id != contentId || album.seasons.isEmpty()
    ) return this

    val seasonCards = album.seasons.mapIndexedNotNull { index, season ->
        if (season.seriesId.isBlank()) return@mapIndexedNotNull null
        val seasonIndex = season.index.takeIf { it > 0 } ?: index + 1
        val seasonTitle = season.title.ifBlank {
            if (album.seasonCount <= 1) album.title else "${album.title} 第${seasonIndex}季"
        }
        WorkCardV2(
            id = season.seriesId,
            title = seasonTitle,
            description = album.description,
            coverUrl = season.coverUrl.ifBlank { album.coverUrl },
            episodeCount = season.episodeCount,
            sourceId = "beixiaoguo-core",
            note = if (album.seasonCount > 1) "合集 · 第${seasonIndex}季" else "用户上传合集",
        )
    }
    if (seasonCards.isEmpty()) return this
    return copy(items = (items + seasonCards).distinctBy { it.hardKey })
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
