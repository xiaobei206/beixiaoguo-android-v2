package com.beixiaoguo.player.v2

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.beixiaoguo.domain.v2.WorkCardV2
import com.beixiaoguo.domain.v2.WorkDetailV2
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * One-item look-ahead queue for a single ExoPlayer (TV).
 *
 * The next episode is resolved and registered through Core V2 before the end of
 * the current episode. CENC key registration remains inside Rust resolvePlayback;
 * both current and queued URLs use the same player, decoder and loopback client.
 */
class SeamlessEpisodeQueueController(
    private val scope: CoroutineScope,
    private val orchestrator: PlaybackOrchestrator,
    private val pool: DualPlayerPool,
    private val leadBeforeEndMs: Long = 15_000L,
    private val keyPrefix: String = "player:",
    private val preferredQualityProvider: () -> String = { "" },
    private val onAutoAdvanced: (WorkCardV2, WorkDetailV2, Int, String, PreparedMediaStream) -> Unit,
    private val leadBeforeEndMsProvider: () -> Long = { leadBeforeEndMs },
    private val transitionModeProvider: () -> String = { EpisodeTransitionMode.QUEUE.id },
    private val onWarmupKeyChanged: (String) -> Unit = {},
) : AutoCloseable {
    private data class QueuedEpisode(
        val itemId: String,
        val card: WorkCardV2,
        val detail: WorkDetailV2,
        val index: Int,
        val logicalKey: String,
        val media: PreparedMediaStream,
    )

    private var generation = 0L
    private var watchJob: Job? = null
    private var queued: QueuedEpisode? = null
    private var activeStreamId = ""
    private var activeLogicalKey = ""

    private val transitionListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val next = queued ?: return
            if (mediaItem?.mediaId != next.itemId) return
            val activePlayer = pool.activeSlot.player
            if (!QueueTransitionGuardV2.shouldAdopt(activePlayer.currentMediaItem?.mediaId, next.itemId)) return

            // Clear the pending marker before playlist trimming to ignore any follow-up events.
            queued = null
            watchJob = null
            val previousStreamId = activeStreamId
            activeStreamId = next.media.streamId
            activeLogicalKey = next.logicalKey
            pool.adoptQueuedMedia(next.logicalKey, next.media)

            val player = activePlayer
            val currentIndex = player.currentMediaItemIndex
            if (currentIndex > 0) {
                runCatching { player.removeMediaItems(0, currentIndex) }
            }
            if (previousStreamId.isNotBlank() && previousStreamId != activeStreamId) {
                scope.launch { runCatching { orchestrator.releaseMediaStream(previousStreamId) } }
            }
            onAutoAdvanced(next.card, next.detail, next.index, next.logicalKey, next.media)
        }
    }

    init {
        require(leadBeforeEndMs >= 1_000L) { "leadBeforeEndMs must be at least one second." }
        pool.allPlayers.forEach { it.addListener(transitionListener) }
    }

    fun startTracking(
        card: WorkCardV2,
        detail: WorkDetailV2,
        currentIndex: Int,
        logicalKey: String,
        currentMedia: PreparedMediaStream,
        enabled: Boolean,
    ) {
        cancelPendingQueue()
        activeStreamId = currentMedia.streamId
        activeLogicalKey = logicalKey
        if (!enabled || !pool.isActiveBinding(logicalKey, currentMedia.streamId)) return

        val nextIndex = ((currentIndex + 1) until detail.episodes.size)
            .firstOrNull { detail.episodes[it].playable } ?: return
        val token = generation
        val nextEpisode = detail.episodes[nextIndex]

        watchJob = scope.launch {
            while (isActive && generation == token) {
                val player = pool.activeSlot.player
                if (!pool.isActiveBinding(logicalKey, currentMedia.streamId)) return@launch
                if (player.playbackState == Player.STATE_ENDED) return@launch
                val durationMs = player.duration
                val speed = player.playbackParameters.speed.coerceIn(0.5f, 5.0f)
                val baseLeadMs = leadBeforeEndMsProvider().coerceIn(0L, 120_000L)
                // 0 means prepare the next item as soon as the current episode starts.
                if (baseLeadMs == 0L) break
                val effectiveLeadMs = (baseLeadMs.toDouble() * speed.toDouble())
                    .toLong().coerceIn(baseLeadMs, 120_000L)
                if (durationMs > 0L && durationMs - player.currentPosition <= effectiveLeadMs) break
                delay(350L)
            }
            if (!isActive || generation != token) return@launch

            val requestedQuality = preferredQualityProvider().substringBefore(" · ").trim()
            val nextMedia = try {
                orchestrator.prepareEpisodePreferred(
                    episodeId = nextEpisode.id,
                    preferredQuality = requestedQuality,
                    updateForegroundState = false,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                return@launch
            }

            if (!isActive || generation != token || !pool.isActiveBinding(logicalKey, currentMedia.streamId)) {
                runCatching { orchestrator.releaseMediaStream(nextMedia.streamId) }
                return@launch
            }

            nextMedia.setCacheScope(card.hardKey, nextEpisode.index)
            nextMedia.setDisplayMetadata(
                title = card.title,
                subtitle = "第 ${nextEpisode.index + 1} 集",
                artworkUrl = card.coverUrl,
                artworkJpegBytes = currentMedia.artworkBytes,
            )
            val itemId = "queued-ep:$nextIndex"
            val nextLogicalKey = keyPrefix + card.hardKey + "#" + nextEpisode.id
            if (transitionModeProvider() == EpisodeTransitionMode.DUAL_RELAY.id && pool.warmupSlot != null) {
                queued = QueuedEpisode(itemId, card, detail, nextIndex, nextLogicalKey, nextMedia)
                if (!pool.prepareWarmup(nextLogicalKey, nextMedia, 0L)) {
                    queued = null
                    runCatching { orchestrator.releaseMediaStream(nextMedia.streamId) }
                    return@launch
                }
                onWarmupKeyChanged(nextLogicalKey)
                val previousStreamId = activeStreamId
                val activePlayer = pool.activeSlot.player
                while (isActive && generation == token &&
                    pool.isActiveBinding(logicalKey, currentMedia.streamId)
                ) {
                    val durationMs = activePlayer.duration
                    val remainingMs = if (durationMs > 0L) (durationMs - activePlayer.currentPosition).coerceAtLeast(0L) else Long.MAX_VALUE
                    val ended = activePlayer.playbackState == Player.STATE_ENDED
                    val handoffLeadMs = pool.playbackLabStore.activeConfig.relayHandoffLeadMs.coerceIn(0, 300).toLong()
                    val activelyPlaying = activePlayer.isPlaying && activePlayer.playWhenReady
                    if ((ended && activePlayer.playWhenReady) || (activelyPlaying && remainingMs <= handoffLeadMs && pool.isWarmupReady(nextLogicalKey) &&
                            (!pool.playbackLabStore.activeConfig.relayPrerenderFirstFrame ||
                                pool.isWarmupFirstFrameRendered(nextLogicalKey)))
                    ) {
                        val speed = activePlayer.playbackParameters.speed.coerceIn(0.5f, 5f)
                        val promoted = pool.promoteWarmupIfMatches(
                            nextLogicalKey,
                            speed,
                            requireReady = true,
                            // Screen-off audio produces no rendered frames; once the active episode ended,
                            // a READY warmup slot can still be safely promoted without cold-starting again.
                            requireFirstFrame = !ended && pool.playbackLabStore.activeConfig.relayPrerenderFirstFrame,
                        )
                        if (!promoted) {
                            if (!ended) {
                                delay(20L)
                                continue
                            }
                            // Last-resort compatibility path: never leave the ended episode frozen.
                            pool.discardIfBound(nextLogicalKey)
                            pool.startActive(nextLogicalKey, nextMedia, speed, 0L)
                        }
                        queued = null
                        watchJob = null
                        activeStreamId = nextMedia.streamId
                        activeLogicalKey = nextLogicalKey
                        onWarmupKeyChanged("")
                        if (previousStreamId.isNotBlank() && previousStreamId != nextMedia.streamId) {
                            scope.launch { runCatching { orchestrator.releaseMediaStream(previousStreamId) } }
                        }
                        onAutoAdvanced(card, detail, nextIndex, nextLogicalKey, nextMedia)
                        return@launch
                    }
                    delay(25L)
                }
                if (generation == token) {
                    pool.discardIfBound(nextLogicalKey)
                    queued = null
                    onWarmupKeyChanged("")
                    runCatching { orchestrator.releaseMediaStream(nextMedia.streamId) }
                }
                return@launch
            }
            queued = QueuedEpisode(itemId, card, detail, nextIndex, nextLogicalKey, nextMedia)
            try {
                pool.enqueueNextOnActive(itemId, nextMedia)
            } catch (_: Exception) {
                queued = null
                runCatching { orchestrator.releaseMediaStream(nextMedia.streamId) }
            }
        }
    }

    fun hasPendingRelayFor(logicalKey: String): Boolean =
        transitionModeProvider() == EpisodeTransitionMode.DUAL_RELAY.id &&
            queued?.logicalKey?.isNotBlank() == true && activeLogicalKey == logicalKey

    /** Cancel a stale look-ahead item without stopping the current media item. */
    fun cancelPendingQueue() {
        generation += 1L
        watchJob?.cancel()
        watchJob = null
        val pending = queued
        queued = null
        if (pending == null) {
            onWarmupKeyChanged("")
            return
        }
        if (pool.warmupSlot?.boundKey == pending.logicalKey) {
            pool.discardIfBound(pending.logicalKey)
            onWarmupKeyChanged("")
            if (pending.media.streamId.isNotBlank() && pending.media.streamId != activeStreamId) {
                scope.launch { runCatching { orchestrator.releaseMediaStream(pending.media.streamId) } }
            }
            return
        }

        val activePlayer = pool.activeSlot.player
        var preserveStream = false
        for (player in pool.allPlayers) {
            val pendingIndex = (0 until player.mediaItemCount).firstOrNull { index ->
                runCatching { player.getMediaItemAt(index).mediaId == pending.itemId }.getOrDefault(false)
            } ?: continue
            if (player === activePlayer && pendingIndex == player.currentMediaItemIndex) {
                preserveStream = true
            } else {
                runCatching { player.removeMediaItem(pendingIndex) }
            }
        }
        if (pool.isActiveBinding(pending.logicalKey, pending.media.streamId)) preserveStream = true
        if (!preserveStream && pending.media.streamId.isNotBlank() && pending.media.streamId != activeStreamId) {
            scope.launch { runCatching { orchestrator.releaseMediaStream(pending.media.streamId) } }
        }
    }

    override fun close() {
        cancelPendingQueue()
        pool.allPlayers.forEach { it.removeListener(transitionListener) }
    }
}


/** Pure guard also exercised by unit tests: warmup-slot transitions must never advance the active queue. */
internal object QueueTransitionGuardV2 {
    fun shouldAdopt(activeMediaItemId: String?, queuedItemId: String?): Boolean =
        !queuedItemId.isNullOrBlank() && activeMediaItemId == queuedItemId
}
