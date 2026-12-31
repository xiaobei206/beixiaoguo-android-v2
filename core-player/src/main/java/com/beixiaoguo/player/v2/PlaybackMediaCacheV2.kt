@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.beixiaoguo.player.v2
import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.net.Uri
import android.os.SystemClock
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSink
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheKeyFactory
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.SimpleCache
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.TreeSet
import java.util.concurrent.atomic.AtomicLong

/**
 * Bounded playback byte caches adapted for the V2 Core-owned loopback data plane.
 *
 * RAM caching supports clear and protected Core streams under the active work/episode/quality
 * scope. Disk caching only applies to non-protected clear media; protected/CENC streams bypass
 * SimpleCache even when they use the same loopback transport. Credential-bearing direct HTTPS
 * requests are rejected. Persistent keys are canonical hashes/scoped identities, never raw URLs.
 *
 * ON_DEMAND enables disk writes only during a short network recovery window; ACTIVE allows
 * eligible clear media; OFF always bypasses SimpleCache.
 */
internal fun canPrefetchWholeResource(declaredLength: Long, availableBudgetBytes: Long): Boolean =
    declaredLength > 0L &&
        declaredLength != C.LENGTH_UNSET.toLong() &&
        availableBudgetBytes > 0L &&
        declaredLength <= availableBudgetBytes

internal fun shouldDeferProtectedProxy(
    hasCachedStartBytes: Boolean,
    ramCacheEnabled: Boolean,
    transitionModeId: String,
): Boolean = hasCachedStartBytes && ramCacheEnabled && transitionModeId == "instant_ram"

/** Protected/CENC bytes are never eligible for persistent cache, regardless of transport or mode. */
internal fun canWriteMediaToDisk(isProtected: Boolean, diskCachingEnabled: Boolean): Boolean =
    !isProtected && diskCachingEnabled

internal class PlaybackMediaCacheV2(context: Context) : ComponentCallbacks2 {
    private val appContext = context.applicationContext
    private val activityManager = appContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    @Volatile private var deviceTotalMemoryBytes = 0L
    @Volatile private var deviceAvailableMemoryBytes = 0L
    @Volatile private var ramBudgetInitialized = false
    companion object {
        private const val MIB = 1024L * 1024L
        private const val DISK_FRAGMENT_BYTES = 4L * MIB
        private const val MAX_FEED_WORK_IDS = 256
        private const val ON_DEMAND_WINDOW_MS = 5 * 60 * 1000L
        private val transientQueryParameters = setOf(
            "token", "access_token", "refresh_token", "signature", "sign", "sig",
            "expires", "expire", "auth", "auth_key", "authorization", "credential",
            "security-token", "hdnea", "__gda__",
            "x-amz-signature", "x-amz-expires", "x-amz-credential", "x-amz-date", "x-amz-security-token",
            "x-oss-signature", "x-oss-expires", "x-oss-credential", "x-oss-date", "x-oss-security-token",
            "x-tos-signature", "x-tos-expires", "x-tos-credential", "x-tos-date", "x-tos-security-token",
            "x-goog-signature", "x-goog-expires", "x-goog-credential", "x-goog-date", "x-goog-security-token"
        )
        private val credentialHeaderNames = setOf(
            "authorization", "cookie", "proxy-authorization", "x-bxg-capability", "x-api-key"
        )
    }

    private val directory = File(context.applicationContext.cacheDir, "beixiaoguo-clear-media")
    private val diskCacheLock = Any()
    @Volatile private var config = PlaybackLabConfig()
    @Volatile private var diskWriteUntilElapsedMs = 0L
    @Volatile private var diskError = ""
    private val diskHitBytes = AtomicLong()
    private val networkBytes = AtomicLong()
    private val prefetchedBytes = AtomicLong()
    private val ramCache = RamByteCache()
    @Volatile private var activeScopeWorkId = ""
    @Volatile private var activeScopeIndex = -1
    @Volatile private var feedWindowWorkIds: Set<String> = emptySet()
    private val evictor = AdaptiveCacheEvictor(config.diskLimitMiB.toLong() * MIB)
    // Initialization and direct directory cleanup are serialized by diskCacheLock.
    // Stats readers use a volatile reference and never wait on this lock, which can be held
    // during SimpleCache directory scans or deletion.
    @Volatile private var initializedDiskCache: SimpleCache? = null
    private val cacheDelegate = lazy(LazyThreadSafetyMode.NONE) {
        directory.mkdirs()
        SimpleCache(directory, evictor).also { initializedDiskCache = it }
    }

    init {
        appContext.registerComponentCallbacks(this)
    }

    override fun onConfigurationChanged(newConfig: Configuration) = Unit

    override fun onLowMemory() {
        ramCache.trimToBudget(0L)
    }

    override fun onTrimMemory(level: Int) {
        val allocated=ramCache.snapshot().allocatedBytes
        when(level){
            ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN, ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE -> Unit
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW,ComponentCallbacks2.TRIM_MEMORY_BACKGROUND,ComponentCallbacks2.TRIM_MEMORY_MODERATE->ramCache.trimToBudget(allocated/2L)
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL,ComponentCallbacks2.TRIM_MEMORY_COMPLETE->ramCache.trimToBudget(0L)
            else->Unit
        }
    }

    fun notePrefetchedBytes(bytes: Long) {
        if (bytes > 0L) prefetchedBytes.addAndGet(bytes)
    }

    private val networkCounter = object : TransferListener {
        override fun onTransferInitializing(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
        override fun onTransferStart(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
        override fun onTransferEnd(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
        override fun onBytesTransferred(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean, bytesTransferred: Int) {
            if (isNetwork && bytesTransferred > 0) networkBytes.addAndGet(bytesTransferred.toLong())
        }
    }

    fun configure(next: PlaybackLabConfig) {
        val normalized = next.normalized()
        val engineChanged = config.cacheEngine != normalized.cacheEngine
        config = normalized
        evictor.updateMaxBytes(if (config.cacheEngine == CacheEngineMode.DIRECT_RAM) config.diskLimitMiB.toLong() * MIB else 0L)
        if (config.cacheEngine == CacheEngineMode.CORE_DIRECT || engineChanged) {
            // configure(0) clears all Kotlin off-heap chunks. Core-direct must never
            // retain or serve a second copy of the stream in this process-local cache.
            ramCache.configure(0L)
        }
        refreshRamBudget(forceApply = true)
        if (config.cacheEngine == CacheEngineMode.DIRECT_RAM && activeScopeWorkId.isNotBlank() && activeScopeIndex >= 0) {
            ramCache.setActiveEpisode(activeScopeWorkId, activeScopeIndex, config.backCacheEpisodes, effectiveForwardCacheEpisodes())
        }
    }

    fun setActiveEpisode(workId:String,episodeIndex:Int,backCacheEpisodes:Int,forwardCacheEpisodes:Int=effectiveForwardCacheEpisodes()){
        activeScopeWorkId=workId;activeScopeIndex=episodeIndex
        // Queue transitions must not do memory-service Binder IPC on the main thread.
        if (Looper.myLooper() != Looper.getMainLooper()) refreshRamBudget()
        ramCache.setActiveEpisode(workId,episodeIndex,backCacheEpisodes,forwardCacheEpisodes)
    }
    fun setCrossSeasonWorkId(anchorWorkId: String, nextSeasonWorkId: String) {
        ramCache.setCrossSeasonWorkId(anchorWorkId, nextSeasonWorkId)
    }
    fun setFeedWindow(keepWorkIds: Set<String>, unlimitedBack: Boolean) {
        val valid = keepWorkIds.filterTo(LinkedHashSet()) { it.isNotBlank() }
        feedWindowWorkIds = if (unlimitedBack) {
            (feedWindowWorkIds + valid).toList().takeLast(MAX_FEED_WORK_IDS).toCollection(LinkedHashSet())
        } else {
            valid.toList().takeLast(MAX_FEED_WORK_IDS).toCollection(LinkedHashSet())
        }
        refreshRamBudget()
        ramCache.setFeedWindow(feedWindowWorkIds, unlimitedBack)
    }
    fun clearFeedWindow(){
        feedWindowWorkIds=emptySet()
        ramCache.clearFeedWindow()
    }
    private fun effectiveForwardCacheEpisodes() = maxOf(
        config.resourceDepth,
        if (config.mediaPrefetchEnabled) config.resourceDepth + config.mediaPrefetchDepth else 0,
        if (config.homeFeedPrewarmEnabled) config.resourceDepth + config.homeFeedBodyDepth else 0,
        config.homeFeedBufferCount,
    ).coerceIn(0, 70)
    private fun refreshRamBudget(forceApply:Boolean=false){
        val info=ActivityManager.MemoryInfo();activityManager.getMemoryInfo(info)
        deviceTotalMemoryBytes=info.totalMem.coerceAtLeast(0L);deviceAvailableMemoryBytes=info.availMem.coerceAtLeast(0L)
        val effective=computeEffectiveRamBudgetBytes(config.ramLimitMiB.toLong()*MIB,deviceTotalMemoryBytes,deviceAvailableMemoryBytes,config.ramCacheEnabled)
        ramBudgetInitialized = true
        if(forceApply||effective!=ramCache.effectiveBudgetBytes())ramCache.configure(effective)
    }
    fun isProtectedResourceFullyCached(scopeKey:String)=ramCache.isFullyCached("cenc-loopback:$scopeKey",scopeKey)
    fun isEpisodeFullyCached(workId: String, episodeIndex: Int): Boolean =
        config.cacheEngine == CacheEngineMode.DIRECT_RAM && config.ramCacheEnabled &&
            ramCache.isEpisodeFullyCached(workId, episodeIndex)
    fun hasProtectedStartBytes(scopeKey:String)=ramCache.hasCoveredByte("cenc-loopback:$scopeKey",scopeKey,0L)
    fun hasClearStartBytes(sourceUrl: String, scopeKey: String): Boolean =
        ramCache.hasCoveredByte(playbackResourceKey(sourceUrl, false, scopeKey, ::canonicalCacheKey), scopeKey, 0L)

    /** Feed cover suppression must only trust data held in the active DirectRAM cache. */
    fun hasCachedWorkStartBytes(workId: String): Boolean =
        workId.isNotBlank() &&
            config.cacheEngine == CacheEngineMode.DIRECT_RAM &&
            config.ramCacheEnabled &&
            ramCache.countWorksWithStartBytes(setOf(workId)) > 0

    fun availableRamBudgetBytes(): Long {
        refreshRamBudget()
        val snapshot = ramCache.snapshot()
        return (snapshot.effectiveBudgetBytes - snapshot.allocatedBytes).coerceAtLeast(0L)
    }

    /** Prefetch a bounded prefix into off-heap RAM only. Protected streams must be Core loopback. */
    @OptIn(InternalCoroutinesApi::class)
    suspend fun prefetchRamPrefix(
        sourceUrl: String,
        scopeKey: String,
        maxBytes: Long,
        protected: Boolean,
        headers: Map<String, String>,
    ): Long = withContext(Dispatchers.IO) {
        refreshRamBudget()
        if (!config.ramCacheEnabled || scopeKey.isBlank()) return@withContext 0L
        val resourceKey = playbackResourceKey(sourceUrl, protected, scopeKey, ::canonicalCacheKey)
        if (ramCache.isFullyCached(resourceKey, scopeKey)) return@withContext 0L
        val before = ramCache.snapshot()
        val beforeCachedBytes = before.cachedBytes
        val free = (before.effectiveBudgetBytes - before.allocatedBytes).coerceAtLeast(0L)
        if (free < RamByteCache.DEFAULT_CHUNK_BYTES.toLong()) return@withContext 0L
        if (protected && !isLoopbackHttp(sourceUrl)) return@withContext 0L
        if (!protected && (
                (!sourceUrl.startsWith("https://", ignoreCase = true) && !isLoopbackHttp(sourceUrl)) ||
                    headers.keys.any { it.lowercase() in credentialHeaderNames }
            )
        ) return@withContext 0L

        val requestLimit = if (maxBytes > 0L) minOf(maxBytes, free) else free
        if (requestLimit <= 0L) return@withContext 0L
        val upstreamFactory = DefaultDataSource.Factory(
            appContext,
            androidx.media3.datasource.okhttp.OkHttpDataSource.Factory(LoopbackOkHttpFactory.client)
                .setDefaultRequestProperties(headers),
        )
        val source = wrap(upstreamFactory, sourceUrl, protected, headers, scopeKey, ramOnly = true).createDataSource()
        val cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion(
            onCancelling = true,
            invokeImmediately = true,
        ) { cause ->
            if (cause != null) runCatching { source.close() }
        }
        try {
            val request = DataSpec.Builder().setUri(Uri.parse(sourceUrl)).apply {
                if (maxBytes > 0L) setLength(requestLimit)
            }.build()
            val declaredLength = source.open(request)
            val cap = if (maxBytes > 0L) {
                requestLimit
            } else {
                when {
                    declaredLength == C.LENGTH_UNSET.toLong() -> minOf(free, 256L * MIB)
                    !canPrefetchWholeResource(declaredLength, free) -> return@withContext 0L
                    else -> declaredLength
                }
            }
            if (cap <= 0L) return@withContext 0L
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            while (total < cap) {
                currentCoroutineContext().ensureActive()
                val read = source.read(buffer, 0, minOf(buffer.size.toLong(), cap - total).toInt())
                if (read == C.RESULT_END_OF_INPUT) break
                if (read > 0) total += read.toLong()
            }
            val newlyCached = (ramCache.snapshot().cachedBytes - beforeCachedBytes).coerceAtLeast(0L)
            if (newlyCached > 0L) notePrefetchedBytes(newlyCached)
            newlyCached
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            currentCoroutineContext().ensureActive()
            0L
        } finally {
            cancelHandle?.dispose()
            runCatching { source.close() }
        }
    }

    /** Export only a contiguous prefix already resident in RAM; no DataSource or network is opened. */
    fun writeCachedPlainHttpsPrefix(sourceUrl: String, scopeKey: String, maxBytes: Long, destination: File): Long {
        if ((!sourceUrl.startsWith("https://", ignoreCase = true) && !isLoopbackHttp(sourceUrl)) ||
            scopeKey.isBlank() || maxBytes <= 0L
        ) return 0L
        destination.parentFile?.mkdirs()
        val resourceKey = playbackResourceKey(sourceUrl, false, scopeKey, ::canonicalCacheKey)
        var position = 0L
        FileOutputStream(destination).use { output ->
            val buffer = ByteArray(64 * 1024)
            while (position < maxBytes) {
                val count = minOf(buffer.size.toLong(), maxBytes - position).toInt()
                val read = ramCache.read(resourceKey, scopeKey, position, buffer, 0, count)
                if (read <= 0) break
                output.write(buffer, 0, read)
                position += read.toLong()
            }
            output.fd.sync()
        }
        if (position <= 0L) destination.delete()
        return position
    }

    /** Import a verified HTTPS starter file back into the bounded direct-buffer cache. */
    fun seedPlainHttpsPrefixFromFile(sourceUrl: String, scopeKey: String, sourceFile: File, maxBytes: Long): Long {
        if ((!sourceUrl.startsWith("https://", ignoreCase = true) && !isLoopbackHttp(sourceUrl)) ||
            scopeKey.isBlank() || !sourceFile.isFile || maxBytes <= 0L || !config.ramCacheEnabled
        ) return 0L
        refreshRamBudget()
        val limit = minOf(sourceFile.length(), maxBytes, availableRamBudgetBytes())
        if (limit <= 0L) return 0L
        val resourceKey = playbackResourceKey(sourceUrl, false, scopeKey, ::canonicalCacheKey)
        var position = 0L
        FileInputStream(sourceFile).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (position < limit) {
                val wanted = minOf(buffer.size.toLong(), limit - position).toInt()
                val read = input.read(buffer, 0, wanted)
                if (read < 0) break
                if (read == 0) continue
                ramCache.put(resourceKey, scopeKey, position, buffer, 0, read)
                position += read.toLong()
            }
        }
        return position
    }


    fun noteNetworkTrouble() {
        if (config.diskMode == DiskCacheMode.ON_DEMAND && config.diskLimitMiB > 0) {
            diskWriteUntilElapsedMs = SystemClock.elapsedRealtime() + ON_DEMAND_WINDOW_MS
        }
    }

    private fun shouldUseDisk(): Boolean =
        config.cacheEngine == CacheEngineMode.DIRECT_RAM &&
        diskError.isBlank() && config.diskLimitMiB > 0 && when (config.diskMode) {
            DiskCacheMode.OFF -> false
            DiskCacheMode.ACTIVE -> true
            DiskCacheMode.ON_DEMAND -> SystemClock.elapsedRealtime() < diskWriteUntilElapsedMs
        }

    private fun eligible(sourceUrl: String, protected: Boolean, headers: Map<String, String>): Boolean {
        if (protected || !sourceUrl.startsWith("https://", ignoreCase = true)) return false
        if (headers.keys.any { it.lowercase() in credentialHeaderNames }) return false
        return true
    }

    /**
     * The returned factory decides on each DataSource creation whether the current lab profile
     * allows disk caching. The factory is lazy so SimpleCache initialization is done by Media3's
     * loading thread, not on the UI thread. Protected loopback requests never enter this path.
     */
    private fun isLoopbackHttp(url: String): Boolean {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        if (!uri.scheme.equals("http", ignoreCase = true)) return false
        return when (uri.host?.lowercase()) {
            "127.0.0.1", "localhost", "::1", "[::1]" -> true
            else -> false
        }
    }

    /**
     * CENC variants are resolved to a Core-owned loopback URL. They may use only this
     * process-local RAM tee; the returned protected factory never reaches SimpleCache.
     * Capability headers are held only by the in-memory upstream instance and are not logged.
     */
    /**
     * Protected playback with an already-warmed start uses a stable RAM key before the
     * per-play Core loopback server starts. This branch is RAM-only and never reaches disk.
     */
    fun wrapProtectedDeferred(upstream: DataSource.Factory, episodeScopeKey: String): DataSource.Factory {
        if (!ramBudgetInitialized) refreshRamBudget()
        val scopeKey = episodeScopeKey.takeIf { it.isNotBlank() } ?: return object : DataSource.Factory {
            override fun createDataSource(): DataSource = upstream.createDataSource().apply {
                addTransferListener(networkCounter)
            }
        }
        val measured = object : DataSource.Factory {
            override fun createDataSource(): DataSource = upstream.createDataSource().apply {
                addTransferListener(networkCounter)
            }
        }
        if (!config.ramCacheEnabled || ramCache.effectiveBudgetBytes() <= 0L) return measured
        return object : DataSource.Factory {
            override fun createDataSource(): DataSource =
                RamCachingDataSource(measured, ramCache, "cenc-loopback:$scopeKey", scopeKey)
        }
    }

    fun wrap(
        upstream: DataSource.Factory, sourceUrl: String, protected: Boolean, headers: Map<String, String>,
        episodeScopeKey: String = "", ramOnly: Boolean = false,
    ): DataSource.Factory {
        if (!ramBudgetInitialized) refreshRamBudget()
        val measuredUpstream = object : DataSource.Factory {
            override fun createDataSource(): DataSource = upstream.createDataSource().apply {
                addTransferListener(networkCounter)
            }
        }
        // V2 registers every media source through Core's loopback proxy. Core already
        // validates the upstream as HTTPS; allow clear (non-CENC) proxy streams into the
        // opt-in cache path, while protected streams remain RAM-only below.
        val clearCoreProxyEligible = !protected && isLoopbackHttp(sourceUrl)
        val directEligible = eligible(sourceUrl, protected, headers) ||
            (ramOnly && !protected && sourceUrl.startsWith("https://", ignoreCase = true)) ||
            clearCoreProxyEligible
        val protectedLoopbackRamEligible = protected && isLoopbackHttp(sourceUrl) &&
            config.ramCacheEnabled && ramCache.effectiveBudgetBytes() > 0L
        if (!directEligible && !protectedLoopbackRamEligible) return measuredUpstream

        val scopeKey = episodeScopeKey.takeIf { it.isNotBlank() } ?: "resource#${canonicalCacheKey(sourceUrl)}"
        val resourceKey = playbackResourceKey(sourceUrl, protected, scopeKey, ::canonicalCacheKey)
        val ramAwareUpstream = object : DataSource.Factory {
            override fun createDataSource(): DataSource =
                if (config.ramCacheEnabled && ramCache.effectiveBudgetBytes() > 0L) {
                    RamCachingDataSource(measuredUpstream, ramCache, resourceKey, scopeKey)
                } else measuredUpstream.createDataSource()
        }

        // Never permit protected loopback bytes, or its headers, into disk/SimpleCache.
        if (!canWriteMediaToDisk(protected, !ramOnly)) return ramAwareUpstream

        return object : DataSource.Factory {
            override fun createDataSource(): DataSource {
                if (!shouldUseDisk()) return ramAwareUpstream.createDataSource()
                return try {
                    val cache = synchronized(diskCacheLock) { cacheDelegate.value }
                    CacheDataSource.Factory()
                        .setCache(cache)
                        .setCacheKeyFactory(CacheKeyFactory { dataSpec ->
                            dataSpec.key ?: if (isLoopbackHttp(dataSpec.uri.toString())) {
                                "core-loopback:$scopeKey"
                            } else {
                                canonicalCacheKey(dataSpec.uri.toString())
                            }
                        })
                        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                        .setUpstreamDataSourceFactory(ramAwareUpstream)
                        .setCacheWriteDataSinkFactory(
                            CacheDataSink.Factory()
                                .setCache(cache)
                                .setFragmentSize(DISK_FRAGMENT_BYTES)
                        )
                        .setEventListener(object : CacheDataSource.EventListener {
                            override fun onCacheIgnored(reason: Int) {
                                if (reason == CacheDataSource.CACHE_IGNORED_REASON_ERROR) {
                                    diskError = "内部存储缓存异常；后续请求已旁路缓存"
                                }
                            }

                            override fun onCachedBytesRead(cacheSizeBytes: Long, cachedBytesRead: Long) {
                                if (cachedBytesRead > 0L) diskHitBytes.addAndGet(cachedBytesRead)
                            }
                        })
                        .createDataSource()
                } catch (error: Exception) {
                    diskError = error.message ?: error.javaClass.simpleName
                    ramAwareUpstream.createDataSource()
                }
            }
        }
    }

    fun snapshot(resourceEntries: Int, resourceBytesEstimate: Long): PlaybackLabStats {
        refreshRamBudget()
        val diskCache = initializedDiskCache
        val initialized = diskCache != null
        val diskUsed = if (diskCache != null) {
            runCatching { diskCache.cacheSpace }.getOrDefault(0L)
        } else 0L
        val status = when {
            diskError.isNotBlank() -> "缓存异常：已回退直读 HTTPS"
            config.diskLimitMiB <= 0 -> "容量为 0：磁盘缓存已停用"
            config.diskMode == DiskCacheMode.OFF -> "已关闭：不读写视频闪存"
            config.diskMode == DiskCacheMode.ACTIVE -> "主动缓存：仅非受保护明文媒体；CENC 始终不写盘"
            SystemClock.elapsedRealtime() < diskWriteUntilElapsedMs -> "按需介入：网络异常恢复窗口已开启"
            else -> "按需待命：网络异常后才启用；受保护 CENC 仅可能使用 RAM"
        }
        val memory = ramCache.snapshot()
        return PlaybackLabStats(
            resourceCacheEntries = resourceEntries,
            resourceCacheBytesEstimate = resourceBytesEstimate,
            memoryTargetBytes = config.ramLimitMiB.toLong() * MIB,
            memoryEffectiveBudgetBytes = memory.effectiveBudgetBytes,
            memoryAllocatedBytes = memory.allocatedBytes,
            memoryCachedBytes = memory.cachedBytes,
            memoryCachedEpisodes = memory.cachedEpisodes,
            memoryHitBytes = memory.hitBytes,
            homeFeedWarmedWorks = ramCache.countWorksWithStartBytes(feedWindowWorkIds),
            deviceTotalMemoryBytes = deviceTotalMemoryBytes,
            deviceAvailableMemoryBytes = deviceAvailableMemoryBytes,
            diskCacheInitialized = initialized,
            diskUsedBytes = diskUsed,
            diskLimitBytes = config.diskLimitMiB.toLong() * MIB,
            diskHitBytes = diskHitBytes.get(),
            networkBytes = networkBytes.get(),
            prefetchedBytes = prefetchedBytes.get(),
            diskStatus = status,
            diskError = diskError
        )
    }

    fun clear() {
        synchronized(diskCacheLock) {
            diskError = ""
            if (!cacheDelegate.isInitialized()) {
                if (directory.exists()) {
                    runCatching {
                        directory.listFiles().orEmpty().forEach { entry ->
                            entry.walkBottomUp().forEach { it.delete() }
                        }
                    }.onFailure { diskError = it.message ?: it.javaClass.simpleName }
                }
            } else {
                runCatching {
                    val cache = cacheDelegate.value
                    cache.keys.toList().forEach { key -> cache.removeResource(key) }
                }.onFailure { diskError = it.message ?: it.javaClass.simpleName }
            }
            diskHitBytes.set(0L)
            networkBytes.set(0L)
            prefetchedBytes.set(0L)
        }
    }

    fun clearRam() { ramCache.clear(); prefetchedBytes.set(0L) }

    fun release() {
        runCatching { appContext.unregisterComponentCallbacks(this) }
        synchronized(diskCacheLock) {
            val cache = initializedDiskCache
            initializedDiskCache = null
            if (cache != null) runCatching { cache.release() }
        }
        ramCache.clear()
        prefetchedBytes.set(0L)
    }

    private fun canonicalCacheKey(raw: String): String {
        val canonical = runCatching {
            val uri = Uri.parse(raw)
            val names = uri.queryParameterNames
            val builder = if (names.any { it.lowercase() in transientQueryParameters }) {
                uri.buildUpon().clearQuery().encodedFragment(null).also { out ->
                    names.filterNot { it.lowercase() in transientQueryParameters }.sorted().forEach { name ->
                        uri.getQueryParameters(name).forEach { value -> out.appendQueryParameter(name, value) }
                    }
                }.build()
            } else {
                uri.buildUpon().encodedFragment(null).build()
            }
            builder.toString()
        }.getOrDefault(raw.substringBefore('#'))
        val digest = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
        return "bxg:" + digest.joinToString("") { "%02x".format(it) }
    }

    private inner class AdaptiveCacheEvictor(initialLimitBytes: Long) : CacheEvictor {
        @Volatile private var maxBytes = initialLimitBytes.coerceAtLeast(0L)
        @Volatile private var currentBytes = 0L
        private val lru = TreeSet<CacheSpan> { left, right ->
            val age = left.lastTouchTimestamp.compareTo(right.lastTouchTimestamp)
            if (age != 0) age else left.compareTo(right)
        }

        fun updateMaxBytes(value: Long) {
            maxBytes = value.coerceAtLeast(0L)
        }

        override fun onCacheInitialized() = Unit

        override fun onStartFile(cache: Cache, key: String, position: Long, length: Long) {
            val requested = if (length > 0L && length != C.LENGTH_UNSET.toLong()) length else DISK_FRAGMENT_BYTES
            evict(cache, requested)
        }

        override fun onSpanAdded(cache: Cache, span: CacheSpan) {
            if (lru.add(span)) currentBytes += span.length
            evict(cache, 0L)
        }

        override fun onSpanRemoved(cache: Cache, span: CacheSpan) {
            lru.remove(span)
            currentBytes = (currentBytes - span.length).coerceAtLeast(0L)
        }

        override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) {
            onSpanRemoved(cache, oldSpan)
            onSpanAdded(cache, newSpan)
        }

        override fun requiresCacheSpanTouches(): Boolean = true

        private fun evict(cache: Cache, requestedBytes: Long) {
            val skipped = ArrayList<CacheSpan>()
            var attempts = lru.size
            while (currentBytes + requestedBytes > maxBytes && attempts > 0) {
                val oldest = lru.pollFirst() ?: break
                val before = currentBytes
                runCatching { cache.removeSpan(oldest) }
                if (currentBytes >= before) skipped += oldest
                attempts--
            }
            lru.addAll(skipped)
        }
    }
}


/** Stable key selection for protected loopback media; avoids transient proxy-port URLs. */
private fun isLoopbackHttpResource(sourceUrl: String): Boolean {
    // Use java.net.URI here so the pure JVM regression tests do not depend on the
    // Android framework Uri stub. Only explicit HTTP loopback hosts are accepted.
    val uri = runCatching { java.net.URI(sourceUrl) }.getOrNull() ?: return false
    if (!uri.scheme.equals("http", ignoreCase = true)) return false
    val host = uri.host?.lowercase() ?: return false
    return host in setOf("127.0.0.1", "localhost", "::1")
}

/** Select a stable scoped key for local proxy streams without persisting a transient port/URL. */
internal fun playbackResourceKey(
    sourceUrl: String,
    isProtected: Boolean,
    episodeScopeKey: String,
    canonicalize: (String) -> String,
): String {
    if (episodeScopeKey.isNotBlank() && isProtected && isLoopbackHttpResource(sourceUrl)) {
        return "cenc-loopback:$episodeScopeKey"
    }
    if (episodeScopeKey.isNotBlank() && !isProtected && isLoopbackHttpResource(sourceUrl)) {
        return "core-loopback:$episodeScopeKey"
    }
    return canonicalize(sourceUrl)
}

internal fun computeEffectiveRamBudgetBytes(targetBytes:Long,totalMemBytes:Long,availMemBytes:Long,enabled:Boolean):Long{
    if(!enabled||targetBytes<=0L||totalMemBytes<=0L||availMemBytes<=0L)return 0L
    val sixGiB=6L*1024L*1024L*1024L
    return if(totalMemBytes<=sixGiB) {
        minOf(targetBytes,totalMemBytes*12L/100L,availMemBytes/4L,384L*1024L*1024L).coerceAtLeast(0L)
    } else {
        minOf(targetBytes,totalMemBytes*35L/100L,availMemBytes*60L/100L).coerceAtLeast(0L)
    }
}
