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
import com.beixiaoguo.player.v2.PlaybackLabStats
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import java.util.Locale
import kotlin.math.max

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
    activeSlot: String,
    warmupSlot: String,
    activeFirstFrameRendered: Boolean,
    warmupFirstFrameRendered: Boolean,
    onReadMediaProxyStatus: suspend () -> String,
    onReadPlaybackLabStats: () -> PlaybackLabStats,
    modifier: Modifier = Modifier,
) {
    // Position collection is intentionally scoped to this optional leaf overlay.
    val position by positionFlow.collectAsState()
    var snapshot by remember { mutableStateOf(LivePlaybackMetricsV2.snapshot()) }
    var samples by remember { mutableStateOf(List(40) { PlaybackGraphSampleV2() }) }
    var sampleIndex by remember { mutableStateOf(0) }
    var proxyStatus by remember { mutableStateOf("读取中…") }
    var labStats by remember { mutableStateOf<PlaybackLabStats?>(null) }

    LaunchedEffect(Unit) {
        while (true) {
            val current = LivePlaybackMetricsV2.snapshot()
            snapshot = current
            if (sampleIndex % 4 == 0) {
                labStats = runCatching { onReadPlaybackLabStats() }.getOrNull() ?: labStats
            }
            val buffered = if (position.bufferedPositionMs >= position.positionMs && position.bufferedPositionMs >= 0L) {
                ((position.bufferedPositionMs - position.positionMs) / 1000f).coerceAtLeast(0f)
            } else 0f
            val networkBytes = current.networkSamples.takeLast(2).sum()
            samples = samples.toMutableList().also { it[sampleIndex] =
                PlaybackGraphSampleV2(current.connectionSpeedBps, networkBytes, buffered)
            }
            sampleIndex = (sampleIndex + 1) % samples.size
            delay(500L)
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            val raw = runCatching { onReadMediaProxyStatus() }.getOrDefault("")
            proxyStatus = sanitizeProxyStatusV2(raw)
            delay(5_000L)
        }
    }

    val orderedSamples = samples.drop(sampleIndex) + samples.take(sampleIndex)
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
        StatsGraphRowV2("Connection speed", speed, orderedSamples.map { it.speedBps.toFloat() }, Color(0xFF42A5F5), PlaybackGraphStyleV2.LINE)
        StatsGraphRowV2("Network activity", networkText, orderedSamples.map { it.networkBytes.toFloat() }, Color(0xFFFFB74D), PlaybackGraphStyleV2.BARS)
        StatsGraphRowV2("Buffer health", String.format(Locale.ROOT, "%.1f s", bufferSeconds),
            orderedSamples.map { it.bufferSeconds }, Color(0xFF9CCC65), PlaybackGraphStyleV2.AREA)
        StatsValueRowV2("Dropped frames", snapshot.droppedFrames.toString())
        labStats?.let { stats ->
            fun bytes(value: Long): String = when {
                value >= 1024L * 1024L * 1024L -> String.format(Locale.ROOT, "%.2f GiB", value / (1024.0 * 1024.0 * 1024.0))
                value >= 1024L * 1024L -> String.format(Locale.ROOT, "%.1f MiB", value / (1024.0 * 1024.0))
                value >= 1024L -> String.format(Locale.ROOT, "%.0f KiB", value / 1024.0)
                else -> "$value B"
            }
            StatsValueRowV2("RAM 媒体缓存", "${stats.memoryCachedEpisodes} 集 · ${bytes(stats.memoryCachedBytes)}")
            StatsValueRowV2("正文预取累计", bytes(stats.prefetchedBytes))
            StatsValueRowV2("资源预热 / 闪存", "${stats.resourceCacheEntries} 集 · ${bytes(stats.diskUsedBytes)}")
        }
        StatsValueRowV2("Active slot", (if (activeFirstFrameRendered) "首帧已出" else "等待首帧") + " · " + activeSlot.takeLast(24))
        StatsValueRowV2("Warmup slot", (if (warmupFirstFrameRendered) "预热帧就绪" else if (warmupSlot.isBlank()) "空闲" else "预热中") +
            if (warmupSlot.isBlank()) "" else " · " + warmupSlot.takeLast(24))
        StatsValueRowV2("mediaProxyStatus", proxyStatus)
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
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, color = Color.White.copy(alpha = 0.78f), fontSize = 9.sp, modifier = Modifier.width(104.dp), maxLines = 1)
        Canvas(Modifier.weight(1f).height(16.dp).clip(RoundedCornerShape(1.dp)).background(Color(0xFF181818))) {
            val values = history.takeLast(40)
            if (values.isEmpty()) return@Canvas
            val maxValue = max(values.maxOrNull() ?: 0f, 1f)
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
                            color = tint.copy(alpha = 0.72f),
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
                    drawPath(curve, tint, style = Stroke(width = 1.3.dp.toPx()))
                }
            }
        }
        Text(value, color = Color.White, fontSize = 9.sp, modifier = Modifier.width(74.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun sanitizeProxyStatusV2(raw: String): String {
    val value = com.beixiaoguo.player.v2.DiagnosticsSanitizerV2.sanitizeJsonObject(raw)
    val safeKeys = listOf("status", "state", "ready", "healthy", "active_requests", "request_count", "active_streams", "streams", "bytes_in", "bytes_out")
    val entries = safeKeys.mapNotNull { key ->
        if (!value.has(key) || value.isNull(key)) null
        else {
            val item = value.opt(key)
            val text = if (item is org.json.JSONArray) item.length().toString() else item?.toString()?.take(36).orEmpty()
            if (text.contains("REDACTED", true)) null else "$key:$text"
        }
    }
    return entries.joinToString(" · ").take(120).ifBlank { "状态已读取" }
}
