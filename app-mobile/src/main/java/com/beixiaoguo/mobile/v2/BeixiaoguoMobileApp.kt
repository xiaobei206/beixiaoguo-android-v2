package com.beixiaoguo.mobile.v2

import android.app.Application
import android.os.Build
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.ImageDecoderDecoder
import com.beixiaoguo.domain.v2.CoreCatalogV2
import com.beixiaoguo.domain.v2.LibraryStoreV2
import com.beixiaoguo.ffi.v2.CoreV2ClientProvider
import com.beixiaoguo.ffi.v2.CoreV2Gateway
import com.beixiaoguo.player.v2.DualPlayerPool
import com.beixiaoguo.player.v2.PlaybackOrchestrator
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

class BeixiaoguoMobileApp : Application(), ImageLoaderFactory {
    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .components {
                // Use Android's modern decoder for HEIC/AVIF-capable images on API 28+.
                if (Build.VERSION.SDK_INT >= 28) add(ImageDecoderDecoder.Factory())
            }
            .build()

    private val libraryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val libraryReady = CompletableDeferred<Unit>()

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
    val libraryStore: LibraryStoreV2 by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        LibraryStoreV2(File(filesDir, "library-v2.json"), parentScope = libraryScope)
    }

    override fun onCreate() {
        super.onCreate()
        libraryScope.launch {
            // Corrupt/old local data must not prevent startup; the store still remains usable.
            runCatching { libraryStore.restore() }
            libraryReady.complete(Unit)
        }
    }

    suspend fun awaitLibraryReady() {
        libraryReady.await()
    }

    suspend fun flushLibrary() {
        awaitLibraryReady()
        libraryStore.flushNow()
    }

    override fun onTerminate() {
        runCatching { playerPool.close() }
        runCatching { coreClients.close() }
        super.onTerminate()
    }
}
