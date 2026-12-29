package com.beixiaoguo.mobile.v2.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogErrorSummaryV2Test {
    @Test
    fun keepsActionableCoreErrorDetails() {
        val summary = safeCatalogFailureSummary(
            IllegalStateException("invalid_argument: Missing required string options_json.")
        )

        assertTrue(summary.contains("IllegalStateException"))
        assertTrue(summary.contains("options_json"))
    }

    @Test
    fun redactsUrlsAndCredentialValuesFromErrorDetails() {
        val summary = safeCatalogFailureSummary(
            IllegalStateException(
                "request failed at https://api.example.invalid/path?token=secret123 " +
                    "authorization=Bearer secret456 cookie=session789"
            )
        )

        assertFalse(summary.contains("https://"))
        assertFalse(summary.contains("secret123"))
        assertFalse(summary.contains("secret456"))
        assertFalse(summary.contains("session789"))
        assertTrue(summary.contains("[链接已隐藏]"))
        assertTrue(summary.contains("[已隐藏]"))
    }
}
