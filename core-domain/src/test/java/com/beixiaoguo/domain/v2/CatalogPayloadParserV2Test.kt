package com.beixiaoguo.domain.v2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogPayloadParserV2Test {
    @Test
    fun parsesNestedDiscoverRowsAndCursor() {
        val page = CatalogPayloadParserV2.parseCatalogPage(
            """{"data":{"data":{"items":[{"series":{"series_id":"42","title":"伪人降临","cover_url":"https://img.example.invalid/cover.jpg","episode_count":24,"note":"24集连更"}},{"id":"42","title":"duplicate"}],"next_cursor":"next-7","has_more":true}}}"""
        )
        assertEquals(1, page.items.size)
        assertEquals("42", page.items.single().id)
        assertEquals("伪人降临", page.items.single().title)
        assertEquals("next-7", page.cursor)
        assertEquals("24集连更", page.items.single().note)
        assertTrue(page.hasMore)
    }

    @Test
    fun parsesHotSearchPosterBoardsWithStableRankAndMetadataOnlyModels() {
        val boards = CatalogPayloadParserV2.parseHotBoards(
            """{"data":{"boards":[{"title":"热搜榜","items":[{"position":4,"series":{"id":"s4","title":"热剧四","cover_url":"http://img.example.invalid/s4.jpg","episode_count":30,"heat":"9.8w"}},{"id":"s5","title":"热剧五","cover_url":"https://img.example.invalid/s5.jpg","score":"8.1w"}]}]}}"""
        )
        assertEquals(1, boards.size)
        assertEquals("热搜榜", boards.single().name)
        assertEquals(2, boards.single().items.size)
        assertEquals(4, boards.single().items.first().rank)
        assertEquals("9.8w", boards.single().items.first().score)
        assertEquals("s4", boards.single().items.first().card.id)
    }

    @Test
    fun parsesLegacyLynxHotSearchResponseWithEncodedBoardCells() {
        val raw = """{"code":"0","data":[{"lynx_data":"[{\"cell_name\":\"guess\",\"video_data\":[{\"series_id\":\"guess-1\",\"title\":\"Synthetic Guess\"}]},{\"cell_name\":\"boards\",\"cell_data\":[{\"cell_name\":\"Synthetic Hot Board\",\"video_data\":[{\"series_id\":\"hot-1\",\"title\":\"Synthetic Hot Work\",\"cover\":\"https://img.invalid/hot.jpg\",\"episode_cnt\":12,\"rec_text\":\"8.8w\"}],\"video_topic\":[{\"title\":\"Synthetic Topic\",\"url\":\"dragon://search?query=synthetic%20topic\"}]}]}]"}]}"""
        val boards = CatalogPayloadParserV2.parseHotBoards(raw)
        assertEquals(1, boards.size)
        assertEquals("Synthetic Hot Board", boards.single().name)
        assertEquals("Synthetic Hot Work", boards.single().items.single().card.title)
        assertEquals("8.8w", boards.single().items.single().score)

        val terms = CatalogPayloadParserV2.parseHotTerms(raw)
        assertTrue(terms.contains("Synthetic Guess"))
        assertTrue(terms.contains("Synthetic Hot Work"))
        assertTrue(terms.contains("Synthetic Topic"))
    }

    @Test
    fun parsesHotTermsAcrossNestedContainersAndBoardItems() {
        val terms = CatalogPayloadParserV2.parseHotTerms(
            """{"data":{"hot_search":[],"search_result":{"guesses":[{"title":"热剧丙"}],"boards":[{"items":[{"title":"热剧甲"},{"text":"热剧乙"}]}]}}}"""
        )
        assertTrue(terms.containsAll(listOf("热剧甲", "热剧乙", "热剧丙")))
    }

    @Test
    fun selectsParsedHotBoardCandidateInsteadOfLongestNonBoardArray() {
        val raw = """{"data":{"tabs":[{"title":"shell-1"},{"title":"shell-2"},{"title":"shell-3"}],"groups":[{"name":"empty-group"},{"name":"empty-group-2"}],"boards":[{"title":"真正热搜榜","items":[{"id":"hot-good","title":"真正热门短剧","position":2}]}]}}"""
        val boards = CatalogPayloadParserV2.parseHotBoards(raw)
        assertEquals(1, boards.size)
        assertEquals("真正热搜榜", boards.single().name)
        assertEquals("真正热门短剧", boards.single().items.single().card.title)
        val schema = CatalogPayloadParserV2.summarizePayloadSchema(raw)
        assertTrue(schema.contains("bytes="))
        assertTrue(schema.contains("tabs"))
    }

    @Test
    fun parsesNormalizedCoreV2HotSearchResponse() {
        val raw = """{"guesses":[{"position":1,"series_id":"guess-1","title":"大家在搜"}],"boards":[{"name":"真正热搜榜","items":[{"position":3,"series_id":"hot-1","title":"榜单热剧","cover_url":"https://img.example.invalid/hot.jpg","episode_count":12,"content_type":1,"search_score":"8.8w","heat":"热度","tag":"新剧"}],"topics":[{"id":"topic-1","title":"话题热词","query":"话题热词","heat":"7.7w"}]}]}"""
        val boards = CatalogPayloadParserV2.parseHotBoards(raw)
        assertEquals(1, boards.size)
        assertEquals("真正热搜榜", boards.single().name)
        assertEquals("榜单热剧", boards.single().items.single().card.title)
        assertEquals(3, boards.single().items.single().rank)
        assertEquals("8.8w", boards.single().items.single().score)

        val terms = CatalogPayloadParserV2.parseHotTerms(raw)
        assertTrue(terms.contains("大家在搜"))
        assertTrue(terms.contains("话题热词"))
    }

    @Test
    fun keepsRealHotSearchTermsWhenNoRankedBoardIsReturned() {
        val raw = """{"guesses":[{"position":1,"series_id":"guess-1","title":"真实热搜词"}],"boards":[{"name":"话题榜","items":[],"topics":[{"id":"topic-1","title":"话题标题","query":"真实话题词","heat":"7.7w"}]}]}"""
        assertTrue(CatalogPayloadParserV2.parseHotBoards(raw).isEmpty())
        val terms = CatalogPayloadParserV2.parseHotTerms(raw)
        assertTrue(terms.contains("真实热搜词"))
        assertTrue(terms.contains("真实话题词"))
    }

    @Test
    fun parsesSearchSuggestionsWithPreferredKeyDeduplicationAndSanitization() {
        val raw = """{
            "guesses":[{"title":"热搜干扰词"}],
            "suggestions":[
                " 一颗星 ",
                {"text":"一颗心"},
                {"word":"一颗星"},
                {"title":"ABC短剧"},
                {"keyword":"abc短剧"},
                {"text":"含换行\n应跳过"},
                {"text":"   "}
            ]
        }"""
        val terms = CatalogPayloadParserV2.parseHotTerms(raw, preferred = "suggestions")
        assertEquals(listOf("一颗星", "一颗心", "ABC短剧", "热搜干扰词"), terms)
    }

    @Test
    fun parsesStructuredSearchSuggestionsWithoutDroppingDirectTargetIds() {
        val suggestions = CatalogPayloadParserV2.parseSearchSuggestions(
            """{"data":{"suggestions":[
                {"text":"精准命中短剧","keyword":"7100000000000101","kind":2},
                {"name":"普通候选","keyword":"普通候选","word_type":0},
                {"text":"精准命中短剧","keyword":"7100000000000101","kind":2},
                {"text":"非法\n候选","keyword":"7100000000000102","kind":2}
            ]}}"""
        )
        assertEquals(2, suggestions.size)
        assertEquals("精准命中短剧", suggestions[0].text)
        assertEquals("7100000000000101", suggestions[0].keyword)
        assertEquals("7100000000000101", suggestions[0].directContentId)
        assertEquals("普通候选", suggestions[1].text)
        assertEquals("普通候选", suggestions[1].keyword)
        assertEquals(null, suggestions[1].directContentId)
    }

    @Test
    fun albumSuggestionFallbackExpandsOnlyVerifiedCollectionSeasons() {
        val suggestion = SearchSuggestionV2("用户上传合集", "7100000000000801", kind = 2)
        val album = CatalogAlbumV2(
            id = "7100000000000801",
            title = "用户上传合集",
            description = "合集简介",
            coverUrl = "https://img.example.invalid/album.jpg",
            seasonCount = 2,
            seasons = listOf(
                CatalogAlbumSeasonV2("7100000000000802", "第一季", 1, episodeCount = 12),
                CatalogAlbumSeasonV2("7100000000000803", "第二季", 2, episodeCount = 8),
            ),
        )
        val empty = CatalogPageV2(emptyList())
        val expanded = empty.withAlbumSuggestionFallback("用户上传合集", suggestion, album)
        assertEquals(2, expanded.items.size)
        assertEquals("7100000000000802", expanded.items[0].id)
        assertEquals("第一季", expanded.items[0].title)
        assertEquals("合集 · 第1季", expanded.items[0].note)
        assertEquals("https://img.example.invalid/album.jpg", expanded.items[0].coverUrl)
        assertTrue(empty.withAlbumSuggestionFallback("用户上传", suggestion, album).items.isEmpty())

        val mismatched = album.copy(id = "7100000000000999")
        assertTrue(empty.withAlbumSuggestionFallback("用户上传合集", suggestion, mismatched).items.isEmpty())
        assertTrue(empty.withAlbumSuggestionFallback("用户上传合集", suggestion, album.copy(seasons = emptyList())).items.isEmpty())
    }

    @Test
    fun parsesCatalogAlbumCorePayloadAndUpstreamAlbumData() {
        val normalized = CatalogPayloadParserV2.parseCatalogAlbum(
            """{"id":"7100000000000801","title":"合集","description":"分季内容","cover_url":"https://img.invalid/a.jpg","season_count":1,"seasons":[{"series_id":"7100000000000802","title":"第一季","index":1,"episode_count":12}]}""",
            "7100000000000801",
        )
        assertEquals("合集", normalized.title)
        assertEquals(1, normalized.seasons.size)
        assertEquals("7100000000000802", normalized.seasons.single().seriesId)

        val upstream = CatalogPayloadParserV2.parseCatalogAlbum(
            """{"code":0,"data":{"album_data":"{\"album_id_str\":\"7100000000000801\",\"album_title\":\"合集\",\"season_cnt\":\"1\",\"series_list\":[{\"series_id_str\":\"7100000000000802\",\"series_title\":\"第一季\",\"season_index\":1}]}"}}""",
            "7100000000000801",
        )
        assertEquals("合集", upstream.title)
        assertEquals("7100000000000802", upstream.seasons.single().seriesId)
    }

    @Test
    fun parsesNestedSearchSuggestionsFallbackEnvelopes() {
        val raw = """{"data":{"suggest_result":[{"text":"一念永恒"},{"word":"一剑独尊"}]}}"""
        assertEquals(
            listOf("一念永恒", "一剑独尊"),
            CatalogPayloadParserV2.parseHotTerms(raw, preferred = "suggestions"),
        )
    }

    @Test
    fun parsesPopulatedHotBoardsWhenEarlierBoardArrayIsEmpty() {
        val boards = CatalogPayloadParserV2.parseHotBoards(
            """{"data":{"boards":[],"hot_search_boards":[{"title":"大家在看","items":[{"id":"hot-1","title":"热门短剧"}]}]}}"""
        )
        assertEquals(1, boards.size)
        assertEquals("热门短剧", boards.single().items.single().card.title)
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
            """{"data":{"series":{"id":"s-1","title":"短剧","episode_count":2},"episodes":[{"episode_id":"e1","title":"第1集","duration_seconds":55,"content_type":1001},{"episode":{"id":"e2","title":"第2集","duration_ms":62000,"content_type":1001}}]}}""",
            fallback = WorkCardV2("s-1", "fallback"),
        )
        assertEquals("s-1", detail.card.id)
        assertEquals(2, detail.episodes.size)
        assertEquals(55_000L, detail.episodes[0].durationMs)
        assertEquals(62_000L, detail.episodes[1].durationMs)
        assertEquals(1001, detail.episodes[0].contentType)
        assertEquals(1001, detail.episodes[1].contentType)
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

    @Test
    fun parsesBooleanOnlineSuppressesGoZeroDateAndAllowsUnknownEpisodePlayability() {
        val page = CatalogPayloadParserV2.parseCatalogPage(
            """{"items":[{"id":"new-1","title":"待上线短剧","online":true,"publish_at":"0001-01-01T00:00:00Z"}]}"""
        )
        assertEquals("true", page.items.single().online)
        assertEquals("", page.items.single().publishAt)

        val detail = CatalogPayloadParserV2.parseSeriesDetail(
            """{"data":{"series":{"id":"s-unknown","title":"未知可播性","episode_count":1},"episodes":[{"episode_id":"e-unknown","title":"第1集","playable":false,"playability_known":false}]}}""",
            fallback = WorkCardV2("s-unknown", "fallback"),
        )
        assertTrue(detail.episodes.single().playable)
    }

    @Test
    fun keepsProtectedDynamicDashFmp4PlaybackVariant() {
        val result = CatalogPayloadParserV2.parsePlaybackSource(
            """{
                "success":true,
                "playback":{"duration_seconds":61,"streams":[
                    {"url":"https://cdn.example.invalid/encrypted.mp4","definition":"720p","quality":"720p","codec":"h264","width":720,"height":1280,"bitrate":1800000,"protected":true,"dash":true}
                ]},
                "selected_stream":{"url":"https://cdn.example.invalid/encrypted.mp4","definition":"720p","quality":"720p","codec":"h264","width":720,"height":1280,"protected":true,"dash":true},
                "protection":{"selected_stream_protected":true,"cenc_proxy_decryption_armed":true}
            }""",
            "e-dash-fmp4",
        )
        assertEquals(1, result.variants.size)
        assertEquals("720p", result.variants.single().definition)
        assertTrue(result.variants.single().isDash)
    }


    @Test
    fun preservesUserUploadedAlbumTypeAnd109EpisodeRows() {
        val albumId = "7721383835551665000"
        val rows = org.json.JSONArray()
        for (number in 1..109) {
            rows.put(
                org.json.JSONObject()
                    .put("series_id", "7721391" + number.toString().padStart(12, '0'))
                    .put("title", "测试合集")
                    .put("index", number)
                    .put("cover_url", "https://img.example.invalid/episode.jpg")
            )
        }
        val normalizedAlbum = org.json.JSONObject()
            .put("id", albumId)
            .put("title", "大明：刚修成金丹，你诛我九族")
            .put("season_count", 109)
            .put("is_episode_collection", true)
            .put("seasons", rows)
            .toString()

        val album = CatalogPayloadParserV2.parseCatalogAlbum(normalizedAlbum, albumId)
        assertTrue(album.isEpisodeCollection)
        assertEquals(109, album.seasons.size)
        assertEquals(109, album.seasonCount)
        assertEquals(109, album.seasons.last().index)
        assertEquals("7721391" + 109.toString().padStart(12, '0'), album.seasons.last().seriesId)

        val page = CatalogPayloadParserV2.parseCatalogPage(
            """{"items":[{"id":"$albumId","title":"大明：刚修成金丹，你诛我九族","episode_count":109,"is_album":true}]}"""
        )
        assertTrue(page.items.single().isAlbum)
        assertEquals(albumId, page.items.single().id)
    }
}
