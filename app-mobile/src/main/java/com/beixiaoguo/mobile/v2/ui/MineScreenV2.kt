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
import com.beixiaoguo.domain.v2.FollowUpScannerV2
import com.beixiaoguo.domain.v2.FollowUpStoreV2
import com.beixiaoguo.domain.v2.LibraryPlaybackSettingsV2
import com.beixiaoguo.domain.v2.LibraryRecord
import com.beixiaoguo.domain.v2.LibraryStoreV2
import com.beixiaoguo.domain.v2.SeriesSeasonV2
import com.beixiaoguo.domain.v2.WorkCardV2
import com.beixiaoguo.domain.v2.WorkDetailV2
import com.beixiaoguo.ffi.v2.CoreV2Gateway
import com.beixiaoguo.player.v2.HandoffDeviceV2
import com.beixiaoguo.player.v2.LanHandoffNetworkV2
import com.beixiaoguo.player.v2.DebugCrashRecorderV2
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
import com.beixiaoguo.mobile.v2.*
import com.beixiaoguo.mobile.v2.BuildConfig


@Composable
private fun MineMenuSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().height(44.dp).clickable { onCheckedChange(!checked) }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        Spacer(Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun MineScreenV2(
    records: Map<String, LibraryRecord>,
    history: List<String>,
    settings: LibraryPlaybackSettingsV2,
    ignoredKeys: Set<String>,
    libraryStore: LibraryStoreV2,
    followUpStore: FollowUpStoreV2,
    followUpScanner: FollowUpScannerV2,
    catalog: CoreCatalogV2,
    viewModel: FeedViewModel,
    onOpenSeries: (WorkCardV2) -> Unit,
    onCheckUpdate: () -> Unit,
    handoffEnabled: Boolean,
    onHandoffEnabledChange: (Boolean) -> Unit,
    diagnosticsEnabled: Boolean,
    onDiagnosticsEnabledChange: (Boolean) -> Unit,
    crashDiagnosticsEnabled: Boolean = false,
    onCrashDiagnosticsEnabledChange: (Boolean) -> Unit = {},
    diagnosticInboxRevision: Int,
    onCreateHandoffDiscovery: () -> LanHandoffNetworkV2? = { null },
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    onThemeModeChange: (AppThemeMode) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lastHandoff by remember(context) {
        com.beixiaoguo.mobile.v2.cast.PhoneHandoffResultRecordV2.observe(context)
    }.collectAsState()
    var message by remember { mutableStateOf("") }
    var menuExpanded by remember { mutableStateOf(false) }
    var settingsDialog by remember { mutableStateOf(false) }
    var playbackLabRuntimeStatus by remember { mutableStateOf("打开播放实验室后读取 Core V2 实时状态。") }
    var backupDialog by remember { mutableStateOf(false) }
    var aboutDialog by remember { mutableStateOf(false) }
    var resetConfirm by remember { mutableStateOf(false) }
    var diagnosticsVisible by remember { mutableStateOf(false) }
    var diagnosticReport by remember { mutableStateOf("") }
    var diagnosticExportPayload by remember { mutableStateOf("") }
    var diagnosticSendStatus by remember { mutableStateOf("") }
    var diagnosticExportStatus by remember { mutableStateOf("") }
    var diagnosticDiscoveryNetwork by remember { mutableStateOf<LanHandoffNetworkV2?>(null) }
    var inboxVisible by remember { mutableStateOf(false) }
    var localInboxRevision by remember { mutableIntStateOf(0) }
    var inboxReports by remember { mutableStateOf<List<com.beixiaoguo.mobile.v2.cast.PhoneDiagnosticReportV2>>(emptyList()) }
    var confirmClearInbox by remember { mutableStateOf(false) }
    var decoderDialogVisible by remember { mutableStateOf(false) }
    var decoderDetails by remember { mutableStateOf("") }
    var licenseVisible by remember { mutableStateOf(false) }
    var licenseText by remember { mutableStateOf("") }
    val followUpScanning by followUpStore.scanning.collectAsState()
    LaunchedEffect(diagnosticsVisible) {
        if (diagnosticsVisible) {
            if (diagnosticDiscoveryNetwork == null) {
                diagnosticDiscoveryNetwork = runCatching { onCreateHandoffDiscovery() }.getOrNull()
            }
        } else {
            diagnosticDiscoveryNetwork = null
            diagnosticSendStatus = ""
            diagnosticExportStatus = ""
        }
    }
    LaunchedEffect(diagnosticsVisible, crashDiagnosticsEnabled) {
        if (diagnosticsVisible) {
            diagnosticReport = runCatching { viewModel.buildDiagnosticsReport() }
                .getOrElse { "诊断生成失败：" + it.javaClass.simpleName }
            if (crashDiagnosticsEnabled) {
                delay(350L)
                diagnosticReport = runCatching { viewModel.buildDiagnosticsReport() }
                    .getOrElse { "诊断生成失败：" + it.javaClass.simpleName }
            }
        }
    }
    androidx.compose.runtime.DisposableEffect(diagnosticDiscoveryNetwork) {
        val active = diagnosticDiscoveryNetwork
        onDispose { active?.close() }
    }
    val emptyDiagnosticPeersFlow = remember {
        kotlinx.coroutines.flow.MutableStateFlow<List<com.beixiaoguo.player.v2.HandoffDeviceV2>>(emptyList())
    }
    val discoveredDiagnosticDevices by (diagnosticDiscoveryNetwork?.devices ?: emptyDiagnosticPeersFlow).collectAsState()
    val diagnosticPeers = discoveredDiagnosticDevices.filter {
        it.serviceType.trim().equals(LanHandoffNetworkV2.DIAGNOSTIC_SERVICE_TYPE, ignoreCase = true)
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val raw = runCatching { libraryStore.exportBackupJson() }.getOrElse { message = "导出失败：" + it.javaClass.simpleName; return@launch }
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    val output = context.contentResolver.openOutputStream(uri) ?: return@runCatching false
                    output.bufferedWriter(Charsets.UTF_8).use { it.write(raw) }; true
                }.getOrDefault(false)
            }
            message = if (saved) "本地库备份已导出" else "备份写入失败"
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val raw = runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        val output = ByteArrayOutputStream()
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val n = input.read(buffer); if (n < 0) break
                            require(output.size() + n <= LibraryStoreV2.MAX_BACKUP_BYTES) { "备份超过 8 MiB" }
                            output.write(buffer, 0, n)
                        }
                        output.toString(Charsets.UTF_8.name())
                    } ?: error("无法读取备份文件")
                }
            }.getOrElse { message = "导入失败：" + it.javaClass.simpleName; return@launch }
            message = runCatching {
                libraryStore.importBackupJson(raw)
                followUpStore.syncWithLibraryRecords(libraryStore.records.value)
                "备份已合并导入"
            }.getOrElse { "导入失败：" + it.javaClass.simpleName }
        }
    }
    val diagnosticExportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    val output = context.contentResolver.openOutputStream(uri) ?: error("无法打开目标文件")
                    val payload = diagnosticExportPayload.ifBlank { diagnosticReport }
                    output.bufferedWriter(Charsets.UTF_8).use { it.write(payload) }
                    true
                }.getOrDefault(false)
            }
            val status = if (saved) "诊断报告已导出" else "诊断报告导出失败"
            message = status
            if (diagnosticsVisible) diagnosticExportStatus = status
        }
    }
    fun exportCrashDiagnostics(baseReport: String?) {
        scope.launch {
            message = "正在整理本机闪退、内存和播放器记录…"
            diagnosticExportStatus = "正在整理本机闪退与内存记录…"
            val currentReport = baseReport ?: runCatching { viewModel.buildDiagnosticsReport() }
                .getOrElse { org.json.JSONObject().put("diagnosticError", it.javaClass.simpleName).toString() }
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    DebugCrashRecorderV2.buildCrashDiagnosticsReport(context, currentReport)
                }
            }
            if (result.isFailure) {
                val errorText = "闪退专项报告生成失败：" + result.exceptionOrNull()?.javaClass?.simpleName.orEmpty()
                message = errorText
                diagnosticExportStatus = errorText
                return@launch
            }
            diagnosticReport = currentReport
            diagnosticExportPayload = result.getOrThrow()
            diagnosticExportLauncher.launch("beixiaoguo-crash-diagnostics-v2.txt")
            val prompt = "请选择保存位置；报告仅保存在本机，不会自动上传"
            message = prompt
            diagnosticExportStatus = prompt
        }
    }
    LaunchedEffect(settingsDialog) {
        if (settingsDialog) {
            while (true) {
                playbackLabRuntimeStatus = try {
                    viewModel.buildDiagnosticsReport()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    "读取 Core V2 状态失败：" + error.javaClass.simpleName
                }
                kotlinx.coroutines.delay(1_000L)
            }
        }
    }
    LaunchedEffect(inboxVisible, diagnosticInboxRevision, localInboxRevision) {
        if (inboxVisible) {
            inboxReports = withContext(Dispatchers.IO) {
                com.beixiaoguo.mobile.v2.cast.PhoneDiagnosticReceiverV2.readInbox(context)
            }
        }
    }
    val recent = records.values.filter { it.lastEpisodeId.isNotBlank() }.sortedByDescending { it.updatedAtMs }.take(50)
    val recentPreview = recent.take(12)
    val following = records.values.filter { it.isFollowing }.sortedByDescending { it.updatedAtMs }.take(100)
    val favorites = records.values.filter { it.isFavorite }.sortedByDescending { it.updatedAtMs }.take(100)
    val ignored = ignoredKeys.mapNotNull { records[it] }.sortedByDescending { it.updatedAtMs }.take(100)

    com.beixiaoguo.mobile.v2.ui.PageScaffold(
        title = "我的",
        actions = {
            Box {
                androidx.compose.material3.IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "更多")
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(modifier = Modifier.height(46.dp), text = { Text("播放实验室") }, onClick = { menuExpanded = false; settingsDialog = true })
                    DropdownMenuItem(
                        modifier = Modifier.height(46.dp),
                        text = { Text("主题外观：${themeMode.label}") },
                        onClick = {
                            val next = when (themeMode) {
                                AppThemeMode.SYSTEM -> AppThemeMode.DARK
                                AppThemeMode.DARK -> AppThemeMode.LIGHT
                                AppThemeMode.LIGHT -> AppThemeMode.SYSTEM
                            }
                            onThemeModeChange(next)
                            menuExpanded = false
                        },
                    )
                    DropdownMenuItem(modifier = Modifier.height(46.dp), text = { Text("检查更新") }, onClick = { menuExpanded = false; onCheckUpdate() })
                    MineMenuSwitchRow(
                        label = "局域网接力",
                        checked = handoffEnabled,
                        onCheckedChange = { onHandoffEnabledChange(it); menuExpanded = false },
                    )
                    MineMenuSwitchRow(
                        label = "接收诊断",
                        checked = diagnosticsEnabled,
                        onCheckedChange = { onDiagnosticsEnabledChange(it); menuExpanded = false },
                    )
                    DropdownMenuItem(modifier = Modifier.height(46.dp), text = { Text("诊断与日志中心") }, onClick = {
                        menuExpanded = false
                        scope.launch { diagnosticReport = runCatching { viewModel.buildDiagnosticsReport() }.getOrElse { "诊断生成失败：" + it.javaClass.simpleName }; diagnosticsVisible = true }
                    })
                    DropdownMenuItem(modifier = Modifier.height(46.dp), text = { Text("诊断收件箱") }, onClick = { menuExpanded = false; inboxVisible = true })
                    DropdownMenuItem(modifier = Modifier.height(46.dp), text = { Text("数据备份与恢复") }, onClick = { menuExpanded = false; backupDialog = true })
                    DropdownMenuItem(modifier = Modifier.height(46.dp), text = { Text("更换匿名设备…") }, onClick = { menuExpanded = false; resetConfirm = true })
                    DropdownMenuItem(modifier = Modifier.height(46.dp), text = { Text("关于贝小果") }, onClick = { menuExpanded = false; aboutDialog = true })
                }
            }
        },
    ) {
        com.beixiaoguo.mobile.v2.ui.PosterGrid {
            lastHandoff?.let { result ->
                fullLine("mine-last-handoff") {
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text("最近一次设备接力", color = MaterialTheme.colorScheme.onBackground,
                            fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                        Text(
                            when {
                                result.success -> "接力成功 · 目标设备已确认"
                                result.outcomeUnknown -> "接力状态未知 · 未收到有效回执"
                                else -> "接力未成功"
                            },
                            color = if (result.success) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp,
                        )
                        Text(
                            "${result.deviceName} · 第 ${result.episode} 集 · ${result.seriesId}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 11.sp,
                        )
                        if (result.message.isNotBlank()) {
                            Text(result.message, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                        }
                    }
                }
            }
            if (recentPreview.isNotEmpty()) {
                fullLine("mine-recent-heading") {
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("最近观看", color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                        Spacer(Modifier.weight(1f))
                        Text("长按操作", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp)
                    }
                }
                fullLine("mine-recent-row") {
                    androidx.compose.foundation.lazy.LazyRow(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(recentPreview, key = { it.workId }) { record ->
                            val card = cardFromRecord(record)
                            com.beixiaoguo.mobile.v2.ui.HistoryWatchCardV2(
                                card = card,
                                episodeLabel = if (record.lastEpisodeNumber > 0) "第 ${record.lastEpisodeNumber} 集" else "继续观看",
                                progress = if (record.episodeCount > 0) (record.lastEpisodeNumber.toFloat() / record.episodeCount).coerceIn(0f, 1f) else 0f,
                                onClick = { onOpenSeries(card) },
                                onContinue = { viewModel.loadDetailAndStartFullscreen(card) },
                                onRemove = { scope.launch { libraryStore.clearHistoryEntry(record.workId); message = "已从最近观看移除" } },
                            )
                        }
                    }
                }
            }
            if (following.isNotEmpty()) {
                fullLine("mine-following-heading") {
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("追更预约（${following.size}）", color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.weight(1f))
                        TextButton(
                            enabled = !followUpScanning,
                            onClick = {
                                scope.launch {
                                    val summary = followUpScanner.scan(force = true, scanAll = true)
                                    message = when {
                                        summary.skippedReason.isNotBlank() -> summary.skippedReason
                                        summary.failedCount > 0 ->
                                            "已检查 ${summary.checkedCount} 部追更（${summary.failedCount} 部失败），发现 ${summary.newNoticeCount} 项新动态"
                                        summary.newNoticeCount > 0 ->
                                            "已检查全部 ${summary.checkedCount} 部追更，发现 ${summary.newNoticeCount} 项新动态"
                                        else -> "已检查全部 ${summary.checkedCount} 部追更，暂无新动态"
                                    }
                                }
                            },
                        ) { Text(if (followUpScanning) "检查中…" else "立即检查") }
                    }
                }
                gridItems(following, key = { "following:${it.workId}" }) { record ->
                    val card = cardFromRecord(record)
                    com.beixiaoguo.mobile.v2.ui.DramaGridCard(
                        card = card, subtitle = "追更中" + if (record.episodeCount > 0) " · 全${record.episodeCount}集" else "",
                        isFavorite = record.isFavorite, isFollowing = true, onClick = { onOpenSeries(card) },
                        onToggleFavorite = { scope.launch { libraryStore.upsert(record.copy(isFavorite = !record.isFavorite)) } },
                        onToggleFollowing = { scope.launch { viewModel.toggleFollowing(card); message = "已取消追更" } },
                    )
                }
            }
            if (favorites.isNotEmpty()) {
                fullLine("mine-favorites-heading") {
                    Text("我的收藏", color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
                }
                gridItems(favorites, key = { "favorite:${it.workId}" }) { record ->
                    val card = cardFromRecord(record)
                    com.beixiaoguo.mobile.v2.ui.DramaGridCard(
                        card = card, subtitle = if (record.episodeCount > 0) "全${record.episodeCount}集" else "",
                        isFavorite = true, onClick = { onOpenSeries(card) },
                        onToggleFavorite = { scope.launch { libraryStore.upsert(record.copy(isFavorite = false)) } },
                    )
                }
            }
            if (ignored.isNotEmpty()) {
                fullLine("mine-ignored-heading") {
                    Text("不感兴趣", color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
                }
                gridItems(ignored, key = { "ignored:${it.workId}" }) { record ->
                    val card = cardFromRecord(record)
                    com.beixiaoguo.mobile.v2.ui.DramaGridCard(
                        card = card, subtitle = "不感兴趣", isFavorite = record.isFavorite, isIgnored = true,
                        onClick = { onOpenSeries(card) },
                        onToggleFavorite = { scope.launch { libraryStore.upsert(record.copy(isFavorite = !record.isFavorite)) } },
                        onRemoveIgnored = { scope.launch { libraryStore.setNotInterested(record.workId, false); message = "已移出不感兴趣" } },
                    )
                }
            }
            if (following.isEmpty() && favorites.isEmpty() && ignored.isEmpty() && recentPreview.isEmpty()) {
                fullLine("mine-empty") {
                    com.beixiaoguo.mobile.v2.ui.EmptyView(Icons.Outlined.StarOutline, "片单还是空的", "浏览短剧后可以收藏或追更")
                }
            }
            if (message.isNotBlank()) fullLine("mine-message") {
                Text(message, color = MaterialTheme.colorScheme.primary, modifier = Modifier.fillMaxWidth().padding(16.dp))
            }
        }
    }
    if (settingsDialog) PlaybackLabDialogV2(
        settings = settings,
        activeNetworkIsWifi = settings.activeNetworkIsWifi,
        runtimeStatus = playbackLabRuntimeStatus,
        labStore = viewModel.playbackLabStore,
        onApplyConfig = viewModel::applyUnifiedPlaybackLabConfig,
        onRefreshRuntimeStatus = {
            scope.launch {
                playbackLabRuntimeStatus = runCatching { viewModel.buildDiagnosticsReport() }
                    .getOrElse { "读取 Core V2 状态失败：" + it.javaClass.simpleName }
            }
        },
        onClearCatalogCache = { catalog.clearMemoryCaches() },
        onClearRamCache = viewModel::clearMediaRamCache,
        onClearDiskCache = viewModel::clearMediaDiskCache,
        onClearPreparedResources = { viewModel.clearPrewarmedResources() },
        onResetNetworkPool = {
            scope.launch {
                runCatching { viewModel.resetNetworkPool() }
                    .onFailure { message = "重置网络池失败：" + it.javaClass.simpleName }
            }
        },
        onReadPlaybackLabStats = { viewModel.playbackLabStats() },
        onClearHomeColdStartCache = { viewModel.clearHomeFeedCache() },
        onDismiss = { settingsDialog = false },
    )
    if (backupDialog) AlertDialog(
        onDismissRequest = { backupDialog = false },
        title = { Text("数据备份与恢复") },
        text = { Text("导出的 JSON 仅包含本地收藏、追更、观看进度和设置；不会包含播放地址、密钥或媒体缓存。") },
        confirmButton = { TextButton(onClick = { backupDialog = false; exportLauncher.launch("beixiaoguo-library-v2.json") }) { Text("导出备份") } },
        dismissButton = { TextButton(onClick = { backupDialog = false; importLauncher.launch(arrayOf("application/json", "text/*")) }) { Text("恢复备份") } },
    )
    if (resetConfirm) AlertDialog(
        onDismissRequest = { resetConfirm = false },
        title = { Text("更换匿名设备") },
        text = { Text("将重置匿名设备资料。收藏、追更、本地历史与进度会保留。此操作不可直接撤销。") },
        confirmButton = { TextButton(onClick = {
            resetConfirm = false
            scope.launch { message = runCatching { catalog.replaceAnonymousDeviceProfile(); "匿名设备资料已重置" }.getOrElse { "重置失败：" + it.javaClass.simpleName } }
        }) { Text("确认更换") } },
        dismissButton = { TextButton(onClick = { resetConfirm = false }) { Text("取消") } },
    )
    if (aboutDialog) AboutDialogV2(
        versionName = BuildConfig.VERSION_NAME,
        onDismiss = { aboutDialog = false },
        onShowLicense = {
            scope.launch {
                licenseText = runCatching {
                    withContext(Dispatchers.IO) {
                        context.assets.open("licenses/CORE-GPL-3.0.txt").bufferedReader().use { it.readText() }
                    }
                }.getOrElse { "未能读取内置 GPL-3.0 许可：" + it.javaClass.simpleName }
                licenseVisible = true
            }
        },
    )
    if (licenseVisible) AlertDialog(
        onDismissRequest = { licenseVisible = false },
        title = { Text("CORE GPL-3.0") },
        text = { Text(licenseText, modifier = Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), fontSize = 10.sp) },
        confirmButton = { TextButton(onClick = { licenseVisible = false }) { Text("关闭") } },
    )
    if (diagnosticsVisible) DiagnosticsCenterDialogV2(
        report = diagnosticReport,
        onCopy = { payload ->
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Beixiaoguo diagnostics", payload))
            message = "诊断报告已复制"
        },
        onExport = { payload ->
            diagnosticExportPayload = payload
            diagnosticExportLauncher.launch("beixiaoguo-diagnostics-v2.txt")
        },
        onShare = { payload ->
            runCatching {
                val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, payload) }
                context.startActivity(Intent.createChooser(send, "分享诊断报告"))
            }.onFailure { message = "无法打开分享面板：" + it.javaClass.simpleName }
        },
        onShowDecoders = {
            decoderDetails = runCatching {
                android.media.MediaCodecList(android.media.MediaCodecList.ALL_CODECS).codecInfos.joinToString("\n") { codec ->
                    codec.name + "（" + (if (codec.isEncoder) "编码器" else "解码器") + "） · " + codec.supportedTypes.joinToString(", ")
                }.take(16000)
            }.getOrElse { "读取解码器列表失败：" + it.javaClass.simpleName }
            decoderDialogVisible = true
        },
        targets = diagnosticPeers,
        sendStatus = diagnosticSendStatus,
        exportStatus = diagnosticExportStatus,
        onRunSelfCheck = { progress -> viewModel.runDiagnosticsSelfCheck(progress) },
        crashDiagnosticsEnabled = crashDiagnosticsEnabled,
        onCrashDiagnosticsEnabledChange = onCrashDiagnosticsEnabledChange,
        onExportCrashDiagnostics = ::exportCrashDiagnostics,
        onClearCrashDiagnostics = {
            val cleared = withContext(Dispatchers.IO) { DebugCrashRecorderV2.clearRecords(context) }
            if (diagnosticsVisible) {
                diagnosticExportStatus = ""
                diagnosticReport = runCatching { viewModel.buildDiagnosticsReport() }
                    .getOrElse { "诊断生成失败：" + it.javaClass.simpleName }
            }
            cleared
        },
        onSendToPhone = { target, payload ->
            val network = diagnosticDiscoveryNetwork
            if (network == null) {
                diagnosticSendStatus = "局域网发现尚未启动"
            } else {
                diagnosticSendStatus = "正在发送到 ${target.displayName}…"
                scope.launch {
                    val result = runCatching { network.sendDiagnostic(target, payload) }
                    diagnosticSendStatus = result.fold(
                        { reply -> if (reply.accepted) "已发送到 ${target.displayName}" else "发送失败：${reply.message}" },
                        { error -> "发送失败：${error.javaClass.simpleName}" },
                    )
                }
            }
        },
        onDismiss = { diagnosticsVisible = false },
    )
    if (inboxVisible) {
        DiagnosticsInboxDialogV2(
            reports = inboxReports,
            diagnosticsEnabled = diagnosticsEnabled,
            onRequestClearAll = { confirmClearInbox = true },
            onDeleteReport = { reportId ->
                scope.launch {
                    val deleted = withContext(Dispatchers.IO) {
                        com.beixiaoguo.mobile.v2.cast.PhoneDiagnosticReceiverV2.deleteInboxReport(context, reportId)
                    }
                    message = if (deleted) "诊断报告已删除" else "删除诊断报告失败"
                    if (deleted) localInboxRevision++
                }
            },
            onDismiss = { inboxVisible = false },
        )
    }
    if (confirmClearInbox) AlertDialog(
        onDismissRequest = { confirmClearInbox = false },
        title = { Text("清空诊断收件箱") },
        text = { Text("这会删除本机收到的全部诊断报告，且无法撤销。") },
        confirmButton = { TextButton(onClick = {
            confirmClearInbox = false
            inboxVisible = false
            scope.launch {
                withContext(Dispatchers.IO) {
                    com.beixiaoguo.mobile.v2.cast.PhoneDiagnosticReceiverV2.clearInbox(context)
                }
                inboxReports = emptyList()
                localInboxRevision++
            }
        }) { Text("确认清空") } },
        dismissButton = { TextButton(onClick = { confirmClearInbox = false }) { Text("取消") } },
    )
    if (decoderDialogVisible) AlertDialog(
        onDismissRequest = { decoderDialogVisible = false },
        title = { Text("MediaCodec 解码器详情") },
        text = { Text(decoderDetails, modifier = Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), fontSize = 10.sp) },
        confirmButton = { TextButton(onClick = { decoderDialogVisible = false }) { Text("关闭") } },
    )
}

private fun cardFromRecord(record: LibraryRecord): WorkCardV2 {
    val separator = record.workId.indexOf(':')
    return if (separator > 0) {
        WorkCardV2(
            id = record.workId.substring(separator + 1),
            title = record.title,
            coverUrl = record.coverUrl,
            episodeCount = record.episodeCount,
            sourceId = record.workId.substring(0, separator),
        )
    } else {
        WorkCardV2(id = record.workId, title = record.title, coverUrl = record.coverUrl, episodeCount = record.episodeCount)
    }
}