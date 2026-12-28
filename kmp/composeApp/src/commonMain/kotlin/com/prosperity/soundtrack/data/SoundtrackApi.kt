package com.prosperity.soundtrack.data

import com.prosperity.soundtrack.*
import com.prosperity.soundtrack.model.*
import io.ktor.client.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*

object SoundtrackApi {
    const val REPO_API = "https://api.github.com/repos/prosperity-music/localised-soundtracks"
    const val REPO_ISSUE_NEW = "https://github.com/prosperity-music/localised-soundtracks/issues/new"
    private const val OAUTH_WORKER = "https://localised-soundtrack-oauth.black-firefly-294e.workers.dev"
    private const val ORACLE_API = "https://api.prosperitymusic.site"
    private const val RAW_DB = "https://raw.githubusercontent.com/prosperity-music/localised-soundtracks/main/db.min.json"
    private const val CDN_DB = "https://cdn.jsdelivr.net/gh/prosperity-music/localised-soundtracks@main/db.min.json"
    private const val RAW_INFO = "https://raw.githubusercontent.com/prosperity-music/localised-soundtracks/main/I.md"
    private const val SAAVN_API = "https://www.jiosaavn.com/api.php"
    private const val YTM_API = "https://music.youtube.com/youtubei/v1"
    private const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36"

    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        prettyPrint = true
        encodeDefaults = false
    }

    private val client = createKtorHttpClient()

    private fun proxied(targetUrl: String): String =
        if (isWebPlatform) "$OAUTH_WORKER/proxy?url=${urlEncode(targetUrl)}" else targetUrl

    fun loadSavedAuth(): Pair<String, String> = loadSavedAuthPlatform()

    fun saveAuth(token: String, user: String) = saveAuthPlatform(token, user)

    fun clearAuth() = clearAuthPlatform()

    fun openUrl(url: String) = openExternalUrl(url)

    suspend fun loadDb(): List<MovieEntry> = withContext(ioDispatcher) {
        loadLocalTextFile(listOf("db.min.json", "../db.min.json", "P:/pan-india-music-db/db.min.json"))?.let { text ->
            try { return@withContext json.decodeFromString<DbBundle>(text).movies } catch (_: Exception) {}
        }
        val ts = currentTimeMillis()
        val urls = if (isWebPlatform) listOf("$RAW_DB?v=$ts", CDN_DB, "db.min.json?v=$ts") else listOf("$RAW_DB?v=$ts", CDN_DB)
        for (url in urls) {
            try {
                val res = client.get(url) { if (!isWebPlatform) header("User-Agent", UA) }
                if (res.status.isSuccess()) {
                    return@withContext json.decodeFromString<DbBundle>(res.bodyAsText()).movies
                }
            } catch (_: Exception) {}
        }
        emptyList()
    }

    suspend fun loadInfoMd(): String = withContext(ioDispatcher) {
        loadLocalTextFile(listOf("I.md", "../I.md", "P:/pan-india-music-db/I.md"))?.let { return@withContext it }
        val urls = if (isWebPlatform) listOf("I.md?v=${currentTimeMillis()}", "$RAW_INFO?v=${currentTimeMillis()}") else listOf("$RAW_INFO?v=${currentTimeMillis()}")
        for (url in urls) {
            try {
                val res = client.get(url) { if (!isWebPlatform) header("User-Agent", UA) }
                if (res.status.isSuccess()) return@withContext res.bodyAsText()
            } catch (_: Exception) {}
        }
        ""
    }

    // --- JioSaavn ---
    suspend fun searchJioSaavnAlbums(query: String): List<SearchAlbumResult> =
        searchJioSaavnAlbumsPaged(query, 1).items

    suspend fun searchJioSaavnAlbumsPaged(query: String, page: Int = 1): PagedAlbumResult = withContext(ioDispatcher) {
        val q = urlEncode(query)
        val perPage = 50
        val url = proxied("$SAAVN_API?__call=search.getAlbumResults&_format=json&_marker=0&api_version=4&ctx=web6dot0&q=$q&n=$perPage&p=$page")
        val res = client.get(url) { if (!isWebPlatform) header("User-Agent", UA) }
        if (!res.status.isSuccess()) error("JioSaavn HTTP ${res.status.value}")
        val root = json.parseToJsonElement(res.bodyAsText()).jsonObject
        val total = root["total"]?.jsonPrimitive?.intOrNull
            ?: root["total"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
            ?: 0
        val results = root["results"]?.jsonArray ?: return@withContext PagedAlbumResult(emptyList(), total, null)
        val items = results.mapNotNull { el ->
            val o = el.jsonObject
            val id = o["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val more = o["more_info"]?.jsonObject
            val music = more?.get("music")?.jsonPrimitive?.contentOrNull
                ?: o["music"]?.jsonPrimitive?.contentOrNull ?: ""
            val songCount = more?.get("song_count")?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
            val year = o["year"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
            val lang = o["language"]?.jsonPrimitive?.contentOrNull?.lowercase() ?: ""
            val img = (o["image"]?.jsonPrimitive?.contentOrNull ?: "").replace("150x150", "500x500")
            SearchAlbumResult(
                source = "saavn",
                id = id,
                title = o["title"]?.jsonPrimitive?.contentOrNull ?: "",
                year = year,
                language = lang,
                subtitle = listOfNotNull(
                    year?.toString(),
                    lang.ifBlank { null },
                    if (songCount > 0) "$songCount songs" else null,
                ).joinToString(" · "),
                image = img,
                songCount = songCount,
            )
        }
        val next = if (items.isNotEmpty() && ((total > 0 && page * perPage < total) || (total == 0 && items.size >= perPage))) {
            (page + 1).toString()
        } else null
        PagedAlbumResult(items = items, total = total, nextToken = next)
    }

    suspend fun getJioSaavnAlbum(albumId: String): FetchedAlbum = withContext(ioDispatcher) {
        val aid = urlEncode(albumId)
        val url = proxied("$SAAVN_API?__call=content.getAlbumDetails&_format=json&_marker=0&api_version=4&ctx=web6dot0&albumid=$aid")
        val res = client.get(url) { if (!isWebPlatform) header("User-Agent", UA) }
        if (!res.status.isSuccess()) error("JioSaavn HTTP ${res.status.value}")
        val a = json.parseToJsonElement(res.bodyAsText()).jsonObject
        val albumLang = a["language"]?.jsonPrimitive?.contentOrNull?.lowercase() ?: ""
        val albumImg = a["image"]?.jsonPrimitive?.contentOrNull ?: ""
        val songs = (a["list"]?.jsonArray ?: JsonArray(emptyList())).map { el ->
            val s = el.jsonObject
            val more = s["more_info"]?.jsonObject
            val artistMap = more?.get("artistMap")?.jsonObject
            val arr = artistMap?.get("singers")?.jsonArray
                ?: artistMap?.get("primary_artists")?.jsonArray
                ?: JsonArray(emptyList())
            val singers = arr.mapNotNull { it.jsonObject["name"]?.jsonPrimitive?.contentOrNull }
                .filter { it.isNotBlank() }
                .joinToString(", ")
                .ifBlank { s["subtitle"]?.jsonPrimitive?.contentOrNull ?: "" }
            val sid = s["id"]?.jsonPrimitive?.contentOrNull ?: ""
            FetchedSong(
                title = decodeHtml(s["title"]?.jsonPrimitive?.contentOrNull ?: ""),
                singers = decodeHtml(singers),
                durationSec = more?.get("duration")?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0,
                language = (s["language"]?.jsonPrimitive?.contentOrNull ?: albumLang).lowercase(),
                jioSaavnId = if (sid.isNotBlank()) "jio_$sid" else "",
                coverUrl = (s["image"]?.jsonPrimitive?.contentOrNull ?: albumImg).replace("150x150", "500x500"),
                previewUrl = more?.get("vlink")?.jsonPrimitive?.contentOrNull ?: "",
            )
        }
        val musicDir = a["more_info"]?.jsonObject?.get("music")?.jsonPrimitive?.contentOrNull
            ?: songs.firstOrNull()?.singers ?: ""
        FetchedAlbum(
            title = decodeHtml(a["title"]?.jsonPrimitive?.contentOrNull ?: ""),
            year = a["year"]?.jsonPrimitive?.contentOrNull?.toIntOrNull(),
            language = albumLang,
            musicDirector = decodeHtml(musicDir),
            imageUrl = albumImg.replace("150x150", "500x500"),
            songs = songs,
        )
    }

    // --- YT Music (Albums only: MPREb_) ---
    private val ytmContext = buildJsonObject {
        putJsonObject("client") {
            put("clientName", "WEB_REMIX")
            put("clientVersion", "1.20260707.12.00")
            put("hl", "en")
            put("gl", "IN")
        }
    }

    suspend fun searchYtmAlbums(query: String): List<SearchAlbumResult> =
        searchYtmAlbumsPaged(query, null).items

    suspend fun searchYtmAlbumsPaged(query: String, continuation: String? = null): PagedAlbumResult = withContext(ioDispatcher) {
        val body = buildJsonObject {
            put("context", ytmContext)
            if (continuation.isNullOrBlank()) {
                put("query", query)
                put("params", "Eg-KAQwIABAAGAEgACgAMABqChAEEAMQCRAFEAo%3D")
            } else {
                put("continuation", continuation)
            }
        }
        val res = client.post(proxied("$YTM_API/search?prettyPrint=false")) {
            if (!isWebPlatform) header("User-Agent", UA)
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }
        if (!res.status.isSuccess()) error("YT Music HTTP ${res.status.value}")
        val data = json.parseToJsonElement(res.bodyAsText()).jsonObject

        val shelves = mutableListOf<JsonObject>()
        if (continuation.isNullOrBlank()) {
            val sections = data["contents"]?.jsonObject
                ?.get("tabbedSearchResultsRenderer")?.jsonObject
                ?.get("tabs")?.jsonArray?.firstOrNull()?.jsonObject
                ?.get("tabRenderer")?.jsonObject
                ?.get("content")?.jsonObject
                ?.get("sectionListRenderer")?.jsonObject
                ?.get("contents")?.jsonArray ?: JsonArray(emptyList())
            sections.forEach { sec ->
                sec.jsonObject["musicShelfRenderer"]?.jsonObject?.let { shelves.add(it) }
            }
        } else {
            data["continuationContents"]?.jsonObject
                ?.get("musicShelfContinuation")?.jsonObject
                ?.let { shelves.add(it) }
        }

        val out = mutableListOf<SearchAlbumResult>()
        var nextCont: String? = null
        for (shelf in shelves) {
            if (nextCont == null) {
                nextCont = shelf["continuations"]?.jsonArray?.firstOrNull()?.jsonObject
                    ?.get("nextContinuationData")?.jsonObject
                    ?.get("continuation")?.jsonPrimitive?.contentOrNull
            }
            val items = shelf["contents"]?.jsonArray ?: continue
            for (it in items) {
                val r = it.jsonObject["musicResponsiveListItemRenderer"]?.jsonObject ?: continue
                val browseId = r["navigationEndpoint"]?.jsonObject
                    ?.get("browseEndpoint")?.jsonObject
                    ?.get("browseId")?.jsonPrimitive?.contentOrNull ?: continue
                if (!browseId.startsWith("MPREb_")) continue
                val flex = r["flexColumns"]?.jsonArray ?: continue
                val title = flex.getOrNull(0)?.jsonObject
                    ?.get("musicResponsiveListItemFlexColumnRenderer")?.jsonObject
                    ?.get("text")?.jsonObject
                    ?.get("runs")?.jsonArray?.firstOrNull()?.jsonObject
                    ?.get("text")?.jsonPrimitive?.contentOrNull ?: ""
                val subtitle = flex.getOrNull(1)?.jsonObject
                    ?.get("musicResponsiveListItemFlexColumnRenderer")?.jsonObject
                    ?.get("text")?.jsonObject
                    ?.get("runs")?.jsonArray
                    ?.joinToString("") { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull ?: "" } ?: ""
                val thumbs = r["thumbnail"]?.jsonObject
                    ?.get("musicThumbnailRenderer")?.jsonObject
                    ?.get("thumbnail")?.jsonObject
                    ?.get("thumbnails")?.jsonArray
                val img = thumbs?.lastOrNull()?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull ?: ""
                val yr = Regex("\\b(19|20)\\d{2}\\b").find(subtitle)?.value?.toIntOrNull()
                out.add(SearchAlbumResult(source = "ytm", id = browseId, title = title, year = yr, subtitle = yr?.toString() ?: "", image = img))
            }
        }
        PagedAlbumResult(items = out.take(50), total = out.size, nextToken = nextCont)
    }

    suspend fun searchJioSaavnSongs(query: String): List<FetchedSong> = withContext(ioDispatcher) {
        val q = urlEncode(query)
        val url = proxied("$SAAVN_API?__call=search.getResults&_format=json&_marker=0&api_version=4&ctx=web6dot0&q=$q&n=10&p=1")
        val res = client.get(url) { if (!isWebPlatform) header("User-Agent", UA) }
        if (!res.status.isSuccess()) return@withContext emptyList()
        val root = json.parseToJsonElement(res.bodyAsText()).jsonObject
        val results = root["results"]?.jsonArray ?: return@withContext emptyList()
        results.mapNotNull { el ->
            val o = el.jsonObject
            val id = o["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val more = o["more_info"]?.jsonObject
            val artistMap = more?.get("artistMap")?.jsonObject
            val singers = artistMap?.get("primary_artists")?.jsonArray
                ?.mapNotNull { it.jsonObject["name"]?.jsonPrimitive?.contentOrNull }
                ?.joinToString(", ")
                ?.ifBlank { null }
                ?: more?.get("singers")?.jsonPrimitive?.contentOrNull ?: ""
            val dur = more?.get("duration")?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                ?: o["duration"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
            val img = (o["image"]?.jsonPrimitive?.contentOrNull ?: "").replace("150x150", "500x500")
            val rawTitle = o["title"]?.jsonPrimitive?.contentOrNull ?: ""
            val cleanHtmlTitle = rawTitle.replace("&quot;", "\"").replace("&amp;", "&").replace("&#039;", "'")
            FetchedSong(
                title = cleanHtmlTitle,
                singers = singers,
                durationSec = dur,
                language = o["language"]?.jsonPrimitive?.contentOrNull?.lowercase() ?: "",
                jioSaavnId = id,
                coverUrl = img,
                album = (more?.get("album")?.jsonPrimitive?.contentOrNull ?: "").replace("&quot;", "\"").replace("&amp;", "&"),
                albumId = more?.get("album_id")?.jsonPrimitive?.contentOrNull ?: "",
            )
        }
    }

    suspend fun searchYtmSongs(query: String): List<FetchedSong> = withContext(ioDispatcher) {
        val body = buildJsonObject {
            put("context", ytmContext)
            put("query", query)
        }
        val res = client.post(proxied("$YTM_API/search?prettyPrint=false")) {
            if (!isWebPlatform) header("User-Agent", UA)
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }
        if (!res.status.isSuccess()) return@withContext emptyList()
        val data = json.parseToJsonElement(res.bodyAsText()).jsonObject
        val sections = data["contents"]?.jsonObject
            ?.get("tabbedSearchResultsRenderer")?.jsonObject
            ?.get("tabs")?.jsonArray?.firstOrNull()?.jsonObject
            ?.get("tabRenderer")?.jsonObject
            ?.get("content")?.jsonObject
            ?.get("sectionListRenderer")?.jsonObject
            ?.get("contents")?.jsonArray ?: return@withContext emptyList()

        val out = mutableListOf<FetchedSong>()
        val seenVids = mutableSetOf<String>()
        fun collectRenderers(el: JsonElement): List<JsonObject> {
            val resList = mutableListOf<JsonObject>()
            if (el is JsonObject) {
                el["musicResponsiveListItemRenderer"]?.jsonObject?.let { resList += it }
                el["musicCardShelfRenderer"]?.jsonObject?.get("contents")?.jsonArray?.forEach { resList += collectRenderers(it) }
                el["musicShelfRenderer"]?.jsonObject?.get("contents")?.jsonArray?.forEach { resList += collectRenderers(it) }
                el["itemSectionRenderer"]?.jsonObject?.get("contents")?.jsonArray?.forEach { resList += collectRenderers(it) }
            }
            return resList
        }
        for (sec in sections) {
            for (r in collectRenderers(sec)) {
                val vid = r["playlistItemData"]?.jsonObject?.get("videoId")?.jsonPrimitive?.contentOrNull
                    ?: r["navigationEndpoint"]?.jsonObject?.get("watchEndpoint")?.jsonObject?.get("videoId")?.jsonPrimitive?.contentOrNull
                    ?: continue
                if (!seenVids.add(vid)) continue
                val flex = r["flexColumns"]?.jsonArray ?: continue
                val title = flex.getOrNull(0)?.jsonObject
                    ?.get("musicResponsiveListItemFlexColumnRenderer")?.jsonObject
                    ?.get("text")?.jsonObject
                    ?.get("runs")?.jsonArray?.firstOrNull()?.jsonObject
                    ?.get("text")?.jsonPrimitive?.contentOrNull ?: ""
                val runs = flex.getOrNull(1)?.jsonObject
                    ?.get("musicResponsiveListItemFlexColumnRenderer")?.jsonObject
                    ?.get("text")?.jsonObject
                    ?.get("runs")?.jsonArray ?: JsonArray(emptyList())
                val subtitleText = runs.joinToString("") { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull ?: "" }
                val firstRun = runs.firstOrNull()?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull?.trim() ?: ""
                if (firstRun.equals("Video", ignoreCase = true) || firstRun.equals("Podcast", ignoreCase = true) || firstRun.equals("Episode", ignoreCase = true)) {
                    continue
                }
                val durMatch = Regex("""(\d+):(\d{2})""").find(subtitleText)
                val dur = durMatch?.let { m ->
                    (m.groupValues[1].toIntOrNull() ?: 0) * 60 + (m.groupValues[2].toIntOrNull() ?: 0)
                } ?: 0
                val singers = runs.firstOrNull()?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull ?: ""
                var albTitle = ""
                var albId = ""
                for (runEl in runs) {
                    val ro = runEl.jsonObject
                    val bid = ro["navigationEndpoint"]?.jsonObject?.get("browseEndpoint")?.jsonObject?.get("browseId")?.jsonPrimitive?.contentOrNull ?: ""
                    if (bid.startsWith("MPREb_")) {
                        albId = bid
                        albTitle = ro["text"]?.jsonPrimitive?.contentOrNull ?: ""
                        break
                    }
                }
                val thumbs = r["thumbnail"]?.jsonObject
                    ?.get("musicThumbnailRenderer")?.jsonObject
                    ?.get("thumbnail")?.jsonObject
                    ?.get("thumbnails")?.jsonArray
                val img = thumbs?.lastOrNull()?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull ?: ""
                out.add(
                    FetchedSong(
                        title = title,
                        singers = singers,
                        durationSec = dur,
                        ytId = vid,
                        coverUrl = img,
                        album = albTitle,
                        ytAlbumId = albId,
                    )
                )
            }
        }
        out.take(10)
    }

    suspend fun getYtmAlbum(browseId: String): FetchedAlbum = withContext(ioDispatcher) {
        val body = buildJsonObject {
            put("context", ytmContext)
            put("browseId", browseId)
        }
        val res = client.post(proxied("$YTM_API/browse?prettyPrint=false")) {
            if (!isWebPlatform) header("User-Agent", UA)
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }
        if (!res.status.isSuccess()) error("YT Music HTTP ${res.status.value}")
        val data = json.parseToJsonElement(res.bodyAsText()).jsonObject
        val twoCol = data["contents"]?.jsonObject?.get("twoColumnBrowseResultsRenderer")?.jsonObject
        val header = twoCol?.get("tabs")?.jsonArray?.firstOrNull()?.jsonObject
            ?.get("tabRenderer")?.jsonObject
            ?.get("content")?.jsonObject
            ?.get("sectionListRenderer")?.jsonObject
            ?.get("contents")?.jsonArray?.firstOrNull()?.jsonObject
            ?.get("musicResponsiveHeaderRenderer")?.jsonObject
        val title = header?.get("title")?.jsonObject?.get("runs")?.jsonArray?.firstOrNull()?.jsonObject
            ?.get("text")?.jsonPrimitive?.contentOrNull ?: ""
        val headerThumbs = header?.get("thumbnail")?.jsonObject
            ?.get("musicThumbnailRenderer")?.jsonObject
            ?.get("thumbnail")?.jsonObject
            ?.get("thumbnails")?.jsonArray
        val headerImg = headerThumbs?.lastOrNull()?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull ?: ""
        val headerSub = header?.get("subtitle")?.jsonObject?.get("runs")?.jsonArray
            ?.joinToString("") { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull ?: "" } ?: ""
        val headerYr = Regex("\\b(19|20)\\d{2}\\b").find(headerSub)?.value?.toIntOrNull()
        val shelf = twoCol?.get("secondaryContents")?.jsonObject
            ?.get("sectionListRenderer")?.jsonObject
            ?.get("contents")?.jsonArray?.firstOrNull()?.jsonObject
            ?.get("musicShelfRenderer")?.jsonObject
        val songs = mutableListOf<FetchedSong>()
        for (it in (shelf?.get("contents")?.jsonArray ?: JsonArray(emptyList()))) {
            val r = it.jsonObject["musicResponsiveListItemRenderer"]?.jsonObject ?: continue
            val vid = r["playlistItemData"]?.jsonObject?.get("videoId")?.jsonPrimitive?.contentOrNull
                ?: r["overlay"]?.jsonObject?.get("musicItemThumbnailOverlayRenderer")?.jsonObject
                    ?.get("content")?.jsonObject?.get("musicPlayButtonRenderer")?.jsonObject
                    ?.get("playNavigationEndpoint")?.jsonObject?.get("watchEndpoint")?.jsonObject
                    ?.get("videoId")?.jsonPrimitive?.contentOrNull ?: continue
            val flex = r["flexColumns"]?.jsonArray ?: continue
            val stitle = flex.getOrNull(0)?.jsonObject
                ?.get("musicResponsiveListItemFlexColumnRenderer")?.jsonObject
                ?.get("text")?.jsonObject?.get("runs")?.jsonArray?.firstOrNull()?.jsonObject
                ?.get("text")?.jsonPrimitive?.contentOrNull ?: ""
            val singers = (flex.getOrNull(1)?.jsonObject
                ?.get("musicResponsiveListItemFlexColumnRenderer")?.jsonObject
                ?.get("text")?.jsonObject?.get("runs")?.jsonArray
                ?.joinToString("") { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull ?: "" } ?: "")
                .split("•").firstOrNull()?.trim() ?: ""
            val durText = r["fixedColumns"]?.jsonArray?.firstOrNull()?.jsonObject
                ?.get("musicResponsiveListItemFixedColumnRenderer")?.jsonObject
                ?.get("text")?.jsonObject?.get("runs")?.jsonArray?.firstOrNull()?.jsonObject
                ?.get("text")?.jsonPrimitive?.contentOrNull ?: ""
            songs.add(FetchedSong(title = stitle, singers = singers, durationSec = parseDurationText(durText), ytId = vid, coverUrl = headerImg))
        }
        FetchedAlbum(title = title, year = headerYr, imageUrl = headerImg, songs = songs)
    }

    private fun decodeHtml(s: String): String = s
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#039;", "'")
        .replace("&#39;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")

    private fun parseDurationText(text: String): Int {
        val parts = text.trim().split(":").mapNotNull { it.toIntOrNull() }
        return when (parts.size) {
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            else -> 0
        }
    }

    // --- iTunes ---
    suspend fun searchItunesAlbums(query: String): List<SearchAlbumResult> = withContext(ioDispatcher) {
        val q = urlEncode(query)
        val res = client.get("https://itunes.apple.com/search?term=$q&entity=album&country=IN&limit=8") {
            if (!isWebPlatform) header("User-Agent", UA)
        }
        if (!res.status.isSuccess()) error("iTunes HTTP ${res.status.value}")
        val root = json.parseToJsonElement(res.bodyAsText()).jsonObject
        (root["results"]?.jsonArray ?: JsonArray(emptyList())).mapNotNull { el ->
            val a = el.jsonObject
            val cid = a["collectionId"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val year = a["releaseDate"]?.jsonPrimitive?.contentOrNull?.take(4)?.toIntOrNull()
            val artist = a["artistName"]?.jsonPrimitive?.contentOrNull ?: ""
            val img = (a["artworkUrl100"]?.jsonPrimitive?.contentOrNull ?: "").replace("100x100", "300x300")
            SearchAlbumResult(
                source = "itunes",
                id = cid,
                title = a["collectionName"]?.jsonPrimitive?.contentOrNull ?: "",
                year = year,
                subtitle = listOfNotNull(year?.toString(), artist.ifBlank { null }).joinToString(" · "),
                image = img,
            )
        }
    }

    suspend fun getItunesAlbum(collectionId: String): FetchedAlbum = withContext(ioDispatcher) {
        val cid = urlEncode(collectionId)
        val res = client.get("https://itunes.apple.com/lookup?id=$cid&entity=song&country=IN") {
            if (!isWebPlatform) header("User-Agent", UA)
        }
        if (!res.status.isSuccess()) error("iTunes HTTP ${res.status.value}")
        val root = json.parseToJsonElement(res.bodyAsText()).jsonObject
        val results = root["results"]?.jsonArray ?: JsonArray(emptyList())
        val col = results.firstOrNull { it.jsonObject["wrapperType"]?.jsonPrimitive?.contentOrNull == "collection" }?.jsonObject
        val tracks = results.filter { it.jsonObject["wrapperType"]?.jsonPrimitive?.contentOrNull == "track" }.map { el ->
            val t = el.jsonObject
            FetchedSong(
                title = t["trackName"]?.jsonPrimitive?.contentOrNull ?: "",
                singers = t["artistName"]?.jsonPrimitive?.contentOrNull ?: "",
                durationSec = ((t["trackTimeMillis"]?.jsonPrimitive?.longOrNull ?: 0L) / 1000L).toInt(),
            )
        }
        FetchedAlbum(
            title = col?.get("collectionName")?.jsonPrimitive?.contentOrNull ?: "",
            year = col?.get("releaseDate")?.jsonPrimitive?.contentOrNull?.take(4)?.toIntOrNull(),
            musicDirector = col?.get("artistName")?.jsonPrimitive?.contentOrNull ?: "",
            songs = tracks,
        )
    }

    // --- GitHub OAuth ---
    fun startOAuthLogin(onToken: (String) -> Unit) = startOAuthLoginPlatform(OAUTH_WORKER, onToken)

    private suspend fun getWithOptionalAuth(url: String, token: String, acceptJson: Boolean = false): HttpResponse? = try {
        val res = client.get(url) {
            if (token.isNotBlank()) header("Authorization", "Bearer $token")
            if (acceptJson) header("Accept", "application/vnd.github+json")
            if (!isWebPlatform) header("User-Agent", UA)
        }
        if (res.status.isSuccess() || token.isBlank()) res
        else client.get(url) {
            if (acceptJson) header("Accept", "application/vnd.github+json")
            if (!isWebPlatform) header("User-Agent", UA)
        }
    } catch (_: Exception) { null }

    suspend fun checkGhUser(token: String): Pair<String?, Int> = withContext(ioDispatcher) {
        try {
            val res = client.get("https://api.github.com/user") {
                header("Authorization", "Bearer $token")
                if (!isWebPlatform) header("User-Agent", UA)
            }
            if (!res.status.isSuccess()) return@withContext null to res.status.value
            val login = json.parseToJsonElement(res.bodyAsText()).jsonObject["login"]?.jsonPrimitive?.contentOrNull
            login to res.status.value
        } catch (_: Exception) {
            null to 0
        }
    }

    suspend fun fetchGhUser(token: String): String? = checkGhUser(token).first

    suspend fun loadPendingIssues(token: String, me: String): List<PendingIssue> = withContext(ioDispatcher) {
        val res = getWithOptionalAuth("$REPO_API/issues?state=all&per_page=100", token) ?: return@withContext emptyList()
        if (!res.status.isSuccess()) return@withContext emptyList()
        val list = json.parseToJsonElement(res.bodyAsText()).jsonArray
        val regex = Regex("```json\\s*(\\{[\\s\\S]*?\\})\\s*```")
        val meLow = me.lowercase()
        coroutineScope {
            list.map { el ->
                async {
                    val it = el.jsonObject
                    val body = it["body"]?.jsonPrimitive?.contentOrNull ?: ""
                    val m = regex.find(body) ?: return@async null
                    val patch = try { json.decodeFromString<ArtworkPatch>(m.groupValues[1]) } catch (_: Exception) { return@async null }
                    val num = it["number"]?.jsonPrimitive?.intOrNull ?: return@async null
                    val title = it["title"]?.jsonPrimitive?.contentOrNull ?: ""
                    val login = it["user"]?.jsonObject?.get("login")?.jsonPrimitive?.contentOrNull ?: "user"
                    val labels = it["labels"]?.jsonArray?.mapNotNull { l -> l.jsonObject["name"]?.jsonPrimitive?.contentOrNull } ?: emptyList()

                    var up = it["reactions"]?.jsonObject?.get("+1")?.jsonPrimitive?.intOrNull ?: 0
                    var down = it["reactions"]?.jsonObject?.get("-1")?.jsonPrimitive?.intOrNull ?: 0
                    var myVote: String? = null
                    val myIds = mutableListOf<Long>()
                    try {
                        val rr = getWithOptionalAuth("$REPO_API/issues/$num/reactions?per_page=100", token)
                        if (rr != null && rr.status.isSuccess()) {
                            val rlist = json.parseToJsonElement(rr.bodyAsText()).jsonArray
                            val plus = LinkedHashSet<String>()
                            val minus = LinkedHashSet<String>()
                            for (rel in rlist) {
                                val r = rel.jsonObject
                                val u = r["user"]?.jsonObject?.get("login")?.jsonPrimitive?.contentOrNull?.lowercase() ?: continue
                                val content = r["content"]?.jsonPrimitive?.contentOrNull ?: continue
                                if (content == "+1") plus.add(u) else if (content == "-1") minus.add(u)
                                if (meLow.isNotBlank() && u == meLow && (content == "+1" || content == "-1")) {
                                    myVote = content
                                    r["id"]?.jsonPrimitive?.longOrNull?.let { id -> myIds.add(id) }
                                }
                            }
                            up = plus.count { it !in minus }
                            down = minus.count { it !in plus }
                            if (myIds.size != 1) myVote = null
                        }
                    } catch (_: Exception) {}
                    PendingIssue(num, title, login, labels, patch, up, down, myVote, myIds)
                }
            }.awaitAll().filterNotNull()
        }
    }

    suspend fun voteOnIssue(token: String, issue: PendingIssue, content: String): PendingIssue = withContext(ioDispatcher) {
        val nextVote = if (issue.myVote == content) null else content
        for (id in issue.myVoteIds) {
            client.delete("$REPO_API/issues/${issue.number}/reactions/$id") {
                header("Authorization", "Bearer $token")
                header("Accept", "application/vnd.github+json")
                if (!isWebPlatform) header("User-Agent", UA)
            }
        }
        val newIds = mutableListOf<Long>()
        if (nextVote != null) {
            val postRes = client.post("$REPO_API/issues/${issue.number}/reactions") {
                header("Authorization", "Bearer $token")
                header("Accept", "application/vnd.github+json")
                if (!isWebPlatform) header("User-Agent", UA)
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject { put("content", nextVote) }.toString())
            }
            if (postRes.status.isSuccess()) {
                val created = json.parseToJsonElement(postRes.bodyAsText()).jsonObject
                created["id"]?.jsonPrimitive?.longOrNull?.let { newIds.add(it) }
            }
        }
        val nextUp = (issue.uniqueUp - (if (issue.myVote == "+1") 1 else 0) + (if (nextVote == "+1") 1 else 0)).coerceAtLeast(0)
        val nextDown = (issue.uniqueDown - (if (issue.myVote == "-1") 1 else 0) + (if (nextVote == "-1") 1 else 0)).coerceAtLeast(0)
        issue.copy(uniqueUp = nextUp, uniqueDown = nextDown, myVote = nextVote, myVoteIds = newIds)
    }

    suspend fun createAndVotePoll(
        token: String,
        me: String,
        movie: MovieEntry,
        songSlug: String,
        lang: String,
        content: String,
    ): PendingIssue? = withContext(ioDispatcher) {
        val s = if (songSlug.isNotBlank()) movie.songs.find { it.slug == songSlug } else null
        val v = if (s != null && lang.isNotBlank()) s.versions[lang] else null
        val phone = if (s != null) {
            v?.coverUrl?.ifBlank { null }
                ?: (if (lang.isNotBlank()) movie.artwork?.phoneCoversByLang?.get(lang) else null)
                ?: movie.artwork?.phoneCoverUrl ?: ""
        } else {
            (if (lang.isNotBlank()) movie.artwork?.phoneCoversByLang?.get(lang) else null)
                ?: movie.artwork?.phoneCoverUrl ?: ""
        }
        val wide = if (s != null) {
            s.tvWideUrl.ifBlank { null }
                ?: (if (lang.isNotBlank()) movie.artwork?.tvWideByLang?.get(lang)?.url else null)
                ?: movie.artwork?.tvWideUrl ?: ""
        } else {
            (if (lang.isNotBlank()) movie.artwork?.tvWideByLang?.get(lang)?.url else null)
                ?: movie.artwork?.tvWideUrl ?: ""
        }
        val patch = ArtworkPatch(
            movieSlug = movie.movieSlug,
            mode = if (s != null) "song" else "movie",
            lang = lang,
            songSlug = s?.slug ?: "",
            phone = phone,
            wide = wide,
            position = s?.tvPosition?.ifBlank { null } ?: movie.artwork?.tvPosition ?: "center",
        )
        val title = if (s != null) {
            "Artwork: ${movie.movie} — ${s.canonicalTitle} (${lang.ifBlank { "default" }})"
        } else {
            "Artwork: ${movie.movie} (${lang.ifBlank { "default" }})"
        }
        val body = "### Artwork Poll\n\n```json\n${json.encodeToString(patch)}\n```"
        val res = client.post("$REPO_API/issues") {
            header("Authorization", "Bearer $token")
            header("Accept", "application/vnd.github+json")
            if (!isWebPlatform) header("User-Agent", UA)
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject { put("title", title); put("body", body) }.toString())
        }
        if (!res.status.isSuccess()) return@withContext null
        val created = json.parseToJsonElement(res.bodyAsText()).jsonObject
        val num = created["number"]?.jsonPrimitive?.intOrNull ?: return@withContext null
        val rRes = client.post("$REPO_API/issues/$num/reactions") {
            header("Authorization", "Bearer $token")
            header("Accept", "application/vnd.github+json")
            if (!isWebPlatform) header("User-Agent", UA)
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject { put("content", content) }.toString())
        }
        val rId = if (rRes.status.isSuccess()) {
            json.parseToJsonElement(rRes.bodyAsText()).jsonObject["id"]?.jsonPrimitive?.longOrNull
        } else null
        PendingIssue(
            number = num,
            title = title,
            userLogin = me.ifBlank { "user" },
            labels = emptyList(),
            patch = patch,
            uniqueUp = if (content == "+1") 1 else 0,
            uniqueDown = if (content == "-1") 1 else 0,
            myVote = content,
            myVoteIds = listOfNotNull(rId),
        )
    }

    suspend fun loadMovieComments(token: String, me: String, issueNumber: Int): List<IssueComment> = withContext(ioDispatcher) {
        val res = client.get("$REPO_API/issues/$issueNumber/comments?per_page=50") {
            if (token.isNotBlank()) header("Authorization", "Bearer $token")
            if (!isWebPlatform) header("User-Agent", UA)
        }
        if (!res.status.isSuccess()) return@withContext emptyList()
        val meLow = me.lowercase()
        val arr = json.parseToJsonElement(res.bodyAsText()).jsonArray
        arr.mapNotNull { el ->
            val c = el.jsonObject
            val login = c["user"]?.jsonObject?.get("login")?.jsonPrimitive?.contentOrNull ?: "user"
            if (login.endsWith("[bot]")) return@mapNotNull null
            val cid = c["id"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
            val createdAt = c["created_at"]?.jsonPrimitive?.contentOrNull?.take(10) ?: ""
            val body = c["body"]?.jsonPrimitive?.contentOrNull ?: ""
            var up = c["reactions"]?.jsonObject?.get("+1")?.jsonPrimitive?.intOrNull ?: 0
            var down = c["reactions"]?.jsonObject?.get("-1")?.jsonPrimitive?.intOrNull ?: 0
            var myVote: String? = null
            val myIds = mutableListOf<Long>()
            val total = c["reactions"]?.jsonObject?.get("total_count")?.jsonPrimitive?.intOrNull ?: 0
            if (token.isNotBlank() || total > 0) {
                try {
                    val rr = client.get("$REPO_API/issues/comments/$cid/reactions?per_page=100") {
                        if (token.isNotBlank()) header("Authorization", "Bearer $token")
                        if (!isWebPlatform) header("User-Agent", UA)
                    }
                    if (rr.status.isSuccess()) {
                        val rlist = json.parseToJsonElement(rr.bodyAsText()).jsonArray
                        val plus = LinkedHashSet<String>()
                        val minus = LinkedHashSet<String>()
                        for (rel in rlist) {
                            val r = rel.jsonObject
                            val u = r["user"]?.jsonObject?.get("login")?.jsonPrimitive?.contentOrNull?.lowercase() ?: continue
                            val ct = r["content"]?.jsonPrimitive?.contentOrNull ?: continue
                            if (ct == "+1") plus.add(u) else if (ct == "-1") minus.add(u)
                            if (meLow.isNotBlank() && u == meLow && (ct == "+1" || ct == "-1")) {
                                myVote = ct
                                r["id"]?.jsonPrimitive?.longOrNull?.let { myIds.add(it) }
                            }
                        }
                        up = plus.count { it !in minus }
                        down = minus.count { it !in plus }
                    }
                } catch (_: Exception) {}
            }
            IssueComment(cid, login, createdAt, body, up, down, myVote, myIds)
        }
    }

    suspend fun postIssueComment(token: String, issueNumber: Int, text: String): Boolean = withContext(ioDispatcher) {
        val res = client.post("$REPO_API/issues/$issueNumber/comments") {
            header("Authorization", "Bearer $token")
            header("Accept", "application/vnd.github+json")
            if (!isWebPlatform) header("User-Agent", UA)
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject { put("body", text) }.toString())
        }
        res.status.isSuccess()
    }

    suspend fun reactToComment(token: String, comment: IssueComment, content: String): IssueComment = withContext(ioDispatcher) {
        val nextVote = if (comment.myVote == content) null else content
        for (id in comment.myIds) {
            client.delete("$REPO_API/issues/comments/${comment.id}/reactions/$id") {
                header("Authorization", "Bearer $token")
                header("Accept", "application/vnd.github+json")
                if (!isWebPlatform) header("User-Agent", UA)
            }
        }
        val newIds = mutableListOf<Long>()
        if (nextVote != null) {
            val res = client.post("$REPO_API/issues/comments/${comment.id}/reactions") {
                header("Authorization", "Bearer $token")
                header("Accept", "application/vnd.github+json")
                if (!isWebPlatform) header("User-Agent", UA)
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject { put("content", nextVote) }.toString())
            }
            if (res.status.isSuccess()) {
                json.parseToJsonElement(res.bodyAsText()).jsonObject["id"]?.jsonPrimitive?.longOrNull?.let { newIds.add(it) }
            }
        }
        val nextUp = (comment.up - (if (comment.myVote == "+1") 1 else 0) + (if (nextVote == "+1") 1 else 0)).coerceAtLeast(0)
        val nextDown = (comment.down - (if (comment.myVote == "-1") 1 else 0) + (if (nextVote == "-1") 1 else 0)).coerceAtLeast(0)
        comment.copy(up = nextUp, down = nextDown, myVote = nextVote, myIds = newIds)
    }

    suspend fun submitIssue(token: String, title: String, body: String, labels: List<String> = emptyList()): Int? = withContext(ioDispatcher) {
        val payload = buildJsonObject {
            put("title", title)
            put("body", body)
            if (labels.isNotEmpty()) putJsonArray("labels") { labels.forEach { add(it) } }
        }
        val res = client.post("$REPO_API/issues") {
            header("Authorization", "Bearer $token")
            header("Accept", "application/vnd.github+json")
            if (!isWebPlatform) header("User-Agent", UA)
            contentType(ContentType.Application.Json)
            setBody(payload.toString())
        }
        if (!res.status.isSuccess()) return@withContext null
        json.parseToJsonElement(res.bodyAsText()).jsonObject["number"]?.jsonPrimitive?.intOrNull
    }

    suspend fun updateIssue(token: String, issueNumber: Int, title: String, body: String): Boolean = withContext(ioDispatcher) {
        val payload = buildJsonObject {
            put("title", title)
            put("body", body)
        }
        val res = client.patch("$REPO_API/issues/$issueNumber") {
            header("Authorization", "Bearer $token")
            header("Accept", "application/vnd.github+json")
            if (!isWebPlatform) header("User-Agent", UA)
            contentType(ContentType.Application.Json)
            setBody(payload.toString())
        }
        res.status.isSuccess()
    }

    suspend fun searchTmdbMovies(query: String): List<TmdbMovieItem> = withContext(ioDispatcher) {
        val q = query.trim()
        if (q.length < 2) return@withContext emptyList()
        val res = client.get("$ORACLE_API/tmdb/search?q=${urlEncode(q)}")
        if (!res.status.isSuccess()) return@withContext emptyList()
        val arr = json.parseToJsonElement(res.bodyAsText()).jsonObject["results"]?.jsonArray ?: return@withContext emptyList()
        arr.mapNotNull { el ->
            val obj = el.jsonObject
            val id = obj["tmdb_id"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
            val title = obj["title"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            TmdbMovieItem(
                tmdbId = id,
                title = title,
                year = obj["year"]?.jsonPrimitive?.intOrNull,
                lang = obj["lang"]?.jsonPrimitive?.contentOrNull ?: "",
                posterUrl = obj["poster_url"]?.jsonPrimitive?.contentOrNull ?: "",
                backdropUrl = obj["backdrop_url"]?.jsonPrimitive?.contentOrNull ?: "",
            )
        }
    }

    suspend fun getTmdbMovieDetail(tmdbId: Int, forceRefresh: Boolean = false): TmdbMovieDetail? = withContext(ioDispatcher) {
        val url = if (forceRefresh) "$ORACLE_API/tmdb/movie/$tmdbId?nocache=1" else "$ORACLE_API/tmdb/movie/$tmdbId"
        val res = client.get(url)
        if (!res.status.isSuccess()) return@withContext null
        val obj = json.parseToJsonElement(res.bodyAsText()).jsonObject
        TmdbMovieDetail(
            tmdbId = tmdbId,
            title = obj["title"]?.jsonPrimitive?.contentOrNull ?: "",
            year = obj["year"]?.jsonPrimitive?.intOrNull,
            musicDirector = obj["music_director"]?.jsonPrimitive?.contentOrNull ?: "",
            posters = obj["posters"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList(),
            backdrops = obj["backdrops"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList(),
        )
    }

    suspend fun loadUserContributions(token: String, username: String): List<UserContribution> = withContext(ioDispatcher) {
        if (username.isBlank()) return@withContext emptyList()
        val u = urlEncode(username)
        val res = getWithOptionalAuth("$REPO_API/issues?creator=$u&state=all&per_page=50", token, acceptJson = true)
            ?: return@withContext emptyList()
        if (!res.status.isSuccess()) return@withContext emptyList()
        val arr = json.parseToJsonElement(res.bodyAsText()).jsonArray
        arr.mapNotNull { el ->
            val obj = el.jsonObject
            if (obj.containsKey("pull_request")) return@mapNotNull null
            val num = obj["number"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
            val title = obj["title"]?.jsonPrimitive?.contentOrNull ?: ""
            val state = obj["state"]?.jsonPrimitive?.contentOrNull ?: "open"
            val stateReason = obj["state_reason"]?.jsonPrimitive?.contentOrNull ?: ""
            val createdAt = obj["created_at"]?.jsonPrimitive?.contentOrNull ?: ""
            val htmlUrl = obj["html_url"]?.jsonPrimitive?.contentOrNull ?: ""
            val body = obj["body"]?.jsonPrimitive?.contentOrNull ?: ""
            val labels = obj["labels"]?.jsonArray?.mapNotNull { it.jsonObject["name"]?.jsonPrimitive?.contentOrNull } ?: emptyList()
            val isApplied = state == "closed" && (stateReason == "completed" || "live-poll" in labels)
            var failReason = ""
            if (state == "open" && "beat-failed" in labels) {
                runCatching {
                    val cRes = client.get("$REPO_API/issues/$num/comments?per_page=10") {
                        if (token.isNotBlank()) header("Authorization", "Bearer $token")
                        header("Accept", "application/vnd.github+json")
                        if (!isWebPlatform) header("User-Agent", UA)
                    }
                    if (cRes.status.isSuccess()) {
                        val cArr = json.parseToJsonElement(cRes.bodyAsText()).jsonArray
                        val latest = cArr.lastOrNull {
                            val cb = it.jsonObject["body"]?.jsonPrimitive?.contentOrNull ?: ""
                            "BEAT_FAIL:" in cb || "Beat Lab Verification Failed" in cb
                        }?.jsonObject?.get("body")?.jsonPrimitive?.contentOrNull ?: ""
                        val m = Regex("<!--\\s*BEAT_FAIL:\\s*(.+?)\\s*-->").find(latest)
                        failReason = m?.groupValues?.getOrNull(1)?.trim()
                            ?: latest.lines().filter { it.trim().startsWith("- **FAIL") }.joinToString(" | ") { it.replace("*", "").removePrefix("- ").trim() }
                    }
                }
            }
            UserContribution(
                number = num,
                title = title,
                state = state,
                labels = labels,
                createdAt = createdAt,
                htmlUrl = htmlUrl,
                isAppliedLive = isApplied,
                body = body,
                failReason = failReason,
            )
        }
    }
}
