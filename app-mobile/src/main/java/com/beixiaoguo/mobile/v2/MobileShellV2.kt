@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.beixiaoguo.mobile.v2

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowInsetsControllerCompat
import com.beixiaoguo.mobile.v2.ui.AppThemeMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beixiaoguo.domain.v2.CoreCatalogV2
import com.beixiaoguo.domain.v2.FollowUpScannerV2
import com.beixiaoguo.domain.v2.FollowUpStoreV2
import com.beixiaoguo.domain.v2.LibraryStoreV2
import com.beixiaoguo.domain.v2.SeriesSeasonV2
import com.beixiaoguo.domain.v2.WorkCardV2
import com.beixiaoguo.domain.v2.WorkDetailV2
import com.beixiaoguo.ffi.v2.CoreV2Gateway
import com.beixiaoguo.mobile.v2.ui.AppRoute as UiAppRoute
import com.beixiaoguo.mobile.v2.ui.AppRouter as UiAppRouter
import com.beixiaoguo.mobile.v2.ui.AppTab as UiAppTab
import com.beixiaoguo.mobile.v2.ui.FullscreenPlayerScreenV2
import com.beixiaoguo.mobile.v2.ui.MineScreenV2
import com.beixiaoguo.mobile.v2.ui.SeriesScreenV2
import com.beixiaoguo.player.v2.LanHandoffNetworkV2
import kotlinx.coroutines.launch

private enum class MobileTabV2(val label: String) {
    FEED("推荐"), RANK("排行榜"), NEW("新剧"), SEARCH("搜索"), MINE("我的"),
}

@Composable
fun MobileShellV2(
    viewModel: FeedViewModel,
    catalog: CoreCatalogV2,
    gateway: CoreV2Gateway,
    libraryStore: LibraryStoreV2,
    followUpStore: FollowUpStoreV2,
    followUpScanner: FollowUpScannerV2,
    sessionStore: MobileSessionStoreV2,
    inPip: Boolean = false,
    onEnterPip: (() -> Unit)? = null,
    pendingDeepLink: DeepLinkV2? = null,
    onDeepLinkConsumed: () -> Unit = {},
    onRegisterSessionProvider: ((() -> MobileSessionV2?)?) -> Unit = {},
    onCheckUpdate: () -> Unit,
    handoffEnabled: Boolean = false,
    onHandoffEnabledChange: (Boolean) -> Unit = {},
    handoffNetwork: LanHandoffNetworkV2? = null,
    diagnosticsEnabled: Boolean = false,
    onDiagnosticsEnabledChange: (Boolean) -> Unit = {},
    crashDiagnosticsEnabled: Boolean = false,
    onCrashDiagnosticsEnabledChange: (Boolean) -> Unit = {},
    diagnosticInboxRevision: Int = 0,
    onCreateHandoffDiscovery: () -> LanHandoffNetworkV2? = { null },
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    onThemeModeChange: (AppThemeMode) -> Unit = {},
) {
    val feedState by viewModel.state.collectAsState()
    val records by libraryStore.records.collectAsState()
    val playbackSettings by libraryStore.playbackSettings.collectAsState()
    val playbackUiState by viewModel.playbackUiState.collectAsState()
    val followUpNotices by followUpStore.notices.collectAsState()
    val uiScope = rememberCoroutineScope()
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
    val restoreGate = remember(sessionStore) { SessionRestoreGateV2(sessionStore) }
    var restoreReady by remember { mutableStateOf(false) }
    var restoreJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var externalSearchQuery by remember { mutableStateOf("") }

    fun buildSessionSnapshot(): MobileSessionV2 {
        val fs = fullscreenSession
        return MobileSessionV2(
            tab = router.tab,
            seriesStacks = router.snapshotSeriesStacks(),
            fullscreenPlayer = fs?.let {
                MobileSessionPlayerV2(
                    card = it.card,
                    episodeId = it.episode.id,
                    episodeIndex = it.episodeIndex,
                    positionMs = viewModel.currentPlaybackPositionMs(),
                    wasPlaying = viewModel.isFullscreenEffectivelyPlaying(),
                    savedAtMs = System.currentTimeMillis(),
                )
            },
        )
    }

    androidx.compose.runtime.DisposableEffect(Unit) {
        onRegisterSessionProvider { if (sessionStore.canPersistNow()) buildSessionSnapshot() else null }
        onDispose { onRegisterSessionProvider(null) }
    }

    // Cold-start session restoration: only unlocks READY if this token was NOT superseded by a deep link.
    LaunchedEffect(Unit) {
        if (pendingDeepLink != null) return@LaunchedEffect
        val token = restoreGate.beginExclusiveOperation()
        restoreReady = false
        val job = launch {
            val saved = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { sessionStore.load() }
            if (!restoreGate.isCurrent(token)) return@launch
            router.restore(saved.tab, saved.seriesStacks)
            val shouldRestorePlayer = !viewModel.coldStartSessionRestored &&
                !viewModel.hasActiveOrPendingFullscreen()
            // Set the guard after a successful suspend. If a configuration change cancels the
            // first restoration in flight, the new composition must still be allowed to retry it.
            if (shouldRestorePlayer) {
                saved.fullscreenPlayer?.let { viewModel.restoreSavedFullscreenSession(it) }
            }
            viewModel.coldStartSessionRestored = true
            if (restoreGate.completeIfCurrent(token)) {
                restoreReady = true
            }
        }
        restoreJob = job
    }

    // Deep links always claim exclusive ownership and cancel any in-flight session restoration first.
    LaunchedEffect(pendingDeepLink) {
        val link = pendingDeepLink ?: return@LaunchedEffect
        val token = restoreGate.beginExclusiveOperation()
        restoreReady = false
        restoreJob?.cancel()
        restoreJob = null
        viewModel.coldStartSessionRestored = true
        viewModel.cancelPendingFullscreenLoad()
        when (link) {
            is DeepLinkV2.OpenTab -> {
                if (fullscreenSession != null) viewModel.closeFullscreenPlayback(allowHandBackToFeed = false)
                router.openTabRoot(link.tab)
            }
            is DeepLinkV2.OpenSeries -> {
                if (fullscreenSession != null) viewModel.closeFullscreenPlayback(allowHandBackToFeed = false)
                router.openSeries(WorkCardV2(id = link.seriesId, title = "加载中…"))
            }
            is DeepLinkV2.PlaySeries -> {
                viewModel.playDeepLinkSeries(
                    seriesId = link.seriesId,
                    episodeIndexOverride = link.episodeNumber?.minus(1),
                )
            }
            is DeepLinkV2.Search -> {
                if (fullscreenSession != null) viewModel.closeFullscreenPlayback(allowHandBackToFeed = false)
                router.openTabRoot(UiAppTab.SEARCH)
                externalSearchQuery = link.query
            }
        }
        onDeepLinkConsumed()
        if (restoreGate.completeIfCurrent(token)) {
            restoreReady = true
        }
    }

    LaunchedEffect(restoreReady, router.tab, selectedCard?.hardKey, fullscreenSession?.logicalKey, playbackUiState.isPlaying) {
        if (!restoreReady || !sessionStore.canPersistNow()) return@LaunchedEffect
        sessionStore.saveDebounced(buildSessionSnapshot())
    }
    val chromeView = LocalView.current
    val darkChrome = fullscreenSession != null || (tab == MobileTabV2.FEED && selectedCard == null)
    val lightChromeSurface = !darkChrome && MaterialTheme.colorScheme.background.luminance() > 0.5f
    SideEffect {
        val window = (chromeView.context as? android.app.Activity)?.window
        if (window != null) {
            WindowInsetsControllerCompat(window, chromeView).apply {
                isAppearanceLightStatusBars = lightChromeSurface
                isAppearanceLightNavigationBars = lightChromeSurface
            }
        }
    }
    var detail by remember { mutableStateOf<WorkDetailV2?>(null) }
    var detailCardKey by remember { mutableStateOf("") }
    var seasons by remember { mutableStateOf<List<SeriesSeasonV2>>(emptyList()) }
    var detailLoading by remember { mutableStateOf(false) }
    var detailError by remember { mutableStateOf("") }
    var detailReloadKey by remember { androidx.compose.runtime.mutableIntStateOf(0) }

    LaunchedEffect(selectedCard?.hardKey, detailReloadKey) {
        viewModel.clearPlaybackError()
        val card = selectedCard
        if (card == null) {
            detail = null
            detailCardKey = ""
            seasons = emptyList()
            detailError = ""
            detailLoading = false
        } else {
            detailLoading = true
            detailError = ""
            try {
                detail = catalog.getSeriesDetailModel(card)
                detailCardKey = card.hardKey
                seasons = if (card.isAlbum) {
                    emptyList()
                } else try {
                    catalog.getSeriesSeasons(card.id)
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    emptyList()
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                detail = null
                detailCardKey = ""
                detailError = "详情加载失败（" + safeCatalogFailureSummary(error) + "）"
            } finally {
                detailLoading = false
            }
        }
    }

    BackHandler(enabled = !inPip && (fullscreenSession != null || router.canGoBack)) {
        when {
            fullscreenSession != null -> viewModel.closeFullscreenPlayback(
                allowHandBackToFeed = selectedCard == null && tab == MobileTabV2.FEED,
            )
            else -> {
                viewModel.cancelPendingFullscreenLoad()
                router.back()
            }
        }
    }

    val feedVisible = restoreReady && fullscreenSession == null && selectedCard == null && tab == MobileTabV2.FEED
    LaunchedEffect(feedVisible) { viewModel.onFeedVisibilityChanged(feedVisible) }

    Box(Modifier.fillMaxSize()) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0),
        bottomBar = {
            if (selectedCard == null) {
                val darkNavigationBar = tab == MobileTabV2.FEED
                val navItemColors = if (darkNavigationBar) {
                    NavigationBarItemDefaults.colors(
                        selectedIconColor = Color.White,
                        selectedTextColor = Color.White,
                        indicatorColor = Color.White.copy(alpha = 0.16f),
                        unselectedIconColor = Color.White.copy(alpha = 0.65f),
                        unselectedTextColor = Color.White.copy(alpha = 0.65f),
                    )
                } else NavigationBarItemDefaults.colors()
                NavigationBar(
                    containerColor = if (darkNavigationBar) Color(0xFF0B0B0D) else MaterialTheme.colorScheme.surface,
                    contentColor = if (darkNavigationBar) Color.White else MaterialTheme.colorScheme.onSurface,
                ) {
                    MobileTabV2.values().forEach { item ->
                        NavigationBarItem(
                            selected = tab == item,
                            onClick = {
                                if (fullscreenSession == null) viewModel.cancelPendingFullscreenLoad()
                                if (tab == item) router.reselect(routerTab(item)) else router.select(routerTab(item))
                            },
                            colors = navItemColors,
                            icon = {
                                val selected = tab == item
                                val image = when (item) {
                                    MobileTabV2.FEED -> if (selected) Icons.Filled.Home else Icons.Outlined.Home
                                    MobileTabV2.RANK -> if (selected) Icons.Filled.Leaderboard else Icons.Outlined.Leaderboard
                                    MobileTabV2.NEW -> if (selected) Icons.Filled.CalendarMonth else Icons.Outlined.CalendarMonth
                                    MobileTabV2.SEARCH -> if (selected) Icons.Filled.Search else Icons.Outlined.Search
                                    MobileTabV2.MINE -> if (selected) Icons.Filled.Star else Icons.Outlined.StarOutline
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
        Box(
            Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding())
                .consumeWindowInsets(innerPadding)
                .background(MaterialTheme.colorScheme.background),
        ) {
            when {
                selectedCard != null -> {
                    val card = selectedCard!!
                    val matchedDetail = detail?.takeIf { detailCardKey == card.hardKey }
                    when {
                        detailLoading || (matchedDetail == null && detailError.isBlank()) -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                        matchedDetail == null -> Column(
                            Modifier.align(Alignment.Center).padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(detailError.ifBlank { "详情暂不可用" }, color = MaterialTheme.colorScheme.onBackground)
                            Button(onClick = { detailReloadKey++ }) { Text("重试") }
                            Button(onClick = { router.back() }) { Text("返回") }
                        }
                        else -> SeriesScreenV2(
                            // Prefer resolved catalog data over placeholder deep-link/history cards.
                            card = matchedDetail.card,
                            detail = matchedDetail,
                            seasons = seasons,
                            record = records[matchedDetail.card.hardKey] ?: records[card.hardKey],
                            playbackError = feedState.playbackError,
                            onBack = {
                                if (fullscreenSession == null) viewModel.cancelPendingFullscreenLoad()
                                router.back()
                            },
                            onSelectSeason = { season ->
                                router.replaceTopSeries(WorkCardV2(
                                    id = season.seriesId,
                                    title = season.title,
                                    coverUrl = season.coverUrl,
                                    episodeCount = season.episodeCount,
                                    sourceId = matchedDetail.card.sourceId,
                                ))
                            },
                            onPlayEpisode = { index ->
                                val episode = matchedDetail.episodes.getOrNull(index)
                                if (episode != null) {
                                    val resolvedCard = matchedDetail.card
                                    val saved = records[resolvedCard.hardKey] ?: records[card.hardKey]
                                    val savedPosition = if (saved?.lastEpisodeId == episode.id) saved.positionMs else 0L
                                    val resume = safeResumePosition(savedPosition, episode.durationMs)
                                    viewModel.startFullscreenPlayback(resolvedCard, matchedDetail, index, resume)
                                }
                            },
                            onToggleFavorite = { viewModel.toggleFavorite(matchedDetail.card) },
                            onToggleFollowing = { viewModel.toggleFollowing(matchedDetail.card) },
                            onMarkWatched = { index, watched -> viewModel.toggleEpisodeWatched(matchedDetail.card, index, watched) },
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
                        seamlessFullscreenCardKey = fullscreenSession
                            ?.takeIf { it.seamlessFromFeed }
                            ?.feedCardKey,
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
                        externalSearchQuery = externalSearchQuery,
                        onExternalSearchConsumed = { externalSearchQuery = "" },
                    )
                    MobileTabV2.MINE -> MineScreenV2(
                        records = records,
                        history = libraryStore.searchHistory.collectAsState().value,
                        settings = playbackSettings,
                        ignoredKeys = libraryStore.notInterestedWorkIds.collectAsState().value,
                        libraryStore = libraryStore,
                        followUpStore = followUpStore,
                        followUpScanner = followUpScanner,
                        catalog = catalog,
                        viewModel = viewModel,
                        onOpenSeries = { router.openSeries(it) },
                        onCheckUpdate = onCheckUpdate,
                        handoffEnabled = handoffEnabled,
                        onHandoffEnabledChange = onHandoffEnabledChange,
                        diagnosticsEnabled = diagnosticsEnabled,
                        onDiagnosticsEnabledChange = onDiagnosticsEnabledChange,
                        crashDiagnosticsEnabled = crashDiagnosticsEnabled,
                        onCrashDiagnosticsEnabledChange = onCrashDiagnosticsEnabledChange,
                        diagnosticInboxRevision = diagnosticInboxRevision,
                        onCreateHandoffDiscovery = onCreateHandoffDiscovery,
                        themeMode = themeMode,
                        onThemeModeChange = onThemeModeChange,
                    )
                    }
                }
            }
    
    
        }
    }
    AnimatedVisibility(
        visible = fullscreenSession != null,
        modifier = Modifier.fillMaxSize(),
        enter = fadeIn(tween(150)),
        exit = fadeOut(tween(130)),
    ) {
        val activeSession = fullscreenSession
        if (activeSession != null) {
            FullscreenPlayerScreenV2(
                session = activeSession,
                viewModel = viewModel,
                catalog = catalog,
                handoffNetwork = handoffNetwork,
                playbackSettings = playbackSettings,
                danmakuEnabled = playbackSettings.danmakuEnabled,
                danmaku = feedState.danmaku,
                onClose = {
                    viewModel.closeFullscreenPlayback(
                        allowHandBackToFeed = selectedCard == null && tab == MobileTabV2.FEED,
                    )
                },
                onToggleDanmaku = viewModel::toggleDanmaku,
                onToggleAutoplay = viewModel::toggleFullscreenAutoplay,
                onCycleQuality = viewModel::cycleFullscreenQuality,
                onPlayEpisode = viewModel::playEpisodeFromFullscreen,
                onBuildDiagnostics = viewModel::buildDiagnosticsReport,
                onReadMediaProxyStatus = { gateway.mediaProxyStatusJson() },
                onCreateHandoffDiscovery = onCreateHandoffDiscovery,
                isFavorite = activeSession.card.hardKey in feedState.favoriteKeys,
                onToggleFavorite = { viewModel.toggleFavorite(activeSession.card) },
                onOpenSeries = {
                    router.openSeries(activeSession.card)
                    viewModel.closeFullscreenPlayback(allowHandBackToFeed = false)
                },
                onCheckUpdate = onCheckUpdate,
                watchedEpisodeIndices = records[activeSession.card.hardKey]?.watchedEpisodeIndices.orEmpty(),
                inPip = inPip,
                onEnterPip = onEnterPip,
            )
        }
    }
    if (!inPip && followUpNotices.isNotEmpty()) {
        val visibleNotices = followUpNotices.take(5)
        val dismissAll = { uiScope.launch { followUpStore.dismissNotices(followUpNotices.map { it.key }) } }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { dismissAll() },
            title = {
                Text(
                    if (followUpNotices.size == 1) "追更有新消息"
                    else "追更有新消息（${followUpNotices.size} 项）",
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    visibleNotices.forEach { notice ->
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(notice.title, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                            Text(notice.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (followUpNotices.size > visibleNotices.size) {
                        Text("另有 ${followUpNotices.size - visibleNotices.size} 项变化", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    val first = visibleNotices.firstOrNull()
                    dismissAll()
                    if (first != null) {
                        if (fullscreenSession != null) viewModel.closeFullscreenPlayback(allowHandBackToFeed = false)
                        router.openSeries(WorkCardV2(id = first.targetSeriesId, title = first.title, coverUrl = first.coverUrl, sourceId = first.sourceId))
                    }
                }) { Text("查看剧集") }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { dismissAll() }) { Text("知道了") } },
        )
    }
}
}

private fun safeResumePosition(savedPositionMs: Long, durationMs: Long): Long =
    if (savedPositionMs > 5_000L && (durationMs <= 0L || savedPositionMs < durationMs - 10_000L))
        (savedPositionMs - 3_000L).coerceAtLeast(0L) else 0L
