@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.beixiaoguo.mobile.v2.ui

import android.os.Build
import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.beixiaoguo.domain.v2.LibraryRecord
import com.beixiaoguo.domain.v2.SeriesSeasonV2
import com.beixiaoguo.domain.v2.WorkCardV2
import com.beixiaoguo.domain.v2.WorkDetailV2
import com.beixiaoguo.mobile.v2.secureArtworkUrl

@Composable
fun SeriesScreenV2(
    card: WorkCardV2,
    detail: WorkDetailV2,
    seasons: List<SeriesSeasonV2>,
    record: LibraryRecord?,
    playbackError: String = "",
    onBack: () -> Unit,
    onSelectSeason: (SeriesSeasonV2) -> Unit,
    onPlayEpisode: (Int) -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleFollowing: () -> Unit,
    onMarkWatched: (Int, Boolean) -> Unit,
) {
    var selectedSeasonId by remember(card.hardKey) { mutableStateOf(card.id) }
    var chooseSeason by remember { mutableStateOf(false) }
    var episodeSegment by rememberSaveable(card.hardKey) { mutableIntStateOf(0) }
    val segmentCount = ((detail.episodes.size + 99) / 100).coerceAtLeast(1)
    val safeSegment = episodeSegment.coerceIn(0, segmentCount - 1)
    val colors = MaterialTheme.colorScheme
    val resumeEpisodeIndex = detail.episodes.indexOfFirst { it.id == record?.lastEpisodeId && it.playable }
        .takeIf { it >= 0 } ?: detail.episodes.indexOfFirst { it.playable }.takeIf { it >= 0 } ?: 0
    val selectedEpisodes = detail.episodes.drop(safeSegment * 100).take(100)
    val visibleEpisodes = selectedEpisodes.chunked(5)

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(colors.background),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        item(key = "series-top-bar") {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onBack) { Text("‹ 返回", color = colors.onBackground) }
                Spacer(Modifier.weight(1f))
            }
        }
        item(key = "series-hero") {
            Box(Modifier.fillMaxWidth().height(250.dp).background(colors.background)) {
                val safeCover = secureArtworkUrl(card.coverUrl)
                if (safeCover.isNotBlank()) AsyncImage(
                    model = safeCover,
                    contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().then(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Modifier.blur(24.dp) else Modifier).alpha(0.48f),
                )
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(androidx.compose.ui.graphics.Color.Transparent, colors.background.copy(alpha = 0.65f), colors.background))))
                Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.Bottom) {
                    AsyncImage(
                        model = safeCover, contentDescription = card.title, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.size(112.dp, 154.dp).clip(RoundedCornerShape(10.dp)),
                    )
                    Column(Modifier.weight(1f).padding(start = 14.dp, bottom = 2.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val totalEpisodeCount = maxOf(card.episodeCount, detail.episodes.size)
                        Text(card.title, color = colors.onBackground, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(if (totalEpisodeCount > 0) "共 $totalEpisodeCount 集" else "短剧", color = colors.onSurfaceVariant, fontSize = 12.sp)
                        Text(if ((record?.lastEpisodeNumber ?: 0) > 0) "继续观看：第 ${record?.lastEpisodeNumber} 集" else "点击下方选集开始播放", color = colors.primary, fontSize = 11.sp)
                    }
                }
            }
        }
        item(key = "series-synopsis") {
            ExpandableSynopsisV2(detail.synopsis.ifBlank { card.description })
        }
        item(key = "series-actions") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { if (detail.episodes.isNotEmpty()) onPlayEpisode(resumeEpisodeIndex) },
                    enabled = detail.episodes.any { it.playable },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) { Text(if ((record?.lastEpisodeNumber ?: 0) > 0) "继续看第 ${record?.lastEpisodeNumber} 集" else "播放第 1 集") }
                if (playbackError.isNotBlank()) {
                    Text(playbackError, color = colors.error, fontSize = 12.sp)
                }
                if (selectedEpisodes.isNotEmpty() && selectedEpisodes.none { it.playable }) {
                    Text(
                        "当前分集分段暂无可播放内容。可以切换分段，或稍后重新尝试。",
                        color = colors.error,
                        fontSize = 12.sp,
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onToggleFavorite, modifier = Modifier.weight(1f)) {
                        Text(if (record?.isFavorite == true) "★ 已收藏" else "☆ 收藏")
                    }
                    OutlinedButton(onClick = onToggleFollowing, modifier = Modifier.weight(1f)) {
                        Text(if (record?.isFollowing == true) "已追更" else "追更（上新后提醒）", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        if (seasons.size > 1) {
            item(key = "series-seasons-heading") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("系列 / 季", color = colors.onBackground, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { chooseSeason = !chooseSeason }) { Text(if (chooseSeason) "收起" else "切换") }
                }
            }
            if (chooseSeason) item(key = "series-seasons") {
                androidx.compose.foundation.lazy.LazyRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    items(seasons, key = { it.seriesId }) { season ->
                        SeriesFilterPillV2(season.title, selectedSeasonId == season.seriesId) {
                            selectedSeasonId = season.seriesId
                            onSelectSeason(season)
                            episodeSegment = 0
                        }
                    }
                }
            }
        }
        item(key = "episodes-heading") {
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("选集", color = colors.onBackground, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Text("已看 ${record?.watchedEpisodeIndices?.size ?: 0} 集", color = colors.onSurfaceVariant, fontSize = 11.sp)
            }
        }
        if (segmentCount > 1) item(key = "episode-segments") {
            androidx.compose.foundation.lazy.LazyRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                items((0 until segmentCount).toList(), key = { it }) { segment ->
                    val start = segment * 100 + 1
                    val end = minOf((segment + 1) * 100, detail.episodes.size)
                    SeriesFilterPillV2("$start–$end 集", safeSegment == segment) { episodeSegment = segment }
                }
            }
        }
        if (selectedEpisodes.isEmpty()) item(key = "episodes-empty") {
            Text(
                if (detail.episodes.isEmpty()) "暂时没有可看的剧集" else "当前分集分段没有内容",
                color = colors.onSurfaceVariant,
                fontSize = 12.sp,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        itemsIndexed(visibleEpisodes, key = { rowIndex, _ -> "episodes-$safeSegment-row-$rowIndex" }) { rowIndex, row ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                row.forEachIndexed { colIndex, episode ->
                    val index = safeSegment * 100 + rowIndex * 5 + colIndex
                    val watched = index in (record?.watchedEpisodeIndices ?: emptySet())
                    val active = record?.lastEpisodeId == episode.id
                    Column(
                        Modifier.weight(1f).height(50.dp).clip(RoundedCornerShape(9.dp)).background(
                            when {
                                active -> colors.primary.copy(alpha = 0.20f)
                                watched -> colors.surfaceVariant.copy(alpha = 0.8f)
                                else -> colors.surface
                            },
                        ).combinedClickable(
                            enabled = episode.playable,
                            onClick = { if (episode.playable) onPlayEpisode(index) },
                            onLongClick = { onMarkWatched(index, !watched) },
                        ).padding(vertical = 6.dp, horizontal = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text((if (watched) "✓ " else "") + (index + 1).toString(), color = if (active) colors.onPrimary else colors.onSurface, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        if (!episode.playable) Text("🔒", fontSize = 9.sp)
                    }
                }
                repeat(5 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}


@Composable
private fun SeriesFilterPillV2(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    )
}


@Composable
private fun ExpandableSynopsisV2(synopsis: String) {
    if (synopsis.isBlank()) return
    var expanded by rememberSaveable(synopsis) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).animateContentSize(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            synopsis.take(4_000),
            color = colors.onSurfaceVariant,
            fontSize = 12.sp,
            lineHeight = 18.sp,
            maxLines = if (expanded) Int.MAX_VALUE else 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded },
        )
        if (synopsis.length > 120 || synopsis.count { it == '\n' } > 2) {
            TextButton(
                onClick = { expanded = !expanded },
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier.height(24.dp),
            ) {
                Text(if (expanded) "收起简介" else "展开简介", fontSize = 11.sp)
            }
        }
    }
}
