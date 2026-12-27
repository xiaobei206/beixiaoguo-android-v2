package com.beixiaoguo.player.v2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class HandoffProtocolV2Test {
    @Test
    fun readsNewlineTerminatedRequestsWithinEightKiB() {
        assertEquals("""{"type":"play"}""", HandoffProtocolV2.readLineBounded(ByteArrayInputStream("""{"type":"play"}\nnext""".toByteArray())))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOversizedRequestLines() {
        HandoffProtocolV2.readLineBounded(ByteArrayInputStream(ByteArray(HandoffProtocolV2.MAX_LINE_BYTES + 1) { 'x'.code.toByte() }))
    }

    @Test
    fun validatesTargetEpisodeAndPosition() {
        assertNull(HandoffProtocolV2.validatePlayRequest(1, "play", "id", "tv-id", "tv-id", "series-1", 1, 0L))
        assertTrue(HandoffProtocolV2.validatePlayRequest(1, "play", "id", "other", "tv-id", "series-1", 1, 0L) != null)
        assertTrue(HandoffProtocolV2.validatePlayRequest(1, "play", "id", "tv-id", "tv-id", "series-1", 0, 0L) != null)
        assertTrue(HandoffProtocolV2.validatePlayRequest(1, "play", "id", "tv-id", "tv-id", "series-1", 1, Long.MAX_VALUE) != null)
    }

    @Test
    fun playAcknowledgementNeedsActualPlayingState() {
        assertTrue(HandoffProtocolV2.acceptedPlaying(true, "playing"))
        assertFalse(HandoffProtocolV2.acceptedPlaying(true, "accepted"))
        assertFalse(HandoffProtocolV2.acceptedPlaying(false, "playing"))
    }
}
