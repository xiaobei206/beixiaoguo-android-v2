package com.beixiaoguo.ffi.v2

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URI

/**
 * Thin asynchronous Kotlin gateway over the actual Core V2 binding.
 * Native operations are synchronous at the binding boundary, so calls run off
 * the main thread. Raw Core JSON is preserved rather than guessed into DTOs.
 */
class CoreV2Gateway(
    private val clients: CoreV2ClientProvider,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    suspend fun searchCatalog(query: String, cursor: String = "", pageSize: Int = 20): String =
        runOnIo { clients.getClient().searchCatalog(query, cursor, pageSize) }

    suspend fun searchCatalogWithOptions(optionsJson: String): String =
        runOnIo { clients.getClient().searchCatalogWithOptions(optionsJson) }

    suspend fun getSeriesDetail(seriesId: String): String {
        require(seriesId.isNotBlank()) { "seriesId must not be blank." }
        return runOnIo { clients.getClient().getSeriesDetail(seriesId) }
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
        pageSize: Int = 200,
        durationMs: Long = 0L,
    ): String = runOnIo {
        clients.getClient().listDanmaku(
            seriesId,
            episodeId,
            cursor,
            startMs.coerceAtLeast(0L),
            pageSize.coerceIn(1, 1000),
            durationMs.coerceAtLeast(0L),
        )
    }

    /**
     * Register one HTTPS upstream URL in Core's concurrent proxy.
     * A capability-bearing path URL remains in memory only and is never logged
     * or persisted. Media3 uses this path because the capability header stays native.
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

    /** Unregistering a stream cancels its native upstream work without stopping other streams. */
    suspend fun unregisterMediaProxyStream(streamId: String): String {
        require(streamId.isNotBlank()) { "streamId must not be blank." }
        return runOnIo { clients.getClient().unregisterMediaProxyStream(streamId) }
    }

    /** Opt-in diagnostics only; do not poll from the 250 ms position loop. */
    suspend fun mediaProxyStatusJson(): String =
        runOnIo { clients.getClient().mediaProxyStatus() }

    suspend fun resetNetworkPool() {
        runOnIo { clients.getClient().resetNetworkPool() }
    }

    /**
     * Core's exposed method cancels playback-resolution work on this client,
     * not one arbitrary request. Do not use it as feed-page per-request cancel.
     */
    suspend fun cancelPlaybackResolution() {
        runOnIo { clients.getClient().cancelPlayback() }
    }

    suspend fun setOperationTimeoutMillis(milliseconds: Long) {
        require(milliseconds in 500L..300_000L) { "timeout must be between 500 and 300000 ms." }
        runOnIo { clients.getClient().setOperationTimeoutMillis(milliseconds) }
    }

    private suspend fun <T> runOnIo(block: () -> T): T = withContext(ioDispatcher) { block() }

    private fun validateUpstreamUrl(raw: String) {
        val uri = runCatching { URI(raw) }.getOrElse {
            throw IllegalArgumentException("Media proxy requires a valid HTTPS URL.")
        }
        require(
            uri.scheme.equals("https", ignoreCase = true) &&
                !uri.host.isNullOrBlank() &&
                uri.userInfo == null &&
                uri.rawFragment == null,
        ) {
            "Media proxy accepts HTTPS URLs without user-info or fragments."
        }
    }
}

/** No upstream URL, request headers or capability tokens are kept in this model. */
data class ProxyStreamRegistration(
    val streamId: String,
    val playbackUrl: String,
    val usesPathToken: Boolean,
    val reused: Boolean,
    val activeStreams: Int,
) {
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
                streamId = streamId,
                playbackUrl = pathTokenUrl ?: plainUrl,
                usesPathToken = pathTokenUrl != null,
                reused = json.optBoolean("reused", false),
                activeStreams = json.optInt("active_streams", 0).coerceAtLeast(0),
            )
        }
    }
}
