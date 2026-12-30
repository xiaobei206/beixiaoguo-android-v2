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
    ): PreparedMediaStream {
        val normalizedQuality = preferredQuality.trim().take(80)
        return try {
            prepareEpisode(
                episodeId = episodeId,
                optionsJson = Media3CodecCapabilitiesV2.playbackOptionsJson(normalizedQuality, preferredCodecs),
                updateForegroundState = updateForegroundState,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (normalizedQuality.isBlank() || !isNoCompatibleStreamError(error)) throw error
            prepareEpisode(
                episodeId = episodeId,
                optionsJson = Media3CodecCapabilitiesV2.playbackOptionsJson("", preferredCodecs),
                updateForegroundState = updateForegroundState,
            )
        }
    }

    suspend fun prepareEpisode(
        episodeId: String,
        optionsJson: String = "{}",
        updateForegroundState: Boolean = true,
    ): PreparedMediaStream {
        require(episodeId.isNotBlank()) { "episodeId must not be blank." }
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
) {
    @Volatile internal var cacheWorkId: String = episodeId
        private set
    @Volatile internal var cacheEpisodeIndex: Int = 0
        private set

    /** Metadata-only identity for bounded cache eviction; never contains a media URL or credential. */
    fun setCacheScope(workId: String, episodeIndex: Int) {
        cacheWorkId = workId.take(256).ifBlank { episodeId }
        cacheEpisodeIndex = episodeIndex.coerceAtLeast(0)
    }

    /** Copies the non-secret eviction identity when Core resolves a replacement for the same episode. */
    fun inheritCacheScopeFrom(previous: PreparedMediaStream) {
        setCacheScope(previous.cacheWorkId, previous.cacheEpisodeIndex)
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
