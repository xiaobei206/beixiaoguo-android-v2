@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.beixiaoguo.mobile.v2

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.ActivityInfo
import android.widget.Toast
import android.view.TextureView
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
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

private enum class MobileTabV2(val label: String, val glyph: String) {
    FEED("推荐", "推"),
    RANK("排行榜", "榜"),
    NEW("新剧", "新"),
    SEARCH("搜索", "搜"),
    MINE("我的", "我"),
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
) {
    val feedState by viewModel.state.collectAsState()
    val records by libraryStore.records.collectAsState()
    val playbackSettings by libraryStore.playbackSettings.collectAsState()
    val fullscreenSession by viewModel.fullscreenPlayback.collectAsState()
    var tab by rememberSaveable { mutableStateOf(MobileTabV2.FEED) }
    var selectedCard by remember { mutableStateOf<WorkCardV2?>(null) }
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

    BackHandler(enabled = fullscreenSession != null || selectedCard != null) {
        when {
            fullscreenSession != null -> viewModel.closeFullscreenPlayback()
            selectedCard != null -> selectedCard = null
        }
    }

    val feedVisible = fullscreenSession == null && selectedCard == null && tab == MobileTabV2.FEED
    LaunchedEffect(feedVisible) { viewModel.onFeedVisibilityChanged(feedVisible) }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = Color.Black,
        bottomBar = {
            if (fullscreenSession == null && selectedCard == null) {
                NavigationBar(containerColor = Color(0xFF101014)) {
                    MobileTabV2.values().forEach { item ->
                        NavigationBarItem(
                            selected = tab == item,
                            onClick = { tab = item },
                            icon = { Text(item.glyph, fontWeight = FontWeight.Bold) },
                            label = { Text(item.label, fontSize = 10.sp) },
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding).background(Color.Black)) {
            when {
                fullscreenSession != null -> FullscreenPlayerScreenV2(
                    session = fullscreenSession!!,
                    viewModel = viewModel,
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
                )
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
                            Button(onClick = { selectedCard = null }) { Text("返回") }
                        }
                        else -> SeriesScreenV2(
                            card = card,
                            detail = detail!!,
                            seasons = seasons,
                            record = records[card.hardKey],
                            onBack = { selectedCard = null },
                            onSelectSeason = { season ->
                                selectedCard = WorkCardV2(
                                    id = season.seriesId,
                                    title = season.title,
                                    coverUrl = season.coverUrl,
                                    episodeCount = season.episodeCount,
                                    sourceId = card.sourceId,
                                )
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
                else -> when (tab) {
                    MobileTabV2.FEED -> FeedScreen(
                        viewModel = viewModel,
                        onCheckUpdate = onCheckUpdate,
                        onOpenSeries = { selectedCard = it },
                        onOpenFullscreen = viewModel::loadDetailAndStartFullscreen,
                    )
                    MobileTabV2.RANK -> RankingScreenV2(catalog, onOpenSeries = { selectedCard = it })
                    MobileTabV2.NEW -> NewReleaseScreenV2(catalog, onOpenSeries = { selectedCard = it })
                    MobileTabV2.SEARCH -> SearchScreenV2(
                        catalog = catalog,
                        libraryStore = libraryStore,
                        history = libraryStore.searchHistory.collectAsState().value,
                        onOpenSeries = { selectedCard = it },
                    )
                    MobileTabV2.MINE -> MineScreenV2(
                        records = records,
                        history = libraryStore.searchHistory.collectAsState().value,
                        settings = playbackSettings,
                        ignoredKeys = libraryStore.notInterestedWorkIds.collectAsState().value,
                        libraryStore = libraryStore,
                        catalog = catalog,
                        viewModel = viewModel,
                        onOpenSeries = { selectedCard = it },
                        onCheckUpdate = onCheckUpdate,
                        handoffEnabled = handoffEnabled,
                        onHandoffEnabledChange = onHandoffEnabledChange,
                    )
                }
            }
    
    
        }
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
    var rankGroups by remember { mutableStateOf(listOf(RankContentGroupV2("all", "全部", emptyList()))) }
    var cursor by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        runCatching { parseRankContentGroupsV2(catalog.shortRankRawJson("all", "")) }
            .onSuccess { groups ->
                if (groups.isNotEmpty()) {
                    rankGroups = groups
                    if (groups.none { it.id == content }) {
                        content = groups.first().id
                        board = ""
                    }
                }
            }
    }
    LaunchedEffect(content, board) {
        loading = true
        error = ""
        cursor = ""
        try {
            page = catalog.shortRankPage(content, board)
            cursor = page.cursor
        } catch (failure: Exception) {
            page = CatalogPageV2(emptyList())
            error = "排行榜加载失败（" + failure.javaClass.simpleName + "）"
        } finally {
            loading = false
        }
    }
    val activeGroup = rankGroups.firstOrNull { it.id == content } ?: rankGroups.first()
    Column(Modifier.fillMaxSize()) {
        Text("排行榜", modifier = Modifier.padding(16.dp), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        LazyRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(rankGroups, key = { it.id }) { group ->
                Button(onClick = { content = group.id; board = "" }) {
                    Text(if (content == group.id) "• " + group.label else group.label)
                }
            }
        }
        if (activeGroup.boards.isNotEmpty()) {
            LazyRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { OutlinedButton(onClick = { board = "" }) { Text(if (board.isBlank()) "• 默认榜" else "默认榜", fontSize = 12.sp) } }
                items(activeGroup.boards, key = { it.id }) { item ->
                    OutlinedButton(onClick = { board = item.id }) {
                        Text(if (board == item.id) "• " + item.label else item.label, fontSize = 12.sp)
                    }
                }
            }
        }
        when {
            loading -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).padding(24.dp))
            error.isNotBlank() -> Text(error, modifier = Modifier.padding(16.dp), color = Color(0xFFFFB4AB))
            else -> LazyColumn {
                items(page.items, key = { it.hardKey }) { card ->
                    CatalogRowV2(
                        card,
                        subtitle = buildString {
                            append(if (card.episodeCount > 0) "全${card.episodeCount}集" else "短剧")
                            if (card.publishAt.isNotBlank()) append(" · ").append(card.publishAt)
                            if (card.online.isNotBlank()) append(" · ").append(card.online)
                            if (card.heat.isNotBlank()) append(" · 热度 ").append(card.heat)
                        },
                        onClick = { onOpenSeries(card) },
                    )
                }
                if (page.hasMore && cursor.isNotBlank()) item {
                    Button(onClick = {
                        val oldCursor = cursor
                        loading = true
                        scope.launch {
                            runCatching { catalog.shortRankPage(content, board, oldCursor) }
                                .onSuccess { next ->
                                    page = CatalogPageV2(
                                        page.items + next.items.filterNot { row -> page.items.any { it.hardKey == row.hardKey } },
                                        next.cursor, next.hasMore,
                                    )
                                    cursor = next.cursor
                                }
                                .onFailure { error = "继续加载失败（" + it.javaClass.simpleName + "）" }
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
    var availableDates by remember { mutableStateOf(emptyList<String>()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var cursor by remember { mutableStateOf("") }
    LaunchedEffect(date) {
        loading = true
        error = ""
        cursor = ""
        try {
            page = catalog.newReleasePage(date)
            cursor = page.cursor
            if (page.dates.isNotEmpty()) availableDates = page.dates
        } catch (failure: Exception) {
            page = CatalogPageV2(emptyList())
            error = "新剧日历加载失败（" + failure.javaClass.simpleName + "）"
        } finally {
            loading = false
        }
    }
    Column(Modifier.fillMaxSize()) {
        Text("新剧日历", modifier = Modifier.padding(16.dp), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { date = shiftDate(date, -1) }) { Text("前一天") }
            Text(date.take(4) + "-" + date.substring(4, 6) + "-" + date.substring(6, 8), color = Color.White, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = { date = shiftDate(date, 1) }) { Text("后一天") }
        }
        if (availableDates.isNotEmpty()) {
            LazyRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(availableDates, key = { it }) { option ->
                    OutlinedButton(onClick = { date = option }) {
                        Text((if (date == option) "• " else "") + option.take(4) + "-" + option.substring(4, 6) + "-" + option.substring(6, 8))
                    }
                }
            }
        }
        when {
            loading -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).padding(24.dp))
            error.isNotBlank() -> Text(error, modifier = Modifier.padding(16.dp), color = Color(0xFFFFB4AB))
            else -> LazyColumn {
                items(page.items, key = { it.hardKey }) { card ->
                    CatalogRowV2(
                        card,
                        subtitle = buildString {
                            append(if (card.episodeCount > 0) "全${card.episodeCount}集" else "短剧")
                            if (card.publishAt.isNotBlank()) append(" · ").append(card.publishAt)
                            if (card.online.isNotBlank()) append(" · ").append(card.online)
                            if (card.heat.isNotBlank()) append(" · 热度 ").append(card.heat)
                        },
                        onClick = { onOpenSeries(card) },
                    )
                }
                if (page.hasMore && cursor.isNotBlank()) item {
                    Button(onClick = {
                        val oldCursor = cursor
                        loading = true
                        scope.launch {
                            runCatching { catalog.newReleasePage(date, oldCursor) }
                                .onSuccess { next ->
                                    page = CatalogPageV2(
                                        page.items + next.items.filterNot { row -> page.items.any { it.hardKey == row.hardKey } },
                                        next.cursor,
                                        next.hasMore,
                                        next.dates.ifEmpty { page.dates },
                                    )
                                    cursor = next.cursor
                                }
                                .onFailure { error = "继续加载失败（" + it.javaClass.simpleName + "）" }
                            loading = false
                        }
                    }) { Text("加载更多") }
                }
            }
        }
    }
}

@Composable
private fun SearchScreenV2(
    catalog: CoreCatalogV2,
    libraryStore: LibraryStoreV2,
    history: List<String>,
    onOpenSeries: (WorkCardV2) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var suggestions by remember { mutableStateOf(emptyList<String>()) }
    var hotTerms by remember { mutableStateOf(emptyList<String>()) }
    var results by remember { mutableStateOf(CatalogPageV2(emptyList())) }
    var cursor by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        hotTerms = runCatching { parseHotSearchTerms(catalog.hotSearchJson()) }.getOrDefault(emptyList())
        suggestions = runCatching { parseSuggestionTerms(catalog.searchSuggestionsJson("")) }.getOrDefault(emptyList())
    }
    LaunchedEffect(query) {
        delay(250L)
        suggestions = if (query.isBlank()) {
            runCatching { parseSuggestionTerms(catalog.searchSuggestionsJson("")) }.getOrDefault(emptyList())
        } else {
            runCatching { parseSuggestionTerms(catalog.searchSuggestionsJson(query)) }.getOrDefault(emptyList())
        }
    }
    fun submitSearch(value: String = query) {
        val normalized = value.trim()
        if (normalized.isBlank()) return
        query = normalized
        loading = true
        error = ""
        scope.launch {
            try {
                libraryStore.addSearchHistory(normalized)
                results = catalog.searchPage(normalized)
                cursor = results.cursor
            } catch (failure: Exception) {
                error = "搜索失败（" + failure.javaClass.simpleName + "）"
            } finally {
                loading = false
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Text("搜索", modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it.take(128) },
                modifier = Modifier.weight(1f),
                singleLine = true,
                label = { Text("剧名 / 关键词") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submitSearch() }),
            )
            Spacer(Modifier.width(8.dp))
            Button(onClick = { submitSearch() }) { Text("搜索") }
        }
        if (results.items.isEmpty() && !loading) {
            if (hotTerms.isNotEmpty()) {
                Text("热搜", color = Color.White, modifier = Modifier.padding(start = 14.dp, top = 12.dp), fontWeight = FontWeight.SemiBold)
                Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    hotTerms.take(3).forEach { term -> OutlinedButton(onClick = { submitSearch(term) }) { Text(term, fontSize = 11.sp) } }
                }
            }
            if (suggestions.isNotEmpty()) {
                Text("搜索联想", color = Color.White, modifier = Modifier.padding(start = 14.dp, top = 4.dp), fontWeight = FontWeight.SemiBold)
                suggestions.take(8).forEach { term ->
                    TextButton(onClick = { submitSearch(term) }, modifier = Modifier.fillMaxWidth()) {
                        Text(term, modifier = Modifier.fillMaxWidth(), color = Color.LightGray)
                    }
                }
            }
            if (history.isNotEmpty()) {
                Text("搜索历史", color = Color.White, modifier = Modifier.padding(start = 14.dp, top = 4.dp), fontWeight = FontWeight.SemiBold)
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    history.take(3).forEach { term -> OutlinedButton(onClick = { submitSearch(term) }) { Text(term, fontSize = 10.sp) } }
                }
            }
        }
        if (loading) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).padding(16.dp))
        if (error.isNotBlank()) Text(error, color = Color(0xFFFFB4AB), modifier = Modifier.padding(16.dp))
        if (results.items.isNotEmpty()) LazyColumn {
            items(results.items, key = { it.hardKey }) { card -> CatalogRowV2(card, onClick = { onOpenSeries(card) }) }
            if (cursor.isNotBlank()) item {
                Button(onClick = {
                    val requested = cursor
                    loading = true
                    scope.launch {
                        runCatching { catalog.searchPage(query, requested) }
                            .onSuccess { next ->
                                results = CatalogPageV2(results.items + next.items.filterNot { new -> results.items.any { it.hardKey == new.hardKey } }, next.cursor, next.hasMore)
                                cursor = next.cursor
                            }
                            .onFailure { error = "继续搜索失败（" + it.javaClass.simpleName + "）" }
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
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var section by rememberSaveable { mutableStateOf("收藏") }
    var message by remember { mutableStateOf("") }
    var diagnosticReport by remember { mutableStateOf("") }
    var diagnosticVisible by remember { mutableStateOf(false) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val exported = runCatching { libraryStore.exportBackupJson() }.getOrElse { message = "导出失败"; return@launch }
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    val output = context.contentResolver.openOutputStream(uri) ?: return@runCatching false
                    output.bufferedWriter(Charsets.UTF_8).use { it.write(exported) }
                    true
                }.getOrDefault(false)
            }
            message = if (saved) "本地库备份已导出" else "写入备份失败"
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val raw = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    val output = ByteArrayOutputStream()
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        if (output.size() + n > LibraryStoreV2.MAX_BACKUP_BYTES) throw IllegalArgumentException("备份文件超过 8 MiB")
                        output.write(buffer, 0, n)
                    }
                    output.toString(Charsets.UTF_8.name())
                } ?: throw IllegalStateException("无法读取备份文件")
            }
            message = runCatching { libraryStore.importBackupJson(raw); "备份已合并导入" }.getOrElse { "导入失败：" + it.javaClass.simpleName }
        }
    }
    val filtered = when (section) {
        "收藏" -> records.values.filter { it.isFavorite }
        "追更" -> records.values.filter { it.isFollowing }
        "历史" -> records.values.filter { it.lastEpisodeId.isNotBlank() }
        "不感兴趣" -> ignoredKeys.mapNotNull { records[it] }
        else -> emptyList()
    }.sortedByDescending { it.updatedAtMs }
    var historyEpisodeNumbers by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    val visibleRecords = filtered.take(50)
    LaunchedEffect(section, visibleRecords.map { it.workId to it.lastEpisodeId }) {
        historyEpisodeNumbers = emptyMap()
        if (section != "历史") return@LaunchedEffect
        val candidates = visibleRecords.filter { it.lastEpisodeId.isNotBlank() }
        val semaphore = Semaphore(3)
        coroutineScope {
            candidates.forEach { record ->
                launch {
                    val index = try {
                        semaphore.acquire()
                        try {
                            catalog.getSeriesDetailModel(cardFromRecord(record)).episodes
                                .indexOfFirst { episode -> episode.id == record.lastEpisodeId }
                        } finally {
                            semaphore.release()
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        -1
                    }
                    historyEpisodeNumbers = historyEpisodeNumbers + (record.workId to if (index >= 0) index + 1 else 0)
                }
            }
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text("我的", modifier = Modifier.padding(16.dp), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("收藏", "追更", "历史", "不感兴趣").forEach { label ->
                OutlinedButton(onClick = { section = label }) { Text(if (section == label) "• " + label else label, fontSize = 10.sp) }
            }
        }
        visibleRecords.forEach { record ->
            val card = cardFromRecord(record)
            val episodeNumber = historyEpisodeNumbers[record.workId]
            CatalogRowV2(
                card = card,
                subtitle = when {
                    record.lastEpisodeId.isBlank() && record.isFollowing -> "追更中"
                    record.lastEpisodeId.isBlank() -> "本地收藏"
                    episodeNumber != null && episodeNumber > 0 -> "最近观看：第 ${episodeNumber} 集"
                    episodeNumber != null -> "有观看记录"
                    section == "历史" -> "正在读取分集信息…"
                    else -> "有观看记录 · 点击继续"
                },
                onClick = { onOpenSeries(card) },
            )
        }
        if (filtered.isEmpty()) Text("这里还没有内容", color = Color.Gray, modifier = Modifier.padding(16.dp))
        Text("播放设置", modifier = Modifier.padding(start = 16.dp, top = 12.dp), color = Color.White, fontWeight = FontWeight.SemiBold)
        Text("默认倍速：" + "%.2f".format(Locale.ROOT, settings.speed) + "×", color = Color.White, modifier = Modifier.padding(horizontal = 16.dp))
        Slider(
            value = settings.speed,
            onValueChange = { speed -> scope.launch { libraryStore.updatePlaybackSettings(libraryStore.playbackSettings.value.copy(speed = speed)) } },
            valueRange = 0.5f..5f,
            steps = 8,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { scope.launch { libraryStore.updatePlaybackSettings(libraryStore.playbackSettings.value.copy(autoplay = !settings.autoplay)) } }) {
                Text(if (settings.autoplay) "连播：开" else "连播：关")
            }
            Button(onClick = { scope.launch { libraryStore.updatePlaybackSettings(libraryStore.playbackSettings.value.copy(danmakuEnabled = !settings.danmakuEnabled)) } }) {
                Text(if (settings.danmakuEnabled) "弹幕：开" else "弹幕：关")
            }
        }
        Text("数据与工具", modifier = Modifier.padding(start = 16.dp, top = 12.dp), color = Color.White, fontWeight = FontWeight.SemiBold)
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { exportLauncher.launch("beixiaoguo-library-v2.json") }) { Text("导出备份") }
            OutlinedButton(onClick = { importLauncher.launch(arrayOf("application/json", "text/*")) }) { Text("导入备份") }
            OutlinedButton(onClick = onCheckUpdate) { Text("检查更新") }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(onClick = { onHandoffEnabledChange(!handoffEnabled) }) {
                Text(if (handoffEnabled) "局域网接力：已开启" else "开启局域网接力")
            }
            Text(
                "默认关闭；开启后仅应用前台广播/发现设备。仅传剧集编号和进度，不传播放地址或密钥。",
                color = Color.LightGray,
                fontSize = 10.sp,
                modifier = Modifier.weight(1f),
            )
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = {
                scope.launch {
                    message = runCatching { catalog.replaceAnonymousDeviceProfile(); "匿名设备资料已重置" }
                        .getOrElse { "重置失败：" + it.javaClass.simpleName }
                }
            }) { Text("重置匿名设备") }
            OutlinedButton(onClick = {
                scope.launch {
                    diagnosticReport = runCatching { viewModel.buildDiagnosticsReport() }.getOrElse { "诊断生成失败：" + it.javaClass.simpleName }
                    diagnosticVisible = true
                }
            }) { Text("一键诊断") }
            OutlinedButton(onClick = { scope.launch { libraryStore.clearSearchHistory(); message = "搜索历史已清除" } }) { Text("清空历史") }
        }
        if (message.isNotBlank()) Text(message, color = Color(0xFFB8E5C5), modifier = Modifier.padding(12.dp))
        if (diagnosticVisible) {
            Text("诊断报告（按需生成，限制 48 KiB）", color = Color.White, modifier = Modifier.padding(12.dp), fontWeight = FontWeight.SemiBold)
            Text(diagnosticReport, color = Color.LightGray, fontSize = 10.sp, modifier = Modifier.padding(horizontal = 12.dp))
            Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("Beixiaoguo diagnostics", diagnosticReport))
                    message = "诊断报告已复制"
                }) { Text("复制报告") }
                OutlinedButton(onClick = { diagnosticVisible = false }) { Text("收起") }
            }
        }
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
    Column(Modifier.fillMaxSize().background(Color(0xFF111116))) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("返回") }
            Text("剧集详情", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onToggleFavorite) { Text(if (record?.isFavorite == true) "已收藏" else "收藏") }
            TextButton(onClick = onToggleFollowing) { Text(if (record?.isFollowing == true) "已追更" else "追更") }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = secureArtworkUrl(card.coverUrl),
                contentDescription = card.title,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.size(104.dp, 140.dp).clip(RoundedCornerShape(10.dp)),
            )
            Column(Modifier.weight(1f).padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(card.title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(if (card.episodeCount > 0) "共 " + card.episodeCount + " 集" else "短剧", color = Color.Gray, fontSize = 12.sp)
                Text(detail.synopsis.ifBlank { card.description }.take(500), color = Color.LightGray, fontSize = 13.sp, maxLines = 5, overflow = TextOverflow.Ellipsis)
                val lastEpisodeNumber = record?.lastEpisodeId?.takeIf { it.isNotBlank() }?.let { id ->
                    detail.episodes.indexOfFirst { it.id == id }.takeIf { it >= 0 }?.plus(1)
                }
                Text(
                    lastEpisodeNumber?.let { "继续观看：第 ${it} 集" }
                        ?: if (record?.lastEpisodeId?.isNotBlank() == true) "有观看记录" else "尚无观看记录",
                    color = Color(0xFFB8E5C5),
                    fontSize = 12.sp,
                )
            }
        }
        if (seasons.size > 1) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("季 / 系列", color = Color.White, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                OutlinedButton(onClick = { chooseSeason = !chooseSeason }) { Text(if (chooseSeason) "收起" else "切换多季") }
            }
            if (chooseSeason) {
                LazyRow(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    items(seasons, key = { it.seriesId }) { season ->
                        OutlinedButton(onClick = { selectedSeasonId = season.seriesId; onSelectSeason(season) }) {
                            Text(if (season.seriesId == selectedSeasonId) "• " + season.title else season.title, fontSize = 10.sp, maxLines = 1)
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("选集", color = Color.White, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Text("已看 " + (record?.watchedEpisodeIndices?.size ?: 0) + " 集", color = Color.Gray, fontSize = 12.sp)
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            gridItemsIndexed(detail.episodes) { index, episode ->
                val watched = index in (record?.watchedEpisodeIndices ?: emptySet())
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        Modifier.fillMaxWidth().clickable(enabled = episode.playable) { onPlayEpisode(index) }.padding(4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(if (watched) "✓ " + (index + 1) else (index + 1).toString(), color = if (watched) Color(0xFF4F9E6E) else Color.White, fontWeight = FontWeight.Bold)
                        Text(episode.title, color = Color.LightGray, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    TextButton(onClick = { onMarkWatched(index, !watched) }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (watched) "取消已看" else "标已看", fontSize = 9.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun FullscreenPlayerScreenV2(
    session: MobileEpisodeSessionV2,
    viewModel: FeedViewModel,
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
    var sleepMinutes by rememberSaveable { mutableIntStateOf(0) }
    var orientationLocked by rememberSaveable { mutableStateOf(false) }
    var temporarilyFast by remember { mutableStateOf(false) }
    var brightness by remember { mutableStateOf(0.5f) }
    var gestureLabel by remember { mutableStateOf("") }
    val activity = context as? Activity
    androidx.compose.runtime.DisposableEffect(activity) {
        val window = activity?.window
        val decor = window?.decorView
        val oldSystemUi = decor?.systemUiVisibility ?: 0
        decor?.systemUiVisibility = oldSystemUi or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        window?.decorView?.keepScreenOn = true
        onDispose {
            decor?.systemUiVisibility = oldSystemUi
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
                    var adjustBrightness = false
                    detectDragGestures(
                        onDragStart = { offset ->
                            adjustBrightness = offset.x < size.width / 2f
                            if (!adjustBrightness) viewModel.setScrubbingSeekMode(true)
                            gestureLabel = if (adjustBrightness) "亮度" else "进度"
                        },
                        onDragEnd = {
                            if (!adjustBrightness) viewModel.setScrubbingSeekMode(false)
                            gestureLabel = ""
                        },
                        onDragCancel = {
                            if (!adjustBrightness) viewModel.setScrubbingSeekMode(false)
                            gestureLabel = ""
                        },
                    ) { change, dragAmount ->
                        if (adjustBrightness) {
                            brightness = (brightness - dragAmount.y / size.height.coerceAtLeast(1)).coerceIn(0.05f, 1f)
                            activity?.window?.let { window ->
                                val attrs = window.attributes
                                attrs.screenBrightness = brightness
                                window.attributes = attrs
                            }
                            gestureLabel = "亮度 " + (brightness * 100f).toInt() + "%"
                        } else {
                            val duration = viewModel.position.value.durationMs.takeIf { it > 0L } ?: session.media.durationMs
                            if (duration > 0L) {
                                viewModel.seekFullscreenBy((dragAmount.x / size.width.coerceAtLeast(1) * duration).toLong())
                                gestureLabel = "进度 " + formatTimeV2(viewModel.currentPlaybackPositionMs())
                            }
                        }
                        change.consume()
                    }
                }
                .pointerInput(session.media.streamId) {
                detectTapGestures(
                    onTap = { controlsVisible = !controlsVisible },
                    onLongPress = {
                        temporarilyFast = true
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
                    TextButton(onClick = {
                        orientationLocked = !orientationLocked
                        activity?.requestedOrientation = if (orientationLocked) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    }) { Text(if (orientationLocked) "已锁横屏" else "横屏锁定") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Button(onClick = { viewModel.seekFullscreenBy(-15_000L) }) { Text("⏪15s") }
                    Button(onClick = viewModel::toggleFullscreenPlayback) { Text(if (playerState.isPlaying) "暂停" else "播放") }
                    Button(onClick = { viewModel.seekFullscreenBy(15_000L) }) { Text("15s⏩") }
                    Button(onClick = onCycleQuality) { Text("画质") }
                    Button(onClick = { episodesVisible = true }) { Text("选集") }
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
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.weight(1f))
                    OutlinedButton(onClick = { viewModel.setFullscreenSpeed(nextSpeed(playbackSettings.speed)) }) { Text("%.2f".format(Locale.ROOT, playbackSettings.speed) + "×") }
                    OutlinedButton(onClick = onToggleAutoplay) { Text(if (playbackSettings.autoplay) "连播开" else "连播关") }
                    OutlinedButton(onClick = onToggleDanmaku) { Text(if (danmakuEnabled) "弹幕开" else "弹幕关") }
                    OutlinedButton(onClick = { sleepMinutes = when (sleepMinutes) { 0 -> 15; 15 -> 30; 30 -> 60; else -> 0 } }) {
                        Text(if (sleepMinutes == 0) "定时" else "${sleepMinutes}分")
                    }
                    OutlinedButton(onClick = {
                        scope.launch {
                            diagnostics = runCatching { onBuildDiagnostics() }.getOrElse { "诊断失败：" + it.javaClass.simpleName }
                            diagnosticsVisible = true
                        }
                    }) { Text("Stats") }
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
        if (episodesVisible) {
            Column(Modifier.align(Alignment.Center).fillMaxWidth(0.9f).fillMaxSize(0.78f).background(Color(0xFF17171D), RoundedCornerShape(12.dp)).padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("选集", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { episodesVisible = false }) { Text("关闭") }
                }
                LazyColumn {
                    itemsIndexed(session.detail.episodes) { index, episode ->
                        Row(
                            Modifier.fillMaxWidth().clickable(enabled = episode.playable) { episodesVisible = false; onPlayEpisode(index) }.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("${index + 1}. " + episode.title, modifier = Modifier.weight(1f), color = if (index == session.episodeIndex) Color(0xFFB8E5C5) else Color.White)
                            if (index == session.episodeIndex) Text("播放中", color = Color(0xFFB8E5C5), fontSize = 11.sp)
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
    modifier: Modifier = Modifier,
) {
    val position by positionFlow.collectAsState()
    val duration = position.durationMs.takeIf { it > 0L } ?: fallbackDurationMs
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (duration > 0L) {
            Slider(
                value = (position.positionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f),
                onValueChange = { fraction ->
                    onScrubbing(true)
                    onSeek((duration.toDouble() * fraction.toDouble()).roundToLong())
                },
                onValueChangeFinished = { onScrubbing(false) },
            )
        }
        Text(
            formatTimeV2(position.positionMs) + " / " + formatTimeV2(duration),
            color = Color.White,
            fontSize = 11.sp,
        )
    }
}
