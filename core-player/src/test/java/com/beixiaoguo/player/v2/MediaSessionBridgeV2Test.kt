@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.beixiaoguo.player.v2

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.FlagSet
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.session.MediaSession
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [35])
class MediaSessionBridgeV2Test {
    private class StubMediaPlayer(
        private var item: MediaItem,
        private var playing: Boolean,
    ) : SimpleBasePlayer(android.os.Looper.getMainLooper()) {
        var playCalls = 0
        var pauseCalls = 0

        override fun getState(): State = State.Builder()
            .setAvailableCommands(
                Player.Commands.Builder()
                    .addAll(
                        Player.COMMAND_PLAY_PAUSE,
                        Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
                        Player.COMMAND_GET_METADATA,
                        Player.COMMAND_GET_TIMELINE,
                    )
                    .build()
            )
            .setPlayWhenReady(playing, PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlaybackState(Player.STATE_READY)
            .setPlaylist(listOf(MediaItemData.Builder(item.mediaId).setMediaItem(item).build()))
            .build()

        override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
            if (playWhenReady) playCalls++ else pauseCalls++
            playing = playWhenReady
            return Futures.immediateVoidFuture()
        }

        fun transitionTo(next: MediaItem) {
            item = next
            invalidateState()
        }
    }

    @Test
    fun signedArtworkQueryUrlsAreStrippedFromMediaSessionMetadata() {
        val plainHttp = "http://img.example.invalid/cover.jpg"
        val signedHttps = "https://img.example.invalid/cover.heic?x-expires=123&x-signature=secret"
        assertEquals("https://img.example.invalid/cover.jpg", sanitizeArtworkUriForMediaSession(plainHttp))
        assertEquals("", sanitizeArtworkUriForMediaSession(signedHttps))
    }

    @Test
    fun mediaSessionNeverExposesLoopbackCapabilityPlaybackUrl() {
        val context: Context = RuntimeEnvironment.getApplication()
        val secretUrl = "http://127.0.0.1:48011/v1/media/capability/super-secret-token"
        val playerWithSecret = StubMediaPlayer(
            MediaItem.Builder()
                .setMediaId("mobile:work#ep-1")
                .setUri(secretUrl)
                .setMediaMetadata(MediaMetadata.Builder().setTitle("短剧甲").setSubtitle("第 1 集").build())
                .build(),
            playing = true,
        )
        val activeNav = object : MediaSessionNavigationDelegateV2 {
            override fun hasNextEpisode() = false
            override fun hasPreviousEpisode() = false
            override fun stepEpisode(delta: Int) = Unit
            override fun isFullscreenSessionActive() = true
        }
        val wrapper = MediaSessionForwardingPlayerV2(playerWithSecret) { activeNav }
        val session = MediaSession.Builder(context, wrapper).setId("test-redact-uri").build()
        try {
            val exposedCurrent = session.player.currentMediaItem!!
            val exposedAt0 = session.player.getMediaItemAt(0)
            val exposedWindow = session.player.currentTimeline.getWindow(0, Timeline.Window())

            assertEquals("短剧甲", exposedCurrent.mediaMetadata.title)
            assertEquals("第 1 集", exposedCurrent.mediaMetadata.subtitle)
            assertNull(exposedCurrent.localConfiguration)
            assertNull(exposedAt0.localConfiguration)
            assertNull(exposedWindow.mediaItem.localConfiguration)
            assertFalse(exposedCurrent.toString().contains("super-secret-token"))
            assertFalse(exposedWindow.mediaItem.toString().contains("127.0.0.1"))
        } finally {
            session.release()
        }
    }

    @Test
    fun dualSlotRebindSwitchesSessionMetadataPauseTargetAndNavigationCommands() {
        val context: Context = RuntimeEnvironment.getApplication()
        val slotA = StubMediaPlayer(
            MediaItem.Builder().setMediaId("ep-1")
                .setUri("http://127.0.0.1:48011/v1/media/capability/slot-a-secret")
                .setMediaMetadata(MediaMetadata.Builder().setTitle("测试短剧").setSubtitle("第 1 集").build())
                .build(),
            playing = true,
        )
        val slotB = StubMediaPlayer(
            MediaItem.Builder().setMediaId("ep-2")
                .setUri("http://127.0.0.1:48011/v1/media/capability/slot-b-secret")
                .setMediaMetadata(MediaMetadata.Builder().setTitle("测试短剧").setSubtitle("第 2 集").build())
                .build(),
            playing = true,
        )
        var currentEpisode = 1
        val totalEpisodes = 2
        val stepped = mutableListOf<Int>()
        val nav = object : MediaSessionNavigationDelegateV2 {
            override fun hasNextEpisode(): Boolean = currentEpisode < totalEpisodes
            override fun hasPreviousEpisode(): Boolean = currentEpisode > 1
            override fun stepEpisode(delta: Int) { stepped += delta }
            override fun isFullscreenSessionActive(): Boolean = true
        }

        val initial = MediaSessionForwardingPlayerV2(slotA) { nav }
        val session = MediaSession.Builder(context, initial).setId("test-dual-slot").build()
        try {
            val bridge = MediaSessionBridgeV2(session, initial) { nav }
            assertEquals("第 1 集", session.player.currentMediaItem?.mediaMetadata?.subtitle)
            assertTrue(session.player.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT))
            assertFalse(session.player.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS))

            bridge.rebindActivePlayer(slotB)
            currentEpisode = 2
            bridge.notifyNavigationChanged()

            assertEquals("第 2 集", session.player.currentMediaItem?.mediaMetadata?.subtitle)
            assertNull(session.player.currentMediaItem?.localConfiguration)
            assertFalse(session.player.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT))
            assertTrue(session.player.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS))

            session.player.pause()
            assertEquals(0, slotA.pauseCalls)
            assertEquals(1, slotB.pauseCalls)

            session.player.seekToPrevious()
            assertEquals(listOf(-1), stepped)
        } finally {
            session.release()
        }
    }

    @Test
    fun underlyingPushCallbacksSanitizeCapabilityItemsAndTimeline() {
        val original = MediaItem.Builder().setMediaId("mobile:ep-1")
            .setUri("http://127.0.0.1:48011/v1/media/capability/secret-one").build()
        val nav = object : MediaSessionNavigationDelegateV2 {
            override fun hasNextEpisode() = true
            override fun hasPreviousEpisode() = false
            override fun stepEpisode(delta: Int) = Unit
            override fun isFullscreenSessionActive() = true
        }
        val stub = StubMediaPlayer(original, playing = false)
        var pushedItem: MediaItem? = null
        var pushedTimeline: Timeline? = null
        val listener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) { pushedItem = mediaItem }
            override fun onTimelineChanged(timeline: Timeline, reason: Int) { pushedTimeline = timeline }
        }
        val secretNext = MediaItem.Builder().setMediaId("mobile:ep-2")
            .setUri("http://127.0.0.1:48011/v1/media/capability/secret-two").build()
        stub.transitionTo(secretNext)
        val sanitizer = SanitizingPlayerListenerV2(listener, sessionActiveProvider = { true })
        sanitizer.onMediaItemTransition(secretNext, Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
        sanitizer.onTimelineChanged(stub.currentTimeline, Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED)

        assertEquals("mobile:ep-2", pushedItem?.mediaId)
        assertNull(pushedItem?.localConfiguration)
        assertFalse(pushedItem.toString().contains("secret-two"))
        assertFalse(pushedTimeline?.getWindow(0, Timeline.Window())?.mediaItem?.toString()?.contains("127.0.0.1") == true)
    }

    @Test
    fun inactiveFullscreenSessionHidesFeedAndBlocksExternalPlayback() {
        val item = MediaItem.Builder().setMediaId("feed:preview")
            .setUri("http://127.0.0.1:48011/v1/media/capability/feed-secret").build()
        val nav = object : MediaSessionNavigationDelegateV2 {
            override fun hasNextEpisode() = true
            override fun hasPreviousEpisode() = true
            override fun stepEpisode(delta: Int) = Unit
            override fun isFullscreenSessionActive() = false
        }
        val stub = StubMediaPlayer(item, playing = false)
        val wrapper = MediaSessionForwardingPlayerV2(stub) { nav }
        assertNull(wrapper.currentMediaItem)
        assertEquals(0, wrapper.mediaItemCount)
        assertTrue(wrapper.currentTimeline.isEmpty)
        assertFalse(wrapper.isCommandAvailable(Player.COMMAND_PLAY_PAUSE))
        wrapper.play()
        wrapper.playWhenReady = true
        wrapper.pause()
        wrapper.stop()
        wrapper.seekTo(10_000L)
        wrapper.setPlaybackSpeed(2f)
        wrapper.setPlaybackParameters(PlaybackParameters(2f))
        assertEquals(0, stub.playCalls)
        assertEquals(0, stub.pauseCalls)
        assertEquals(0L, wrapper.currentPosition)
        assertEquals(0L, wrapper.bufferedPosition)
        assertEquals(C.TIME_UNSET, wrapper.duration)
        assertEquals(0L, wrapper.contentPosition)
        assertEquals(0L, wrapper.contentBufferedPosition)
        assertEquals(C.TIME_UNSET, wrapper.contentDuration)
        assertEquals(0L, wrapper.totalBufferedDuration)
        assertEquals(0, wrapper.currentMediaItemIndex)
        assertEquals(0, wrapper.currentPeriodIndex)
        assertNull(wrapper.playerError)
        assertEquals(PlaybackParameters.DEFAULT, wrapper.playbackParameters)
        assertFalse(wrapper.isLoading)
    }

    @Test
    fun inactiveSessionSuppressesFeedPushEventsAndNotifiesIdleOnFullscreenExit() {
        val item = MediaItem.Builder().setMediaId("mobile:ep-1")
            .setUri("http://127.0.0.1:48011/v1/media/capability/secret-exit")
            .setMediaMetadata(MediaMetadata.Builder().setTitle("短剧丙").build())
            .build()
        var fullscreenActive = true
        val nav = object : MediaSessionNavigationDelegateV2 {
            override fun hasNextEpisode() = false
            override fun hasPreviousEpisode() = false
            override fun stepEpisode(delta: Int) = Unit
            override fun isFullscreenSessionActive() = fullscreenActive
        }
        val stub = StubMediaPlayer(item, playing = true)
        val wrapper = MediaSessionForwardingPlayerV2(stub) { nav }

        var lastState = Player.STATE_READY
        var lastIsPlaying = true
        var lastMetadata: MediaMetadata? = item.mediaMetadata
        var lastEventsPlayer: Player? = null
        var onEventsCalls = 0
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) { lastState = playbackState }
            override fun onIsPlayingChanged(isPlaying: Boolean) { lastIsPlaying = isPlaying }
            override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) { lastMetadata = mediaMetadata }
            override fun onEvents(player: Player, events: Player.Events) {
                lastEventsPlayer = player
                onEventsCalls++
            }
        }
        wrapper.addListener(listener)

        // Seamless hand-back to Feed: the underlying player may continue playing, but the
        // MediaSession-facing player must become idle and clear its metadata immediately.
        fullscreenActive = false
        wrapper.notifyNavigationChanged()
        assertEquals(Player.STATE_IDLE, lastState)
        assertFalse(lastIsPlaying)
        assertEquals(MediaMetadata.EMPTY, lastMetadata)
        assertEquals(1, onEventsCalls)
        assertTrue(lastEventsPlayer === wrapper)

        // Active callbacks must identify the sanitized wrapper rather than raw ExoPlayer.
        fullscreenActive = true
        val sanitizer = SanitizingPlayerListenerV2(listener, { fullscreenActive }, { wrapper })
        sanitizer.onEvents(stub, Player.Events(FlagSet.Builder().add(Player.EVENT_PLAYBACK_STATE_CHANGED).build()))
        assertTrue(lastEventsPlayer === wrapper)
        val forwardedEventCount = onEventsCalls

        // Even if the feed continues emitting state/metadata callbacks, they remain isolated.
        fullscreenActive = false
        sanitizer.onPlaybackStateChanged(Player.STATE_READY)
        sanitizer.onPlayWhenReadyChanged(true, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        sanitizer.onIsPlayingChanged(true)
        sanitizer.onIsLoadingChanged(true)
        sanitizer.onMediaMetadataChanged(MediaMetadata.Builder().setTitle("首页预览剧").build())
        sanitizer.onPlaylistMetadataChanged(MediaMetadata.Builder().setTitle("首页列表").build())
        sanitizer.onEvents(stub, Player.Events(FlagSet.Builder().add(Player.EVENT_PLAYBACK_STATE_CHANGED).build()))
        assertEquals(Player.STATE_IDLE, lastState)
        assertFalse(lastIsPlaying)
        assertEquals(MediaMetadata.EMPTY, lastMetadata)
        assertEquals(forwardedEventCount, onEventsCalls)
        wrapper.removeListener(listener)
    }

}
