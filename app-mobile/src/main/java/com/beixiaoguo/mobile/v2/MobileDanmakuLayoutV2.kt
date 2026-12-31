package com.beixiaoguo.mobile.v2

/**
 * Shared placement for inline-feed and fullscreen phone playback.
 *
 * The portrait inset moves the first lane from the old 120dp origin down by about
 * two fullscreen 14sp lane heights (14sp × 1.6 × 2 ≈ 45dp), matching the third-row
 * position while keeping the landscape inset compact.
 */
internal object MobileDanmakuLayoutV2 {
    const val PORTRAIT_TOP_INSET_DP = 165
    const val LANDSCAPE_TOP_INSET_DP = 52

    fun topInsetDp(isLandscape: Boolean): Int =
        if (isLandscape) LANDSCAPE_TOP_INSET_DP else PORTRAIT_TOP_INSET_DP
}
