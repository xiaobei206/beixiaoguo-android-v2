package com.beixiaoguo.player.v2

import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [35])
class LivePlaybackMetricsV2Test {
    @Test
    fun preserveDecoderRetainsDecoderIdentityButResetsEpisodeCounters() {
        LivePlaybackMetricsV2.beginEpisode("preserve-decoder-test-old")
        LivePlaybackMetricsV2.onDecoderInitialized("c2.android.avc.decoder")
        LivePlaybackMetricsV2.onPlaybackStateChanged(Player.STATE_READY)
        LivePlaybackMetricsV2.onPlaybackStateChanged(Player.STATE_BUFFERING)
        LivePlaybackMetricsV2.onDroppedVideoFrames(7)
        val before = LivePlaybackMetricsV2.snapshot()
        assertEquals(1, before.rebufferCount)
        assertEquals(7L, before.droppedFrames)

        LivePlaybackMetricsV2.beginEpisode("preserve-decoder-test-new", preserveDecoder = true)
        val after = LivePlaybackMetricsV2.snapshot()
        assertEquals(before.decoderName, after.decoderName)
        assertEquals(before.decoderHardware, after.decoderHardware)
        assertEquals(0L, after.droppedFrames)
        assertEquals(0, after.rebufferCount)
    }
}
