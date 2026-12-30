package com.beixiaoguo.domain.v2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DanmakuPayloadParserV2Test {
    @Test
    fun parsesNestedMessagesAndNormalizesTimes() {
        val messages = DanmakuPayloadParserV2.parse(
            """{"data":{"messages":[{"id":"a","text":"第一条","time_ms":1300},{"danmaku_id":"b","content":"第二条","time":2.5},{"content":"无时间，不展示"}]}}"""
        )
        assertEquals(2, messages.size)
        assertEquals("第一条", messages[0].text)
        assertEquals(1300L, messages[0].timeMs)
        assertEquals("第二条", messages[1].text)
        assertEquals(2500L, messages[1].timeMs)
    }

    @Test
    fun zeroColorFallsBackToWhiteAndRgbHexGetsOpaqueAlpha() {
        val messages = DanmakuPayloadParserV2.parse(
            """{"items":[
                {"id":"zero","text":"默认白色","time_ms":0,"color":0},
                {"id":"rgb-int","text":"整数 RGB","time_ms":1,"color":16746496},
                {"id":"rgb-hex","text":"十六进制 RGB","time_ms":2,"color":"#00CCFF"}
            ]}"""
        )
        assertEquals(0xFFFFFFFF.toInt(), messages[0].colorArgb)
        assertEquals(0xFFFF8800.toInt(), messages[1].colorArgb)
        assertEquals(0xFF00CCFF.toInt(), messages[2].colorArgb)
    }

    @Test
    fun boundsAndDeduplicatesResults() {
        val messages = DanmakuPayloadParserV2.parse(
            """{"items":[{"id":"x","message":"hello","time_ms":10},{"id":"x","message":"duplicate","time_ms":20},{"id":"y","message":"world","time_ms":30}]}""",
            maximum = 1,
        )
        assertEquals(1, messages.size)
        assertTrue(messages[0].timeMs >= 0L)
    }
}
