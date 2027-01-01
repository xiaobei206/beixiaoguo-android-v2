package com.beixiaoguo.player.v2

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.ArrayDeque
import java.util.LinkedHashMap
import java.util.UUID
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

data class HandoffDeviceV2(
    val deviceId: String,
    val displayName: String,
    val shortCode: String,
    val host: InetAddress,
    val port: Int,
    val serviceType: String,
    val deviceType: String,
    val serviceName: String = "",
    val manufacturer: String = "",
    val model: String = "",
)

data class HandoffPlayRequestV2(
    val transferId: String,
    val seriesId: String,
    /** Protocol v1 uses a 1-based episode number. */
    val episode: Int,
    val positionMs: Long,
    val seriesTitle: String,
    val senderName: String,
)

data class HandoffPlayReplyV2(
    val accepted: Boolean,
    val state: String,
    val message: String = "",
)

data class HandoffSendResultV2(
    val accepted: Boolean,
    val state: String,
    val message: String,
)

 /**
  * Bidirectional protocol-v1 LAN handoff shared by the phone and TV apps.
  * Only work/episode IDs, title and position cross the socket; media URLs and keys never do.
  */
class LanHandoffNetworkV2(
    context: Context,
    private val advertisedServiceType: String,
    private val discoveredServiceTypes: Set<String>,
    private val displayName: String,
    private val deviceType: String,
    private val appVersion: String,
) : AutoCloseable {
    companion object {
        const val TV_SERVICE_TYPE = "_hongguotv._tcp."
        const val PHONE_SERVICE_TYPE = "_kaixinguo-handoff._tcp."
        const val DIAGNOSTIC_SERVICE_TYPE = "_kaixinguo-diagnostic._tcp."
        private const val DEDUPE_CAPACITY = 128
        private const val DEDUPE_TTL_MS = 5 * 60 * 1000L
    }

    private val app = context.applicationContext
    private val nsd = app.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val wifi = app.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val preferences = app.getSharedPreferences("beixiaoguo_v2_handoff_identity", Context.MODE_PRIVATE)
    val deviceId: String = preferences.getString("device_id", null)?.takeIf { it.isNotBlank() }
        ?: UUID.randomUUID().toString().also { preferences.edit().putString("device_id", it).apply() }

    private val mutableDevices = MutableStateFlow<List<HandoffDeviceV2>>(emptyList())
    private val devicesLock = Any()
    val devices: StateFlow<List<HandoffDeviceV2>> = mutableDevices.asStateFlow()
    private val started = AtomicBoolean(false)
    private val workerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val acceptExecutor = Executors.newSingleThreadExecutor { Thread(it, "bxg-v2-handoff-accept").apply { isDaemon = true } }
    private val clientExecutor = ThreadPoolExecutor(
        2, 4, 30L, TimeUnit.SECONDS, ArrayBlockingQueue(16),
        { Thread(it, "bxg-v2-handoff-client").apply { isDaemon = true } },
        ThreadPoolExecutor.AbortPolicy(),
    )
    private val sockets = ConcurrentHashMap.newKeySet<Socket>()
    private val socketLock = Any()
    private val resolveLock = Any()
    private val pendingResolves = ArrayDeque<Pair<NsdServiceInfo, String>>()
    private val queuedResolveKeys = HashSet<String>()
    private var activeResolveKey: String? = null
    @Volatile private var resolveTimeoutJob: Job? = null
    private val discoveryListeners = ConcurrentHashMap<String, NsdManager.DiscoveryListener>()
    private val transferLock = Any()
    private val handledTransfers = LinkedHashMap<String, Long>()
    @Volatile private var server: ServerSocket? = null
    @Volatile private var registrationListener: NsdManager.RegistrationListener? = null
    @Volatile private var onPlay: (suspend (HandoffPlayRequestV2) -> HandoffPlayReplyV2)? = null
    @Volatile private var multicastLock: WifiManager.MulticastLock? = null

    init {
        require(advertisedServiceType in setOf(TV_SERVICE_TYPE, PHONE_SERVICE_TYPE)) { "Unsupported advertised service type." }
        require(discoveredServiceTypes.isNotEmpty()) { "At least one handoff service type must be discovered." }
        require(deviceType in setOf("phone", "tablet", "tv")) { "Unsupported device type." }
    }

    /** Discover peers and permit outbound handoff without enabling this app as a receiver. */
    fun startDiscoveryOnly() {
        if (!started.compareAndSet(false, true)) return
        onPlay = null
        acquireMulticastLock()
        discoveredServiceTypes.forEach(::startDiscovery)
    }

    fun start(handler: suspend (HandoffPlayRequestV2) -> HandoffPlayReplyV2) {
        if (!started.compareAndSet(false, true)) return
        onPlay = handler
        acquireMulticastLock()
        discoveredServiceTypes.forEach(::startDiscovery)
        acceptExecutor.execute {
            var localServer: ServerSocket? = null
            try {
                val listener = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(0))
                }
                localServer = listener
                server = listener
                if (!started.get()) return@execute
                registerNsd(listener.localPort)
                while (started.get() && !listener.isClosed) {
                    val client = try {
                        listener.accept()
                    } catch (_: Exception) {
                        break
                    }
                    if (!trackSocket(client)) {
                        runCatching { client.close() }
                        break
                    }
                    try {
                        clientExecutor.execute { handleClient(client) }
                    } catch (_: RejectedExecutionException) {
                        sockets.remove(client)
                        runCatching { client.close() }
                    }
                }
            } catch (_: Exception) {
                // The listener is closed during a normal shutdown.
            } finally {
                localServer?.let { runCatching { it.close() } }
                if (server === localServer) server = null
            }
        }
    }

    suspend fun sendPlay(
        target: HandoffDeviceV2,
        seriesId: String,
        episode: Int,
        positionMs: Long,
        seriesTitle: String,
    ): HandoffSendResultV2 = withContext(Dispatchers.IO) {
            require(seriesId.isNotBlank() && seriesId.length <= 256)
            require(episode in 1..100_000)
            require(positionMs in 0L..HandoffProtocolV2.MAX_POSITION_MS)
            val transferId = UUID.randomUUID().toString()
            val request = JSONObject()
                .put("protocol", HandoffProtocolV2.VERSION)
                .put("type", "play")
                .put("transferId", transferId)
                .put("transfer_id", transferId)
                .put("targetDeviceId", target.deviceId)
                .put("target_device_id", target.deviceId)
                .put("senderDeviceId", deviceId)
                .put("sender_device_id", deviceId)
                .put("seriesId", seriesId)
                .put("series_id", seriesId)
                .put("episode", episode)
                .put("episodeNumber", episode)
                .put("positionMs", positionMs)
                .put("position_ms", positionMs)
                .put("seriesTitle", seriesTitle.take(120))
                .put("series_title", seriesTitle.take(120))
                .put("senderName", displayName.take(60))
                .put("sender_name", displayName.take(60))
            val response = exchange(target.host, target.port, request)
            if (!HandoffProtocolV2.matchesPlayAckIdentity(response, transferId, target.deviceId)) {
                return@withContext HandoffSendResultV2(false, "failed", "接力回执设备或 transferId 不匹配")
            }
            HandoffSendResultV2(
                accepted = HandoffProtocolV2.acceptedPlaying(response.optBoolean("accepted"), response.optString("state")),
                state = response.optString("state", "failed").take(40),
                message = response.optString("message", "接力请求未确认").take(240),
            )
    }

    /** Sends to the phone's dedicated diagnostic inbox endpoint rather than its play-handoff endpoint. */
    suspend fun sendDiagnostic(target: HandoffDeviceV2, report: String): HandoffSendResultV2 = withContext(Dispatchers.IO) {
        if (normalizeType(target.serviceType) != normalizeType(DIAGNOSTIC_SERVICE_TYPE)) {
            return@withContext HandoffSendResultV2(false, "failed", "目标设备不是诊断收件箱")
        }
        if (report.isBlank()) return@withContext HandoffSendResultV2(false, "failed", "诊断报告为空")
        val reportId = UUID.randomUUID().toString()
        val request = JSONObject()
            .put("protocol", 1)
            .put("type", "diagnostic")
            .put("reportId", reportId)
            .put("sourceName", displayName.take(60))
            .put("sourceVersion", appVersion.take(40))
            .put("report", report.take(220 * 1024))
        val bytes = (request.toString() + "\n").toByteArray(Charsets.UTF_8)
        if (bytes.size > 240 * 1024) {
            return@withContext HandoffSendResultV2(false, "failed", "诊断报告过大，请先缩短日志")
        }
        val socket = Socket()
        if (!trackSocket(socket)) {
            runCatching { socket.close() }
            return@withContext HandoffSendResultV2(false, "failed", "局域网服务已关闭")
        }
        try {
            var reply: JSONObject? = null
            socket.use { client ->
                client.connect(InetSocketAddress(target.host, target.port), 4_000)
                client.soTimeout = 8_000
                client.getOutputStream().write(bytes)
                client.getOutputStream().flush()
                val line = HandoffProtocolV2.readLineBounded(BufferedInputStream(client.getInputStream(), 1024))
                    ?: throw IllegalStateException("手机没有返回诊断回执")
                reply = JSONObject(line)
            }
            val ack = reply
            if (ack == null || ack.optInt("protocol", -1) != 1 ||
                ack.optString("type") != "diagnostic_ack" || ack.optString("reportId") != reportId
            ) {
                HandoffSendResultV2(false, "failed", "诊断回执无效")
            } else {
                val accepted = ack.optBoolean("accepted")
                HandoffSendResultV2(accepted, if (accepted) "accepted" else "failed", ack.optString("message").take(240))
            }
        } catch (error: Exception) {
            HandoffSendResultV2(false, "failed", (error.message ?: error.javaClass.simpleName).take(240))
        } finally {
            sockets.remove(socket)
        }
    }

    override fun close() {
        if (!started.compareAndSet(true, false)) return
        onPlay = null
        discoveryListeners.entries.toList().forEach { (type, listener) ->
            runCatching { nsd.stopServiceDiscovery(listener) }
            discoveryListeners.remove(type, listener)
        }
        registrationListener?.let { runCatching { nsd.unregisterService(it) } }
        registrationListener = null
        synchronized(resolveLock) {
            resolveTimeoutJob?.cancel()
            resolveTimeoutJob = null
            pendingResolves.clear()
            queuedResolveKeys.clear()
            activeResolveKey = null
        }
        runCatching { server?.close() }
        server = null
        synchronized(socketLock) {
            sockets.toList().forEach { socket -> runCatching { socket.close() } }
            sockets.clear()
        }
        clientExecutor.shutdownNow()
        acceptExecutor.shutdownNow()
        workerScope.cancel()
        runCatching { multicastLock?.let { if (it.isHeld) it.release() } }
        multicastLock = null
        synchronized(devicesLock) { mutableDevices.value = emptyList() }
    }

    private fun trackSocket(socket: Socket): Boolean = synchronized(socketLock) {
        if (!started.get()) false else {
            sockets.add(socket)
            true
        }
    }

    private fun acquireMulticastLock() {
        val lock = runCatching { wifi?.createMulticastLock("beixiaoguo-v2-handoff") }.getOrNull() ?: return
        runCatching {
            lock.setReferenceCounted(false)
            lock.acquire()
            multicastLock = lock
        }
    }

    private fun startDiscovery(serviceType: String) {
        if (!started.get()) return
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(type: String) = Unit
            override fun onDiscoveryStopped(type: String) = Unit
            override fun onStartDiscoveryFailed(type: String, errorCode: Int) {
                runCatching { nsd.stopServiceDiscovery(this) }
                discoveryListeners.remove(serviceType, this)
                if (type.isNotBlank()) discoveryListeners.remove(type, this)
            }
            override fun onStopDiscoveryFailed(type: String, errorCode: Int) {
                runCatching { nsd.stopServiceDiscovery(this) }
            }
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                runCatching {
                    val foundType = serviceInfo.serviceType.orEmpty()
                    if (started.get() && foundType.isNotBlank() &&
                        normalizeType(foundType) == normalizeType(serviceType)
                    ) enqueueResolve(serviceInfo, serviceType)
                }
            }
            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                runCatching {
                    val lostType = normalizeType(serviceInfo.serviceType.orEmpty())
                    val lostName = serviceInfo.serviceName.orEmpty()
                    if (lostName.isNotBlank()) {
                        synchronized(devicesLock) {
                            mutableDevices.value = mutableDevices.value.filterNot {
                                normalizeType(it.serviceType) == lostType && it.serviceName == lostName
                            }
                        }
                    }
                }
            }
        }
        if (discoveryListeners.putIfAbsent(serviceType, listener) != null) return
        runCatching { nsd.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener) }
            .onFailure { discoveryListeners.remove(serviceType, listener) }
    }

    private fun resolveKey(serviceInfo: NsdServiceInfo, fallbackType: String): String {
        val safeType = serviceInfo.serviceType.orEmpty().ifBlank { fallbackType }
        return normalizeType(safeType) + "|" + serviceInfo.serviceName.orEmpty()
    }

    private fun enqueueResolve(serviceInfo: NsdServiceInfo, fallbackType: String) {
        val key = resolveKey(serviceInfo, fallbackType)
        val next = synchronized(resolveLock) {
            if (!started.get() || !queuedResolveKeys.add(key)) return
            pendingResolves.addLast(serviceInfo to fallbackType)
            if (activeResolveKey != null) null
            else {
                val pair = pendingResolves.removeFirst()
                val nextKey = resolveKey(pair.first, pair.second)
                activeResolveKey = nextKey
                Triple(pair.first, pair.second, nextKey)
            }
        }
        next?.let { startResolve(it.first, it.second, it.third) }
    }

    private fun startResolve(serviceInfo: NsdServiceInfo, fallbackType: String, key: String) {
        resolveTimeoutJob?.cancel()
        resolveTimeoutJob = workerScope.launch {
            delay(4_000L)
            finishResolveAndPump(key)
        }
        runCatching {
            @Suppress("DEPRECATION")
            nsd.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                    finishResolveAndPump(key)
                }

                override fun onServiceResolved(info: NsdServiceInfo) {
                    try {
                        if (!started.get()) return
                        val host = info.host ?: return
                        if (host.isLoopbackAddress || host.isAnyLocalAddress || info.port !in 1..65535) return
                        val resolvedType = info.serviceType.orEmpty().ifBlank { fallbackType }
                        val safeServiceName = info.serviceName.orEmpty()
                        val attributes = info.attributes.orEmpty()
                        fun attr(name: String): String = attributes[name]?.toString(Charsets.UTF_8).orEmpty().take(120)
                        val foundId = attr("deviceid").ifBlank { safeServiceName.take(120) }
                            .ifBlank { "${host.hostAddress}:${info.port}" }
                        if (foundId == deviceId) return
                        val inferred = when (normalizeType(resolvedType)) {
                            normalizeType(TV_SERVICE_TYPE) -> "tv"
                            normalizeType(PHONE_SERVICE_TYPE) -> "phone"
                            else -> attr("device_type").ifBlank { "phone" }
                        }
                        val baseDevice = HandoffDeviceV2(
                            deviceId = foundId,
                            displayName = attr("label").ifBlank { attr("model") }.ifBlank { safeServiceName }.take(120),
                            shortCode = attr("code").ifBlank { foundId.takeLast(6) }.take(12),
                            host = host,
                            port = info.port,
                            serviceType = resolvedType,
                            deviceType = inferred,
                            serviceName = safeServiceName,
                            manufacturer = attr("manufacturer"),
                            model = attr("model"),
                        )
                        // Keep legacy devices visible when they do not implement device_info.
                        updateDevice(baseDevice)
                        if (normalizeType(resolvedType) != normalizeType(DIAGNOSTIC_SERVICE_TYPE)) {
                            workerScope.launch {
                                val enriched = runCatching { queryDeviceInfo(baseDevice) }.getOrNull()
                                if (enriched != null && enriched.deviceId != deviceId) updateEnrichedDevice(baseDevice, enriched)
                            }
                        }
                    } catch (_: Throwable) {
                        // Malformed NSD metadata must not escape the system callback thread.
                    } finally {
                        finishResolveAndPump(key)
                    }
                }
            })
        }.onFailure { finishResolveAndPump(key) }
    }

    private fun finishResolveAndPump(finishedKey: String) {
        val next = synchronized(resolveLock) {
            if (activeResolveKey != finishedKey) return
            resolveTimeoutJob?.cancel()
            resolveTimeoutJob = null
            queuedResolveKeys.remove(finishedKey)
            activeResolveKey = null
            if (!started.get() || pendingResolves.isEmpty()) null
            else {
                val pair = pendingResolves.removeFirst()
                val nextKey = resolveKey(pair.first, pair.second)
                activeResolveKey = nextKey
                Triple(pair.first, pair.second, nextKey)
            }
        }
        next?.let { startResolve(it.first, it.second, it.third) }
    }

    private fun updateDevice(device: HandoffDeviceV2) {
        synchronized(devicesLock) {
            if (!started.get()) return
            mutableDevices.value = (mutableDevices.value.filterNot {
                it.deviceId == device.deviceId || (it.host == device.host && it.port == device.port)
            } + device).takeLast(32)
        }
    }

    private fun updateEnrichedDevice(base: HandoffDeviceV2, enriched: HandoffDeviceV2) {
        synchronized(devicesLock) {
            if (!started.get()) return
            val stillPresent = mutableDevices.value.any {
                it.deviceId == base.deviceId || (it.host == base.host && it.port == base.port)
            }
            if (!stillPresent) return
            mutableDevices.value = (mutableDevices.value.filterNot {
                it.deviceId == base.deviceId || it.deviceId == enriched.deviceId ||
                    (it.host == enriched.host && it.port == enriched.port)
            } + enriched).takeLast(32)
        }
    }

    private fun registerNsd(port: Int) {
        if (!started.get()) return
        val info = NsdServiceInfo().apply {
            serviceName = "bxgv2-" + deviceId.replace("-", "").take(8)
            serviceType = advertisedServiceType
            this.port = port
            setAttribute("label", displayName.take(60))
            setAttribute("deviceid", deviceId.take(120))
            setAttribute("manufacturer", Build.MANUFACTURER.take(60))
            setAttribute("model", Build.MODEL.take(60))
            setAttribute("code", deviceId.takeLast(6))
            setAttribute("device_type", deviceType)
            setAttribute("protocol", HandoffProtocolV2.VERSION.toString())
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                if (!started.get()) runCatching { nsd.unregisterService(this) }
            }
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
        }
        registrationListener = listener
        runCatching { nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }
    }

    private fun handleClient(socket: Socket) {
        socket.use { client ->
            var transferId = ""
            try {
                client.soTimeout = 35_000
                val line = HandoffProtocolV2.readLineBounded(BufferedInputStream(client.getInputStream(), 4096))
                    ?: throw IllegalArgumentException("请求为空")
                val json = JSONObject(line)
                transferId = json.optString("transferId").ifBlank { json.optString("transfer_id") }.trim().take(80)
                val type = json.optString("type")
                if (json.optInt("protocol", -1) != HandoffProtocolV2.VERSION || transferId.isBlank()) {
                    writePlayAck(client, transferId, false, "rejected", "协议版本或编号无效")
                    return
                }
                if (type == "device_info") {
                    writeDeviceInfoAck(client, transferId)
                    return
                }
                val target = json.optString("targetDeviceId").ifBlank { json.optString("target_device_id") }.trim()
                val seriesId = json.optString("seriesId").ifBlank { json.optString("series_id") }.trim()
                val episode = json.optInt("episode", json.optInt("episodeNumber", -1))
                val positionMs = json.optLong("positionMs", json.optLong("position_ms", -1L))
                val invalid = HandoffProtocolV2.validatePlayRequest(
                    json.optInt("protocol", -1), type, transferId, target, deviceId, seriesId, episode, positionMs,
                )
                if (invalid != null) {
                    writePlayAck(client, transferId, false, "rejected", invalid)
                    return
                }
                if (isDuplicateAndClaim(transferId)) {
                    writePlayAck(client, transferId, false, "duplicate", "重复请求已忽略")
                    return
                }
                val handler = onPlay ?: run {
                    writePlayAck(client, transferId, false, "rejected", "接收端已关闭")
                    return
                }
                val request = HandoffPlayRequestV2(
                    transferId = transferId,
                    seriesId = seriesId,
                    episode = episode,
                    positionMs = positionMs,
                    seriesTitle = json.optString("seriesTitle").ifBlank { json.optString("series_title") }.replace('\n', ' ').take(120),
                    senderName = json.optString("senderName").ifBlank { json.optString("sender_name") }.replace('\n', ' ').take(60),
                )
                val latch = CountDownLatch(1)
                val done = AtomicBoolean(false)
                val outcome = AtomicReference(HandoffPlayReplyV2(false, "failed", "播放确认超时"))
                val handlerJob = workerScope.launch {
                    val reply = try {
                        handler(request)
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        HandoffPlayReplyV2(false, "failed", (error.message ?: error.javaClass.simpleName).take(240))
                    }
                    if (done.compareAndSet(false, true)) {
                        outcome.set(reply)
                        latch.countDown()
                    }
                }
                if (!latch.await(32, TimeUnit.SECONDS)) {
                    done.set(true)
                    handlerJob.cancel()
                }
                val reply = outcome.get()
                writePlayAck(client, transferId, HandoffProtocolV2.acceptedPlaying(reply.accepted, reply.state),
                    if (reply.accepted && reply.state == "playing") "playing" else reply.state.take(40), reply.message.take(240))
            } catch (error: Exception) {
                runCatching { writePlayAck(client, transferId, false, "failed", (error.message ?: "接力请求处理异常").take(240)) }
            } finally {
                sockets.remove(client)
            }
        }
    }

    private fun queryDeviceInfo(target: HandoffDeviceV2): HandoffDeviceV2? {
        val reply = exchange(
            target.host,
            target.port,
            JSONObject()
                .put("protocol", HandoffProtocolV2.VERSION)
                .put("type", "device_info")
                .put("transferId", UUID.randomUUID().toString()),
            connectTimeoutMs = 2_000,
            readTimeoutMs = 2_000,
        )
        if (reply.optString("type") != "device_info_ack" || !reply.optBoolean("accepted")) return null
        return target.copy(
            deviceId = reply.optString("deviceId").ifBlank { reply.optString("device_id") }.ifBlank { target.deviceId }.take(120),
            displayName = reply.optString("displayName").ifBlank { reply.optString("display_name") }.ifBlank { target.displayName }.take(120),
            shortCode = reply.optString("shortCode").ifBlank { reply.optString("short_code") }.ifBlank { target.shortCode }.take(12),
            deviceType = reply.optString("deviceType").ifBlank { reply.optString("device_type") }.ifBlank { target.deviceType }.take(20),
            manufacturer = reply.optString("manufacturer").ifBlank { target.manufacturer }.take(60),
            model = reply.optString("model").ifBlank { target.model }.take(60),
        )
    }

    private fun exchange(
        host: InetAddress,
        port: Int,
        request: JSONObject,
        connectTimeoutMs: Int = 4_000,
        readTimeoutMs: Int = 42_000,
    ): JSONObject {
        require(connectTimeoutMs in 500..10_000 && readTimeoutMs in 500..45_000)
        val bytes = (request.toString() + "\n").toByteArray(Charsets.UTF_8)
        require(bytes.size <= HandoffProtocolV2.MAX_LINE_BYTES) { "Handoff request exceeds 8 KiB." }
        val socket = Socket()
        if (!trackSocket(socket)) {
            runCatching { socket.close() }
            throw IllegalStateException("局域网接力已关闭")
        }
        try {
            socket.use { client ->
                client.connect(InetSocketAddress(host, port), connectTimeoutMs)
                client.soTimeout = readTimeoutMs
                client.getOutputStream().write(bytes)
                client.getOutputStream().flush()
                val line = HandoffProtocolV2.readLineBounded(BufferedInputStream(client.getInputStream(), 4096))
                    ?: throw IllegalStateException("接力设备没有返回回执")
                return JSONObject(line)
            }
        } finally {
            sockets.remove(socket)
        }
    }

    private fun writeDeviceInfoAck(socket: Socket, transferId: String) {
        val response = JSONObject()
            .put("protocol", HandoffProtocolV2.VERSION)
            .put("type", "device_info_ack")
            .put("transferId", transferId)
            .put("accepted", started.get())
            .put("deviceId", deviceId)
            .put("device_id", deviceId)
            .put("shortCode", deviceId.takeLast(6))
            .put("short_code", deviceId.takeLast(6))
            .put("displayName", displayName.take(60))
            .put("display_name", displayName.take(60))
            .put("manufacturer", Build.MANUFACTURER.take(60))
            .put("model", Build.MODEL.take(60))
            .put("deviceType", deviceType)
            .put("device_type", deviceType)
            .put("platform", "android")
            .put("appName", if (deviceType == "tv") "贝小果 TV V2" else "贝小果 V2")
            .put("app_name", if (deviceType == "tv") "贝小果 TV V2" else "贝小果 V2")
            .put("appVersion", appVersion.take(40))
            .put("app_version", appVersion.take(40))
            .put("capabilities", JSONArray(listOf("device_info", "play", "play_ack")))
        socket.getOutputStream().write((response.toString() + "\n").toByteArray(Charsets.UTF_8))
        socket.getOutputStream().flush()
    }

    private fun writePlayAck(socket: Socket, transferId: String, accepted: Boolean, state: String, message: String) {
        val response = JSONObject()
            .put("protocol", HandoffProtocolV2.VERSION)
            .put("type", "play_ack")
            .put("transferId", transferId)
            .put("deviceId", deviceId)
            .put("accepted", accepted && state == "playing")
            .put("state", state.take(40))
            .put("message", message.take(240))
            .put("displayName", displayName.take(60))
            .put("deviceType", deviceType)
            .put("platform", "android")
        socket.getOutputStream().write((response.toString() + "\n").toByteArray(Charsets.UTF_8))
        socket.getOutputStream().flush()
    }

    private fun isDuplicateAndClaim(transferId: String): Boolean = synchronized(transferLock) {
        val now = System.currentTimeMillis()
        handledTransfers.entries.removeIf { now - it.value > DEDUPE_TTL_MS }
        if (handledTransfers.containsKey(transferId)) return@synchronized true
        handledTransfers[transferId] = now
        while (handledTransfers.size > DEDUPE_CAPACITY) {
            val iterator = handledTransfers.entries.iterator()
            if (iterator.hasNext()) {
                iterator.next()
                iterator.remove()
            } else break
        }
        false
    }

    private fun normalizeType(type: String): String =
        type.trim().lowercase().removeSuffix(".local.").removeSuffix(".") + "."

}
