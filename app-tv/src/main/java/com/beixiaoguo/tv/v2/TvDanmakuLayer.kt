package com.beixiaoguo.tv.v2

import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beixiaoguo.domain.v2.DanmakuMessageV2
import com.beixiaoguo.player.v2.PlaybackPosition
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

private data class CachedDanmakuLayout(
    val message: DanmakuMessageV2,
    val layout: TextLayoutResult,
    val lane: Int,
)

/**
 * Frame-synchronised TV danmaku overlay.
 * Layout and lane assignment are cached when messages change, so expiring messages
 * do not shift other comments between lanes and the drawing loop allocates no Paint/Typeface.
 */
@Composable
fun TvDanmakuLayer(
    messages: List<DanmakuMessageV2>,
    positionFlow: StateFlow<PlaybackPosition>,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    laneCount: Int = 7,
    fontSize: TextUnit = 18.sp,
    crossingMs: Long = 7_000L,
) {
    if (!enabled || messages.isEmpty()) return

    val laneTotal = laneCount.coerceIn(1, 10)
    val measurer = rememberTextMeasurer()
    val style = remember(fontSize) {
        TextStyle(fontSize = fontSize, fontWeight = FontWeight.Bold, color = Color.White)
    }
    val layouts = remember(messages, style, laneTotal, measurer) {
        messages.asSequence()
            .filter { it.text.isNotBlank() && it.timeMs >= 0L }
            .sortedBy { it.timeMs }
            .take(1_500)
            .map { message ->
                CachedDanmakuLayout(
                    message = message,
                    layout = measurer.measure(message.text, style = style, softWrap = false, maxLines = 1),
                    lane = (message.id.hashCode() and Int.MAX_VALUE) % laneTotal,
                )
            }
            .toList()
    }
    val outline = remember { Stroke(width = 2.2f) }
    val shadow = remember { Shadow(color = Color.Black.copy(alpha = 0.72f), offset = Offset(1.5f, 1.5f), blurRadius = 3f) }
    val density = LocalDensity.current
    val fontPx = with(density) { fontSize.toPx() }
    val topOffsetPx = with(density) { 14.dp.toPx() }
    var nowMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(positionFlow, isPlaying) {
        while (true) {
            nowMs = positionFlow.value.positionMs.coerceAtLeast(0L)
            if (isPlaying) {
                withFrameMillis { }
            } else {
                delay(180L)
            }
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        val laneHeight = fontPx * 1.48f
        val top = topOffsetPx
        val edge = Color.Black.copy(alpha = 0.8f)

        for (index in layouts.indices) {
            val item = layouts[index]
            val elapsed = nowMs - item.message.timeMs
            if (elapsed < 0L) continue
            val textWidth = item.layout.size.width.toFloat()
            val distance = size.width + textWidth
            val travelMs = ((distance / size.width) * crossingMs).toLong().coerceAtLeast(3_000L)
            if (elapsed >= travelMs) continue

            val progress = elapsed.toFloat() / travelMs.toFloat()
            val x = size.width - distance * progress
            val y = top + item.lane * laneHeight
            drawText(
                textLayoutResult = item.layout,
                color = edge,
                topLeft = Offset(x, y),
                drawStyle = outline,
            )
            drawText(
                textLayoutResult = item.layout,
                color = Color(item.message.colorArgb),
                topLeft = Offset(x, y),
                shadow = shadow,
            )
        }
    }
}
