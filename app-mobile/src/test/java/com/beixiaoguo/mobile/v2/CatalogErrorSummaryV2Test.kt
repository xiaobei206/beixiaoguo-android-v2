package com.beixiaoguo.mobile.v2

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogErrorSummaryV2Test {
    @Test
    fun redactsUrlsBearerTokensAndKeyMaterial() {
        val message = "native_http request failed https://private.example/path?sig=url-secret Bearer token-secret key_material=material-secret"
        val summary = safeCatalogFailureSummary(IllegalStateException(message))

        assertTrue(summary.contains("[链接已隐藏]"))
        assertTrue(summary.contains("Bearer [已隐藏]"))
        assertTrue(summary.contains("key_material=[已隐藏]"))
        assertFalse(summary.contains("private.example"))
        assertFalse(summary.contains("token-secret"))
        assertFalse(summary.contains("material-secret"))
    }
}
