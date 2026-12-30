package com.beixiaoguo.player.v2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import java.io.IOException
import org.junit.Test

class PlaybackStateModelsTest {
    @Test
    fun highFrequencyPositionIsNotEmbeddedInLowFrequencyUiState() {
        val ui = PlaybackUiState(status = PlaybackStatus.PLAYING, episodeId = "episode-1")
        val position = PlaybackPosition(episodeId = "episode-1", positionMs = 250L)
        assertEquals(PlaybackStatus.PLAYING, ui.status)
        assertEquals(250L, position.positionMs)
        assertNotEquals(ui.toString(), position.toString())
    }

    @Test
    fun automaticPlaybackOptionsDoNotForce1080p() {
        val options = org.json.JSONObject(Media3CodecCapabilitiesV2.playbackOptionsJson())
        assertEquals("", options.optString("quality"))
    }

    @Test
    fun noCompatibleStreamClassifierRecognizesOnlyQualityMismatchErrors() {
        assertTrue(isNoCompatibleStreamError(IllegalStateException("Playback resolve failed: no_compatible_stream")))
        assertTrue(isNoCompatibleStreamError(IllegalStateException("no compatible stream selected")))
        assertFalse(isNoCompatibleStreamError(IllegalStateException("network timeout")))
        assertFalse(isNoCompatibleStreamError(IOException("connection reset")))
    }

    @Test
    fun playbackDefaultsAreSafe() {
        val ui = PlaybackUiState()
        val position = PlaybackPosition(positionMs = -1L, bufferedPositionMs = -1L)
        assertEquals(PlaybackStatus.IDLE, ui.status)
        assertEquals(1.0f, ui.speed)
        assertEquals(0L, position.durationMs)
    }
}
