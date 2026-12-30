package com.beixiaoguo.ffi.v2

import android.content.Context
import android.os.Build
import com.beixiaoguo.core.BeixiaoguoClient
import org.json.JSONObject

/**
 * One process-lifetime ABI v2 client. Production networking is Rust-owned;
 * this class does not provide JVM HTTP callbacks or expose native secrets.
 */
class CoreV2ClientProvider(context: Context) : AutoCloseable {
    private val appContext = context.applicationContext
    private var client: BeixiaoguoClient? = null
    private val profilePreferences by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        appContext.getSharedPreferences(PROFILE_PREFERENCES, Context.MODE_PRIVATE)
    }

    @Synchronized
    fun getClient(): BeixiaoguoClient {
        client?.let { return it }
        check(BeixiaoguoClient.ABI_VERSION == EXPECTED_ABI_VERSION) {
            "Unexpected Rust Core ABI version."
        }
        val profileJson = profilePreferences.getString(PROFILE_JSON_KEY, "").orEmpty()
        val created = BeixiaoguoClient.newClient(
            buildDeviceJson(),
            profileJson,
            DEFAULT_CLIENT_CONFIG_JSON,
        )
        return try {
            // Core owns activation and all network work; Kotlin only persists its opaque profile JSON.
            created.ensureActiveDevice()
            persistProfile(created.profileJSON())
            client = created
            created
        } catch (error: Exception) {
            runCatching { created.close() }
            throw error
        }
    }

    /** Replace the anonymous device profile using the Core's real ABI v2 operation. */
    @Synchronized
    fun replaceAnonymousDeviceProfile(): String {
        val active = getClient()
        val result = active.replaceDeviceProfile()
        active.ensureActiveDevice()
        persistProfile(active.profileJSON())
        return result
    }

    private fun persistProfile(raw: String) {
        if (raw.isBlank()) return
        // Keep the Core-owned profile opaque; reject malformed responses and never log the content.
        if (runCatching { JSONObject(raw) }.isSuccess) {
            profilePreferences.edit().putString(PROFILE_JSON_KEY, raw).apply()
        }
    }

    @Synchronized
    override fun close() {
        val previous = client
        client = null
        previous?.close()
    }

    private fun sanitizeDescriptorField(raw: String?, fallback: String, maxLen: Int): String {
        val cleaned = raw.orEmpty()
            .filter { ch -> !Character.isISOControl(ch) && ch != ';' && ch != '(' && ch != ')' }
            .trim()
            .take(maxLen)
        return cleaned.ifBlank { fallback }
    }

    private fun buildDeviceJson(): String {
        val metrics = appContext.resources.displayMetrics
        val width = metrics.widthPixels.coerceAtLeast(1)
        val height = metrics.heightPixels.coerceAtLeast(1)
        return JSONObject()
            .put("brand", sanitizeDescriptorField(Build.BRAND, "Android", 80))
            .put("model", sanitizeDescriptorField(Build.MODEL, "AndroidDevice", 120))
            .put("os_version", sanitizeDescriptorField(Build.VERSION.RELEASE, "14", 40))
            .put("os_api", Build.VERSION.SDK_INT.coerceAtLeast(24))
            .put("build", sanitizeDescriptorField(Build.DISPLAY, "RELEASE", 120))
            .put("rom_version", "")
            .put("resolution", "${width}*${height}")
            .put("dpi", metrics.densityDpi.coerceAtLeast(120))
            .put("channel", "android-v2")
            .toString()
    }

    companion object {
        const val EXPECTED_ABI_VERSION: Long = 2L
        private const val PROFILE_PREFERENCES = "beixiaoguo-core-v2-private-profile"
        private const val PROFILE_JSON_KEY = "profile_json"

        // These are real fields accepted by the pinned Core V2 ClientConfig.
        // Foreground playback + 2-3 prewarms do not need the native maximum of 64.
        internal const val DEFAULT_CLIENT_CONFIG_JSON =
            """{"max_concurrent_operations":24,"max_concurrent_requests":12,"connect_timeout_ms":5000,"request_timeout_ms":15000}"""
    }
}
