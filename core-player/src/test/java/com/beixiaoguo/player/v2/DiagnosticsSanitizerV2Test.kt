package com.beixiaoguo.player.v2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticsSanitizerV2Test {
    @Test
    fun redactsUrlTokensAndHeadersWhilePreservingCounters() {
        val raw = """{
            "active_streams": 2,
            "range_cache_bytes": 524288,
            "range_cache_hits": 14,
            "streams": [{
                "stream_id": "s1",
                "path_token_url": "http://127.0.0.1:4123/cap/secret",
                "upstream_url": "https://cdn.example/a.mp4?sign=xyz",
                "request_headers": {"Authorization": "Bearer secret-value"},
                "note": "https://leak.example/x"
            }]
        }"""
        val sanitized = DiagnosticsSanitizerV2.sanitizeJsonObject(raw)
        val text = sanitized.toString()

        assertEquals(2, sanitized.getInt("active_streams"))
        assertEquals(524288, sanitized.getInt("range_cache_bytes"))
        assertEquals(14, sanitized.getInt("range_cache_hits"))
        assertFalse(text.contains("127.0.0.1"))
        assertFalse(text.contains("cdn.example"))
        assertFalse(text.contains("leak.example"))
        assertFalse(text.contains("secret-value"))
        assertTrue(text.contains("[REDACTED]"))
    }

    @Test
    fun preservesCencStateBooleansButStillRedactsStringKeyValues() {
        val sanitized = DiagnosticsSanitizerV2.sanitizeJsonObject(
            """{"cenc_key_registered":true,"cenc_index_ready":false,"cenc_key":"secret-material","cenc_key_registered_text":"true"}"""
        )

        assertEquals(true, sanitized.getBoolean("cenc_key_registered"))
        assertEquals(false, sanitized.getBoolean("cenc_index_ready"))
        assertEquals("[REDACTED]", sanitized.getString("cenc_key"))
        assertEquals("[REDACTED]", sanitized.getString("cenc_key_registered_text"))
    }

    @Test
    fun malformedAndBlankPayloadsDoNotEchoRawText() {
        assertEquals("unparsed", DiagnosticsSanitizerV2.sanitizeJsonObject("apiKey=very-secret").getString("status"))
        assertEquals("unavailable", DiagnosticsSanitizerV2.sanitizeJsonObject("").getString("status"))
    }
}
