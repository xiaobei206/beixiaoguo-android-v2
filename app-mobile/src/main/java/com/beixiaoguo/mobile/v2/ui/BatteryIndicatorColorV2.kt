package com.beixiaoguo.mobile.v2.ui

import androidx.compose.ui.graphics.Color

/** Charge-level tint for the percentage label. */
internal fun batteryLevelColorV2(percent: Int): Color = when {
    percent.coerceIn(0, 100) < 20 -> Color(0xFFF44336)
    percent.coerceIn(0, 100) < 40 -> Color(0xFFFFC107)
    else -> Color(0xFF4CAF50)
}

/** Charging has its own blue icon, while the percentage continues to show actual charge level. */
internal fun batteryIconColorV2(percent: Int, charging: Boolean): Color =
    if (charging) Color(0xFF29B6F6) else batteryLevelColorV2(percent)
