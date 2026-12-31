@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.beixiaoguo.player.v2

import androidx.media3.common.C
import androidx.media3.common.FlagSet
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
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

private fun sanitizePositionInfoForSessionV2(info: Player.PositionInfo): Player.PositionInfo =
    Player.PositionInfo(
        info.windowUid,
        info.mediaItemIndex,
        info.mediaItem?.let(::sanitizeMediaItemForSessionV2),
        info.periodUid,
        info.periodIndex,
        info.positionMs,
        info.contentPositionMs,
        info.adGroupIndex,
        info.adIndexInAdGroup,
    )

private class SanitizingTimelineV2(timeline: Timeline) : ForwardingTimeline(timeline) {
    override fun getWindow(windowIndex: Int, window: Window, defaultPositionProjectionUs: Long): Window {
        super.getWindow(windowIndex, window, defaultPositionProjectionUs)
        window.mediaItem = sanitizeMediaItemForSessionV2(window.mediaItem)
        return window
    }
}

/** Sanitizes push callbacks as well as getters; callbacks otherwise leak the raw proxy MediaItem. */
internal class SanitizingPlayerListenerV2(
    private val delegate: Player.Listener,
    private val sessionActiveProvider: () -> Boolean,
    private val exposedPlayerProvider: (() -> Player)? = null,
) : Player.Listener by delegate {
    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        if (!sessionActiveProvider()) return
        delegate.onMediaItemTransition(mediaItem?.let(::sanitizeMediaItemForSessionV2), reason)
    }

    override fun onTimelineChanged(timeline: Timeline, reason: Int) {
        if (!sessionActiveProvider()) return
        val exposed = if (timeline.isEmpty) Timeline.EMPTY else SanitizingTimelineV2(timeline)
        delegate.onTimelineChanged(exposed, reason)
    }

    override fun onAvailableCommandsChanged(availableCommands: Player.Commands) {
        if (sessionActiveProvider()) delegate.onAvailableCommandsChanged(availableCommands)
    }

    override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
        if (sessionActiveProvider()) delegate.onMediaMetadataChanged(mediaMetadata)
    }

    override fun onPlaylistMetadataChanged(mediaMetadata: MediaMetadata) {
        if (sessionActiveProvider()) delegate.onPlaylistMetadataChanged(mediaMetadata)
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (sessionActiveProvider()) delegate.onPlaybackStateChanged(playbackState)
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (sessionActiveProvider()) delegate.onPlayWhenReadyChanged(playWhenReady, reason)
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (sessionActiveProvider()) delegate.onIsPlayingChanged(isPlaying)
    }

    override fun onIsLoadingChanged(isLoading: Boolean) {
        if (sessionActiveProvider()) delegate.onIsLoadingChanged(isLoading)
    }

    @Suppress("DEPRECATION")
    override fun onLoadingChanged(isLoading: Boolean) {
        if (sessionActiveProvider()) delegate.onLoadingChanged(isLoading)
    }

    @Suppress("DEPRECATION")
    override fun onPlayerStateChanged(playWhenReady: Boolean, playbackState: Int) {
        if (sessionActiveProvider()) delegate.onPlayerStateChanged(playWhenReady, playbackState)
    }

    override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
        if (sessionActiveProvider()) delegate.onPlaybackParametersChanged(playbackParameters)
    }

    override fun onRepeatModeChanged(repeatMode: Int) {
        if (sessionActiveProvider()) delegate.onRepeatModeChanged(repeatMode)
    }

    override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
        if (sessionActiveProvider()) delegate.onShuffleModeEnabledChanged(shuffleModeEnabled)
    }

    override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) {
        if (sessionActiveProvider()) delegate.onPlaybackSuppressionReasonChanged(playbackSuppressionReason)
    }

    override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
        if (sessionActiveProvider()) delegate.onPlayerError(error)
    }

    override fun onPlayerErrorChanged(error: androidx.media3.common.PlaybackException?) {
        if (sessionActiveProvider()) delegate.onPlayerErrorChanged(error)
    }

    override fun onPositionDiscontinuity(
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int,
    ) {
        if (sessionActiveProvider()) {
            delegate.onPositionDiscontinuity(
                sanitizePositionInfoForSessionV2(oldPosition),
                sanitizePositionInfoForSessionV2(newPosition),
                reason,
            )
        }
    }

    override fun onEvents(player: Player, events: Player.Events) {
        // Player.Listener delegation would otherwise forward every feed event, even when the
        // individual state callbacks above are hidden. In an active session, report the wrapper,
        // never the raw ExoPlayer whose MediaItems contain loopback capability URLs.
        if (sessionActiveProvider()) delegate.onEvents(exposedPlayerProvider?.invoke() ?: player, events)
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
        val filtered = wrappedListeners.computeIfAbsent(listener) {
            SanitizingPlayerListenerV2(it, ::isSessionActive, exposedPlayerProvider = { this })
        }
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

    override fun getPlaylistMetadata(): MediaMetadata =
        if (!isSessionActive()) MediaMetadata.EMPTY else super.getPlaylistMetadata()

    override fun getPlaybackState(): Int =
        if (!isSessionActive()) Player.STATE_IDLE else super.getPlaybackState()

    override fun getPlayWhenReady(): Boolean = isSessionActive() && super.getPlayWhenReady()
    override fun isPlaying(): Boolean = isSessionActive() && super.isPlaying()
    override fun isLoading(): Boolean = isSessionActive() && super.isLoading()
    override fun getCurrentPosition(): Long = if (!isSessionActive()) 0L else super.getCurrentPosition()
    override fun getBufferedPosition(): Long = if (!isSessionActive()) 0L else super.getBufferedPosition()
    override fun getDuration(): Long = if (!isSessionActive()) C.TIME_UNSET else super.getDuration()
    override fun getContentPosition(): Long = if (!isSessionActive()) 0L else super.getContentPosition()
    override fun getContentBufferedPosition(): Long = if (!isSessionActive()) 0L else super.getContentBufferedPosition()
    override fun getContentDuration(): Long = if (!isSessionActive()) C.TIME_UNSET else super.getContentDuration()
    override fun getTotalBufferedDuration(): Long = if (!isSessionActive()) 0L else super.getTotalBufferedDuration()
    override fun getCurrentMediaItemIndex(): Int = if (!isSessionActive()) 0 else super.getCurrentMediaItemIndex()
    override fun getCurrentPeriodIndex(): Int = if (!isSessionActive()) 0 else super.getCurrentPeriodIndex()
    override fun getPlayerError(): androidx.media3.common.PlaybackException? =
        if (!isSessionActive()) null else super.getPlayerError()
    override fun getPlaybackParameters(): PlaybackParameters =
        if (!isSessionActive()) PlaybackParameters.DEFAULT else super.getPlaybackParameters()

    override fun play() {
        if (isSessionActive()) super.play()
    }

    override fun pause() {
        if (isSessionActive()) super.pause()
    }

    override fun stop() {
        if (isSessionActive()) super.stop()
    }

    override fun seekTo(positionMs: Long) {
        if (isSessionActive()) super.seekTo(positionMs)
    }

    override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
        if (isSessionActive()) super.seekTo(mediaItemIndex, positionMs)
    }

    override fun seekToDefaultPosition() {
        if (isSessionActive()) super.seekToDefaultPosition()
    }

    override fun seekToDefaultPosition(mediaItemIndex: Int) {
        if (isSessionActive()) super.seekToDefaultPosition(mediaItemIndex)
    }

    override fun seekBack() {
        if (isSessionActive()) super.seekBack()
    }

    override fun seekForward() {
        if (isSessionActive()) super.seekForward()
    }

    override fun setPlaybackParameters(playbackParameters: PlaybackParameters) {
        if (isSessionActive()) super.setPlaybackParameters(playbackParameters)
    }

    override fun setPlaybackSpeed(speed: Float) {
        if (isSessionActive()) super.setPlaybackSpeed(speed)
    }

    override fun prepare() {
        if (isSessionActive()) super.prepare()
    }

    override fun setPlayWhenReady(playWhenReady: Boolean) {
        if (!isSessionActive()) return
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
            builder.remove(Player.COMMAND_STOP)
            builder.remove(Player.COMMAND_SET_SPEED_AND_PITCH)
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
        Player.COMMAND_STOP,
        Player.COMMAND_SET_SPEED_AND_PITCH,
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
        val playbackState = playbackState
        val playWhenReady = playWhenReady
        val playing = isPlaying
        val loading = isLoading
        val events = Player.Events(
            FlagSet.Builder()
                .addAll(
                    Player.EVENT_AVAILABLE_COMMANDS_CHANGED,
                    Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_MEDIA_METADATA_CHANGED,
                    Player.EVENT_PLAYBACK_STATE_CHANGED,
                    Player.EVENT_PLAY_WHEN_READY_CHANGED,
                    Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_IS_LOADING_CHANGED,
                )
                .build()
        )
        trackedListeners.forEach {
            it.onAvailableCommandsChanged(commands)
            it.onTimelineChanged(timeline, Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED)
            it.onMediaItemTransition(current, Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
            it.onMediaMetadataChanged(metadata)
            it.onPlaybackStateChanged(playbackState)
            it.onPlayWhenReadyChanged(
                playWhenReady,
                Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST,
            )
            it.onIsPlayingChanged(playing)
            it.onIsLoadingChanged(loading)
            it.onEvents(this, events)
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
