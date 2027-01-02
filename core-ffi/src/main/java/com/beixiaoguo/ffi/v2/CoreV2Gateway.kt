package com.beixiaoguo.ffi.v2

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URI

/** Thin asynchronous gateway over the real Core V2 ABI v2 binding. */
class CoreV2Gateway(
    private val clients: CoreV2ClientProvider,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    suspend fun discoverCatalog(channel: String = "推荐", cursor: String = ""): String =
        runOnIo { clients.getClient().discoverCatalog(channel, cursor) }

    suspend fun searchCatalog(query: String, cursor: String = "", pageSize: Int = 20): String =
        runOnIo { clients.getClient().searchCatalog(query, cursor, pageSize.coerceIn(1, 50)) }

    suspend fun searchCatalogWithOptions(optionsJson: String): String =
        runOnIo { clients.getClient().searchCatalogWithOptions(optionsJson) }

    suspend fun searchSuggestions(prefix: String): String =
        runOnIo { clients.getClient().searchSuggestions(prefix) }

    suspend fun hotSearch(): String =
        runOnIo { clients.getClient().hotSearch() }

    suspend fun shortRank(content: String, board: String = "", cursor: String = ""): String {
        require(content.isNotBlank()) { "content must not be blank." }
        return runOnIo { clients.getClient().shortRank(content, board, cursor) }
    }

    suspend fun newReleases(date: String, cursor: String = ""): String =
        runOnIo { clients.getClient().newReleases(date, cursor) }

    suspend fun catalogRankGroups(): String =
        runOnIo { clients.getClient().catalogRankGroups() }

    suspend fun catalogRankRows(cellId: String, offset: Int = 0): String {
        require(cellId.isNotBlank()) { "cellId must not be blank." }
        return runOnIo { clients.getClient().catalogRankRows(cellId, offset.coerceAtLeast(0)) }
    }

    suspend fun replaceAnonymousDeviceProfile(): String =
        runOnIo { clients.replaceAnonymousDeviceProfile() }

    suspend fun getSeriesDetail(seriesId: String): String {
        require(seriesId.isNotBlank()) { "seriesId must not be blank." }
        return runOnIo { clients.getClient().getSeriesDetail(seriesId) }
    }

    suspend fun catalogAlbum(albumId: String): String {
        require(albumId.isNotBlank()) { "albumId must not be blank." }
        return runOnIo { clients.getClient().catalogAlbum(albumId) }
    }

    /** Season lookup exists in the real ABI v2 binding as SeriesSeasons(seriesID). */
    suspend fun seriesSeasons(seriesId: String): String {
        require(seriesId.isNotBlank()) { "seriesId must not be blank." }
        return runOnIo { clients.getClient().seriesSeasons(seriesId) }
    }

    suspend fun resolvePlayback(episodeId: String, optionsJson: String = "{}"): String {
        require(episodeId.isNotBlank()) { "episodeId must not be blank." }
        return runOnIo { clients.getClient().resolvePlayback(episodeId, optionsJson) }
    }

    suspend fun listDanmaku(
        seriesId: String,
        episodeId: String,
        cursor: String = "",
        startMs: Long = 0L,
        pageSize: Int = 90,
        durationMs: Long = 0L,
    ): String = runOnIo {
        // Rust Core V2 enforces MAX_PAGE_SIZE = 200 for danmaku queries.
        clients.getClient().listDanmaku(
            seriesId, episodeId, cursor, startMs.coerceAtLeast(0L),
            pageSize.coerceIn(1, 200), durationMs.coerceAtLeast(0L),
        )
    }

    /**
     * For protected MP4, resolvePlayback must run first: Rust associates CENC
     * key material with the exact selected upstream URL before this registration.
     * The capability URL returned here must remain memory-only.
     */
    suspend fun registerMediaProxyStream(
        upstreamHttpsUrl: String,
        includePathTokenUrl: Boolean = true,
    ): ProxyStreamRegistration {
        validateUpstreamUrl(upstreamHttpsUrl)
        val response = runOnIo {
            clients.getClient().registerMediaProxyStream(upstreamHttpsUrl, includePathTokenUrl)
        }
        return ProxyStreamRegistration.fromJson(response, requirePathTokenUrl = includePathTokenUrl)
    }

    suspend fun unregisterMediaProxyStream(streamId: String): String {
        require(streamId.isNotBlank()) { "streamId must not be blank." }
        return runOnIo { clients.getClient().unregisterMediaProxyStream(streamId) }
    }

    /** Diagnostic-only; don't poll from a playback position loop. */
    suspend fun mediaProxyStatusJson(): String =
        runOnIo { clients.getClient().mediaProxyStatus() }

    /** Configure the native per-stream Range cache (0..64 MiB); 0 disables it. */
    suspend fun setMediaProxyCacheLimitBytes(maxBytes: Long): String {
        val bounded = maxBytes.coerceIn(0L, 64L * 1024L * 1024L)
        return runOnIo { clients.getClient().setMediaProxyCacheLimitBytes(bounded) }
    }

    /** Apply per-stream and aggregate native Range-cache limits; the aggregate cap reaches 1 GiB. */
    suspend fun setMediaProxyCacheLimits(maxBytes: Long, maxTotalBytes: Long): String {
        val bounded = maxBytes.coerceIn(0L, 64L * 1024L * 1024L)
        val boundedTotal = maxTotalBytes.coerceIn(0L, 1024L * 1024L * 1024L)
        return runOnIo {
            clients.getClient().setMediaProxyCacheLimitBytes(bounded, boundedTotal)
        }
    }

    /** Set the resident proxy stream limit (4..64; default 16). */
    suspend fun setMediaProxyStreamLimit(maxStreams: Int): String =
        runOnIo { clients.getClient().setMediaProxyStreamLimit(maxStreams.coerceIn(4, 64)) }

    suspend fun resetNetworkPool() {
        runOnIo { clients.getClient().resetNetworkPool() }
    }

    /** Cancels playback resolution on this Core client, not one arbitrary request handle. */
    suspend fun cancelPlaybackResolution() {
        runOnIo { clients.getClient().cancelPlayback() }
    }

    suspend fun setOperationTimeoutMillis(milliseconds: Long) {
        require(milliseconds in 1_000L..300_000L) { "timeout must be between 1000 and 300000 ms." }
        runOnIo { clients.getClient().setOperationTimeoutMillis(milliseconds) }
    }

    private suspend fun <T> runOnIo(block: () -> T): T = withContext(ioDispatcher) { block() }

    private fun validateUpstreamUrl(raw: String) {
        val uri = runCatching { URI(raw) }.getOrElse {
            throw IllegalArgumentException("Media proxy requires a valid HTTPS URL.")
        }
        require(
            uri.scheme.equals("https", ignoreCase = true) &&
                !uri.host.isNullOrBlank() && uri.userInfo == null && uri.rawFragment == null
        ) { "Media proxy accepts HTTPS URLs without user-info or fragments." }
    }
}

/** The playbackUrl contains a local capability; never log or persist this object. */
class ProxyStreamRegistration internal constructor(
    val streamId: String,
    val playbackUrl: String,
    val usesPathToken: Boolean,
    val reused: Boolean,
    val activeStreams: Int,
) {
    override fun toString(): String =
        "ProxyStreamRegistration(streamId=$streamId, capabilityUrl=[REDACTED], usesPathToken=$usesPathToken, reused=$reused, activeStreams=$activeStreams)"

    companion object {
        internal fun fromJson(raw: String, requirePathTokenUrl: Boolean): ProxyStreamRegistration {
            val json = JSONObject(raw)
            val streamId = json.optString("stream_id").takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Core V2 omitted media stream id.")
            val plainUrl = json.optString("url").takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Core V2 omitted media proxy URL.")
            val pathTokenUrl = json.optString("path_token_url").takeIf { it.isNotBlank() }
            if (requirePathTokenUrl && pathTokenUrl == null) {
                throw IllegalStateException("Core V2 omitted the requested path-token media URL.")
            }
            return ProxyStreamRegistration(
                streamId, pathTokenUrl ?: plainUrl, pathTokenUrl != null,
                json.optBoolean("reused", false), json.optInt("active_streams", 0).coerceAtLeast(0),
            )
        }
    }
}
