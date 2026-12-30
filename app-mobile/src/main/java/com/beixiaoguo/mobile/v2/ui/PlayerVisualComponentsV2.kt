@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.beixiaoguo.mobile.v2.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beixiaoguo.player.v2.LivePlaybackMetricsV2
import com.beixiaoguo.player.v2.PlaybackPosition
import com.beixiaoguo.player.v2.CacheEngineMode
import com.beixiaoguo.player.v2.PlaybackLabStats
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale
import kotlin.math.max
import kotlin.math.ln
import kotlin.math.sqrt

private enum class PlaybackGraphStyleV2 { LINE, BARS, AREA }

private data class PlaybackGraphSampleV2(
    val speedBps: Long = 0L,
    val networkBytes: Long = 0L,
    val bufferSeconds: Float = 0f,
)

@Composable
fun PlaybackStatsOverlayV2(
    positionFlow: StateFlow<PlaybackPosition>,
    resolutionFallback: String,
    warmupSlot: String,
    activeFirstFrameRendered: Boolean,
    warmupFirstFrameRendered: Boolean,
    coreRangeCacheLimitMiB: Int,
    cacheEngine: CacheEngineMode,
    onReadPlaybackLabStats: () -> PlaybackLabStats,
    modifier: Modifier = Modifier,
) {
    // Position collection is intentionally scoped to this optional leaf overlay.
    val position by positionFlow.collectAsState()
    var snapshot by remember { mutableStateOf(LivePlaybackMetricsV2.snapshot()) }
    var samples by remember { mutableStateOf(List(40) { PlaybackGraphSampleV2() }) }
    var sampleIndex by remember { mutableStateOf(0) }
    var smoothedSpeed by remember { mutableStateOf(0L) }
    var sweepPosition by remember { mutableStateOf(0f) }
    var labStats by remember { mutableStateOf<PlaybackLabStats?>(null) }

    LaunchedEffect(Unit) {
        while (true) {
            val writeIndex = sampleIndex
            val current = LivePlaybackMetricsV2.snapshot()
            snapshot = current
            if (writeIndex % 4 == 0) {
                labStats = runCatching { onReadPlaybackLabStats() }.getOrNull() ?: labStats
            }
            val buffered = if (position.bufferedPositionMs >= position.positionMs && position.bufferedPositionMs >= 0L) {
                ((position.bufferedPositionMs - position.positionMs) / 1000f).coerceAtLeast(0f)
            } else 0f
            val rawSpeed = current.connectionSpeedBps.coerceAtLeast(0L)
            smoothedSpeed = when {
                rawSpeed > 0L && smoothedSpeed > 0L -> (smoothedSpeed * 0.62 + rawSpeed * 0.38).toLong()
                rawSpeed > 0L -> rawSpeed
                else -> (smoothedSpeed * 0.62).toLong()
            }
            val networkBytes = current.networkSamples.takeLast(2).sum()
            samples = samples.toMutableList().also { it[writeIndex] =
                PlaybackGraphSampleV2(smoothedSpeed, networkBytes, buffered)
            }
            val nextIndex = (writeIndex + 1) % samples.size
            sampleIndex = nextIndex
            var frameStartMs: Long? = null
            while (true) {
                val frameMs = withFrameMillis { it }
                val start = frameStartMs ?: frameMs.also { frameStartMs = it }
                val progress = ((frameMs - start).toFloat() / 500f).coerceIn(0f, 1f)
                sweepPosition = (nextIndex + progress) % samples.size.toFloat()
                if (progress >= 1f) break
            }
        }
    }

    // Samples remain in fixed columns; the cursor advances with the exact sample write head.
    val fixedSamples = samples
    val width = snapshot.width.takeIf { it > 0 }
    val height = snapshot.height.takeIf { it > 0 }
    val resolution = if (width != null && height != null) "${width}×${height}" else resolutionFallback.ifBlank { "—" }
    val fps = if (snapshot.frameRate > 0f) String.format(Locale.ROOT, " · %.0f fps", snapshot.frameRate) else ""
    val codecs = listOf(snapshot.videoCodec, snapshot.audioCodec).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "等待媒体格式" }
    val decoder = snapshot.decoderName.ifBlank { "等待解码器" } +
        when (snapshot.decoderHardware) { true -> "（硬件）"; false -> "（软件）"; null -> "" }
    val speed = if (snapshot.connectionSpeedBps > 0L) String.format(Locale.ROOT, "%.1f Mbps", snapshot.connectionSpeedBps / 1_000_000.0) else "暂无网络样本"
    val network = snapshot.networkBytesLast20Seconds
    val networkText = if (network >= 1024L * 1024L) String.format(Locale.ROOT, "%.1f MB / 20s", network / (1024.0 * 1024.0))
        else String.format(Locale.ROOT, "%d KB / 20s", network / 1024L)
    val bufferSeconds = if (position.bufferedPositionMs >= position.positionMs) {
        ((position.bufferedPositionMs - position.positionMs) / 1000f).coerceAtLeast(0f)
    } else 0f

    Column(
        modifier.widthIn(max = 370.dp).fillMaxWidth(0.94f)
            .clip(RoundedCornerShape(3.dp)).background(Color(0xE8101010))
            .padding(horizontal = 9.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text("Stats for nerds", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        StatsValueRowV2("Current / optimal", "$resolution$fps", "Core V2 / Media3")
        StatsValueRowV2("Codecs", codecs)
        StatsValueRowV2("Decoder", decoder)
        StatsGraphRowV2(
            "Connection speed", speed, fixedSamples.map { normalizeSpeedHistoryV2(it.speedBps) },
            Color(0xFF42A5F5), PlaybackGraphStyleV2.LINE, fixedScale = 1f, sweepPosition = sweepPosition,
        )
        StatsGraphRowV2(
            "Network activity", networkText, fixedSamples.map { normalizeNetworkActivityV2(it.networkBytes) },
            Color(0xFFFFB74D), PlaybackGraphStyleV2.BARS, fixedScale = 1f, sweepPosition = sweepPosition,
            barColors = fixedSamples.map { networkActivityColorV2(it.networkBytes) },
        )
        StatsGraphRowV2(
            "Buffer health", String.format(Locale.ROOT, "%.1f s", bufferSeconds),
            fixedSamples.map { normalizeBufferHealthV2(it.bufferSeconds) },
            bufferHealthColorV2(bufferSeconds), PlaybackGraphStyleV2.AREA, fixedScale = 1f, sweepPosition = sweepPosition,
        )
        StatsValueRowV2("Dropped frames", snapshot.droppedFrames.toString())
        StatsValueRowV2("主槽首帧", if (activeFirstFrameRendered) "已呈现" else "等待首帧")
        StatsValueRowV2("副槽首帧", if (warmupFirstFrameRendered) "已预热" else if (warmupSlot.isBlank()) "空闲" else "预热中")
        if (cacheEngine == CacheEngineMode.CORE_DIRECT) {
            StatsValueRowV2(
                "Rust Core Range",
                if (coreRangeCacheLimitMiB <= 0) "关闭" else "$coreRangeCacheLimitMiB MiB / 流",
            )
        }
        labStats?.let { stats ->
            fun bytes(value: Long): String = when {
                value >= 1024L * 1024L * 1024L -> String.format(Locale.ROOT, "%.2f GiB", value / (1024.0 * 1024.0 * 1024.0))
                value >= 1024L * 1024L -> String.format(Locale.ROOT, "%.1f MiB", value / (1024.0 * 1024.0))
                value >= 1024L -> String.format(Locale.ROOT, "%.0f KiB", value / 1024.0)
                else -> "$value B"
            }
            StatsValueRowV2("资源预解析", "${stats.resourceCacheEntries} 项 · ${bytes(stats.resourceCacheBytesEstimate)}")
            if (cacheEngine == CacheEngineMode.DIRECT_RAM) {
                StatsValueRowV2("DirectRAM 已缓存", "${bytes(stats.memoryCachedBytes)} / ${bytes(stats.memoryEffectiveBudgetBytes)} 预算")
                StatsValueRowV2("堆外占用 / 命中", "${bytes(stats.memoryAllocatedBytes)} · ${bytes(stats.memoryHitBytes)} 命中")
                StatsValueRowV2("RAM 缓存剧集", "${stats.memoryCachedEpisodes} 集")
                StatsValueRowV2("闪存视频缓存", "${bytes(stats.diskUsedBytes)} / ${bytes(stats.diskLimitBytes)}")
                StatsValueRowV2("正文预取", bytes(stats.prefetchedBytes))
                StatsValueRowV2("闪存状态", stats.diskStatus)
            }
            StatsValueRowV2("设备物理内存", "${bytes(stats.deviceAvailableMemoryBytes)} 可用 / ${bytes(stats.deviceTotalMemoryBytes)} 总计")
        }
    }
}

@Composable
private fun StatsValueRowV2(label: String, value: String, trailing: String = "") {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, color = Color.White.copy(alpha = 0.78f), fontSize = 9.sp, modifier = Modifier.width(104.dp), maxLines = 1)
        Text(value + if (trailing.isNotBlank()) " · $trailing" else "", color = Color.White, fontSize = 9.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun StatsGraphRowV2(
    label: String,
    value: String,
    history: List<Float>,
    tint: Color,
    style: PlaybackGraphStyleV2,
    fixedScale: Float? = null,
    sweepPosition: Float = 0f,
    barColors: List<Color> = emptyList(),
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, color = Color.White.copy(alpha = 0.78f), fontSize = 9.sp, modifier = Modifier.width(104.dp), maxLines = 1)
        Canvas(Modifier.weight(1f).height(16.dp).clip(RoundedCornerShape(1.dp)).background(Color(0xFF181818))) {
            val values = history.takeLast(40)
            if (values.isEmpty()) return@Canvas
            val maxValue = fixedScale ?: max(values.maxOrNull() ?: 0f, 1f)
            val points = values.mapIndexed { index, sample ->
                androidx.compose.ui.geometry.Offset(
                    x = (index.toFloat() / (values.size - 1).coerceAtLeast(1)) * size.width,
                    y = size.height - (sample / maxValue).coerceIn(0f, 1f) * (size.height - 2.dp.toPx()) - 1.dp.toPx(),
                )
            }
            drawLine(
                Color(0xFF303030),
                androidx.compose.ui.geometry.Offset(0f, size.height - 0.5.dp.toPx()),
                androidx.compose.ui.geometry.Offset(size.width, size.height - 0.5.dp.toPx()),
                strokeWidth = 0.7.dp.toPx(),
            )
            when (style) {
                PlaybackGraphStyleV2.BARS -> {
                    val slotWidth = size.width / values.size.coerceAtLeast(1)
                    val barWidth = (slotWidth * 0.62f).coerceAtLeast(1.dp.toPx())
                    points.forEachIndexed { index, point ->
                        drawRoundRect(
                            color = (barColors.getOrNull(index) ?: tint).copy(alpha = 0.86f),
                            topLeft = androidx.compose.ui.geometry.Offset(index * slotWidth + (slotWidth - barWidth) / 2f, point.y),
                            size = androidx.compose.ui.geometry.Size(barWidth, (size.height - point.y).coerceAtLeast(1f)),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(barWidth / 2f),
                        )
                    }
                }
                PlaybackGraphStyleV2.LINE, PlaybackGraphStyleV2.AREA -> {
                    if (style == PlaybackGraphStyleV2.AREA) {
                        val area = androidx.compose.ui.graphics.Path().apply {
                            moveTo(points.first().x, size.height)
                            lineTo(points.first().x, points.first().y)
                            for (point in points.drop(1)) lineTo(point.x, point.y)
                            lineTo(points.last().x, size.height)
                            close()
                        }
                        drawPath(area, tint.copy(alpha = 0.26f))
                    }
                    val curve = androidx.compose.ui.graphics.Path().apply {
                        moveTo(points.first().x, points.first().y)
                        for (index in 0 until points.lastIndex) {
                            val p0 = points[(index - 1).coerceAtLeast(0)]
                            val p1 = points[index]
                            val p2 = points[index + 1]
                            val p3 = points[(index + 2).coerceAtMost(points.lastIndex)]
                            val c1x = p1.x + (p2.x - p0.x) / 6f
                            val c1y = p1.y + (p2.y - p0.y) / 6f
                            val c2x = p2.x - (p3.x - p1.x) / 6f
                            val c2y = p2.y - (p3.y - p1.y) / 6f
                            cubicTo(c1x, c1y, c2x, c2y, p2.x, p2.y)
                        }
                    }
                    if (style == PlaybackGraphStyleV2.LINE) {
                        drawPath(curve, tint.copy(alpha = 0.22f), style = Stroke(width = 4.dp.toPx()))
                    }
                    drawPath(curve, tint, style = Stroke(width = 1.3.dp.toPx()))
                }
            }
            val cursorX = (sweepPosition / 40f).coerceIn(0f, 1f) * size.width
            drawLine(
                color = Color.Black.copy(alpha = 0.90f),
                start = Offset(cursorX, 0f),
                end = Offset(cursorX, size.height),
                strokeWidth = 1.3.dp.toPx(),
            )
            val whiteX = (cursorX - 0.6.dp.toPx()).coerceAtLeast(0f)
            drawLine(
                color = Color.White.copy(alpha = 0.32f),
                start = Offset(whiteX, 0f),
                end = Offset(whiteX, size.height),
                strokeWidth = 0.6.dp.toPx(),
            )
        }
        Text(value, color = Color.White, fontSize = 9.sp, modifier = Modifier.width(74.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}


private fun normalizeSpeedHistoryV2(speedBps: Long): Float {
    val safe = speedBps.coerceAtLeast(100_000L).toDouble()
    return (ln(safe / 100_000.0) / ln(800.0)).toFloat().coerceIn(0f, 1f)
}

private fun normalizeNetworkActivityV2(bytesPerHalfSecond: Long): Float =
    sqrt(bytesPerHalfSecond.coerceAtLeast(0L).toFloat() / (2f * 1024f * 1024f)).coerceIn(0f, 1f)

private fun normalizeBufferHealthV2(seconds: Float): Float =
    (seconds / 90f).coerceIn(0f, 1f)

private fun networkActivityColorV2(bytesPerHalfSecond: Long): Color = when {
    bytesPerHalfSecond < 20L * 1024L -> Color(0xFFEF5350)
    bytesPerHalfSecond < 40L * 1024L -> Color(0xFFFF9800)
    bytesPerHalfSecond < 80L * 1024L -> Color(0xFFFFD54F)
    bytesPerHalfSecond < 160L * 1024L -> Color(0xFFC0CA33)
    else -> Color(0xFF66BB6A)
}

private fun bufferHealthColorV2(seconds: Float): Color = when {
    seconds < 15f -> Color(0xFFFFD54F)
    seconds < 30f -> Color(0xFFC0CA33)
    seconds < 60f -> Color(0xFF26C6DA)
    seconds < 90f -> Color(0xFF42A5F5)
    else -> Color.White
}
