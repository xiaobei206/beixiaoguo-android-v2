package com.beixiaoguo.player.v2

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beixiaoguo.domain.v2.DanmakuMessageV2
import kotlinx.coroutines.delay

private data class DanmakuFlightV2(
    val layout: TextLayoutResult,
    val color: Color,
    val lane: Int,
    val enterMs: Long,
    val leaveMs: Long,
    val distancePx: Float,
)

/** Frame-synchronised danmaku with cached text layout and conservative non-overlapping lanes. */
@Composable
fun SmoothDanmakuLayer(
    messages: List<DanmakuMessageV2>,
    enabled: Boolean,
    isPlaying: Boolean,
    positionMsProvider: () -> Long,
    modifier: Modifier = Modifier,
    laneCount: Int = 5,
    fontSize: TextUnit = 17.sp,
    crossingMs: Long = 7_000L,
) {
    if (!enabled || messages.isEmpty()) return
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val textStyle = remember(fontSize) {
        TextStyle(fontSize = fontSize, fontWeight = FontWeight.Medium, color = Color.White)
    }
    val layouts = remember(messages, textStyle, measurer) {
        messages.asSequence()
            .filter { it.text.isNotBlank() && it.timeMs >= 0L }
            .sortedBy { it.timeMs }
            .take(1_500)
            .map { message ->
                message to measurer.measure(message.text, style = textStyle, softWrap = false, maxLines = 1)
            }
            .toList()
    }
    val outline = remember { Stroke(width = 2.0f) }
    val shadow = remember { Shadow(Color.Black.copy(alpha = 0.6f), Offset(1.2f, 1.2f), blurRadius = 2.5f) }
    val strokeColor = Color.Black.copy(alpha = 0.75f)
    val topOffset = with(density) { 12.dp.toPx() }
    val laneHeight = with(density) { fontSize.toPx() * 1.55f }
    var nowMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(isPlaying, positionMsProvider) {
        while (true) {
            nowMs = positionMsProvider().coerceAtLeast(0L)
            if (isPlaying) withFrameMillis { } else delay(180L)
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val widthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val safeLaneCount = laneCount.coerceIn(1, 10)
        val flights = remember(layouts, widthPx, safeLaneCount, crossingMs) {
            val laneAvailableAt = LongArray(safeLaneCount) { Long.MIN_VALUE }
            buildList {
                for ((message, layout) in layouts) {
                    val textWidth = layout.size.width.toFloat()
                    val distance = widthPx + textWidth
                    val duration = ((distance / widthPx) * crossingMs).toLong().coerceAtLeast(3_000L)
                    var selectedLane = 0
                    for (lane in 1 until safeLaneCount) {
                        if (laneAvailableAt[lane] < laneAvailableAt[selectedLane]) selectedLane = lane
                    }
                    val enter = maxOf(message.timeMs, laneAvailableAt[selectedLane])
                    if (enter - message.timeMs > 1_500L) continue
                    val leave = enter + duration
                    laneAvailableAt[selectedLane] = leave
                    add(DanmakuFlightV2(layout, Color(message.colorArgb), selectedLane, enter, leave, distance))
                }
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            val currentMs = nowMs
            for (flight in flights) {
                if (flight.enterMs > currentMs) break
                if (currentMs >= flight.leaveMs) continue
                val progress = (currentMs - flight.enterMs).toFloat() /
                    (flight.leaveMs - flight.enterMs).toFloat()
                val x = size.width - flight.distancePx * progress
                val y = topOffset + flight.lane * laneHeight
                drawText(flight.layout, color = strokeColor, topLeft = Offset(x, y), drawStyle = outline)
                drawText(flight.layout, color = flight.color, topLeft = Offset(x, y), shadow = shadow)
            }
        }
    }
}
