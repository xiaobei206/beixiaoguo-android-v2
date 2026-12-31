package com.beixiaoguo.mobile.v2

import com.beixiaoguo.domain.v2.WorkCardV2
import com.beixiaoguo.mobile.v2.ui.AppRouter
import com.beixiaoguo.mobile.v2.ui.AppTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeepLinkV2Test {
    @Test
    fun parsesSupportedBeixiaoguoLinksInPureJvm() {
        assertEquals(DeepLinkV2.OpenTab(AppTab.RANK), DeepLinkV2.parse("beixiaoguo://rank"))
        assertEquals(DeepLinkV2.OpenSeries("712345"), DeepLinkV2.parse("beixiaoguo://series/712345"))
        assertEquals(DeepLinkV2.PlaySeries("712345", 3), DeepLinkV2.parse("beixiaoguo://play/712345?episode=3"))
        assertEquals(DeepLinkV2.PlaySeries("712345", null), DeepLinkV2.parse("beixiaoguo://play/712345"))
        assertEquals(DeepLinkV2.Search("重生之"), DeepLinkV2.parse("beixiaoguo://search?q=%E9%87%8D%E7%94%9F%E4%B9%8B"))
    }

    @Test
    fun openTabRootClearsExistingSeriesStackOnTargetTab() {
        val router = AppRouter()
        router.select(AppTab.SEARCH)
        router.openSeries(WorkCardV2(id = "s-1", title = "旧剧"))
        router.select(AppTab.FEED)

        router.openTabRoot(AppTab.SEARCH)

        assertEquals(AppTab.SEARCH, router.tab)
        assertNull(router.top)
    }

    @Test
    fun rejectsForeignSchemesInvalidEpisodesAndControlCharacters() {
        assertNull(DeepLinkV2.parse("kaixinguo://series/123"))
        assertNull(DeepLinkV2.parse("beixiaoguo://play/123?episode=0"))
        assertNull(DeepLinkV2.parse("beixiaoguo://play/123?episode=-2"))
        assertNull(DeepLinkV2.parse("beixiaoguo://series/bad%0Aid"))
        assertNull(DeepLinkV2.parse("https://example.invalid/play/123"))
        assertNull(DeepLinkV2.parse("beixiaoguo://play/123?episode=2&token=secret"))
        assertNull(DeepLinkV2.parse("beixiaoguo://series/123/extra"))
        assertNull(DeepLinkV2.parse("beixiaoguo://rank?unexpected=1"))
        assertNull(DeepLinkV2.parse("beixiaoguo://series/123#fragment"))
    }
}
