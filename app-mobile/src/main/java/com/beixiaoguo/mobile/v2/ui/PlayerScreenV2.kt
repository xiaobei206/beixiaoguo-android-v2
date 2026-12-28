@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.beixiaoguo.mobile.v2.ui

import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.AnimatedVisibility
import android.app.Activity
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
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.beixiaoguo.domain.v2.CatalogPageV2
import com.beixiaoguo.domain.v2.CoreCatalogV2
import com.beixiaoguo.domain.v2.LibraryPlaybackSettingsV2
import com.beixiaoguo.domain.v2.LibraryRecord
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
import com.beixiaoguo.mobile.v2.*
import com.beixiaoguo.mobile.v2.secureArtworkUrl

@Composable
fun FullscreenPlayerScreenV2(
    session: MobileEpisodeSessionV2,
    viewModel: FeedViewModel,
    catalog: CoreCatalogV2,
    onOpenSeriesResult: (WorkCardV2) -> Unit,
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
) {
    val context = LocalContext.current
    val isLandscape = androidx.compose.ui.platform.LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val scope = rememberCoroutineScope()
    val playerState by viewModel.playbackUiState.collectAsState()
    val feedState by viewModel.state.collectAsState()
    val savedSpeed by androidx.compose.runtime.rememberUpdatedState(playbackSettings.speed)
    val handoffDevices = handoffNetwork?.devices?.collectAsState()?.value.orEmpty()
    var handoffMessage by remember { mutableStateOf("") }
    var handoffSending by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var episodesVisible by remember { mutableStateOf(false) }
    var episodeSegment by rememberSaveable(session.card.hardKey) { mutableIntStateOf(session.episodeIndex / 100) }
    var diagnostics by remember { mutableStateOf("") }
    var diagnosticsVisible by remember { mutableStateOf(false) }
    var statsVisible by remember { mutableStateOf(false) }
    var sleepMinutes by rememberSaveable { mutableIntStateOf(0) }
    var orientationLocked by rememberSaveable { mutableStateOf(false) }
    var temporarilyFast by remember { mutableStateOf(false) }
    var brightness by remember { mutableStateOf(0.5f) }
    var gestureLabel by remember { mutableStateOf("") }
    var moreMenuExpanded by remember { mutableStateOf(false) }
    var speedDialogVisible by remember { mutableStateOf(false) }
    var qualityDialogVisible by remember { mutableStateOf(false) }
    var searchDialogVisible by remember { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<WorkCardV2>>(emptyList()) }
    var searchLoading by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf("") }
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
    val localView = LocalView.current
    LaunchedEffect(Unit) {
        while (true) {
            currentClock = SimpleDateFormat("HH:mm", Locale.ROOT).format(Date())
            val battery = readBatteryStatus()
            batteryPercent = battery.first
            batteryCharging = battery.second
            delay(30_000L)
        }
    }
    LaunchedEffect(session.media.streamId, feedState.lastTransitionWasAuto, playbackSettings.suppressControlsOnAutoNext) {
        controlsVisible = !(feedState.lastTransitionWasAuto && playbackSettings.suppressControlsOnAutoNext)
    }
    val activity = context as? Activity
    androidx.compose.runtime.DisposableEffect(activity) {
        val window = activity?.window
        val controller = window?.let { WindowInsetsControllerCompat(it, it.decorView) }
        val oldBehavior = controller?.systemBarsBehavior
        val oldLightStatus = controller?.isAppearanceLightStatusBars
        val oldLightNavigation = controller?.isAppearanceLightNavigationBars
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        window?.decorView?.keepScreenOn = true
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
            controller?.let { activeController ->
                if (oldBehavior != null) activeController.systemBarsBehavior = oldBehavior
                if (oldLightStatus != null) activeController.isAppearanceLightStatusBars = oldLightStatus
                if (oldLightNavigation != null) activeController.isAppearanceLightNavigationBars = oldLightNavigation
            }
            window?.decorView?.keepScreenOn = false
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
    LaunchedEffect(session.episodeIndex) { episodeSegment = session.episodeIndex / 100 }
    LaunchedEffect(session.media.streamId, controlsVisible, playerState.isPlaying) {
        if (controlsVisible && playerState.isPlaying) {
            delay(5_000L)
            controlsVisible = false
        }
    }
    LaunchedEffect(session.media.streamId, sleepMinutes) {
        if (sleepMinutes > 0) {
            delay(sleepMinutes * 60_000L)
            viewModel.pauseFullscreenPlayback()
            sleepMinutes = 0
            controlsVisible = true
            Toast.makeText(context, "定时关闭已暂停播放", Toast.LENGTH_SHORT).show()
        }
    }

    fun runInPlayerSearch(term: String = searchQuery) {
        val normalized = term.trim()
        if (normalized.isBlank()) return
        searchQuery = normalized
        searchLoading = true
        searchError = ""
        scope.launch {
            runCatching { catalog.searchPage(normalized) }
                .onSuccess { searchResults = it.items.take(30) }
                .onFailure { searchError = "搜索失败：" + it.javaClass.simpleName; searchResults = emptyList() }
            searchLoading = false
        }
    }

    PlayerTheme {
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val vw = feedState.playerSnapshot.activeVideoWidth.takeIf { it > 0 }
            ?: playerState.videoWidth.takeIf { it > 0 } ?: session.media.width
        val vh = feedState.playerSnapshot.activeVideoHeight.takeIf { it > 0 }
            ?: playerState.videoHeight.takeIf { it > 0 } ?: session.media.height
        val videoRatio = if (vw > 0 && vh > 0) vw.toFloat() / vh.toFloat() else null
        val videoModifier = if (videoRatio != null && videoRatio > 0f) {
            Modifier.align(Alignment.Center).aspectRatio(videoRatio, matchHeightConstraintsFirst = videoRatio < 1f)
        } else Modifier.fillMaxSize()
        AndroidView(
            factory = { TextureView(it).apply { isOpaque = true; keepScreenOn = true } },
            modifier = videoModifier,
            update = { it.keepScreenOn = playerState.isPlaying; viewModel.attachFullscreenTexture(session, it) },
            onRelease = viewModel::detachFullscreenTexture,
        )
        val fullscreenError = playerState.errorMessage.ifBlank { feedState.playerSnapshot.activeErrorClass }
        if (fullscreenError.isNotBlank()) {
            Column(
                Modifier.align(Alignment.Center).background(Color(0xDD111116), RoundedCornerShape(12.dp)).padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("正片播放失败：${fullscreenError.take(160)}", color = Color(0xFFFFB4AB))
                Button(onClick = { onPlayEpisode(session.episodeIndex) }) { Text("重试当前集") }
            }
        }
        if (danmakuEnabled && danmaku.isNotEmpty()) {
            SmoothDanmakuLayer(
                messages = danmaku,
                enabled = true,
                isPlaying = playerState.isPlaying,
                positionMsProvider = viewModel::currentPlaybackPositionMs,
                modifier = Modifier.fillMaxSize(),
                laneCount = 5,
                fontSize = 18.sp,
            )
        }
        Box(
            Modifier.fillMaxSize()
                .pointerInput(session.media.streamId) {
                    var mode = 0 // 0 undecided, 1 brightness, 2 seek, 3 episode swipe
                    var start = Offset.Zero
                    var totalX = 0f
                    var totalY = 0f
                    detectDragGestures(
                        onDragStart = { offset ->
                            start = offset
                            totalX = 0f
                            totalY = 0f
                            mode = 0
                            gestureLabel = ""
                        },
                        onDragEnd = {
                            if (mode == 2) viewModel.setScrubbingSeekMode(false)
                            if (mode == 3 && abs(totalY) >= 55.dp.toPx()) {
                                val target = if (totalY < 0f) {
                                    ((session.episodeIndex + 1) until session.detail.episodes.size)
                                        .firstOrNull { session.detail.episodes[it].playable }
                                } else {
                                    (session.episodeIndex - 1 downTo 0)
                                        .firstOrNull { session.detail.episodes[it].playable }
                                }
                                if (target != null) {
                                    onPlayEpisode(target)
                                    controlsVisible = true
                                    gestureLabel = if (totalY < 0f) "下一集" else "上一集"
                                } else gestureLabel = if (totalY < 0f) "已经是最后一集" else "已经是第一集"
                                scope.launch { delay(800L); gestureLabel = "" }
                            } else gestureLabel = ""
                        },
                        onDragCancel = {
                            if (mode == 2) viewModel.setScrubbingSeekMode(false)
                            gestureLabel = ""
                        },
                    ) { change, dragAmount ->
                        totalX += dragAmount.x
                        totalY += dragAmount.y
                        if (mode == 0 && maxOf(abs(totalX), abs(totalY)) > 6f) {
                            mode = when {
                                abs(totalY) > abs(totalX) && start.x in (size.width * 0.25f)..(size.width * 0.75f) -> 3
                                abs(totalY) > abs(totalX) -> 1
                                else -> 2
                            }
                            if (mode == 2) viewModel.setScrubbingSeekMode(true)
                        }
                        when (mode) {
                            1 -> {
                                brightness = (brightness - dragAmount.y / size.height.coerceAtLeast(1)).coerceIn(0.05f, 1f)
                                activity?.window?.let { window ->
                                    val attrs = window.attributes
                                    attrs.screenBrightness = brightness
                                    window.attributes = attrs
                                }
                                gestureLabel = "亮度 " + (brightness * 100f).toInt() + "%"
                            }
                            2 -> {
                                val duration = viewModel.position.value.durationMs.takeIf { it > 0L } ?: session.media.durationMs
                                if (duration > 0L) {
                                    viewModel.seekFullscreenBy((dragAmount.x / size.width.coerceAtLeast(1) * duration).toLong())
                                    gestureLabel = "进度 " + formatTimeV2(viewModel.currentPlaybackPositionMs())
                                }
                            }
                            3 -> gestureLabel = if (totalY < 0f) "上滑下一集" else "下滑上一集"
                        }
                        change.consume()
                    }
                }
                .pointerInput(session.media.streamId) {
                    detectTapGestures(
                        onTap = {
                            if (controlsVisible) viewModel.toggleFullscreenPlayback() else controlsVisible = true
                        },
                        onLongPress = {
                            temporarilyFast = true
                            localView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            gestureLabel = "2× 临时加速"
                            viewModel.setTemporaryFullscreenSpeed(2.0f)
                        },
                        onPress = {
                            try { awaitRelease() } finally {
                                if (temporarilyFast) {
                                    temporarilyFast = false
                                    viewModel.setTemporaryFullscreenSpeed(savedSpeed)
                                }
                            }
                        },
                    )
                }
        )
        if (!playerState.isPlaying && controlsVisible) {
            androidx.compose.material3.Surface(
                onClick = { viewModel.toggleFullscreenPlayback(); controlsVisible = true },
                modifier = Modifier.align(Alignment.Center).size(76.dp),
                shape = androidx.compose.foundation.shape.CircleShape,
                color = Color.White.copy(alpha = 0.28f),
                contentColor = Color.White,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = "播放", modifier = Modifier.size(48.dp))
                }
            }
        }
        if (gestureLabel.isNotBlank()) {
            Text(
                gestureLabel,
                color = Color.White,
                fontSize = 18.sp,
                modifier = Modifier.align(Alignment.Center).background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(8.dp)).padding(14.dp),
            )
        }
        if (statsVisible) {
            PlaybackStatsOverlayV2(
                positionFlow = viewModel.position,
                resolutionFallback = if (vw > 0 && vh > 0) "${vw}×${vh}" else "",
                activeSlot = feedState.playerSnapshot.activeKey,
                warmupSlot = feedState.playerSnapshot.warmupKey,
                activeFirstFrameRendered = feedState.playerSnapshot.activeFirstFrameRendered,
                warmupFirstFrameRendered = feedState.playerSnapshot.warmupFirstFrameRendered,
                onReadMediaProxyStatus = onReadMediaProxyStatus,
                modifier = Modifier.align(Alignment.TopStart).padding(start = 8.dp, top = 74.dp),
            )
        }
        if (controlsVisible) {
            Column(
                Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding().background(Color.Black.copy(alpha = 0.58f)).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onClose) { Text("返回") }
                    Column(Modifier.weight(1f)) {
                        Text(session.card.title, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(session.episode.title, color = Color.LightGray, fontSize = 12.sp)
                    }
                    Surface(shape = RoundedCornerShape(16.dp), color = Color.White.copy(alpha = 0.12f), contentColor = Color.White) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Text(currentClock, fontSize = 11.sp)
                            if (batteryPercent >= 0) {
                                BatteryGlyphV2(batteryPercent, batteryCharging)
                                Text("$batteryPercent%", fontSize = 10.sp)
                            }
                        }
                    }
                    TextButton(onClick = {
                        orientationLocked = !orientationLocked
                        activity?.requestedOrientation = if (orientationLocked) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    }) { Text(if (orientationLocked) "🔒 横屏" else "旋转锁") }
                    Box {
                        TextButton(onClick = { moreMenuExpanded = true }) { Text("更多 ⋮") }
                        DropdownMenu(expanded = moreMenuExpanded, onDismissRequest = { moreMenuExpanded = false }) {
                            DropdownMenuItem(text = { Text("播中搜索") }, onClick = { moreMenuExpanded = false; searchDialogVisible = true })
                            DropdownMenuItem(text = { Text("倍速设置") }, onClick = { moreMenuExpanded = false; speedDialogVisible = true })
                            DropdownMenuItem(text = { Text("清晰度选择") }, onClick = { moreMenuExpanded = false; qualityDialogVisible = true })
                            DropdownMenuItem(text = { Text(if (playbackSettings.autoplay) "关闭自动连播" else "开启自动连播") }, onClick = { moreMenuExpanded = false; onToggleAutoplay() })
                            DropdownMenuItem(text = { Text(if (danmakuEnabled) "关闭弹幕" else "开启弹幕") }, onClick = { moreMenuExpanded = false; onToggleDanmaku() })
                            DropdownMenuItem(text = { Text(if (feedState.stopAtEndOfEpisode) "取消播完本集停止" else "播完本集后停止") }, onClick = {
                                moreMenuExpanded = false
                                viewModel.setStopAtEndOfEpisode(!feedState.stopAtEndOfEpisode)
                                Toast.makeText(context, if (!feedState.stopAtEndOfEpisode) "本集结束后停止连播" else "已取消本集结束停止", Toast.LENGTH_SHORT).show()
                            })
                            DropdownMenuItem(text = { Text("定时关闭：${if (sleepMinutes == 0) "不开启" else "${sleepMinutes} 分钟"}") }, onClick = {
                                moreMenuExpanded = false
                                sleepMinutes = when (sleepMinutes) { 0 -> 15; 15 -> 30; 30 -> 60; 60 -> 90; else -> 0 }
                            })
                            DropdownMenuItem(text = { Text(if (statsVisible) "关闭 Stats for nerds" else "Stats for nerds") }, onClick = {
                                moreMenuExpanded = false
                                statsVisible = !statsVisible
                            })
                            DropdownMenuItem(text = { Text("诊断报告 / 复制") }, onClick = {
                                moreMenuExpanded = false
                                scope.launch {
                                    diagnostics = runCatching { onBuildDiagnostics() }.getOrElse { "诊断失败：" + it.javaClass.simpleName }
                                    diagnosticsVisible = true
                                }
                            })
                            DropdownMenuItem(text = { Text(if (episodesVisible) "隐藏选集" else "显示选集") }, onClick = { moreMenuExpanded = false; episodesVisible = !episodesVisible })
                        }
                    }
                }
            }
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding()
                    .padding(bottom = if (isLandscape) 0.dp else 52.dp)
                    .background(Color.Black.copy(alpha = 0.62f)).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FullscreenSeekBarOverlay(
                    positionFlow = viewModel.position,
                    fallbackDurationMs = session.media.durationMs,
                    onSeek = viewModel::seekFullscreen,
                    onScrubbing = viewModel::setScrubbingSeekMode,
                    onReplay = { viewModel.seekFullscreenBy(-10_000L) },
                    onForward = { viewModel.seekFullscreenBy(10_000L) },
                    modifier = Modifier.fillMaxWidth(),
                )
            if (handoffDevices.isNotEmpty()) {
                    Text("局域网接力设备", color = Color.White, fontSize = 11.sp)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(handoffDevices, key = { it.deviceId }) { target ->
                            OutlinedButton(
                                enabled = !handoffSending,
                                onClick = {
                                    val network = handoffNetwork ?: return@OutlinedButton
                                    handoffSending = true
                                    handoffMessage = "正在接力到 ${target.displayName}…"
                                    scope.launch {
                                        val wasPlayingBeforeHandoff = playerState.isPlaying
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
                                        handoffMessage = if (result?.accepted == true) {
                                            "已接力到 ${target.displayName}"
                                        } else {
                                            if (wasPlayingBeforeHandoff) viewModel.toggleFullscreenPlayback()
                                            "接力失败：${result?.message ?: "网络不可用"}"
                                        }
                                        handoffSending = false
                                    }
                                },
                            ) { Text("${target.displayName} · ${target.shortCode}") }
                        }
                    }
                }
                if (handoffMessage.isNotBlank()) {
                    Text(handoffMessage, color = if (handoffMessage.startsWith("已接力")) Color(0xFFB8E5C5) else Color.LightGray, fontSize = 10.sp)
                }
                if (diagnosticsVisible) {
                    Text(diagnostics, color = Color.LightGray, fontSize = 9.sp, maxLines = 5, overflow = TextOverflow.Ellipsis)
                    TextButton(onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("Beixiaoguo diagnostics", diagnostics))
                        Toast.makeText(context, "已复制诊断报告", Toast.LENGTH_SHORT).show()
                    }) { Text("复制诊断报告") }
                }
            }
        }
        if (!isLandscape) {
            BottomEpisodeBarV2(total = session.detail.episodes.size, onOpen = { episodesVisible = true },
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 4.dp))
        }
        if (speedDialogVisible) AlertDialog(
            onDismissRequest = { speedDialogVisible = false },
            title = { Text("播放倍速") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${"%.2f".format(Locale.ROOT, playbackSettings.speed)}×")
                    Slider(
                        value = playbackSettings.speed.coerceIn(0.5f, 5f),
                        onValueChange = { viewModel.setFullscreenSpeed(kotlin.math.round(it * 10f) / 10f) },
                        valueRange = 0.5f..5.0f,
                        steps = 44,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 3f, 4f, 5f).chunked(3).forEach { rowSpeeds ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                rowSpeeds.forEach { speed ->
                                    val selected = kotlin.math.abs(playbackSettings.speed - speed) < 0.01f
                                    Box(
                                        Modifier.weight(1f).height(32.dp).clip(RoundedCornerShape(8.dp))
                                            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)
                                            .clickable { viewModel.setFullscreenSpeed(speed) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text("${speed}×", color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                            fontSize = 12.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium)
                                    }
                                }
                                repeat(3 - rowSpeeds.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { speedDialogVisible = false }) { Text("完成") } },
        )
        if (qualityDialogVisible) AlertDialog(
            onDismissRequest = { qualityDialogVisible = false },
            title = { Text("选择清晰度") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    session.media.variants.forEach { variant ->
                        TextButton(onClick = { viewModel.selectFullscreenVariant(variant.label); qualityDialogVisible = false }) {
                            Text(variant.label + if (variant.label == session.media.variantLabel) "  ✓" else "")
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { qualityDialogVisible = false }) { Text("关闭") } },
        )
        if (searchDialogVisible) AlertDialog(
            onDismissRequest = { searchDialogVisible = false },
            title = { Text("播中搜索") },
            text = {
                Column(Modifier.fillMaxWidth().heightIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it.take(128) },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            label = { Text("剧名 / 关键词") },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { runInPlayerSearch() }),
                        )
                        Button(onClick = { runInPlayerSearch() }, enabled = !searchLoading) { Text("搜索") }
                    }
                    if (searchLoading) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (searchError.isNotBlank()) Text(searchError, color = MaterialTheme.colorScheme.error)
                    if (searchResults.isEmpty() && !searchLoading && searchError.isBlank()) {
                        Text("搜索后点击结果，打开对应剧集详情。", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    }
                    LazyColumn(Modifier.heightIn(max = 340.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(searchResults, key = { it.hardKey }) { result ->
                            TextButton(onClick = {
                                searchDialogVisible = false
                                onOpenSeriesResult(result)
                            }, modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.fillMaxWidth()) {
                                    Text(result.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(if (result.episodeCount > 0) "全" + result.episodeCount + "集" else "短剧",
                                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { searchDialogVisible = false }) { Text("关闭") } },
        )
        if (episodesVisible) {
            ModalBottomSheet(
                onDismissRequest = { episodesVisible = false },
                containerColor = Color(0xFF17171D),
                contentColor = Color.White,
                dragHandle = {
                    androidx.compose.material3.BottomSheetDefaults.DragHandle(color = Color(0xFF777983))
                },
            ) {
                val episodeCount = session.detail.episodes.size
                val segmentCount = ((episodeCount + 99) / 100).coerceAtLeast(1)
                val safeSegment = episodeSegment.coerceIn(0, segmentCount - 1)
                val segmentStart = safeSegment * 100
                val visibleEpisodes = session.detail.episodes.drop(segmentStart).take(100)
                Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).padding(horizontal = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text("选集", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            Text("共 ${session.detail.episodes.size} 集", color = Color.LightGray, fontSize = 11.sp)
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { episodesVisible = false }) { Text("关闭") }
                    }
                    if (segmentCount > 1) {
                        androidx.compose.foundation.lazy.LazyRow(
                            Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            items((0 until segmentCount).toList(), key = { it }) { segment ->
                                val first = segment * 100 + 1
                                val last = minOf((segment + 1) * 100, episodeCount)
                                FilterPillV2("$first–$last 集", safeSegment == segment) { episodeSegment = segment }
                            }
                        }
                    }
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 40.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 470.dp).padding(bottom = 20.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(2.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        gridItemsIndexed(visibleEpisodes, key = { _, episode -> episode.id }) { localIndex, episode ->
                            val index = segmentStart + localIndex
                            Column(
                                Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(6.dp))
                                    .background(if (index == session.episodeIndex) Color(0xFF30452C) else Color(0xFF24242A))
                                    .clickable(enabled = episode.playable) { episodesVisible = false; onPlayEpisode(index) },
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    if (index == session.episodeIndex) "✓" else (index + 1).toString(),
                                    color = if (index == session.episodeIndex) Color(0xFFB8E5C5) else if (episode.playable) Color.White else Color(0xFFECA6A6),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                )
                                if (!episode.playable) Text("🔒", fontSize = 8.sp, lineHeight = 9.sp)
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun CatalogRowV2(
    card: WorkCardV2,
    subtitle: String = if (card.episodeCount > 0) "全${card.episodeCount}集" else "短剧",
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = secureArtworkUrl(card.coverUrl),
            contentDescription = card.title,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier.size(72.dp, 96.dp).clip(RoundedCornerShape(8.dp)),
        )
        Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(card.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = Color.Gray, fontSize = 12.sp)
            if (card.description.isNotBlank()) Text(card.description, color = Color.LightGray, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

private fun nextSpeed(current: Float): Float {
    val choices = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 2.5f, 3f, 4f, 5f)
    return choices[(choices.indexOfFirst { it >= current }.coerceAtLeast(0) + 1) % choices.size]
}

private fun formatTimeV2(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L) / 1000L).toInt()
    return "%02d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}

/** Only this overlay subscribes to the 250 ms player position flow. */
@Composable
private fun FullscreenSeekBarOverlay(
    positionFlow: StateFlow<PlaybackPosition>,
    fallbackDurationMs: Long,
    onSeek: (Long) -> Unit,
    onScrubbing: (Boolean) -> Unit,
    onReplay: () -> Unit,
    onForward: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val position by positionFlow.collectAsState()
    val duration = position.durationMs.takeIf { it > 0L } ?: fallbackDurationMs
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onReplay) { Text("−10s", color = Color.White, fontSize = 12.sp) }
            Spacer(Modifier.weight(1f))
            Text(formatTimeV2(position.positionMs) + " / " + formatTimeV2(duration), color = Color.White, fontSize = 11.sp, maxLines = 1)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onForward) { Text("+10s", color = Color.White, fontSize = 12.sp) }
        }
        if (duration > 0L) FineSeekBarV2(
            currentPositionMs = position.positionMs,
            durationMs = duration,
            onSeek = onSeek,
            onScrubbing = onScrubbing,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun BottomEpisodeBarV2(total: Int, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onOpen,
        modifier = modifier.height(44.dp),
        shape = RoundedCornerShape(7.dp),
        color = Color(0xFF262626),
        contentColor = Color.White,
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (total > 0) "选集 · 全 $total 集" else "选集", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Text("⌃", fontSize = 18.sp)
        }
    }
}

@Composable
private fun BatteryGlyphV2(percent: Int, charging: Boolean) {
    val tint = when {
        charging -> Color(0xFFFFD54F)
        percent in 0..20 -> Color(0xFFE57373)
        else -> Color(0xFF9BD66E)
    }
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
