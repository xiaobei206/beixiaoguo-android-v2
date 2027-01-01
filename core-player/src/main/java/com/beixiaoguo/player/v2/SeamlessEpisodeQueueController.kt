package com.beixiaoguo.player.v2

import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.beixiaoguo.domain.v2.WorkCardV2
import com.beixiaoguo.domain.v2.WorkDetailV2
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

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
    private val crossSeasonEnabledProvider: () -> Boolean = { true },
    private val nextSeasonEpisodeProvider: (suspend (WorkCardV2) -> Triple<WorkCardV2, WorkDetailV2, Int>?)? = null,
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
    private val endedSignal = Channel<Unit>(Channel.CONFLATED)

    private val transitionListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) endedSignal.trySend(Unit)
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val next = queued ?: return
            if (mediaItem?.mediaId != next.itemId) return
            val activePlayer = pool.activeSlot.player
            if (!QueueTransitionGuardV2.shouldAdopt(activePlayer.currentMediaItem?.mediaId, next.itemId)) return

            queued = null
            watchJob = null
            val previousStreamId = activeStreamId
            activeStreamId = next.media.streamId
            activeLogicalKey = next.logicalKey
            pool.adoptQueuedMedia(next.logicalKey, next.media)
            onAutoAdvanced(next.card, next.detail, next.index, next.logicalKey, next.media)

            // Defer playlist mutation and proxy teardown beyond the transition frame.
            scheduleDeferredCleanup(
                playerToTrim = activePlayer,
                expectedCurrentItemId = next.itemId,
                previousStreamId = previousStreamId,
                keepStreamId = activeStreamId,
                delayMs = 450L,
            )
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

        val sameSeasonNextIndex = ((currentIndex + 1) until detail.episodes.size)
            .firstOrNull { detail.episodes[it].playable }
        val willTryCrossSeason = sameSeasonNextIndex == null &&
            crossSeasonEnabledProvider() && nextSeasonEpisodeProvider != null
        if (sameSeasonNextIndex == null && !willTryCrossSeason) return

        val token = generation
        watchJob = scope.launch {
            while (isActive && generation == token) {
                val player = pool.activeSlot.player
                if (!pool.isActiveBinding(logicalKey, currentMedia.streamId)) return@launch
                if (player.playbackState == Player.STATE_ENDED) return@launch
                val durationMs = player.duration
                val speed = player.playbackParameters.speed.coerceIn(0.5f, 5f)
                val baseLeadMs = leadBeforeEndMsProvider().coerceIn(0L, 120_000L)
                if (baseLeadMs == 0L) break
                // Cross-season lookup needs extra time for season-list/detail/playback resolution.
                val extraCrossSeasonMs = if (willTryCrossSeason) 10_000L else 0L
                val effectiveLeadMs = ((baseLeadMs + extraCrossSeasonMs).toDouble() * speed.toDouble())
                    .toLong().coerceIn(baseLeadMs, 120_000L)
                if (durationMs > 0L && durationMs - player.currentPosition <= effectiveLeadMs) break
                delay(350L)
            }
            if (!isActive || generation != token) return@launch

            val (targetCard, targetDetail, nextIndex) = if (sameSeasonNextIndex != null) {
                Triple(card, detail, sameSeasonNextIndex)
            } else {
                try {
                    nextSeasonEpisodeProvider?.invoke(card) ?: return@launch
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    return@launch
                }
            }
            if (!isActive || generation != token ||
                !pool.isActiveBinding(logicalKey, currentMedia.streamId)
            ) return@launch
            val nextEpisode = targetDetail.episodes.getOrNull(nextIndex)?.takeIf { it.playable } ?: return@launch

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

            if (!isActive || generation != token ||
                !pool.isActiveBinding(logicalKey, currentMedia.streamId)
            ) {
                withContext(NonCancellable) {
                    runCatching { orchestrator.releaseMediaStream(nextMedia.streamId) }
                }
                return@launch
            }

            if (targetCard.hardKey != card.hardKey) {
                pool.retainCrossSeasonCacheWorkId(card.hardKey, targetCard.hardKey)
            }
            nextMedia.setCacheScope(targetCard.hardKey, nextEpisode.index)
            nextMedia.setDisplayMetadata(
                title = targetCard.title,
                subtitle = "第 ${nextEpisode.index + 1} 集",
                artworkUrl = targetCard.coverUrl,
                artworkJpegBytes = if (targetCard.hardKey == card.hardKey) currentMedia.artworkBytes else null,
            )
            val itemId = "queued-ep:${targetCard.hardKey}:${nextEpisode.id}"
            val nextLogicalKey = keyPrefix + targetCard.hardKey + "#" + nextEpisode.id

            if (transitionModeProvider() == EpisodeTransitionMode.DUAL_RELAY.id && pool.warmupSlot != null) {
                queued = QueuedEpisode(itemId, targetCard, targetDetail, nextIndex, nextLogicalKey, nextMedia)
                val initialSpeed = pool.activeSlot.player.playbackParameters.speed.coerceIn(0.5f, 5f)
                if (!pool.prepareWarmup(nextLogicalKey, nextMedia, 0L, speed = initialSpeed)) {
                    queued = null
                    runCatching { orchestrator.releaseMediaStream(nextMedia.streamId) }
                    return@launch
                }
                onWarmupKeyChanged(nextLogicalKey)
                val previousStreamId = activeStreamId
                val activePlayer = pool.activeSlot.player
                // Consume any stale STATE_ENDED wake-up from the prior episode.
                endedSignal.tryReceive()
                while (isActive && generation == token &&
                    pool.isActiveBinding(logicalKey, currentMedia.streamId)
                ) {
                    // A paused player near EOF must not spin at the 5 ms handoff cadence.
                    if (!activePlayer.playWhenReady) {
                        withTimeoutOrNull(250L) { endedSignal.receive() }
                        continue
                    }
                    val durationMs = activePlayer.duration
                    val speed = activePlayer.playbackParameters.speed.coerceIn(0.5f, 5f)
                    val remainingMs = if (durationMs > 0L) {
                        (durationMs - activePlayer.currentPosition).coerceAtLeast(0L)
                    } else Long.MAX_VALUE
                    val remainingWallMs = if (remainingMs == Long.MAX_VALUE) Long.MAX_VALUE
                        else (remainingMs.toDouble() / speed.toDouble()).toLong().coerceAtLeast(0L)
                    val ended = activePlayer.playbackState == Player.STATE_ENDED
                    val handoffLeadMs = pool.playbackLabStore.activeConfig.relayHandoffLeadMs
                        .coerceIn(0, 300).toLong()
                    val preRollWindowMs = 45L
                    val activelyPlaying = activePlayer.isPlaying && activePlayer.playWhenReady
                    val warmupReady = pool.isWarmupReady(nextLogicalKey) &&
                        (!pool.playbackLabStore.activeConfig.relayPrerenderFirstFrame ||
                            pool.isWarmupFirstFrameRendered(nextLogicalKey))
                    val shouldPreRoll = activelyPlaying && !ended && warmupReady &&
                        remainingWallMs <= handoffLeadMs + preRollWindowMs

                    if ((ended && activePlayer.playWhenReady) || shouldPreRoll) {
                        if (shouldPreRoll && pool.preStartWarmupForHandoff(nextLogicalKey, speed)) {
                            // Prime the standby AudioTrack while muted. If the current stream is
                            // paused/seeks backwards during priming, abort; on success, promote
                            // directly so pause()+seekTo(0) cannot flush the warmed audio/video tracks.
                            val startedAt = SystemClock.elapsedRealtime()
                            val maxWaitMs = minOf(55L, remainingWallMs.coerceAtLeast(1L))
                            var aborted = false
                            while (isActive && generation == token) {
                                val liveDuration = activePlayer.duration
                                val liveSpeed = activePlayer.playbackParameters.speed.coerceIn(0.5f, 5f)
                                val liveRemainingWallMs = if (liveDuration > 0L) {
                                    ((liveDuration - activePlayer.currentPosition).coerceAtLeast(0L).toDouble() /
                                        liveSpeed.toDouble()).toLong().coerceAtLeast(0L)
                                } else Long.MAX_VALUE
                                if (!pool.isActiveBinding(logicalKey, currentMedia.streamId) ||
                                    !activePlayer.playWhenReady ||
                                    liveRemainingWallMs > handoffLeadMs + preRollWindowMs + 250L
                                ) {
                                    pool.abortWarmupPreStart(nextLogicalKey)
                                    aborted = true
                                    break
                                }
                                if (activePlayer.playbackState == Player.STATE_ENDED ||
                                    pool.warmupCurrentPositionMs(nextLogicalKey) > 0L
                                ) break
                                if (SystemClock.elapsedRealtime() - startedAt >= maxWaitMs) break
                                withTimeoutOrNull(4L) { endedSignal.receive() }
                            }
                            if (aborted) {
                                delay(25L)
                                continue
                            }
                            if (!isActive || generation != token) {
                                pool.abortWarmupPreStart(nextLogicalKey)
                                break
                            }
                        }

                        val endedNow = activePlayer.playbackState == Player.STATE_ENDED
                        if (!activePlayer.playWhenReady) {
                            pool.abortWarmupPreStart(nextLogicalKey)
                            delay(25L)
                            continue
                        }
                        val currentSpeed = activePlayer.playbackParameters.speed.coerceIn(0.5f, 5f)
                        val promoted = pool.promoteWarmupIfMatches(
                            nextLogicalKey,
                            currentSpeed,
                            requireReady = true,
                            requireFirstFrame = !endedNow &&
                                pool.playbackLabStore.activeConfig.relayPrerenderFirstFrame,
                        )
                        if (!promoted) {
                            if (!endedNow) {
                                pool.abortWarmupPreStart(nextLogicalKey)
                                delay(20L)
                                continue
                            }
                            // Last-resort compatibility path: do not leave an ended episode frozen.
                            pool.discardIfBound(nextLogicalKey)
                            pool.startActive(nextLogicalKey, nextMedia, currentSpeed, 0L)
                        }
                        queued = null
                        watchJob = null
                        activeStreamId = nextMedia.streamId
                        activeLogicalKey = nextLogicalKey
                        onWarmupKeyChanged("")
                        onAutoAdvanced(targetCard, targetDetail, nextIndex, nextLogicalKey, nextMedia)
                        scheduleDeferredCleanup(
                            playerToTrim = null,
                            expectedCurrentItemId = null,
                            previousStreamId = previousStreamId,
                            keepStreamId = nextMedia.streamId,
                            delayMs = 500L,
                        )
                        return@launch
                    }
                    val pollDelayMs = when {
                        remainingWallMs > 1_200L -> 120L
                        remainingWallMs > handoffLeadMs + preRollWindowMs + 150L -> 16L
                        else -> 5L
                    }
                    withTimeoutOrNull(pollDelayMs) { endedSignal.receive() }
                }
                if (generation == token) {
                    pool.discardIfBound(nextLogicalKey)
                    queued = null
                    onWarmupKeyChanged("")
                    withContext(NonCancellable) {
                        runCatching { orchestrator.releaseMediaStream(nextMedia.streamId) }
                    }
                }
                return@launch
            }

            queued = QueuedEpisode(itemId, targetCard, targetDetail, nextIndex, nextLogicalKey, nextMedia)
            try {
                pool.enqueueNextOnActive(itemId, nextMedia)
            } catch (_: Exception) {
                queued = null
                runCatching { orchestrator.releaseMediaStream(nextMedia.streamId) }
            }
        }
    }

    private fun scheduleDeferredCleanup(
        playerToTrim: Player?,
        expectedCurrentItemId: String?,
        previousStreamId: String,
        keepStreamId: String,
        delayMs: Long,
    ) {
        scope.launch {
            try {
                delay(delayMs)
                if (playerToTrim != null && !expectedCurrentItemId.isNullOrBlank()) {
                    val idx = playerToTrim.currentMediaItemIndex
                    if (idx > 0 && playerToTrim.currentMediaItem?.mediaId == expectedCurrentItemId) {
                        runCatching { playerToTrim.removeMediaItems(0, idx) }
                    }
                }
            } finally {
                if (previousStreamId.isNotBlank() && previousStreamId != keepStreamId) {
                    withContext(NonCancellable) {
                        runCatching { orchestrator.releaseMediaStream(previousStreamId) }
                    }
                }
            }
        }
    }

    fun hasPendingRelayFor(logicalKey: String): Boolean =
        transitionModeProvider() == EpisodeTransitionMode.DUAL_RELAY.id &&
            queued?.logicalKey?.isNotBlank() == true && activeLogicalKey == logicalKey

    fun queuedStreamId(): String = queued?.media?.streamId.orEmpty()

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
        endedSignal.close()
        pool.allPlayers.forEach { it.removeListener(transitionListener) }
    }
}

/** Pure guard also exercised by unit tests: warmup-slot transitions must never advance the active queue. */
internal object QueueTransitionGuardV2 {
    fun shouldAdopt(activeMediaItemId: String?, queuedItemId: String?): Boolean =
        !queuedItemId.isNullOrBlank() && activeMediaItemId == queuedItemId
}
