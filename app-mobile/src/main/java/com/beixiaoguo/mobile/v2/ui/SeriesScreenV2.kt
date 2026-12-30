@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.beixiaoguo.mobile.v2.ui

import android.os.Build
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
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
    var segmentMenuExpanded by remember { mutableStateOf(false) }
    val segmentCount = ((detail.episodes.size + 99) / 100).coerceAtLeast(1)
    val safeSegment = episodeSegment.coerceIn(0, segmentCount - 1)
    val colors = MaterialTheme.colorScheme
    val resumeEpisodeIndex = detail.episodes.indexOfFirst { it.id == record?.lastEpisodeId && it.playable }
        .takeIf { it >= 0 } ?: detail.episodes.indexOfFirst { it.playable }.takeIf { it >= 0 } ?: 0
    val selectedEpisodes = detail.episodes.drop(safeSegment * 100).take(100)
    val listState = rememberLazyListState()
    val showScrolledTitle = listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 160

    Column(Modifier.fillMaxSize().background(colors.background)) {
        TopAppBar(
            title = {
                if (showScrolledTitle) {
                    Text(card.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.background),
        )
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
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
        item(key = "series-synopsis-divider") {
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = colors.outlineVariant.copy(alpha = 0.45f))
        }
        item(key = "series-actions") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { if (detail.episodes.isNotEmpty()) onPlayEpisode(resumeEpisodeIndex) },
                    enabled = detail.episodes.any { it.playable },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                    Spacer(Modifier.size(6.dp))
                    Text(if ((record?.lastEpisodeNumber ?: 0) > 0) "继续看第 ${record?.lastEpisodeNumber} 集" else "播放第 1 集")
                }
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
                        Icon(if (record?.isFavorite == true) Icons.Filled.Star else Icons.Outlined.StarOutline, contentDescription = null)
                        Spacer(Modifier.size(6.dp))
                        Text(if (record?.isFavorite == true) "已收藏" else "收藏")
                    }
                    OutlinedButton(onClick = onToggleFollowing, modifier = Modifier.weight(1f)) {
                        Icon(if (record?.isFollowing == true) Icons.Filled.NotificationsActive else Icons.Filled.NotificationsNone, contentDescription = null)
                        Spacer(Modifier.size(6.dp))
                        Text(if (record?.isFollowing == true) "已追更" else "追更", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        item(key = "series-actions-divider") {
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = colors.outlineVariant.copy(alpha = 0.45f))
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
            if (segmentCount <= 3) {
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    (0 until segmentCount).forEachIndexed { index, segment ->
                        val start = segment * 100 + 1
                        val end = minOf((segment + 1) * 100, detail.episodes.size)
                        SegmentedButton(
                            selected = safeSegment == segment,
                            onClick = { episodeSegment = segment },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = segmentCount),
                            label = { Text("$start–$end 集", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }
            } else {
                Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp)) {
                    val start = safeSegment * 100 + 1
                    val end = minOf((safeSegment + 1) * 100, detail.episodes.size)
                    OutlinedButton(onClick = { segmentMenuExpanded = true }) {
                        Text("第 ${safeSegment + 1} 段：$start–$end 集")
                    }
                    DropdownMenu(
                        expanded = segmentMenuExpanded,
                        onDismissRequest = { segmentMenuExpanded = false },
                    ) {
                        (0 until segmentCount).forEach { segment ->
                            val from = segment * 100 + 1
                            val to = minOf((segment + 1) * 100, detail.episodes.size)
                            DropdownMenuItem(
                                text = { Text("$from–$to 集") },
                                trailingIcon = { if (safeSegment == segment) Icon(Icons.Filled.Check, contentDescription = null) },
                                onClick = { episodeSegment = segment; segmentMenuExpanded = false },
                            )
                        }
                    }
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
        item(key = "episodes-grid-divider") {
            HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = colors.outlineVariant.copy(alpha = 0.45f))
        }
        item(key = "episodes-grid-$safeSegment") {
            BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 3.dp)) {
                val spacing = 7.dp
                val minCellWidth = if (maxWidth >= 600.dp) 58.dp else 50.dp
                val columns = ((maxWidth + spacing) / (minCellWidth + spacing)).toInt().coerceAtLeast(1)
                Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
                    selectedEpisodes.chunked(columns).forEachIndexed { rowIndex, row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(spacing)) {
                            row.forEachIndexed { colIndex, episode ->
                                val index = safeSegment * 100 + rowIndex * columns + colIndex
                                val watched = index in (record?.watchedEpisodeIndices ?: emptySet())
                                val active = record?.lastEpisodeId == episode.id
                                EpisodeChipV2(
                                    number = index + 1,
                                    playable = episode.playable,
                                    current = active,
                                    watched = watched,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onPlayEpisode(index) },
                                    onLongClick = { onMarkWatched(index, !watched) },
                                )
                            }
                            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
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


@Composable
internal fun EpisodeChipV2(
    number: Int,
    playable: Boolean,
    current: Boolean,
    watched: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    val c = MaterialTheme.colorScheme
    val foreground = when {
        current -> c.onPrimary
        watched -> c.onSurfaceVariant
        else -> c.onSurface
    }
    Box(
        modifier.alpha(if (playable) 1f else 0.45f)
            .height(50.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(
                when {
                    current -> c.primary
                    watched -> c.surfaceVariant.copy(alpha = 0.8f)
                    else -> c.onSurface.copy(alpha = 0.08f)
                },
            )
            .combinedClickable(
                enabled = playable || onLongClick != null,
                onClick = { if (playable) onClick() },
                onLongClick = onLongClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (playable) {
            Text(number.toString(), color = foreground, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        } else {
            Icon(Icons.Filled.Lock, contentDescription = "暂不可播", tint = foreground, modifier = Modifier.size(14.dp))
        }
        if (watched) {
            Icon(
                Icons.Filled.Check,
                contentDescription = "已看过",
                tint = if (current) c.onPrimary else c.primary,
                modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(10.dp),
            )
        }
    }
}
