package com.beixiaoguo.domain.v2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogPayloadParserV2Test {
    @Test
    fun parsesNestedDiscoverRowsAndCursor() {
        val page = CatalogPayloadParserV2.parseCatalogPage(
            """{"data":{"data":{"items":[{"series":{"series_id":"42","title":"伪人降临","cover_url":"https://img.example.invalid/cover.jpg","episode_count":24}},{"id":"42","title":"duplicate"}],"next_cursor":"next-7","has_more":true}}}"""
        )
        assertEquals(1, page.items.size)
        assertEquals("42", page.items.single().id)
        assertEquals("伪人降临", page.items.single().title)
        assertEquals("next-7", page.cursor)
        assertTrue(page.hasMore)
    }

    @Test
    fun parsesCoreSeriesSeasonsAsOrderedStableModels() {
        val seasons = CatalogPayloadParserV2.parseSeriesSeasons(
            """[
                {"series_id":"s2","title":"Season Two","index":2,"cover_url":"https://img.example.invalid/s2.jpg","episode_count":12},
                {"series_id":"s1","title":"Season One","index":1,"cover_url":"https://img.example.invalid/s1.jpg","episode_count":10}
            ]"""
        )
        assertEquals(listOf("s1", "s2"), seasons.map { it.seriesId })
        assertEquals(12, seasons.last().episodeCount)
        assertEquals("Season Two", seasons.last().title)
    }

    @Test
    fun rejectsCatalogRowsWithoutStableIdentityAndTitle() {
        val error = runCatching {
            CatalogPayloadParserV2.parseCatalogPage("""{"items":[{"title":"missing id"}]}""")
        }.exceptionOrNull()
        assertTrue(error is IllegalStateException)
    }

    @Test
    fun parsesEpisodesWithoutKeepingRawDetailJson() {
        val detail = CatalogPayloadParserV2.parseSeriesDetail(
            """{"data":{"series":{"id":"s-1","title":"短剧","episode_count":2},"episodes":[{"episode_id":"e1","title":"第1集","duration_seconds":55},{"episode":{"id":"e2","title":"第2集","duration_ms":62000}}]}}""",
            fallback = WorkCardV2("s-1", "fallback"),
        )
        assertEquals("s-1", detail.card.id)
        assertEquals(2, detail.episodes.size)
        assertEquals(55_000L, detail.episodes[0].durationMs)
        assertEquals(62_000L, detail.episodes[1].durationMs)
    }

    @Test
    fun parsesPlaybackAndDoesNotExposeKeyMaterialInModels() {
        val result = CatalogPayloadParserV2.parsePlaybackSource(
            """{"success":true,"playback":{"episode_id":"e-1","duration_seconds":61},"selected_stream":{"url":"https://cdn.example.invalid/a.mp4","definition":"1080p","codec":"h264","width":1080,"height":1920,"protected":true,"key_material":"PRIVATE"},"protection":{"selected_stream_protected":true,"cenc_proxy_decryption_armed":true}}""",
            "e-1",
        )
        assertEquals("e-1", result.episodeId)
        assertTrue(result.isProtected)
        assertEquals("h264", result.codec)
        assertEquals(61_000L, result.durationMs)
        assertFalse(result.toString().contains("cdn.example.invalid"))
        assertFalse(result.toString().contains("PRIVATE"))
    }

    @Test
    fun parsesAvailableVariantsAsMetadataOnlyAndRedactsAllSourceUrls() {
        val result = CatalogPayloadParserV2.parsePlaybackSource(
            """{
                "success":true,
                "playback":{
                    "duration_seconds":61,
                    "streams":[
                        {"url":"https://cdn.example.invalid/hevc.mp4","definition":"1080p","quality":"1080p","codec":"hevc","width":1080,"height":1920,"bitrate":4200000,"protected":true},
                        {"url":"https://cdn.example.invalid/avc.mp4","definition":"1080p","quality":"1080p","codec":"h264","width":1080,"height":1920,"bitrate":3200000,"protected":true}
                    ]
                },
                "selected_stream":{"url":"https://cdn.example.invalid/hevc.mp4","definition":"1080p","quality":"1080p","codec":"hevc","width":1080,"height":1920,"protected":true},
                "protection":{"selected_stream_protected":true,"cenc_proxy_decryption_armed":true}
            }""",
            "episode-variants",
        )
        assertEquals(2, result.variants.size)
        assertTrue(result.variants.any { it.codec == "h264" })
        assertTrue(result.variants.any { it.codec == "hevc" })
        assertTrue(result.variants.all { !it.toString().contains("cdn.example.invalid") })
        assertTrue(result.variants.first().label.contains("1080p"))
        assertFalse(result.toString().contains("cdn.example.invalid"))
    }

    @Test
    fun protectedStreamFailsClosedWhenCoreDidNotArmCencProxy() {
        val error = runCatching {
            CatalogPayloadParserV2.parsePlaybackSource(
                """{"success":true,"selected_stream":{"url":"https://cdn.example.invalid/a.mp4","protected":true},"protection":{"selected_stream_protected":true,"cenc_proxy_decryption_armed":false}}""",
                "e-1",
            )
        }.exceptionOrNull()
        assertTrue(error is IllegalStateException)
    }

    @Test
    fun rejectsCleartextUpstreamPlaybackUrls() {
        val error = runCatching {
            CatalogPayloadParserV2.parsePlaybackSource(
                """{"success":true,"selected_stream":{"url":"http://cdn.example.invalid/a.mp4","protected":false}}""",
                "e-1",
            )
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }
}
