package com.beixiaoguo.mobile.v2

import com.beixiaoguo.mobile.v2.ui.FilterChipPill
import com.beixiaoguo.mobile.v2.ui.PlayerTheme
import android.os.SystemClock

import android.graphics.Bitmap
import android.net.Uri
import android.view.TextureView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material.icons.outlined.ThumbDownOffAlt
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.media3.common.Player
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.beixiaoguo.domain.v2.DanmakuMessageV2
import com.beixiaoguo.domain.v2.WorkCardV2
import com.beixiaoguo.player.v2.PlaybackPosition
import com.beixiaoguo.player.v2.PlaybackStatus
import com.beixiaoguo.player.v2.SmoothDanmakuLayer
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToLong

@Composable
fun FeedScreen(
    viewModel: FeedViewModel,
    onCheckUpdate: () -> Unit = {},
    onOpenSeries: (WorkCardV2) -> Unit = {},
    onOpenFullscreen: (WorkCardV2) -> Unit = {},
    seamlessFullscreenCardKey: String? = null,
) {
    val state by viewModel.state.collectAsState()
    val playbackState by viewModel.playbackUiState.collectAsState()
    val pagerState = rememberPagerState(
        initialPage = state.currentIndex.coerceIn(0, (state.cards.size - 1).coerceAtLeast(0)),
        pageCount = { state.cards.size },
    )
    var pagerRestored by remember { mutableStateOf(false) }
    var resumeAfterFeedScrub by remember { mutableStateOf(false) }
    var feedScrubbing by remember { mutableStateOf(false) }

    LaunchedEffect(state.selectedChannel, state.listRevision) {
        pagerRestored = false
        if (state.cards.isNotEmpty()) {
            val target = state.currentIndex.coerceIn(0, state.cards.lastIndex)
            if (pagerState.currentPage != target) pagerState.scrollToPage(target)
            pagerRestored = true
        }
    }
    LaunchedEffect(state.cards.size) {
        if (state.cards.isNotEmpty() && pagerState.currentPage >= state.cards.size) {
            pagerState.scrollToPage(state.cards.lastIndex)
        }
    }
    LaunchedEffect(pagerState.settledPage, state.cards.size, pagerRestored) {
        if (pagerRestored && state.cards.isNotEmpty() && pagerState.settledPage != state.currentIndex) {
            viewModel.onPageSettled(pagerState.settledPage)
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when {
            state.loading && state.cards.isEmpty() -> Text(
                "正在加载推荐…",
                modifier = Modifier.align(Alignment.Center),
                color = Color.White,
            )
            state.cards.isEmpty() -> Column(
                modifier = Modifier.align(Alignment.Center).padding(28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(state.error.ifBlank { "暂时没有内容" }, color = Color.White)
                Button(onClick = { viewModel.refresh(resetPool = true) }) { Text("重置网络并重试") }
            }
            else -> {
                VerticalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    userScrollEnabled = seamlessFullscreenCardKey == null,
                    beyondViewportPageCount = 1,
                    key = { page -> state.cards.getOrNull(page)?.hardKey ?: "stale-$page" },
                ) { page ->
                    val card = state.cards.getOrNull(page) ?: return@VerticalPager
                    val isCurrent = page == pagerState.settledPage
                    val isNext = page == pagerState.settledPage + 1
                    val snapshot = state.playerSnapshot
                    val seamlessActiveForCard = isCurrent && seamlessFullscreenCardKey == card.hardKey
                    val ownsActiveSlot = isCurrent && (
                        snapshot.activeKey == card.hardKey ||
                            (seamlessActiveForCard && snapshot.activeKey.startsWith("mobile:${card.hardKey}#"))
                    )
                    val ownsWarmupSlot = snapshot.warmupKey == card.hardKey
                    val firstFrameRendered =
                        (ownsActiveSlot && snapshot.activeFirstFrameRendered) ||
                        (ownsWarmupSlot && snapshot.warmupFirstFrameRendered)
                    val isMediaReady =
                        (ownsActiveSlot && snapshot.activeState == Player.STATE_READY) ||
                        (ownsWarmupSlot && snapshot.warmupState == Player.STATE_READY) ||
                        viewModel.hasCachedFeedStartBytes(card.hardKey)
                    val shouldMountTexture = kotlin.math.abs(page - pagerState.settledPage) <= 1
                    val videoWidth = when {
                        ownsActiveSlot -> snapshot.activeVideoWidth
                        ownsWarmupSlot -> snapshot.warmupVideoWidth
                        else -> 0
                    }
                    val videoHeight = when {
                        ownsActiveSlot -> snapshot.activeVideoHeight
                        ownsWarmupSlot -> snapshot.warmupVideoHeight
                        else -> 0
                    }
                    val playingCard = ownsActiveSlot &&
                        (playbackState.isPlaying || playbackState.status == PlaybackStatus.BUFFERING)
                    val showPausedPlayButton = shouldShowFeedPausedPlayButtonV2(
                        ownsActiveSlot = ownsActiveSlot,
                        activePlayWhenReady = snapshot.activePlayWhenReady,
                        playbackStatus = playbackState.status,
                        activeState = snapshot.activeState,
                        firstFrameRendered = firstFrameRendered,
                        isFeedScrubbing = feedScrubbing,
                    )
                    FeedVideoPage(
                        card = card,
                        isCurrent = isCurrent,
                        isNext = isNext,
                        hideFeedChrome = seamlessActiveForCard,
                        firstFrameRendered = firstFrameRendered,
                        isMediaReady = isMediaReady,
                        shouldMountTexture = shouldMountTexture,
                        videoAspectRatio = if (videoWidth > 0 && videoHeight > 0) videoWidth.toFloat() / videoHeight.toFloat() else null,
                        playbackError = if (isCurrent) state.playbackError.ifBlank { snapshot.activeErrorClass } else "",
                        isFavorite = card.hardKey in state.favoriteKeys,
                        isFollowing = card.hardKey in state.followingKeys,
                        availableVariants = state.availableVariants,
                        selectedVariantLabel = state.selectedVariantLabel,
                        danmaku = state.danmaku,
                        danmakuEnabled = state.playbackSettings.danmakuEnabled,
                        positionFlow = viewModel.position,
                        isPlaying = playingCard,
                        showPausedPlayButton = showPausedPlayButton,
                        onSwitchQuality = viewModel::cycleQuality,
                        onToggleFavorite = { viewModel.toggleFavorite(card) },
                        onToggleFollowing = { viewModel.toggleFollowing(card) },
                        onOpenSeries = { onOpenSeries(card) },
                        onOpenFullscreen = { onOpenFullscreen(card) },
                        onNotInterested = { viewModel.markNotInterested(card) },
                        onSeek = viewModel::seekFeed,
                        onScrubbing = { scrubbing ->
                            feedScrubbing = scrubbing
                             if (scrubbing) {
                                 resumeAfterFeedScrub = viewModel.playbackUiState.value.isPlaying
                                 viewModel.setFeedScrubbing(true)
                                 if (resumeAfterFeedScrub) viewModel.pauseFeedPlayback()
                             } else {
                                 viewModel.setFeedScrubbing(false)
                                 if (resumeAfterFeedScrub) viewModel.resumeFeedPlayback()
                                 resumeAfterFeedScrub = false
                             }
                         },
                        onPositionNow = viewModel::currentPlaybackPositionMs,
                        onTexture = { view -> viewModel.onTextureAvailable(card, view, isCurrent, isNext) },
                        onTextureReleased = { view -> viewModel.onTextureReleased(card, view) },
                        onTogglePlayback = viewModel::togglePlayback,
                        onRetry = viewModel::retrySelected,
                    )
                }
                PlayerTheme {
                AnimatedVisibility(
                    visible = seamlessFullscreenCardKey == null,
                    enter = fadeIn(tween(140)),
                    exit = fadeOut(tween(120)),
                    modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(top = 4.dp, start = 10.dp, end = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        androidx.compose.foundation.lazy.LazyRow(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            items(listOf("推荐", "真人剧", "漫剧", "找剧"), key = { it }) { channel ->
                                FilterChipPill(channel, state.selectedChannel == channel) {
                                    viewModel.setChannel(channel)
                                }
                            }
                        }
                        TextButton(
                            onClick = viewModel::loadDifferentBatch,
                            colors = androidx.compose.material3.ButtonDefaults.textButtonColors(contentColor = Color.White),
                        ) { Text("换一批") }
                    }
                }
                }
            }
        }
    }
}

internal fun shouldShowFeedCoverV2(
    coverAvailable: Boolean,
    firstFrameRendered: Boolean,
    hasEverRenderedFirstFrame: Boolean,
    hideFeedChrome: Boolean,
    isMediaReady: Boolean = false,
    mediaReadyGraceElapsed: Boolean = true,
): Boolean = coverAvailable && !firstFrameRendered && !hasEverRenderedFirstFrame &&
    !hideFeedChrome && (!isMediaReady || mediaReadyGraceElapsed)

internal fun shouldShowFeedPausedPlayButtonV2(
    ownsActiveSlot: Boolean,
    activePlayWhenReady: Boolean,
    playbackStatus: PlaybackStatus,
    activeState: Int,
    firstFrameRendered: Boolean,
    isFeedScrubbing: Boolean,
): Boolean = ownsActiveSlot &&
    !activePlayWhenReady &&
    playbackStatus == PlaybackStatus.PAUSED &&
    activeState != Player.STATE_IDLE &&
    firstFrameRendered &&
    !isFeedScrubbing

@Composable
private fun FeedVideoPage(
    card: WorkCardV2,
    isCurrent: Boolean,
    isNext: Boolean,
    hideFeedChrome: Boolean,
    firstFrameRendered: Boolean,
    isMediaReady: Boolean,
    shouldMountTexture: Boolean,
    videoAspectRatio: Float?,
    playbackError: String,
    isFavorite: Boolean,
    isFollowing: Boolean,
    availableVariants: List<String>,
    selectedVariantLabel: String,
    danmaku: List<DanmakuMessageV2>,
    danmakuEnabled: Boolean,
    positionFlow: StateFlow<PlaybackPosition>,
    isPlaying: Boolean,
    showPausedPlayButton: Boolean,
    onSwitchQuality: () -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleFollowing: () -> Unit,
    onOpenSeries: () -> Unit,
    onOpenFullscreen: () -> Unit,
    onNotInterested: () -> Unit,
    onTexture: (TextureView) -> Unit,
    onTextureReleased: (TextureView) -> Unit,
    onTogglePlayback: () -> Unit,
    onRetry: () -> Unit,
    onSeek: (Long) -> Unit,
    onScrubbing: (Boolean) -> Unit,
    onPositionNow: () -> Long,
) {
    val coverUrl = remember(card.coverUrl) { secureArtworkUrl(card.coverUrl) }
    val context = LocalContext.current
    val screenConfiguration = LocalConfiguration.current
    val isLandscape = screenConfiguration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val coverRequest = remember(card.hardKey, coverUrl) {
        ImageRequest.Builder(context).data(coverUrl).crossfade(false).build()
    }
    var hasEverRenderedFirstFrame by remember(card.hardKey) { mutableStateOf(firstFrameRendered) }
    SideEffect {
        if (firstFrameRendered) hasEverRenderedFirstFrame = true
    }
    var mediaReadyGraceElapsed by remember(card.hardKey) { mutableStateOf(false) }
    LaunchedEffect(card.hardKey, isMediaReady, firstFrameRendered) {
        if (!isMediaReady || firstFrameRendered) {
            mediaReadyGraceElapsed = true
        } else {
            mediaReadyGraceElapsed = false
            delay(180L)
            mediaReadyGraceElapsed = true
        }
    }
    var activeTextureView by remember(card.hardKey) { mutableStateOf<TextureView?>(null) }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (shouldMountTexture) {
            val videoModifier = if (videoAspectRatio != null && videoAspectRatio > 0f) {
                Modifier.align(Alignment.Center).aspectRatio(
                    videoAspectRatio,
                    matchHeightConstraintsFirst = videoAspectRatio < 1f,
                )
            } else {
                Modifier.fillMaxSize()
            }
            AndroidView(
                factory = { context -> TextureView(context).apply { isOpaque = true; activeTextureView = this } },
                modifier = videoModifier,
                update = { texture ->
                    activeTextureView = texture
                    onTexture(texture)
                },
                onRelease = { texture ->
                    if (activeTextureView === texture) activeTextureView = null
                    onTextureReleased(texture)
                },
            )
        }
        if (shouldShowFeedCoverV2(
                coverAvailable = coverUrl.isNotBlank(),
                firstFrameRendered = firstFrameRendered,
                hasEverRenderedFirstFrame = hasEverRenderedFirstFrame,
                hideFeedChrome = hideFeedChrome,
                isMediaReady = isMediaReady,
                mediaReadyGraceElapsed = mediaReadyGraceElapsed,
            )) {
            AsyncImage(
                model = coverRequest,
                contentDescription = card.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            Modifier.fillMaxSize().pointerInput(isCurrent) {
                detectTapGestures(onTap = { if (isCurrent) onTogglePlayback() })
            }
        )
        AnimatedVisibility(
            visible = !hideFeedChrome,
            enter = fadeIn(tween(140)),
            exit = fadeOut(tween(120)),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(Modifier.fillMaxSize()) {
            if (showPausedPlayButton) {
                Surface(
                    onClick = onTogglePlayback,
                    modifier = Modifier.align(Alignment.Center).size(72.dp),
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.55f),
                    contentColor = Color.White,
                ) { Box(contentAlignment = Alignment.Center) { Icon(Icons.Filled.PlayArrow, contentDescription = "播放", modifier = Modifier.size(42.dp)) } }
            }
            var delayedLoading by remember(card.hardKey) { mutableStateOf(false) }
            LaunchedEffect(isCurrent, firstFrameRendered, isPlaying, card.hardKey) {
                delayedLoading = false
                if (isCurrent && isPlaying && !firstFrameRendered) {
                    delay(350L)
                    delayedLoading = isCurrent && !firstFrameRendered
                }
            }
            if (isCurrent && delayedLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center).size(34.dp),
                    color = Color.White,
                    strokeWidth = 2.dp,
                )
            }
            if (isCurrent && danmakuEnabled && danmaku.isNotEmpty()) {
                SmoothDanmakuLayer(
                    messages = danmaku,
                    enabled = true,
                    isPlaying = isPlaying,
                    positionMsProvider = onPositionNow,
                    modifier = Modifier.fillMaxSize().padding(top = MobileDanmakuLayoutV2.topInsetDp(isLandscape).dp),
                    laneCount = 5,
                    fontSize = 16.sp,
                )
            }
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.54f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.88f),
                    )
                )
            )
            Column(
                modifier = Modifier.align(Alignment.BottomStart).padding(start = 16.dp, end = 90.dp, bottom = 76.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    onClick = onOpenFullscreen,
                    shape = RoundedCornerShape(18.dp),
                    color = Color.White.copy(alpha = 0.16f),
                    contentColor = Color.White,
                ) {
                    Text(card.episodeCount.takeIf { it > 0 }?.let { "全" + it + "集 · 点击进入正文 ›" } ?: "点击进入正文 ›",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp), fontSize = 12.sp)
                }
                Text(
                    card.title,
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable(onClick = onOpenSeries),
                )
                if (card.description.isNotBlank()) Text(
                    card.description, color = Color.White.copy(alpha = 0.86f), fontSize = 12.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                if (playbackError.isNotBlank()) {
                    Text(playbackError, color = Color(0xFFFFB4AB), fontSize = 13.sp)
                    Button(onClick = onRetry) { Text("重试播放") }
                }
            }
            if (isCurrent) {
                FeedSeekBarOverlay(
                    positionFlow = positionFlow,
                    textureView = activeTextureView,
                    videoAspectRatio = videoAspectRatio,
                    onSeek = onSeek,
                    onScrubbing = onScrubbing,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (isCurrent) {
                Column(
                    modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    FeedCircleActionV2(Icons.Filled.Fullscreen, "正片", false, onOpenFullscreen)
                    FeedCircleActionV2(Icons.Filled.GridView, "选集", false, onOpenSeries)
                    FeedCircleActionV2(
                        if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                        if (isFavorite) "已收藏" else "收藏", isFavorite, onToggleFavorite,
                        selectedTint = Color(0xFFFFD54F),
                    )
                    FeedCircleActionV2(
                        if (isFollowing) Icons.Filled.NotificationsActive else Icons.Outlined.NotificationsNone,
                        if (isFollowing) "已追更" else "追更", isFollowing, onToggleFollowing,
                        selectedTint = Color(0xFF7CC24A),
                    )
                    FeedCircleActionV2(Icons.Outlined.ThumbDownOffAlt, "不看", false, onNotInterested)
                }
            }
            }
        }
    }
}

@Composable
private fun FeedCircleActionV2(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    selectedTint: Color = Color.White,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Surface(
            onClick = onClick,
            modifier = Modifier.size(44.dp),
            shape = CircleShape,
            color = Color.Black.copy(alpha = 0.48f),
            contentColor = if (selected) selectedTint else Color.White,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = label, modifier = Modifier.size(23.dp),
                    tint = if (selected) selectedTint else Color.White)
            }
        }
        Text(label, color = Color.White, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun formatFeedPosition(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L) / 1000L).toInt()
    return "%02d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}

internal fun secureArtworkUrl(raw: String): String {
    val uri = runCatching { Uri.parse(raw.trim()) }.getOrNull() ?: return ""
    return when (uri.scheme?.lowercase()) {
        "https" -> raw
        "http" -> runCatching { uri.buildUpon().scheme("https").build().toString() }.getOrDefault("")
        else -> ""
    }
}


/** High-frequency position is collected only by this tiny overlay, not by the pager/page tree. */
@Composable
private fun FeedSeekBarOverlay(
    positionFlow: StateFlow<PlaybackPosition>,
    textureView: TextureView?,
    videoAspectRatio: Float?,
    onSeek: (Long) -> Unit,
    onScrubbing: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val position by positionFlow.collectAsState()
    if (position.durationMs <= 0L) return
    val scope = rememberCoroutineScope()
    val latestPosition by androidx.compose.runtime.rememberUpdatedState(position)
    val latestTextureView by androidx.compose.runtime.rememberUpdatedState(textureView)
    val latestOnSeek by androidx.compose.runtime.rememberUpdatedState(onSeek)
    val latestOnScrubbing by androidx.compose.runtime.rememberUpdatedState(onScrubbing)
    var dragging by remember { mutableStateOf(false) }
    var previewPositionMs by remember(position.durationMs) { mutableStateOf(position.positionMs) }
    var dragStartMs by remember(position.durationMs) { mutableStateOf(position.positionMs) }
    var lastSeekElapsedMs by remember { mutableStateOf(0L) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var previewJob by remember { mutableStateOf<Job?>(null) }
    val latestDragging by androidx.compose.runtime.rememberUpdatedState(dragging)
    val activePreviewBitmap = previewBitmap?.takeIf { !it.isRecycled }
    val portrait = videoAspectRatio?.let { it in 0.05f..0.99f } ?: true
    val previewWidthPx = if (portrait) 144 else 192
    val previewHeightPx = if (portrait) 256 else 108
    val latestCaptureSize by androidx.compose.runtime.rememberUpdatedState(previewWidthPx to previewHeightPx)

    DisposableEffect(Unit) {
        onDispose {
            previewJob?.cancel()
            previewBitmap = null
            if (latestDragging) latestOnScrubbing(false)
        }
    }

    fun seekAt(x: Float, width: Float, force: Boolean = false) {
        if (width <= 0f) return
        val target = (latestPosition.durationMs.toDouble() * (x / width).coerceIn(0f, 1f)).roundToLong()
            .coerceIn(0L, latestPosition.durationMs)
        previewPositionMs = target
        val now = SystemClock.elapsedRealtime()
        if (force || now - lastSeekElapsedMs >= 140L) {
            lastSeekElapsedMs = now
            latestOnSeek(target)
        }
        previewJob?.cancel()
        val activeTexture = latestTextureView
        if (dragging && activeTexture != null && activeTexture.isAvailable) {
            val (capW, capH) = latestCaptureSize
            previewJob = scope.launch {
                delay(120L)
                val bitmap = runCatching { activeTexture.getBitmap(capW, capH) }.getOrNull()
                if (dragging && bitmap != null) previewBitmap = bitmap else bitmap?.recycle()
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Canvas(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(20.dp)
                .padding(start = 12.dp, end = 12.dp, bottom = 6.dp)
                .pointerInput(position.durationMs) {
                    detectTapGestures { offset -> seekAt(offset.x, size.width.toFloat(), force = true) }
                }
                .pointerInput(position.durationMs) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            dragging = true
                            dragStartMs = latestPosition.positionMs
                            lastSeekElapsedMs = 0L
                            previewPositionMs = dragStartMs
                            latestOnScrubbing(true)
                            seekAt(offset.x, size.width.toFloat(), force = true)
                        },
                        onDragEnd = {
                            latestOnSeek(previewPositionMs)
                            dragging = false
                            latestOnScrubbing(false)
                            previewJob?.cancel()
                            previewBitmap = null
                        },
                        onDragCancel = {
                            latestOnSeek(dragStartMs)
                            previewPositionMs = dragStartMs
                            dragging = false
                            latestOnScrubbing(false)
                            previewJob?.cancel()
                            previewBitmap = null
                        },
                    ) { change, _ ->
                        seekAt(change.position.x, size.width.toFloat())
                        change.consume()
                    }
                },
        ) {
            val shownMs = if (dragging) previewPositionMs else position.positionMs
            val fraction = (shownMs.toFloat() / position.durationMs.toFloat()).coerceIn(0f, 1f)
            val y = size.height / 2f
            val progress = size.width * fraction
            drawLine(Color.White.copy(alpha = 0.74f), Offset(0f, y), Offset(size.width, y), strokeWidth = 2.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
            if (progress > 0f) {
                drawLine(if (dragging) Color(0xFFFF5252) else Color.White, Offset(0f, y), Offset(progress, y),
                    strokeWidth = 2.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
            }
        }
        if (dragging) {
            Surface(
                modifier = Modifier.align(Alignment.Center),
                shape = RoundedCornerShape(10.dp),
                color = Color.Black.copy(alpha = 0.92f),
                contentColor = Color.White,
                shadowElevation = 10.dp,
            ) {
                Column(
                    Modifier.width(if (portrait) 132.dp else 216.dp).padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (activePreviewBitmap != null) {
                        Image(
                            bitmap = activePreviewBitmap.asImageBitmap(),
                            contentDescription = "拖动预览帧",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth().height(if (portrait) 220.dp else 122.dp)
                                .clip(RoundedCornerShape(6.dp)),
                        )
                    } else {
                        Box(Modifier.fillMaxWidth().height(if (portrait) 220.dp else 122.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
                        }
                    }
                    val delta = previewPositionMs - dragStartMs
                    val deltaText = if (delta >= 0L) "+${formatFeedPosition(delta)}" else "-${formatFeedPosition(-delta)}"
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(formatFeedPosition(previewPositionMs), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        Text(deltaText, fontSize = 11.sp, color = Color(0xFFFF5252))
                    }
                    Canvas(Modifier.fillMaxWidth().height(3.dp)) {
                        drawLine(Color.White.copy(alpha = 0.26f), Offset(0f, size.height / 2), Offset(size.width, size.height / 2), strokeWidth = size.height)
                        val fraction = (previewPositionMs.toFloat() / position.durationMs.toFloat()).coerceIn(0f, 1f)
                        if (fraction > 0f) drawLine(Color(0xFFFF5252), Offset(0f, size.height / 2), Offset(size.width * fraction, size.height / 2), strokeWidth = size.height)
                    }
                }
            }
        }
    }
}
