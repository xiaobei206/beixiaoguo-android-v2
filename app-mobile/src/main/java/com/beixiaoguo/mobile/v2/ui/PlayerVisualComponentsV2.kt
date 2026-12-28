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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beixiaoguo.player.v2.LivePlaybackMetricsV2
import com.beixiaoguo.player.v2.PlaybackPosition
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import java.util.Locale
import kotlin.math.max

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
    modifier: Modifier = Modifier,
) {
    // Position collection is intentionally scoped to this optional leaf overlay.
    val position by positionFlow.collectAsState()
    var snapshot by remember { mutableStateOf(LivePlaybackMetricsV2.snapshot()) }
    var samples by remember { mutableStateOf(List(40) { PlaybackGraphSampleV2() }) }
    var sampleIndex by remember { mutableStateOf(0) }
    var proxyStatus by remember { mutableStateOf("读取中…") }

    LaunchedEffect(Unit) {
        while (true) {
            val current = LivePlaybackMetricsV2.snapshot()
            snapshot = current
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
        StatsGraphRowV2("Connection speed", speed, orderedSamples.map { it.speedBps.toFloat() }, Color(0xFF42A5F5))
        StatsGraphRowV2("Network activity", networkText, orderedSamples.map { it.networkBytes.toFloat() }, Color(0xFFFFB74D))
        StatsGraphRowV2("Buffer health", String.format(Locale.ROOT, "%.1f s", bufferSeconds),
            orderedSamples.map { it.bufferSeconds }, Color(0xFF9CCC65))
        StatsValueRowV2("Dropped frames", snapshot.droppedFrames.toString())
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
private fun StatsGraphRowV2(label: String, value: String, history: List<Float>, tint: Color) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, color = Color.White.copy(alpha = 0.78f), fontSize = 9.sp, modifier = Modifier.width(104.dp), maxLines = 1)
        Canvas(Modifier.weight(1f).height(16.dp).clip(RoundedCornerShape(1.dp)).background(Color(0xFF181818))) {
            val values = history.takeLast(40)
            if (values.isEmpty()) return@Canvas
            val maxValue = max(values.maxOrNull() ?: 0f, 1f)
            val points = values.mapIndexed { index, sample ->
                Offset(
                    x = (index.toFloat() / (values.size - 1).coerceAtLeast(1)) * size.width,
                    y = size.height - (sample / maxValue).coerceIn(0f, 1f) * (size.height - 2.dp.toPx()) - 1.dp.toPx(),
                )
            }
            drawLine(Color(0xFF303030), Offset(0f, size.height - 0.5.dp.toPx()), Offset(size.width, size.height - 0.5.dp.toPx()), strokeWidth = 0.7.dp.toPx())
            for (index in 0 until points.lastIndex) drawLine(tint, points[index], points[index + 1], strokeWidth = 1.3.dp.toPx())
        }
        Text(value, color = Color.White, fontSize = 9.sp, modifier = Modifier.width(74.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun sanitizeProxyStatusV2(raw: String): String {
    val value = runCatching { JSONObject(raw) }.getOrNull() ?: return if (raw.isBlank()) "不可用" else "已返回状态"
    val safeKeys = listOf("status", "state", "ready", "healthy", "active_requests", "request_count", "active_streams", "streams", "bytes_in", "bytes_out")
    val entries = safeKeys.mapNotNull { key ->
        if (!value.has(key) || value.isNull(key)) null
        else {
            val text = value.opt(key)?.toString()?.take(36).orEmpty()
            if (text.contains("http", true) || text.contains("token", true) || text.contains("key", true)) null
            else "$key:$text"
        }
    }
    return entries.joinToString(" · ").take(120).ifBlank { "状态已读取" }
}
