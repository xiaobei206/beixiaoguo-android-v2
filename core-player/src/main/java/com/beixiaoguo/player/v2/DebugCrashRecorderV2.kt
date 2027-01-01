package com.beixiaoguo.player.v2

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.Debug
import android.os.Process
import android.os.SystemClock
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.nio.charset.StandardCharsets
import java.util.ArrayDeque
import java.util.Date
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Bounded, on-device crash evidence for production and debug builds. It deliberately records no
 * playback URLs, cookies, authorization headers, DRM keys, or raw MediaItem objects.
 *
 * Reports remain in app-private storage and are exported only after an explicit user action.
 */
object DebugCrashRecorderV2 {
    const val DIRECTORY_NAME = "crash-diagnostics-v2"

    private const val TAG = "BeixiaoguoCrashDebug"
    private const val EVENT_FILE = "events.log"
    private const val EXIT_FILE = "system-exits.log"
    private const val CRASH_FILE = "crash-latest.txt"
    private const val PLAYER_STATE_FILE = "player-last-state.txt"
    private const val PLAYBACK_PROGRESS_FILE = "playback-progress.txt"
    private const val MEMORY_FILE = "memory-last-state.txt"
    private const val MEMORY_HISTORY_FILE = "memory-history.log"
    private const val PREVIOUS_PLAYER_STATE_FILE = "previous-session-player-state.log"
    private const val EXIT_MARKER_FILE = "last-imported-exit-ms.txt"
    private const val MAX_EVENT_BYTES = 512 * 1024L
    private const val MAX_HISTORY_BYTES = 1024 * 1024L
    private const val MAX_MEMORY_HISTORY_BYTES = 160 * 1024L
    private const val MEMORY_SAMPLE_INTERVAL_MS = 15_000L
    private const val MAX_CRASH_BYTES = 512 * 1024
    private const val MAX_TRACE_BYTES = 256 * 1024
    private const val MAX_RECENT_EVENTS = 120
    private const val MAX_STACK_THREADS = 40
    private const val MAX_FRAMES_PER_THREAD = 36

    private val stateLock = Any()
    private val fileIoLock = Any()
    private val eventLock = Any()
    private val memorySampleLock = Any()
    private val recentEvents = ArrayDeque<String>()
    // State snapshots/progress are best-effort on a daemon worker; durable crash breadcrumbs still
    // use synchronous writes so UI-thread events do not wait for ordinary snapshot I/O.
    @Volatile private var snapshotIoExecutor: ExecutorService? = null
    @Volatile private var sessionGeneration = 0L

    @Volatile private var enabled = false
    val isEnabled: Boolean get() = enabled
    @Volatile private var appContext: Context? = null
    @Volatile private var previousHandler: Thread.UncaughtExceptionHandler? = null
    @Volatile private var latestPlayerSnapshot = "No player snapshot has been recorded."
    @Volatile private var lastQueuedPlayerSnapshot = ""
    @Volatile private var latestPlaybackProgress = "No playback progress has been recorded."
    @Volatile private var latestMemorySnapshot = "No memory snapshot has been recorded."
    @Volatile private var lastMemorySampleRequestElapsedMs = 0L
    @Volatile private var lastProgressPersistElapsedMs = 0L
    @Volatile private var crashHandlerInstalled = false
    @Volatile private var processStartupRecorded = false
    private var activityCallbacks: Application.ActivityLifecycleCallbacks? = null
    private var componentCallbacks: ComponentCallbacks2? = null

    private val urlPattern = Regex("(?i)\\bhttps?://[^\\s\\\"'<>]+")
    private val sensitiveHeaderPattern = Regex(
        "(?im)^([ \\t]*(?:authorization|proxy-authorization|cookie|set-cookie|x-api-key|api-key|client-secret|password)[ \\t]*[:=])[^\\r\\n]*",
    )
    private val sensitiveValuePattern = Regex(
        "(?i)(\\b(?:access_token|refresh_token|token|signature|sig|api_key|apikey|password|secret|authorization|cookie|key)\\s*=\\s*)[^&\\s,;\\]}]+",
    )
    private val bearerPattern = Regex("(?i)\\bBearer\\s+[A-Za-z0-9._~+/=-]+")

    /** Toggle crash/memory recording at runtime without restarting the process. */
    fun setEnabled(context: Context, enable: Boolean) {
        if (enable) install(context, enable = true) else disable()
    }

    /** Enables local diagnostics. Disk reads/writes and initial sampling stay on the serial worker. */
    fun install(context: Context, enable: Boolean) {
        if (!enable) return
        val app = context.applicationContext
        val generation: Long
        val isFirstStart: Boolean
        synchronized(stateLock) {
            if (enabled) return
            appContext = app
            isFirstStart = !processStartupRecorded
            processStartupRecorded = true
            generation = ++sessionGeneration
            enabled = true
            runCatching { registerLifecycleCallbacks(app) }
            installCrashHandlerLocked()
        }
        val eventName = if (isFirstStart) "app.start" else "diagnostics.enabled"
        val startupDetail = "package=${app.packageName}; version=${versionName(app)}; " +
            "sdk=${Build.VERSION.SDK_INT}; manufacturer=${Build.MANUFACTURER}; " +
            "model=${Build.MODEL}; device=${Build.DEVICE}; processPid=${Process.myPid()}"
        executeSnapshotTask(generation) {
            if (!isGenerationActive(generation)) return@executeSnapshotTask
            if (isFirstStart) runCatching { preservePreviousPlayerState(app, generation) }
            if (!isGenerationActive(generation)) return@executeSnapshotTask
            val snapshots = synchronized(fileIoLock) {
                if (!isGenerationActive(generation)) return@executeSnapshotTask
                val dir = directory(app)
                val player = runCatching {
                    File(dir, PLAYER_STATE_FILE).takeIf { it.isFile }
                        ?.readText(StandardCharsets.UTF_8)?.take(8_000)
                        ?.ifBlank { "No player snapshot has been recorded." }
                        ?: "No player snapshot has been recorded."
                }.getOrDefault("No player snapshot has been recorded.")
                val progress = runCatching {
                    File(dir, PLAYBACK_PROGRESS_FILE).takeIf { it.isFile }
                        ?.readText(StandardCharsets.UTF_8)?.take(1_000)
                        ?.ifBlank { "No playback progress has been recorded." }
                        ?: "No playback progress has been recorded."
                }.getOrDefault("No playback progress has been recorded.")
                val memory = runCatching {
                    File(dir, MEMORY_FILE).takeIf { it.isFile }
                        ?.readText(StandardCharsets.UTF_8)?.take(4_000)
                        ?.ifBlank { "No memory snapshot has been recorded." }
                        ?: "No memory snapshot has been recorded."
                }.getOrDefault("No memory snapshot has been recorded.")
                Triple(player, progress, memory)
            }
            synchronized(stateLock) {
                if (!isGenerationActive(generation)) return@executeSnapshotTask
                latestPlayerSnapshot = snapshots.first
                latestPlaybackProgress = snapshots.second
                latestMemorySnapshot = snapshots.third
            }
            if (!isGenerationActive(generation)) return@executeSnapshotTask
            record(eventName, startupDetail, durable = true)
            runCatching { collectPreviousProcessExits(app, generation) }
            if (isGenerationActive(generation)) requestMemorySnapshot(eventName, force = true)
        }
        Log.i(TAG, "Crash diagnostics enabled; private files directory: ${File(app.filesDir, DIRECTORY_NAME).absolutePath}")
    }

    private fun installCrashHandlerLocked() {
        if (crashHandlerInstalled) return
        val oldHandler = Thread.getDefaultUncaughtExceptionHandler()
        previousHandler = oldHandler
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            if (enabled) {
                runCatching { writeCrashReport(thread, throwable) }
                    .onFailure { failure ->
                        runCatching { Log.e(TAG, "Failed to persist crash diagnostics", failure) }
                    }
            }
            val delegate = previousHandler
            if (delegate != null) delegate.uncaughtException(thread, throwable)
            else {
                Process.killProcess(Process.myPid())
                kotlin.system.exitProcess(10)
            }
        }
        crashHandlerInstalled = true
    }


    private fun disable() {
        synchronized(stateLock) {
            if (!enabled) return
            enabled = false
            sessionGeneration++
            lastQueuedPlayerSnapshot = ""
            synchronized(memorySampleLock) { lastMemorySampleRequestElapsedMs = 0L }
            lastProgressPersistElapsedMs = 0L
            val app = appContext as? Application
            activityCallbacks?.let { runCatching { app?.unregisterActivityLifecycleCallbacks(it) } }
            activityCallbacks = null
            componentCallbacks?.let { runCatching { app?.unregisterComponentCallbacks(it) } }
            componentCallbacks = null
            shutdownSnapshotExecutorLocked()
            Log.i(TAG, "Crash diagnostics disabled")
        }
    }


    fun clearRecords(context: Context): Boolean {
        synchronized(stateLock) {
            sessionGeneration++
            latestPlayerSnapshot = "No player snapshot has been recorded."
            lastQueuedPlayerSnapshot = ""
            latestPlaybackProgress = "No playback progress has been recorded."
            latestMemorySnapshot = "No memory snapshot has been recorded."
            synchronized(memorySampleLock) { lastMemorySampleRequestElapsedMs = 0L }
            lastProgressPersistElapsedMs = 0L
            // State lock is always acquired before event lock so stale events cannot survive a clear.
            synchronized(eventLock) { recentEvents.clear() }
            shutdownSnapshotExecutorLocked()
        }
        return synchronized(fileIoLock) {
            val dir = File(context.applicationContext.filesDir, DIRECTORY_NAME)
            if (!dir.exists()) return@synchronized true
            dir.listFiles().orEmpty()
                .filterNot { it.name == EXIT_MARKER_FILE }
                .all { runCatching { it.deleteRecursively() }.getOrDefault(false) }
        }
    }

    private fun isGenerationActive(generation: Long): Boolean =
        enabled && sessionGeneration == generation


    private fun shutdownSnapshotExecutorLocked() {
        val executor = snapshotIoExecutor
        snapshotIoExecutor = null
        runCatching { executor?.shutdownNow() }
    }

    private fun executeSnapshotTask(expectedGeneration: Long = sessionGeneration, task: () -> Unit) {
        val executor = synchronized(stateLock) {
            if (!isGenerationActive(expectedGeneration)) return
            snapshotIoExecutor ?: Executors.newSingleThreadExecutor { worker ->
                Thread(worker, "crash-diagnostics-io").apply { isDaemon = true }
            }.also { snapshotIoExecutor = it }
        }
        runCatching { executor.execute { if (isGenerationActive(expectedGeneration)) task() } }
            .onFailure { error -> runCatching { Log.w(TAG, "Unable to queue diagnostic I/O: ${error.javaClass.simpleName}") } }
    }

    /** Breadcrumbs are memory-first and bounded; durable writes use the serial background writer. */
    fun record(event: String, detail: String = "", durable: Boolean = false) {
        if (!enabled) return
        val app = appContext ?: return
        val generation = sessionGeneration
        val line = buildString {
            append("wallMs=").append(System.currentTimeMillis())
            append(" elapsedMs=").append(SystemClock.elapsedRealtime())
            append(" thread=").append(Thread.currentThread().name.take(80))
            append(" event=").append(event.filter { it.isLetterOrDigit() || it in "._-" }.take(100))
            if (detail.isNotBlank()) append(" detail=").append(sanitizeForLog(detail).replace('\n', ' ').take(1_500))
        }
        synchronized(stateLock) {
            if (!isGenerationActive(generation)) return
            synchronized(eventLock) {
                if (!isGenerationActive(generation)) return
                recentEvents.addLast(line)
                while (recentEvents.size > MAX_RECENT_EVENTS) recentEvents.removeFirst()
            }
        }
        val eventFile = File(File(app.filesDir, DIRECTORY_NAME), EVENT_FILE)
        val payload = "$line\n"
        runCatching {
            executeSnapshotTask(generation) {
                runCatching {
                    appendRotating(
                        eventFile,
                        payload,
                        MAX_EVENT_BYTES,
                        backupCount = 3,
                        durable = durable,
                        expectedGeneration = generation,
                    )
                }.onFailure { error ->
                    runCatching { Log.w(TAG, "Unable to append diagnostic breadcrumb: ${error.javaClass.simpleName}") }
                }
            }
        }.onFailure { error ->
            runCatching { Log.w(TAG, "Unable to queue diagnostic breadcrumb: ${error.javaClass.simpleName}") }
        }
    }


    /**
     * Updated on player state transitions only (not on the 250ms position ticker), and persisted
     * separately so Android native crashes can still be investigated on the next process launch.
     */
    fun updatePlayerSnapshot(snapshot: String) {
        if (!enabled) return
        val app = appContext ?: return
        val generation = sessionGeneration
        val safe = sanitizeForLog(snapshot).take(8_000)
        synchronized(stateLock) {
            if (!isGenerationActive(generation)) return
            latestPlayerSnapshot = safe
            if (safe == lastQueuedPlayerSnapshot) return
            lastQueuedPlayerSnapshot = safe
        }
        enqueueAtomicWrite(File(File(app.filesDir, DIRECTORY_NAME), PLAYER_STATE_FILE), safe + "\n", generation)
    }


    /**
     * Called from the existing position ticker. The in-memory value follows playback closely for
     * Java crashes; disk is updated at most every five seconds for native process termination.
     */
    fun updatePlaybackProgress(positionMs: Long, bufferedPositionMs: Long, durationMs: Long, codec: String) {
        if (!enabled) return
        val generation = sessionGeneration
        val safe = sanitizeForLog(
            "positionMs=${positionMs.coerceAtLeast(0L)}; " +
                "bufferedPositionMs=${bufferedPositionMs.coerceAtLeast(0L)}; " +
                "durationMs=${durationMs.coerceAtLeast(0L)}; codec=${codec.take(120)}",
        )
        val now = SystemClock.elapsedRealtime()
        val shouldPersist = synchronized(stateLock) {
            if (!isGenerationActive(generation)) return
            latestPlaybackProgress = safe
            val previous = lastProgressPersistElapsedMs
            if (previous == 0L || now - previous >= 5_000L) {
                lastProgressPersistElapsedMs = now
                true
            } else false
        }
        if (shouldPersist) {
            val app = appContext ?: return
            enqueueAtomicWrite(File(File(app.filesDir, DIRECTORY_NAME), PLAYBACK_PROGRESS_FILE), safe + "\n", generation)
        }
        requestMemorySnapshot("playback", force = false, expectedGeneration = generation)
    }

    /** Latest bounded memory sample, safe to include in the user-requested diagnostics view. */
    fun currentMemorySnapshot(): String =
        if (enabled) latestMemorySnapshot else "disabled（闪退与内存专项检测未开启）"

    /**
     * Builds a bounded local report combining the current player snapshot with previous-process
     * crash evidence. Nothing is uploaded automatically.
     */
    fun buildCrashDiagnosticsReport(context: Context, playbackReport: String): String {
        val app = context.applicationContext
        val dir = File(app.filesDir, DIRECTORY_NAME)
        val safePlaybackReport = runCatching {
            org.json.JSONObject(playbackReport).apply {
                if (has("episodeId")) put("episodeId", "[REDACTED]")
            }.toString(2)
        }.getOrElse { sanitizeForLog(playbackReport) }
            .let(::sanitizeForLog)
            .take(48 * 1024)

        val report = buildString {
            appendLine("BEIXIAOGUO V2 CRASH SPECIAL REPORT")
            appendLine("collectedAt=${Date()} wallMs=${System.currentTimeMillis()}")
            appendLine("package=${app.packageName}; version=${versionName(app)}")
            appendLine("sdk=${Build.VERSION.SDK_INT} release=${Build.VERSION.RELEASE}")
            appendLine("manufacturer=${Build.MANUFACTURER} model=${Build.MODEL} device=${Build.DEVICE}")
            appendLine("local-only=true; automatic-upload=false")
            appendLine("recordingEnabled=$enabled")
            appendLine()
            appendLine("===== CURRENT PLAYER DIAGNOSTICS =====")
            appendLine(safePlaybackReport.ifBlank { "[No current player snapshot]" })
            appendLine()
            appendLine("===== LAST JAVA/KOTLIN CRASH REPORT =====")
            appendLine(readDiagnosticFile(dir, CRASH_FILE, 170 * 1024, fromEnd = false))
            appendLine()
            appendLine("===== ANDROID HISTORICAL PROCESS EXITS (CRASH / NATIVE / ANR / LOW MEMORY) =====")
            appendLine(readDiagnosticFile(dir, EXIT_FILE, 90 * 1024, fromEnd = true))
            appendLine()
            appendLine("===== LAST PERSISTED PLAYER STATE =====")
            appendLine(readDiagnosticFile(dir, PLAYER_STATE_FILE, 10 * 1024, fromEnd = false))
            appendLine()
            appendLine("===== LAST PLAYBACK PROGRESS =====")
            appendLine(readDiagnosticFile(dir, PLAYBACK_PROGRESS_FILE, 4 * 1024, fromEnd = false))
            appendLine()
            appendLine("===== LAST MEMORY SNAPSHOT =====")
            appendLine(readDiagnosticFile(dir, MEMORY_FILE, 4 * 1024, fromEnd = false))
            appendLine()
            appendLine("===== RECENT MEMORY HISTORY (JAVA HEAP / PROCESS PSS / SYSTEM FREE MEMORY) =====")
            appendLine(readDiagnosticFile(dir, MEMORY_HISTORY_FILE, 28 * 1024, fromEnd = true))
            appendLine()
            appendLine("===== RECENT PLAYER / ACTIVITY TIMELINE =====")
            appendLine(readDiagnosticFile(dir, EVENT_FILE, 64 * 1024, fromEnd = true))
            appendLine()
            appendLine("===== PREVIOUS SESSION PLAYER STATE HISTORY =====")
            appendLine(readDiagnosticFile(dir, PREVIOUS_PLAYER_STATE_FILE, 8 * 1024, fromEnd = true))
            appendLine()
            appendLine("Interpretation note: Android exit reason LOW_MEMORY is strong evidence of memory pressure. A native crash or Java exception needs its own stack/trace; a stale IDLE snapshot alone does not identify the cause.")
        }
        return sanitizeForLog(report).take(480 * 1024)
    }


    private fun readDiagnosticFile(dir: File, name: String, maxChars: Int, fromEnd: Boolean): String {
        val raw = synchronized(fileIoLock) {
            val file = File(dir, name)
            if (!file.isFile) return "[No record yet]"
            runCatching { file.readText(StandardCharsets.UTF_8) }
                .getOrElse { return "[Read failed: ${it.javaClass.simpleName}]" }
        }
        val truncated = raw.length > maxChars
        val selected = if (!truncated) raw else if (fromEnd) raw.takeLast(maxChars) else raw.take(maxChars)
        val prefix = if (truncated) "[Truncated to ${maxChars} characters; ${if (fromEnd) "latest tail" else "file beginning"} shown]\n" else ""
        return sanitizeForLog(prefix + selected)
    }

    internal fun sanitizeForLog(value: String): String {
        var safe = urlPattern.replace(value) { "[URL_REDACTED]" }
        safe = sensitiveHeaderPattern.replace(safe) { "${it.groupValues[1]}[REDACTED]" }
        safe = sensitiveValuePattern.replace(safe) { "${it.groupValues[1]}[REDACTED]" }
        safe = bearerPattern.replace(safe) { "Bearer [REDACTED]" }
        return safe.take(MAX_CRASH_BYTES)
    }

    private fun directory(context: Context): File =
        File(context.filesDir, DIRECTORY_NAME).apply { mkdirs() }


    private fun preservePreviousPlayerState(context: Context, generation: Long) {
        synchronized(fileIoLock) {
            if (!isGenerationActive(generation)) return
            val dir = directory(context)
            val oldState = File(dir, PLAYER_STATE_FILE)
            if (!oldState.isFile || oldState.length() <= 0L) return
            val body = runCatching { oldState.readText(StandardCharsets.UTF_8).take(8_000) }
                .getOrDefault("[previous player state could not be read]")
            appendRotating(
                File(dir, PREVIOUS_PLAYER_STATE_FILE),
                "\n===== new process started ${Date()} =====\n${sanitizeForLog(body)}\n",
                MAX_HISTORY_BYTES,
                backupCount = 2,
                durable = true,
                expectedGeneration = generation,
            )
        }
    }

    private fun registerLifecycleCallbacks(context: Context) {
        val app = context.applicationContext as? Application ?: return
        if (activityCallbacks == null) {
            val lifecycleCb = object : Application.ActivityLifecycleCallbacks {
                override fun onActivityCreated(activity: Activity, savedInstanceState: android.os.Bundle?) { record("activity.created", "name=${activity.javaClass.simpleName}; restored=${savedInstanceState != null}") }
                override fun onActivityStarted(activity: Activity) { record("activity.started", "name=${activity.javaClass.simpleName}") }
                override fun onActivityResumed(activity: Activity) { record("activity.resumed", "name=${activity.javaClass.simpleName}", durable = true) }
                override fun onActivityPaused(activity: Activity) { record("activity.paused", "name=${activity.javaClass.simpleName}", durable = true) }
                override fun onActivityStopped(activity: Activity) { record("activity.stopped", "name=${activity.javaClass.simpleName}") }
                override fun onActivitySaveInstanceState(activity: Activity, outState: android.os.Bundle) { record("activity.save_state", "name=${activity.javaClass.simpleName}") }
                override fun onActivityDestroyed(activity: Activity) { record("activity.destroyed", "name=${activity.javaClass.simpleName}") }
            }
            app.registerActivityLifecycleCallbacks(lifecycleCb)
            activityCallbacks = lifecycleCb
        }
        if (componentCallbacks == null) {
            val compCb = object : ComponentCallbacks2 {
                override fun onConfigurationChanged(newConfig: Configuration) {
                    val orientation = when (newConfig.orientation) {
                        Configuration.ORIENTATION_LANDSCAPE -> "landscape"
                        Configuration.ORIENTATION_PORTRAIT -> "portrait"
                        else -> "undefined"
                    }
                    record("app.configuration_changed", "orientation=$orientation; widthDp=${newConfig.screenWidthDp}; heightDp=${newConfig.screenHeightDp}; densityDpi=${newConfig.densityDpi}", durable = true)
                }
                override fun onLowMemory() { record("memory.low", "application low-memory callback", durable = true); requestMemorySnapshot("memory.low", force = true) }
                override fun onTrimMemory(level: Int) {
                    val pressure = isMemoryPressureTrimLevel(level)
                    record("memory.trim", "level=$level", durable = pressure)
                    if (pressure) requestMemorySnapshot("memory.trim.$level", force = true)
                }
            }
            app.registerComponentCallbacks(compCb)
            componentCallbacks = compCb
        }
    }

    internal fun isMemoryPressureTrimLevel(level: Int): Boolean =
        level != ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN && level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW


    private fun requestMemorySnapshot(
        reason: String,
        force: Boolean = false,
        expectedGeneration: Long? = null,
    ) {
        if (!enabled) return
        val app = appContext ?: return
        val generation = expectedGeneration ?: sessionGeneration
        if (!isGenerationActive(generation)) return
        val nowElapsed = SystemClock.elapsedRealtime()
        synchronized(memorySampleLock) {
            if (!isGenerationActive(generation)) return
            if (!force && nowElapsed - lastMemorySampleRequestElapsedMs < MEMORY_SAMPLE_INTERVAL_MS) return
            lastMemorySampleRequestElapsedMs = nowElapsed
        }
        runCatching {
            executeSnapshotTask(generation) {
                runCatching {
                    val runtime = Runtime.getRuntime()
                    val heapAllocated = runtime.totalMemory()
                    val heapUsed = (heapAllocated - runtime.freeMemory()).coerceAtLeast(0L)
                    val manager = app.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                    val systemInfo = ActivityManager.MemoryInfo()
                    val hasSystemInfo = runCatching {
                        if (manager != null) manager.getMemoryInfo(systemInfo)
                        manager != null
                    }.getOrDefault(false)
                    val processPssKb = runCatching { Debug.getPss() }.getOrDefault(-1L)
                    if (!isGenerationActive(generation)) return@executeSnapshotTask
                    val sample = listOf(
                        "wallMs=" + System.currentTimeMillis(),
                        "elapsedMs=" + SystemClock.elapsedRealtime(),
                        "reason=" + reason.filter { it.isLetterOrDigit() || it in "._:-" }.take(80),
                        "javaHeapUsedBytes=" + heapUsed,
                        "javaHeapHeadroomBytes=" + (runtime.maxMemory() - heapUsed).coerceAtLeast(0L),
                        "javaHeapAllocatedBytes=" + heapAllocated,
                        "javaHeapMaxBytes=" + runtime.maxMemory(),
                        "processPssKb=" + processPssKb,
                        "systemAvailableBytes=" + if (hasSystemInfo) systemInfo.availMem else -1L,
                        "systemTotalBytes=" + if (hasSystemInfo) systemInfo.totalMem else -1L,
                        "systemLowMemoryThresholdBytes=" + if (hasSystemInfo) systemInfo.threshold else -1L,
                        "systemLowMemory=" + if (hasSystemInfo) systemInfo.lowMemory else "unknown",
                    ).joinToString("; ")
                    val persisted = synchronized(fileIoLock) {
                        if (!isGenerationActive(generation)) return@synchronized false
                        val dir = directory(app)
                        writeAtomic(File(dir, MEMORY_FILE), sample + "\n", durable = force, expectedGeneration = generation)
                        appendRotating(
                            File(dir, MEMORY_HISTORY_FILE),
                            sample + "\n",
                            MAX_MEMORY_HISTORY_BYTES,
                            backupCount = 2,
                            durable = force,
                            expectedGeneration = generation,
                        )
                        true
                    }
                    if (persisted) {
                        synchronized(stateLock) {
                            if (isGenerationActive(generation)) latestMemorySnapshot = sample
                        }
                    }
                    if (persisted && isGenerationActive(generation)) record("memory.sample", sample, durable = force)
                }.onFailure { error ->
                    if (isGenerationActive(generation)) {
                        record("memory.sample_failed", "reason=" + reason + "; type=" + error.javaClass.simpleName, durable = force)
                    }
                }
            }
        }.onFailure { error ->
            if (isGenerationActive(generation)) record("memory.sample_queue_failed", "type=" + error.javaClass.simpleName)
        }
    }


    private fun collectPreviousProcessExits(context: Context, generation: Long) {
        if (!isGenerationActive(generation)) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            record("system.exit_history_unavailable", "requires Android API 30+")
            return
        }
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
        val dir = directory(context)
        val marker = File(dir, EXIT_MARKER_FILE)
        val lastImported = synchronized(fileIoLock) {
            runCatching { marker.readText(StandardCharsets.UTF_8).trim().toLong() }.getOrDefault(0L)
        }
        val exits = runCatching {
            manager.getHistoricalProcessExitReasons(context.packageName, 0, 12).orEmpty().sortedBy { it.timestamp }
        }.getOrElse {
            if (isGenerationActive(generation)) record("system.exit_history_error", "type=${it.javaClass.simpleName}")
            return
        }
        var latestImported = lastImported
        for (exit in exits) {
            if (!isGenerationActive(generation)) return
            if (exit.timestamp <= lastImported) continue
            val text = buildString {
                appendLine("===== Android process exit =====")
                appendLine("timestampMs=${exit.timestamp} (${Date(exit.timestamp)})")
                appendLine("reason=${reasonName(exit.reason)} (${exit.reason})")
                appendLine("status=${exit.status}")
                appendLine("importance=${exit.importance}")
                appendLine("pssKb=${exit.pss} rssKb=${exit.rss}")
                appendLine("processName=${sanitizeForLog(exit.processName.orEmpty())}")
                appendLine("description=${sanitizeForLog(exit.description.orEmpty()).take(2_000)}")
                appendLine("lastPersistedPlayerSnapshot:")
                appendLine(synchronized(fileIoLock) {
                    runCatching { File(dir, PLAYER_STATE_FILE).takeIf { it.isFile }?.readText(StandardCharsets.UTF_8) ?: "unavailable" }
                        .getOrDefault("unavailable").let(::sanitizeForLog)
                })
                appendLine("lastPersistedPlaybackProgress:")
                appendLine(synchronized(fileIoLock) {
                    runCatching { File(dir, PLAYBACK_PROGRESS_FILE).takeIf { it.isFile }?.readText(StandardCharsets.UTF_8) ?: "unavailable" }
                        .getOrDefault("unavailable").let(::sanitizeForLog)
                })
                appendLine("lastPersistedMemorySnapshot:")
                appendLine(synchronized(fileIoLock) {
                    runCatching { File(dir, MEMORY_FILE).takeIf { it.isFile }?.readText(StandardCharsets.UTF_8) ?: "unavailable" }
                        .getOrDefault("unavailable").let(::sanitizeForLog)
                })
                val trace = runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) exit.traceInputStream?.use { input ->
                        val output = ByteArrayOutputStream()
                        val buffer = ByteArray(8 * 1024)
                        while (output.size() < MAX_TRACE_BYTES) {
                            val count = input.read(buffer, 0, minOf(buffer.size, MAX_TRACE_BYTES - output.size()))
                            if (count <= 0) break
                            output.write(buffer, 0, count)
                        }
                        output.toString(StandardCharsets.UTF_8.name())
                    } else null
                }.getOrNull().orEmpty()
                appendLine("systemTrace:")
                appendLine(if (trace.isBlank()) "[No system trace exposed for this exit]" else sanitizeForLog(trace))
                appendLine()
            }
            if (!isGenerationActive(generation)) return
            appendRotating(
                File(dir, EXIT_FILE),
                sanitizeForLog(text) + "\n",
                MAX_HISTORY_BYTES,
                backupCount = 3,
                durable = true,
                expectedGeneration = generation,
            )
            record(
                "system.process_exit_imported",
                "timestampMs=${exit.timestamp}; reason=${reasonName(exit.reason)}; status=${exit.status}; pssKb=${exit.pss}",
                durable = true,
            )
            if (exit.timestamp > latestImported) latestImported = exit.timestamp
        }
        if (latestImported > lastImported && isGenerationActive(generation)) {
            writeAtomic(marker, latestImported.toString(), durable = true, expectedGeneration = generation)
        }
    }

    private fun reasonName(reason: Int): String = when (reason) {
        ApplicationExitInfo.REASON_ANR -> "ANR"
        ApplicationExitInfo.REASON_CRASH -> "JAVA_CRASH"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "NATIVE_CRASH"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY"
        ApplicationExitInfo.REASON_EXIT_SELF -> "EXIT_SELF"
        ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "USER_REQUESTED"
        ApplicationExitInfo.REASON_PACKAGE_UPDATED -> "PACKAGE_UPDATED"
        ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE -> "PACKAGE_STATE_CHANGE"
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "DEPENDENCY_DIED"
        ApplicationExitInfo.REASON_OTHER -> "OTHER"
        else -> "REASON_$reason"
    }

    private fun readTrace(exit: ApplicationExitInfo): String {
        val input = runCatching { exit.traceInputStream }.getOrNull() ?: return ""
        return runCatching {
            input.use { stream ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(8 * 1024)
                var remaining = MAX_TRACE_BYTES
                while (remaining > 0) {
                    val read = stream.read(buffer, 0, minOf(buffer.size, remaining))
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                    remaining -= read
                }
                output.toString(StandardCharsets.UTF_8.name())
            }
        }.getOrDefault("")
    }

    private fun writeCrashReport(thread: Thread, throwable: Throwable) {
        val app = appContext ?: return
        val dir = directory(app)
        val report = buildString {
            appendLine("BEIXIAOGUO V2 DEBUG CRASH REPORT")
            appendLine("capturedAt=${Date()} wallMs=${System.currentTimeMillis()}")
            appendLine("package=${app.packageName}")
            appendLine("version=${versionName(app)}")
            appendLine("sdk=${Build.VERSION.SDK_INT} release=${Build.VERSION.RELEASE}")
            appendLine("manufacturer=${Build.MANUFACTURER} model=${Build.MODEL} device=${Build.DEVICE}")
            appendLine("pid=${Process.myPid()} crashedThread=${thread.name} threadId=${thread.id}")
            appendLine()
            appendLine("===== LAST PLAYER SNAPSHOT =====")
            appendLine(latestPlayerSnapshot)
            appendLine()
            appendLine("===== LAST PLAYBACK PROGRESS =====")
            appendLine(latestPlaybackProgress)
            appendLine()
            appendLine("===== LAST MEMORY SNAPSHOT =====")
            appendLine(latestMemorySnapshot)
            appendLine()
            appendLine("===== UNCAUGHT EXCEPTION =====")
            val writer = StringWriter()
            throwable.printStackTrace(PrintWriter(writer))
            appendLine(writer.toString())
            appendLine("===== RECENT BREADCRUMBS =====")
            synchronized(eventLock) {
                recentEvents.forEach { appendLine(it) }
            }
            appendLine()
            appendLine("===== PROCESS THREAD STACKS =====")
            val stacks = runCatching { Thread.getAllStackTraces() }.getOrDefault(emptyMap())
            stacks.entries
                .sortedBy { it.key.name }
                .take(MAX_STACK_THREADS)
                .forEach { (otherThread, frames) ->
                    appendLine(
                        "thread=${otherThread.name} id=${otherThread.id} state=${otherThread.state} " +
                            "daemon=${otherThread.isDaemon}",
                    )
                    frames.take(MAX_FRAMES_PER_THREAD).forEach { frame -> appendLine("  at ${frame}") }
                    appendLine()
                }
        }.let(::sanitizeForLog).take(MAX_CRASH_BYTES)

        writeAtomic(File(dir, CRASH_FILE), report + "\n", durable = true)
        appendRotating(
            File(dir, "crash-history.log"),
            "\n===== ${Date()} =====\n$report\n",
            MAX_HISTORY_BYTES,
            backupCount = 3,
            durable = true,
        )
        Log.e(TAG, "Crash report saved to ${File(dir, CRASH_FILE).absolutePath}")
    }

    private fun versionName(context: Context): String = runCatching {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    }.getOrDefault("unknown")


    private fun appendRotating(
        file: File,
        text: String,
        maxBytes: Long,
        backupCount: Int,
        durable: Boolean,
        expectedGeneration: Long? = null,
    ) {
        val bytes = text.toByteArray(StandardCharsets.UTF_8)
        synchronized(fileIoLock) {
            if (expectedGeneration != null && !isGenerationActive(expectedGeneration)) return
            file.parentFile?.mkdirs()
            if (file.exists() && file.length() + bytes.size > maxBytes) {
                for (index in backupCount downTo 1) {
                    val source = if (index == 1) file else File(file.parentFile, "${file.name}.${index - 1}")
                    val target = File(file.parentFile, "${file.name}.$index")
                    if (target.exists()) target.delete()
                    if (source.exists()) source.renameTo(target)
                }
            }
            FileOutputStream(file, true).use { output ->
                output.write(bytes)
                output.flush()
                if (durable) output.fd.sync()
            }
        }
    }


    private fun enqueueAtomicWrite(file: File, text: String, generation: Long) {
        runCatching {
            executeSnapshotTask(generation) {
                runCatching { writeAtomic(file, text, durable = false, expectedGeneration = generation) }
                    .onFailure { error ->
                        runCatching { Log.w(TAG, "Unable to persist ${file.name}: ${error.javaClass.simpleName}") }
                    }
            }
        }.onFailure { error ->
            runCatching { Log.w(TAG, "Unable to queue ${file.name}: ${error.javaClass.simpleName}") }
        }
    }


    private fun writeAtomic(
        file: File,
        text: String,
        durable: Boolean,
        expectedGeneration: Long? = null,
    ) {
        synchronized(fileIoLock) {
            if (expectedGeneration != null && !isGenerationActive(expectedGeneration)) return
            file.parentFile?.mkdirs()
            val temporary = File(file.parentFile, "${file.name}.tmp")
            FileOutputStream(temporary, false).use { output ->
                output.write(text.toByteArray(StandardCharsets.UTF_8))
                output.flush()
                if (durable) output.fd.sync()
            }
            if (file.exists() && !file.delete()) throw IllegalStateException("Unable to replace ${file.name}")
            if (!temporary.renameTo(file)) throw IllegalStateException("Unable to publish ${file.name}")
        }
    }
}
