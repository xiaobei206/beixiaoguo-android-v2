package com.beixiaoguo.tv.v2
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.lazy.itemsIndexed

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.app.Activity
import android.os.SystemClock
import android.view.TextureView
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.Slider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import com.beixiaoguo.domain.v2.WorkCardV2
import com.beixiaoguo.player.v2.HandoffDeviceV2
import com.beixiaoguo.player.v2.LanHandoffNetworkV2
import com.beixiaoguo.player.v2.SmoothDanmakuLayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

@Composable
fun TvScreen(viewModel: TvViewModel, handoffNetwork: LanHandoffNetworkV2? = null) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val emptyDiscoveredDevicesFlow = remember {
        kotlinx.coroutines.flow.MutableStateFlow<List<HandoffDeviceV2>>(emptyList())
    }
    val discoveredDevices by (handoffNetwork?.devices ?: emptyDiscoveredDevicesFlow).collectAsState()
    val diagnosticTargets = discoveredDevices.filter {
        it.serviceType.trim().equals(LanHandoffNetworkV2.DIAGNOSTIC_SERVICE_TYPE, ignoreCase = true)
    }
    var immersive by remember { mutableStateOf(false) }
    var diagnostics by remember { mutableStateOf("") }
    var diagnosticsVisible by remember { mutableStateOf(false) }
    var handoffMessage by remember { mutableStateOf("") }
    var diagnosticSendStatus by remember { mutableStateOf("") }
    var searchPage by remember { mutableStateOf(false) }
    var playlistPage by remember { mutableStateOf(false) }

    BackHandler(enabled = !immersive && (searchPage || playlistPage)) {
        searchPage = false
        playlistPage = false
    }

    LaunchedEffect(state.playing) {
        if (state.playing) immersive = true
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Color(0xFF75C8FF),
            background = Color(0xFF08090C),
            surface = Color(0xFF101218),
            onSurface = Color.White,
        )
    ) {
        Box(Modifier.fillMaxSize()) {
            if (immersive) {
                TvImmersivePlayerOverlay(
                    viewModel = viewModel,
                    handoffNetwork = handoffNetwork,
                    diagnosticsVisible = diagnosticsVisible,
                    onExitFullscreen = {
                        viewModel.exitFullscreenPlayback()
                        immersive = false
                    },
                    onBuildDiagnostics = {
                        scope.launch {
                            diagnostics = runCatching { viewModel.buildDiagnosticsReport() }
                                .getOrElse { "{\"error\":\"" + it.javaClass.simpleName + "\"}" }
                            diagnosticSendStatus = ""
                            diagnosticsVisible = true
                        }
                    },
                    onHandoffMessage = { handoffMessage = it },
                )
            } else if (searchPage) {
                TvSearchPage(
                    viewModel = viewModel,
                    onBack = { searchPage = false },
                    onPlay = { card ->
                        viewModel.selectWork(card, autoplay = true)
                        immersive = true
                        searchPage = false
                    },
                )
            } else if (playlistPage) {
                TvPlaylistPage(
                    viewModel = viewModel,
                    onBack = { playlistPage = false },
                    onPlay = { card ->
                        viewModel.selectWork(card, autoplay = true)
                        immersive = true
                        playlistPage = false
                    },
                )
            } else {
                TvHomeScreen(
                    viewModel = viewModel,
                    onShowDiagnostics = {
                        scope.launch {
                            diagnostics = runCatching { viewModel.buildDiagnosticsReport() }
                                .getOrElse { "{\"error\":\"" + it.javaClass.simpleName + "\"}" }
                            diagnosticSendStatus = ""
                            diagnosticsVisible = true
                        }
                    },
                    onOpenSearch = { searchPage = true },
                    onOpenPlaylist = { playlistPage = true },
                    onOpenFullscreen = { card ->
                        viewModel.selectWork(card, autoplay = true)
                        immersive = true
                    },
                    onOpenEpisode = { index ->
                        viewModel.playEpisode(index)
                        immersive = true
                    },
                )
            }
            if (handoffMessage.isNotBlank() && !immersive) {
                Text(
                    handoffMessage,
                    color = Color.White,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(20.dp)
                        .background(Color(0xEE20242B), RoundedCornerShape(8.dp)).padding(12.dp),
                )
            }
            if (diagnosticsVisible) {
                TvDiagnosticsOverlay(
                    text = diagnostics,
                    targets = diagnosticTargets,
                    sendStatus = diagnosticSendStatus,
                    onSendToPhone = { target ->
                        scope.launch {
                            val current = handoffNetwork
                            val result = runCatching {
                                current?.sendDiagnostic(target, diagnostics)
                                    ?: throw IllegalStateException("TV 局域网服务不可用")
                            }
                            diagnosticSendStatus = result.fold(
                                { reply -> if (reply.accepted) "诊断报告已发送到 ${target.displayName}" else "发送诊断失败：${reply.message}" },
                                { error -> "发送诊断失败：${error.javaClass.simpleName}" },
                            )
                        }
                    },
                    onDismiss = { diagnosticsVisible = false; diagnosticSendStatus = "" },
                    onCopy = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("Beixiaoguo TV diagnostics", diagnostics))
                    },
                )
            }
        }
    }
}
@Composable
private fun TvSearchPage(
    viewModel: TvViewModel,
    onBack: () -> Unit,
    onPlay: (WorkCardV2) -> Unit,
) {
    val state by viewModel.state.collectAsState()
    var query by remember { mutableStateOf(state.query) }
    fun submit(term: String = query) {
        query = term.trim().take(128)
        viewModel.setQuery(query)
        viewModel.search()
    }
    LaunchedEffect(query) {
        viewModel.setQuery(query)
        viewModel.loadSearchSuggestions(query)
    }

    Column(
        Modifier.fillMaxSize().background(Color(0xFF08090C)).padding(horizontal = 32.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            TextButton(onClick = onBack) { Text("‹ 返回") }
            Text("搜索短剧", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it.take(128) },
                modifier = Modifier.width(360.dp),
                label = { Text("剧名 / 关键词") },
                singleLine = true,
            )
            Button(onClick = { submit() }) { Text("搜索") }
        }

        if (query.isBlank()) {
            if (state.searchHistory.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("搜索历史", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = viewModel::clearSearchHistory) { Text("清空历史") }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.searchHistory, key = { it }) { term ->
                        OutlinedButton(onClick = { submit(term) }) { Text(term, maxLines = 1) }
                    }
                }
            }
            if (state.hotSearchTerms.isNotEmpty()) {
                Text("热门搜索", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.hotSearchTerms, key = { it }) { term ->
                        OutlinedButton(onClick = { submit(term) }) { Text(term, maxLines = 1) }
                    }
                }
            }
        } else if (state.searchSubmittedQuery != query.trim() && state.searchSuggestions.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("搜索联想", color = Color.LightGray, fontSize = 12.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.searchSuggestions.distinct(), key = { it }) { term ->
                        OutlinedButton(onClick = { submit(term) }) { Text(term, maxLines = 1) }
                    }
                }
            }
        }

        if (state.searchError.isNotBlank()) Text(state.searchError, color = Color(0xFFFFD180))
        if (state.searchLoading) Text("搜索中…", color = Color.LightGray)
        if (state.searchSubmittedQuery.isNotBlank() && state.searchResults.isEmpty() && !state.searchLoading && state.searchError.isBlank()) {
            Text("没有找到相关短剧，换个关键词试试。", color = Color.LightGray)
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            items(state.searchResults, key = { it.hardKey }) { card ->
                TvShelfCardV2(
                    card = card,
                    favorite = card.hardKey in state.favoriteKeys,
                    following = card.hardKey in state.followingKeys,
                    onOpen = { onPlay(card) },
                    onPlay = { onPlay(card) },
                    onToggleFavorite = { viewModel.toggleFavorite(card) },
                    onToggleFollowing = { viewModel.toggleFollowing(card) },
                )
            }
        }
        if (state.searchHasMore) {
            Button(onClick = viewModel::loadMoreSearch, enabled = !state.searchLoading) {
                Text(if (state.searchLoading) "加载中…" else "加载更多搜索结果")
            }
        }
    }
}

@Composable
private fun TvPlaylistPage(
    viewModel: TvViewModel,
    onBack: () -> Unit,
    onPlay: (WorkCardV2) -> Unit,
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf("") }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val raw = runCatching { viewModel.exportLocalLibraryBackup() }
                .getOrElse { message = "导出失败：" + it.javaClass.simpleName; return@launch }
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val output = context.contentResolver.openOutputStream(uri) ?: return@runCatching false
                    output.bufferedWriter(Charsets.UTF_8).use { it.write(raw) }; true
                }.getOrDefault(false)
            }
            message = if (ok) "片单备份已导出" else "备份写入失败"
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
                            val count = input.read(buffer)
                            if (count < 0) break
                            require(output.size() + count <= com.beixiaoguo.domain.v2.LibraryStoreV2.MAX_BACKUP_BYTES) { "备份超过 8 MiB" }
                            output.write(buffer, 0, count)
                        }
                        output.toString(Charsets.UTF_8.name())
                    } ?: error("无法读取备份文件")
                }
            }.getOrElse { message = "导入失败：" + it.javaClass.simpleName; return@launch }
            message = runCatching { viewModel.importLocalLibraryBackup(raw); "片单已合并导入" }
                .getOrElse { "导入失败：" + it.javaClass.simpleName }
        }
    }
    Column(
        Modifier.fillMaxSize().background(Color(0xFF08090C)).padding(horizontal = 32.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            TextButton(onClick = onBack) { Text("‹ 返回") }
            Text("我的片单", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            OutlinedButton(onClick = { exportLauncher.launch("beixiaoguo-tv-library-v2.json") }) { Text("导出") }
            OutlinedButton(onClick = { importLauncher.launch(arrayOf("application/json", "text/*")) }) { Text("导入") }
        }
        if (message.isNotBlank()) Text(message, color = Color(0xFF9BD66E), fontSize = 12.sp)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            if (state.continueWatchingCards.isNotEmpty()) item {
                TvShelfV2("最近观看", state.continueWatchingCards, viewModel, onOpen = onPlay, onPlay = onPlay)
            }
            if (state.favoriteCards.isNotEmpty()) item {
                TvShelfV2("我的收藏", state.favoriteCards, viewModel, onOpen = onPlay, onPlay = onPlay)
            }
            if (state.followingCards.isNotEmpty()) item {
                TvShelfV2("追更", state.followingCards, viewModel, onOpen = onPlay, onPlay = onPlay)
            }
            if (state.continueWatchingCards.isEmpty() && state.favoriteCards.isEmpty() && state.followingCards.isEmpty()) {
                item { Text("片单还是空的，先去发现并收藏几部短剧。", color = Color.LightGray, modifier = Modifier.padding(24.dp)) }
            }
        }
    }
}

@Composable
private fun TvHomeScreen(
    viewModel: TvViewModel,
    onShowDiagnostics: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenPlaylist: () -> Unit,
    onOpenFullscreen: (WorkCardV2) -> Unit,
    onOpenEpisode: (Int) -> Unit,
) {
    val state by viewModel.state.collectAsState()
    Column(
        Modifier.fillMaxSize().background(Color(0xFF08090C)).padding(horizontal = 28.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text("贝小果 TV V2", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Text("继续观看 · 为你精选 · 榜单 · 新剧 · 收藏与追更", color = Color.LightGray, fontSize = 13.sp)
            }
            Button(onClick = onOpenSearch) { Text("搜索") }
            OutlinedButton(onClick = onOpenPlaylist) { Text("我的片单") }
            OutlinedButton(onClick = viewModel::refresh) { Text("刷新") }
            OutlinedButton(onClick = onShowDiagnostics) { Text("诊断") }
        }
        if (state.error.isNotBlank()) Text(state.error, color = Color(0xFFFFD180))
        if (state.playbackError.isNotBlank()) Text(state.playbackError, color = Color(0xFFFF9B9B))
        if (state.loading) Text("加载中…", color = Color.LightGray)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                TvShelfV2(
                    title = "继续观看",
                    cards = state.continueWatchingCards,
                    viewModel = viewModel,
                    onOpen = onOpenFullscreen,
                    onPlay = onOpenFullscreen,
                )
            }
            item {
                TvShelfV2(
                    title = "为你精选",
                    cards = state.cards,
                    viewModel = viewModel,
                    onOpen = onOpenFullscreen,
                    onPlay = onOpenFullscreen,
                )
            }
            item {
                TvShelfV2(
                    title = "短剧榜单",
                    cards = state.rankCards,
                    viewModel = viewModel,
                    onOpen = onOpenFullscreen,
                    onPlay = onOpenFullscreen,
                )
            }
            item {
                TvShelfV2(
                    title = "新剧上线",
                    cards = state.newReleaseCards,
                    viewModel = viewModel,
                    onOpen = onOpenFullscreen,
                    onPlay = onOpenFullscreen,
                )
            }
            item {
                TvShelfV2(
                    title = "我的收藏",
                    cards = state.favoriteCards,
                    viewModel = viewModel,
                    onOpen = onOpenFullscreen,
                    onPlay = onOpenFullscreen,
                )
            }
            item {
                TvShelfV2(
                    title = "追更",
                    cards = state.followingCards,
                    viewModel = viewModel,
                    onOpen = onOpenFullscreen,
                    onPlay = onOpenFullscreen,
                )
            }
            val detail = state.detail
            val card = state.selectedCard
            if (detail != null && card != null) {
                item {
                    Column(
                        Modifier.fillMaxWidth().background(Color(0xFF20232A), RoundedCornerShape(12.dp)).padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(card.title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text(detail.synopsis.take(400), color = Color.LightGray, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { onOpenFullscreen(card) }) { Text("从头 / 续播") }
                            OutlinedButton(onClick = { viewModel.toggleFavorite(card) }) {
                                Text(if (card.hardKey in state.favoriteKeys) "取消收藏" else "收藏")
                            }
                            OutlinedButton(onClick = { viewModel.toggleFollowing(card) }) {
                                Text(if (card.hardKey in state.followingKeys) "取消追更" else "追更")
                            }
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            itemsIndexed(detail.episodes, key = { index, episode -> "$index:${episode.id}" }) { index, episode ->
                                OutlinedButton(
                                    onClick = { if (index >= 0) onOpenEpisode(index) },
                                    enabled = episode.playable,
                                ) { Text((index + 1).toString() + " 集") }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvShelfV2(
    title: String,
    cards: List<WorkCardV2>,
    viewModel: TvViewModel,
    onOpen: (WorkCardV2) -> Unit,
    onPlay: (WorkCardV2) -> Unit,
) {
    val state by viewModel.state.collectAsState()
    if (cards.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(title, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(cards.take(24), key = { _, card -> card.hardKey }) { index, card ->
                TvShelfCardV2(
                    card = card,
                    favorite = card.hardKey in state.favoriteKeys,
                    following = card.hardKey in state.followingKeys,
                    onOpen = { onOpen(card) },
                    rank = if (title.contains("榜")) index + 1 else null,
                    onPlay = { onPlay(card) },
                    onToggleFavorite = { viewModel.toggleFavorite(card) },
                    onToggleFollowing = { viewModel.toggleFollowing(card) },
                )
            }
        }
    }
}

@Composable
private fun TvShelfCardV2(
    card: WorkCardV2,
    favorite: Boolean,
    following: Boolean,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleFollowing: () -> Unit,
    rank: Int? = null,
) {
    var focused by remember(card.hardKey) { mutableStateOf(false) }
    Column(
        Modifier.width(192.dp).height(292.dp)
            .onFocusChanged { focused = it.isFocused || it.hasFocus }
            .border(if (focused) 3.dp else 1.dp, if (focused) Color(0xFF75C8FF) else Color(0xFF343842), RoundedCornerShape(12.dp))
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF17191F))
            .clickable(onClick = onOpen)
            .focusable(),
    ) {
        Box(Modifier.fillMaxWidth().height(214.dp).background(Color(0xFF0B0C10))) {
            val cover = secureArtworkUrlTv(card.coverUrl)
            if (cover.isNotBlank()) AsyncImage(
                model = cover, contentDescription = card.title, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (rank != null && rank > 0) {
                Box(Modifier.align(Alignment.TopStart).padding(8.dp).background(
                    when (rank) { 1 -> Color(0xFFD9AE45); 2 -> Color(0xFFB8C2CB); 3 -> Color(0xFFB77A4F); else -> Color(0xCC08090C) },
                    RoundedCornerShape(5.dp),
                ).padding(horizontal = 7.dp, vertical = 4.dp)) {
                    Text("NO.$rank", color = if (rank <= 3) Color(0xFF111111) else Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                }
            }
        }
        Column(
            Modifier.fillMaxWidth().weight(1f).background(Color(0xFF17191F)).padding(horizontal = 11.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(card.title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.weight(1f))
            Text(card.episodeCount.takeIf { it > 0 }?.let { "全${it}集" } ?: "短剧", color = Color(0xFFB9C1CD), fontSize = 11.sp)
            if (favorite || following) Text(
                listOfNotNull(if (favorite) "★ 收藏" else null, if (following) "追更中" else null).joinToString(" · "),
                color = Color(0xFF9BD66E), fontSize = 10.sp, maxLines = 1,
            )
        }
    }
}

@Composable
private fun TvImmersivePlayerOverlay(
    viewModel: TvViewModel,
    handoffNetwork: LanHandoffNetworkV2?,
    diagnosticsVisible: Boolean,
    onExitFullscreen: () -> Unit,
    onBuildDiagnostics: () -> Unit,
    onHandoffMessage: (String) -> Unit,
) {
    val state by viewModel.state.collectAsState()
    val snapshot by viewModel.playerSnapshot.collectAsState()
    val emptyDevicesFlow = remember {
        kotlinx.coroutines.flow.MutableStateFlow<List<HandoffDeviceV2>>(emptyList())
    }
    val devices by (handoffNetwork?.devices ?: emptyDevicesFlow).collectAsState()
    val activity = LocalContext.current as? Activity
    androidx.compose.runtime.SideEffect {
        activity?.window?.decorView?.keepScreenOn = state.playing
    }
    val scope = rememberCoroutineScope()
    var handoffStatus by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val playPauseFocusRequester = remember { FocusRequester() }
    var controlsVisible by remember { mutableStateOf(true) }
    var episodesVisible by remember { mutableStateOf(false) }
    var lastInteractionMs by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var sendBusy by remember { mutableStateOf(false) }
    var episodePickerVisible by remember { mutableStateOf(false) }
    var qualityPickerVisible by remember { mutableStateOf(false) }
    var speedPickerVisible by remember { mutableStateOf(false) }
    var sliderDragging by remember { mutableStateOf(false) }

    fun touch() {
        controlsVisible = true
        lastInteractionMs = SystemClock.elapsedRealtime()
    }

    LaunchedEffect(controlsVisible, diagnosticsVisible, episodesVisible, episodePickerVisible, qualityPickerVisible, speedPickerVisible, state.selectedCard?.hardKey) {
        if (diagnosticsVisible || episodePickerVisible || qualityPickerVisible || speedPickerVisible) {
            return@LaunchedEffect
        }
        if (controlsVisible) {
            runCatching { playPauseFocusRequester.requestFocus() }
        } else {
            runCatching { focusRequester.requestFocus() }
        }
    }
    LaunchedEffect(
        controlsVisible, lastInteractionMs, state.playing, episodesVisible,
        episodePickerVisible, qualityPickerVisible, speedPickerVisible, sliderDragging, diagnosticsVisible,
    ) {
        if (controlsVisible && state.playing && !episodePickerVisible && !qualityPickerVisible &&
            !speedPickerVisible && !sliderDragging && !diagnosticsVisible
        ) {
            delay(5_000L)
            if (!episodePickerVisible && !qualityPickerVisible && !speedPickerVisible && !sliderDragging && !diagnosticsVisible) {
                controlsVisible = false
                episodesVisible = false
            }
        }
    }
    DisposableEffect(activity) {
        val decor = activity?.window?.decorView
        val old = decor?.systemUiVisibility ?: 0
        decor?.systemUiVisibility = old or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        onDispose {
            decor?.systemUiVisibility = old
            decor?.keepScreenOn = false
        }
    }
    BackHandler {
        if (controlsVisible && state.playing) {
            controlsVisible = false
            episodesVisible = false
        } else onExitFullscreen()
    }

    val ratio = if (snapshot.activeVideoWidth > 0 && snapshot.activeVideoHeight > 0) {
        snapshot.activeVideoWidth.toFloat() / snapshot.activeVideoHeight.toFloat()
    } else null
    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .focusRequester(focusRequester)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionLeft -> if (!controlsVisible) {
                        viewModel.seekBy(-15_000L); touch(); true
                    } else { lastInteractionMs = SystemClock.elapsedRealtime(); false }
                    Key.DirectionRight -> if (!controlsVisible) {
                        viewModel.seekBy(15_000L); touch(); true
                    } else { lastInteractionMs = SystemClock.elapsedRealtime(); false }
                    Key.MediaPlayPause -> { viewModel.togglePlayback(); touch(); true }
                    Key.DirectionUp, Key.DirectionDown -> {
                        if (!controlsVisible && !episodesVisible) {
                            touch()
                            episodesVisible = true
                            true
                        } else {
                            lastInteractionMs = SystemClock.elapsedRealtime()
                            false
                        }
                    }
                    Key.DirectionCenter, Key.Enter -> if (!controlsVisible) {
                        touch()
                        true
                    } else {
                        lastInteractionMs = SystemClock.elapsedRealtime()
                        false
                    }
                    else -> false
                }
            }
            .focusable(),
    ) {
        val videoModifier = if (ratio != null && ratio > 0f) {
            Modifier.align(Alignment.Center).aspectRatio(ratio, matchHeightConstraintsFirst = ratio < 1f)
        } else Modifier.fillMaxSize()
        AndroidView(
            factory = { TextureView(it).apply { isOpaque = true; keepScreenOn = true } },
            modifier = videoModifier,
            update = { it.keepScreenOn = state.playing; viewModel.attachTexture(it) },
            onRelease = viewModel::detachTexture,
        )
        TvDanmakuLayer(
            messages = state.danmaku,
            positionMsProvider = viewModel::currentPlaybackPositionMs,
            enabled = state.danmakuEnabled,
            isPlaying = state.playing,
            modifier = Modifier.fillMaxSize(),
        )
        if (controlsVisible || !state.playing || state.playbackError.isNotBlank()) {
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(Color(0x99000000), Color.Transparent, Color(0xCC000000)))
                )
            )
            Column(Modifier.align(Alignment.TopStart).padding(30.dp)) {
                Text(state.selectedCard?.title.orEmpty(), color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Bold)
                Text("第 ${state.selectedEpisodeIndex + 1} 集", color = Color.LightGray, fontSize = 16.sp)
                if (state.playbackError.isNotBlank()) Text(state.playbackError, color = Color(0xFFFFB4AB))
                else if (state.playbackNotice.isNotBlank()) Text(state.playbackNotice, color = Color(0xFF9BD66E))
            }
            Column(
                Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 30.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { OutlinedButton(onClick = { touch(); viewModel.playPrevious() }) { Text("上一集") } }
                    item { OutlinedButton(onClick = { touch(); viewModel.seekBy(-15_000L) }) { Text("−15 秒") } }
                    item {
                        Button(
                            onClick = { touch(); viewModel.togglePlayback() },
                            modifier = Modifier.focusRequester(playPauseFocusRequester),
                        ) { Text(if (state.playing) "暂停" else "播放") }
                    }
                    item { OutlinedButton(onClick = { touch(); viewModel.seekBy(15_000L) }) { Text("+15 秒") } }
                    item { OutlinedButton(onClick = { touch(); viewModel.playNext() }) { Text("下一集") } }
                    item { OutlinedButton(onClick = { touch(); episodePickerVisible = true }) { Text("选集") } }
                    if (state.availableVariants.size > 1) {
                        item { OutlinedButton(onClick = { touch(); qualityPickerVisible = true }) { Text(state.selectedVariantLabel.substringBefore(" · ").ifBlank { "清晰度" }) } }
                    }
                    item { OutlinedButton(onClick = { touch(); speedPickerVisible = true }) {
                            Text("倍速 %.1f×".format(java.util.Locale.ROOT, state.speed))
                        } }
                    item { OutlinedButton(onClick = { touch(); viewModel.toggleAutoNext() }) { Text(if (state.autoPlayNext) "连播开" else "连播关") } }
                    item { OutlinedButton(onClick = { touch(); viewModel.toggleDanmaku() }) { Text(if (state.danmakuEnabled) "弹幕开" else "弹幕关") } }
                    item { OutlinedButton(onClick = { touch(); onBuildDiagnostics() }) { Text("诊断") } }
                    if (state.selectedCard != null) {
                        item {
                            OutlinedButton(onClick = {
                                val card = state.selectedCard
                                if (card != null) {
                                    viewModel.markNotInterested(card)
                                    touch()
                                    onExitFullscreen()
                                }
                            }) { Text("不感兴趣") }
                        }
                    }
                    item { OutlinedButton(onClick = { touch(); onExitFullscreen() }) { Text("返回首页") } }
                }
                if (episodesVisible) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        itemsIndexed(state.detail?.episodes.orEmpty(), key = { index, episode -> "$index:${episode.id}" }) { index, episode ->
                            OutlinedButton(
                                onClick = { if (index >= 0) { viewModel.playEpisode(index); touch() } },
                                enabled = episode.playable,
                            ) { Text((index + 1).toString()) }
                        }
                    }
                }
                val phoneTargets = devices.filter {
                    (it.deviceType == "phone" || it.deviceType == "tablet") &&
                        !it.serviceType.trim().lowercase().startsWith("_kaixinguo-diagnostic._tcp")
                }
                if (handoffStatus.isNotBlank()) {
                    Text(handoffStatus, color = if (handoffStatus.startsWith("已接力")) Color(0xFFB8E5C5) else Color.LightGray, fontSize = 11.sp)
                }
                if (phoneTargets.isNotEmpty()) {
                    Text("接力到手机", color = Color.White, fontSize = 12.sp)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(phoneTargets, key = { it.deviceId }) { target ->
                            OutlinedButton(
                                enabled = !sendBusy,
                                onClick = {
                                    val card = state.selectedCard ?: return@OutlinedButton
                                    val episode = state.selectedEpisodeIndex + 1
                                    sendBusy = true
                                    scope.launch {
                                        val result = runCatching {
                                            withContext(Dispatchers.IO) {
                                                handoffNetwork?.sendPlay(
                                                    target, card.id, episode,
                                                    viewModel.currentPlaybackPositionMs(), card.title,
                                                )
                                            }
                                        }.getOrNull()
                                        handoffStatus = if (result?.accepted == true) {
                                            viewModel.pauseForBackground()
                                            "已接力到 ${target.displayName}"
                                        } else {
                                            "接力失败：${result?.message ?: "网络不可用"}"
                                        }
                                        onHandoffMessage(handoffStatus)
                                        sendBusy = false
                                        touch()
                                    }
                                },
                            ) { Text("${target.displayName} · ${target.shortCode}") }
                        }
                    }
                }
                val diagnosticTargets = devices.filter {
                    it.serviceType.trim().lowercase().startsWith("_kaixinguo-diagnostic._tcp")
                }
                if (diagnosticTargets.isNotEmpty()) {
                    Text("发送诊断到手机收件箱", color = Color.White, fontSize = 12.sp)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(diagnosticTargets, key = { it.deviceId }) { target ->
                            OutlinedButton(
                                enabled = !sendBusy,
                                onClick = {
                                    sendBusy = true
                                    scope.launch {
                                        val report = runCatching { viewModel.buildDiagnosticsReport() }
                                            .getOrElse { "诊断生成失败：" + it.javaClass.simpleName }
                                        val result = runCatching { handoffNetwork?.sendDiagnostic(target, report) }.getOrNull()
                                        handoffStatus = if (result?.accepted == true) {
                                            "诊断已发送到手机：${target.displayName}"
                                        } else {
                                            "诊断发送失败：${result?.message ?: "接收服务不可用"}"
                                        }
                                        onHandoffMessage(handoffStatus)
                                        sendBusy = false
                                        touch()
                                    }
                                },
                            ) { Text(target.displayName) }
                        }
                    }
                }
                if (state.selectedCard != null) {
                    TvPlaybackClockText(
                        positionFlow = viewModel.position,
                        speed = state.speed,
                        onDraggingChange = { dragging -> sliderDragging = dragging; if (dragging) touch() },
                        onSeekTo = { targetMs -> viewModel.seekTo(targetMs); touch() },
                    )
                }
            }
        }
    }
    if (episodePickerVisible) AlertDialog(
        onDismissRequest = { episodePickerVisible = false; touch() },
        title = { Text("选择剧集") },
        text = {
            LazyColumn(Modifier.heightIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                itemsIndexed(state.detail?.episodes.orEmpty(), key = { index, episode -> "$index:${episode.id}" }) { index, episode ->
                    OutlinedButton(
                        onClick = { viewModel.playEpisode(index); episodePickerVisible = false; touch() },
                        enabled = episode.playable,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("第 ${index + 1} 集 · ${episode.title}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { episodePickerVisible = false; touch() }) { Text("关闭") } },
    )
    if (qualityPickerVisible) AlertDialog(
        onDismissRequest = { qualityPickerVisible = false; touch() },
        title = { Text("清晰度") },
        text = {
            Column(Modifier.heightIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                state.availableVariants.forEach { variant ->
                    OutlinedButton(
                        onClick = { viewModel.setQuality(variant); qualityPickerVisible = false; touch() },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text((if (variant == state.selectedVariantLabel) "✓ " else "") + variant) }
                }
                if (state.availableVariants.isEmpty()) Text("当前没有可切换的清晰度。")
            }
        },
        confirmButton = { TextButton(onClick = { qualityPickerVisible = false; touch() }) { Text("关闭") } },
    )
    if (speedPickerVisible) AlertDialog(
        onDismissRequest = { speedPickerVisible = false; touch() },
        title = { Text("播放倍速：%.1f×".format(java.util.Locale.ROOT, state.speed)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Slider(
                    value = state.speed.coerceIn(0.5f, 5f),
                    onValueChange = { viewModel.setSpeed(it) },
                    valueRange = 0.5f..5f,
                    steps = 44,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("0.5× – 5.0×，每格 0.1×", color = Color.LightGray, fontSize = 12.sp)
            }
        },
        confirmButton = { TextButton(onClick = { speedPickerVisible = false; touch() }) { Text("完成") } },
    )
}

@Composable
private fun TvDiagnosticsOverlay(
    text: String,
    targets: List<HandoffDeviceV2>,
    sendStatus: String,
    onSendToPhone: (HandoffDeviceV2) -> Unit,
    onDismiss: () -> Unit,
    onCopy: () -> Unit,
) {
    val closeFocusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { closeFocusRequester.requestFocus() } }
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(Modifier.fillMaxSize().background(Color(0x99000000)), contentAlignment = Alignment.Center) {
            Column(
                Modifier.fillMaxWidth(0.82f).background(Color(0xFF1D2026), RoundedCornerShape(12.dp)).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("TV 诊断报告（按需生成）", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(text, color = Color.LightGray, fontSize = 11.sp, modifier = Modifier.fillMaxWidth().height(270.dp).verticalScroll(rememberScrollState()))
                if (targets.isNotEmpty()) {
                    Text("发送到手机诊断收件箱", color = Color(0xFF9BD66E), fontSize = 12.sp)
                    targets.forEach { target ->
                        Button(onClick = { onSendToPhone(target) }, modifier = Modifier.fillMaxWidth()) {
                            Text("发送到 ${target.displayName}", maxLines = 1)
                        }
                    }
                } else {
                    Text("未发现已开启诊断接收的手机。", color = Color.LightGray, fontSize = 11.sp)
                }
                if (sendStatus.isNotBlank()) {
                    Text(sendStatus, color = if (sendStatus.startsWith("发送诊断失败")) Color(0xFFFF9B9B) else Color(0xFF9BD66E), fontSize = 11.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onCopy) { Text("复制报告") }
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.focusRequester(closeFocusRequester)) { Text("关闭") }
                }
            }
        }
    }
}

private fun secureArtworkUrlTv(raw: String): String {
    val uri = runCatching { android.net.Uri.parse(raw.trim()) }.getOrNull() ?: return ""
    return when (uri.scheme?.lowercase()) {
        "https" -> raw
        "http" -> runCatching { uri.buildUpon().scheme("https").build().toString() }.getOrDefault("")
        else -> ""
    }
}

private fun formatTvTime(ms: Long): String {
    val seconds = (ms.coerceAtLeast(0L) / 1000L).toInt()
    return "%02d:%02d".format(seconds / 60, seconds % 60)
}


@Composable
private fun TvPlaybackClockText(
    positionFlow: kotlinx.coroutines.flow.StateFlow<com.beixiaoguo.player.v2.PlaybackPosition>,
    speed: Float,
    onDraggingChange: (Boolean) -> Unit,
    onSeekTo: (Long) -> Unit,
) {
    val position by positionFlow.collectAsState()
    var draggingFraction by remember { mutableStateOf<Float?>(null) }
    val liveFraction = if (position.durationMs > 0L) {
        (position.positionMs.toFloat() / position.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val shownPositionMs = draggingFraction?.let { (position.durationMs.toDouble() * it.toDouble()).toLong() } ?: position.positionMs
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${formatTvTime(shownPositionMs)} / ${formatTvTime(position.durationMs)}", color = Color.White, fontSize = 12.sp)
            Spacer(Modifier.width(12.dp))
            Text("${"%.2f".format(java.util.Locale.ROOT, speed)}×", color = Color(0xFF9BD66E), fontSize = 12.sp)
        }
        if (position.durationMs > 0L) Slider(
            value = (draggingFraction ?: liveFraction).coerceIn(0f, 1f),
            onValueChange = { fraction ->
                if (draggingFraction == null) onDraggingChange(true)
                draggingFraction = fraction.coerceIn(0f, 1f)
            },
            onValueChangeFinished = {
                val targetFraction = draggingFraction
                draggingFraction = null
                onDraggingChange(false)
                if (targetFraction != null) {
                    val targetMs = (position.durationMs.toDouble() * targetFraction.toDouble()).toLong()
                        .coerceIn(0L, position.durationMs)
                    onSeekTo(targetMs)
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}


