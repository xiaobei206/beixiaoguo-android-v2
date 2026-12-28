@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.beixiaoguo.mobile.v2.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beixiaoguo.domain.v2.CatalogPageV2
import com.beixiaoguo.domain.v2.CatalogPayloadParserV2
import com.beixiaoguo.domain.v2.CoreCatalogV2
import com.beixiaoguo.domain.v2.HotBoardV2
import com.beixiaoguo.domain.v2.LibraryPlaybackSettingsV2
import com.beixiaoguo.domain.v2.LibraryRecord
import com.beixiaoguo.domain.v2.LibraryStoreV2
import com.beixiaoguo.domain.v2.RankContentGroupV2
import com.beixiaoguo.domain.v2.RankedWorkV2
import com.beixiaoguo.domain.v2.SeriesSeasonV2
import com.beixiaoguo.domain.v2.WorkCardV2
import com.beixiaoguo.domain.v2.WorkDetailV2
import com.beixiaoguo.domain.v2.withPlaybackProgress
import com.beixiaoguo.mobile.v2.FeedViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun RankingScreenV2(
    catalog: CoreCatalogV2,
    libraryStore: LibraryStoreV2,
    viewModel: FeedViewModel,
    onOpenSeries: (WorkCardV2) -> Unit,
) {
    val records by libraryStore.records.collectAsState()
    val favoriteKeys = remember(records) { records.values.filter { it.isFavorite }.map { it.workId }.toSet() }
    val scope = rememberCoroutineScope()
    var content by rememberSaveable { mutableStateOf("all") }
    var board by rememberSaveable { mutableStateOf("") }
    var groups by remember { mutableStateOf(listOf(RankContentGroupV2("all", "全部"))) }
    var page by remember { mutableStateOf(CatalogPageV2(emptyList())) }
    var cursor by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val gridState = rememberLazyGridState()

    LaunchedEffect(content, board) {
        loading = true
        error = ""
        cursor = ""
        try {
            val raw = catalog.shortRankRawJson(content, board)
            val parsedGroups = parseRankContentGroupsV2(raw)
            if (parsedGroups.isNotEmpty()) groups = parsedGroups
            page = CatalogPayloadParserV2.parseCatalogPage(raw)
            cursor = page.cursor
        } catch (failure: Exception) {
            page = CatalogPageV2(emptyList())
            error = "排行榜加载失败（${failure.javaClass.simpleName}）"
        } finally {
            loading = false
        }
    }
    LaunchedEffect(gridState, content, board) {
        snapshotFlow {
            val info = gridState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            Triple(last, info.totalItemsCount, page.items.size)
        }.collect { (last, total, _) ->
            if (!loading && !loadingMore && page.hasMore && cursor.isNotBlank() && page.items.isNotEmpty() &&
                last >= (total - 5).coerceAtLeast(0)) {
                val requested = cursor
                loadingMore = true
                runCatching { catalog.shortRankPage(content, board, requested) }
                    .onSuccess { next ->
                        page = CatalogPageV2((page.items + next.items).distinctBy { it.hardKey }, next.cursor, next.hasMore)
                        cursor = next.cursor
                    }
                    .onFailure { error = "继续加载失败（" + it.javaClass.simpleName + "）"; cursor = "" }
                loadingMore = false
            }
        }
    }
    val activeGroup = groups.firstOrNull { it.id == content } ?: groups.firstOrNull()
    val selectedBoardIndex = activeGroup?.boards?.indexOfFirst { it.id == board }?.coerceAtLeast(0) ?: 0

    PageScaffold(title = "排行榜") {
        PosterGrid(state = gridState) {
            fullLine("rank-content-tabs") {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    groups.forEachIndexed { index, group ->
                        SegmentedButton(
                            selected = content == group.id,
                            onClick = { content = group.id; board = ""; scope.launch { gridState.scrollToItem(0) } },
                            shape = SegmentedButtonDefaults.itemShape(index, groups.size),
                        ) { Text(group.label, maxLines = 1) }
                    }
                }
            }
            if (!activeGroup?.boards.isNullOrEmpty()) fullLine("rank-sub-tabs") {
                FilterChipRow(selectedIndex = selectedBoardIndex, horizontalPadding = 0.dp) {
                    item(key = "default-board") {
                        FilterChipPill("默认榜", board.isBlank()) { board = "" }
                    }
                    activeGroup!!.boards.forEach { option ->
                        item(key = option.id) { FilterChipPill(option.label, board == option.id) { board = option.id } }
                    }
                }
            }
            if (loading && page.items.isEmpty()) fullLine("rank-loading") { Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) { androidx.compose.material3.CircularProgressIndicator() } }
            if (error.isNotBlank() && page.items.isEmpty()) fullLine("rank-error") { ErrorView(error) { scope.launch { loading = true; runCatching { catalog.shortRankRawJson(content, board) }.onSuccess { page = CatalogPayloadParserV2.parseCatalogPage(it); cursor = page.cursor; error = "" }.onFailure { error = it.javaClass.simpleName }; loading = false } } }
            if (!loading && error.isBlank() && page.items.isEmpty()) fullLine("rank-empty") { EmptyView(Icons.Outlined.StarOutline, "暂无榜单内容", "更换分类或榜单试试") }
            itemsIndexed(page.items, key = { _, item -> item.hardKey }) { index, card ->
                DramaGridCard(
                    card = card,
                    subtitle = listOf(card.note, card.heat.takeIf { it.isNotBlank() }, card.episodeCount.takeIf { it > 0 }?.let { "全${it}集" }).filterNotNull().filter { it.isNotBlank() }.joinToString(" · "),
                    rank = index + 1,
                    isFavorite = card.hardKey in favoriteKeys,
                    onClick = { onOpenSeries(card) },
                    onToggleFavorite = { viewModel.toggleFavorite(card) },
                )
            }
            if (loadingMore) fullLine("rank-loading-more") { LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) }
        }
    }
}

@Composable
fun NewReleasesScreenV2(
    catalog: CoreCatalogV2,
    libraryStore: LibraryStoreV2,
    viewModel: FeedViewModel,
    onOpenSeries: (WorkCardV2) -> Unit,
) {
    val records by libraryStore.records.collectAsState()
    val favoriteKeys = remember(records) { records.values.filter { it.isFavorite }.map { it.workId }.toSet() }
    val scope = rememberCoroutineScope()
    var date by rememberSaveable { mutableStateOf(SimpleDateFormat("yyyyMMdd", Locale.ROOT).format(Date())) }
    var availableDates by remember { mutableStateOf(emptyList<String>()) }
    var page by remember { mutableStateOf(CatalogPageV2(emptyList())) }
    var cursor by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val gridState = rememberLazyGridState()

    LaunchedEffect(date) {
        loading = true; error = ""; cursor = ""
        try {
            page = catalog.newReleasePage(date)
            cursor = page.cursor
            if (page.dates.isNotEmpty()) availableDates = page.dates
        } catch (failure: Exception) {
            page = CatalogPageV2(emptyList()); error = "新剧日历加载失败（" + failure.javaClass.simpleName + "）"
        } finally { loading = false }
    }
    LaunchedEffect(gridState, date) {
        snapshotFlow {
            val info = gridState.layoutInfo
            Triple(info.visibleItemsInfo.lastOrNull()?.index ?: -1, info.totalItemsCount, page.items.size)
        }.collect { (last, total, _) ->
            if (!loading && !loadingMore && page.hasMore && cursor.isNotBlank() && page.items.isNotEmpty() &&
                last >= (total - 5).coerceAtLeast(0)) {
                val requested = cursor; loadingMore = true
                runCatching { catalog.newReleasePage(date, requested) }
                    .onSuccess { next ->
                        page = CatalogPageV2((page.items + next.items).distinctBy { it.hardKey }, next.cursor, next.hasMore, next.dates.ifEmpty { page.dates })
                        cursor = next.cursor
                        if (next.dates.isNotEmpty()) availableDates = next.dates
                    }
                    .onFailure { error = "继续加载失败（" + it.javaClass.simpleName + "）"; cursor = "" }
                loadingMore = false
            }
        }
    }
    val dateOptions = (availableDates.ifEmpty { listOf(shiftDateV2(date, -1), date, shiftDateV2(date, 1)) }).distinct()
    PageScaffold(title = "新剧") {
        PosterGrid(state = gridState) {
            fullLine("release-date-tabs") {
                FilterChipRow(selectedIndex = dateOptions.indexOf(date).coerceAtLeast(0), horizontalPadding = 0.dp) {
                    items(dateOptions, key = { it }) { option ->
                        FilterChipPill(formatReleaseDayLabel(option), date == option) { date = option }
                    }
                }
            }
            if (loading && page.items.isEmpty()) fullLine("release-loading") { Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) { androidx.compose.material3.CircularProgressIndicator() } }
            if (error.isNotBlank() && page.items.isEmpty()) fullLine("release-error") { ErrorView(error) { date = date; scope.launch { loading = true; runCatching { catalog.newReleasePage(date) }.onSuccess { page = it; cursor = it.cursor; error = "" }.onFailure { error = it.javaClass.simpleName }; loading = false } } }
            if (!loading && error.isBlank() && page.items.isEmpty()) fullLine("release-empty") { EmptyView(Icons.Outlined.StarOutline, "今天暂时没有新剧", "稍后再来看看") }
            items(page.items, key = { it.hardKey }) { card ->
                DramaGridCard(
                    card = card,
                    subtitle = listOf(
                        card.note.takeIf { it.isNotBlank() },
                        card.publishAt.takeIf { it.isNotBlank() },
                        card.heat.takeIf { it.isNotBlank() },
                        when (card.online.lowercase(Locale.ROOT)) { "1", "true", "online", "已上线" -> "已上线"; "0", "false", "offline", "待上线" -> "待上线"; else -> null },
                    ).filterNotNull().joinToString(" · "),
                    isFavorite = card.hardKey in favoriteKeys,
                    onClick = { onOpenSeries(card) },
                    onToggleFavorite = { viewModel.toggleFavorite(card) },
                )
            }
            if (loadingMore) fullLine("release-loading-more") { LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) }
        }
    }
}

@Composable
fun SearchScreenV2(
    catalog: CoreCatalogV2,
    libraryStore: LibraryStoreV2,
    history: List<String>,
    viewModel: FeedViewModel,
    onOpenSeries: (WorkCardV2) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val records by libraryStore.records.collectAsState()
    val favoriteKeys = remember(records) { records.values.filter { it.isFavorite }.map { it.workId }.toSet() }
    var query by rememberSaveable { mutableStateOf("") }
    var submittedQuery by rememberSaveable { mutableStateOf("") }
    var suggestions by remember { mutableStateOf(emptyList<String>()) }
    var hotBoards by remember { mutableStateOf(emptyList<HotBoardV2>()) }
    var fallbackHotTerms by remember { mutableStateOf(emptyList<String>()) }
    var selectedHotBoard by rememberSaveable { mutableIntStateOf(0) }
    var results by remember { mutableStateOf(CatalogPageV2(emptyList())) }
    var cursor by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var searchRequestId by remember { mutableIntStateOf(0) }
    val gridState = rememberLazyGridState()

    LaunchedEffect(Unit) {
        val hotRaw = runCatching { catalog.hotSearchJson() }.getOrDefault("")
        hotBoards = CatalogPayloadParserV2.parseHotBoards(hotRaw)
        fallbackHotTerms = parseHotSearchTermsV2(hotRaw)
        suggestions = runCatching { parseSuggestionTermsV2(catalog.searchSuggestionsJson("")) }.getOrDefault(emptyList())
    }
    LaunchedEffect(query) {
        if (query.isBlank()) {
            suggestions = emptyList()
        } else {
            delay(250L)
            suggestions = runCatching { parseSuggestionTermsV2(catalog.searchSuggestionsJson(query)) }.getOrDefault(emptyList())
        }
    }
    fun submitSearch(term: String = query) {
        val normalized = term.trim()
        if (normalized.isBlank()) return
        query = normalized
        submittedQuery = normalized
        val requestId = ++searchRequestId
        loading = true
        loadingMore = false
        error = ""
        results = CatalogPageV2(emptyList())
        cursor = ""
        scope.launch {
            try {
                libraryStore.addSearchHistory(normalized)
                val first = catalog.searchPage(normalized)
                if (requestId != searchRequestId) return@launch
                results = first
                cursor = first.cursor
                gridState.scrollToItem(0)
            } catch (failure: Exception) {
                if (requestId == searchRequestId) error = "搜索失败（" + failure.javaClass.simpleName + "）"
            } finally {
                if (requestId == searchRequestId) loading = false
            }
        }
    }
    LaunchedEffect(gridState, submittedQuery) {
        snapshotFlow {
            val info = gridState.layoutInfo
            Triple(info.visibleItemsInfo.lastOrNull()?.index ?: -1, info.totalItemsCount, results.items.size)
        }.collect { (last, total, _) ->
            if (!loading && !loadingMore && submittedQuery.isNotBlank() && results.hasMore && cursor.isNotBlank() &&
                results.items.isNotEmpty() && last >= (total - 5).coerceAtLeast(0)) {
                val requested = cursor; loadingMore = true
                runCatching { catalog.searchPage(submittedQuery, requested) }
                    .onSuccess { next ->
                        results = CatalogPageV2((results.items + next.items).distinctBy { it.hardKey }, next.cursor, next.hasMore)
                        cursor = next.cursor
                    }
                    .onFailure { error = "继续搜索失败（" + it.javaClass.simpleName + "）"; cursor = "" }
                loadingMore = false
            }
        }
    }
    val hotBoard = hotBoards.getOrNull(selectedHotBoard.coerceIn(0, (hotBoards.size - 1).coerceAtLeast(0)))
    PageScaffold(
        title = "",
        titleContent = {
            CapsuleSearchField(
                value = query,
                onValueChange = { next ->
                    query = next.take(128)
                    if (next.isEmpty()) {
                        searchRequestId++
                        submittedQuery = ""
                        results = CatalogPageV2(emptyList())
                        cursor = ""
                        error = ""
                        loading = false
                        loadingMore = false
                    }
                },
                onSubmit = { submitSearch() },
                modifier = Modifier.fillMaxWidth(),
            )
        },
    ) {
        PosterGrid(state = gridState) {
            if (query.isNotBlank() && suggestions.isNotEmpty() && submittedQuery != query) fullLine("search-suggestions") {
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                    suggestions.take(7).forEach { term ->
                        TextButton(onClick = { submitSearch(term) }, modifier = Modifier.fillMaxWidth()) {
                            Text(term, modifier = Modifier.fillMaxWidth(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            if (loading && results.items.isEmpty()) fullLine("search-loading") { Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { androidx.compose.material3.CircularProgressIndicator() } }
            if (error.isNotBlank()) fullLine("search-error") { ErrorView(error) { submitSearch(submittedQuery) } }
            if (submittedQuery.isNotBlank()) {
                items(results.items, key = { it.hardKey }) { card ->
                    DramaGridCard(
                        card = card,
                        subtitle = listOf(card.note, card.heat).filter { it.isNotBlank() }.joinToString(" · "),
                        isFavorite = card.hardKey in favoriteKeys,
                        onClick = { onOpenSeries(card) },
                        onToggleFavorite = { viewModel.toggleFavorite(card) },
                    )
                }
                if (loadingMore) fullLine("search-loading-more") { LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) }
                if (!loading && error.isBlank() && results.items.isEmpty()) fullLine("search-empty") { EmptyView(Icons.Outlined.StarOutline, "没有找到相关短剧", "换个关键词试试") }
            } else {
                if (history.isNotEmpty()) fullLine("search-history") {
                    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("搜索历史", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick = { scope.launch { libraryStore.clearSearchHistory() } }) { Text("清空") }
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(history.take(16), key = { it }) { term -> FilterChipPill(term, false) { submitSearch(term) } }
                        }
                    }
                }
                if (hotBoards.size > 1) fullLine("hot-board-tabs") {
                    FilterChipRow(selectedIndex = selectedHotBoard, horizontalPadding = 0.dp) {
                        itemsIndexed(hotBoards, key = { _, board -> board.name }) { index, board ->
                            FilterChipPill(board.name, selectedHotBoard == index) { selectedHotBoard = index }
                        }
                    }
                }
                if (hotBoard != null) {
                    fullLine("hot-board-title") {
                        Text(hotBoard.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
                    }
                    items(hotBoard.items, key = { it.card.hardKey }) { ranked ->
                        DramaGridCard(
                            card = ranked.card,
                            subtitle = listOf(ranked.score.takeIf { it.isNotBlank() }, ranked.card.note.takeIf { it.isNotBlank() }).filterNotNull().joinToString(" · "),
                            rank = ranked.rank,
                            isFavorite = ranked.card.hardKey in favoriteKeys,
                            onClick = { onOpenSeries(ranked.card) },
                            onToggleFavorite = { viewModel.toggleFavorite(ranked.card) },
                        )
                    }
                } else if (hotBoards.isEmpty()) {
                    fullLine("hot-board-fallback") {
                        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                            Text("热门搜索", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(fallbackHotTerms, key = { it }) { term ->
                                    FilterChipPill(term, false) { submitSearch(term) }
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
fun MineScreenV2(
    records: Map<String, LibraryRecord>,
    libraryStore: LibraryStoreV2,
    settings: LibraryPlaybackSettingsV2,
    ignoredKeys: Set<String>,
    viewModel: FeedViewModel,
    catalog: CoreCatalogV2,
    onOpenSeries: (WorkCardV2) -> Unit,
    onPlayDirect: (WorkCardV2) -> Unit,
    onCheckUpdate: () -> Unit,
    handoffEnabled: Boolean,
    onHandoffEnabledChange: (Boolean) -> Unit,
    diagnosticsEnabled: Boolean,
    onDiagnosticsEnabledChange: (Boolean) -> Unit,
    onOpenDiagnosticsCenter: () -> Unit,
    onOpenDiagnosticsInbox: () -> Unit,
    onResetAnonymousDevice: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var menuExpanded by remember { mutableStateOf(false) }
    var settingsDialog by remember { mutableStateOf(false) }
    var backupDialog by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var section by rememberSaveable { mutableStateOf("全部") }
    var aboutLicenseVisible by remember { mutableStateOf(false) }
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
    val following = records.values.filter { it.isFollowing }.sortedByDescending { it.updatedAtMs }.take(100)
    val favorites = records.values.filter { it.isFavorite }.sortedByDescending { it.updatedAtMs }.take(100)
    val ignored = ignoredKeys.mapNotNull { records[it] }.sortedByDescending { it.updatedAtMs }.take(100)

    PageScaffold(
        title = "我的",
        actions = {
            Box {
                IconButton(onClick = { menuExpanded = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "更多") }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(text = { Text("播放引擎设置") }, onClick = { menuExpanded = false; settingsDialog = true })
                    DropdownMenuItem(text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("局域网接力", modifier = Modifier.weight(1f))
                            Switch(checked = handoffEnabled, onCheckedChange = onHandoffEnabledChange)
                        }
                    }, onClick = { onHandoffEnabledChange(!handoffEnabled) })
                    DropdownMenuItem(text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("接收诊断", modifier = Modifier.weight(1f))
                            Switch(checked = diagnosticsEnabled, onCheckedChange = onDiagnosticsEnabledChange)
                        }
                    }, onClick = { onDiagnosticsEnabledChange(!diagnosticsEnabled) })
                    DropdownMenuItem(text = { Text("诊断与日志中心") }, onClick = { menuExpanded = false; onOpenDiagnosticsCenter() })
                    DropdownMenuItem(text = { Text("诊断收件箱") }, onClick = { menuExpanded = false; onOpenDiagnosticsInbox() })
                    DropdownMenuItem(text = { Text("数据备份与恢复") }, onClick = { menuExpanded = false; backupDialog = true })
                    DropdownMenuItem(text = { Text("检查更新") }, onClick = { menuExpanded = false; onCheckUpdate() })
                    DropdownMenuItem(text = { Text("关于贝小果") }, onClick = { menuExpanded = false; onOpenAbout() })
                    DropdownMenuItem(text = { Text("更换匿名设备") }, onClick = { menuExpanded = false; onResetAnonymousDevice() })
                }
            }
        },
    ) {
        PosterGrid {
            if (recent.isNotEmpty()) {
                fullLine("history-heading") {
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("最近观看", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.weight(1f))
                        Text("长按继续播放或移除", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                fullLine("history-row") {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(recent.take(12), key = { it.workId }) { record ->
                            HistoryWatchCardV2(
                                card = cardFromRecordV2(record),
                                episodeLabel = if (record.lastEpisodeNumber > 0) "第 ${record.lastEpisodeNumber} 集" else "继续观看",
                                onClick = { onOpenSeries(cardFromRecordV2(record)) },
                                onContinue = { onPlayDirect(cardFromRecordV2(record)) },
                                onRemove = { scope.launch { libraryStore.clearHistoryEntry(record.workId); message = "已从最近观看移除" } },
                                progress = if (record.episodeCount > 0) (record.lastEpisodeNumber.toFloat() / record.episodeCount).coerceIn(0f, 1f) else 0f,
                            )
                        }
                    }
                }
            }
            if (following.isNotEmpty()) {
                fullLine("following-heading") {
                    Text("追更预约", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp))
                }
                items(following, key = { "following:${it.workId}" }) { record ->
                    val card = cardFromRecordV2(record)
                    DramaGridCard(
                        card = card,
                        subtitle = "追更中" + if (record.episodeCount > 0) " · 全${record.episodeCount}集" else "",
                        isFavorite = record.isFavorite,
                        onClick = { onOpenSeries(card) },
                        onToggleFavorite = { scope.launch { libraryStore.upsert(record.copy(isFavorite = !record.isFavorite)) } },
                    )
                }
            }
            if (favorites.isNotEmpty()) {
                fullLine("favorites-heading") {
                    Text("我的收藏", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp))
                }
                items(favorites, key = { "favorite:${it.workId}" }) { record ->
                    val card = cardFromRecordV2(record)
                    DramaGridCard(
                        card = card,
                        subtitle = if (record.episodeCount > 0) "全${record.episodeCount}集" else "",
                        isFavorite = true,
                        onClick = { onOpenSeries(card) },
                        onToggleFavorite = { scope.launch { libraryStore.upsert(record.copy(isFavorite = false)) } },
                    )
                }
            }
            if (ignored.isNotEmpty()) {
                fullLine("ignored-heading") {
                    Text("不感兴趣", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp))
                }
                items(ignored, key = { "ignored:${it.workId}" }) { record ->
                    val card = cardFromRecordV2(record)
                    DramaGridCard(
                        card = card,
                        subtitle = "不感兴趣",
                        isFavorite = record.isFavorite,
                        onClick = { onOpenSeries(card) },
                        onToggleFavorite = { scope.launch { libraryStore.upsert(record.copy(isFavorite = !record.isFavorite)) } },
                    )
                }
            }
            if (following.isEmpty() && favorites.isEmpty() && ignored.isEmpty()) {
                fullLine("library-empty") { EmptyView(Icons.Outlined.StarOutline, "片单还是空的", "浏览短剧后可以收藏或追更") }
            }
            if (message.isNotBlank()) fullLine("mine-message") {
                Text(message, color = MaterialTheme.colorScheme.primary, modifier = Modifier.fillMaxWidth().padding(16.dp))
            }
        }
    }
    if (settingsDialog) PlayerTheme {
        AlertDialog(
            onDismissRequest = { settingsDialog = false },
            containerColor = Color(0xFF101010),
            title = { Text("PLAYBACK LAB", color = Color(0xFFE1BF72), fontWeight = FontWeight.Bold) },
            text = {
                Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("CORE V2 · DUAL PLAYER POOL", color = Color(0xFFE1BF72), fontSize = 10.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("默认倍速", modifier = Modifier.weight(1f))
                        Text("${"%.2f".format(Locale.ROOT, settings.speed)}×", color = Color(0xFFE1BF72))
                    }
                    Slider(value = settings.speed, onValueChange = { speed ->
                        scope.launch { libraryStore.updatePlaybackSettings(libraryStore.playbackSettings.value.copy(speed = speed)) }
                    }, valueRange = 0.5f..5f, steps = 8)
                    SettingSwitchRow("自动连播", "播放到结尾后衔接下一集", settings.autoplay) { enabled ->
                        scope.launch { libraryStore.updatePlaybackSettings(libraryStore.playbackSettings.value.copy(autoplay = enabled)) }
                    }
                    SettingSwitchRow("自动连播时隐藏控制栏", "下一集开始时减少界面打扰", settings.suppressControlsOnAutoNext) { enabled ->
                        scope.launch { libraryStore.updatePlaybackSettings(libraryStore.playbackSettings.value.copy(suppressControlsOnAutoNext = enabled)) }
                    }
                    SettingSwitchRow("弹幕", "显示当前 Core V2 弹幕流", settings.danmakuEnabled) { enabled ->
                        scope.launch { libraryStore.updatePlaybackSettings(libraryStore.playbackSettings.value.copy(danmakuEnabled = enabled)) }
                    }
                    Text("清晰度偏好：${settings.preferredVariantLabel.ifBlank { "自动" }}", color = Color(0xFFE1BF72))
                    Text("双核预热和媒体代理状态由 Core V2 / DualPlayerPool 提供；不创建 Kotlin 字节缓存。", fontSize = 11.sp, color = Color.LightGray)
                }
            },
            confirmButton = { TextButton(onClick = { settingsDialog = false }) { Text("完成") } },
        )
    }
    if (backupDialog) AlertDialog(
        onDismissRequest = { backupDialog = false },
        title = { Text("数据备份与恢复") },
        text = { Text("备份仅包含本地收藏、追更、观看进度和播放偏好，不包含播放 URL、密钥或媒体缓存。") },
        confirmButton = { TextButton(onClick = { backupDialog = false; exportLauncher.launch("beixiaoguo-library-v2.json") }) { Text("导出备份") } },
        dismissButton = { TextButton(onClick = { backupDialog = false; importLauncher.launch(arrayOf("application/json", "text/*")) }) { Text("导入备份") } },
    )
}

@Composable
private fun SettingSwitchRow(label: String, description: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, color = Color(0xFFF0EDE4))
            Text(description, color = Color(0xFF9A958A), fontSize = 11.sp)
        }
        Switch(checked = value, onCheckedChange = onChange)
    }
}

@Composable
internal fun HistoryWatchCardV2(
    card: WorkCardV2,
    episodeLabel: String,
    progress: Float,
    onClick: () -> Unit,
    onContinue: () -> Unit,
    onRemove: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    var menu by remember { mutableStateOf(false) }
    Box {
        Column(Modifier.width(96.dp).clip(MaterialTheme.shapes.medium).combinedClickable(
            onClick = onClick,
            onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); menu = true },
        )) {
            PosterFrame(card.coverUrl) {
                if (progress > 0f) Box(
                    Modifier.align(Alignment.BottomStart).padding(horizontal = 8.dp, vertical = 7.dp)
                        .fillMaxWidth(progress.coerceIn(0.06f, 1f)).height(3.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(card.title, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(episodeLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("继续播放") }, leadingIcon = { Icon(Icons.Filled.PlayArrow, null) }, onClick = { menu = false; onContinue() })
            DropdownMenuItem(text = { Text("从最近观看中移除", color = MaterialTheme.colorScheme.error) }, leadingIcon = { Icon(Icons.Outlined.RemoveCircleOutline, null, tint = MaterialTheme.colorScheme.error) }, onClick = { menu = false; onRemove() })
        }
    }
}

private fun cardFromRecordV2(record: LibraryRecord): WorkCardV2 {
    val separator = record.workId.indexOf(':')
    return if (separator > 0) WorkCardV2(
        id = record.workId.substring(separator + 1), title = record.title, coverUrl = record.coverUrl,
        episodeCount = record.episodeCount, sourceId = record.workId.substring(0, separator),
    ) else WorkCardV2(id = record.workId, title = record.title, coverUrl = record.coverUrl, episodeCount = record.episodeCount)
}

private fun parseRankContentGroupsV2(raw: String): List<RankContentGroupV2> {
    val root = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyList()
    val containers = mutableListOf<JSONObject>()
    fun visit(value: JSONObject, depth: Int) {
        if (depth > 5 || containers.size > 128 || containers.any { it === value }) return
        containers += value
        for (key in listOf("data", "result", "payload", "response", "content", "rank", "ranking")) {
            value.optJSONObject(key)?.let { visit(it, depth + 1) }
            value.optJSONArray(key)?.let { array -> for (i in 0 until minOf(array.length(), 32)) array.optJSONObject(i)?.let { visit(it, depth + 1) } }
        }
    }
    visit(root, 0)
    val arrayKeys = listOf("contents", "content_list", "contentList", "content_tabs", "contentTabs", "content_groups", "contentGroups", "rank_contents", "rankContents", "groups", "categories", "items")
    val output = LinkedHashMap<String, RankContentGroupV2>()
    for (container in containers) for (key in arrayKeys) {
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
            val boardArray = listOf("boards", "board_list", "boardList", "rank_boards", "rankBoards", "children", "items", "list").firstNotNullOfOrNull { row.optJSONArray(it) }
            val boards = buildList {
                if (boardArray != null) for (j in 0 until minOf(boardArray.length(), 64)) {
                    val boardRow = boardArray.optJSONObject(j)
                    if (boardRow == null) {
                        val boardId = boardArray.optString(j).trim()
                        if (boardId.isNotBlank()) add(com.beixiaoguo.domain.v2.RankBoardOptionV2(boardId, boardId))
                    } else {
                        val boardId = listOf("board", "board_id", "boardId", "id", "key", "value", "type").firstNotNullOfOrNull { name -> boardRow.opt(name)?.toString()?.trim()?.takeIf { it.isNotBlank() && it != "null" } }.orEmpty()
                        val boardLabel = listOf("title", "name", "label", "text").firstNotNullOfOrNull { name -> boardRow.opt(name)?.toString()?.trim()?.takeIf { it.isNotBlank() && it != "null" } }.orEmpty().ifBlank { boardId }
                        if (boardId.isNotBlank() && boardLabel.isNotBlank()) add(com.beixiaoguo.domain.v2.RankBoardOptionV2(boardId, boardLabel))
                    }
                }
            }.distinctBy { it.id }
            output.putIfAbsent(id, RankContentGroupV2(id, label, boards = boards))
        }
    }
    return output.values.toList()
}

private fun parseHotSearchTermsV2(raw: String): List<String> {
    val root = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyList()
    val values = linkedSetOf<String>()
    val guesses = root.optJSONArray("guesses") ?: JSONArray()
    for (i in 0 until guesses.length()) guesses.optJSONObject(i)?.optString("title")?.trim()?.takeIf { it.isNotBlank() }?.let(values::add)
    return values.take(16)
}
private fun parseSuggestionTermsV2(raw: String): List<String> {
    val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
    return buildList { for (i in 0 until minOf(array.length(), 30)) {
        val item = array.optJSONObject(i) ?: continue
        val term = item.optString("text").ifBlank { item.optString("keyword") }.trim()
        if (term.isNotBlank() && term !in this) add(term.take(80))
    } }
}
private fun shiftDateV2(raw: String, amount: Int): String {
    val calendar = Calendar.getInstance()
    calendar.time = SimpleDateFormat("yyyyMMdd", Locale.ROOT).parse(raw) ?: Date()
    calendar.add(Calendar.DAY_OF_MONTH, amount)
    return SimpleDateFormat("yyyyMMdd", Locale.ROOT).format(calendar.time)
}
