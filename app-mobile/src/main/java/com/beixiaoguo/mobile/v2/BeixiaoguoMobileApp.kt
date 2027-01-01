package com.beixiaoguo.mobile.v2

import android.app.Application
import android.os.Build
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.ImageDecoderDecoder
import coil.memory.MemoryCache
import com.beixiaoguo.domain.v2.CoreCatalogV2
import com.beixiaoguo.domain.v2.FollowUpScannerV2
import com.beixiaoguo.domain.v2.FollowUpStoreV2
import com.beixiaoguo.domain.v2.LibraryStoreV2
import com.beixiaoguo.ffi.v2.CoreV2ClientProvider
import com.beixiaoguo.ffi.v2.CoreV2Gateway
import com.beixiaoguo.player.v2.DebugCrashRecorderV2
import com.beixiaoguo.player.v2.DualPlayerPool
import com.beixiaoguo.player.v2.MediaSessionNavigationDelegateV2
import com.beixiaoguo.player.v2.PlaybackOrchestrator
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

class BeixiaoguoMobileApp : Application(), ImageLoaderFactory {
    companion object {
        const val DIAGNOSTICS_PREFS_NAME = "beixiaoguo-v2-diagnostics"
        const val KEY_CRASH_MEMORY_DIAGNOSTICS = "crash_memory_diagnostics_enabled"
    }
    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            // Keep artwork bitmaps from competing with ExoPlayer's Java-heap budget.
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizeBytes(24 * 1024 * 1024)
                    .build()
            }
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
    val followUpStore: FollowUpStoreV2 by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        FollowUpStoreV2(File(filesDir, "follow-ups-v2.json"), parentScope = libraryScope)
    }
    val followUpScanner: FollowUpScannerV2 by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        FollowUpScannerV2(catalog, followUpStore)
    }
    val sessionStore: MobileSessionStoreV2 by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        MobileSessionStoreV2(File(filesDir, "session-v2.json"), scope = libraryScope)
    }
    @Volatile var mediaNavigationDelegate: MediaSessionNavigationDelegateV2? = null
    @Volatile var onMediaNavigationStateChanged: (() -> Unit)? = null

    override fun onCreate() {
        super.onCreate()
        // Opt-in local recording; OFF by default to avoid background samples and diagnostic writes.
        val crashDiagnosticsEnabled = getSharedPreferences(DIAGNOSTICS_PREFS_NAME, MODE_PRIVATE)
            .getBoolean(KEY_CRASH_MEMORY_DIAGNOSTICS, false)
        if (crashDiagnosticsEnabled) DebugCrashRecorderV2.install(this, enable = true)
        libraryScope.launch {
            // Corrupt/old local data must not prevent startup; the store still remains usable.
            runCatching { libraryStore.restore() }
            runCatching { followUpStore.restore() }
            runCatching { followUpStore.syncWithLibraryRecords(libraryStore.records.value) }
            libraryReady.complete(Unit)
            // Keep FollowUpStoreV2 synced on every UI toggle and runtime backup import.
            libraryStore.records.collect { records ->
                runCatching { followUpStore.syncWithLibraryRecords(records) }
            }
        }
    }

    suspend fun awaitLibraryReady() {
        libraryReady.await()
    }

    suspend fun flushLibrary() {
        awaitLibraryReady()
        libraryStore.flushNow()
        followUpStore.flushNow()
    }

    override fun onTerminate() {
        runCatching { playerPool.close() }
        runCatching { coreClients.close() }
        super.onTerminate()
    }
}
