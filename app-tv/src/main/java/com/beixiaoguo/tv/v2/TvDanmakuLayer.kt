package com.beixiaoguo.tv.v2

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.beixiaoguo.domain.v2.DanmakuMessageV2
import com.beixiaoguo.player.v2.SmoothDanmakuLayer

@Composable
fun TvDanmakuLayer(
    messages: List<DanmakuMessageV2>,
    positionMsProvider: () -> Long,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    laneCount: Int = 7,
    fontSize: TextUnit = 18.sp,
    crossingMs: Long = 7_000L,
) {
    SmoothDanmakuLayer(
        messages = messages,
        enabled = enabled,
        isPlaying = isPlaying,
        positionMsProvider = positionMsProvider,
        modifier = modifier,
        laneCount = laneCount,
        fontSize = fontSize,
        crossingMs = crossingMs,
    )
}
