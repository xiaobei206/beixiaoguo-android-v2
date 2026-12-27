package com.beixiaoguo.tv.v2

import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.beixiaoguo.domain.v2.WorkCardV2

@Composable
fun TvScreen(viewModel: TvViewModel) {
    val state by viewModel.state.collectAsState()
    val playerSnapshot by viewModel.playerSnapshot.collectAsState()
    val videoAspectRatio = if (playerSnapshot.activeVideoWidth > 0 && playerSnapshot.activeVideoHeight > 0) {
        playerSnapshot.activeVideoWidth.toFloat() / playerSnapshot.activeVideoHeight.toFloat()
    } else null
    MaterialTheme {
        Row(
            modifier = Modifier.fillMaxSize().background(Color(0xFF101114)).padding(20.dp),
            horizontalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            Column(modifier = Modifier.weight(1.2f).fillMaxHeight()) {
                Text("贝小果 TV V2", color = Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                Box(
                    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black, RoundedCornerShape(8.dp)),
                ) {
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
                        update = viewModel::attachTexture,
                        onRelease = viewModel::detachTexture,
                    )
                    TvDanmakuLayer(
                        messages = state.danmaku,
                        positionMsProvider = viewModel::currentPlaybackPositionMs,
                        isPlaying = state.playing,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (!state.playing) {
                        Text(
                            state.playbackError.ifBlank { "选择短剧后开始播放" },
                            modifier = Modifier.align(Alignment.Center).background(Color.Black.copy(alpha = 0.58f)).padding(12.dp),
                            color = Color.White,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = viewModel::togglePlayback) { Text(if (state.playing) "暂停" else "播放") }
                    Button(onClick = viewModel::playPrevious, enabled = state.selectedEpisodeIndex > 0) { Text("上一集") }
                    Button(onClick = viewModel::playNext, enabled = state.detail?.episodes?.let { state.selectedEpisodeIndex in 0 until it.lastIndex } == true) { Text("下一集") }
                    Button(onClick = viewModel::toggleAutoNext) { Text(if (state.autoPlayNext) "自动连播：开" else "自动连播：关") }
                    if (state.availableVariants.size > 1) {
                        Button(onClick = viewModel::cycleQuality) {
                            Text(state.selectedVariantLabel.substringBefore(" · ").ifBlank { "画质" })
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(listOf(0.5f, 1f, 1.25f, 1.5f, 2f, 2.5f, 3f, 4f, 5f)) { speed ->
                        Button(onClick = { viewModel.setSpeed(speed) }) {
                            Text(if (state.speed == speed) "✓ " + speed + "x" else speed.toString() + "x")
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    state.selectedCard?.title ?: "尚未选择短剧",
                    color = Color.White,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    state.detail?.synopsis.orEmpty(),
                    color = Color.LightGray,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Column(modifier = Modifier.weight(0.88f).fillMaxHeight()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = state.query,
                        onValueChange = viewModel::setQuery,
                        modifier = Modifier.weight(1f),
                        label = { Text("搜索短剧") },
                        singleLine = true,
                    )
                    Button(onClick = viewModel::search) { Text("搜索") }
                    Button(onClick = viewModel::refresh) { Text("推荐") }
                }
                Spacer(Modifier.height(8.dp))
                Text(state.error.ifBlank { if (state.loading) "加载中…" else "选择剧集" }, color = Color(0xFFFFD180))
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(state.cards, key = { it.hardKey }) { card ->
                        TvWorkRow(
                            card = card,
                            selected = card.hardKey == state.selectedCard?.hardKey,
                            isFavorite = card.hardKey in state.favoriteKeys,
                            onToggleFavorite = { viewModel.toggleFavorite(card) },
                            onClick = { viewModel.selectWork(card) },
                            onPlay = { viewModel.selectWork(card, autoplay = true) },
                        )
                    }
                    item {
                        Button(onClick = viewModel::loadMore, enabled = !state.loading && state.hasMore) { Text("加载更多") }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("分集", color = Color.White, style = MaterialTheme.typography.titleMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(state.detail?.episodes.orEmpty(), key = { it.id }) { episode ->
                        val index = state.detail?.episodes?.indexOfFirst { it.id == episode.id } ?: -1
                        Button(
                            onClick = { if (index >= 0) viewModel.playEpisode(index) },
                            enabled = episode.playable,
                        ) {
                            Text(
                                (index + 1).toString(),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvWorkRow(
    card: WorkCardV2,
    selected: Boolean,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onClick: () -> Unit,
    onPlay: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().focusable(),
        shape = RoundedCornerShape(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().background(if (selected) Color(0xFF343943) else Color(0xFF202228)).padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AsyncImage(
                model = secureArtworkUrlTv(card.coverUrl),
                contentDescription = card.title,
                modifier = Modifier.width(92.dp).height(64.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(card.title, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(card.episodeCount.takeIf { it > 0 }?.let { "全" + it + "集" } ?: "短剧", color = Color.LightGray)
            }
            Button(onClick = onToggleFavorite) { Text(if (isFavorite) "★" else "☆") }
            Button(onClick = onClick) { Text("详情") }
            Button(onClick = onPlay) { Text("播放") }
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
