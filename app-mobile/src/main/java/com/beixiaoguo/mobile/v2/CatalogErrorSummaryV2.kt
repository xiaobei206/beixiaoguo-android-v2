package com.beixiaoguo.mobile.v2

/**
 * A compact, redacted summary for user-visible catalog failures.
 * Keep Core's operation/stage classification, but never surface request URLs,
 * cookie values, auth material, signatures, or arbitrary multi-line payloads.
 */
internal fun safeCatalogFailureSummary(error: Throwable): String {
    val chain = generateSequence(error) { it.cause }.take(8).toList()
    val raw = chain.asSequence()
        .mapNotNull { it.message?.trim()?.takeIf(String::isNotEmpty) }
        .firstOrNull { it.contains("native_http", ignoreCase = true) || it.contains("beixiaoguo:", ignoreCase = true) }
        ?: chain.asSequence().mapNotNull { it.message?.trim()?.takeIf(String::isNotEmpty) }.firstOrNull()
        .orEmpty()
    val sanitized = raw
        .replace(Regex("(?i)https?://[^\\s\\]\\[),;]+"), "[地址已隐藏]")
        .replace(Regex("(?i)(cookie|authorization|token|signature|key)\\s*[:=]\\s*[^\\s,;&]+")) {
            "${it.groupValues[1]}=[已隐藏]"
        }
        .replace(Regex("[\\r\\n\\t]+"), " ")
        .replace(Regex("\\s{2,}"), " ")
        .trim()
        .removePrefix("beixiaoguo:")
        .trim()
        .take(160)
    return sanitized.ifBlank { error.javaClass.simpleName.take(80) }
}
