@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.beixiaoguo.mobile.v2.ui

import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import android.app.Activity
import android.graphics.Bitmap
import android.os.SystemClock
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.view.HapticFeedbackConstants
import android.content.pm.ActivityInfo
import android.widget.Toast
import android.view.TextureView
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Switch
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Leaderboard
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Leaderboard
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.beixiaoguo.domain.v2.CatalogPageV2
import com.beixiaoguo.domain.v2.CoreCatalogV2
import com.beixiaoguo.domain.v2.LibraryPlaybackSettingsV2
import com.beixiaoguo.domain.v2.LibraryRecord
import com.beixiaoguo.domain.v2.EpisodeV2
import com.beixiaoguo.domain.v2.LibraryStoreV2
import com.beixiaoguo.domain.v2.SeriesSeasonV2
import com.beixiaoguo.domain.v2.WorkCardV2
import com.beixiaoguo.domain.v2.WorkDetailV2
import com.beixiaoguo.ffi.v2.CoreV2Gateway
import com.beixiaoguo.player.v2.HandoffDeviceV2
import com.beixiaoguo.player.v2.LanHandoffNetworkV2
import com.beixiaoguo.player.v2.PlaybackPosition
import com.beixiaoguo.player.v2.SmoothDanmakuLayer
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Semaphore
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.automirrored.filled.ArrowBackIos
import com.beixiaoguo.mobile.v2.*
import com.beixiaoguo.mobile.v2.secureArtworkUrl
import com.beixiaoguo.player.v2.PlaybackStatus

private enum class PlayerMorePageV2 { MAIN, SPEED, QUALITY, SLEEP }

private sealed interface PlayerTouchOutcomeV2 {
    data object Up : PlayerTouchOutcomeV2
    data class Moved(
        val delta: Offset,
        val uptimeMillis: Long,
        val position: Offset,
    ) : PlayerTouchOutcomeV2
}

internal fun episodeSegmentIndexV2(episodeIndex: Int, episodeCount: Int): Int {
    if (episodeCount <= 0) return 0
    return episodeIndex.coerceIn(0, episodeCount - 1) / 100
}

internal fun shouldCommitEpisodeSwipeV2(
    deltaY: Float,
    velocityY: Float,
    heightPx: Float,
    fastSwipeThresholdPx: Float,
): Boolean =
    abs(deltaY) > heightPx / 6f ||
        (abs(velocityY) > fastSwipeThresholdPx && velocityY * deltaY > 0f)

internal fun shouldToggleDoubleSpeedGestureV2(
    wasLocked: Boolean,
    deltaY: Float,
    thresholdPx: Float,
): Boolean = if (wasLocked) deltaY < -thresholdPx else deltaY > thresholdPx

internal fun brightnessFromSwipeV2(startBrightness: Float, deltaX: Float, widthPx: Float): Float =
    (startBrightness + deltaX / widthPx.coerceAtLeast(1f)).coerceIn(0.05f, 1f)

@Composable
fun FullscreenPlayerScreenV2(
    session: MobileEpisodeSessionV2,
    viewModel: FeedViewModel,
    catalog: CoreCatalogV2,
    handoffNetwork: LanHandoffNetworkV2?,
    playbackSettings: LibraryPlaybackSettingsV2,
    danmakuEnabled: Boolean,
    danmaku: List<com.beixiaoguo.domain.v2.DanmakuMessageV2>,
    onClose: () -> Unit,
    onToggleDanmaku: () -> Unit,
    onToggleAutoplay: () -> Unit,
    onCycleQuality: () -> Unit,
    onPlayEpisode: (Int) -> Unit,
    onBuildDiagnostics: suspend () -> String,
    onReadMediaProxyStatus: suspend () -> String,
    onCreateHandoffDiscovery: () -> LanHandoffNetworkV2? = { null },
    isFavorite: Boolean = false,
    onToggleFavorite: () -> Unit = {},
    onOpenSeries: () -> Unit = {},
    onCheckUpdate: () -> Unit = {},
    watchedEpisodeIndices: Set<Int> = emptySet(),
    inPip: Boolean = false,
    onEnterPip: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val screenConfiguration = androidx.compose.ui.platform.LocalConfiguration.current
    val isLandscape = screenConfiguration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    // Use smallest width, not current orientation width, so a landscape phone does not become a tablet.
    val isTablet = screenConfiguration.smallestScreenWidthDp >= 600
    val scope = rememberCoroutineScope()
    val playerState by viewModel.playbackUiState.collectAsState()
    val feedState by viewModel.state.collectAsState()
    val playbackLabState by viewModel.playbackLabStore.state.collectAsState()
    val savedSpeed by androidx.compose.runtime.rememberUpdatedState(playbackSettings.speed)
    val activePlayingState by androidx.compose.runtime.rememberUpdatedState(playerState.isPlaying)
    var discoveryNetwork by remember { mutableStateOf<LanHandoffNetworkV2?>(null) }
    val activeHandoffNetwork = handoffNetwork ?: discoveryNetwork
    val emptyHandoffDevicesFlow = remember {
        kotlinx.coroutines.flow.MutableStateFlow<List<com.beixiaoguo.player.v2.HandoffDeviceV2>>(emptyList())
    }
    val handoffDevices by (activeHandoffNetwork?.devices ?: emptyHandoffDevicesFlow).collectAsState()
    var handoffMessage by remember { mutableStateOf("") }
    var handoffSending by remember { mutableStateOf(false) }
    var handoffDialogVisible by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var episodesVisible by remember { mutableStateOf(false) }
    var episodeSegment by rememberSaveable(session.card.hardKey) { mutableIntStateOf(session.episodeIndex / 100) }
    var diagnostics by remember { mutableStateOf("") }
    var diagnosticsVisible by remember { mutableStateOf(false) }
    var statsVisible by remember { mutableStateOf(false) }
    var sleepMinutes by rememberSaveable { mutableIntStateOf(0) }
    var sleepDeadlineMs by rememberSaveable { androidx.compose.runtime.mutableLongStateOf(0L) }
    var sleepEndClock by rememberSaveable { mutableStateOf("") }
    var temporarilyFast by remember { mutableStateOf(false) }
    var gestureActive by remember { mutableStateOf(false) }
    var doubleSpeedGestureLocked by rememberSaveable { mutableStateOf(false) }
    var speedBeforeDoubleLock by rememberSaveable {
        mutableStateOf(if (abs(playbackSettings.speed - 2f) < 0.01f) 1f else playbackSettings.speed)
    }
    var brightness by remember { mutableStateOf(1f) }
    var gestureLabel by remember { mutableStateOf("") }
    var isSeeking by remember { mutableStateOf(false) }
    var seekBarDragging by remember { mutableStateOf(false) }
    var seekPreviewMs by remember { mutableStateOf(0L) }
    var seekStartMs by remember { mutableStateOf(0L) }
    var seekPreviewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var seekCaptureJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var moreMenuExpanded by remember { mutableStateOf(false) }
    var morePage by remember { mutableStateOf(PlayerMorePageV2.MAIN) }
    var touchLocked by rememberSaveable { mutableStateOf(false) }
    var searchDialogVisible by remember { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var searchSubmittedQuery by rememberSaveable { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<WorkCardV2>>(emptyList()) }
    var searchLoading by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf("") }
    var inPlayerSearchSeq by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var hotSearchTerms by remember { mutableStateOf<List<String>>(emptyList()) }
    var searchSuggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var seriesSeasons by remember(session.card.id) { mutableStateOf(emptyList<SeriesSeasonV2>()) }
    var resumeAfterSearch by remember { mutableStateOf(false) }
    var compactSpeedMenuVisible by remember { mutableStateOf(false) }

    fun choosePlaybackSpeed(speed: Float) {
        doubleSpeedGestureLocked = false
        temporarilyFast = false
        if (abs(speed - 2f) >= 0.01f) speedBeforeDoubleLock = speed
        viewModel.setFullscreenSpeed(speed)
    }
    fun openInPlayerSearch() {
        resumeAfterSearch = playerState.isPlaying
        if (resumeAfterSearch) viewModel.pauseFullscreenPlayback()
        searchDialogVisible = true
        controlsVisible = true
        moreMenuExpanded = false
        compactSpeedMenuVisible = false
    }
    fun closePlayerSearch(resumePreviousPlayback: Boolean = true) {
        searchDialogVisible = false
        if (resumePreviousPlayback && resumeAfterSearch) viewModel.resumeFullscreenPlayback()
        resumeAfterSearch = false
    }
    fun selectSeason(season: SeriesSeasonV2) {
        episodesVisible = false
        viewModel.loadDetailAndStartFullscreen(
            session.card.copy(
                id = season.seriesId,
                title = season.title,
                coverUrl = season.coverUrl,
                episodeCount = season.episodeCount,
            )
        )
    }
    val playHandoffDevices = handoffDevices.filterNot { it.serviceType.trim().lowercase().startsWith("_kaixinguo-diagnostic._tcp") }
    LaunchedEffect(handoffDialogVisible, handoffNetwork) {
        when {
            handoffNetwork != null -> discoveryNetwork = null
            handoffDialogVisible && discoveryNetwork == null -> {
                discoveryNetwork = runCatching { onCreateHandoffDiscovery() }.getOrNull()
            }
            !handoffDialogVisible -> discoveryNetwork = null
        }
    }
    DisposableEffect(discoveryNetwork) {
        val active = discoveryNetwork
        onDispose { active?.close() }
    }
    BackHandler(enabled = !inPip && episodesVisible && isTablet) { episodesVisible = false }
    LaunchedEffect(inPip) {
        if (inPip) {
            brightness = 1f
            controlsVisible = false
            episodesVisible = false
            moreMenuExpanded = false
            compactSpeedMenuVisible = false
            handoffDialogVisible = false
            searchDialogVisible = false
            diagnosticsVisible = false
            statsVisible = false
        }
    }

    val sendHandoff: (HandoffDeviceV2) -> Unit = { target ->
        val network = activeHandoffNetwork
        if (network == null) {
            handoffMessage = "接力服务未启动"
        } else if (!handoffSending) {
            handoffSending = true
            handoffMessage = "正在接力到 ${target.displayName}…"
            scope.launch {
                val wasPlayingBeforeHandoff = viewModel.isFullscreenPlaying()
                if (wasPlayingBeforeHandoff) viewModel.pauseFullscreenPlayback()
                val result = runCatching {
                    network.sendPlay(
                        target = target,
                        seriesId = session.card.id,
                        episode = session.episodeIndex + 1,
                        positionMs = viewModel.currentPlaybackPositionMs(),
                        seriesTitle = session.card.title,
                    )
                }.getOrNull()
                val handoffSuccess = result?.accepted == true
                val handoffMessageText = if (handoffSuccess) {
                    handoffDialogVisible = false
                    "投屏成功：${target.displayName} · ${session.card.title} 第 ${session.episodeIndex + 1} 集"
                } else {
                    if (wasPlayingBeforeHandoff) viewModel.resumeFullscreenPlayback()
                    "投屏失败：${result?.message ?: "网络不可用"}"
                }
                com.beixiaoguo.mobile.v2.cast.PhoneHandoffResultRecordV2.record(
                    context = context,
                    deviceName = target.displayName,
                    episode = session.episodeIndex + 1,
                    seriesId = session.card.id,
                    success = handoffSuccess,
                    outcomeUnknown = result == null,
                    message = result?.message ?: "未收到有效接力回执",
                )
                handoffMessage = handoffMessageText
                // The success branch closes the picker, so give the user a visible,
                // immediate confirmation that the TV actually acknowledged playback.
                Toast.makeText(context, handoffMessageText, Toast.LENGTH_LONG).show()
                handoffSending = false
            }
        }
    }
    var currentClock by remember { mutableStateOf(SimpleDateFormat("HH:mm", Locale.ROOT).format(Date())) }
    fun readBatteryStatus(): Pair<Int, Boolean> {
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val percentage = if (level >= 0 && scale > 0) (level * 100 / scale).coerceIn(0, 100) else -1
        val status = battery?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        return percentage to charging
    }
    var batteryPercent by remember(context) { mutableStateOf(readBatteryStatus().first) }
    var batteryCharging by remember(context) { mutableStateOf(readBatteryStatus().second) }
    val batteryReceiver = remember(context) {
        object : BroadcastReceiver() {
            override fun onReceive(receiverContext: Context?, intent: Intent?) {
                val battery = intent ?: return
                val level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
                batteryPercent = if (level >= 0 && scale > 0) (level * 100 / scale).coerceIn(0, 100) else -1
                val status = battery.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                batteryCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                    status == BatteryManager.BATTERY_STATUS_FULL
            }
        }
    }
    DisposableEffect(context, batteryReceiver) {
        val sticky = ContextCompat.registerReceiver(
            context, batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        if (sticky != null) batteryReceiver.onReceive(context, sticky)
        onDispose { runCatching { context.unregisterReceiver(batteryReceiver) } }
    }
    val localView = LocalView.current
    LaunchedEffect(Unit) {
        while (true) {
            currentClock = SimpleDateFormat("HH:mm", Locale.ROOT).format(Date())
            delay(30_000L)
        }
    }
    LaunchedEffect(session.media.streamId, feedState.lastTransitionWasAuto, playbackSettings.suppressControlsOnAutoNext) {
        controlsVisible = !(feedState.lastTransitionWasAuto && playbackSettings.suppressControlsOnAutoNext)
    }
    val activity = context as? Activity
    val rotationPolicy = remember(activity) { activity?.let(::PlayerRotationV2) }
    LaunchedEffect(rotationPolicy, touchLocked) {
        rotationPolicy?.setLocked(touchLocked)
    }
    DisposableEffect(rotationPolicy) { onDispose { rotationPolicy?.close() } }
    var fullscreenTexture by remember { mutableStateOf<TextureView?>(null) }
    // Once a user manually rotates, keep the fullscreen Surface stable instead of repeatedly
    // handing ownership back and forth between the feed TextureView and fullscreen TextureView.
    var manualRotationUsed by remember { mutableStateOf(false) }
    // Automatic orientation changes and PiP also hand ownership to the fullscreen surface.
    // Keep that decision sticky after returning to portrait/fullscreen to avoid a surface swap.
    LaunchedEffect(isLandscape, inPip) {
        if (isLandscape || inPip) manualRotationUsed = true
    }
    // Never reuse the underlying Feed surface in PiP so the floating window stays full-bleed.
    val useUnderlyingFeedSurface = session.seamlessFromFeed && !manualRotationUsed && !isLandscape && !isTablet && !inPip &&
        playbackLabState.activeConfig.transitionModeId != com.beixiaoguo.player.v2.EpisodeTransitionMode.DUAL_RELAY.id
    val hideSystemBars = isLandscape || inPip || (isTablet && !episodesVisible)
    var episodeSwipeOffset by remember(session.media.streamId) { mutableStateOf(0f) }
    var episodeSwipeAnimJob by remember(session.media.streamId) { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    DisposableEffect(session.media.streamId) {
        onDispose { episodeSwipeAnimJob?.cancel() }
    }
    androidx.compose.runtime.DisposableEffect(activity) {
        val window = activity?.window
        val controller = window?.let { WindowInsetsControllerCompat(it, it.decorView) }
        val oldBehavior = controller?.systemBarsBehavior
        val oldLightStatus = controller?.isAppearanceLightStatusBars
        val oldLightNavigation = controller?.isAppearanceLightNavigationBars
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
            controller?.let { activeController ->
                if (oldBehavior != null) activeController.systemBarsBehavior = oldBehavior
                if (oldLightStatus != null) activeController.isAppearanceLightStatusBars = oldLightStatus
                if (oldLightNavigation != null) activeController.isAppearanceLightNavigationBars = oldLightNavigation
            }
            window?.decorView?.keepScreenOn = false
        }
    }
    androidx.compose.runtime.DisposableEffect(activity, hideSystemBars) {
        val window = activity?.window
        val controller = window?.let { WindowInsetsControllerCompat(it, it.decorView) }
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (hideSystemBars) controller?.hide(WindowInsetsCompat.Type.systemBars())
        else controller?.show(WindowInsetsCompat.Type.systemBars())
        onDispose { if (hideSystemBars) controller?.show(WindowInsetsCompat.Type.systemBars()) }
    }
    LaunchedEffect(useUnderlyingFeedSurface, session.logicalKey) {
        if (useUnderlyingFeedSurface) viewModel.reattachSharedFeedTexture(session)
    }
    androidx.compose.runtime.SideEffect {
        activity?.window?.decorView?.keepScreenOn = playerState.isPlaying
    }
    LaunchedEffect(session.episodeIndex) { episodeSegment = session.episodeIndex / 100 }
    LaunchedEffect(session.card.id) {
        seriesSeasons = try {
            catalog.getSeriesSeasons(session.card.id)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            emptyList()
        }
    }
    LaunchedEffect(
        session.media.streamId, controlsVisible, playerState.isPlaying,
        moreMenuExpanded, compactSpeedMenuVisible, isSeeking, seekBarDragging, temporarilyFast, gestureActive,
        handoffDialogVisible, searchDialogVisible, episodesVisible, diagnosticsVisible,
    ) {
        if (controlsVisible && playerState.isPlaying && !moreMenuExpanded && !compactSpeedMenuVisible &&
            !isSeeking && !seekBarDragging && !temporarilyFast && !gestureActive && !handoffDialogVisible && !searchDialogVisible &&
            !episodesVisible && !diagnosticsVisible
        ) {
            delay(3_000L)
            if (!moreMenuExpanded && !compactSpeedMenuVisible && !isSeeking && !seekBarDragging && !temporarilyFast && !gestureActive &&
                !handoffDialogVisible && !searchDialogVisible && !episodesVisible && !diagnosticsVisible
            ) controlsVisible = false
        }
    }
    LaunchedEffect(sleepDeadlineMs) {
        if (sleepDeadlineMs > 0L) {
            val remainingMs = sleepDeadlineMs - System.currentTimeMillis()
            if (remainingMs > 0L) delay(remainingMs)
            viewModel.pauseFullscreenPlayback()
            sleepMinutes = 0
            sleepDeadlineMs = 0L
            sleepEndClock = ""
            controlsVisible = true
            Toast.makeText(context, "定时关闭已暂停播放", Toast.LENGTH_SHORT).show()
        }
    }

    fun runInPlayerSearch(term: String = searchQuery) {
        val normalized = term.trim()
        if (normalized.isBlank()) return
        val requestSeq = ++inPlayerSearchSeq
        searchQuery = normalized
        searchSubmittedQuery = normalized
        searchSuggestions = emptyList()
        searchLoading = true
        searchError = ""
        scope.launch {
            try {
                val page = catalog.searchPage(normalized)
                if (requestSeq == inPlayerSearchSeq) searchResults = page.items.take(30)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (requestSeq == inPlayerSearchSeq) {
                    searchError = "搜索失败：" + failure.javaClass.simpleName
                    searchResults = emptyList()
                }
            } finally {
                if (requestSeq == inPlayerSearchSeq) searchLoading = false
            }
        }
    }

    LaunchedEffect(searchDialogVisible, searchQuery, searchSubmittedQuery) {
        if (!searchDialogVisible) {
            searchSuggestions = emptyList()
            return@LaunchedEffect
        }
        val normalized = searchQuery.trim()
        if (normalized.isEmpty()) {
            searchSuggestions = emptyList()
            if (hotSearchTerms.isEmpty()) {
                hotSearchTerms = try {
                    parseHotSearchTermsInPlayerV2(catalog.hotSearchJson())
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    emptyList()
                }
            }
        } else if (normalized == searchSubmittedQuery) {
            searchSuggestions = emptyList()
        } else {
            delay(220L)
            searchSuggestions = try {
                parseSuggestionTermsInPlayerV2(catalog.searchSuggestionsJson(normalized))
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                emptyList()
            }
        }
    }

    val keyboardFocus = remember { FocusRequester() }
    LaunchedEffect(searchDialogVisible, inPip) {
        if (!searchDialogVisible && !inPip) runCatching { keyboardFocus.requestFocus() }
    }

    PlayerTheme {
    Box(
        Modifier.fillMaxSize()
            .background(if (useUnderlyingFeedSurface) Color.Transparent else Color.Black)
            .focusRequester(keyboardFocus)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (searchDialogVisible || inPip || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Spacebar -> { viewModel.toggleFullscreenPlayback(); true }
                    Key.DirectionLeft -> { viewModel.seekFullscreenBy(-10_000L); true }
                    Key.DirectionRight -> { viewModel.seekFullscreenBy(10_000L); true }
                    Key.DirectionUp -> { viewModel.stepEpisode(-1); true }
                    Key.DirectionDown -> { viewModel.stepEpisode(1); true }
                    Key.Escape -> { onClose(); true }
                    else -> false
                }
            }
    ) {
        Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
        val vw = feedState.playerSnapshot.activeVideoWidth.takeIf { it > 0 }
            ?: playerState.videoWidth.takeIf { it > 0 } ?: session.media.width
        val vh = feedState.playerSnapshot.activeVideoHeight.takeIf { it > 0 }
            ?: playerState.videoHeight.takeIf { it > 0 } ?: session.media.height
        val videoRatio = if (vw > 0 && vh > 0) vw.toFloat() / vh.toFloat() else null
        val videoModifier = if (videoRatio != null && videoRatio > 0f) {
            Modifier.align(Alignment.Center).aspectRatio(videoRatio, matchHeightConstraintsFirst = videoRatio < 1f)
        } else Modifier.fillMaxSize()
        if (!useUnderlyingFeedSurface) {
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    translationY = episodeSwipeOffset
                }
            ) {
                val activeSlotId = feedState.playerSnapshot.activeSlotId
                val warmupSlotId = feedState.playerSnapshot.warmupSlotId
                val hasDualCoreWarmupSlot =
                    warmupSlotId.isNotBlank() || viewModel.currentWarmupSlotId().isNotBlank()
                val useDualRelayTextures =
                    playbackLabState.activeConfig.transitionModeId == com.beixiaoguo.player.v2.EpisodeTransitionMode.DUAL_RELAY.id &&
                        hasDualCoreWarmupSlot
                if (useDualRelayTextures) {
                    val warmW = feedState.playerSnapshot.warmupVideoWidth
                    val warmH = feedState.playerSnapshot.warmupVideoHeight
                    val warmRatio = if (warmW > 0 && warmH > 0) warmW.toFloat() / warmH.toFloat() else videoRatio
                    val prerenderFirstFrame = playbackLabState.activeConfig.relayPrerenderFirstFrame
                    AndroidView(
                        factory = { ctx ->
                            DualSlotVideoHostV2(ctx).also { host ->
                                viewModel.setDualSlotVisualSwapHandler { nextActiveSlotId ->
                                    // Do not mutate Compose State on this synchronous handoff callback:
                                    // StateFlow may still identify the old slot for one frame.
                                    host.showActiveSlot(nextActiveSlotId)
                                    val nextTexture = host.textureForSlot(nextActiveSlotId)
                                    viewModel.attachFullscreenSlotTexture(nextActiveSlotId, nextTexture)
                                }
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                        update = { host ->
                            val liveActiveSlotId = viewModel.currentActiveSlotId()
                            val liveWarmupSlotId = viewModel.currentWarmupSlotId()
                            host.setKeepScreenOnAll(playerState.isPlaying)
                            // Do not apply a ratio derived from a stale snapshot to a newly promoted slot.
                            if (liveActiveSlotId == activeSlotId) {
                                host.updateSlotAspectRatio(liveActiveSlotId, videoRatio)
                                if (liveWarmupSlotId.isNotBlank()) {
                                    host.updateSlotAspectRatio(liveWarmupSlotId, warmRatio)
                                }
                            }
                            host.showActiveSlot(liveActiveSlotId)
                            val activeTexture = host.textureForSlot(liveActiveSlotId)
                            fullscreenTexture = activeTexture
                            viewModel.attachFullscreenSlotTexture(liveActiveSlotId, activeTexture)
                            if (prerenderFirstFrame && liveWarmupSlotId.isNotBlank()) {
                                viewModel.attachFullscreenSlotTexture(
                                    liveWarmupSlotId,
                                    host.textureForSlot(liveWarmupSlotId),
                                )
                            }
                        },
                        onRelease = { host ->
                            viewModel.setDualSlotVisualSwapHandler(null)
                            host.allTextures().forEach { released ->
                                if (fullscreenTexture === released) fullscreenTexture = null
                                viewModel.detachFullscreenTexture(released)
                            }
                        },
                    )
                } else {
                    AndroidView(
                        factory = { TextureView(it).apply { isOpaque = true; keepScreenOn = true } },
                        modifier = videoModifier,
                        update = {
                            fullscreenTexture = it
                            it.keepScreenOn = playerState.isPlaying
                            viewModel.attachFullscreenTexture(session, it)
                        },
                        onRelease = { released ->
                            if (fullscreenTexture === released) fullscreenTexture = null
                            viewModel.detachFullscreenTexture(released)
                        },
                    )
                }
            }
        }
        val fullscreenError = playerState.errorMessage.ifBlank { feedState.playerSnapshot.activeErrorClass }
        if (fullscreenError.isNotBlank()) {
            Column(
                Modifier.align(Alignment.Center).background(Color(0xDD111116), RoundedCornerShape(12.dp)).padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("正片播放失败：${fullscreenError.take(160)}", color = Color(0xFFFFB4AB))
                Button(onClick = {
                    onPlayEpisode(feedState.failedFullscreenEpisodeIndex ?: session.episodeIndex)
                }) { Text(if (feedState.failedFullscreenEpisodeIndex != null) "重试该集" else "重试当前集") }
            }
        } else if (feedState.fullscreenNotice.isNotBlank()) {
            androidx.compose.material3.Surface(
                modifier = Modifier.align(Alignment.Center),
                color = Color(0xDD111116),
                contentColor = Color.White,
                shape = RoundedCornerShape(12.dp),
            ) {
                Text(
                    feedState.fullscreenNotice,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                    fontSize = 14.sp,
                )
            }
        }
        if (!inPip && danmakuEnabled && danmaku.isNotEmpty()) {
            SmoothDanmakuLayer(
                messages = danmaku,
                enabled = true,
                isPlaying = playerState.isPlaying,
                positionMsProvider = viewModel::currentPlaybackPositionMs,
                modifier = Modifier.fillMaxSize().padding(top = MobileDanmakuLayoutV2.topInsetDp(isLandscape).dp),
                laneCount = 4,
                fontSize = 14.sp,
            )
        }
        if (!inPip && brightness < 0.999f) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = ((1f - brightness) * 0.8f).coerceIn(0f, 0.8f))))
        }
        if (!inPip && isSeeking) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.52f)))
        }
        if (!inPip) {
        Box(
            Modifier.fillMaxSize()
                .pointerInput(session.media.streamId, touchLocked) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        gestureActive = true
                        try {
                            if (touchLocked) {
                                if (!controlsVisible) controlsVisible = true
                                else Toast.makeText(context, "触摸已锁定，请点锁图标解除", Toast.LENGTH_SHORT).show()
                                while (true) {
                                    val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                    if (!c.pressed) break
                                    c.consume()
                                }
                                return@awaitEachGesture
                            }

                            val slop = viewConfiguration.touchSlop
                            val touch = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                                var result: PlayerTouchOutcomeV2? = null
                                while (result == null) {
                                    val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                                    result = when {
                                        c == null || !c.pressed -> PlayerTouchOutcomeV2.Up
                                        (c.position - down.position).getDistance() > slop -> {
                                            c.consume()
                                            PlayerTouchOutcomeV2.Moved(
                                                delta = c.position - down.position,
                                                uptimeMillis = c.uptimeMillis,
                                                position = c.position,
                                            )
                                        }
                                        else -> null
                                    }
                                }
                                result
                            }

                            when {
                                touch == null -> {
                                    // Hold at 2x; swipe down to lock, then swipe up on a later hold to unlock.
                                    val wasLocked = doubleSpeedGestureLocked || abs(savedSpeed - 2f) < 0.01f
                                    val baseSpeed = if (wasLocked) speedBeforeDoubleLock else savedSpeed
                                    // Resume first: resumePlayback applies the persistent speed, so apply temporary 2x afterward.
                                    if (!activePlayingState) viewModel.resumeFullscreenPlayback()
                                    if (!wasLocked) {
                                        speedBeforeDoubleLock = baseSpeed
                                        temporarilyFast = true
                                        viewModel.setTemporaryFullscreenSpeed(2f)
                                        gestureLabel = "2× 临时加速 · 下滑锁定"
                                    } else {
                                        temporarilyFast = false
                                        gestureLabel = "2× 已锁定 · 上滑取消"
                                    }
                                    localView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)

                                    val threshold = 40.dp.toPx()
                                    var swiped = false
                                    var lifted = false
                                    try {
                                        while (true) {
                                            val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                            if (!c.pressed) {
                                                lifted = true
                                                break
                                            }
                                            c.consume()
                                            val dy = c.position.y - down.position.y
                                            val wantsToggle = shouldToggleDoubleSpeedGestureV2(wasLocked, dy, threshold)
                                            if (wantsToggle != swiped) {
                                                swiped = wantsToggle
                                                gestureLabel = when {
                                                    wantsToggle && wasLocked -> "↑ 松手取消锁定"
                                                    wantsToggle -> "↓ 松手锁定 2×"
                                                    wasLocked -> "2× 已锁定 · ↑滑动取消"
                                                    else -> "2× 临时加速 · ↓滑动锁定"
                                                }
                                                localView.performHapticFeedback(HapticFeedbackConstants.TEXT_HANDLE_MOVE)
                                            }
                                        }
                                    } finally {
                                        val toggle = lifted && swiped
                                        when {
                                            wasLocked && toggle -> {
                                                doubleSpeedGestureLocked = false
                                                temporarilyFast = false
                                                viewModel.setFullscreenSpeed(baseSpeed)
                                                gestureLabel = "已恢复 " + formatSpeedV2(baseSpeed) + "×"
                                                scope.launch {
                                                    delay(900L)
                                                    gestureLabel = ""
                                                }
                                            }
                                            !wasLocked && toggle -> {
                                                doubleSpeedGestureLocked = true
                                                temporarilyFast = false
                                                viewModel.setFullscreenSpeed(2f)
                                                gestureLabel = "已锁定 2×，长按上滑可取消"
                                                scope.launch {
                                                    delay(1200L)
                                                    gestureLabel = ""
                                                }
                                            }
                                            !wasLocked -> {
                                                viewModel.setTemporaryFullscreenSpeed(baseSpeed)
                                                temporarilyFast = false
                                                gestureLabel = ""
                                            }
                                            else -> {
                                                temporarilyFast = false
                                                gestureLabel = ""
                                            }
                                        }
                                    }
                                }

                                touch == PlayerTouchOutcomeV2.Up -> {
                                    if (!controlsVisible) controlsVisible = true
                                    else viewModel.toggleFullscreenPlayback()
                                }

                                touch is PlayerTouchOutcomeV2.Moved && abs(touch.delta.y) > abs(touch.delta.x) -> {
                                    // Vertical swipe: switch episodes from any horizontal position.
                                    val nextTarget = ((session.episodeIndex + 1) until session.detail.episodes.size)
                                        .firstOrNull { session.detail.episodes[it].playable }
                                    val previousTarget = (session.episodeIndex - 1 downTo 0)
                                        .firstOrNull { session.detail.episodes[it].playable }
                                    fun targetFor(dy: Float): Int? = if (dy < 0f) nextTarget else previousTarget
                                    episodeSwipeAnimJob?.cancel()
                                    episodeSwipeAnimJob = null

                                    val tracker = VelocityTracker()
                                    tracker.addPosition(down.uptimeMillis, down.position)
                                    tracker.addPosition(touch.uptimeMillis, touch.position)
                                    var dy = touch.delta.y
                                    var lifted = false
                                    if (!useUnderlyingFeedSurface) {
                                        episodeSwipeOffset = if (targetFor(dy) != null) dy else dy / 4f
                                    }

                                    while (true) {
                                        val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                        tracker.addPosition(c.uptimeMillis, c.position)
                                        if (!c.pressed) {
                                            lifted = true
                                            break
                                        }
                                        c.consume()
                                        dy = c.position.y - down.position.y
                                        if (!useUnderlyingFeedSurface) {
                                            episodeSwipeOffset = if (targetFor(dy) != null) dy else dy / 4f
                                        }
                                    }

                                    val targetIndex = targetFor(dy)
                                    val farEnough = shouldCommitEpisodeSwipeV2(
                                        deltaY = dy,
                                        velocityY = tracker.calculateVelocity().y,
                                        heightPx = size.height.toFloat(),
                                        fastSwipeThresholdPx = 700.dp.toPx(),
                                    )
                                    if (!lifted || targetIndex == null || !farEnough) {
                                        if (!useUnderlyingFeedSurface) {
                                            val initialOffset = episodeSwipeOffset
                                            episodeSwipeAnimJob?.cancel()
                                            episodeSwipeAnimJob = scope.launch {
                                                animate(
                                                    initialValue = initialOffset,
                                                    targetValue = 0f,
                                                    animationSpec = tween(150),
                                                ) { value, _ -> episodeSwipeOffset = value }
                                                episodeSwipeOffset = 0f
                                            }
                                        }
                                        gestureLabel = if (lifted && targetIndex == null && abs(dy) > 50.dp.toPx()) {
                                            if (dy < 0f) "已经是最后一集" else "已经是第一集"
                                        } else ""
                                        if (gestureLabel.isNotBlank()) {
                                            scope.launch {
                                                delay(800L)
                                                gestureLabel = ""
                                            }
                                        }
                                    } else {
                                        controlsVisible = true
                                        gestureLabel = if (dy < 0f) "下一集" else "上一集"
                                        if (useUnderlyingFeedSurface) {
                                            onPlayEpisode(targetIndex)
                                        } else {
                                            val initialOffset = episodeSwipeOffset
                                            val targetOffset = if (dy < 0f) -size.height.toFloat() else size.height.toFloat()
                                            episodeSwipeAnimJob?.cancel()
                                            episodeSwipeAnimJob = scope.launch {
                                                animate(
                                                    initialValue = initialOffset,
                                                    targetValue = targetOffset,
                                                    animationSpec = tween(150),
                                                ) { value, _ -> episodeSwipeOffset = value }
                                                onPlayEpisode(targetIndex)
                                                episodeSwipeOffset = 0f
                                            }
                                        }
                                        scope.launch {
                                            delay(800L)
                                            gestureLabel = ""
                                        }
                                    }
                                }

                                touch is PlayerTouchOutcomeV2.Moved && down.position.y < size.height / 2f -> {
                                    // Upper-half horizontal swipe adjusts brightness.
                                    val startBrightness = brightness
                                    fun applyBrightnessAt(x: Float) {
                                        brightness = brightnessFromSwipeV2(
                                            startBrightness,
                                            x - down.position.x,
                                            size.width.toFloat(),
                                        )
                                        gestureLabel = "亮度 " + (brightness * 100f).toInt() + "%"
                                    }
                                    applyBrightnessAt(touch.position.x)
                                    while (true) {
                                        val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                        if (!c.pressed) break
                                        c.consume()
                                        applyBrightnessAt(c.position.x)
                                    }
                                    scope.launch {
                                        delay(700L)
                                        gestureLabel = ""
                                    }
                                }

                                touch is PlayerTouchOutcomeV2.Moved -> {
                                    // Lower-half horizontal swipe seeks through the episode.
                                    val duration = viewModel.position.value.durationMs.takeIf { it > 0L }
                                        ?: session.media.durationMs
                                    if (duration <= 0L) {
                                        while (true) {
                                            val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                            if (!c.pressed) break
                                            c.consume()
                                        }
                                    } else {
                                        val startPosition = viewModel.currentPlaybackPositionMs().coerceIn(0L, duration)
                                        val wasPlaying = activePlayingState
                                        val width = size.width.toFloat().coerceAtLeast(1f)
                                        var target = startPosition
                                        seekStartMs = startPosition
                                        seekPreviewBitmap = null
                                        if (wasPlaying) viewModel.pauseFullscreenPlayback()
                                        var lifted = false
                                        var lastSeekRequestMs = Long.MIN_VALUE
                                        isSeeking = true
                                        seekPreviewMs = startPosition
                                        viewModel.setScrubbingSeekMode(true)

                                        fun applySeekAt(x: Float) {
                                            val delta = ((x - down.position.x) / width * duration.toFloat()).toLong()
                                            target = (startPosition + delta).coerceIn(0L, duration)
                                            seekPreviewMs = target
                                            val now = SystemClock.elapsedRealtime()
                                            if (lastSeekRequestMs == Long.MIN_VALUE || now - lastSeekRequestMs >= 140L) {
                                                lastSeekRequestMs = now
                                                viewModel.seekFullscreen(target)
                                                val texture = viewModel.activeTextureView()
                                                if (texture != null && texture.isAvailable) {
                                                    seekCaptureJob?.cancel()
                                                    val captureWidth = if (isLandscape) 192 else 144
                                                    val captureHeight = if (isLandscape) 108 else 256
                                                    seekCaptureJob = scope.launch {
                                                        delay(75L)
                                                        val frame = runCatching { texture.getBitmap(captureWidth, captureHeight) }.getOrNull()
                                                        if (isSeeking && frame != null) seekPreviewBitmap = frame else frame?.recycle()
                                                    }
                                                }
                                            }
                                        }

                                        try {
                                            applySeekAt(touch.position.x)
                                            while (true) {
                                                val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                                if (!c.pressed) {
                                                    lifted = true
                                                    break
                                                }
                                                c.consume()
                                                applySeekAt(c.position.x)
                                            }
                                        } finally {
                                            val sameEpisode = viewModel.fullscreenPlayback.value?.media?.streamId == session.media.streamId
                                            if (sameEpisode) {
                                                viewModel.seekFullscreen(if (lifted) target else startPosition)
                                            }
                                            viewModel.setScrubbingSeekMode(false)
                                            seekCaptureJob?.cancel()
                                            seekPreviewBitmap = null
                                            isSeeking = false
                                            gestureLabel = ""
                                            if (sameEpisode && wasPlaying) viewModel.resumeFullscreenPlayback()
                                        }
                                    }
                                }
                            }
                        } finally {
                            gestureActive = false
                        }
                    }
                }
        )
        }
        if (!inPip && !playerState.isPlaying && playerState.status != PlaybackStatus.BUFFERING && fullscreenError.isBlank()) {
            Icon(
                Icons.Filled.PlayArrow,
                contentDescription = "已暂停",
                tint = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.align(Alignment.Center).size(76.dp),
            )
        }
        if (!inPip && isSeeking) SeekPreviewOverlayV2(
            positionMs = seekPreviewMs,
            startPositionMs = seekStartMs,
            bitmap = seekPreviewBitmap,
            durationMs = viewModel.position.value.durationMs.takeIf { it > 0L } ?: session.media.durationMs,
            modifier = Modifier.align(Alignment.Center),
        )
        if (!inPip && gestureLabel.isNotBlank()) {
            val speedHint = gestureLabel.contains("2×") || gestureLabel.contains("松手锁定") || gestureLabel.contains("松手取消")
            val thresholdPassed = gestureLabel.contains("松手")
            Surface(
                modifier = Modifier.align(if (speedHint) Alignment.TopCenter else Alignment.Center)
                    .padding(top = if (speedHint) 56.dp else 0.dp),
                color = if (thresholdPassed) Color.White else Color.Black.copy(alpha = 0.72f),
                contentColor = if (thresholdPassed) Color.Black else Color.White,
                shape = RoundedCornerShape(24.dp),
            ) {
                Text(gestureLabel, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp))
            }
        }
        if (!inPip && statsVisible) {
            PlaybackStatsOverlayV2(
                positionFlow = viewModel.position,
                resolutionFallback = if (vw > 0 && vh > 0) "${vw}×${vh}" else "",
                warmupSlot = feedState.playerSnapshot.warmupKey,
                activeFirstFrameRendered = feedState.playerSnapshot.activeFirstFrameRendered,
                warmupFirstFrameRendered = feedState.playerSnapshot.warmupFirstFrameRendered,
                coreRangeCacheLimitMiB = playbackLabState.activeConfig.coreRangeCacheLimitMiB,
                cacheEngine = playbackLabState.activeConfig.cacheEngine,
                onReadPlaybackLabStats = { viewModel.playbackLabStats() },
                modifier = Modifier.align(Alignment.TopStart).padding(start = 8.dp, top = 74.dp),
            )
        }
        with(this@Column) {
        AnimatedVisibility(
            visible = !inPip && controlsVisible,
            enter = fadeIn(animationSpec = tween(180)),
            exit = fadeOut(animationSpec = tween(220)),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(Modifier.fillMaxSize()) {
            Column(
                Modifier.align(Alignment.TopCenter).fillMaxWidth()
                    .background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.62f),
                            0.65f to Color.Black.copy(alpha = 0.36f),
                            1f to Color.Transparent,
                        )
                    )
                    .statusBarsPadding()
                    .padding(start = 4.dp, end = 4.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val showClock = isLandscape || (isTablet && !episodesVisible)
                Box(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                    androidx.compose.material3.IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBackIos, contentDescription = "返回", tint = Color.White)
                    }
                    Column(Modifier.weight(1f).padding(end = if (showClock) 8.dp else 0.dp)) {
                        Text("第 ${session.episodeIndex + 1} 集", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1)
                        Text(session.card.title, color = Color.White.copy(alpha = 0.72f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (showClock) Surface(
                        shape = androidx.compose.foundation.shape.CircleShape,
                        color = Color.Black.copy(alpha = 0.58f),
                        contentColor = Color.White,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(currentClock, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            if (batteryPercent >= 0) {
                                BatteryGlyphV2(batteryPercent, batteryCharging)
                                Text("$batteryPercent%", color = batteryLevelColorV2(batteryPercent), fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium, maxLines = 1)
                            }
                        }
                    }
                    if (isLandscape || touchLocked || rotationPolicy?.locked == true) androidx.compose.material3.IconButton(onClick = {
                        val locked = rotationPolicy?.setLocked(!touchLocked) ?: !touchLocked
                        touchLocked = locked
                    }) {
                        Icon(
                            imageVector = if (touchLocked) Icons.Filled.Lock else Icons.Filled.LockOpen,
                            contentDescription = if (touchLocked) "解锁触摸与旋转" else "锁定触摸与旋转",
                            tint = if (touchLocked) Color(0xFFE2C27A) else Color.White,
                        )
                    }
                    if (!isTablet) androidx.compose.material3.IconButton(onClick = {
                        manualRotationUsed = true
                        rotationPolicy?.turn(landscape = !isLandscape)
                        controlsVisible = true
                    }) {
                        Icon(Icons.Filled.ScreenRotation, contentDescription = if (isLandscape) "竖屏观看" else "横屏观看", tint = Color.White)
                    }
                    androidx.compose.material3.IconButton(onClick = { openInPlayerSearch() }) {
                        Icon(Icons.Filled.Search, contentDescription = "播中搜索", tint = Color.White)
                    }
                    androidx.compose.material3.IconButton(onClick = { handoffDialogVisible = true; controlsVisible = true }) {
                        Icon(Icons.Filled.Cast, contentDescription = "投屏 / 接力", tint = Color.White)
                    }
                    Box {
                        Row(
                            Modifier.clip(RoundedCornerShape(22.dp))
                                .clickable { compactSpeedMenuVisible = true; controlsVisible = true }
                                .height(44.dp).padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Filled.Speed, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                if (kotlin.math.abs(playbackSettings.speed - 1f) < 0.01f) "倍速" else "${formatSpeedV2(playbackSettings.speed)}×",
                                color = Color.White,
                                modifier = Modifier.width(44.dp),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                maxLines = 1,
                            )
                        }
                        DropdownMenu(
                            expanded = compactSpeedMenuVisible,
                            onDismissRequest = { compactSpeedMenuVisible = false },
                        ) {
                            SpeedItemsV2(
                                speed = playbackSettings.speed,
                                onChoose = ::choosePlaybackSpeed,
                                onSelected = { compactSpeedMenuVisible = false; controlsVisible = true },
                                modifier = Modifier.width(244.dp),
                            )
                        }
                    }
                    if (isTablet) androidx.compose.material3.IconButton(onClick = { episodesVisible = !episodesVisible }) {
                        Icon(Icons.Filled.GridView, contentDescription = if (episodesVisible) "隐藏选集" else "显示选集", tint = Color.White)
                    }
                    Box {
                        androidx.compose.material3.IconButton(onClick = { morePage = PlayerMorePageV2.MAIN; moreMenuExpanded = true }) {
                            Icon(Icons.Filled.MoreHoriz, contentDescription = "更多", tint = Color.White)
                        }
                        DropdownMenu(
                            modifier = Modifier.widthIn(min = 200.dp, max = 280.dp).heightIn(max = 480.dp),
                            expanded = moreMenuExpanded,
                            onDismissRequest = { moreMenuExpanded = false; morePage = PlayerMorePageV2.MAIN },
                        ) {
                            when (morePage) {
                                PlayerMorePageV2.MAIN -> {
                                    val sleepSummary = when {
                                        feedState.stopAtEndOfEpisode -> "播完本集"
                                        sleepMinutes > 0 -> sleepEndClock.ifBlank { "${sleepMinutes} 分钟" } + if (sleepEndClock.isBlank()) "" else " 停止"
                                        else -> "未开启"
                                    }
                                    DropdownMenuItem(
                                        text = { Text("倍速") },
                                        leadingIcon = { Icon(Icons.Filled.Speed, contentDescription = null) },
                                        trailingIcon = { Text(if (abs(playbackSettings.speed - 1f) < 0.01f) "正常" else "${formatSpeedV2(playbackSettings.speed)}×", color = MaterialTheme.colorScheme.onSurfaceVariant) },
                                        onClick = { morePage = PlayerMorePageV2.SPEED },
                                    )
                                    if (session.media.variants.isNotEmpty()) DropdownMenuItem(
                                        text = { Text("清晰度") },
                                        leadingIcon = { Icon(Icons.Filled.HighQuality, contentDescription = null) },
                                        trailingIcon = { Text(session.media.shortVariantLabel, color = MaterialTheme.colorScheme.onSurfaceVariant) },
                                        onClick = { morePage = PlayerMorePageV2.QUALITY },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("定时关闭") },
                                        leadingIcon = { Icon(Icons.Filled.Bedtime, contentDescription = null) },
                                        trailingIcon = { Text(sleepSummary, color = MaterialTheme.colorScheme.onSurfaceVariant) },
                                        onClick = { morePage = PlayerMorePageV2.SLEEP },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("播放诊断信息") },
                                        leadingIcon = { Icon(Icons.Filled.Leaderboard, contentDescription = null) },
                                        trailingIcon = { Switch(checked = statsVisible, onCheckedChange = null) },
                                        onClick = { statsVisible = !statsVisible; moreMenuExpanded = false },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("自动连播") },
                                        leadingIcon = { Icon(Icons.Filled.SkipNext, contentDescription = null) },
                                        trailingIcon = { Switch(checked = playbackSettings.autoplay, onCheckedChange = null) },
                                        onClick = onToggleAutoplay,
                                    )
                                    DropdownMenuItem(
                                        text = { Text("弹幕") },
                                        leadingIcon = { Icon(Icons.Filled.Subtitles, contentDescription = null) },
                                        trailingIcon = { Switch(checked = danmakuEnabled, onCheckedChange = null) },
                                        onClick = onToggleDanmaku,
                                    )
                                    if (onEnterPip != null) DropdownMenuItem(
                                        text = { Text("画中画小窗") },
                                        leadingIcon = { Icon(Icons.Filled.PictureInPictureAlt, contentDescription = null) },
                                        onClick = {
                                            moreMenuExpanded = false
                                            onEnterPip()
                                        },
                                    )
                                    androidx.compose.material3.HorizontalDivider()
                                    DropdownMenuItem(
                                        text = { Text(if (isFavorite) "取消收藏这部剧" else "收藏这部剧") },
                                        leadingIcon = { Icon(if (isFavorite) Icons.Outlined.StarOutline else Icons.Filled.Star, contentDescription = null) },
                                        onClick = { moreMenuExpanded = false; onToggleFavorite() },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("剧集详情") },
                                        leadingIcon = { Icon(Icons.Filled.Info, contentDescription = null) },
                                        onClick = { moreMenuExpanded = false; onOpenSeries() },
                                    )
                                    androidx.compose.material3.HorizontalDivider()
                                    DropdownMenuItem(
                                        text = { Text("检查更新") },
                                        leadingIcon = { Icon(Icons.Filled.Refresh, contentDescription = null) },
                                        onClick = { moreMenuExpanded = false; onCheckUpdate() },
                                    )
                                }
                                PlayerMorePageV2.SPEED -> {
                                    PlayerMenuHeadingV2("倍速") { morePage = PlayerMorePageV2.MAIN }
                                    SpeedItemsV2(
                                        speed = playbackSettings.speed,
                                        onChoose = ::choosePlaybackSpeed,
                                        onSelected = { moreMenuExpanded = false; morePage = PlayerMorePageV2.MAIN },
                                        modifier = Modifier.width(260.dp),
                                    )
                                }
                                PlayerMorePageV2.QUALITY -> {
                                    PlayerMenuHeadingV2("清晰度") { morePage = PlayerMorePageV2.MAIN }
                                    session.media.variants.forEach { variant ->
                                        DropdownMenuItem(
                                            text = {
                                                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                                    Text(variant.shortLabel, fontWeight = FontWeight.SemiBold)
                                                    val details = variant.label.substringAfter(" · ", "").trim()
                                                    if (details.isNotBlank()) Text(details, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                }
                                            },
                                            trailingIcon = { if (variant.label == session.media.variantLabel) Icon(Icons.Filled.Check, contentDescription = "当前清晰度") },
                                            onClick = {
                                                viewModel.selectFullscreenVariant(variant.label)
                                                moreMenuExpanded = false
                                                morePage = PlayerMorePageV2.MAIN
                                            },
                                        )
                                    }
                                }
                                PlayerMorePageV2.SLEEP -> {
                                    PlayerMenuHeadingV2("定时关闭") { morePage = PlayerMorePageV2.MAIN }
                                    DropdownMenuItem(
                                        text = { Text("不开启") },
                                        trailingIcon = { if (!feedState.stopAtEndOfEpisode && sleepMinutes == 0) Icon(Icons.Filled.Check, contentDescription = null) },
                                        onClick = { sleepMinutes = 0; sleepDeadlineMs = 0L; sleepEndClock = ""; viewModel.setStopAtEndOfEpisode(false); moreMenuExpanded = false; morePage = PlayerMorePageV2.MAIN },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("播完本集") },
                                        trailingIcon = { if (feedState.stopAtEndOfEpisode) Icon(Icons.Filled.Check, contentDescription = null) },
                                        onClick = { sleepMinutes = 0; sleepDeadlineMs = 0L; sleepEndClock = ""; viewModel.setStopAtEndOfEpisode(true); moreMenuExpanded = false; morePage = PlayerMorePageV2.MAIN },
                                    )
                                    listOf(15, 30, 60, 90).forEach { minutes ->
                                        DropdownMenuItem(
                                            text = { Text("$minutes 分钟") },
                                            trailingIcon = { if (!feedState.stopAtEndOfEpisode && sleepMinutes == minutes) Icon(Icons.Filled.Check, contentDescription = null) },
                                            onClick = {
                                                viewModel.setStopAtEndOfEpisode(false)
                                                sleepMinutes = minutes
                                                val end = System.currentTimeMillis() + minutes * 60_000L
                                                sleepDeadlineMs = end
                                                val calendar = java.util.Calendar.getInstance().apply { timeInMillis = end }
                                                sleepEndClock = String.format(java.util.Locale.ROOT, "%02d:%02d", calendar.get(java.util.Calendar.HOUR_OF_DAY), calendar.get(java.util.Calendar.MINUTE))
                                                moreMenuExpanded = false
                                                morePage = PlayerMorePageV2.MAIN
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                }
            }
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.70f))))
                    .then(if (isLandscape || isTablet) Modifier.navigationBarsPadding() else Modifier)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FullscreenSeekBarOverlay(
                    positionFlow = viewModel.position,
                    textureView = fullscreenTexture ?: viewModel.activeTextureView(),
                    videoAspectRatio = videoRatio,
                    fallbackDurationMs = session.media.durationMs,
                    onSeek = viewModel::seekFullscreen,
                    onScrubbing = { scrubbing ->
                        seekBarDragging = scrubbing
                        viewModel.setScrubbingSeekMode(scrubbing)
                    },
                    onPauseForScrub = {
                        val wasPlaying = viewModel.isFullscreenPlaying()
                        if (wasPlaying) viewModel.pauseFullscreenPlayback()
                        wasPlaying
                    },
                    onResumeAfterScrub = { shouldResume ->
                        if (shouldResume && viewModel.fullscreenPlayback.value?.media?.streamId == session.media.streamId) {
                            viewModel.resumeFullscreenPlayback()
                        }
                    },
                    onReplay = { viewModel.seekFullscreenBy(-10_000L) },
                    onForward = { viewModel.seekFullscreenBy(10_000L) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            }
        }
        }
        }
        if (!inPip && !isLandscape && !isTablet) {
            if (useUnderlyingFeedSurface) {
                Box(
                    Modifier.fillMaxWidth().background(Color(0xFF0B0B0D)).navigationBarsPadding()
                        .height(80.dp).padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BottomEpisodeBarV2(
                        total = session.detail.episodes.size,
                        onOpen = { episodesVisible = true },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else {
                BottomEpisodeBarV2(total = session.detail.episodes.size, onOpen = { episodesVisible = true },
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp))
            }
        }
        }
        if (!inPip && handoffDialogVisible) CastHandoffDialogV2(
            devices = playHandoffDevices,
            busy = handoffSending,
            status = handoffMessage,
            onSend = sendHandoff,
            onDismiss = { handoffDialogVisible = false },
        )
        if (!inPip && searchDialogVisible) SearchInPlayerDialogV2(
            query = searchQuery,
            results = searchResults,
            loading = searchLoading,
            error = searchError,
            onQueryChange = { next ->
                searchQuery = next.take(128)
                if (next.isBlank()) {
                    inPlayerSearchSeq++
                    searchSubmittedQuery = ""
                    searchSuggestions = emptyList()
                    searchResults = emptyList()
                    searchError = ""
                    searchLoading = false
                }
            },
            onSearch = { runInPlayerSearch() },
            hotTerms = hotSearchTerms,
            suggestions = searchSuggestions,
            onChooseTerm = { term -> runInPlayerSearch(term) },
            onOpenResult = { result ->
                resumeAfterSearch = false
                searchDialogVisible = false
                viewModel.loadDetailAndStartFullscreen(result)
            },
            onDismiss = { closePlayerSearch() },
        )
        if (!inPip && episodesVisible && isTablet) {
            Surface(
                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(320.dp)
                    .statusBarsPadding().navigationBarsPadding(),
                color = Color(0xFF17171D),
                contentColor = Color.White,
                shape = RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp),
            ) {
                EpisodePickerContentsV2(
                    seriesTitle = session.card.title,
                    currentSeriesId = session.card.id,
                    seasons = seriesSeasons,
                    onSelectSeason = ::selectSeason,
                    episodes = session.detail.episodes,
                    currentEpisodeIndex = session.episodeIndex,
                    watchedEpisodeIndices = watchedEpisodeIndices,
                    selectedSegment = episodeSegment,
                    onSegmentChange = { episodeSegment = it },
                    onPlayEpisode = { index -> episodesVisible = false; onPlayEpisode(index) },
                    onDismiss = { episodesVisible = false },
                    sidePanel = true,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        } else if (!inPip && episodesVisible) {
            ModalBottomSheet(
                onDismissRequest = { episodesVisible = false },
                containerColor = Color(0xFF17171D),
                contentColor = Color.White,
                dragHandle = { androidx.compose.material3.BottomSheetDefaults.DragHandle(color = Color(0xFF777983)) },
            ) {
                EpisodePickerContentsV2(
                    seriesTitle = session.card.title,
                    currentSeriesId = session.card.id,
                    seasons = seriesSeasons,
                    onSelectSeason = ::selectSeason,
                    episodes = session.detail.episodes,
                    currentEpisodeIndex = session.episodeIndex,
                    watchedEpisodeIndices = watchedEpisodeIndices,
                    selectedSegment = episodeSegment,
                    onSegmentChange = { episodeSegment = it },
                    onPlayEpisode = { index -> episodesVisible = false; onPlayEpisode(index) },
                    onDismiss = { episodesVisible = false },
                    sidePanel = false,
                )
            }
        }
        }
    }
}


@Composable
private fun EpisodePickerContentsV2(
    seriesTitle: String,
    currentSeriesId: String,
    seasons: List<SeriesSeasonV2>,
    onSelectSeason: (SeriesSeasonV2) -> Unit,
    episodes: List<EpisodeV2>,
    currentEpisodeIndex: Int,
    watchedEpisodeIndices: Set<Int>,
    selectedSegment: Int,
    onSegmentChange: (Int) -> Unit,
    onPlayEpisode: (Int) -> Unit,
    onDismiss: () -> Unit,
    sidePanel: Boolean,
    modifier: Modifier = Modifier,
) {
    val episodeCount = episodes.size
    val segmentCount = ((episodeCount + 99) / 100).coerceAtLeast(1)
    val safeSegment = selectedSegment.coerceIn(0, segmentCount - 1)
    val segmentStart = safeSegment * 100
    val visibleEpisodes = episodes.drop(segmentStart).take(100)
    val gridState = rememberLazyGridState()
    LaunchedEffect(currentEpisodeIndex, episodeCount) {
        val wantedSegment = episodeSegmentIndexV2(currentEpisodeIndex, episodeCount)
        if (wantedSegment != safeSegment) onSegmentChange(wantedSegment)
    }
    LaunchedEffect(currentEpisodeIndex, safeSegment, episodeCount) {
        if (visibleEpisodes.isNotEmpty()) {
            val currentIsInVisibleSegment = currentEpisodeIndex in segmentStart until (segmentStart + visibleEpisodes.size)
            val localIndex = if (currentIsInVisibleSegment) currentEpisodeIndex - segmentStart else 0
            gridState.scrollToItem(localIndex.coerceIn(0, visibleEpisodes.lastIndex))
        }
    }
    Column(
        modifier = if (sidePanel) modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 10.dp)
            else modifier.fillMaxWidth().heightIn(max = 560.dp).padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text(seriesTitle, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("第 ${currentEpisodeIndex + 1} 集 / 共 $episodeCount 集", color = Color.LightGray, fontSize = 11.sp)
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
        if (seasons.size > 1) {
            androidx.compose.foundation.lazy.LazyRow(
                Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                itemsIndexed(seasons, key = { _, season -> season.seriesId }) { index, season ->
                    FilterChip(
                        selected = season.seriesId == currentSeriesId,
                        onClick = { if (season.seriesId != currentSeriesId) onSelectSeason(season) },
                        label = { Text(seasonLabelV2(index), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
        }
        if (segmentCount > 1) {
            androidx.compose.foundation.lazy.LazyRow(
                Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items((0 until segmentCount).toList(), key = { it }) { segment ->
                    val first = segment * 100 + 1
                    val last = minOf((segment + 1) * 100, episodeCount)
                    PlayerFilterPillV2("$first–${last}集", safeSegment == segment) { onSegmentChange(segment) }
                }
            }
        }
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Adaptive(minSize = 50.dp),
            modifier = Modifier.fillMaxWidth()
                .then(if (sidePanel) Modifier.weight(1f) else Modifier.heightIn(min = 180.dp, max = 470.dp))
                .padding(bottom = 20.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(2.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            gridItemsIndexed(visibleEpisodes, key = { localIndex, episode -> "${segmentStart + localIndex}:${episode.id}" }) { localIndex, episode ->
                val index = segmentStart + localIndex
                EpisodeChipV2(
                    number = index + 1,
                    playable = episode.playable,
                    current = index == currentEpisodeIndex,
                    watched = index in watchedEpisodeIndices,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onPlayEpisode(index) },
                )
            }
        }
    }
}

private fun parseHotSearchTermsInPlayerV2(raw: String): List<String> =
    com.beixiaoguo.domain.v2.CatalogPayloadParserV2.parseHotTerms(raw)

private fun parseSuggestionTermsInPlayerV2(raw: String): List<String> =
    com.beixiaoguo.domain.v2.CatalogPayloadParserV2.parseHotTerms(raw, "suggestions")

private fun formatTimeV2(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L) / 1000L).toInt()
    return "%02d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}

@Composable
private fun SpeedItemsV2(
    speed: Float,
    onChoose: (Float) -> Unit,
    onSelected: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("倍速", color = Color(0xFFB7B7B7), fontSize = 12.sp)
            Spacer(Modifier.weight(1f))
            Text("${formatSpeedV2(speed)}×", color = Color(0xFFE2C27A), fontWeight = FontWeight.SemiBold)
        }
        Slider(
            value = speed.coerceIn(0.5f, 5f),
            onValueChange = { onChoose(kotlin.math.round(it * 10f) / 10f) },
            valueRange = 0.5f..5f,
            steps = 44,
            colors = androidx.compose.material3.SliderDefaults.colors(
                thumbColor = Color(0xFFE2C27A),
                activeTrackColor = Color(0xFFE2C27A),
                inactiveTrackColor = Color(0xFF555555),
            ),
        )
        listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 2.5f, 3f, 4f, 5f).chunked(3).forEach { speeds ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                speeds.forEach { itemSpeed ->
                    val selected = kotlin.math.abs(speed - itemSpeed) < 0.01f
                    Box(
                        Modifier.weight(1f).height(32.dp).clip(RoundedCornerShape(8.dp))
                            .background(if (selected) Color(0xFFE2C27A) else Color(0xFF252525))
                            .clickable {
                                onChoose(itemSpeed)
                                onSelected()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "${formatSpeedV2(itemSpeed)}×",
                            color = if (selected) Color(0xFF111111) else Color.White,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        )
                    }
                }
                repeat(3 - speeds.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

internal fun formatSpeedV2(speed: Float): String {
    val hundredths = kotlin.math.round(speed.coerceIn(0.5f, 5f) * 100f).toInt()
    val whole = hundredths / 100
    val fraction = hundredths % 100
    return when {
        fraction == 0 -> whole.toString()
        fraction % 10 == 0 -> "$whole.${fraction / 10}"
        else -> "$whole.${fraction.toString().padStart(2, '0')}"
    }
}

/** Only this overlay subscribes to the 250 ms player position flow. */
@Composable
private fun FullscreenSeekBarOverlay(
    positionFlow: StateFlow<PlaybackPosition>,
    textureView: TextureView?,
    videoAspectRatio: Float?,
    fallbackDurationMs: Long,
    onSeek: (Long) -> Unit,
    onScrubbing: (Boolean) -> Unit,
    onPauseForScrub: () -> Boolean,
    onResumeAfterScrub: (Boolean) -> Unit,
    onReplay: () -> Unit,
    onForward: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val position by positionFlow.collectAsState()
    val duration = position.durationMs.takeIf { it > 0L } ?: fallbackDurationMs
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.IconButton(onClick = onReplay, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Filled.Replay10, contentDescription = "快退 10 秒", tint = Color.White, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.weight(1f))
            Text(formatTimeV2(position.positionMs) + " / " + formatTimeV2(duration), color = Color.White, fontSize = 11.sp, maxLines = 1)
            Spacer(Modifier.weight(1f))
            androidx.compose.material3.IconButton(onClick = onForward, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Filled.Forward10, contentDescription = "快进 10 秒", tint = Color.White, modifier = Modifier.size(22.dp))
            }
        }
        if (duration > 0L) FullscreenFineSeekBarV2(
            currentPositionMs = position.positionMs,
            durationMs = duration,
            textureView = textureView,
            videoAspectRatio = videoAspectRatio,
            onSeek = onSeek,
            onScrubbing = onScrubbing,
            onPauseForScrub = onPauseForScrub,
            onResumeAfterScrub = onResumeAfterScrub,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}


@Composable
private fun PlayerFilterPillV2(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(24.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        tonalElevation = if (selected) 2.dp else 0.dp) {
        Text(label, modifier = Modifier.padding(horizontal = 15.dp, vertical = 9.dp), fontSize = 12.sp, maxLines = 1)
    }
}

/** Thin, touch-friendly player progress control. Position collection stays in the leaf composable. */
@Composable
private fun FullscreenFineSeekBarV2(
    currentPositionMs: Long,
    durationMs: Long,
    textureView: TextureView?,
    videoAspectRatio: Float?,
    onSeek: (Long) -> Unit,
    onScrubbing: (Boolean) -> Unit,
    onPauseForScrub: () -> Boolean,
    onResumeAfterScrub: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (durationMs <= 0L) return
    val scope = rememberCoroutineScope()
    val latestPositionMs by androidx.compose.runtime.rememberUpdatedState(currentPositionMs)
    val latestTextureView by androidx.compose.runtime.rememberUpdatedState(textureView)
    val latestOnSeek by androidx.compose.runtime.rememberUpdatedState(onSeek)
    val latestOnScrubbing by androidx.compose.runtime.rememberUpdatedState(onScrubbing)
    val latestOnPauseForScrub by androidx.compose.runtime.rememberUpdatedState(onPauseForScrub)
    val latestOnResumeAfterScrub by androidx.compose.runtime.rememberUpdatedState(onResumeAfterScrub)
    var dragging by remember(durationMs) { mutableStateOf(false) }
    var resumeAfterDrag by remember(durationMs) { mutableStateOf(false) }
    var dragStartMs by remember(durationMs) { mutableStateOf(currentPositionMs.coerceIn(0L, durationMs)) }
    var previewPositionMs by remember(durationMs) { mutableStateOf(currentPositionMs.coerceIn(0L, durationMs)) }
    var lastSeekElapsedMs by remember { mutableStateOf(0L) }
    var lastFrameElapsedMs by remember { mutableStateOf(0L) }
    var previewBitmap by remember(durationMs) { mutableStateOf<Bitmap?>(null) }
    var previewJob by remember(durationMs) { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val latestDragging by androidx.compose.runtime.rememberUpdatedState(dragging)
    val latestResumeAfterDrag by androidx.compose.runtime.rememberUpdatedState(resumeAfterDrag)
    val portrait = videoAspectRatio?.let { it in 0.05f..0.99f } ?: true
    val captureWidthPx = if (portrait) 144 else 192
    val captureHeightPx = if (portrait) 256 else 108
    val latestCaptureSize by androidx.compose.runtime.rememberUpdatedState(captureWidthPx to captureHeightPx)

    DisposableEffect(durationMs) {
        onDispose {
            previewJob?.cancel()
            previewBitmap = null
            if (latestDragging) latestOnScrubbing(false)
            if (latestResumeAfterDrag) latestOnResumeAfterScrub(true)
        }
    }

    fun seekAt(x: Float, width: Float, force: Boolean = false) {
        if (width <= 0f) return
        val fraction = (x / width).coerceIn(0f, 1f)
        val target = (durationMs.toDouble() * fraction.toDouble()).toLong().coerceIn(0L, durationMs)
        previewPositionMs = target
        val now = SystemClock.elapsedRealtime()
        if (force || now - lastSeekElapsedMs >= 140L) {
            lastSeekElapsedMs = now
            latestOnSeek(target)
        }
        val activeTexture = latestTextureView
        if (dragging && activeTexture != null && activeTexture.isAvailable &&
            (force || now - lastFrameElapsedMs >= 140L)
        ) {
            lastFrameElapsedMs = now
            previewJob?.cancel()
            val (capW, capH) = latestCaptureSize
            previewJob = scope.launch {
                delay(75L)
                val bitmap = runCatching { activeTexture.getBitmap(capW, capH) }.getOrNull()
                if (dragging && bitmap != null) {
                    previewBitmap = bitmap
                } else bitmap?.recycle()
            }
        }
    }

    val positionForDraw = if (dragging) previewPositionMs else currentPositionMs.coerceIn(0L, durationMs)
    val fraction = (positionForDraw.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    val activeFrame = previewBitmap?.takeIf { !it.isRecycled }
    val showFrame = dragging && activeFrame != null
    val previewBoxHeight = if (portrait) 144.dp else 81.dp
    val previewBoxWidth = if (portrait) 81.dp else 144.dp
    Box(modifier.fillMaxWidth().height(if (showFrame) previewBoxHeight + 44.dp else if (dragging) 34.dp else 20.dp)) {
        androidx.compose.foundation.Canvas(
            Modifier.fillMaxWidth().height(20.dp).align(Alignment.BottomCenter)
                .pointerInput(durationMs) {
                    detectTapGestures { offset -> seekAt(offset.x, size.width.toFloat(), force = true) }
                }
                .pointerInput(durationMs) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            dragging = true
                            dragStartMs = latestPositionMs.coerceIn(0L, durationMs)
                            previewPositionMs = dragStartMs
                            lastSeekElapsedMs = 0L
                            lastFrameElapsedMs = 0L
                            resumeAfterDrag = latestOnPauseForScrub()
                            latestOnScrubbing(true)
                            seekAt(offset.x, size.width.toFloat(), force = true)
                        },
                        onDragEnd = {
                            latestOnSeek(previewPositionMs)
                            dragging = false
                            latestOnScrubbing(false)
                            previewJob?.cancel()
                            previewBitmap = null
                            latestOnResumeAfterScrub(resumeAfterDrag)
                            resumeAfterDrag = false
                        },
                        onDragCancel = {
                            latestOnSeek(dragStartMs)
                            previewPositionMs = dragStartMs
                            dragging = false
                            latestOnScrubbing(false)
                            previewJob?.cancel()
                            previewBitmap = null
                            latestOnResumeAfterScrub(resumeAfterDrag)
                            resumeAfterDrag = false
                        },
                    ) { change, _ ->
                        seekAt(change.position.x, size.width.toFloat())
                        change.consume()
                    }
                },
        ) {
            val y = size.height / 2f
            val progressWidth = size.width * fraction
            drawLine(
                color = Color.White.copy(alpha = 0.32f),
                start = Offset(0f, y), end = Offset(size.width, y),
                strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round,
            )
            if (progressWidth > 0f) drawLine(
                color = Color(0xFF8BCF55),
                start = Offset(0f, y), end = Offset(progressWidth, y),
                strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round,
            )
            drawCircle(
                color = if (dragging) Color(0xFFB4EA82) else Color.White,
                radius = (if (dragging) 4.dp else 2.5.dp).toPx(),
                center = Offset(progressWidth.coerceIn(0f, size.width), y),
            )
        }
        if (showFrame) {
            Surface(
                modifier = Modifier.align(Alignment.TopCenter),
                shape = RoundedCornerShape(8.dp),
                color = Color.Black.copy(alpha = 0.90f),
                contentColor = Color.White,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(
                        bitmap = activeFrame!!.asImageBitmap(),
                        contentDescription = "视频真帧预览",
                        contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                        modifier = Modifier.width(previewBoxWidth).height(previewBoxHeight),
                    )
                    Text(formatFullscreenSeekTimeV2(previewPositionMs), modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp), fontSize = 10.sp)
                }
            }
        } else if (dragging) {
            Surface(
                modifier = Modifier.align(Alignment.TopCenter),
                shape = RoundedCornerShape(8.dp),
                color = Color.Black.copy(alpha = 0.82f),
                contentColor = Color.White,
            ) {
                Text(
                    formatFullscreenSeekTimeV2(previewPositionMs),
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                    fontSize = 10.sp,
                )
            }
        }
    }
}


private fun formatFullscreenSeekTimeV2(ms: Long): String {
    val seconds = ms.coerceAtLeast(0L) / 1000L
    val hours = seconds / 3600L
    val minutes = (seconds % 3600L) / 60L
    val rest = seconds % 60L
    return if (hours > 0L) "%d:%02d:%02d".format(Locale.ROOT, hours, minutes, rest)
    else "%d:%02d".format(Locale.ROOT, minutes, rest)
}

@Composable
private fun SeekPreviewOverlayV2(
    positionMs: Long,
    startPositionMs: Long,
    bitmap: Bitmap?,
    durationMs: Long,
    modifier: Modifier = Modifier,
) {
    val delta = positionMs - startPositionMs
    Surface(
        modifier = modifier,
        color = Color.Black.copy(alpha = 0.90f),
        contentColor = Color.White,
        shape = RoundedCornerShape(12.dp),
    ) {
        Column(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                (if (delta >= 0L) "快进 " else "后退 ") + formatTimeV2(kotlin.math.abs(delta)),
                color = Color(0xFFFF4242),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
            if (bitmap != null && !bitmap.isRecycled) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "横滑真帧预览",
                    contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                    modifier = Modifier.width(if (isPortraitPreviewV2(bitmap)) 112.dp else 160.dp)
                        .height(if (isPortraitPreviewV2(bitmap)) 198.dp else 90.dp),
                )
            }
            Text("${formatTimeV2(positionMs)} / ${formatTimeV2(durationMs)}", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            androidx.compose.foundation.Canvas(Modifier.width(180.dp).height(3.dp)) {
                drawRect(Color.White.copy(alpha = 0.25f))
                val fraction = if (durationMs > 0L) positionMs.toFloat() / durationMs.toFloat() else 0f
                drawRect(Color(0xFFFF4242), size = androidx.compose.ui.geometry.Size(size.width * fraction.coerceIn(0f, 1f), size.height))
            }
        }
    }
}

private fun isPortraitPreviewV2(bitmap: Bitmap): Boolean = bitmap.height >= bitmap.width

@Composable
private fun BottomEpisodeBarV2(total: Int, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onOpen,
        modifier = modifier.height(44.dp),
        shape = MaterialTheme.shapes.medium,
        color = Color(0xFF262626),
        contentColor = Color.White,
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.GridView, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (total > 0) "选集 · 全 $total 集" else "选集", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Icon(Icons.Filled.KeyboardArrowUp, contentDescription = null, tint = Color.White)
        }
    }
}

@Composable
private fun BatteryGlyphV2(percent: Int, charging: Boolean) {
    val tint = batteryIconColorV2(percent, charging)
    androidx.compose.foundation.Canvas(Modifier.size(22.dp, 13.dp)) {
        val strokeWidth = 1.1.dp.toPx()
        val bodyWidth = size.width * 0.82f
        val bodyHeight = size.height * 0.72f
        val top = (size.height - bodyHeight) / 2f
        val radius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx())
        drawRoundRect(
            color = Color.White.copy(alpha = 0.82f),
            topLeft = androidx.compose.ui.geometry.Offset(0f, top),
            size = androidx.compose.ui.geometry.Size(bodyWidth, bodyHeight),
            cornerRadius = radius,
            style = androidx.compose.ui.graphics.drawscope.Stroke(strokeWidth),
        )
        val inset = strokeWidth * 1.7f
        val innerWidth = (bodyWidth - inset * 2f).coerceAtLeast(0f)
        val innerHeight = (bodyHeight - inset * 2f).coerceAtLeast(0f)
        drawRoundRect(
            color = tint,
            topLeft = androidx.compose.ui.geometry.Offset(inset, top + inset),
            size = androidx.compose.ui.geometry.Size(innerWidth * (percent.coerceIn(0, 100) / 100f), innerHeight),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(1.dp.toPx()),
        )
        drawRoundRect(
            color = Color.White.copy(alpha = 0.82f),
            topLeft = androidx.compose.ui.geometry.Offset(bodyWidth + strokeWidth * 0.25f, size.height * 0.36f),
            size = androidx.compose.ui.geometry.Size((size.width - bodyWidth - strokeWidth * 0.25f).coerceAtLeast(0f), size.height * 0.28f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(1.dp.toPx()),
        )
        if (charging) {
            val bolt = androidx.compose.ui.graphics.Path().apply {
                moveTo(bodyWidth * 0.52f, top + inset * 0.6f)
                lineTo(bodyWidth * 0.37f, top + bodyHeight * 0.51f)
                lineTo(bodyWidth * 0.52f, top + bodyHeight * 0.51f)
                lineTo(bodyWidth * 0.43f, top + bodyHeight - inset * 0.4f)
                lineTo(bodyWidth * 0.68f, top + bodyHeight * 0.42f)
                lineTo(bodyWidth * 0.53f, top + bodyHeight * 0.42f)
                close()
            }
            drawPath(bolt, Color(0xFF202020))
        }
    }
}


@Composable
private fun PlayerMenuHeadingV2(title: String, onBack: () -> Unit) {
    DropdownMenuItem(
        text = { Text(title, fontWeight = FontWeight.SemiBold) },
        leadingIcon = { Icon(Icons.AutoMirrored.Filled.ArrowBackIos, contentDescription = "返回", modifier = Modifier.size(16.dp)) },
        onClick = onBack,
    )
    androidx.compose.material3.HorizontalDivider()
}

/**
 * Single native host for dual-relay TextureViews. Both slots remain mounted, and
 * active-slot promotion changes native Z-order without waiting for Compose recomposition.
 */
private class DualSlotVideoHostV2(context: Context) : android.widget.FrameLayout(context) {
    private class AspectFitSlotContainer(context: Context) : android.widget.FrameLayout(context) {
        val textureView = TextureView(context).apply {
            isOpaque = true
            keepScreenOn = true
        }
        private var aspectRatio: Float? = null

        init {
            setBackgroundColor(android.graphics.Color.BLACK)
            addView(
                textureView,
                android.widget.FrameLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.Gravity.CENTER,
                ),
            )
        }

        fun setAspectRatio(ratio: Float?) {
            val normalized = ratio?.takeIf { it.isFinite() && it > 0.05f }
            if (aspectRatio == normalized) return
            aspectRatio = normalized
            requestLayout()
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val w = android.view.View.MeasureSpec.getSize(widthMeasureSpec)
            val h = android.view.View.MeasureSpec.getSize(heightMeasureSpec)
            setMeasuredDimension(w, h)

            val ratio = aspectRatio
            val childW: Int
            val childH: Int
            if (ratio != null && ratio > 0f && w > 0 && h > 0) {
                val containerRatio = w.toFloat() / h.toFloat()
                if (containerRatio > ratio) {
                    childH = h
                    childW = (h * ratio).toInt().coerceIn(1, w)
                } else {
                    childW = w
                    childH = (w / ratio).toInt().coerceIn(1, h)
                }
            } else {
                childW = w
                childH = h
            }
            textureView.measure(
                android.view.View.MeasureSpec.makeMeasureSpec(
                    childW,
                    android.view.View.MeasureSpec.EXACTLY,
                ),
                android.view.View.MeasureSpec.makeMeasureSpec(
                    childH,
                    android.view.View.MeasureSpec.EXACTLY,
                ),
            )
        }

        override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
            val childW = textureView.measuredWidth
            val childH = textureView.measuredHeight
            val childLeft = (width - childW) / 2
            val childTop = (height - childH) / 2
            textureView.layout(childLeft, childTop, childLeft + childW, childTop + childH)
        }
    }

    private val slotA = AspectFitSlotContainer(context)
    private val slotB = AspectFitSlotContainer(context)
    private var activeSlotId = "slot-A"

    init {
        setBackgroundColor(android.graphics.Color.BLACK)
        val params = android.widget.FrameLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
        )
        addView(slotB, params)
        addView(slotA, android.widget.FrameLayout.LayoutParams(params))
    }

    private fun slot(slotId: String): AspectFitSlotContainer =
        if (slotId == "slot-B") slotB else slotA

    fun textureForSlot(slotId: String): TextureView = slot(slotId).textureView

    fun allTextures(): List<TextureView> = listOf(slotA.textureView, slotB.textureView)

    fun updateSlotAspectRatio(slotId: String, ratio: Float?) = slot(slotId).setAspectRatio(ratio)

    fun setKeepScreenOnAll(keepOn: Boolean) {
        slotA.textureView.keepScreenOn = keepOn
        slotB.textureView.keepScreenOn = keepOn
    }

    fun showActiveSlot(slotId: String) {
        val normalized = if (slotId == "slot-B") "slot-B" else "slot-A"
        if (activeSlotId == normalized) return
        activeSlotId = normalized
        slot(normalized).bringToFront()
    }
}

