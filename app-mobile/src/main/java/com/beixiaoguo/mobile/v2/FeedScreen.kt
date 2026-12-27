package com.beixiaoguo.mobile.v2

import android.net.Uri
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.beixiaoguo.domain.v2.DanmakuMessageV2
import com.beixiaoguo.domain.v2.WorkCardV2
import com.beixiaoguo.player.v2.PlaybackPosition
import com.beixiaoguo.player.v2.SmoothDanmakuLayer
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToLong

@Composable
fun FeedScreen(
    viewModel: FeedViewModel,
    onCheckUpdate: () -> Unit = {},
    onOpenSeries: (WorkCardV2) -> Unit = {},
    onOpenFullscreen: (WorkCardV2) -> Unit = {},
) {
    val state by viewModel.state.collectAsState()
    val playbackState by viewModel.playbackUiState.collectAsState()
    val pagerState = rememberPagerState(
        initialPage = state.currentIndex.coerceIn(0, (state.cards.size - 1).coerceAtLeast(0)),
        pageCount = { state.cards.size },
    )
    var pagerRestored by remember { mutableStateOf(false) }

    LaunchedEffect(state.cards.firstOrNull()?.hardKey, state.cards.size) {
        pagerRestored = false
        if (state.cards.isNotEmpty()) {
            val target = state.currentIndex.coerceIn(0, state.cards.lastIndex)
            if (pagerState.currentPage != target) pagerState.scrollToPage(target)
            pagerRestored = true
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
                Button(onClick = viewModel::refresh) { Text("重试") }
            }
            else -> {
                VerticalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    beyondViewportPageCount = 1,
                    key = { page -> state.cards.getOrNull(page)?.hardKey ?: "stale-$page" },
                ) { page ->
                    val card = state.cards.getOrNull(page) ?: return@VerticalPager
                    val isCurrent = page == pagerState.settledPage
                    val isNext = page == pagerState.settledPage + 1
                    val snapshot = state.playerSnapshot
                    val firstFrameRendered =
                        (isCurrent && snapshot.activeKey == card.hardKey && snapshot.activeFirstFrameRendered) ||
                        (isNext && snapshot.warmupKey == card.hardKey && snapshot.warmupFirstFrameRendered)
                    val videoWidth = when {
                        isCurrent && snapshot.activeKey == card.hardKey -> snapshot.activeVideoWidth
                        isNext && snapshot.warmupKey == card.hardKey -> snapshot.warmupVideoWidth
                        else -> 0
                    }
                    val videoHeight = when {
                        isCurrent && snapshot.activeKey == card.hardKey -> snapshot.activeVideoHeight
                        isNext && snapshot.warmupKey == card.hardKey -> snapshot.warmupVideoHeight
                        else -> 0
                    }
                    val playingCard = isCurrent && playbackState.isPlaying && snapshot.activeKey == card.hardKey
                    FeedVideoPage(
                        card = card,
                        isCurrent = isCurrent,
                        isNext = isNext,
                        firstFrameRendered = firstFrameRendered,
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
                        onSwitchQuality = viewModel::cycleQuality,
                        onToggleFavorite = { viewModel.toggleFavorite(card) },
                        onToggleFollowing = { viewModel.toggleFollowing(card) },
                        onOpenSeries = { onOpenSeries(card) },
                        onOpenFullscreen = { onOpenFullscreen(card) },
                        onNotInterested = { viewModel.markNotInterested(card) },
                        onSeek = viewModel::seekFeed,
                        onScrubbing = viewModel::setFeedScrubbing,
                        onPositionNow = viewModel::currentPlaybackPositionMs,
                        onTexture = { view -> viewModel.onTextureAvailable(card, view, isCurrent, isNext) },
                        onTextureReleased = { view -> viewModel.onTextureReleased(card, view) },
                        onTogglePlayback = viewModel::togglePlayback,
                        onRetry = viewModel::retrySelected,
                    )
                }
                Column(
                    modifier = Modifier.align(Alignment.TopStart).padding(top = 32.dp, start = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("贝小果 V2", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text("Rust Core ABI v2 · 双核预热", color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
                }
                Row(
                    modifier = Modifier.align(Alignment.TopEnd).padding(top = 28.dp, end = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(onClick = onCheckUpdate) { Text("更新", fontSize = 11.sp) }
                    Button(onClick = viewModel::loadDifferentBatch) { Text("换一批", fontSize = 11.sp) }
                    Button(onClick = viewModel::refresh) { Text("刷新", fontSize = 11.sp) }
                }
                Row(
                    modifier = Modifier.align(Alignment.TopStart).padding(top = 74.dp, start = 8.dp, end = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    listOf("推荐", "真人剧", "漫剧", "找剧").forEach { channel ->
                        Button(onClick = { viewModel.setChannel(channel) }, modifier = Modifier.weight(1f)) {
                            Text(if (state.selectedChannel == channel) "• " + channel else channel, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FeedVideoPage(
    card: WorkCardV2,
    isCurrent: Boolean,
    isNext: Boolean,
    firstFrameRendered: Boolean,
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
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (isCurrent || isNext) {
            val videoModifier = if (videoAspectRatio != null && videoAspectRatio > 0f) {
                Modifier.align(Alignment.Center).aspectRatio(
                    videoAspectRatio,
                    matchHeightConstraintsFirst = videoAspectRatio < 1f,
                )
            } else {
                Modifier.fillMaxSize()
            }
            AndroidView(
                factory = { context -> TextureView(context).apply { isOpaque = true } },
                modifier = videoModifier,
                update = onTexture,
                onRelease = onTextureReleased,
            )
        }
        if (coverUrl.isNotBlank() && !firstFrameRendered) {
            AsyncImage(
                model = coverUrl,
                contentDescription = card.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (isCurrent && danmakuEnabled && danmaku.isNotEmpty()) {
            SmoothDanmakuLayer(
                messages = danmaku,
                enabled = true,
                isPlaying = isPlaying,
                positionMsProvider = onPositionNow,
                modifier = Modifier.fillMaxSize(),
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
            Text(
                card.title,
                color = Color.White,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                card.episodeCount.takeIf { it > 0 }?.let { "全" + it + "集" } ?: "短剧",
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 14.sp,
            )
            if (playbackError.isNotBlank()) {
                Text(playbackError, color = Color(0xFFFFB4AB), fontSize = 13.sp)
                Button(onClick = onRetry) { Text("重试播放") }
            }
        }
        if (isCurrent) {
            FeedSeekBarOverlay(
                positionFlow = positionFlow,
                onSeek = onSeek,
                onScrubbing = onScrubbing,
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = 6.dp),
            )
        }
        if (isCurrent) {
            Column(
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 7.dp, bottom = 72.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (availableVariants.size > 1) {
                    Button(
                        onClick = onSwitchQuality,
                        modifier = Modifier.size(width = 88.dp, height = 44.dp),
                    ) {
                        Text(
                            selectedVariantLabel.substringBefore(" · ").ifBlank { "画质" },
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Button(onClick = onOpenFullscreen, modifier = Modifier.size(width = 80.dp, height = 40.dp)) {
                    Text("正片全屏", fontSize = 10.sp)
                }
                Button(onClick = onOpenSeries, modifier = Modifier.size(width = 80.dp, height = 40.dp)) {
                    Text("选集详情", fontSize = 10.sp)
                }
                Button(onClick = onToggleFollowing, modifier = Modifier.size(width = 80.dp, height = 40.dp)) {
                    Text(if (isFollowing) "已追更" else "追更", fontSize = 10.sp)
                }
                Button(onClick = onToggleFavorite, modifier = Modifier.size(width = 80.dp, height = 40.dp)) {
                    Text(if (isFavorite) "已收藏" else "收藏", fontSize = 10.sp)
                }
                Button(onClick = onNotInterested, modifier = Modifier.size(width = 80.dp, height = 40.dp)) {
                    Text("不感兴趣", fontSize = 10.sp)
                }
                Button(onClick = onTogglePlayback, modifier = Modifier.size(width = 80.dp, height = 40.dp)) {
                    Text(if (isPlaying) "暂停" else "播放", fontSize = 10.sp)
                }
            }
        }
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
    onSeek: (Long) -> Unit,
    onScrubbing: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val position by positionFlow.collectAsState()
    if (position.durationMs <= 0L) return
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(0.dp)) {
        Slider(
            value = (position.positionMs.toFloat() / position.durationMs.toFloat()).coerceIn(0f, 1f),
            onValueChange = { fraction ->
                onScrubbing(true)
                onSeek((position.durationMs.toDouble() * fraction.toDouble()).roundToLong())
            },
            onValueChangeFinished = { onScrubbing(false) },
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            formatFeedPosition(position.positionMs) + " / " + formatFeedPosition(position.durationMs),
            color = Color.White.copy(alpha = 0.85f),
            fontSize = 10.sp,
            modifier = Modifier.align(Alignment.End),
        )
    }
}
