package com.beixiaoguo.domain.v2

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI

/** Conservative adapter for the nested catalog and playback envelopes observed in V1/Core V2. */
object CatalogPayloadParserV2 {
    private val collectionKeys = listOf(
        "items", "list", "series", "feed", "cards", "works", "results", "videos",
        "series_list", "seriesList", "series_items", "seriesItems", "video_list", "videoList",
        "video_data", "videoData", "short_plays", "shortPlays", "short_play_list", "shortPlayList",
        "search_items", "searchItems", "search_result_list", "searchResultList", "search_results",
        "searchResults", "cell_data", "cellData", "data_list", "dataList", "short_drama_list", "shortDramaList"
    )
    private val containerKeys = listOf(
        "data", "result", "payload", "response", "content", "series", "detail", "work", "catalog",
        "search_result", "searchResult", "hot_search", "hotSearch", "page", "search",
        "tab_data", "tabData", "book_data", "bookData", "search_response", "searchResponse",
        "result_data", "resultData", "hot_search_data", "hotSearchData"
    )
    private val itemContainerKeys = listOf(
        "series", "series_info", "seriesInfo", "book", "book_info", "bookInfo",
        "video_detail", "videoDetail", "detail", "work", "card", "item"
    )

    fun parseCatalogPage(raw: String, sourceId: String = "beixiaoguo-core"): CatalogPageV2 {
        val root = parseObject(raw) ?: parseArray(raw)?.let { JSONObject().put("items", it) }
            ?: throw IllegalStateException("Core V2 catalog response is not JSON.")
        throwIfFailure(root, "catalog")
        val containers = collectContainers(root)
        val candidates = mutableListOf<Pair<JSONArray, List<WorkCardV2>>>()
        for (container in containers) {
            for (key in collectionKeys) {
                val rows = container.optJSONArray(key) ?: continue
                val cards = buildList {
                    for (index in 0 until rows.length()) {
                        val item = rows.optJSONObject(index) ?: continue
                        val itemRows = listOf(item) + itemContainerKeys.mapNotNull(item::optJSONObject)
                        val id = firstText(itemRows, "id", "series_id", "seriesId", "series_id_str",
                            "book_id", "bookId", "short_id", "vid", "video_id", "videoId", "item_id", "itemId", "id_str")
                        val title = firstText(itemRows, "title", "series_title", "seriesTitle", "name",
                            "seriesName", "book_name", "bookName", "video_title", "videoTitle")
                        if (id.isBlank() || title.isBlank()) continue
                        add(
                            WorkCardV2(
                                id = id,
                                title = title,
                                description = firstText(itemRows, "description", "intro", "series_intro", "abstract", "synopsis"),
                                coverUrl = firstText(itemRows, "cover_url", "cover_uri", "cover", "coverUrl",
                                    "series_cover", "image_url", "thumb", "thumb_url"),
                                episodeCount = firstInt(itemRows, "episode_count", "episodeCount", "episode_cnt",
                                    "episodes_count", "total_episodes", "serial_count"),
                                sourceId = sourceId,
                                online = firstText(itemRows, "online", "online_status", "onlineStatus", "status"),
                                publishAt = firstText(itemRows, "publish_at", "publishAt", "publish_date", "publishDate", "date")
                                    .takeUnless { it.startsWith("0001-01-01") }.orEmpty(),
                                heat = firstText(itemRows, "heat", "heat_value", "heatValue", "play_count", "playCount"),
                                note = firstText(itemRows, "note", "status_text", "statusText"),
                                isAlbum = firstBoolean(itemRows, "is_album", "isAlbum") ?: false,
                            )
                        )
                    }
                }.distinctBy { it.hardKey }
                candidates.add(rows to cards)
            }
        }
        val chosen = candidates.filter { it.second.isNotEmpty() }.maxByOrNull { it.second.size }
            ?: candidates.firstOrNull { it.first.length() > 0 }
            ?: candidates.firstOrNull()
            ?: throw IllegalStateException("Core V2 catalog response has no recognized result list.")
        if (chosen.first.length() > 0 && chosen.second.isEmpty()) {
            throw IllegalStateException("Catalog rows had no usable series ID/title.")
        }
        val cursor = firstText(containers, "cursor", "next_cursor", "nextCursor", "next_offset",
            "nextOffset", "page_token", "pageToken", "page_cursor", "pageCursor", "next")
        val hasMore = firstBoolean(containers, "has_more", "hasMore") ?: cursor.isNotBlank()
        val dateRows = firstArray(containers, "dates", "date_list", "dateList", "available_dates",
            "availableDates", "release_dates", "releaseDates")
        val dates = buildList {
            for (index in 0 until minOf(dateRows?.length() ?: 0, 128)) {
                val item = dateRows?.opt(index)
                val rawDate = if (item is JSONObject) {
                    firstText(listOf(item), "date", "value", "day", "publish_at", "publishAt")
                } else item?.toString().orEmpty()
                val normalized = rawDate.trim().replace("-", "").replace("/", "")
                if (normalized.matches(Regex("\\d{8}"))) add(normalized)
            }
        }.distinct().sortedDescending()
        return CatalogPageV2(
            chosen.second,
            cursor.takeIf { hasMore && it.isNotBlank() }.orEmpty(),
            hasMore && cursor.isNotBlank(),
            dates,
        )
    }

    /** Parses normalized Core V2 payloads and the legacy lynx_data envelope used by older service responses. */
    fun parseHotBoards(raw: String, sourceId: String = "beixiaoguo-core"): List<HotBoardV2> {
        val root = parseHotRoot(raw) ?: return emptyList()
        throwIfFailure(root, "hot search")
        val containers = collectHotContainers(root)
        val boardArrays = buildList {
            for (container in containers) {
                listOf("boards", "hot_search_boards", "board_list", "tabs", "groups")
                    .mapNotNullTo(this) { key -> container.optJSONArray(key) }
                val cellName = firstText(listOf(container), "cell_name", "cellName").lowercase()
                if (cellName in setOf("board", "boards", "hot_search_boards", "hot search boards") ||
                    container.optJSONArray("cell_data") != null || container.optJSONArray("cellData") != null
                ) {
                    (container.optJSONArray("cell_data") ?: container.optJSONArray("cellData"))?.let(::add)
                }
            }
        }

        // Select candidates by successfully parsed rows, not by raw array length.
        val parsedCandidates = boardArrays
            .asSequence()
            .filter { it.length() > 0 }
            .map { parseHotBoardArray(it, sourceId) }
            .filter { it.isNotEmpty() }
            .toList()
        if (parsedCandidates.isNotEmpty()) {
            return parsedCandidates
                .maxByOrNull { boards -> boards.sumOf { it.items.size } }
                .orEmpty()
                .distinctBy { board -> board.name to board.items.joinToString("|") { it.card.hardKey } }
        }

        // Some Core/backend versions return a flat ranked catalogue without a boards wrapper.
        val flatCards = runCatching { parseCatalogPage(raw, sourceId).items }.getOrDefault(emptyList())
        return if (flatCards.isEmpty()) emptyList() else listOf(
            HotBoardV2(
                name = "热搜榜",
                items = flatCards.take(50).mapIndexed { index, card ->
                    RankedWorkV2(card = card, rank = index + 1, score = card.heat)
                },
            ),
        )
    }

    private fun parseHotBoardArray(array: JSONArray, sourceId: String): List<HotBoardV2> = buildList {
        for (boardIndex in 0 until minOf(array.length(), 16)) {
            val board = array.optJSONObject(boardIndex) ?: continue
            val boardName = firstText(listOf(board), "name", "title", "tab_name", "cell_name", "cellName")
                .ifBlank { "热搜榜" }
            val rows = firstArray(
                listOf(board), "items", "list", "series", "works", "cards",
                "video_data", "videoData", "data_list", "dataList", "hot_list", "hotList",
            ) ?: continue
            val ranked = parseRankedRows(rows, sourceId)
            if (ranked.isNotEmpty()) add(HotBoardV2(boardName, ranked))
        }
    }

    private fun parseRankedRows(rows: JSONArray, sourceId: String): List<RankedWorkV2> = buildList {
        for (itemIndex in 0 until minOf(rows.length(), 50)) {
            val item = rows.optJSONObject(itemIndex) ?: continue
            val itemRows = listOf(item) + itemContainerKeys.mapNotNull(item::optJSONObject)
            val id = firstText(itemRows, "series_id", "seriesId", "series_id_str", "id", "book_id", "bookId",
                "short_id", "vid", "item_id", "itemId", "video_id", "videoId")
            val title = firstText(itemRows, "title", "series_title", "seriesTitle", "name",
                "seriesName", "book_name", "bookName", "video_title", "videoTitle")
            if (id.isBlank() || title.isBlank()) continue
            val card = WorkCardV2(
                id = id,
                title = title,
                description = firstText(itemRows, "description", "intro", "series_intro", "abstract", "synopsis"),
                coverUrl = firstText(itemRows, "cover_url", "coverUrl", "cover", "cover_uri", "series_cover",
                    "thumb_url", "thumb", "image_url"),
                episodeCount = firstInt(itemRows, "episode_count", "episodeCount", "episode_cnt",
                    "episodes_count", "total_episodes", "serial_count"),
                sourceId = sourceId,
                online = firstText(itemRows, "online", "online_status", "onlineStatus", "status"),
                publishAt = firstText(itemRows, "publish_at", "publishAt", "publish_date", "publishDate", "date")
                    .takeUnless { it.startsWith("0001-01-01") }.orEmpty(),
                heat = firstText(itemRows, "search_score", "searchScore", "heat", "heat_value", "heatValue",
                    "score", "play_count", "playCount", "rec_text", "recText", "card_tips", "cardTips"),
                note = firstText(itemRows, "note", "status_text", "statusText", "tag", "tag_text"),
            )
            val rank = firstInt(listOf(item), "position", "rank", "ranking")
                .takeIf { it > 0 } ?: (itemIndex + 1)
            add(RankedWorkV2(card = card, rank = rank, score = card.heat))
        }
    }.distinctBy { it.card.hardKey }

    /** A bounded non-secret structure summary used when a Core response parsed to no rows. */
    fun summarizePayloadSchema(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return "empty(0B)"
        val root = parseHotRoot(trimmed) ?: return "non_json(chars=${trimmed.length})"
        val output = mutableListOf<String>()

        fun appendObject(path: String, value: JSONObject, maxFields: Int) {
            val keys = value.keys()
            var count = 0
            while (keys.hasNext() && count < maxFields && output.size < 18) {
                val key = keys.next()
                val child = value.opt(key)
                val field = when (child) {
                    is JSONArray -> "$key[len=${child.length()}]"
                    is JSONObject -> {
                        val nested = mutableListOf<String>()
                        val nestedKeys = child.keys()
                        while (nestedKeys.hasNext() && nested.size < 6) {
                            val nestedKey = nestedKeys.next()
                            val nestedValue = child.opt(nestedKey)
                            nested += when (nestedValue) {
                                is JSONArray -> "$nestedKey[len=${nestedValue.length()}]"
                                is JSONObject -> "$nestedKey{object}"
                                is String -> "$nestedKey(str:${nestedValue.length})"
                                is Number, is Boolean -> "$nestedKey=$nestedValue"
                                else -> "$nestedKey=null"
                            }
                        }
                        "$key{${nested.joinToString(",")}}"
                    }
                    is String -> "$key(str:${child.length})"
                    is Number, is Boolean -> "$key=$child"
                    else -> "$key=null"
                }
                output += if (path.isBlank()) field else "$path.$field"
                count++
            }
        }

        appendObject("", root, 10)
        // Include shallow nested object/array counts; don't expose URLs or any response values.
        val containers = collectHotContainers(root)
        containers.asSequence()
            .drop(1)
            .take(4)
            .forEachIndexed { index, container -> appendObject("nested$index", container, 8) }
        val byteCount = trimmed.toByteArray(Charsets.UTF_8).size
        return "bytes=$byteCount; ${output.joinToString("; ")}".take(260)
    }

    /**
     * Parses the Core V2 CatalogAlbum operation. The album is a collection container;
     * its seasons are separate playable series and must never reuse the album ID.
     */
    fun parseCatalogAlbum(raw: String, requestedId: String): CatalogAlbumV2 {
        require(requestedId.isNotBlank()) { "album ID must not be blank." }
        val root = parseObject(raw)
            ?: throw IllegalStateException("Core V2 album response is not JSON.")
        throwIfFailure(root, "catalog album")
        val upstreamAlbum = when (val value = root.optJSONObject("data")?.opt("album_data")) {
            is JSONObject -> value
            is String -> parseObject(value)
                ?: throw IllegalStateException("Core V2 album_data is not valid JSON.")
            else -> null
        }
        val albumRoot = upstreamAlbum ?: root
        val containers = collectContainers(albumRoot)
        val id = firstText(containers, "id", "album_id_str", "album_id").ifBlank { requestedId }
        if (id != requestedId) {
            throw IllegalStateException("Core V2 album ID did not match the requested collection.")
        }
        val title = firstText(containers, "title", "album_title")
        if (title.isBlank()) {
            throw IllegalStateException("Core V2 album response has no title.")
        }
        val description = firstText(containers, "description", "album_intro")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(4096)
        val cover = firstText(containers, "cover_url", "album_cover", "cover").take(2048)
        val isEpisodeCollection = firstBoolean(containers, "is_episode_collection", "isEpisodeCollection") ?: false
        val rows = firstArray(containers, "seasons", "series_list", "video_list", "video_detail_list")
        val seasons = buildList {
            for (index in 0 until minOf(rows?.length() ?: 0, 2_000)) {
                val item = rows?.optJSONObject(index) ?: continue
                val seasonRows = listOf(item) + itemContainerKeys.mapNotNull(item::optJSONObject)
                val seriesId = firstText(
                    seasonRows, "series_id", "series_id_str", "seriesId", "id", "id_str"
                )
                if (!isValidCatalogNumericId(seriesId)) continue
                val seasonTitle = firstText(
                    seasonRows, "title", "series_title", "seriesTitle", "name"
                ).take(512)
                val sourceSeasonIndex = firstInt(seasonRows, "index", "season_index", "seasonIndex")
                val childVideoIndex = item.optJSONArray("video_list")?.optJSONObject(0)
                    ?.let { firstInt(listOf(it), "vid_index") } ?: 0
                val seasonIndex = sourceSeasonIndex.takeIf { it > 0 }
                    ?: childVideoIndex.takeIf { isEpisodeCollection && it > 0 }
                    ?: index + 1
                add(
                    CatalogAlbumSeasonV2(
                        seriesId = seriesId,
                        title = seasonTitle,
                        index = seasonIndex,
                        coverUrl = firstText(
                            seasonRows, "cover_url", "series_cover", "cover", "image_url"
                        ).take(2048),
                        episodeCount = firstInt(
                            seasonRows, "episode_count", "episode_cnt", "episodeCount"
                        ),
                        status = firstInt(seasonRows, "status", "series_status"),
                    )
                )
            }
        }.distinctBy { it.seriesId }
        val seasonCount = firstInt(containers, "season_count", "season_cnt")
            .takeIf { it > 0 } ?: seasons.size
        return CatalogAlbumV2(
            id = id,
            title = title.take(512),
            description = description,
            coverUrl = cover,
            seasonCount = maxOf(seasonCount, if (isEpisodeCollection) seasons.size else 0),
            seasons = seasons,
            isEpisodeCollection = isEpisodeCollection,
        )
    }

    private fun isValidCatalogNumericId(value: String): Boolean =
        value.length in 4..25 && value.all { it in '0'..'9' }

    /**
     * Parses structured search suggestions while preserving their submitted keyword.
     * Core V2 may return normalized rows ({text, keyword, kind}) or upstream
     * query_result_v2 rows ({name, keyword, word_type}).
     */
    fun parseSearchSuggestions(raw: String): List<SearchSuggestionV2> {
        val root = parseHotRoot(raw) ?: return emptyList()
        val containers = collectHotContainers(root)
        val result = linkedMapOf<String, SearchSuggestionV2>()

        fun append(item: Any?) {
            val suggestion = when (item) {
                is String -> {
                    val text = item.trim()
                    if (text.isBlank() || text.length > 128 || text.any { it.code < 32 || it.code == 127 }) {
                        null
                    } else SearchSuggestionV2(text = text, keyword = text)
                }
                is JSONObject -> {
                    val rows = listOf(item) + itemContainerKeys.mapNotNull(item::optJSONObject)
                    val text = firstText(
                        rows, "text", "name", "title", "word", "query",
                        "series_title", "seriesTitle", "search_word", "searchWord"
                    )
                    if (text.isBlank() || text.length > 128 || text.any { it.code < 32 || it.code == 127 }) {
                        null
                    } else {
                        val rawKeyword = firstText(
                            rows, "keyword", "series_id_str", "series_id", "seriesId", "id"
                        )
                        val keyword = rawKeyword.takeIf { it.isNotBlank() && it.length <= 128 } ?: text
                        SearchSuggestionV2(
                            text = text,
                            keyword = keyword,
                            kind = firstInt(rows, "kind", "word_type", "type").coerceAtLeast(0),
                        )
                    }
                }
                else -> null
            }
            if (suggestion != null) {
                result.putIfAbsent(suggestion.text.lowercase(), suggestion)
            }
        }

        val candidateKeys = listOf(
            "suggestions", "query_result_v2", "suggest_result", "suggestResult",
            "items", "words", "query_result", "queryResult", "search_terms", "searchTerms", "data"
        )
        for (container in containers) {
            for (key in candidateKeys) {
                val rows = container.optJSONArray(key) ?: continue
                for (index in 0 until minOf(rows.length(), 60)) {
                    append(rows.opt(index))
                    if (result.size >= 24) return result.values.take(24)
                }
            }
            // Some Core FFI envelopes expose suggestion rows as individual objects
            // under data rather than wrapping them in a named suggestions array.
            if (container.has("text") || container.has("name") ||
                (container.has("keyword") && (container.has("title") || container.has("query")))
            ) {
                append(container)
            }
            if (result.size >= 24) break
        }
        return result.values.take(24)
    }

    /** Parses hot-search and suggestion terms across normalized and legacy nested JSON envelopes. */
    fun parseHotTerms(raw: String, preferred: String? = null): List<String> {
        val root = parseHotRoot(raw) ?: return emptyList()
        val containers = collectHotContainers(root)
        val result = linkedSetOf<String>()

        fun addTerm(rawTerm: String) {
            val term = rawTerm.trim()
            if (term.isNotEmpty() && term.length <= 128 && term.none { it.code == 10 || it.code == 13 } &&
                result.none { it.equals(term, ignoreCase = true) }
            ) result += term
        }
        fun collectRows(rows: JSONArray, topicMode: Boolean = false) {
            for (index in 0 until minOf(rows.length(), 60)) {
                when (val item = rows.opt(index)) {
                    is String -> addTerm(item)
                    is JSONObject -> addTerm(
                        if (topicMode) firstText(listOf(item), "query", "keyword", "text", "title", "name", "word")
                        else firstText(listOf(item), "text", "title", "name", "word", "keyword", "query",
                            "series_title", "seriesTitle", "search_word", "searchWord")
                    )
                }
                if (result.size >= 24) return
            }
        }

        val orderedKeys = (listOfNotNull(preferred) + listOf(
            "guesses", "suggestions", "suggest_result", "suggestResult", "items", "words", "topics",
            "query_result", "queryResult", "query_result_v2", "search_terms", "searchTerms",
            "hot_words", "hotWords", "data_v1", "dataV1", "video_data", "videoData",
            "video_topic", "videoTopic", "cell_data", "cellData"
        )).distinct()
        for (container in containers) {
            for (key in orderedKeys) {
                container.optJSONArray(key)?.let {
                    collectRows(it, topicMode = key.contains("topic", ignoreCase = true))
                }
                if (result.size >= 24) break
            }
            val boardArrays = listOf("boards", "hot_search_boards", "board_list", "tabs", "groups", "cell_data", "cellData")
                .mapNotNull { key -> container.optJSONArray(key) }
            for (boards in boardArrays) {
                for (boardIndex in 0 until minOf(boards.length(), 16)) {
                    val board = boards.optJSONObject(boardIndex) ?: continue
                    listOf("items", "list", "words", "topics", "video_topic", "videoTopic", "video_data", "videoData")
                        .forEach { key ->
                            board.optJSONArray(key)?.let {
                                collectRows(it, topicMode = key.contains("topic", ignoreCase = true))
                            }
                        }
                    if (result.size >= 24) break
                }
                if (result.size >= 24) break
            }
            if (result.size >= 24) break
        }
        return result.take(24)
    }

    private fun parseHotRoot(raw: String): JSONObject? {
        var candidate = raw.trim()
        repeat(3) {
            parseObject(candidate)?.let { return it }
            parseArray(candidate)?.let { return JSONObject().put("items", it) }
            val unwrapped = runCatching {
                (org.json.JSONTokener(candidate).nextValue() as? String)
            }.getOrNull() ?: return null
            if (unwrapped == candidate) return null
            candidate = unwrapped.trim()
        }
        return null
    }

    /** Bounded traversal that also unwraps JSON encoded inside legacy lynx_data strings. */
    private fun collectHotContainers(root: JSONObject): List<JSONObject> {
        val result = mutableListOf<JSONObject>()
        val seen = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<JSONObject, Boolean>())
        val jsonTextKeys = setOf(
            "data", "result", "payload", "response", "content", "lynx_data", "lynxData",
            "hot_search", "hotSearch", "raw_data", "rawData", "response_body", "responseBody",
        )
        class Walker(
            private val output: MutableList<JSONObject>,
            private val seenObjects: MutableSet<JSONObject>,
            private val encodedJsonKeys: Set<String>,
        ) {
            fun visitArray(array: JSONArray, depth: Int) {
                if (depth > 8 || output.size >= 256) return
                for (index in 0 until minOf(array.length(), 64)) {
                    when (val item = array.opt(index)) {
                        is JSONObject -> visitObject(item, depth + 1)
                        is JSONArray -> visitArray(item, depth + 1)
                    }
                    if (output.size >= 256) return
                }
            }

            fun visitObject(value: JSONObject, depth: Int) {
                if (depth > 8 || output.size >= 256 || !seenObjects.add(value)) return
                output += value
                val keys = value.keys()
                while (keys.hasNext() && output.size < 256) {
                    val key = keys.next()
                    when (val child = value.opt(key)) {
                        is JSONObject -> visitObject(child, depth + 1)
                        is JSONArray -> visitArray(child, depth + 1)
                        is String -> if (key in encodedJsonKeys) {
                            val nested = child.trim()
                            if (nested.startsWith("{")) {
                                runCatching { JSONObject(nested) }.getOrNull()?.let { visitObject(it, depth + 1) }
                            } else if (nested.startsWith("[")) {
                                runCatching { JSONArray(nested) }.getOrNull()?.let { visitArray(it, depth + 1) }
                            }
                        }
                    }
                }
            }
        }
        Walker(result, seen, jsonTextKeys).visitObject(root, 0)
        return result
    }

    fun parseSeriesSeasons(raw: String): List<SeriesSeasonV2> {
        val rootArray = parseArray(raw)
        val rootObject = parseObject(raw)
        val arrays = buildList {
            rootArray?.let { add(it) }
            if (rootObject != null) {
                val containers = collectContainers(rootObject)
                for (container in containers) {
                    for (key in listOf("data", "seasons", "series", "items", "list", "video_data", "videoData")) {
                        container.optJSONArray(key)?.let { add(it) }
                    }
                }
            }
        }
        val rows = arrays.maxByOrNull { it.length() } ?: return emptyList()
        val result = buildList {
            for (index in 0 until rows.length()) {
                val item = rows.optJSONObject(index) ?: continue
                val nestedRows = listOf(item) + listOfNotNull(
                    item.optJSONObject("series"),
                    item.optJSONObject("season"),
                    item.optJSONObject("video_data"),
                )
                val id = firstText(nestedRows, "series_id", "series_id_str", "seriesID", "id", "video_id", "videoId")
                val title = firstText(nestedRows, "title", "series_title", "seriesTitle", "name")
                if (id.isBlank() || title.isBlank()) continue
                add(
                    SeriesSeasonV2(
                        seriesId = id,
                        title = title,
                        index = firstInt(nestedRows, "index", "season_index", "seasonIndex", "series_index").takeIf { it > 0 }
                            ?: index + 1,
                        coverUrl = firstText(nestedRows, "cover_url", "cover", "series_cover", "image_url"),
                        episodeCount = firstInt(nestedRows, "episode_count", "episode_cnt", "episodeCount"),
                        status = firstInt(nestedRows, "status", "series_status"),
                    )
                )
            }
        }.distinctBy { it.seriesId }.sortedBy { it.index }
        return result
    }

    fun parseSeriesDetail(raw: String, fallback: WorkCardV2? = null): WorkDetailV2 {
        val root = parseObject(raw) ?: throw IllegalStateException("Core V2 detail response is not JSON.")
        throwIfFailure(root, "detail")
        val rows = collectContainers(root)
        val title = firstText(rows, "title", "series_title", "name").ifBlank { fallback?.title ?: "未命名短剧" }
        val synopsis = firstText(rows, "description", "intro", "series_intro", "synopsis").ifBlank { fallback?.description.orEmpty() }
        val cover = firstText(rows, "cover_url", "cover", "cover_uri", "series_cover", "coverUrl", "image_url", "thumb", "thumb_url")
            .ifBlank { fallback?.coverUrl.orEmpty() }
        val id = firstText(rows, "id", "series_id", "seriesId", "book_id", "bookId").ifBlank { fallback?.id.orEmpty() }
        val episodeArray = firstArray(rows, "episodes", "episode_list", "episodeList", "episode_items", "episodeItems",
            "video_list", "videoList", "video_items", "videoItems", "items", "list") ?: root.optJSONArray("episodes") ?: JSONArray()
        val episodes = buildList {
            for (index in 0 until episodeArray.length()) {
                val item = episodeArray.optJSONObject(index) ?: continue
                val episodeRows = listOf(item) + listOfNotNull(
                    item.optJSONObject("episode"), item.optJSONObject("video"),
                    item.optJSONObject("video_detail"), item.optJSONObject("videoDetail")
                )
                val episodeId = firstText(episodeRows, "id", "episode_id", "episodeId", "item_id", "itemId",
                    "vid", "video_id", "videoId")
                if (episodeId.isBlank()) continue
                val number = firstInt(episodeRows, "number", "episode_number", "episodeNumber", "seq").takeIf { it > 0 } ?: index + 1
                val episodeTitle = firstText(episodeRows, "title", "name", "episode_title", "episodeTitle")
                    .ifBlank { "第" + number + "集" }
                val durationMs = firstLong(episodeRows, "duration_ms", "durationMs").takeIf { it > 0L }
                    ?: firstLong(episodeRows, "duration_seconds", "durationSeconds").takeIf { it > 0L }?.times(1000L)
                    ?: firstLong(episodeRows, "duration").coerceAtLeast(0L) * 1000L
                val playabilityKnown = firstBoolean(episodeRows, "playability_known", "playabilityKnown") ?: true
                val playable = if (!playabilityKnown) true else (firstBoolean(episodeRows, "playable") ?: true)
                val contentType = firstInt(episodeRows, "content_type", "contentType")
                    .takeIf { it in 1..7 || it in 1000..1004 } ?: 0
                add(EpisodeV2(episodeId, episodeTitle, index, durationMs.coerceAtLeast(0L), playable, contentType))
            }
        }
        val reportedCount = firstInt(rows, "episode_count", "episodeCount", "episode_cnt", "episodes_count", "total_episodes", "totalEpisodeCount")
        val count = when {
            reportedCount > 0 -> reportedCount
            episodes.isNotEmpty() -> episodes.size
            else -> fallback?.episodeCount ?: 0
        }
        return WorkDetailV2(
            WorkCardV2(id, title, synopsis, cover, count, fallback?.sourceId ?: "beixiaoguo-core"),
            episodes,
            synopsis,
        )
    }

    /** Only returns selected stream metadata; never materializes key_material or raw resolver JSON. */
    fun parsePlaybackSource(raw: String, requestedEpisodeId: String): PlaybackSourceV2 {
        val root = parseObject(raw) ?: throw IllegalStateException("Core V2 playback response is not JSON.")
        val rows = collectContainers(root)
        val envelope = rows.firstOrNull { it.has("selected_stream") || it.has("playback") } ?: root
        if (firstBoolean(rows, "success", "ok") == false) {
            val kind = envelope.optJSONObject("failure")?.optString("kind").orEmpty().take(64)
            throw IllegalStateException(if (kind.isBlank()) "Core V2 could not resolve this episode." else "Playback resolve failed: $kind")
        }
        val selected = envelope.optJSONObject("selected_stream")
            ?: throw IllegalStateException("Core V2 did not select a playable stream.")
        val playback = envelope.optJSONObject("playback")
        val upstreamUrl = nonNullString(selected, "url").ifBlank { nonNullString(playback ?: JSONObject(), "url") }
        val uri = runCatching { URI(upstreamUrl) }.getOrNull()
        require(uri != null && uri.scheme.equals("https", true) && !uri.host.isNullOrBlank() &&
            uri.userInfo == null && uri.rawFragment == null) {
            "Core V2 selected an invalid or non-HTTPS playback URL."
        }
        val protection = envelope.optJSONObject("protection")
        val protectedFlag = if (protection?.has("selected_stream_protected") == true)
            protection.optBoolean("selected_stream_protected", false) else selected.optBoolean("protected", false)
        if (protectedFlag && protection?.optBoolean("cenc_proxy_decryption_armed", false) != true) {
            throw IllegalStateException("Protected stream is not armed for Core V2 CENC proxy decryption.")
        }
        val durationSeconds = playback?.optLong("duration_seconds", 0L)?.coerceAtLeast(0L) ?: 0L
        val variants = parsePlaybackVariants(playback?.optJSONArray("streams"), selected)
        return PlaybackSourceV2(
            episodeId = requestedEpisodeId,
            upstreamUrl = upstreamUrl,
            isProtected = protectedFlag,
            definition = nonNullString(selected, "definition").ifBlank { nonNullString(selected, "quality") }.take(80),
            codec = nonNullString(selected, "codec").take(40),
            width = selected.optInt("width", 0).coerceIn(0, 16384),
            height = selected.optInt("height", 0).coerceIn(0, 16384),
            durationMs = durationSeconds * 1000L,
            variants = variants,
        )
    }

    /**
     * Keeps only safe selection metadata. Variants are selected by asking Core to
     * resolve again with the requested quality/codec; Android never proxies a
     * candidate URL directly, so CENC key registration always follows Core selection.
     */
    private fun parsePlaybackVariants(
        streamArray: JSONArray?,
        selected: JSONObject,
    ): List<PlaybackVariantV2> {
        val result = mutableListOf<PlaybackVariantV2>()
        val seen = HashSet<String>()
        fun append(item: JSONObject) {
            val url = nonNullString(item, "url")
            val uri = runCatching { URI(url) }.getOrNull()
            if (uri == null || !uri.scheme.equals("https", true) || uri.host.isNullOrBlank() ||
                uri.userInfo != null || uri.rawFragment != null
            ) return
            val hls = item.optBoolean("hls", false)
            val dash = item.optBoolean("dash", false)
            val path = uri.path.orEmpty().lowercase()
            val protected = item.optBoolean("protected", false)
            // Match Core V2 is_cenc_manifest_stream: reject HLS and .mpd manifests,
            // while allowing dynamic-DASH protected fMP4 streams.
            if (protected && (hls || path.endsWith(".m3u8") || (dash && path.endsWith(".mpd")))) return
            val definition = nonNullString(item, "definition").take(80)
            val quality = nonNullString(item, "quality").take(80)
            val codec = nonNullString(item, "codec").take(40)
            val width = item.optInt("width", 0).coerceIn(0, 16384)
            val height = item.optInt("height", 0).coerceIn(0, 16384)
            val bitrate = item.optLong("bitrate", 0L).coerceAtLeast(0L)
            val identity = listOf(definition, quality, codec, width.toString(), height.toString(), protected.toString()).joinToString("|")
            if (identity.isBlank() || !seen.add(identity)) return
            result += PlaybackVariantV2(definition, quality, codec, width, height, bitrate, protected, hls, dash)
        }
        if (streamArray != null) {
            for (index in 0 until minOf(streamArray.length(), 32)) {
                streamArray.optJSONObject(index)?.let(::append)
            }
        }
        // Ensure the currently selected item is present, even if the backend omits it from streams[].
        append(selected)
        return result.sortedWith(
            compareByDescending<PlaybackVariantV2> { maxOf(it.width, it.height) }
                .thenByDescending { it.bitrate }
                .thenBy { it.codec }
        )
    }

    private fun collectContainers(root: JSONObject): List<JSONObject> {
        val result = mutableListOf<JSONObject>()
        val seen = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<JSONObject, Boolean>())
        fun visit(value: JSONObject, depth: Int) {
            if (depth > 5 || !seen.add(value)) return
            result.add(value)
            for (key in containerKeys) {
                value.optJSONObject(key)?.let { visit(it, depth + 1) }
            }
            for (key in containerKeys) {
                val array = value.optJSONArray(key) ?: continue
                for (i in 0 until minOf(array.length(), 32)) array.optJSONObject(i)?.let { visit(it, depth + 1) }
            }
        }
        visit(root, 0)
        return result
    }

    private fun throwIfFailure(root: JSONObject, operation: String) {
        if (firstBoolean(collectContainers(root), "success", "ok") == false) {
            val error = root.optJSONObject("error")
            val code = error?.optString("code").orEmpty().take(48)
            throw IllegalStateException(operation + " failed" + if (code.isBlank()) "" else ": $code")
        }
    }

    private fun parseObject(raw: String): JSONObject? = runCatching { JSONObject(raw) }.getOrNull()
    private fun parseArray(raw: String): JSONArray? = runCatching { JSONArray(raw) }.getOrNull()

    private fun firstText(rows: List<JSONObject>, vararg keys: String): String {
        for (row in rows) for (key in keys) {
            val value = row.opt(key)
            if (value == null || value === JSONObject.NULL) continue
            if (value is String && value.isNotBlank() && !value.equals("null", true)) return value.trim()
            if (value is Number) return value.toString()
            if (value is Boolean) return value.toString()
        }
        return ""
    }

    private fun nonNullString(row: JSONObject, key: String): String {
        val value = row.opt(key)
        if (value == null || value === JSONObject.NULL) return ""
        return value.toString().trim().takeUnless { it.equals("null", true) }.orEmpty()
    }

    private fun firstInt(rows: List<JSONObject>, vararg keys: String): Int =
        firstLong(rows, *keys).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()

    private fun firstLong(rows: List<JSONObject>, vararg keys: String): Long {
        for (row in rows) for (key in keys) {
            when (val value = row.opt(key)) {
                is Number -> return value.toLong().coerceAtLeast(0L)
                is String -> value.toLongOrNull()?.let { return it.coerceAtLeast(0L) }
            }
        }
        return 0L
    }

    private fun firstArray(rows: List<JSONObject>, vararg keys: String): JSONArray? {
        for (row in rows) for (key in keys) row.optJSONArray(key)?.let { return it }
        return null
    }

    private fun firstBoolean(rows: List<JSONObject>, vararg keys: String): Boolean? {
        for (row in rows) for (key in keys) {
            if (!row.has(key) || row.isNull(key)) continue
            return row.optBoolean(key, false)
        }
        return null
    }
}
