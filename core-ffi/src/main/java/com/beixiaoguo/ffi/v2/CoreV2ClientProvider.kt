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

    @Synchronized
    fun getClient(): BeixiaoguoClient {
        client?.let { return it }
        check(BeixiaoguoClient.ABI_VERSION == EXPECTED_ABI_VERSION) {
            "Unexpected Rust Core ABI version."
        }
        return BeixiaoguoClient.newClient(
            buildDeviceJson(),
            "",
            DEFAULT_CLIENT_CONFIG_JSON,
        ).also { client = it }
    }

    @Synchronized
    override fun close() {
        val previous = client
        client = null
        previous?.close()
    }

    private fun buildDeviceJson(): String {
        val metrics = appContext.resources.displayMetrics
        return JSONObject()
            .put("brand", Build.BRAND.orEmpty().take(80))
            .put("model", Build.MODEL.orEmpty().take(120))
            .put("os_version", Build.VERSION.RELEASE.orEmpty().take(40))
            .put("os_api", Build.VERSION.SDK_INT)
            .put("build", Build.DISPLAY.orEmpty().take(120))
            .put("rom_version", "")
            .put("resolution", "${metrics.widthPixels}*${metrics.heightPixels}")
            .put("dpi", metrics.densityDpi)
            .put("channel", "android-v2")
            .toString()
    }

    companion object {
        const val EXPECTED_ABI_VERSION: Long = 2L

        // These are real fields accepted by the pinned Core V2 ClientConfig.
        // Foreground playback + 2-3 prewarms do not need the native maximum of 64.
        internal const val DEFAULT_CLIENT_CONFIG_JSON =
            """{"max_concurrent_operations":24,"max_concurrent_requests":12,"connect_timeout_ms":5000,"request_timeout_ms":15000}"""
    }
}
