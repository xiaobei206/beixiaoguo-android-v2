package com.beixiaoguo.player.v2

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import com.beixiaoguo.domain.v2.DanmakuMessageV2
import kotlinx.coroutines.delay

private data class DanmakuFlightV2(
    val layout: TextLayoutResult,
    val color: Color,
    val lane: Int,
    val enterMs: Long,
    val leaveMs: Long,
    val totalDistancePx: Float,
)

/**
 * Realtime player-clock danmaku. Layout and lane scheduling are calculated outside Canvas
 * draw callbacks, and each lane has a conservative no-collision entry schedule.
 */
@Composable
fun SmoothDanmakuLayer(
    messages: List<DanmakuMessageV2>,
    enabled: Boolean,
    isPlaying: Boolean,
    positionMsProvider: () -> Long,
    modifier: Modifier = Modifier,
    laneCount: Int = 4,
    fontSize: TextUnit = 14.sp,
    crossingMs: Long = 7_000L,
) {
    if (!enabled || messages.isEmpty()) return

    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val style = remember(fontSize) {
        TextStyle(color = Color.White.copy(alpha = 0.70f), fontSize = fontSize, fontWeight = FontWeight.Light)
    }
    val preparedLayouts = remember(messages, style) {
        messages.asSequence()
            .filter { it.text.isNotBlank() && it.timeMs >= 0L }
            .sortedBy { it.timeMs }
            .take(1_500)
            .map { msg -> msg to measurer.measure(msg.text, style = style, softWrap = false, maxLines = 1) }
            .toList()
    }
    val outline = remember(density) { Stroke(width = with(density) { 1.0.dp.toPx() }, join = StrokeJoin.Round) }
    val shadow = remember(density) {
        Shadow(Color.Black.copy(alpha = 0.28f), blurRadius = with(density) { 2.0.dp.toPx() })
    }
    val strokeColor = Color.Black.copy(alpha = 0.30f)
    val laneHeightPx = with(density) { fontSize.toPx() * 1.60f }
    val topOffsetPx = with(density) { 4.dp.toPx() }
    val gapPx = with(density) { 28.dp.toPx() }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var nowMs by remember { mutableLongStateOf(-1L) }

    val flights = remember(preparedLayouts, canvasSize, laneCount, laneHeightPx, topOffsetPx, gapPx, crossingMs) {
        val width = canvasSize.width.toFloat()
        val height = canvasSize.height.toFloat()
        if (width <= 0f || height <= topOffsetPx) {
            emptyList()
        } else {
            val availableLanes = ((height - topOffsetPx) / laneHeightPx).toInt().coerceAtLeast(1)
            val safeLanes = minOf(laneCount.coerceIn(1, 8), availableLanes)
            val laneClearAt = LongArray(safeLanes) { Long.MIN_VALUE }
            buildList(preparedLayouts.size) {
                for ((message, layout) in preparedLayouts) {
                    val textWidth = layout.size.width.toFloat()
                    val distance = width + textWidth
                    val duration = ((distance / width) * crossingMs.toFloat()).toLong().coerceAtLeast(3_000L)
                    var bestLane = 0
                    for (lane in 1 until safeLanes) {
                        if (laneClearAt[lane] < laneClearAt[bestLane]) bestLane = lane
                    }
                    val enter = maxOf(laneClearAt[bestLane], message.timeMs)
                    if (enter - message.timeMs > 1_500L) continue
                    val tailClear = (((textWidth + gapPx) / distance) * duration).toLong()
                    laneClearAt[bestLane] = enter + tailClear
                    add(
                        DanmakuFlightV2(
                            layout = layout,
                            color = Color(message.colorArgb),
                            lane = bestLane,
                            enterMs = enter,
                            leaveMs = enter + duration,
                            totalDistancePx = distance,
                        )
                    )
                }
            }.sortedBy { it.enterMs }
        }
    }

    LaunchedEffect(isPlaying, enabled, positionMsProvider) {
        while (true) {
            nowMs = positionMsProvider().coerceAtLeast(0L)
            if (isPlaying) withFrameMillis { } else delay(180L)
        }
    }

    Canvas(modifier = modifier.fillMaxSize().onSizeChanged { canvasSize = it }) {
        val width = size.width
        val currentMs = nowMs
        if (width <= 0f || currentMs < 0L) return@Canvas
        for (flight in flights) {
            if (flight.enterMs > currentMs) break
            if (currentMs >= flight.leaveMs) continue
            val duration = (flight.leaveMs - flight.enterMs).coerceAtLeast(1L)
            val progress = (currentMs - flight.enterMs).toFloat() / duration.toFloat()
            val x = width - flight.totalDistancePx * progress
            val textWidth = flight.layout.size.width.toFloat()
            val fadeInSpan = maxOf(with(density) { fontSize.toPx() }, width * 0.10f)
            val fadeOutSpan = maxOf(with(density) { fontSize.toPx() * 2.5f }, width * 0.16f)
            val edgeAlpha = minOf(
                (width - x) / fadeInSpan,
                (x + textWidth) / fadeOutSpan,
            ).coerceIn(0f, 1f)
            if (edgeAlpha <= 0f) continue
            val y = topOffsetPx + flight.lane * laneHeightPx
            drawText(flight.layout, color = strokeColor, topLeft = Offset(x, y), alpha = edgeAlpha, drawStyle = outline)
            drawText(
                flight.layout,
                color = flight.color.copy(alpha = 0.70f),
                topLeft = Offset(x, y),
                alpha = edgeAlpha,
                shadow = shadow,
                drawStyle = Fill,
            )
        }
    }
}
