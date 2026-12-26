package com.beixiaoguo.player.v2

import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Shared HTTP/1.1 Keep-Alive client for Media3's Core loopback URLs and direct HTTPS.
 * Core remains the only byte/range cache; this client does not buffer media bodies.
 */
object LoopbackOkHttpFactory {
    private val pool = ConnectionPool(8, 2, TimeUnit.MINUTES)

    val client: OkHttpClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        OkHttpClient.Builder()
            .connectionPool(pool)
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    fun evictIdleConnections() {
        pool.evictAll()
    }
}
