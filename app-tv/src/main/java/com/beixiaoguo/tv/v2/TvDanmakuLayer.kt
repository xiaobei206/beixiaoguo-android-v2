package com.beixiaoguo.tv.v2

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.beixiaoguo.domain.v2.DanmakuMessageV2
import com.beixiaoguo.player.v2.PlaybackPosition

@Composable
fun TvDanmakuLayer(
    messages: List<DanmakuMessageV2>,
    positionFlow: kotlinx.coroutines.flow.StateFlow<PlaybackPosition>,
    modifier: Modifier = Modifier,
) {
    val position by positionFlow.collectAsState()
    val density = LocalDensity.current.density
    Canvas(modifier = modifier.fillMaxSize()) {
        val now = position.positionMs
        val active = messages.asSequence()
            .filter { now >= it.timeMs && now - it.timeMs < 5500L }
            .take(24)
            .toList()
        val native = drawContext.canvas.nativeCanvas
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 23f * density
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            style = Paint.Style.FILL
            setShadowLayer(3f * density, 1f, 1f, android.graphics.Color.BLACK)
        }
        active.forEachIndexed { index, message ->
            val elapsed = (now - message.timeMs).coerceAtLeast(0L)
            paint.color = message.colorArgb
            val textWidth = paint.measureText(message.text)
            val progress = elapsed.toFloat() / 5500f
            val x = size.width * (1f - progress) - textWidth
            val lane = index % 6
            val y = 44f * density + lane * 42f * density
            native.drawText(message.text, x, y, paint)
        }
    }
}
