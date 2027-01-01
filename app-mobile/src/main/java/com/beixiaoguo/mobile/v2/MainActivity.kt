package com.beixiaoguo.mobile.v2

import android.app.PictureInPictureParams
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Bundle
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.util.Rational
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.beixiaoguo.mobile.v2.update.AppUpdater
import com.beixiaoguo.mobile.v2.update.UpdateDialog
import com.beixiaoguo.mobile.v2.update.UpdateInfo
import com.beixiaoguo.mobile.v2.update.UpdateUiState
import com.beixiaoguo.player.v2.LanHandoffNetworkV2
import com.beixiaoguo.mobile.v2.cast.PhoneDiagnosticReceiverV2
import com.beixiaoguo.player.v2.DebugCrashRecorderV2
import com.beixiaoguo.mobile.v2.playback.PlaybackServiceV2
import com.beixiaoguo.mobile.v2.ui.AppThemeMode
import com.beixiaoguo.mobile.v2.ui.BeixiaoguoTheme
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

class MainActivity : ComponentActivity() {
    private var playerViewModel: PlayerViewModel? = null
    private var feedViewModel: FeedViewModel? = null
    private var updateUiState by mutableStateOf<UpdateUiState?>(null)
    private var updateCheckInProgress = false
    private var updateJob: Job? = null
    private var installReceiverRegistered = false
    private var handoffEnabled by mutableStateOf(false)
    private var handoffNetwork by mutableStateOf<LanHandoffNetworkV2?>(null)
    private var diagnosticsEnabled by mutableStateOf(false)
    private var crashDiagnosticsEnabled by mutableStateOf(false)
    private var diagnosticInboxRevision by androidx.compose.runtime.mutableIntStateOf(0)
    private var themeMode by mutableStateOf(AppThemeMode.SYSTEM)
    private var diagnosticReceiver: PhoneDiagnosticReceiverV2? = null
    private var inPip by mutableStateOf(false)
    private var pipWanted = false
    private var pipAspectRatio = 9f / 16f
    private var activityStarted = false
    private var mediaControllerFuture: ListenableFuture<MediaController>? = null
    private var followUpScanJob: Job? = null
    private var pendingDeepLink by mutableStateOf<DeepLinkV2?>(null)
    private var currentSessionProvider: (() -> MobileSessionV2?)? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private val networkProfileSequence = AtomicLong(0L)

    private val installStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != AppUpdater.ACTION_INSTALL_STATE_CHANGED) return
            val sessionId = intent.getIntExtra(AppUpdater.EXTRA_INSTALL_SESSION_ID, -1)
            val status = intent.getIntExtra(AppUpdater.EXTRA_INSTALL_STATUS, PackageInstaller.STATUS_FAILURE)
            val message = intent.getStringExtra(AppUpdater.EXTRA_INSTALL_MESSAGE).orEmpty()
            val info = updateInfoForCurrentState() ?: return
            val currentState = updateUiState
            if (currentState !is UpdateUiState.Installing &&
                currentState !is UpdateUiState.AwaitingConfirmation &&
                currentState !is UpdateUiState.Failed
            ) return
            val expectedSessionId = currentInstallSessionId()
            if (expectedSessionId != null && sessionId >= 0 && sessionId != expectedSessionId) return
            when (status) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    updateUiState = if (sessionId >= 0) UpdateUiState.AwaitingConfirmation(info, sessionId)
                    else UpdateUiState.Failed(info, "系统安装确认缺少有效会话编号")
                }
                PackageInstaller.STATUS_SUCCESS -> {
                    updateUiState = null
                    updateJob = null
                    Toast.makeText(this@MainActivity, "贝小果 V2 已更新", Toast.LENGTH_LONG).show()
                }
                else -> updateUiState = UpdateUiState.Failed(
                    info,
                    AppUpdater.installFailureMessage(status, message),
                    sessionId.takeIf { it >= 0 },
                )
            }
        }
    }

    @Suppress("UNCHECKED_CAST")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as BeixiaoguoMobileApp
        handoffEnabled = getSharedPreferences("beixiaoguo-v2-handoff", MODE_PRIVATE)
            .getBoolean("enabled", false)
        themeMode = AppThemeMode.fromId(
            getSharedPreferences("beixiaoguo-v2-ui", MODE_PRIVATE)
                .getString("theme_mode", AppThemeMode.SYSTEM.id)
        )
        val diagnosticsPrefs = getSharedPreferences(BeixiaoguoMobileApp.DIAGNOSTICS_PREFS_NAME, MODE_PRIVATE)
        diagnosticsEnabled = diagnosticsPrefs.getBoolean("receive", false)
        crashDiagnosticsEnabled = diagnosticsPrefs.getBoolean(BeixiaoguoMobileApp.KEY_CRASH_MEMORY_DIAGNOSTICS, false)
        val playerFactory = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                if (modelClass.isAssignableFrom(PlayerViewModel::class.java)) {
                    return PlayerViewModel(app.playbackOrchestrator, app.playerPool) as T
                }
                throw IllegalArgumentException("Unknown player ViewModel: " + modelClass.name)
            }
        }
        val playerViewModel = ViewModelProvider(this, playerFactory)[PlayerViewModel::class.java]
        this.playerViewModel = playerViewModel
        val feedFactory = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                if (modelClass.isAssignableFrom(FeedViewModel::class.java)) {
                    return FeedViewModel(
                        catalog = app.catalog,
                        player = playerViewModel,
                        gateway = app.coreGateway,
                        libraryStore = app.libraryStore,
                        awaitLibraryReady = app::awaitLibraryReady,
                        onNavigationStateChanged = { app.onMediaNavigationStateChanged?.invoke() },
                    ) as T
                }
                throw IllegalArgumentException("Unknown feed ViewModel: " + modelClass.name)
            }
        }
        val feedViewModel = ViewModelProvider(this, feedFactory)[FeedViewModel::class.java]
        this.feedViewModel = feedViewModel
        app.mediaNavigationDelegate = feedViewModel
        if (savedInstanceState == null) {
            pendingDeepLink = DeepLinkV2.parse(intent?.data)
        }
        setContent {
            BeixiaoguoTheme(themeMode = themeMode) {
                Box(Modifier.fillMaxSize()) {
                    MobileShellV2(
                        viewModel = feedViewModel,
                        catalog = app.catalog,
                        gateway = app.coreGateway,
                        libraryStore = app.libraryStore,
                        followUpStore = app.followUpStore,
                        followUpScanner = app.followUpScanner,
                        sessionStore = app.sessionStore,
                        inPip = inPip,
                        onEnterPip = if (canPip()) ::enterPictureInPictureManually else null,
                        pendingDeepLink = pendingDeepLink,
                        onDeepLinkConsumed = { pendingDeepLink = null },
                        onRegisterSessionProvider = { currentSessionProvider = it },
                        onCheckUpdate = { checkForUpdates(manual = true) },
                        handoffEnabled = handoffEnabled,
                        onHandoffEnabledChange = ::updateHandoffEnabled,
                        handoffNetwork = handoffNetwork,
                        onCreateHandoffDiscovery = ::createHandoffDiscoveryNetwork,
                        diagnosticsEnabled = diagnosticsEnabled,
                        onDiagnosticsEnabledChange = ::updateDiagnosticsEnabled,
                        crashDiagnosticsEnabled = crashDiagnosticsEnabled,
                        onCrashDiagnosticsEnabledChange = ::updateCrashDiagnosticsEnabled,
                        themeMode = themeMode,
                        onThemeModeChange = { next ->
                            themeMode = next
                            getSharedPreferences("beixiaoguo-v2-ui", MODE_PRIVATE).edit()
                                .putString("theme_mode", next.id).apply()
                        },
                        diagnosticInboxRevision = diagnosticInboxRevision,
                    )
                    updateUiState?.let { state ->
                        UpdateDialog(
                            state = state,
                            onUpdate = ::startUpdate,
                            onCancel = {
                                currentInstallSessionId()?.let { AppUpdater.abandonInstallSession(this@MainActivity, it) }
                                updateJob?.cancel()
                                updateUiState = null
                            },
                            onRetry = { info ->
                                currentInstallSessionId()?.let { AppUpdater.abandonInstallSession(this@MainActivity, it) }
                                startUpdate(info)
                            },
                            onContinueInstall = ::continueInstall,
                            onOpenSystemInstaller = ::openSystemInstaller,
                            onOpenBrowserDownload = ::openBrowserDownload,
                        )
                    }
                }
            }
        }
        // Only fullscreen playback is eligible for PiP; never collect the 250ms position flow here.
        lifecycleScope.launch {
            combine(
                feedViewModel.fullscreenPlayback,
                playerViewModel.uiState,
                playerViewModel.snapshot,
            ) { session, ui, snap ->
                val wanted = session != null && (ui.isPlaying || ui.status == com.beixiaoguo.player.v2.PlaybackStatus.BUFFERING)
                val w = snap.activeVideoWidth.takeIf { it > 0 } ?: session?.media?.width ?: 0
                val h = snap.activeVideoHeight.takeIf { it > 0 } ?: session?.media?.height ?: 0
                val aspect = if (w > 0 && h > 0) w.toFloat() / h.toFloat() else 9f / 16f
                wanted to aspect
            }.collect { (wanted, aspect) ->
                pipWanted = wanted
                pipAspectRatio = aspect
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) updatePipParams(wanted)
            }
        }
        lifecycleScope.launch {
            feedViewModel.fullscreenPlayback.collect { session ->
                val interactive = (getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isInteractive ?: true
                if (session != null && (activityStarted || !interactive)) {
                    connectMediaSessionIfNeeded(allowWhenStopped = !interactive)
                } else if (session == null) {
                    disconnectMediaSession()
                }
            }
        }
        lifecycleScope.launch { checkForUpdates(manual = false) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        DeepLinkV2.parse(intent.data)?.let { pendingDeepLink = it }
    }

    override fun onStart() {
        super.onStart()
        activityStarted = true
        ContextCompat.registerReceiver(
            this,
            installStateReceiver,
            IntentFilter(AppUpdater.ACTION_INSTALL_STATE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        installReceiverRegistered = true
        if (handoffEnabled) startHandoffNetwork()
        if (diagnosticsEnabled) startDiagnosticReceiver()
        startNetworkProfileTracking()
        if (feedViewModel?.fullscreenPlayback?.value != null) connectMediaSessionIfNeeded()
        feedViewModel?.onAppReturnedToForeground(suppressAutoResume = pendingDeepLink != null)
        reconcileInstallStatus()
    }

    override fun onResume() {
        super.onResume()
        val app = application as BeixiaoguoMobileApp
        if (followUpScanJob?.isActive != true) {
            followUpScanJob = lifecycleScope.launch {
                app.awaitLibraryReady()
                launch {
                    var knownIds = app.followUpStore.items.value.mapTo(HashSet()) { it.workId }
                    app.followUpStore.items.collect { items ->
                        val currentIds = items.mapTo(HashSet()) { it.workId }
                        val added = (currentIds - knownIds).isNotEmpty()
                        knownIds = currentIds
                        if (added) {
                            while (app.followUpStore.scanning.value) delay(250L)
                            app.followUpScanner.scan(force = true, scanAll = false)
                        }
                    }
                }
                app.followUpScanner.scan(force = false, scanAll = false)
                while (isActive) {
                    delay(15L * 60_000L)
                    app.followUpScanner.scan(force = false, scanAll = false)
                }
            }
        }
        val state = updateUiState
        if (state is UpdateUiState.AwaitingPermission && AppUpdater.canInstallPackages(this)) {
            startUpdate(state.info)
        } else {
            reconcileInstallStatus()
        }
    }

    override fun onStop() {
        val changingConfig = isChangingConfigurations
        activityStarted = false
        followUpScanJob?.cancel()
        followUpScanJob = null
        if (installReceiverRegistered) {
            runCatching { unregisterReceiver(installStateReceiver) }
            installReceiverRegistered = false
        }
        stopHandoffNetwork()
        stopDiagnosticReceiver()
        stopNetworkProfileTracking()
        val app = application as BeixiaoguoMobileApp
        val feed = feedViewModel
        val interactive = (getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isInteractive ?: true
        val inFullscreen = feed?.hasActiveOrPendingFullscreen() == true
        val keepMediaSession = changingConfig || isInPictureInPictureMode || (!interactive && inFullscreen)
        if (!keepMediaSession) {
            disconnectMediaSession()
        } else if (!interactive && inFullscreen) {
            // Bind before background restrictions apply. If playback is still resolving, the collector
            // above will connect again when the fullscreen session becomes available.
            connectMediaSessionIfNeeded(allowWhenStopped = true)
        }
        super.onStop()
        if (!isInPictureInPictureMode && !changingConfig) {
            when {
                !interactive && inFullscreen -> Unit
                inFullscreen -> feed?.onFullscreenBackgrounded()
                else -> playerViewModel?.pauseForBackground()
            }
        }
        // A configuration teardown must not race the new Activity's RESTORING session-store phase.
        if (!changingConfig) {
            val sessionSnapshot = if (app.sessionStore.canPersistNow()) currentSessionProvider?.invoke() else null
            if (feed != null) {
                feed.flushLibraryAndSessionForBackground(app.sessionStore, sessionSnapshot, app.followUpStore)
            } else {
                lifecycleScope.launch(Dispatchers.IO) {
                    runCatching { app.flushLibrary() }
                    if (sessionSnapshot != null) runCatching { app.sessionStore.flushNow(sessionSnapshot) }
                }
            }
        }
    }

    override fun onDestroy() {
        val changingConfig = isChangingConfigurations
        currentSessionProvider = null
        activityStarted = false
        disconnectMediaSession()
        val app = application as BeixiaoguoMobileApp
        if (!changingConfig && app.mediaNavigationDelegate === feedViewModel) app.mediaNavigationDelegate = null
        super.onDestroy()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT in Build.VERSION_CODES.O until Build.VERSION_CODES.S &&
            pipWanted && canPip()
        ) {
            runCatching { enterPictureInPictureMode(buildPipParams(autoEnter = true)) }
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip = isInPictureInPictureMode
        if (!isInPictureInPictureMode && lifecycle.currentState == Lifecycle.State.CREATED) {
            val app = application as BeixiaoguoMobileApp
            feedViewModel?.closeFullscreenPlayback(allowHandBackToFeed = false)
            disconnectMediaSession()
            // Force the player field to null even if the provider still captures the previous Compose frame.
            val closedSnapshot = if (app.sessionStore.canPersistNow()) {
                currentSessionProvider?.invoke()?.copy(fullscreenPlayer = null)
            } else null
            val feed = feedViewModel
            if (feed != null) {
                // closeFullscreenPlayback persists the final position; this ordered flush commits
                // both that LibraryStore update and the FollowUpStore notification state before exit.
                feed.flushLibraryAndSessionForBackground(app.sessionStore, closedSnapshot, app.followUpStore)
            } else {
                lifecycleScope.launch(Dispatchers.IO) {
                    runCatching { app.flushLibrary() }
                    if (closedSnapshot != null) {
                        runCatching { app.sessionStore.flushNow(closedSnapshot) }
                    }
                }
            }
        }
    }

    private fun connectMediaSessionIfNeeded(allowWhenStopped: Boolean = false) {
        if ((!activityStarted && !allowWhenStopped) || mediaControllerFuture != null) return
        val token = SessionToken(this, ComponentName(this, PlaybackServiceV2::class.java))
        var createdFuture: ListenableFuture<MediaController>? = null
        val future = MediaController.Builder(this, token)
            .setListener(object : MediaController.Listener {
                override fun onDisconnected(controller: MediaController) {
                    if (mediaControllerFuture === createdFuture) disconnectMediaSession()
                }
            })
            .buildAsync()
        createdFuture = future
        mediaControllerFuture = future
        future.addListener(
            {
                if (runCatching { future.get() }.isFailure && mediaControllerFuture === future) {
                    mediaControllerFuture = null
                }
            },
            ContextCompat.getMainExecutor(this),
        )
    }

    private fun disconnectMediaSession() {
        mediaControllerFuture?.let(MediaController::releaseFuture)
        mediaControllerFuture = null
    }

    private fun canPip(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    private fun enterPictureInPictureManually() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && canPip() &&
            feedViewModel?.fullscreenPlayback?.value != null
        ) {
            runCatching { enterPictureInPictureMode(buildPipParams(autoEnter = pipWanted)) }
        }
    }

    private fun updatePipParams(autoEnter: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && canPip()) {
            runCatching { setPictureInPictureParams(buildPipParams(autoEnter)) }
        }
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.O)
    private fun buildPipParams(autoEnter: Boolean): PictureInPictureParams {
        val safeRatio = pipAspectRatio.coerceIn(1f / 2.39f + 0.001f, 2.39f - 0.001f)
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(Rational((safeRatio * 10_000f).toInt(), 10_000))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(autoEnter).setSeamlessResizeEnabled(false)
        }
        return builder.build()
    }

    private fun startNetworkProfileTracking() {
        if (networkCallback != null) return
        val manager = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val app = application as BeixiaoguoMobileApp

        var lastNetworkHandle: Long? = manager.activeNetwork?.networkHandle
        var lastPublishedProfile: Pair<Boolean, Long?>? = null
        val publishLock = Any()

        fun publish(isWifi: Boolean, networkHandle: Long?) {
            val profile = isWifi to networkHandle
            val isNewProfile = synchronized(publishLock) {
                if (profile == lastPublishedProfile) false
                else {
                    lastPublishedProfile = profile
                    true
                }
            }
            if (!isNewProfile) return
            val sequence = networkProfileSequence.incrementAndGet()
            lifecycleScope.launch {
                runCatching { app.awaitLibraryReady() }
                if (sequence == networkProfileSequence.get()) {
                    val changed = app.libraryStore.playbackSettings.value.activeNetworkIsWifi != isWifi
                    val handleChanged = lastNetworkHandle != networkHandle
                    lastNetworkHandle = networkHandle
                    runCatching { app.libraryStore.setCurrentNetworkIsWifi(isWifi) }
                    if (changed || handleChanged) runCatching { app.coreGateway.resetNetworkPool() }
                }
            }
        }

        fun publishActiveNetwork() {
            val network = manager.activeNetwork
            if (network == null) {
                publish(false, null)
                return
            }
            val caps = manager.getNetworkCapabilities(network) ?: return
            publish(caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI), network.networkHandle)
        }

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val caps = manager.getNetworkCapabilities(network) ?: return
                publish(caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI), network.networkHandle)
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                publish(networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI), network.networkHandle)
            }

            override fun onLost(network: Network) {
                publishActiveNetwork()
            }
        }
        networkCallback = callback
        publishActiveNetwork()
        runCatching { manager.registerDefaultNetworkCallback(callback) }
            .onFailure { networkCallback = null }
    }

    private fun stopNetworkProfileTracking() {
        networkProfileSequence.incrementAndGet()
        val callback = networkCallback ?: return
        networkCallback = null
        val manager = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        runCatching { manager.unregisterNetworkCallback(callback) }
    }

    private fun updateHandoffEnabled(enabled: Boolean) {
        handoffEnabled = enabled
        getSharedPreferences("beixiaoguo-v2-handoff", MODE_PRIVATE).edit()
            .putBoolean("enabled", enabled)
            .apply()
        if (!enabled) {
            stopHandoffNetwork()
        } else if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            startHandoffNetwork()
        }
    }

    private fun updateDiagnosticsEnabled(enabled: Boolean) {
        diagnosticsEnabled = enabled
        getSharedPreferences(BeixiaoguoMobileApp.DIAGNOSTICS_PREFS_NAME, MODE_PRIVATE).edit()
            .putBoolean("receive", enabled)
            .apply()
        if (!enabled) {
            stopDiagnosticReceiver()
        } else if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            startDiagnosticReceiver()
        }
    }

    private fun updateCrashDiagnosticsEnabled(enabled: Boolean) {
        crashDiagnosticsEnabled = enabled
        getSharedPreferences(BeixiaoguoMobileApp.DIAGNOSTICS_PREFS_NAME, MODE_PRIVATE).edit()
            .putBoolean(BeixiaoguoMobileApp.KEY_CRASH_MEMORY_DIAGNOSTICS, enabled)
            .apply()
        DebugCrashRecorderV2.setEnabled(applicationContext, enabled)
    }

    private fun startDiagnosticReceiver() {
        if (!diagnosticsEnabled || diagnosticReceiver != null) return
        val receiver = PhoneDiagnosticReceiverV2(applicationContext)
        diagnosticReceiver = receiver
        receiver.start {
            runOnUiThread { diagnosticInboxRevision++ }
        }
    }

    private fun stopDiagnosticReceiver() {
        val current = diagnosticReceiver ?: return
        diagnosticReceiver = null
        current.stop()
    }

    private fun startHandoffNetwork() {
        if (!handoffEnabled || handoffNetwork != null) return
        val feed = feedViewModel ?: return
        val tablet = resources.configuration.smallestScreenWidthDp >= 600
        val version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "unknown"
        val displayName = com.beixiaoguo.mobile.v2.cast.RelayDeviceNames.currentPhoneModel()
        val network = LanHandoffNetworkV2(
            context = this,
            advertisedServiceType = LanHandoffNetworkV2.PHONE_SERVICE_TYPE,
            discoveredServiceTypes = setOf(
                LanHandoffNetworkV2.TV_SERVICE_TYPE,
                LanHandoffNetworkV2.PHONE_SERVICE_TYPE,
            ),
            displayName = displayName,
            deviceType = if (tablet) "tablet" else "phone",
            appVersion = version,
        )
        handoffNetwork = network
        network.start { request ->
            val reply = feed.acceptHandoff(request)
            com.beixiaoguo.mobile.v2.cast.PhoneHandoffResultRecordV2.record(
                context = this@MainActivity,
                deviceName = request.senderName,
                episode = request.episode,
                seriesId = request.seriesId,
                success = reply.accepted,
                outcomeUnknown = false,
                message = reply.message.ifBlank { if (reply.accepted) "本机已开始播放" else "本机未能开始播放" },
            )
            reply
        }
    }

    private fun createHandoffDiscoveryNetwork(): LanHandoffNetworkV2? {
        val tablet = resources.configuration.smallestScreenWidthDp >= 600
        val version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "unknown"
        return runCatching {
            LanHandoffNetworkV2(
                context = this,
                advertisedServiceType = LanHandoffNetworkV2.PHONE_SERVICE_TYPE,
                discoveredServiceTypes = setOf(
                    LanHandoffNetworkV2.TV_SERVICE_TYPE,
                    LanHandoffNetworkV2.PHONE_SERVICE_TYPE,
                    LanHandoffNetworkV2.DIAGNOSTIC_SERVICE_TYPE,
                ),
                displayName = com.beixiaoguo.mobile.v2.cast.RelayDeviceNames.currentPhoneModel(),
                deviceType = if (tablet) "tablet" else "phone",
                appVersion = version,
            ).also { it.startDiscoveryOnly() }
        }.getOrNull()
    }

    private fun stopHandoffNetwork() {
        val current = handoffNetwork ?: return
        handoffNetwork = null
        current.close()
    }

    private fun checkForUpdates(manual: Boolean) {
        if (updateCheckInProgress) return
        updateCheckInProgress = true
        lifecycleScope.launch {
            try {
                val info = AppUpdater.check(this@MainActivity)
                if (info != null) {
                    updateUiState = UpdateUiState.Available(info)
                } else if (manual) {
                    Toast.makeText(this@MainActivity, "当前已是最新稳定版", Toast.LENGTH_SHORT).show()
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (manual) Toast.makeText(
                    this@MainActivity,
                    "检查更新失败：" + error.javaClass.simpleName,
                    Toast.LENGTH_LONG,
                ).show()
            } finally {
                updateCheckInProgress = false
            }
        }
    }

    private fun currentInstallSessionId(): Int? = when (val state = updateUiState) {
        is UpdateUiState.Installing -> state.sessionId
        is UpdateUiState.AwaitingConfirmation -> state.sessionId
        is UpdateUiState.Failed -> state.sessionId
        else -> null
    }

    private fun updateInfoForCurrentState(): UpdateInfo? = when (val state = updateUiState) {
        is UpdateUiState.Available -> state.info
        is UpdateUiState.Downloading -> state.info
        is UpdateUiState.AwaitingPermission -> state.info
        is UpdateUiState.Installing -> state.info
        is UpdateUiState.AwaitingConfirmation -> state.info
        is UpdateUiState.Failed -> state.info
        null -> null
    }

    private fun startUpdate(info: UpdateInfo) {
        if (!AppUpdater.canInstallPackages(this)) {
            updateUiState = UpdateUiState.AwaitingPermission(info)
            runCatching {
                startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            }.onFailure {
                Toast.makeText(this, "无法打开未知来源安装授权设置", Toast.LENGTH_LONG).show()
            }
            return
        }
        updateJob?.cancel()
        updateJob = lifecycleScope.launch {
            var committedSessionId: Int? = null
            try {
                updateUiState = UpdateUiState.Downloading(info, 0)
                val apk = AppUpdater.download(this@MainActivity, info) { progress ->
                    runOnUiThread {
                        val current = updateUiState
                        if (current is UpdateUiState.Downloading && current.info == info) {
                            updateUiState = UpdateUiState.Downloading(info, progress)
                        }
                    }
                }
                updateUiState = UpdateUiState.Installing(info)
                val sessionId = withContext(Dispatchers.IO) {
                    AppUpdater.install(this@MainActivity, apk).also { committedSessionId = it }
                }
                val current = updateUiState
                if (current is UpdateUiState.Installing && current.info == info) {
                    updateUiState = UpdateUiState.Installing(info, sessionId)
                    reconcileInstallStatus()
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                committedSessionId?.let { AppUpdater.abandonInstallSession(this@MainActivity, it) }
                throw cancelled
            } catch (error: Exception) {
                updateUiState = UpdateUiState.Failed(
                    info,
                    error.message?.take(240).orEmpty().ifBlank { error.javaClass.simpleName },
                )
            }
        }
    }

    private fun continueInstall(sessionId: Int) {
        val info = updateInfoForCurrentState() ?: return
        val confirmation = AppUpdater.loadInstallConfirmation(this, sessionId)
        if (confirmation == null) {
            updateUiState = UpdateUiState.Failed(
                info,
                "系统安装确认已失效，请重试；也可以改用系统安装器打开已校验 APK。",
                sessionId,
            )
            return
        }
        try {
            startActivity(confirmation)
            updateUiState = UpdateUiState.Installing(info, sessionId)
        } catch (error: Exception) {
            updateUiState = UpdateUiState.Failed(
                info,
                "无法打开系统安装确认：" + error.javaClass.simpleName,
                sessionId,
            )
        }
    }

    private fun openSystemInstaller(info: UpdateInfo) {
        if (!AppUpdater.canInstallPackages(this)) {
            updateUiState = UpdateUiState.AwaitingPermission(info)
            runCatching {
                startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            }
            return
        }
        updateJob?.cancel()
        updateJob = lifecycleScope.launch {
            try {
                val apk = AppUpdater.findVerifiedCachedApk(this@MainActivity, info)
                    ?: AppUpdater.download(this@MainActivity, info) { }
                val uri = FileProvider.getUriForFile(this@MainActivity, "$packageName.updateprovider", apk)
                val intent = Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(intent)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                updateUiState = UpdateUiState.Failed(
                    info,
                    "无法打开已校验安装包：" + error.javaClass.simpleName,
                )
            }
        }
    }

    private fun openBrowserDownload(info: UpdateInfo) {
        val url = AppUpdater.browserDownloadUrl(info)
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.onFailure {
            Toast.makeText(this, "无法打开浏览器下载页面", Toast.LENGTH_LONG).show()
        }
    }

    private fun reconcileInstallStatus() {
        val state = updateUiState
        val sessionId = when (state) {
            is UpdateUiState.Installing -> state.sessionId
            is UpdateUiState.AwaitingConfirmation -> state.sessionId
            is UpdateUiState.Failed -> state.sessionId
            else -> null
        } ?: return
        val info = updateInfoForCurrentState() ?: return
        val status = AppUpdater.readInstallStatus(this, sessionId) ?: return
        when (status.status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION ->
                updateUiState = UpdateUiState.AwaitingConfirmation(info, sessionId)
            PackageInstaller.STATUS_SUCCESS -> updateUiState = null
            else -> updateUiState = UpdateUiState.Failed(
                info,
                AppUpdater.installFailureMessage(status.status, status.message),
                sessionId,
            )
        }
    }
}
