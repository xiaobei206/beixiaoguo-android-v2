package com.beixiaoguo.player.v2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackLabConfigV2Test {
    @Test
    fun dualRelaySurvivesNormalizationAndJsonRoundTrip() {
        val config = PlaybackLabConfig(
            transitionModeId = EpisodeTransitionMode.DUAL_RELAY.id,
            relayLeadSeconds = 18,
            relayHandoffLeadMs = 180,
            relayPrerenderFirstFrame = true,
        ).normalized()

        val restored = PlaybackLabConfig.fromJson(config.toJson())

        assertEquals(EpisodeTransitionMode.DUAL_RELAY.id, restored.transitionModeId)
        assertEquals(18, restored.relayLeadSeconds)
        assertEquals(180, restored.relayHandoffLeadMs)
        assertTrue(restored.relayPrerenderFirstFrame)
    }

    @Test
    fun preferredQualityIsPersistedPerConfigAndBlankMeansAutomatic() {
        val wifi = PlaybackLabConfig(preferredVariantLabel = "1080p")
        val mobile = PlaybackLabConfig(preferredVariantLabel = "720p")
        val restoredWifi = PlaybackLabConfig.fromJson(wifi.toJson())
        val restoredMobile = PlaybackLabConfig.fromJson(mobile.toJson())
        val automatic = PlaybackLabConfig.fromJson(PlaybackLabConfig().toJson())

        assertEquals("1080p", restoredWifi.preferredVariantLabel)
        assertEquals("720p", restoredMobile.preferredVariantLabel)
        assertEquals("", automatic.preferredVariantLabel)
    }
}
