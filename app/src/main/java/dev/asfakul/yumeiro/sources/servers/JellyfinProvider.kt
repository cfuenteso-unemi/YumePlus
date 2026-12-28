/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.servers

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import android.content.Context
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageData
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.Score
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SearchResponseList
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.newHomePageResponse
import com.lagradost.cloudstream3.newLiveStreamLoadResponse
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newMovieSearchResponse
import com.lagradost.cloudstream3.newSearchResponseList
import com.lagradost.cloudstream3.newTvSeriesLoadResponse
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.newExtractorLink
import dev.asfakul.yumeiro.BuildConfig
import dev.asfakul.yumeiro.network.NetworkClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder

/** Jellyfin and Emby share the same REST API for everything Yumeiro needs. */
object JellyfinClient {
    val json = Json { ignoreUnknownKeys = true }

    /*
     * r72 item 47: Jellyfin 12 turns legacy authorization off (jellyfin/jellyfin#15559). It then refuses the
     * X-Emby-Token, X-MediaBrowser-Token and X-Emby-Authorization headers and the lowercase api_key parameter, and
     * a request that carries a legacy header next to Authorization is refused as well (HTTP 401, checked on a real
     * 12.4 server). Jellyfin 10.8 and newer read `Authorization: MediaBrowser …, Token="…"` and `ApiKey`, so Jellyfin
     * servers get only those. Emby only knows the legacy forms, so Emby keeps them.
     */
    fun legacyAuth(kind: HomeServers.Kind): Boolean = kind == HomeServers.Kind.EMBY

    /** Headers that carry the sign-in on every request; [auth] is [authHeader] (with the token once signed in). */
    fun headers(kind: HomeServers.Kind, auth: String, token: String?): List<Pair<String, String>> =
        if (legacyAuth(kind)) listOfNotNull("X-Emby-Authorization" to auth, "Authorization" to auth, token?.takeIf { it.isNotBlank() }?.let { "X-Emby-Token" to it })
        else listOf("Authorization" to auth)

    /** Query parameter that carries the token in stream, image and subtitle addresses (players cannot send headers). */
    fun tokenParam(kind: HomeServers.Kind): String = if (legacyAuth(kind)) "api_key" else "ApiKey"

    fun authHeader(context: Context, token: String? = null): String =
        "MediaBrowser Client=\"Yumeiro\", Device=\"Android\", DeviceId=\"${HomeServers.deviceId(context)}\", Version=\"${BuildConfig.VERSION_NAME}\"" +
            (token?.let { ", Token=\"$it\"" } ?: "")

    suspend fun login(context: Context, kind: HomeServers.Kind, base: String, user: String, password: String): HomeServers.Server =
        withContext(Dispatchers.IO) {
            val body = """{"Username":${JsonPrimitive(user)},"Pw":${JsonPrimitive(password)}}""".toRequestBody("application/json".toMediaType())
            val req = Request.Builder().url("$base/Users/AuthenticateByName").post(body)
                .apply { headers(kind, authHeader(context), null).forEach { (k, v) -> header(k, v) } }.build()
            val o = NetworkClient.get(context).newCall(req).execute().use { r ->
                if (r.code == 401) error("Wrong username or password")
                if (!r.isSuccessful) error("Server answered HTTP ${r.code}")
                json.parseToJsonElement(r.body.string()).jsonObject
            }
            val token = o.s("AccessToken") ?: error("No access token")
            val uid = (o["User"] as? JsonObject)?.s("Id") ?: error("No user id")
            val serverName = (o["User"] as? JsonObject)?.s("ServerName").orEmpty()
            HomeServers.Server(kind = kind, name = serverName, url = base, user = user, secret = HomeServers.seal(token), userId = uid)
        }

    internal fun JsonObject.s(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull
    internal fun JsonObject.n(k: String): Int? = (this[k] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()?.toInt()
    internal fun JsonObject.arr(k: String): List<JsonObject> = (this[k] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
}

class JellyfinProvider(val server: HomeServers.Server, displayName: String) : MainAPI(), dev.asfakul.yumeiro.online.LiveGuideSource {
    override var name = displayName
    override var mainUrl = server.url
    override var lang = "all"
    override val hasMainPage = true
    override val supportedTypes = setOf(TvType.Movie, TvType.TvSeries, TvType.Anime, TvType.Others, TvType.Live)

    init { sourcePlugin = "yumeiro-bridge:server:" + server.id }

    private val token by lazy { server.secretPlain() }
    private val ctx get() = HomeServers.appContext

    // r72 item 47: one row per video library, Collections, Playlists and (when the server has channels) Live TV.
    override val mainPage: List<MainPageData>
        get() = JellyfinLayout.rows(runCatching { JellyfinLayout.load(ctx, server.id) }.getOrDefault(JellyfinLayout.Layout()))

    private val tokenQuery get() = JellyfinClient.tokenParam(server.kind) + "=" + token

    private suspend fun get(path: String): JsonElement = withContext(Dispatchers.IO) {
        send(Request.Builder().url(server.url + path).get())
    }

    private suspend fun post(path: String, body: String): JsonElement = withContext(Dispatchers.IO) {
        send(Request.Builder().url(server.url + path).post(body.toRequestBody("application/json".toMediaType())))
    }

    private fun send(b: Request.Builder): JsonElement {
        JellyfinClient.headers(server.kind, JellyfinClient.authHeader(ctx, token), token).forEach { (k, v) -> b.header(k, v) }
        val req = b.header("Accept", "application/json").build()
        return NetworkClient.get(ctx).newCall(req).execute().use { r ->
            if (r.code == 401) error("Signed out of ${server.name} — remove and add the server again")
            if (!r.isSuccessful) error("${server.name} answered HTTP ${r.code}")
            JellyfinClient.json.parseToJsonElement(r.body.string())
        }
    }

    private val uid get() = server.userId
    private val itemFields = "Fields=Overview,Genres,ProductionYear&EnableImageTypes=Primary,Backdrop"

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse = with(JellyfinClient) {
        val start = (page - 1) * 40
        val paged = "SortBy=SortName&StartIndex=$start&Limit=40&$itemFields"
        val raw: List<JsonObject> = when (request.data) {
            "resume" -> if (page > 1) emptyList() else get("/Users/$uid/Items/Resume?Limit=24&MediaTypes=Video&$itemFields").jsonObject.arr("Items")
            "latest" -> if (page > 1) emptyList() else (get("/Users/$uid/Items/Latest?Limit=40&IncludeItemTypes=Movie,Series&$itemFields") as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
            "views" -> if (page > 1) emptyList() else get("/Users/$uid/Views").jsonObject.arr("Items").also { refreshLayout(it) }
            "collections" -> get("/Users/$uid/Items?IncludeItemTypes=BoxSet&Recursive=true&$paged").jsonObject.arr("Items")
            "playlists" -> get("/Users/$uid/Items?IncludeItemTypes=Playlist&Recursive=true&$paged").jsonObject.arr("Items")
            "livetv" -> get("/LiveTv/Channels?UserId=$uid&AddCurrentProgram=true&EnableImageTypes=Primary&StartIndex=$start&Limit=40").jsonObject.arr("Items")
            else -> get("/Users/$uid/Items?ParentId=${request.data.removePrefix("view:")}&Recursive=true&IncludeItemTypes=Movie,Series,Video&SortBy=DateCreated&SortOrder=Descending&StartIndex=$start&Limit=40&$itemFields").jsonObject.arr("Items")
        }
        val items = when (request.data) {
            "views" -> raw.filter { it.s("CollectionType") != "music" }
            // Audio playlists cannot play in a video row.
            "playlists" -> raw.filter { it.s("MediaType") != "Audio" }
            else -> raw
        }
        val pages = request.data.startsWith("view:") || request.data in setOf("collections", "playlists", "livetv")
        return newHomePageResponse(request.name, items.map { it.toResult() }, pages && raw.size == 40)
    }

    /** Keeps the server's library rows and whether it has Live TV channels (see [JellyfinLayout]). */
    private suspend fun refreshLayout(views: List<JsonObject>) = with(JellyfinClient) {
        val live = runCatching { get("/LiveTv/Channels?UserId=$uid&Limit=1&EnableImages=false").jsonObject.n("TotalRecordCount") ?: 0 }.getOrDefault(0) > 0
        runCatching { JellyfinLayout.save(ctx, server.id, JellyfinLayout.Layout(JellyfinLayout.librariesFrom(views), live)) }
    }

    /** Reads the server's libraries once, right after it is added, so its rows show on the first Home load. */
    suspend fun primeLayout() = with(JellyfinClient) { refreshLayout(get("/Users/$uid/Views").jsonObject.arr("Items")) }

    override suspend fun search(query: String, page: Int): SearchResponseList = with(JellyfinClient) {
        val q = URLEncoder.encode(query, "UTF-8")
        val items = get("/Users/$uid/Items?searchTerm=$q&Recursive=true&IncludeItemTypes=Movie,Series,Episode,Video,BoxSet,TvChannel&Limit=60&StartIndex=${(page - 1) * 60}&$itemFields").jsonObject.arr("Items")
        return newSearchResponseList(items.map { it.toResult() }, items.size == 60)
    }

    override suspend fun search(query: String): List<SearchResponse> = search(query, 1).items

    override suspend fun load(url: String): LoadResponse = with(JellyfinClient) {
        val id = url.substringAfterLast(":")
        val o = get("/Users/$uid/Items/$id").jsonObject
        val type = o.s("Type")
        val title = o.s("Name") ?: id
        val genres = (o["Genres"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        if (type == "TvChannel") {
            val (on, next) = dev.asfakul.yumeiro.online.LiveGuide.nowNext(liveGuide(url), System.currentTimeMillis())
            val fmt = java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT)
            return newLiveStreamLoadResponse(title, url, "live:$id") {
                posterUrl = image(id)
                plot = listOfNotNull(
                    on?.let { tr(R.string.now_until, "Now: %1\$s (until %2\$s)", it.title, fmt.format(java.util.Date(it.stop))) },
                    next?.let { tr(R.string.next_3, "Next %1\$s: %2\$s", fmt.format(java.util.Date(it.start)), it.title) },
                ).joinToString("\n").ifBlank { null }
            }
        }
        if (type == "Playlist") {
            // r72 item 47: a playlist plays in its own order, one item after the other, like the episodes of a show.
            val items = get("/Playlists/$id/Items?UserId=$uid&$itemFields").jsonObject.arr("Items").filter { it.s("MediaType") != "Audio" }
            val eps = items.mapIndexed { i, e ->
                newEpisode("item:" + e.s("Id")) {
                    name = if (e.s("Type") == "Episode") listOfNotNull(e.s("SeriesName"), e.s("Name")).joinToString(" · ") else e.s("Name")
                    episode = i + 1; description = e.s("Overview"); posterUrl = image(e.s("Id").orEmpty())
                }
            }
            return newTvSeriesLoadResponse(title, url, TvType.Others, eps) {
                posterUrl = image(id); plot = o.s("Overview") ?: "${eps.size} videos"
            }
        }
        if (type == "CollectionFolder" || type == "Folder" || type == "BoxSet" || type == "UserView") {
            // A library folder: show its newest items as "recommendations" so the user can drill in.
            val children = get("/Users/$uid/Items?ParentId=$id&Recursive=true&IncludeItemTypes=Movie,Series,Video&SortBy=SortName&Limit=200&$itemFields").jsonObject.arr("Items")
            return newMovieLoadResponse(title, url, TvType.Others, "") {
                posterUrl = image(id); plot = "${children.size} titles"
                recommendations = children.map { it.toResult() }
            }
        }
        if (type == "Series") {
            val eps = get("/Shows/$id/Episodes?UserId=$uid&Fields=Overview").jsonObject.arr("Items").map { e ->
                newEpisode("item:" + e.s("Id")) {
                    name = e.s("Name"); season = e.n("ParentIndexNumber"); episode = e.n("IndexNumber")
                    description = e.s("Overview"); posterUrl = image(e.s("Id").orEmpty())
                }
            }
            return newTvSeriesLoadResponse(title, url, TvType.TvSeries, eps) {
                posterUrl = image(id); backgroundPosterUrl = image(id, "Backdrop"); plot = o.s("Overview")
                year = o.n("ProductionYear"); tags = genres
                o.s("CommunityRating")?.toDoubleOrNull()?.let { score = Score.from10(it) }
            }
        }
        return newMovieLoadResponse(title, url, TvType.Movie, "item:$id") {
            posterUrl = image(id); backgroundPosterUrl = image(id, "Backdrop"); plot = o.s("Overview")
            year = o.n("ProductionYear"); tags = genres
            o.s("CommunityRating")?.toDoubleOrNull()?.let { score = Score.from10(it) }
        }
    }

    override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit): Boolean = with(JellyfinClient) {
        // N4-2: episode data arrives as "$mainUrl/item:<id>".
        val raw = dev.asfakul.yumeiro.sources.BridgeIds.unfix(mainUrl, data)
        if (raw.startsWith("live:")) return liveLinks(raw.removePrefix("live:"), callback)
        val id = raw.removePrefix("item:")
        if (id.isBlank()) return false
        val o = get("/Users/$uid/Items/$id?Fields=MediaStreams,MediaSources").jsonObject
        val source = o.arr("MediaSources").firstOrNull()
        val sourceId = source?.s("Id") ?: id
        callback(newExtractorLink(name, "Original", "${server.url}/Videos/$id/stream?static=true&MediaSourceId=$sourceId&$tokenQuery", ExtractorLinkType.VIDEO) { quality = 0 })
        callback(newExtractorLink(name, tr(R.string.transcoded_hls, "Transcoded (HLS)"), "${server.url}/Videos/$id/master.m3u8?MediaSourceId=$sourceId&VideoCodec=h264&AudioCodec=aac&$tokenQuery&DeviceId=${HomeServers.deviceId(ctx)}", ExtractorLinkType.M3U8) { quality = 0 })
        (source?.arr("MediaStreams") ?: o.arr("MediaStreams")).filter { it.s("Type") == "Subtitle" && it.s("IsTextSubtitleStream") == "true" }.forEach { s ->
            val index = s.n("Index") ?: return@forEach
            val label = s.s("DisplayTitle") ?: s.s("Language") ?: "Subtitle $index"
            subtitleCallback(SubtitleFile(label, "${server.url}/Videos/$id/$sourceId/Subtitles/$index/Stream.vtt?$tokenQuery"))
        }
        return true
    }

    /*
     * r72 item 47: a Live TV channel. PlaybackInfo with AutoOpenLiveStream opens the tuner and names the live
     * stream; Jellyfin then serves it itself (the tuner's own address is often only reachable from the server).
     * The direct stream comes first, then Jellyfin's HLS of it; when PlaybackInfo fails, the channel's direct
     * stream still opens the tuner on its own.
     */
    private suspend fun liveLinks(id: String, callback: (ExtractorLink) -> Unit): Boolean = with(JellyfinClient) {
        if (id.isBlank()) return false
        val info = runCatching { post("/Items/$id/PlaybackInfo?UserId=$uid&AutoOpenLiveStream=true&IsPlayback=true", "{}").jsonObject }.getOrNull()
        val source = info?.arr("MediaSources")?.firstOrNull()
        val ids = listOfNotNull(
            source?.s("Id")?.let { "MediaSourceId=$it" }, source?.s("LiveStreamId")?.let { "LiveStreamId=$it" }, info?.s("PlaySessionId")?.let { "PlaySessionId=$it" },
        ).joinToString("&") { it.replace(" ", "%20") }
        val q = if (ids.isEmpty()) tokenQuery else "$ids&$tokenQuery"
        callback(newExtractorLink(name, tr(R.string.live_tv, "Live TV"), "${server.url}/Videos/$id/stream?static=true&$q", ExtractorLinkType.VIDEO) { quality = 0 })
        if (source?.s("Id") != null) {
            callback(newExtractorLink(name, tr(R.string.transcoded_hls, "Transcoded (HLS)"), "${server.url}/Videos/$id/master.m3u8?$q&VideoCodec=h264&AudioCodec=aac&DeviceId=${HomeServers.deviceId(ctx)}", ExtractorLinkType.M3U8) { quality = 0 })
        }
        return true
    }

    /** r72 item 47: the channel's programmes from the server's guide, for the next 12 hours. */
    override suspend fun liveGuide(url: String): List<dev.asfakul.yumeiro.stream.EpgGuide.Programme> = with(JellyfinClient) {
        val id = url.substringAfterLast(":").substringAfterLast("/")
        if (id.isBlank()) return emptyList()
        val now = System.currentTimeMillis()
        val iso = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
        val path = "/LiveTv/Programs?UserId=$uid&ChannelIds=$id&MinEndDate=${iso.format(java.util.Date(now))}&MaxStartDate=${iso.format(java.util.Date(now + 12 * 3_600_000L))}&SortBy=StartDate&Limit=24&EnableImages=false"
        return runCatching { get(path).jsonObject.arr("Items") }.getOrDefault(emptyList()).mapNotNull { p ->
            val start = dev.asfakul.yumeiro.online.LiveGuide.isoTime(p.s("StartDate")) ?: return@mapNotNull null
            val stop = dev.asfakul.yumeiro.online.LiveGuide.isoTime(p.s("EndDate")) ?: return@mapNotNull null
            dev.asfakul.yumeiro.stream.EpgGuide.Programme(start, stop, p.s("Name") ?: return@mapNotNull null)
        }
    }

    private fun image(id: String, kind: String = "Primary") = "${server.url}/Items/$id/Images/$kind?maxHeight=600&quality=85&$tokenQuery"

    private fun JsonObject.toResult(): SearchResponse = with(JellyfinClient) {
        val id = s("Id").orEmpty()
        val tv = when (s("Type")) { "Series" -> TvType.TvSeries; "Movie" -> TvType.Movie; "TvChannel" -> TvType.Live; else -> TvType.Others }
        // Episodes open their series; everything else opens itself.
        val target = if (s("Type") == "Episode") s("SeriesId") ?: id else id
        newMovieSearchResponse(if (s("Type") == "Episode") "${s("SeriesName") ?: ""} · ${s("Name")}" else s("Name").orEmpty(), "jf:$target", tv) {
            posterUrl = image(if (s("Type") == "Episode") target else id)
            year = n("ProductionYear")
        }
    }
}
