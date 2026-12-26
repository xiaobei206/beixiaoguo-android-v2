package com.beixiaoguo.mobile.v2

import android.app.Application
import com.beixiaoguo.ffi.v2.CoreV2ClientProvider
import com.beixiaoguo.ffi.v2.CoreV2Gateway

class BeixiaoguoMobileApp : Application() {
    val coreClients: CoreV2ClientProvider by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        CoreV2ClientProvider(applicationContext)
    }

    val coreGateway: CoreV2Gateway by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        CoreV2Gateway(coreClients)
    }

    override fun onTerminate() {
        runCatching { coreClients.close() }
        super.onTerminate()
    }
}
