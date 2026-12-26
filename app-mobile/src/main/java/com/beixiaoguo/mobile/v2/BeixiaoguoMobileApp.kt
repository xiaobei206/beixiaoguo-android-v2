package com.beixiaoguo.mobile.v2

import android.app.Application
import com.beixiaoguo.domain.v2.CoreCatalogV2
import com.beixiaoguo.ffi.v2.CoreV2ClientProvider
import com.beixiaoguo.ffi.v2.CoreV2Gateway
import com.beixiaoguo.player.v2.DualPlayerPool
import com.beixiaoguo.player.v2.PlaybackOrchestrator

class BeixiaoguoMobileApp : Application() {
    val coreClients: CoreV2ClientProvider by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        CoreV2ClientProvider(applicationContext)
    }
    val coreGateway: CoreV2Gateway by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        CoreV2Gateway(coreClients)
    }
    val catalog: CoreCatalogV2 by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        CoreCatalogV2(coreGateway)
    }
    val playbackOrchestrator: PlaybackOrchestrator by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        PlaybackOrchestrator(coreGateway)
    }
    val playerPool: DualPlayerPool by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        DualPlayerPool(applicationContext, enableDualCore = true)
    }

    override fun onTerminate() {
        runCatching { playerPool.close() }
        runCatching { coreClients.close() }
        super.onTerminate()
    }
}
