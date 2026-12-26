package com.beixiaoguo.ffi.v2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreV2ContractTest {
    @Test
    fun usesCapabilityPathOnlyWhenCoreActuallyReturnsIt() {
        val registration = ProxyStreamRegistration.fromJson(
            """{"stream_id":"s7","url":"http://127.0.0.1:4123/v1/media/s7","path_token_url":"http://127.0.0.1:4123/v1/media/capability/s7","reused":true,"active_streams":2}""",
            requirePathTokenUrl = true,
        )
        assertEquals("s7", registration.streamId)
        assertTrue(registration.usesPathToken)
        assertTrue(registration.playbackUrl.contains("/v1/media/capability/s7"))
        assertTrue(registration.reused)
        assertEquals(2, registration.activeStreams)
    }

    @Test
    fun failsClosedWhenRequestedCapabilityUrlIsMissing() {
        val failure = runCatching {
            ProxyStreamRegistration.fromJson(
                """{"stream_id":"s1","url":"http://127.0.0.1:4123/v1/media/s1"}""",
                requirePathTokenUrl = true,
            )
        }.exceptionOrNull()
        assertTrue(failure is IllegalStateException)
    }

    @Test
    fun canRepresentNonTokenizedLoopbackUrlWithoutLeakingUpstreamUrl() {
        val registration = ProxyStreamRegistration.fromJson(
            """{"stream_id":"s2","url":"http://127.0.0.1:4123/v1/media/s2","reused":false,"active_streams":1}""",
            requirePathTokenUrl = false,
        )
        assertFalse(registration.usesPathToken)
        assertEquals("http://127.0.0.1:4123/v1/media/s2", registration.playbackUrl)
    }
}
