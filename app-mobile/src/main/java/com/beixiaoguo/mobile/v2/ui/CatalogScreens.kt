@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.beixiaoguo.mobile.v2.ui

import com.beixiaoguo.mobile.v2.safeCatalogFailureSummary as safeCatalogFailureSummaryCore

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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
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
import com.beixiaoguo.domain.v2.SearchSuggestionV2
import com.beixiaoguo.domain.v2.WorkCardV2
import com.beixiaoguo.domain.v2.withAlbumSuggestionFallback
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
    var loadMoreFailed by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var reloadKey by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var pageGeneration by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val gridState = rememberLazyGridState()

    suspend fun loadNextPage() {
        if (loading || loadingMore || !page.hasMore || cursor.isBlank() || page.items.isEmpty()) return
        val generation = pageGeneration
        val requested = cursor
        loadingMore = true
        try {
            val next = catalog.shortRankPage(content, board, requested)
            if (generation != pageGeneration) return
            val merged = (page.items + next.items).distinctBy { it.hardKey }
            val nextCursor = next.cursor.takeIf { it.isNotBlank() && it != requested }.orEmpty()
            page = CatalogPageV2(merged, nextCursor, next.hasMore && nextCursor.isNotBlank() && merged.size > page.items.size)
            cursor = nextCursor
            error = ""
            loadMoreFailed = false
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (generation == pageGeneration) {
                error = "继续加载失败（${failure.javaClass.simpleName}）"
                loadMoreFailed = true
                // Keep the failed cursor so the user can retry this exact page.
                cursor = requested
            }
        } finally {
            if (generation == pageGeneration) loadingMore = false
        }
    }

    LaunchedEffect(content, board, reloadKey) {
        pageGeneration++
        loadingMore = false
        loading = true
        error = ""
        cursor = ""
        loadMoreFailed = false
        page = CatalogPageV2(emptyList())
        try {
            val raw = catalog.shortRankRawJson(content, board)
            val parsedGroups = parseRankContentGroupsV2(raw)
            groups = parsedGroups.ifEmpty { listOf(RankContentGroupV2("all", "全部")) }
            page = CatalogPayloadParserV2.parseCatalogPage(raw)
            cursor = page.cursor
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            page = CatalogPageV2(emptyList())
            error = "排行榜加载失败（${failure.javaClass.simpleName}）"
        } finally {
            loading = false
        }
    }
    LaunchedEffect(gridState, content, board, reloadKey, loadMoreFailed) {
        snapshotFlow {
            val info = gridState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            Triple(last, info.totalItemsCount, page.items.size)
        }.collect { (last, total, _) ->
            if (!loading && !loadingMore && !loadMoreFailed && page.hasMore && cursor.isNotBlank() && page.items.isNotEmpty() &&
                last >= (total - 5).coerceAtLeast(0)) {
                loadNextPage()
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
            if (error.isNotBlank() && page.items.isEmpty()) fullLine("rank-error") { ErrorView(error) { reloadKey++ } }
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
            if (loadMoreFailed) fullLine("rank-more-error") {
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(error.ifBlank { "榜单续页失败，请稍后重试" }, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { error = ""; loadMoreFailed = false; scope.launch { loadNextPage() } }) { Text("重试续页") }
                }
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
    var loadMoreFailed by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var reloadKey by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var pageGeneration by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val gridState = rememberLazyGridState()

    suspend fun loadNextPage() {
        if (loading || loadingMore || !page.hasMore || cursor.isBlank() || page.items.isEmpty()) return
        val generation = pageGeneration
        val requested = cursor
        loadingMore = true
        try {
            val next = catalog.newReleasePage(date, requested)
            if (generation != pageGeneration) return
            val merged = (page.items + next.items).distinctBy { it.hardKey }
            val nextCursor = next.cursor.takeIf { it.isNotBlank() && it != requested }.orEmpty()
            page = CatalogPageV2(
                merged,
                nextCursor,
                next.hasMore && nextCursor.isNotBlank() && merged.size > page.items.size,
                next.dates.ifEmpty { page.dates },
            )
            cursor = nextCursor
            if (next.dates.isNotEmpty()) availableDates = next.dates
            error = ""
            loadMoreFailed = false
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (generation == pageGeneration) {
                error = "继续加载失败（${failure.javaClass.simpleName}）"
                loadMoreFailed = true
                // Keep the failed cursor so the user can retry this exact page.
                cursor = requested
            }
        } finally {
            if (generation == pageGeneration) loadingMore = false
        }
    }

    LaunchedEffect(date, reloadKey) {
        pageGeneration++
        loadingMore = false
        loading = true
        error = ""
        cursor = ""
        loadMoreFailed = false
        page = CatalogPageV2(emptyList())
        try {
            page = catalog.newReleasePage(date)
            cursor = page.cursor
            availableDates = page.dates
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            page = CatalogPageV2(emptyList())
            error = "新剧日历加载失败（" + failure.javaClass.simpleName + "）"
        } finally {
            loading = false
        }
    }
    LaunchedEffect(gridState, date, reloadKey, loadMoreFailed) {
        snapshotFlow {
            val info = gridState.layoutInfo
            Triple(info.visibleItemsInfo.lastOrNull()?.index ?: -1, info.totalItemsCount, page.items.size)
        }.collect { (last, total, _) ->
            if (!loading && !loadingMore && !loadMoreFailed && page.hasMore && cursor.isNotBlank() && page.items.isNotEmpty() &&
                last >= (total - 5).coerceAtLeast(0)) {
                loadNextPage()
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
            if (error.isNotBlank() && page.items.isEmpty()) fullLine("release-error") { ErrorView(error) { reloadKey++ } }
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
            if (loadMoreFailed) fullLine("release-more-error") {
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(error.ifBlank { "新剧续页失败，请稍后重试" }, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { error = ""; loadMoreFailed = false; scope.launch { loadNextPage() } }) { Text("重试续页") }
                }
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
    externalSearchQuery: String = "",
    onExternalSearchConsumed: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val records by libraryStore.records.collectAsState()
    val favoriteKeys = remember(records) { records.values.filter { it.isFavorite }.map { it.workId }.toSet() }
    var query by rememberSaveable { mutableStateOf("") }
    var submittedQuery by rememberSaveable { mutableStateOf("") }
    var searchAlbumTitle by remember { mutableStateOf("") }
    var suggestions by remember { mutableStateOf(emptyList<SearchSuggestionV2>()) }
    var suggestionsForQuery by remember { mutableStateOf("") }
    var suggestionsLoading by remember { mutableStateOf(false) }
    var hotBoards by remember { mutableStateOf(emptyList<HotBoardV2>()) }
    var fallbackHotTerms by remember { mutableStateOf(emptyList<String>()) }
    var hotLoading by remember { mutableStateOf(false) }
    var hotError by remember { mutableStateOf("") }
    var hotUsingRankFallback by remember { mutableStateOf(false) }
    var hotReloadKey by remember { mutableIntStateOf(0) }
    var selectedHotBoard by rememberSaveable { mutableIntStateOf(0) }
    var results by remember { mutableStateOf(CatalogPageV2(emptyList())) }
    var cursor by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var loadMoreFailed by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var searchRequestId by remember { mutableIntStateOf(0) }
    val gridState = rememberLazyGridState()

    LaunchedEffect(hotReloadKey) {
        hotLoading = true
        hotError = ""
        hotUsingRankFallback = false
        try {
            var primaryFailure = ""
            try {
                val hotRaw = catalog.hotSearchJson()
                hotBoards = CatalogPayloadParserV2.parseHotBoards(hotRaw)
                fallbackHotTerms = CatalogPayloadParserV2.parseHotTerms(hotRaw)
                if (hotBoards.isEmpty() && fallbackHotTerms.isEmpty()) {
                    primaryFailure = "热搜接口未识别到榜单（${CatalogPayloadParserV2.summarizePayloadSchema(hotRaw)}）"
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                primaryFailure = "热搜榜加载失败：${safeCatalogFailureSummary(failure)}"
                hotBoards = emptyList()
                fallbackHotTerms = emptyList()
            }
            if (hotBoards.isEmpty() && fallbackHotTerms.isEmpty()) {
                // Use ShortRank only if the hot-search operation returned neither real boards nor terms.
                val rankFallback = runCatching { catalog.shortRankPage("all", "").items }
                    .getOrDefault(emptyList())
                if (rankFallback.isNotEmpty()) {
                    hotBoards = listOf(
                        HotBoardV2(
                            name = "热门短剧（热搜降级）",
                            items = rankFallback.take(30).mapIndexed { index, card ->
                                RankedWorkV2(card = card, rank = index + 1, score = card.heat)
                            },
                        )
                    )
                    hotUsingRankFallback = true
                }
                if (hotBoards.isNotEmpty() || fallbackHotTerms.isNotEmpty()) {
                    hotError = primaryFailure.ifBlank { "热搜榜暂未返回可展示数据" }
                } else {
                    hotError = primaryFailure.ifBlank { "热搜榜与降级榜单暂未返回可展示数据" }
                }
            }
        } finally {
            hotLoading = false
        }
    }
    LaunchedEffect(query, submittedQuery) {
        val normalized = query.trim()
        if (normalized.isEmpty() || normalized == submittedQuery) {
            suggestions = emptyList()
            suggestionsForQuery = ""
            suggestionsLoading = false
        } else {
            // Keep the previous rows mounted but inert while new terms are being fetched.
            suggestionsLoading = true
            delay(250L)
            val fetched = try {
                parseSearchSuggestionsV2(catalog.searchSuggestionsJson(normalized))
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                emptyList()
            }
            suggestions = fetched
            suggestionsForQuery = normalized
            suggestionsLoading = false
        }
    }
    fun submitSearch(term: String = query, suggestion: SearchSuggestionV2? = null) {
        val normalized = term.trim()
        if (normalized.isBlank()) return
        val selectedSuggestion = suggestion ?: suggestions.firstOrNull {
            it.text.equals(normalized, ignoreCase = true)
        }
        query = normalized
        submittedQuery = normalized
        suggestions = emptyList()
        suggestionsForQuery = ""
        suggestionsLoading = false
        focusManager.clearFocus()
        val requestId = ++searchRequestId
        loading = true
        loadingMore = false
        loadMoreFailed = false
        error = ""
        searchAlbumTitle = ""
        results = CatalogPageV2(emptyList())
        cursor = ""
        scope.launch {
            try {
                libraryStore.addSearchHistory(normalized)
                val first = catalog.searchPage(normalized)
                if (requestId != searchRequestId) return@launch

                val contentId = selectedSuggestion?.directContentId
                val album = if (contentId != null && first.items.none { it.id == contentId }) {
                    try {
                        catalog.getCatalogAlbum(contentId)
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        null
                    }
                } else null
                if (requestId != searchRequestId) return@launch

                val expanded = first.withAlbumSuggestionFallback(normalized, selectedSuggestion, album)
                results = expanded
                if (expanded.items.size > first.items.size) searchAlbumTitle = album?.title.orEmpty()
                cursor = first.cursor
                gridState.scrollToItem(0)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (requestId == searchRequestId) error = "搜索失败：" + safeCatalogFailureSummary(failure)
            } finally {
                if (requestId == searchRequestId) loading = false
            }
        }
    }
    LaunchedEffect(externalSearchQuery) {
        if (externalSearchQuery.isNotBlank()) {
            submitSearch(externalSearchQuery)
            onExternalSearchConsumed()
        }
    }
    suspend fun loadNextSearchPage() {
        if (loading || loadingMore || loadMoreFailed || submittedQuery.isBlank() ||
            !results.hasMore || cursor.isBlank() || results.items.isEmpty()) return
        val requestId = searchRequestId
        val requestQuery = submittedQuery
        val requested = cursor
        loadingMore = true
        try {
            val next = catalog.searchPage(requestQuery, requested)
            if (requestId != searchRequestId || requestQuery != submittedQuery) return
            val merged = (results.items + next.items).distinctBy { it.hardKey }
            val nextCursor = next.cursor.takeIf { it.isNotBlank() && it != requested }.orEmpty()
            results = CatalogPageV2(merged, nextCursor, next.hasMore && nextCursor.isNotBlank() && merged.size > results.items.size)
            cursor = nextCursor
            error = ""
            loadMoreFailed = false
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (requestId == searchRequestId && requestQuery == submittedQuery) {
                error = "继续搜索失败：" + safeCatalogFailureSummary(failure)
                loadMoreFailed = true
                // Keep the failed cursor so the user can retry this exact page.
                cursor = requested
            }
        } finally {
            if (requestId == searchRequestId && requestQuery == submittedQuery) loadingMore = false
        }
    }
    LaunchedEffect(gridState, submittedQuery, loadMoreFailed) {
        snapshotFlow {
            val info = gridState.layoutInfo
            Triple(info.visibleItemsInfo.lastOrNull()?.index ?: -1, info.totalItemsCount, results.items.size)
        }.collect { (last, total, _) ->
            if (!loading && !loadingMore && !loadMoreFailed && submittedQuery.isNotBlank() && results.hasMore && cursor.isNotBlank() &&
                results.items.isNotEmpty() && last >= (total - 5).coerceAtLeast(0)) {
                loadNextSearchPage()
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
                    if (next.isBlank()) {
                        searchRequestId++
                        submittedQuery = ""
                        suggestions = emptyList()
                        suggestionsForQuery = ""
                        suggestionsLoading = false
                        results = CatalogPageV2(emptyList())
                        cursor = ""
                        error = ""
                        searchAlbumTitle = ""
                        loading = false
                        loadingMore = false
                        loadMoreFailed = false
                    }
                },
                onSubmit = { submitSearch() },
                modifier = Modifier.fillMaxWidth(),
            )
        },
    ) {
        val trimmedQuery = query.trim()
        val editingForSuggestions = trimmedQuery.isNotEmpty() && trimmedQuery != submittedQuery
        val hasFreshSuggestions = suggestionsForQuery == trimmedQuery && suggestions.isNotEmpty()
        val showSuggestions = editingForSuggestions
        if (showSuggestions) {
            val visibleSuggestions = suggestions.distinctBy { it.text.lowercase() }
            LazyColumn(
                modifier = Modifier.fillMaxSize().imePadding(),
                contentPadding = PaddingValues(vertical = 4.dp),
            ) {
                items(visibleSuggestions, key = { it.text }) { suggestion ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .alpha(if (hasFreshSuggestions) 1f else 0.45f)
                            .clickable(enabled = hasFreshSuggestions) { submitSearch(suggestion.text, suggestion) }
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Filled.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            suggestion.text,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (suggestionsLoading) {
                    item(key = "search-suggestions-loading") {
                        LinearProgressIndicator(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                } else if (suggestionsForQuery == trimmedQuery && visibleSuggestions.isEmpty()) {
                    item(key = "search-suggestions-empty") {
                        Text(
                            "暂无联想词",
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else PosterGrid(state = gridState) {
            if (loading && results.items.isEmpty()) fullLine("search-loading") { Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { androidx.compose.material3.CircularProgressIndicator() } }
            if (error.isNotBlank() && !loadMoreFailed) fullLine("search-error") { ErrorView(error) { submitSearch(submittedQuery) } }
            if (submittedQuery.isNotBlank()) {
                if (searchAlbumTitle.isNotBlank()) fullLine("search-album-header") {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            "合集：$searchAlbumTitle",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "已展开合集中的分季作品，选择具体一季即可打开。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                items(results.items, key = { it.hardKey }) { card ->
                    DramaGridCard(
                        card = card,
                        subtitle = listOf(card.note, card.heat).filter { it.isNotBlank() }.joinToString(" · "),
                        isFavorite = card.hardKey in favoriteKeys,
                        onClick = { onOpenSeries(card) },
                        onToggleFavorite = { viewModel.toggleFavorite(card) },
                    )
                }
                if (loadMoreFailed) fullLine("search-more-error") {
                    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(error.ifBlank { "搜索续页失败，请稍后重试" }, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { error = ""; loadMoreFailed = false; scope.launch { loadNextSearchPage() } }) { Text("重试续页") }
                    }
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
                if ((hotUsingRankFallback || fallbackHotTerms.isNotEmpty()) && hotError.isNotBlank()) fullLine("hot-board-fallback-notice") {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(hotError, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp,
                            modifier = Modifier.weight(1f))
                        TextButton(onClick = { hotReloadKey++ }) { Text("重试热搜") }
                    }
                }
                if (hotBoards.size > 1) fullLine("hot-board-tabs") {
                    FilterChipRow(selectedIndex = selectedHotBoard, horizontalPadding = 0.dp) {
                        itemsIndexed(hotBoards, key = { index, board -> "${index}:${board.name}" }) { index, board ->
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
                } else if (hotLoading && fallbackHotTerms.isEmpty()) {
                    fullLine("hot-board-loading") {
                        Text("正在加载热搜榜…", color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp))
                    }
                } else if (fallbackHotTerms.isNotEmpty()) {
                    fullLine("hot-board-fallback") {
                        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("大家在搜", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(bottom = 6.dp))
                            fallbackHotTerms.take(20).forEachIndexed { index, term ->
                                Row(
                                    Modifier.fillMaxWidth().clickable { submitSearch(term) }.padding(vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text((index + 1).toString().padStart(2, '0'), color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold, modifier = Modifier.width(30.dp))
                                    Text(term, style = MaterialTheme.typography.bodyLarge, maxLines = 1,
                                        overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                } else if (hotError.isNotBlank()) {
                    fullLine("hot-board-error") {
                        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(hotError, color = MaterialTheme.colorScheme.error)
                            TextButton(onClick = { hotReloadKey++ }) { Text("重试加载热搜") }
                        }
                    }
                } else {
                    fullLine("hot-board-empty") {
                        EmptyView(Icons.Outlined.StarOutline, "暂时没有热搜数据", "仍可直接输入剧名搜索")
                    }
                }
            }
        }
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
    val arrayKeys = listOf("contents", "content_list", "contentList", "content_tabs", "contentTabs", "content_groups", "contentGroups", "rank_contents", "rankContents", "groups", "categories")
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

internal fun safeCatalogFailureSummary(failure: Throwable): String =
    safeCatalogFailureSummaryCore(failure)

private fun parseHotSearchTermsV2(raw: String): List<String> = CatalogPayloadParserV2.parseHotTerms(raw)
private fun parseSearchSuggestionsV2(raw: String): List<SearchSuggestionV2> = CatalogPayloadParserV2.parseSearchSuggestions(raw)
private fun shiftDateV2(raw: String, amount: Int): String {
    val calendar = Calendar.getInstance()
    calendar.time = SimpleDateFormat("yyyyMMdd", Locale.ROOT).parse(raw) ?: Date()
    calendar.add(Calendar.DAY_OF_MONTH, amount)
    return SimpleDateFormat("yyyyMMdd", Locale.ROOT).format(calendar.time)
}
