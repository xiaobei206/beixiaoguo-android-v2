package com.beixiaoguo.player.v2

import com.beixiaoguo.domain.v2.CatalogPayloadParserV2
import com.beixiaoguo.domain.v2.PlaybackSourceV2
import com.beixiaoguo.domain.v2.PlaybackVariantV2
import com.beixiaoguo.ffi.v2.CoreV2Gateway
import com.beixiaoguo.ffi.v2.ProxyStreamRegistration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Core ABI v2 playback coordinator. ResolvePlayback registers protected-stream
 * CENC keys inside Rust before this layer registers the same selected upstream URL.
 */
class PlaybackOrchestrator(
    private val gateway: CoreV2Gateway,
    private val nowMs: () -> Long = System::currentTimeMillis,
) : PlaybackController {
    private val mutableUiState = MutableStateFlow(PlaybackUiState())
    private val mutablePosition = MutableStateFlow(PlaybackPosition())

    override val uiState = mutableUiState.asStateFlow()
    override val position = mutablePosition.asStateFlow()

    /**
     * Resolves using the requested quality first, then falls back to Core's automatic
     * best-stream selection only when strict quality filtering finds no compatible stream.
     */
    suspend fun prepareEpisodePreferred(
        episodeId: String,
        preferredQuality: String = "",
        preferredCodecs: List<String>? = null,
        updateForegroundState: Boolean = true,
        contentType: Int = 0,
    ): PreparedMediaStream {
        val normalizedQuality = preferredQuality.trim().take(80)
        return try {
            prepareEpisode(
                episodeId = episodeId,
                optionsJson = playbackOptionsJsonWithContentType(normalizedQuality, preferredCodecs, contentType),
                updateForegroundState = updateForegroundState,
                contentType = contentType,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (normalizedQuality.isBlank() || !isNoCompatibleStreamError(error)) throw error
            prepareEpisode(
                episodeId = episodeId,
                optionsJson = playbackOptionsJsonWithContentType("", preferredCodecs, contentType),
                updateForegroundState = updateForegroundState,
                contentType = contentType,
            )
        }
    }

    private fun playbackOptionsJsonWithContentType(
        quality: String,
        preferredCodecs: List<String>?,
        contentType: Int,
    ): String {
        val options = JSONObject(Media3CodecCapabilitiesV2.playbackOptionsJson(quality, preferredCodecs))
        if (isSupportedPlaybackContentType(contentType)) options.put("content_type", contentType)
        return options.toString()
    }

    private fun contentTypeFromOptions(optionsJson: String): Int {
        val value = runCatching { JSONObject(optionsJson).optInt("content_type", 0) }.getOrDefault(0)
        return value.takeIf(::isSupportedPlaybackContentType) ?: 0
    }

    private fun isSupportedPlaybackContentType(value: Int): Boolean =
        value in 1..7 || value in 1000..1004

    suspend fun prepareEpisode(
        episodeId: String,
        optionsJson: String = "{}",
        updateForegroundState: Boolean = true,
        contentType: Int = 0,
    ): PreparedMediaStream {
        require(episodeId.isNotBlank()) { "episodeId must not be blank." }
        val resolvedContentType = contentType.takeIf(::isSupportedPlaybackContentType)
            ?: contentTypeFromOptions(optionsJson)
        if (updateForegroundState) {
            mutableUiState.value = mutableUiState.value.copy(
                status = PlaybackStatus.RESOLVING, episodeId = episodeId, errorMessage = "",
            )
        }
        var registration: ProxyStreamRegistration? = null
        return try {
            val raw = gateway.resolvePlayback(episodeId, optionsJson)
            // Only selected metadata survives parsing. Raw JSON/key material never leaves this method.
            val source: PlaybackSourceV2 = CatalogPayloadParserV2.parsePlaybackSource(raw, episodeId)
            registration = gateway.registerMediaProxyStream(source.upstreamUrl, includePathTokenUrl = true)
            val prepared = PreparedMediaStream(
                episodeId = episodeId,
                streamId = registration.streamId,
                playbackUrl = registration.playbackUrl,
                isProtected = source.isProtected,
                definition = source.definition,
                codec = source.codec,
                width = source.width,
                height = source.height,
                durationMs = source.durationMs,
                resolvedAtMs = nowMs(),
                variants = source.variants,
                contentType = resolvedContentType,
            )
            if (updateForegroundState) {
                mutablePosition.value = PlaybackPosition(episodeId = episodeId, durationMs = source.durationMs)
                mutableUiState.value = mutableUiState.value.copy(
                    status = PlaybackStatus.READY,
                    episodeId = episodeId,
                    variantTitle = source.definition,
                    decoderName = source.codec,
                    videoWidth = source.width,
                    videoHeight = source.height,
                    availableVariants = source.variants.map { it.label },
                    errorMessage = "",
                )
            }
            prepared
        } catch (cancelled: CancellationException) {
            cleanupRegistration(registration)
            if (updateForegroundState) {
                mutableUiState.value = mutableUiState.value.copy(status = PlaybackStatus.IDLE, episodeId = episodeId)
            }
            throw cancelled
        } catch (error: Exception) {
            cleanupRegistration(registration)
            if (updateForegroundState) {
                mutableUiState.value = mutableUiState.value.copy(
                    status = PlaybackStatus.FAILED,
                    episodeId = episodeId,
                    errorMessage = error.message.orEmpty().take(120).ifBlank { error.javaClass.simpleName },
                )
            }
            throw error
        }
    }

    private suspend fun cleanupRegistration(registration: ProxyStreamRegistration?) {
        registration ?: return
        withContext(NonCancellable + Dispatchers.IO) {
            runCatching { gateway.unregisterMediaProxyStream(registration.streamId) }
        }
    }

    suspend fun releaseMediaStream(streamId: String) {
        gateway.unregisterMediaProxyStream(streamId)
    }

    /** Don't use this for a stale prewarm: Core cancels playback resolutions on this client. */
    suspend fun cancelPlaybackResolution() {
        gateway.cancelPlaybackResolution()
    }

    fun publishPosition(position: PlaybackPosition) {
        mutablePosition.value = position.copy(
            positionMs = position.positionMs.coerceAtLeast(0L),
            bufferedPositionMs = position.bufferedPositionMs.coerceAtLeast(0L),
            durationMs = position.durationMs.coerceAtLeast(0L),
        )
    }

    fun updateUiState(transform: (PlaybackUiState) -> PlaybackUiState) {
        mutableUiState.value = transform(mutableUiState.value)
    }
}

internal fun isNoCompatibleStreamError(error: Throwable): Boolean {
    return generateSequence(error) { it.cause }.take(6).any { cause ->
        val message = cause.message.orEmpty().lowercase(java.util.Locale.ROOT)
        message.contains("no_compatible_stream") ||
            message.contains("nocompatiblestream") ||
            message.contains("no compatible") ||
            message.contains("did not select a playable stream")
    }
}

/** Proxy capability URL is memory-only and always redacted from logs/toString(). */
class PreparedMediaStream internal constructor(
    val episodeId: String,
    val streamId: String,
    val playbackUrl: String,
    val isProtected: Boolean,
    val definition: String,
    val codec: String,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val resolvedAtMs: Long,
    val variants: List<PlaybackVariantV2> = emptyList(),
    val contentType: Int = 0,
) {
    @Volatile internal var cacheWorkId: String = episodeId
        private set
    @Volatile internal var cacheEpisodeIndex: Int = 0
        private set
    @Volatile var displayTitle: String = ""
        private set
    @Volatile var displaySubtitle: String = ""
        private set
    @Volatile var safeArtworkUrl: String = ""
        private set
    @Volatile var artworkBytes: ByteArray? = null
        private set

    /** Metadata-only identity for bounded cache eviction; never contains a media URL or credential. */
    fun setCacheScope(workId: String, episodeIndex: Int) {
        cacheWorkId = workId.take(256).ifBlank { episodeId }
        cacheEpisodeIndex = episodeIndex.coerceAtLeast(0)
    }

    /** Non-secret lock-screen/notification metadata; never exposes signed URLs or credentials. */
    fun setDisplayMetadata(
        title: String,
        subtitle: String,
        artworkUrl: String = "",
        artworkJpegBytes: ByteArray? = null,
    ) {
        displayTitle = title.trim().take(200)
        displaySubtitle = subtitle.trim().take(120)
        safeArtworkUrl = sanitizeArtworkUriForMediaSession(artworkUrl)
        artworkBytes = artworkJpegBytes?.takeIf { it.isNotEmpty() && it.size <= MAX_ARTWORK_BYTES }
    }

    /** Copies the non-secret eviction identity when Core resolves a replacement for the same episode. */
    fun inheritCacheScopeFrom(previous: PreparedMediaStream) {
        setCacheScope(previous.cacheWorkId, previous.cacheEpisodeIndex)
        if (displayTitle.isBlank() && previous.displayTitle.isNotBlank()) {
            displayTitle = previous.displayTitle
            displaySubtitle = previous.displaySubtitle
            safeArtworkUrl = previous.safeArtworkUrl
            artworkBytes = previous.artworkBytes
        }
    }

    companion object {
        const val MAX_ARTWORK_BYTES: Int = 256 * 1024
    }

    /** Stable, non-secret cache scope shared by playback, prefetch and cold-start import/export. */
    val cacheScopeKey: String
        get() = "${cacheWorkId}#${cacheEpisodeIndex}|${variantLabel.take(80).ifBlank { "auto" }}"

    val variantLabel: String
        get() = variants.firstOrNull {
            it.definition == definition && it.codec == codec &&
                (it.width == 0 || width == 0 || it.width == width) &&
                (it.height == 0 || height == 0 || it.height == height)
        }?.label ?: definition.ifBlank { "自动" }

    val shortVariantLabel: String
        get() = variants.firstOrNull {
            it.definition == definition && it.codec == codec &&
                (it.width == 0 || width == 0 || it.width == width) &&
                (it.height == 0 || height == 0 || it.height == height)
        }?.shortLabel ?: run {
            val raw = definition.trim()
            val dimension = Regex("""(\d{3,4})""").find(raw)?.groupValues?.get(1)?.toIntOrNull()
                ?: minOf(width, height).takeIf { it > 0 }
                ?: maxOf(width, height).takeIf { it > 0 }
            dimension?.let { "${it}P" } ?: raw.takeIf { it.isNotBlank() }?.uppercase(java.util.Locale.ROOT) ?: "自动"
        }

    override fun toString(): String =
        "PreparedMediaStream(episodeId=$episodeId, streamId=$streamId, playbackUrl=[REDACTED], protected=$isProtected, definition=$definition, codec=$codec, size=" +
            width + "x" + height + ", durationMs=$durationMs, variants=${variants.size})"
}

/**
 * Strips signed/query-bearing artwork URLs before passing them to system MediaSession metadata.
 * Signed covers are instead decoded locally via Coil and attached as bounded JPEG bytes.
 */
internal fun sanitizeArtworkUriForMediaSession(raw: String): String {
    val trimmed = raw.trim().take(2048)
    if (trimmed.isEmpty()) return ""
    val uri = runCatching { java.net.URI(trimmed) }.getOrNull() ?: return ""
    val scheme = uri.scheme?.lowercase(java.util.Locale.ROOT) ?: return ""
    if (scheme !in setOf("https", "http")) return ""
    if (uri.host.isNullOrBlank() || uri.userInfo != null || !uri.rawQuery.isNullOrBlank() || uri.rawFragment != null) {
        return ""
    }
    return if (scheme == "http") "https://" + trimmed.substring(7) else trimmed
}
