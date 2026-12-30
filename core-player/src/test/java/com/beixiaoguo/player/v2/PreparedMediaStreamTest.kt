package com.beixiaoguo.player.v2

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PreparedMediaStreamTest {
    @Test
    fun diagnosticsDoNotExposeProxyCapabilityUrl() {
        val stream = PreparedMediaStream(
            episodeId = "ep-1",
            streamId = "stream-9",
            playbackUrl = "http://127.0.0.1:48011/v1/media/capability/secret-token",
            isProtected = true,
            definition = "1080p",
            codec = "h264",
            width = 1080,
            height = 1920,
            durationMs = 60_000L,
            resolvedAtMs = 1L,
        )
        assertFalse(stream.toString().contains("secret-token"))
        assertFalse(stream.toString().contains("127.0.0.1"))
        assertTrue(stream.toString().contains("[REDACTED]"))
    }

    @Test
    fun replacementInheritsTheExistingWorkAndEpisodeCacheScope() {
        val current = PreparedMediaStream(
            episodeId = "ep-1", streamId = "current",
            playbackUrl = "http://127.0.0.1:48011/current", isProtected = true,
            definition = "1080p", codec = "hevc", width = 1080, height = 1920,
            durationMs = 60_000L, resolvedAtMs = 1L,
        ).apply { setCacheScope("work-7", 4) }
        val replacement = PreparedMediaStream(
            episodeId = "ep-1", streamId = "replacement",
            playbackUrl = "http://127.0.0.1:48011/replacement", isProtected = true,
            definition = "1080p", codec = "h264", width = 1080, height = 1920,
            durationMs = 60_000L, resolvedAtMs = 2L,
        )
        replacement.inheritCacheScopeFrom(current)
        assertTrue(replacement.cacheScopeKey.startsWith("work-7#4|"))
    }
}
