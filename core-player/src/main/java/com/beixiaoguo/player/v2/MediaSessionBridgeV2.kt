@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.beixiaoguo.player.v2

import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.source.ForwardingTimeline
import androidx.media3.session.MediaSession
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet

/** Bridges fullscreen episode navigation into lock-screen, notification, and headset controls. */
interface MediaSessionNavigationDelegateV2 {
    fun hasNextEpisode(): Boolean
    fun hasPreviousEpisode(): Boolean
    fun stepEpisode(delta: Int)
    /** Home-feed previews must never become lock-screen playback sessions. */
    fun isFullscreenSessionActive(): Boolean = false
}

/** Strip loopback proxy capability URLs and request metadata before crossing the session boundary. */
internal fun sanitizeMediaItemForSessionV2(item: MediaItem): MediaItem =
    MediaItem.Builder()
        .setMediaId(item.mediaId)
        .setMediaMetadata(item.mediaMetadata)
        .build()

private class SanitizingTimelineV2(timeline: Timeline) : ForwardingTimeline(timeline) {
    override fun getWindow(windowIndex: Int, window: Window, defaultPositionProjectionUs: Long): Window {
        super.getWindow(windowIndex, window, defaultPositionProjectionUs)
        window.mediaItem = sanitizeMediaItemForSessionV2(window.mediaItem)
        return window
    }
}

/** Sanitizes push callbacks as well as getters; callbacks otherwise leak the raw proxy MediaItem. */
private class SanitizingPlayerListenerV2(
    private val delegate: Player.Listener,
    private val sessionActiveProvider: () -> Boolean,
) : Player.Listener by delegate {
    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        val exposed = if (sessionActiveProvider()) mediaItem?.let(::sanitizeMediaItemForSessionV2) else null
        delegate.onMediaItemTransition(exposed, reason)
    }

    override fun onTimelineChanged(timeline: Timeline, reason: Int) {
        val exposed = if (sessionActiveProvider() && !timeline.isEmpty) SanitizingTimelineV2(timeline) else Timeline.EMPTY
        delegate.onTimelineChanged(exposed, reason)
    }
}

/**
 * MediaSession-facing player. It hides previews and blocks external playback unless a fullscreen
 * episode owns playback; no loopback capability URI is exposed through a MediaItem or Timeline.
 */
class MediaSessionForwardingPlayerV2(
    wrapped: Player,
    private val navigationProvider: () -> MediaSessionNavigationDelegateV2?,
) : ForwardingPlayer(wrapped) {
    private val trackedListeners = CopyOnWriteArraySet<Player.Listener>()
    private val wrappedListeners = ConcurrentHashMap<Player.Listener, Player.Listener>()

    private fun isSessionActive(): Boolean = navigationProvider()?.isFullscreenSessionActive() == true

    override fun addListener(listener: Player.Listener) {
        trackedListeners.add(listener)
        val filtered = wrappedListeners.computeIfAbsent(listener) { SanitizingPlayerListenerV2(it, ::isSessionActive) }
        super.addListener(filtered)
    }

    override fun removeListener(listener: Player.Listener) {
        trackedListeners.remove(listener)
        super.removeListener(wrappedListeners.remove(listener) ?: listener)
    }

    override fun getCurrentMediaItem(): MediaItem? =
        if (!isSessionActive()) null else super.getCurrentMediaItem()?.let(::sanitizeMediaItemForSessionV2)

    override fun getMediaItemCount(): Int = if (!isSessionActive()) 0 else super.getMediaItemCount()

    override fun getMediaItemAt(index: Int): MediaItem {
        if (!isSessionActive()) throw IndexOutOfBoundsException("No active fullscreen media session.")
        return sanitizeMediaItemForSessionV2(super.getMediaItemAt(index))
    }

    override fun getCurrentTimeline(): Timeline {
        if (!isSessionActive()) return Timeline.EMPTY
        val timeline = super.getCurrentTimeline()
        return if (timeline.isEmpty) timeline else SanitizingTimelineV2(timeline)
    }

    override fun getMediaMetadata(): MediaMetadata =
        if (!isSessionActive()) MediaMetadata.EMPTY else super.getMediaMetadata()

    override fun getPlaybackState(): Int =
        if (!isSessionActive()) Player.STATE_IDLE else super.getPlaybackState()

    override fun getPlayWhenReady(): Boolean = isSessionActive() && super.getPlayWhenReady()
    override fun isPlaying(): Boolean = isSessionActive() && super.isPlaying()

    override fun play() {
        if (isSessionActive()) super.play()
    }

    override fun prepare() {
        if (isSessionActive()) super.prepare()
    }

    override fun setPlayWhenReady(playWhenReady: Boolean) {
        if (playWhenReady && !isSessionActive()) return
        super.setPlayWhenReady(playWhenReady)
    }

    override fun getAvailableCommands(): Player.Commands {
        val delegate = navigationProvider()
        val builder = super.getAvailableCommands().buildUpon()
            .remove(Player.COMMAND_SEEK_TO_NEXT)
            .remove(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            .remove(Player.COMMAND_SEEK_TO_PREVIOUS)
            .remove(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
        if (!isSessionActive()) {
            builder.remove(Player.COMMAND_PLAY_PAUSE)
            builder.remove(Player.COMMAND_PREPARE)
            builder.remove(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
            builder.remove(Player.COMMAND_SEEK_BACK)
            builder.remove(Player.COMMAND_SEEK_FORWARD)
            return builder.build()
        }
        if (delegate?.hasNextEpisode() == true) {
            builder.add(Player.COMMAND_SEEK_TO_NEXT)
            builder.add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
        }
        if (delegate?.hasPreviousEpisode() == true) {
            builder.add(Player.COMMAND_SEEK_TO_PREVIOUS)
            builder.add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
        }
        return builder.build()
    }

    override fun isCommandAvailable(command: Int): Boolean = when (command) {
        Player.COMMAND_PLAY_PAUSE,
        Player.COMMAND_PREPARE,
        Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
        Player.COMMAND_SEEK_BACK,
        Player.COMMAND_SEEK_FORWARD -> isSessionActive() && super.isCommandAvailable(command)
        Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM ->
            isSessionActive() && navigationProvider()?.hasNextEpisode() == true
        Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM ->
            isSessionActive() && navigationProvider()?.hasPreviousEpisode() == true
        else -> super.isCommandAvailable(command)
    }

    override fun hasNextMediaItem(): Boolean = isSessionActive() && navigationProvider()?.hasNextEpisode() == true
    override fun hasPreviousMediaItem(): Boolean = isSessionActive() && navigationProvider()?.hasPreviousEpisode() == true

    override fun seekToNext() { if (isSessionActive()) navigationProvider()?.stepEpisode(1) }
    override fun seekToNextMediaItem() { if (isSessionActive()) navigationProvider()?.stepEpisode(1) }
    override fun seekToPrevious() { if (isSessionActive()) navigationProvider()?.stepEpisode(-1) }
    override fun seekToPreviousMediaItem() { if (isSessionActive()) navigationProvider()?.stepEpisode(-1) }

    /** Push current sanitized state after fullscreen or episode changes. */
    fun notifyNavigationChanged() {
        val commands = availableCommands
        val timeline = currentTimeline
        val current = currentMediaItem
        val metadata = mediaMetadata
        trackedListeners.forEach {
            it.onAvailableCommandsChanged(commands)
            it.onTimelineChanged(timeline, Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED)
            it.onMediaItemTransition(current, Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
            it.onMediaMetadataChanged(metadata)
        }
    }
}

/** Coordinates dual-slot ExoPlayer rebinding and navigation command updates for MediaSession. */
class MediaSessionBridgeV2(
    private val session: MediaSession,
    initialWrapper: MediaSessionForwardingPlayerV2,
    private val navigationProvider: () -> MediaSessionNavigationDelegateV2?,
) {
    @Volatile
    var currentWrapper: MediaSessionForwardingPlayerV2 = initialWrapper
        private set

    fun rebindActivePlayer(nextPlayer: Player) {
        val nextWrapper = MediaSessionForwardingPlayerV2(nextPlayer, navigationProvider)
        currentWrapper = nextWrapper
        session.setPlayer(nextWrapper)
        nextWrapper.notifyNavigationChanged()
    }

    fun notifyNavigationChanged() {
        currentWrapper.notifyNavigationChanged()
    }
}
