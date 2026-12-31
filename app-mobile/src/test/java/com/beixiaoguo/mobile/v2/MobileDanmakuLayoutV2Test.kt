package com.beixiaoguo.mobile.v2

import org.junit.Assert.assertEquals
import org.junit.Test

class MobileDanmakuLayoutV2Test {
    @Test
    fun portraitMovesFirstLaneToThirdRowEquivalentPosition() {
        assertEquals(165, MobileDanmakuLayoutV2.topInsetDp(isLandscape = false))
    }

    @Test
    fun landscapeKeepsCompactTopInset() {
        assertEquals(52, MobileDanmakuLayoutV2.topInsetDp(isLandscape = true))
    }
}
