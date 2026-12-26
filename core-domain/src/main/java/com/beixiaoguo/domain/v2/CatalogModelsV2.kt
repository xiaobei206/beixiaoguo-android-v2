package com.beixiaoguo.domain.v2

data class WorkCardV2(
    val id: String,
    val title: String,
    val description: String = "",
    val coverUrl: String = "",
    val episodeCount: Int = 0,
    val sourceId: String = "beixiaoguo-core",
) {
    val hardKey: String get() = "$sourceId:$id"
}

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
)

data class SeriesSeasonV2(
    val seriesId: String,
    val title: String,
    val index: Int,
    val coverUrl: String = "",
    val episodeCount: Int = 0,
    val status: Int = 0,
)

/** Transient selected media variant. The upstream URL is always redacted from toString(). */
class PlaybackSourceV2 internal constructor(
    val episodeId: String,
    val upstreamUrl: String,
    val isProtected: Boolean,
    val definition: String,
    val codec: String,
    val width: Int,
    val height: Int,
    val durationMs: Long,
) {
    override fun toString(): String =
        "PlaybackSourceV2(episodeId=$episodeId, upstreamUrl=[REDACTED], protected=$isProtected, definition=$definition, codec=$codec, size=" +
            width + "x" + height + ", durationMs=$durationMs)"
}
