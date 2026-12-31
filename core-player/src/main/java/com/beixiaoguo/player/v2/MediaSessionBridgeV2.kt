@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.beixiaoguo.player.v2

import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.source.ForwardingTimeline
import androidx.media3.session.MediaSession
import java.util.concurrent.CopyOnWriteArraySet

/** Bridges fullscreen episode navigation into lock-screen, notification, and headset controls. */
interface MediaSessionNavigationDelegateV2 {
    fun hasNextEpisode(): Boolean
    fun hasPreviousEpisode(): Boolean
    fun stepEpisode(delta: Int)
}

/**
 * Strips localConfiguration (loopback proxy capability URL) and requestMetadata before
 * any MediaItem crosses into MediaSession or external MediaController clients.
 */
internal fun sanitizeMediaItemForSessionV2(item: MediaItem): MediaItem =
    MediaItem.Builder()
        .setMediaId(item.mediaId)
        .setMediaMetadata(item.mediaMetadata)
        .build()

private class SanitizingTimelineV2(timeline: Timeline) : ForwardingTimeline(timeline) {
    override fun getWindow(
        windowIndex: Int,
        window: Window,
        defaultPositionProjectionUs: Long,
    ): Window {
        super.getWindow(windowIndex, window, defaultPositionProjectionUs)
        window.mediaItem = sanitizeMediaItemForSessionV2(window.mediaItem)
        return window
    }
}

/**
 * ForwardingPlayer that dynamically exposes next/previous episode commands and strips
 * capability URLs from all MediaItem/Timeline accessors exposed to MediaSession.
 */
class MediaSessionForwardingPlayerV2(
    wrapped: Player,
    private val navigationProvider: () -> MediaSessionNavigationDelegateV2?,
) : ForwardingPlayer(wrapped) {
    private val trackedListeners = CopyOnWriteArraySet<Player.Listener>()

    override fun addListener(listener: Player.Listener) {
        trackedListeners.add(listener)
        super.addListener(listener)
    }

    override fun removeListener(listener: Player.Listener) {
        trackedListeners.remove(listener)
        super.removeListener(listener)
    }

    override fun getCurrentMediaItem(): MediaItem? =
        super.getCurrentMediaItem()?.let(::sanitizeMediaItemForSessionV2)

    override fun getMediaItemAt(index: Int): MediaItem =
        sanitizeMediaItemForSessionV2(super.getMediaItemAt(index))

    override fun getCurrentTimeline(): Timeline {
        val raw = super.getCurrentTimeline()
        return if (raw.isEmpty) raw else SanitizingTimelineV2(raw)
    }

    override fun getAvailableCommands(): Player.Commands {
        val delegate = navigationProvider()
        val builder = super.getAvailableCommands().buildUpon()
            .remove(Player.COMMAND_SEEK_TO_NEXT)
            .remove(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            .remove(Player.COMMAND_SEEK_TO_PREVIOUS)
            .remove(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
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
        Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM ->
            navigationProvider()?.hasNextEpisode() == true
        Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM ->
            navigationProvider()?.hasPreviousEpisode() == true
        else -> super.isCommandAvailable(command)
    }

    override fun hasNextMediaItem(): Boolean = navigationProvider()?.hasNextEpisode() == true
    override fun hasPreviousMediaItem(): Boolean = navigationProvider()?.hasPreviousEpisode() == true

    override fun seekToNext() {
        navigationProvider()?.stepEpisode(1)
    }

    override fun seekToNextMediaItem() {
        navigationProvider()?.stepEpisode(1)
    }

    override fun seekToPrevious() {
        navigationProvider()?.stepEpisode(-1)
    }

    override fun seekToPreviousMediaItem() {
        navigationProvider()?.stepEpisode(-1)
    }

    /** Push updated next/previous availability to MediaSession after episode or session changes. */
    fun notifyNavigationChanged() {
        val commands = availableCommands
        trackedListeners.forEach { it.onAvailableCommandsChanged(commands) }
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
