@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.beixiaoguo.mobile.v2

import com.beixiaoguo.mobile.v2.ui.PlaybackStatsOverlayV2

import androidx.compose.animation.slideOutVertically

import androidx.compose.animation.slideInVertically

import androidx.compose.animation.AnimatedVisibility

import com.beixiaoguo.mobile.v2.ui.EmptyView

import com.beixiaoguo.mobile.v2.ui.PosterGrid

import com.beixiaoguo.mobile.v2.ui.DramaGridCard

import com.beixiaoguo.mobile.v2.ui.HistoryWatchCardV2

import com.beixiaoguo.mobile.v2.ui.fullLine

import com.beixiaoguo.mobile.v2.ui.AppRoute as UiAppRoute

import com.beixiaoguo.mobile.v2.ui.AppTab as UiAppTab

import com.beixiaoguo.mobile.v2.ui.AppRouter as UiAppRouter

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
import com.beixiaoguo.mobile.v2.ui.PlayerTheme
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

private data class RankBoardOptionV2(val id: String, val label: String)
private data class RankContentGroupV2(val id: String, val label: String, val boards: List<RankBoardOptionV2>)

private fun parseRankContentGroupsV2(raw: String): List<RankContentGroupV2> {
    val root = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyList()
    val containers = mutableListOf<JSONObject>()
    fun visit(value: JSONObject, depth: Int) {
        if (depth > 5 || containers.size > 128 || containers.any { it === value }) return
        containers += value
        for (key in listOf("data", "result", "payload", "response", "content", "rank", "ranking")) {
            value.optJSONObject(key)?.let { visit(it, depth + 1) }
            value.optJSONArray(key)?.let { array ->
                for (i in 0 until minOf(array.length(), 32)) array.optJSONObject(i)?.let { visit(it, depth + 1) }
            }
        }
    }
    visit(root, 0)
    val arrayKeys = listOf("contents", "content_list", "contentList", "content_tabs", "contentTabs",
        "content_groups", "contentGroups", "rank_contents", "rankContents", "groups", "categories", "items")
    val output = LinkedHashMap<String, RankContentGroupV2>()
    for (container in containers) {
        for (key in arrayKeys) {
            val array = container.optJSONArray(key) ?: continue
            for (i in 0 until minOf(array.length(), 64)) {
                val row = array.optJSONObject(i) ?: continue
                fun text(vararg keys: String): String {
                    for (candidate in keys) {
                        val value = row.opt(candidate)
                        if (value != null && value !== JSONObject.NULL) {
                            val normalized = value.toString().trim()
                            if (normalized.isNotBlank() && !normalized.equals("null", true)) return normalized.take(120)
                        }
                    }
                    return ""
                }
                val id = text("content", "content_id", "contentId", "type", "id", "key", "value")
                val label = text("title", "name", "label", "text", "content_name", "contentName").ifBlank { id }
                if (id.isBlank() || label.isBlank()) continue
                val boardArray = listOf("boards", "board_list", "boardList", "rank_boards", "rankBoards", "children", "items", "list")
                    .firstNotNullOfOrNull { row.optJSONArray(it) }
                val boards = buildList {
                    if (boardArray != null) {
                        for (j in 0 until minOf(boardArray.length(), 64)) {
                            val boardRow = boardArray.optJSONObject(j)
                            if (boardRow == null) {
                                val boardId = boardArray.optString(j).trim()
                                if (boardId.isNotBlank()) add(RankBoardOptionV2(boardId, boardId))
                            } else {
                                val boardId = listOf("board", "board_id", "boardId", "id", "key", "value", "type")
                                    .firstNotNullOfOrNull { keyName -> boardRow.opt(keyName)?.toString()?.trim()?.takeIf { it.isNotBlank() && it != "null" } }
                                    .orEmpty()
                                val boardLabel = listOf("title", "name", "label", "text")
                                    .firstNotNullOfOrNull { keyName -> boardRow.opt(keyName)?.toString()?.trim()?.takeIf { it.isNotBlank() && it != "null" } }
                                    .orEmpty().ifBlank { boardId }
                                if (boardId.isNotBlank() && boardLabel.isNotBlank()) add(RankBoardOptionV2(boardId, boardLabel))
                            }
                        }
                    }
                }.distinctBy { it.id }
                output.putIfAbsent(id, RankContentGroupV2(id, label, boards))
            }
        }
    }
    return output.values.toList()
}

private enum class MobileTabV2(val label: String) {
    FEED("推荐"), RANK("排行榜"), NEW("新剧"), SEARCH("搜索"), MINE("我的"),
}

@Composable
fun MobileShellV2(
    viewModel: FeedViewModel,
    catalog: CoreCatalogV2,
    gateway: CoreV2Gateway,
    libraryStore: LibraryStoreV2,
    onCheckUpdate: () -> Unit,
    handoffEnabled: Boolean = false,
    onHandoffEnabledChange: (Boolean) -> Unit = {},
    handoffNetwork: LanHandoffNetworkV2? = null,
    diagnosticsEnabled: Boolean = false,
    onDiagnosticsEnabledChange: (Boolean) -> Unit = {},
    diagnosticInboxRevision: Int = 0,
) {
    val feedState by viewModel.state.collectAsState()
    val records by libraryStore.records.collectAsState()
    val playbackSettings by libraryStore.playbackSettings.collectAsState()
    val fullscreenSession by viewModel.fullscreenPlayback.collectAsState()
    val router = remember { UiAppRouter() }
    fun routerTab(target: MobileTabV2): UiAppTab = when (target) {
        MobileTabV2.FEED -> UiAppTab.FEED
        MobileTabV2.RANK -> UiAppTab.RANK
        MobileTabV2.NEW -> UiAppTab.NEW
        MobileTabV2.SEARCH -> UiAppTab.SEARCH
        MobileTabV2.MINE -> UiAppTab.MINE
    }
    val tab = when (router.tab) {
        UiAppTab.FEED -> MobileTabV2.FEED
        UiAppTab.RANK -> MobileTabV2.RANK
        UiAppTab.NEW -> MobileTabV2.NEW
        UiAppTab.SEARCH -> MobileTabV2.SEARCH
        UiAppTab.MINE -> MobileTabV2.MINE
    }
    val tabStateHolder = rememberSaveableStateHolder()
    val selectedCard = (router.top as? UiAppRoute.Series)?.card
    var detail by remember { mutableStateOf<WorkDetailV2?>(null) }
    var seasons by remember { mutableStateOf<List<SeriesSeasonV2>>(emptyList()) }
    var detailLoading by remember { mutableStateOf(false) }
    var detailError by remember { mutableStateOf("") }

    LaunchedEffect(selectedCard?.hardKey) {
        val card = selectedCard
        if (card == null) {
            detail = null
            seasons = emptyList()
            detailError = ""
            detailLoading = false
        } else {
            detailLoading = true
            detailError = ""
            try {
                detail = catalog.getSeriesDetailModel(card)
                seasons = runCatching { catalog.getSeriesSeasons(card.id) }.getOrDefault(emptyList())
            } catch (error: Exception) {
                detail = null
                detailError = "详情加载失败（" + error.javaClass.simpleName + "）"
            } finally {
                detailLoading = false
            }
        }
    }

    BackHandler(enabled = fullscreenSession != null || router.canGoBack) {
        when {
            fullscreenSession != null -> viewModel.closeFullscreenPlayback()
            else -> router.back()
        }
    }

    val feedVisible = fullscreenSession == null && selectedCard == null && tab == MobileTabV2.FEED
    LaunchedEffect(feedVisible) { viewModel.onFeedVisibilityChanged(feedVisible) }

    Box(Modifier.fillMaxSize()) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0),
        bottomBar = {
            if (fullscreenSession == null && selectedCard == null) {
                NavigationBar(containerColor = if (tab == MobileTabV2.FEED) Color(0xFF0B0B0D) else MaterialTheme.colorScheme.surface) {
                    MobileTabV2.values().forEach { item ->
                        NavigationBarItem(
                            selected = tab == item,
                            onClick = { if (tab == item) router.reselect(routerTab(item)) else router.select(routerTab(item)) },
                            icon = {
                                val selected = tab == item
                                val image = when (item) {
                                    MobileTabV2.FEED -> if (selected) Icons.Filled.Home else Icons.Outlined.Home
                                    MobileTabV2.RANK -> if (selected) Icons.Filled.Leaderboard else Icons.Outlined.Leaderboard
                                    MobileTabV2.NEW -> if (selected) Icons.Filled.CalendarMonth else Icons.Outlined.CalendarMonth
                                    MobileTabV2.SEARCH -> if (selected) Icons.Filled.Search else Icons.Outlined.Search
                                    MobileTabV2.MINE -> if (selected) Icons.Filled.Star else Icons.Outlined.Star
                                }
                                Icon(image, contentDescription = item.label)
                            },
                            label = { Text(item.label, fontSize = 10.sp) },
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(bottom = innerPadding.calculateBottomPadding()).background(MaterialTheme.colorScheme.background)) {
            when {
                fullscreenSession != null -> Unit
                selectedCard != null -> {
                    val card = selectedCard!!
                    when {
                        detailLoading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                        detail == null -> Column(
                            Modifier.align(Alignment.Center).padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(detailError.ifBlank { "详情暂不可用" }, color = Color.White)
                            Button(onClick = { router.back() }) { Text("返回") }
                        }
                        else -> SeriesScreenV2(
                            card = card,
                            detail = detail!!,
                            seasons = seasons,
                            record = records[card.hardKey],
                            onBack = { router.back() },
                            onSelectSeason = { season ->
                                router.openSeries(WorkCardV2(
                                    id = season.seriesId,
                                    title = season.title,
                                    coverUrl = season.coverUrl,
                                    episodeCount = season.episodeCount,
                                    sourceId = card.sourceId,
                                ))
                            },
                            onPlayEpisode = { index ->
                                val currentDetail = detail
                                val episode = currentDetail?.episodes?.getOrNull(index)
                                if (currentDetail != null && episode != null) {
                                    val saved = records[card.hardKey]
                                    val savedPosition = if (saved?.lastEpisodeId == episode.id) saved.positionMs else 0L
                                    val resume = safeResumePosition(savedPosition, episode.durationMs)
                                    viewModel.startFullscreenPlayback(card, currentDetail, index, resume)
                                }
                            },
                            onToggleFavorite = { viewModel.toggleFavorite(card) },
                            onToggleFollowing = { viewModel.toggleFollowing(card) },
                            onMarkWatched = { index, watched -> viewModel.toggleEpisodeWatched(card, index, watched) },
                        )
                    }
                }
                else -> tabStateHolder.SaveableStateProvider(tab.name) {
                    when (tab) {
                    MobileTabV2.FEED -> FeedScreen(
                        viewModel = viewModel,
                        onCheckUpdate = onCheckUpdate,
                        onOpenSeries = { router.openSeries(it) },
                        onOpenFullscreen = viewModel::loadDetailAndStartFullscreen,
                    )
                    MobileTabV2.RANK -> com.beixiaoguo.mobile.v2.ui.RankingScreenV2(
                        catalog = catalog,
                        libraryStore = libraryStore,
                        viewModel = viewModel,
                        onOpenSeries = { router.openSeries(it) },
                    )
                    MobileTabV2.NEW -> com.beixiaoguo.mobile.v2.ui.NewReleasesScreenV2(
                        catalog = catalog,
                        libraryStore = libraryStore,
                        viewModel = viewModel,
                        onOpenSeries = { router.openSeries(it) },
                    )
                    MobileTabV2.SEARCH -> com.beixiaoguo.mobile.v2.ui.SearchScreenV2(
                        catalog = catalog,
                        libraryStore = libraryStore,
                        history = libraryStore.searchHistory.collectAsState().value,
                        viewModel = viewModel,
                        onOpenSeries = { router.openSeries(it) },
                    )
                    MobileTabV2.MINE -> MineScreenV2(
                        records = records,
                        history = libraryStore.searchHistory.collectAsState().value,
                        settings = playbackSettings,
                        ignoredKeys = libraryStore.notInterestedWorkIds.collectAsState().value,
                        libraryStore = libraryStore,
                        catalog = catalog,
                        viewModel = viewModel,
                        onOpenSeries = { router.openSeries(it) },
                        onCheckUpdate = onCheckUpdate,
                        handoffEnabled = handoffEnabled,
                        onHandoffEnabledChange = onHandoffEnabledChange,
                        diagnosticsEnabled = diagnosticsEnabled,
                        onDiagnosticsEnabledChange = onDiagnosticsEnabledChange,
                        diagnosticInboxRevision = diagnosticInboxRevision,
                    )
                    }
                }
            }
    
    
        }
    }
    AnimatedVisibility(
        visible = fullscreenSession != null,
        modifier = Modifier.fillMaxSize(),
        enter = slideInVertically { it },
        exit = slideOutVertically { it },
    ) {
        val activeSession = fullscreenSession
        if (activeSession != null) {
            FullscreenPlayerScreenV2(
                session = activeSession,
                viewModel = viewModel,
                catalog = catalog,
                onOpenSeriesResult = { result ->
                    viewModel.closeFullscreenPlayback()
                    router.openSeries(result)
                },
                handoffNetwork = handoffNetwork,
                playbackSettings = playbackSettings,
                danmakuEnabled = playbackSettings.danmakuEnabled,
                danmaku = feedState.danmaku,
                onClose = viewModel::closeFullscreenPlayback,
                onToggleDanmaku = viewModel::toggleDanmaku,
                onToggleAutoplay = viewModel::toggleFullscreenAutoplay,
                onCycleQuality = viewModel::cycleFullscreenQuality,
                onPlayEpisode = viewModel::playEpisodeFromFullscreen,
                onBuildDiagnostics = viewModel::buildDiagnosticsReport,
                onReadMediaProxyStatus = { gateway.mediaProxyStatusJson() },
            )
        }
    }
}
}

@Composable
private fun MineMenuSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, maxLines = 1)
        Spacer(Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun RankingScreenV2(catalog: CoreCatalogV2, onOpenSeries: (WorkCardV2) -> Unit) {
    val scope = rememberCoroutineScope()
    var content by rememberSaveable { mutableStateOf("all") }
    var board by rememberSaveable { mutableStateOf("") }
    var page by remember { mutableStateOf(CatalogPageV2(emptyList())) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var groups by remember { mutableStateOf(listOf(RankContentGroupV2("all", "全部", emptyList()))) }
    var cursor by remember { mutableStateOf("") }
    var loadingMore by remember { mutableStateOf(false) }
    val gridState = rememberLazyGridState()
    LaunchedEffect(content, board) {
        loading = true; error = ""; cursor = ""
        try {
            val raw = catalog.shortRankRawJson(content, board)
            if (groups.size <= 1) parseRankContentGroupsV2(raw).takeIf { it.isNotEmpty() }?.let { groups = it }
            page = com.beixiaoguo.domain.v2.CatalogPayloadParserV2.parseCatalogPage(raw)
            cursor = page.cursor
        } catch (e: Exception) { page = CatalogPageV2(emptyList()); error = "排行榜加载失败（" + e.javaClass.simpleName + "）" }
        finally { loading = false }
    }
    val group = groups.firstOrNull { it.id == content } ?: groups.first()
    LaunchedEffect(gridState, content, board, page.items.size, page.hasMore, cursor, loading) {
        if (loading || loadingMore || !page.hasMore || cursor.isBlank() || page.items.isEmpty()) return@LaunchedEffect
        androidx.compose.runtime.snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }.collect { last ->
            if (!loading && !loadingMore && page.hasMore && cursor.isNotBlank() && last >= (gridState.layoutInfo.totalItemsCount - 5).coerceAtLeast(0)) {
                val requested = cursor
                loadingMore = true
                runCatching { catalog.shortRankPage(content, board, requested) }
                    .onSuccess { next -> page = CatalogPageV2((page.items + next.items).distinctBy { it.hardKey }, next.cursor, next.hasMore); cursor = next.cursor }
                    .onFailure { error = "继续加载失败：" + it.javaClass.simpleName; cursor = "" }
                loadingMore = false
            }
        }
    }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        V2PageHeading("排行榜", "热门短剧 · 实时榜单")
        androidx.compose.foundation.lazy.LazyRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(groups, key = { it.id }) { item -> FilterPillV2(item.label, content == item.id) { content = item.id; board = "" } }
        }
        if (group.boards.isNotEmpty()) androidx.compose.foundation.lazy.LazyRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            item { FilterPillV2("默认榜", board.isBlank()) { board = "" } }
            items(group.boards, key = { it.id }) { item -> FilterPillV2(item.label, board == item.id) { board = item.id } }
        }
        when {
            loading && page.items.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            error.isNotBlank() && page.items.isEmpty() -> Text(error, modifier = Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
            page.items.isEmpty() -> V2EmptyState("这个榜单暂时没有内容")
            else -> androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 100.dp), state = gridState, modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                gridItemsIndexed(page.items, key = { _, it -> it.hardKey }) { index, card ->
                    PosterGridCardV2(card, if (card.heat.isNotBlank()) "热度 " + card.heat else if (card.episodeCount > 0) "全" + card.episodeCount + "集" else "短剧", rank = index + 1, onClick = { onOpenSeries(card) })
                }
                if (page.hasMore && cursor.isNotBlank()) item {
                    Button(onClick = {
                        val old = cursor; loading = true
                        scope.launch {
                            runCatching { catalog.shortRankPage(content, board, old) }.onSuccess { next ->
                                page = CatalogPageV2((page.items + next.items).distinctBy { it.hardKey }, next.cursor, next.hasMore)
                                cursor = next.cursor
                            }.onFailure { error = "继续加载失败：" + it.javaClass.simpleName }
                            loading = false
                        }
                    }) { Text("加载更多") }
                }
            }
        }
    }
}

@Composable
private fun NewReleaseScreenV2(catalog: CoreCatalogV2, onOpenSeries: (WorkCardV2) -> Unit) {
    val scope = rememberCoroutineScope()
    var date by rememberSaveable { mutableStateOf(SimpleDateFormat("yyyyMMdd", Locale.ROOT).format(Date())) }
    var page by remember { mutableStateOf(CatalogPageV2(emptyList())) }
    var dates by remember { mutableStateOf(emptyList<String>()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var cursor by remember { mutableStateOf("") }
    var loadingMore by remember { mutableStateOf(false) }
    val gridState = rememberLazyGridState()
    LaunchedEffect(date) {
        loading = true; error = ""; cursor = ""
        try { page = catalog.newReleasePage(date); cursor = page.cursor; if (page.dates.isNotEmpty()) dates = page.dates }
        catch (e: Exception) { page = CatalogPageV2(emptyList()); error = "新剧日历加载失败（" + e.javaClass.simpleName + "）" }
        finally { loading = false }
    }
    LaunchedEffect(gridState, date, page.items.size, page.hasMore, cursor, loading) {
        if (loading || loadingMore || !page.hasMore || cursor.isBlank() || page.items.isEmpty()) return@LaunchedEffect
        androidx.compose.runtime.snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }.collect { last ->
            if (!loading && !loadingMore && page.hasMore && cursor.isNotBlank() && last >= (gridState.layoutInfo.totalItemsCount - 5).coerceAtLeast(0)) {
                val requested = cursor
                loadingMore = true
                runCatching { catalog.newReleasePage(date, requested) }
                    .onSuccess { next -> page = CatalogPageV2((page.items + next.items).distinctBy { it.hardKey }, next.cursor, next.hasMore, next.dates.ifEmpty { page.dates }); cursor = next.cursor; if (next.dates.isNotEmpty()) dates = next.dates }
                    .onFailure { error = "继续加载失败：" + it.javaClass.simpleName; cursor = "" }
                loadingMore = false
            }
        }
    }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        V2PageHeading("新剧日历", "每天更新 · 发现新故事")
        androidx.compose.foundation.lazy.LazyRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            items(dates.ifEmpty { listOf(shiftDate(date,-1), date, shiftDate(date,1)) }.distinct(), key = { it }) { item ->
                FilterPillV2(formatReleaseDayLabel(item), date == item) { date = item }
            }
        }
        when {
            loading && page.items.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            error.isNotBlank() && page.items.isEmpty() -> Text(error, modifier = Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
            page.items.isEmpty() -> V2EmptyState("这一天暂时没有新剧")
            else -> androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 100.dp), state = gridState, modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                gridItems(page.items, key = { it.hardKey }) { card ->
                    PosterGridCardV2(card, if (card.episodeCount > 0) "全" + card.episodeCount + "集" else "短剧", onClick = { onOpenSeries(card) })
                }
                if (page.hasMore && cursor.isNotBlank()) item {
                    Button(onClick = {
                        val old = cursor; loading = true
                        scope.launch {
                            runCatching { catalog.newReleasePage(date, old) }.onSuccess { next ->
                                page = CatalogPageV2((page.items + next.items).distinctBy { it.hardKey }, next.cursor, next.hasMore, next.dates.ifEmpty { page.dates })
                                cursor = next.cursor; if (next.dates.isNotEmpty()) dates = next.dates
                            }.onFailure { error = "继续加载失败：" + it.javaClass.simpleName }
                            loading = false
                        }
                    }) { Text("加载更多") }
                }
            }
        }
    }
}

@Composable
private fun SearchScreenV2(catalog: CoreCatalogV2, libraryStore: LibraryStoreV2, history: List<String>, onOpenSeries: (WorkCardV2) -> Unit) {
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var suggestions by remember { mutableStateOf(emptyList<String>()) }
    var hotTerms by remember { mutableStateOf(emptyList<String>()) }
    var results by remember { mutableStateOf(CatalogPageV2(emptyList())) }
    var cursor by remember { mutableStateOf("") }
    var loadingMore by remember { mutableStateOf(false) }
    val gridState = rememberLazyGridState()
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        hotTerms = runCatching { parseHotSearchTerms(catalog.hotSearchJson()) }.getOrDefault(emptyList())
        suggestions = runCatching { parseSuggestionTerms(catalog.searchSuggestionsJson("")) }.getOrDefault(emptyList())
    }
    LaunchedEffect(query) {
        delay(250L); suggestions = runCatching { parseSuggestionTerms(catalog.searchSuggestionsJson(query)) }.getOrDefault(emptyList())
    }
    fun submitSearch(value: String = query) {
        val text = value.trim(); if (text.isBlank()) return
        query = text; loading = true; error = ""
        scope.launch {
            try { libraryStore.addSearchHistory(text); results = catalog.searchPage(text); cursor = results.cursor }
            catch (e: Exception) { error = "搜索失败（" + e.javaClass.simpleName + "）" }
            finally { loading = false }
        }
    }
    LaunchedEffect(gridState, query, results.items.size, cursor, results.hasMore, loading) {
        if (loading || loadingMore || query.isBlank() || cursor.isBlank() || !results.hasMore || results.items.isEmpty()) return@LaunchedEffect
        androidx.compose.runtime.snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }.collect { last ->
            if (!loading && !loadingMore && results.hasMore && cursor.isNotBlank() && last >= (gridState.layoutInfo.totalItemsCount - 5).coerceAtLeast(0)) {
                val requested = cursor
                loadingMore = true
                runCatching { catalog.searchPage(query, requested) }
                    .onSuccess { next -> results = CatalogPageV2((results.items + next.items).distinctBy { it.hardKey }, next.cursor, next.hasMore); cursor = next.cursor }
                    .onFailure { error = "继续搜索失败：" + it.javaClass.simpleName; cursor = "" }
                loadingMore = false
            }
        }
    }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        V2PageHeading("搜索", "按剧名或关键词发现短剧")
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(value = query, onValueChange = { query = it.take(128) }, modifier = Modifier.weight(1f).clip(RoundedCornerShape(28.dp)),
                singleLine = true, placeholder = { Text("剧名 / 关键词") }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submitSearch() }), shape = RoundedCornerShape(28.dp))
            Spacer(Modifier.width(8.dp)); Button(onClick = { submitSearch() }, shape = RoundedCornerShape(24.dp)) { Text("搜索") }
        }
        if (results.items.isEmpty() && !loading) {
            if (hotTerms.isNotEmpty()) {
                Text("热门搜索", color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(start = 16.dp, top = 12.dp), fontWeight = FontWeight.SemiBold)
                androidx.compose.foundation.lazy.LazyRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    items(hotTerms.take(10), key = { it }) { term -> FilterPillV2(term, false) { submitSearch(term) } }
                }
            }
            if (suggestions.isNotEmpty() && query.isNotBlank()) {
                Text("搜索联想", color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(start = 16.dp, top = 6.dp), fontWeight = FontWeight.SemiBold)
                androidx.compose.foundation.lazy.LazyRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    items(suggestions.take(10), key = { it }) { term -> FilterPillV2(term, false) { submitSearch(term) } }
                }
            }
            if (history.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("搜索历史", color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f)); TextButton(onClick = { scope.launch { libraryStore.clearSearchHistory() } }) { Text("清空") }
                }
                androidx.compose.foundation.lazy.LazyRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    items(history.take(12), key = { it }) { term -> FilterPillV2(term, false) { submitSearch(term) } }
                }
            }
        }
        if (loading) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(12.dp))
        if (results.items.isNotEmpty()) androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 100.dp), state = gridState, modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            gridItems(results.items, key = { it.hardKey }) { card -> PosterGridCardV2(card, onClick = { onOpenSeries(card) }) }
            if (cursor.isNotBlank()) item {
                Button(onClick = {
                    val old = cursor; loading = true
                    scope.launch {
                        runCatching { catalog.searchPage(query, old) }.onSuccess { next ->
                            results = CatalogPageV2((results.items + next.items).distinctBy { it.hardKey }, next.cursor, next.hasMore); cursor = next.cursor
                        }.onFailure { error = "继续搜索失败：" + it.javaClass.simpleName }
                        loading = false
                    }
                }) { Text("加载更多") }
            }
        }
    }
}
@Composable
private fun MineScreenV2(
    records: Map<String, LibraryRecord>,
    history: List<String>,
    settings: LibraryPlaybackSettingsV2,
    ignoredKeys: Set<String>,
    libraryStore: LibraryStoreV2,
    catalog: CoreCatalogV2,
    viewModel: FeedViewModel,
    onOpenSeries: (WorkCardV2) -> Unit,
    onCheckUpdate: () -> Unit,
    handoffEnabled: Boolean,
    onHandoffEnabledChange: (Boolean) -> Unit,
    diagnosticsEnabled: Boolean,
    onDiagnosticsEnabledChange: (Boolean) -> Unit,
    diagnosticInboxRevision: Int,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf("") }
    var menuExpanded by remember { mutableStateOf(false) }
    var settingsDialog by remember { mutableStateOf(false) }
    var backupDialog by remember { mutableStateOf(false) }
    var aboutDialog by remember { mutableStateOf(false) }
    var resetConfirm by remember { mutableStateOf(false) }
    var diagnosticsVisible by remember { mutableStateOf(false) }
    var diagnosticReport by remember { mutableStateOf("") }
    var inboxVisible by remember { mutableStateOf(false) }
    var licenseVisible by remember { mutableStateOf(false) }
    var licenseText by remember { mutableStateOf("") }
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
            message = runCatching { libraryStore.importBackupJson(raw); "备份已合并导入" }.getOrElse { "导入失败：" + it.javaClass.simpleName }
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
                    DropdownMenuItem(text = { Text("播放引擎设置") }, onClick = { menuExpanded = false; settingsDialog = true })
                    DropdownMenuItem(text = { Text("检查更新") }, onClick = { menuExpanded = false; onCheckUpdate() })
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
                    DropdownMenuItem(text = { Text("诊断与日志中心") }, onClick = {
                        menuExpanded = false
                        scope.launch { diagnosticReport = runCatching { viewModel.buildDiagnosticsReport() }.getOrElse { "诊断生成失败：" + it.javaClass.simpleName }; diagnosticsVisible = true }
                    })
                    DropdownMenuItem(text = { Text("诊断收件箱") }, onClick = { menuExpanded = false; inboxVisible = true })
                    DropdownMenuItem(text = { Text("数据备份与恢复") }, onClick = { menuExpanded = false; backupDialog = true })
                    DropdownMenuItem(text = { Text("更换匿名设备…") }, onClick = { menuExpanded = false; resetConfirm = true })
                    DropdownMenuItem(text = { Text("关于贝小果") }, onClick = { menuExpanded = false; aboutDialog = true })
                }
            }
        },
    ) {
        com.beixiaoguo.mobile.v2.ui.PosterGrid {
            if (recentPreview.isNotEmpty()) {
                fullLine("mine-recent-heading") {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("最近观看", color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                        Spacer(Modifier.weight(1f))
                        Text("长按操作", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp)
                    }
                }
                fullLine("mine-recent-row") {
                    androidx.compose.foundation.lazy.LazyRow(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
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
                    Text("追更预约", color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp))
                }
                gridItems(following, key = { "following:${it.workId}" }) { record ->
                    val card = cardFromRecord(record)
                    com.beixiaoguo.mobile.v2.ui.DramaGridCard(
                        card = card, subtitle = "追更中" + if (record.episodeCount > 0) " · 全${record.episodeCount}集" else "",
                        isFavorite = record.isFavorite, onClick = { onOpenSeries(card) },
                        onToggleFavorite = { scope.launch { libraryStore.upsert(record.copy(isFavorite = !record.isFavorite)) } },
                    )
                }
            }
            if (favorites.isNotEmpty()) {
                fullLine("mine-favorites-heading") {
                    Text("我的收藏", color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp))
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
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp))
                }
                gridItems(ignored, key = { "ignored:${it.workId}" }) { record ->
                    val card = cardFromRecord(record)
                    com.beixiaoguo.mobile.v2.ui.DramaGridCard(
                        card = card, subtitle = "不感兴趣", isFavorite = record.isFavorite,
                        onClick = { onOpenSeries(card) },
                        onToggleFavorite = { scope.launch { libraryStore.upsert(record.copy(isFavorite = !record.isFavorite)) } },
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
    if (settingsDialog) AlertDialog(
        onDismissRequest = { settingsDialog = false },
        title = { Text("播放引擎设置", color = Color(0xFFE1BF72), fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("CORE V2 · DUAL PLAYER POOL", color = Color(0xFFE1BF72), fontSize = 10.sp)
                Text("默认倍速：${"%.2f".format(Locale.ROOT, settings.speed)}×", color = MaterialTheme.colorScheme.onSurface)
                Slider(value = settings.speed, onValueChange = { value ->
                    scope.launch { libraryStore.updatePlaybackSettings(libraryStore.playbackSettings.value.copy(speed = value)) }
                }, valueRange = 0.5f..5.0f, steps = 8)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("自动连播"); Text("播放到结尾后自动衔接下一集", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    Switch(checked = settings.autoplay, onCheckedChange = { value -> scope.launch { libraryStore.updatePlaybackSettings(libraryStore.playbackSettings.value.copy(autoplay = value)) } })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("自动连播时隐藏控制栏"); Text("下一集开始时减少界面打扰", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    Switch(checked = settings.suppressControlsOnAutoNext, onCheckedChange = { value -> scope.launch { libraryStore.updatePlaybackSettings(libraryStore.playbackSettings.value.copy(suppressControlsOnAutoNext = value)) } })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("弹幕", modifier = Modifier.weight(1f))
                    Switch(checked = settings.danmakuEnabled, onCheckedChange = { value -> scope.launch { libraryStore.updatePlaybackSettings(libraryStore.playbackSettings.value.copy(danmakuEnabled = value)) } })
                }
                androidx.compose.material3.OutlinedTextField(
                    value = settings.preferredVariantLabel,
                    onValueChange = { value -> scope.launch { libraryStore.updatePlaybackSettings(libraryStore.playbackSettings.value.copy(preferredVariantLabel = value)) } },
                    label = { Text("清晰度偏好（可留空为自动）") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                Text("双核预热：由 Core V2 播放池管理；当前诊断中可查看 Active/Warmup 槽位及本地媒体代理状态。", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("不会创建 Kotlin 二次字节缓存或 SimpleCache。", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = { settingsDialog = false }) { Text("完成") } },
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
    if (aboutDialog) AlertDialog(
        onDismissRequest = { aboutDialog = false },
        title = { Text("关于贝小果 V2") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("贝小果 V2 · Android")
                Text("版本：${BuildConfig.VERSION_NAME}")
                Text("播放内核：Rust Core ABI v2 · DualPlayerPool")
                Text("独立包名：com.beixiaoguo.mobile.v2")
                Text("开源许可：GPL-3.0")
                TextButton(onClick = {
                    scope.launch {
                        licenseText = runCatching { withContext(Dispatchers.IO) { context.assets.open("licenses/CORE-GPL-3.0.txt").bufferedReader().use { it.readText() } } }
                            .getOrElse { "未能读取内置 GPL-3.0 许可：" + it.javaClass.simpleName }
                        licenseVisible = true
                    }
                }) { Text("查看 GPL-3.0 许可全文") }
            }
        },
        confirmButton = { TextButton(onClick = { aboutDialog = false }) { Text("关闭") } },
    )
    if (licenseVisible) AlertDialog(
        onDismissRequest = { licenseVisible = false },
        title = { Text("CORE GPL-3.0") },
        text = { Text(licenseText, modifier = Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), fontSize = 10.sp) },
        confirmButton = { TextButton(onClick = { licenseVisible = false }) { Text("关闭") } },
    )
    if (diagnosticsVisible) AlertDialog(
        onDismissRequest = { diagnosticsVisible = false },
        title = { Text("诊断与日志中心") },
        text = { Text(diagnosticReport, modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), fontSize = 10.sp) },
        confirmButton = { TextButton(onClick = {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Beixiaoguo diagnostics", diagnosticReport))
            message = "诊断报告已复制"; diagnosticsVisible = false
        }) { Text("复制报告") } },
        dismissButton = { TextButton(onClick = { diagnosticsVisible = false }) { Text("关闭") } },
    )
    if (inboxVisible) {
        val inbox = remember(inboxVisible, diagnosticInboxRevision) {
            com.beixiaoguo.mobile.v2.cast.PhoneDiagnosticReceiverV2.readInbox(context)
        }
        AlertDialog(
            onDismissRequest = { inboxVisible = false },
            title = { Text("诊断收件箱（${inbox.size}）") },
            text = {
                if (inbox.isEmpty()) {
                    Text(if (diagnosticsEnabled) "接收器已启用，暂无已接收报告。" else "暂无报告。可在右上角菜单启用局域网诊断接收。")
                } else {
                    Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        inbox.take(20).forEach { item ->
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(item.sourceName + " · " + item.receivedAt, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                                Text(item.report.take(1200), fontSize = 10.sp, maxLines = 6, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                androidx.compose.material3.HorizontalDivider()
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    com.beixiaoguo.mobile.v2.cast.PhoneDiagnosticReceiverV2.clearInbox(context)
                    inboxVisible = false
                }) { Text("清空并关闭") }
            },
            dismissButton = { TextButton(onClick = { inboxVisible = false }) { Text("关闭") } },
        )
    }
}

@Composable
private fun SeriesScreenV2(
    card: WorkCardV2,
    detail: WorkDetailV2,
    seasons: List<SeriesSeasonV2>,
    record: LibraryRecord?,
    onBack: () -> Unit,
    onSelectSeason: (SeriesSeasonV2) -> Unit,
    onPlayEpisode: (Int) -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleFollowing: () -> Unit,
    onMarkWatched: (Int, Boolean) -> Unit,
) {
    var selectedSeasonId by remember(card.hardKey) { mutableStateOf(card.id) }
    var chooseSeason by remember { mutableStateOf(false) }
    var episodeSegment by remember(card.hardKey) { mutableIntStateOf(0) }
    val segmentCount = ((detail.episodes.size + 99) / 100).coerceAtLeast(1)
    val safeSegment = episodeSegment.coerceIn(0, segmentCount - 1)
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("‹ 返回") }
            Spacer(Modifier.weight(1f))
        }
        Box(Modifier.fillMaxWidth().height(250.dp).background(MaterialTheme.colorScheme.background)) {
            val safeCover = secureArtworkUrl(card.coverUrl)
            if (safeCover.isNotBlank()) AsyncImage(
                model = safeCover, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.matchParentSize().blur(24.dp).alpha(0.48f),
            )
            Box(Modifier.matchParentSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, MaterialTheme.colorScheme.background.copy(alpha = 0.52f), MaterialTheme.colorScheme.background))))
            Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.Bottom) {
                AsyncImage(
                    model = safeCover, contentDescription = card.title, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.size(112.dp, 154.dp).clip(RoundedCornerShape(10.dp)),
                )
                Column(Modifier.weight(1f).padding(start = 14.dp, bottom = 2.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(card.title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(if (card.episodeCount > 0) "共 ${card.episodeCount} 集" else "短剧", color = Color(0xFFD4D6CD), fontSize = 12.sp)
                    Text(detail.synopsis.ifBlank { card.description }.take(420), color = Color(0xFFD4D6CD), fontSize = 12.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    Text(if ((record?.lastEpisodeNumber ?: 0) > 0) "继续观看：第 ${record?.lastEpisodeNumber} 集" else "长按选集标记已看", color = Color(0xFF9BD66E), fontSize = 11.sp)
                }
            }
        }
        val resumeEpisodeIndex = detail.episodes.indexOfFirst { it.id == record?.lastEpisodeId }
            .takeIf { it >= 0 } ?: 0
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = { if (detail.episodes.isNotEmpty()) onPlayEpisode(resumeEpisodeIndex) },
                enabled = detail.episodes.any { it.playable },
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) {
                Text(if ((record?.lastEpisodeNumber ?: 0) > 0) "继续看第 ${record?.lastEpisodeNumber} 集" else "播放第 1 集")
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onToggleFavorite, modifier = Modifier.weight(1f)) {
                    Text(if (record?.isFavorite == true) "★ 已收藏" else "☆ 收藏")
                }
                OutlinedButton(onClick = onToggleFollowing, modifier = Modifier.weight(1f)) {
                    Text(if (record?.isFollowing == true) "已追更" else "＋ 追更")
                }
            }
            OutlinedButton(onClick = onToggleFollowing, modifier = Modifier.fillMaxWidth()) {
                Text("追更（上新后提醒）")
            }
        }
        if (seasons.size > 1) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("系列 / 季", color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f)); TextButton(onClick = { chooseSeason = !chooseSeason }) { Text(if (chooseSeason) "收起" else "切换") }
            }
            if (chooseSeason) androidx.compose.foundation.lazy.LazyRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                items(seasons, key = { it.seriesId }) { season ->
                    FilterPillV2(season.title, selectedSeasonId == season.seriesId) { selectedSeasonId = season.seriesId; onSelectSeason(season); episodeSegment = 0 }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("选集", color = MaterialTheme.colorScheme.onBackground, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text("已看 ${record?.watchedEpisodeIndices?.size ?: 0} 集", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
        }
        if (segmentCount > 1) androidx.compose.foundation.lazy.LazyRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            items((0 until segmentCount).toList(), key = { it }) { segment ->
                val start = segment * 100 + 1
                val end = minOf((segment + 1) * 100, detail.episodes.size)
                FilterPillV2("$start–$end 集", safeSegment == segment) { episodeSegment = segment }
            }
        }
        androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 40.dp),
            modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp), horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            gridItemsIndexed(detail.episodes.drop(safeSegment * 100).take(100)) { localIndex, episode ->
                val index = safeSegment * 100 + localIndex
                val watched = index in (record?.watchedEpisodeIndices ?: emptySet())
                val active = record?.lastEpisodeId == episode.id
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).background(
                        when { active -> MaterialTheme.colorScheme.primary.copy(alpha = 0.20f); watched -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f); else -> MaterialTheme.colorScheme.surface }
                    ).combinedClickable(
                        enabled = episode.playable,
                        onClick = { if (episode.playable) onPlayEpisode(index) },
                        onLongClick = { onMarkWatched(index, !watched) },
                    ).padding(vertical = 8.dp, horizontal = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text((if (watched) "✓ " else "") + (index + 1).toString(), color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    if (!episode.playable) Text("🔒", fontSize = 9.sp)
                }
            }
        }
    }
}

@Composable
private fun FullscreenPlayerScreenV2(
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
    val scope = rememberCoroutineScope()
    val playerState by viewModel.playbackUiState.collectAsState()
    val feedState by viewModel.state.collectAsState()
    val savedSpeed by androidx.compose.runtime.rememberUpdatedState(playbackSettings.speed)
    val handoffDevices = handoffNetwork?.devices?.collectAsState()?.value.orEmpty()
    var handoffMessage by remember { mutableStateOf("") }
    var handoffSending by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var episodesVisible by remember { mutableStateOf(false) }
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
                        onTap = { controlsVisible = !controlsVisible },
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
                Modifier.align(Alignment.TopCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.58f)).padding(12.dp),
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
                                Icon(
                                    imageVector = if (batteryCharging) Icons.Filled.BatteryChargingFull else Icons.Filled.BatteryFull,
                                    contentDescription = if (batteryCharging) "正在充电" else "电量",
                                    modifier = Modifier.size(19.dp).rotate(90f),
                                    tint = when { batteryCharging -> Color(0xFFFFD54F); batteryPercent <= 20 -> Color(0xFFE57373); else -> Color(0xFF9BD66E) },
                                )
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
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.62f)).padding(12.dp),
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
                androidx.compose.material3.Surface(
                    onClick = { episodesVisible = true },
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                    shape = RoundedCornerShape(4.dp),
                    color = Color(0xFF262626),
                    contentColor = Color.White,
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("选集 · 全 ${session.detail.episodes.size} 集", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.weight(1f))
                        Text("⌃", fontSize = 18.sp)
                    }
                }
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
                                            viewModel.pauseFullscreenPlayback()
                                            "已接力到 ${target.displayName}"
                                        } else {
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
        if (speedDialogVisible) AlertDialog(
            onDismissRequest = { speedDialogVisible = false },
            title = { Text("播放倍速") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${"%.2f".format(Locale.ROOT, playbackSettings.speed)}×")
                    Slider(value = playbackSettings.speed, onValueChange = viewModel::setFullscreenSpeed, valueRange = 0.5f..5.0f, steps = 8)
                    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 2.5f, 3f, 4f, 5f)) { speed ->
                            FilterPillV2("${speed}×", playbackSettings.speed == speed) { viewModel.setFullscreenSpeed(speed) }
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
                Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).padding(horizontal = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text("选集", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            Text("共 ${session.detail.episodes.size} 集", color = Color.LightGray, fontSize = 11.sp)
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { episodesVisible = false }) { Text("关闭") }
                    }
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 40.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 470.dp).padding(bottom = 20.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(2.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        gridItemsIndexed(session.detail.episodes, key = { _, episode -> episode.id }) { index, episode ->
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

private fun safeResumePosition(savedPositionMs: Long, durationMs: Long): Long =
    if (savedPositionMs > 5_000L && (durationMs <= 0L || savedPositionMs < durationMs - 10_000L))
        (savedPositionMs - 3_000L).coerceAtLeast(0L) else 0L

private fun nextSpeed(current: Float): Float {
    val choices = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 2.5f, 3f, 4f, 5f)
    return choices[(choices.indexOfFirst { it >= current }.coerceAtLeast(0) + 1) % choices.size]
}

private fun formatTimeV2(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L) / 1000L).toInt()
    return "%02d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}

private fun shiftDate(raw: String, amount: Int): String {
    val cal = Calendar.getInstance()
    cal.time = SimpleDateFormat("yyyyMMdd", Locale.ROOT).parse(raw) ?: Date()
    cal.add(Calendar.DAY_OF_MONTH, amount)
    return SimpleDateFormat("yyyyMMdd", Locale.ROOT).format(cal.time)
}

private fun parseSuggestionTerms(raw: String): List<String> {
    val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
    return buildList {
        for (i in 0 until minOf(array.length(), 30)) {
            val item = array.optJSONObject(i) ?: continue
            val term = item.optString("text").ifBlank { item.optString("keyword") }.trim()
            if (term.isNotBlank() && term !in this) add(term.take(80))
        }
    }
}

private fun parseHotSearchTerms(raw: String): List<String> {
    val root = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyList()
    val values = LinkedHashSet<String>()
    val guesses = root.optJSONArray("guesses") ?: JSONArray()
    for (i in 0 until guesses.length()) {
        guesses.optJSONObject(i)?.optString("title")?.takeIf { it.isNotBlank() }?.let(values::add)
    }
    val boards = root.optJSONArray("boards") ?: JSONArray()
    for (i in 0 until boards.length()) {
        val board = boards.optJSONObject(i) ?: continue
        val topics = board.optJSONArray("topics") ?: JSONArray()
        for (j in 0 until topics.length()) {
            topics.optJSONObject(j)?.optString("query")?.takeIf { it.isNotBlank() }?.let(values::add)
        }
        val items = board.optJSONArray("items") ?: JSONArray()
        for (j in 0 until items.length()) {
            items.optJSONObject(j)?.optString("title")?.takeIf { it.isNotBlank() }?.let(values::add)
        }
    }
    return values.take(12)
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
