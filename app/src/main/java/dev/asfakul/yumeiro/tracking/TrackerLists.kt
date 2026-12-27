package dev.asfakul.yumeiro.tracking

import android.content.Context
import dev.asfakul.yumeiro.BuildConfig
import dev.asfakul.yumeiro.online.anime.AniList
import dev.asfakul.yumeiro.online.anime.MyAnimeList
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * r33 item 23: the trackers used to only *write* progress. This reads the signed-in accounts' own lists back
 * (AniList, MyAnimeList, Simkl, Trakt, Kitsu) so the Library can show them. Every read uses the account's
 * existing token (refreshed by each tracker's validToken) and is parsed into one shape, [Entry].
 * The parsers are pure (JSON in, entries out) so unit tests cover every tracker's answer shape.
 */
object TrackerLists {
    enum class Service(val label: String, val manga: Boolean) {
        ANILIST("AniList", true), MAL("MyAnimeList", true), SIMKL("Simkl", false), TRAKT("Trakt", false), KITSU("Kitsu", true), REFRACT("Refract", false),
        MANGABAKA("MangaBaka", true)
    }

    /** What a list holds: anime and manga for the anime trackers, films and series for Simkl/Trakt. */
    enum class Kind { ANIME, MANGA, VIDEO }

    /** One status vocabulary across trackers (AniList's names; the others map onto them). */
    enum class Status { CURRENT, PLANNING, COMPLETED, PAUSED, DROPPED, REPEATING }

    data class Entry(
        val service: Service, val id: String, val title: String, val poster: String?, val status: Status,
        val progress: Int, val total: Int?, val kind: Kind, val year: Int? = null,
        /** 22-Dec item 15: the catalog (TMDB) id and kind ("movie" / "tv") when the tracker gives them. */
        val tmdb: Long? = null, val tmdbKind: String? = null,
        /** 22-Dec item 15: the title's other names (English, romaji, native…), to find its catalog page. */
        val altTitles: List<String> = emptyList(),
        /** 22-Dec item 5: the tracker's own community score out of 10 (AniList/Kitsu /10, MAL mean, Trakt rating). */
        val score: Double? = null,
    )

    /** Pure: a real score out of 10 from a 0..[max] value (0 / missing = none), one decimal. */
    internal fun score10(v: Double?, max: Int): Double? = v?.takeIf { it > 0 && it <= max }?.let { kotlin.math.round(it * 100 / max) / 10.0 }

    /** Pure: the names of a JSON title object / array, blanks and repeats dropped. */
    internal fun names(vararg values: String?): List<String> =
        values.mapNotNull { it?.trim()?.takeIf { s -> s.isNotEmpty() } }.distinct()

    /** Base URLs; a device test points them at a local server. */
    internal data class Hosts(
        val anilist: String = "https://graphql.anilist.co",
        val mal: String = "https://api.myanimelist.net/v2",
        val simkl: String = "https://api.simkl.com",
        val trakt: String = "https://api.trakt.tv",
        val kitsu: String = "https://kitsu.app/api/edge",
    )
    @Volatile internal var hosts = Hosts()

    private val JSON_TYPE = "application/json".toMediaType()
    private const val MAX_PAGES = 6

    fun signedIn(): List<Service> = buildList {
        if (AniList.signedIn) add(Service.ANILIST)
        if (MyAnimeList.signedIn) add(Service.MAL)
        if (Simkl.signedIn) add(Service.SIMKL)
        if (Trakt.signedIn) add(Service.TRAKT)
        if (Kitsu.signedIn) add(Service.KITSU)
        if (Refract.signedIn) add(Service.REFRACT)
        if (MangaBaka.signedIn) add(Service.MANGABAKA)
    }

    class ListError(val code: Int) : java.io.IOException("tracker list HTTP $code")

    private val cache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, List<Entry>>>()
    private const val CACHE_MS = 5 * 60_000L

    /** The last answer for this list, if read in the last few minutes (opening the page again is instant). */
    fun cached(service: Service, manga: Boolean, now: Long = System.currentTimeMillis()): List<Entry>? =
        cache["$service/$manga"]?.takeIf { now - it.first < CACHE_MS }?.second

    fun forget() = cache.clear()

    /** Reads one tracker's list (blocking; call off the main thread). Throws on a network or HTTP failure. */
    fun load(context: Context, client: OkHttpClient, service: Service, manga: Boolean): List<Entry> {
        val m = manga && service.manga
        val list = when (service) {
            Service.ANILIST -> aniList(client, m)
            Service.MAL -> myAnimeList(context, client, m)
            Service.SIMKL -> simkl(context, client)
            Service.TRAKT -> trakt(context, client)
            Service.KITSU -> kitsu(context, client, m)
            Service.REFRACT -> RefractLists.library(client)
            Service.MANGABAKA -> if (m) MangaBakaApi.library(context, client) else emptyList() // manga and novels only
        }
        cache["$service/$manga"] = System.currentTimeMillis() to list
        return list
    }

    // ---- network ----

    private fun call(client: OkHttpClient, req: Request): String = client.newCall(req).execute().use { r ->
        if (!r.isSuccessful) throw ListError(r.code)
        r.body.string()
    }

    private fun bearer(url: String, token: String) = Request.Builder().url(url)
        .header("Authorization", "Bearer $token").header("User-Agent", "Yumeiro/${BuildConfig.VERSION_NAME}")

    private const val ANILIST_QUERY =
        "query(\$u:String,\$t:MediaType){MediaListCollection(userName:\$u,type:\$t){lists{entries{status progress " +
            "media{id episodes chapters seasonYear averageScore title{userPreferred english romaji native} coverImage{large}}}}}}"

    private fun aniList(client: OkHttpClient, manga: Boolean): List<Entry> {
        val token = AniList.token() ?: throw ListError(401)
        val name = AniList.user() ?: viewerName(client, token)
        val body = JSONObject().put("query", ANILIST_QUERY)
            .put("variables", JSONObject().put("u", name).put("t", if (manga) "MANGA" else "ANIME")).toString()
        val req = bearer(hosts.anilist, token).header("Accept", "application/json").post(body.toRequestBody(JSON_TYPE)).build()
        return parseAniList(JSONObject(call(client, req)), manga)
    }

    private fun viewerName(client: OkHttpClient, token: String): String {
        val body = JSONObject().put("query", "query{Viewer{name}}").toString()
        val req = bearer(hosts.anilist, token).header("Accept", "application/json").post(body.toRequestBody(JSON_TYPE)).build()
        return JSONObject(call(client, req)).optJSONObject("data")?.optJSONObject("Viewer")?.optString("name")?.takeIf { it.isNotBlank() }
            ?: throw ListError(401)
    }

    private fun myAnimeList(context: Context, client: OkHttpClient, manga: Boolean): List<Entry> {
        val token = MyAnimeList.validToken(context, client) ?: throw ListError(401)
        val fields = if (manga) "list_status,num_chapters,start_date,alternative_titles,mean" else "list_status,num_episodes,start_date,alternative_titles,mean"
        var url: String? = "${hosts.mal}/users/@me/${if (manga) "mangalist" else "animelist"}?fields=$fields&limit=500&nsfw=true"
        val out = ArrayList<Entry>()
        var pages = 0
        while (url != null && pages++ < MAX_PAGES) {
            val o = JSONObject(call(client, bearer(url, token).header("X-MAL-CLIENT-ID", MyAnimeList.clientId()).build()))
            out += parseMal(o, manga)
            url = o.optJSONObject("paging")?.optString("next")?.takeIf { it.startsWith("http") }
        }
        return out
    }

    private fun simkl(context: Context, client: OkHttpClient): List<Entry> {
        val token = Simkl.validToken(context, client) ?: throw ListError(401)
        val url = "${hosts.simkl}/sync/all-items/".toHttpUrl().newBuilder()
            .addQueryParameter("client_id", Simkl.clientId()).addQueryParameter("app-name", "yumeiro")
            .addQueryParameter("app-version", BuildConfig.VERSION_NAME).build().toString()
        val req = bearer(url, token).header("Accept", "application/json").header("simkl-api-key", Simkl.clientId()).build()
        val text = call(client, req).trim()
        return if (text.startsWith("{")) parseSimkl(JSONObject(text)) else emptyList()
    }

    private fun traktReq(path: String, token: String) = bearer(hosts.trakt + path, token)
        .header("Content-Type", "application/json").header("trakt-api-version", "2").header("trakt-api-key", Trakt.clientId())

    private fun trakt(context: Context, client: OkHttpClient): List<Entry> {
        val token = Trakt.validToken(context, client) ?: throw ListError(401)
        val watchlist = JSONArray(call(client, traktReq("/sync/watchlist?limit=500&extended=full", token).build()))
        val shows = JSONArray(call(client, traktReq("/sync/watched/shows?extended=full", token).build()))
        val movies = JSONArray(call(client, traktReq("/sync/watched/movies?extended=full", token).build()))
        return parseTraktWatchlist(watchlist) + parseTraktWatched(shows) + parseTraktWatched(movies)
    }

    private fun kitsu(context: Context, client: OkHttpClient, manga: Boolean): List<Entry> {
        val token = Kitsu.validToken(context, client) ?: throw ListError(401)
        val uid = Kitsu.userId() ?: throw ListError(401)
        val kind = if (manga) "manga" else "anime"
        var url: String? = "${hosts.kitsu}/library-entries?filter[userId]=$uid&filter[kind]=$kind&include=$kind&page[limit]=500"
        val out = ArrayList<Entry>()
        var pages = 0
        while (url != null && pages++ < MAX_PAGES) {
            val o = JSONObject(call(client, bearer(url, token).header("Accept", "application/vnd.api+json").build()))
            out += parseKitsu(o, manga)
            url = o.optJSONObject("links")?.optString("next")?.takeIf { it.startsWith("http") }
        }
        return out
    }

    // ---- parsers (pure) ----

    internal fun aniListStatus(s: String): Status? = when (s) {
        "CURRENT" -> Status.CURRENT; "PLANNING" -> Status.PLANNING; "COMPLETED" -> Status.COMPLETED
        "PAUSED" -> Status.PAUSED; "DROPPED" -> Status.DROPPED; "REPEATING" -> Status.REPEATING; else -> null
    }

    internal fun parseAniList(o: JSONObject, manga: Boolean): List<Entry> {
        val lists = o.optJSONObject("data")?.optJSONObject("MediaListCollection")?.optJSONArray("lists") ?: return emptyList()
        val out = ArrayList<Entry>()
        val seen = HashSet<String>()
        for (i in 0 until lists.length()) {
            val entries = lists.optJSONObject(i)?.optJSONArray("entries") ?: continue
            for (j in 0 until entries.length()) {
                val e = entries.optJSONObject(j) ?: continue
                val media = e.optJSONObject("media") ?: continue
                val id = media.optInt("id").takeIf { it > 0 }?.toString() ?: continue
                // A custom list repeats entries of the standard ones: keep each title once.
                if (!seen.add(id)) continue
                val t = media.optJSONObject("title")
                val title = t?.optString("userPreferred").orEmpty()
                if (title.isBlank()) continue
                val alt = names(t?.optString("english"), t?.optString("romaji"), t?.optString("native")) - title
                val total = media.optInt(if (manga) "chapters" else "episodes").takeIf { it > 0 }
                out += Entry(Service.ANILIST, id, title, media.optJSONObject("coverImage")?.optString("large")?.takeIf { it.isNotBlank() },
                    aniListStatus(e.optString("status")) ?: continue, e.optInt("progress"), total,
                    if (manga) Kind.MANGA else Kind.ANIME, media.optInt("seasonYear").takeIf { it > 0 }, altTitles = alt,
                    score = score10(media.optDouble("averageScore"), 100))
            }
        }
        return out
    }

    internal fun malStatus(s: String): Status? = when (s) {
        "watching", "reading" -> Status.CURRENT; "plan_to_watch", "plan_to_read" -> Status.PLANNING
        "completed" -> Status.COMPLETED; "on_hold" -> Status.PAUSED; "dropped" -> Status.DROPPED; else -> null
    }

    /** MAL's other names: English, Japanese, then the synonyms. */
    private fun malNames(a: JSONObject?): List<String> {
        val syn = a?.optJSONArray("synonyms")
        return (names(a?.optString("en"), a?.optString("ja")) + (0 until (syn?.length() ?: 0)).mapNotNull { syn?.optString(it)?.trim()?.ifEmpty { null } }).distinct()
    }

    internal fun parseMal(o: JSONObject, manga: Boolean): List<Entry> {
        val data = o.optJSONArray("data") ?: return emptyList()
        return (0 until data.length()).mapNotNull { i ->
            val row = data.optJSONObject(i) ?: return@mapNotNull null
            val node = row.optJSONObject("node") ?: return@mapNotNull null
            val ls = row.optJSONObject("list_status") ?: return@mapNotNull null
            val title = node.optString("title").ifBlank { return@mapNotNull null }
            val pic = node.optJSONObject("main_picture")
            val status = malStatus(ls.optString("status")) ?: return@mapNotNull null
            Entry(Service.MAL, node.optInt("id").toString(), title, pic?.optString("large")?.ifBlank { null } ?: pic?.optString("medium")?.ifBlank { null },
                if (ls.optBoolean(if (manga) "is_rereading" else "is_rewatching")) Status.REPEATING else status,
                ls.optInt(if (manga) "num_chapters_read" else "num_episodes_watched"),
                node.optInt(if (manga) "num_chapters" else "num_episodes").takeIf { it > 0 },
                if (manga) Kind.MANGA else Kind.ANIME, node.optString("start_date").take(4).toIntOrNull(),
                altTitles = malNames(node.optJSONObject("alternative_titles")) - title, score = score10(node.optDouble("mean"), 10))
        }
    }

    internal fun simklStatus(s: String): Status? = when (s) {
        "watching" -> Status.CURRENT; "plantowatch" -> Status.PLANNING; "completed" -> Status.COMPLETED
        "hold" -> Status.PAUSED; "dropped", "notinteresting" -> Status.DROPPED; else -> null
    }

    /** Simkl serves its own poster ids: `{id}_m.jpg` is the medium size. */
    internal fun simklPoster(id: String?): String? = id?.takeIf { it.isNotBlank() }?.let { "https://simkl.in/posters/${it}_m.jpg" }

    internal fun parseSimkl(o: JSONObject): List<Entry> {
        val out = ArrayList<Entry>()
        for ((key, kind) in listOf("anime" to Kind.ANIME, "shows" to Kind.VIDEO, "movies" to Kind.VIDEO)) {
            val arr = o.optJSONArray(key) ?: continue
            for (i in 0 until arr.length()) {
                val row = arr.optJSONObject(i) ?: continue
                val item = row.optJSONObject("show") ?: row.optJSONObject("movie") ?: continue
                val title = item.optString("title")
                if (title.isBlank()) continue
                val status = simklStatus(row.optString("status")) ?: continue
                val ids = item.optJSONObject("ids")
                val id = ids?.opt("simkl")?.toString() ?: title
                out += Entry(Service.SIMKL, id, title, simklPoster(item.optString("poster")), status,
                    row.optInt("watched_episodes_count"), row.optInt("total_episodes_count").takeIf { it > 0 }, kind,
                    item.optInt("year").takeIf { it > 0 }, tmdbOf(ids), if (key == "movies") "movie" else "tv")
            }
        }
        return out
    }

    private fun traktItem(row: JSONObject): JSONObject? = row.optJSONObject("show") ?: row.optJSONObject("movie")
    private fun traktKind(row: JSONObject): String = if (row.has("movie")) "movie" else "tv"

    /** Pure: a positive TMDB id from an `ids` object (number or numeric string), else null. */
    internal fun tmdbOf(ids: JSONObject?): Long? = ids?.opt("tmdb")?.toString()?.toLongOrNull()?.takeIf { it > 0 }

    internal fun parseTraktWatchlist(a: JSONArray): List<Entry> = (0 until a.length()).mapNotNull { i ->
        val row = a.optJSONObject(i) ?: return@mapNotNull null
        val item = traktItem(row) ?: return@mapNotNull null
        val title = item.optString("title").ifBlank { return@mapNotNull null }
        Entry(Service.TRAKT, "w" + (item.optJSONObject("ids")?.opt("trakt") ?: title), title, null, Status.PLANNING, 0, null, Kind.VIDEO,
            item.optInt("year").takeIf { it > 0 }, tmdbOf(item.optJSONObject("ids")), traktKind(row), score = score10(item.optDouble("rating"), 10))
    }

    internal fun parseTraktWatched(a: JSONArray): List<Entry> = (0 until a.length()).mapNotNull { i ->
        val row = a.optJSONObject(i) ?: return@mapNotNull null
        val item = traktItem(row) ?: return@mapNotNull null
        val title = item.optString("title").ifBlank { return@mapNotNull null }
        val aired = item.optInt("aired_episodes").takeIf { it > 0 }
        // Episodes watched: the seasons' episode rows when Trakt sends them, else the play count.
        val seasons = row.optJSONArray("seasons")
        val plays = if (seasons != null) (0 until seasons.length()).sumOf { seasons.optJSONObject(it)?.optJSONArray("episodes")?.length() ?: 0 } else row.optInt("plays")
        Entry(Service.TRAKT, "h" + (item.optJSONObject("ids")?.opt("trakt") ?: title), title, null,
            if (aired != null && plays < aired) Status.CURRENT else Status.COMPLETED, plays, aired, Kind.VIDEO, item.optInt("year").takeIf { it > 0 },
            tmdbOf(item.optJSONObject("ids")), traktKind(row), score = score10(item.optDouble("rating"), 10))
    }

    internal fun kitsuStatus(s: String): Status? = when (s) {
        "current" -> Status.CURRENT; "planned" -> Status.PLANNING; "completed" -> Status.COMPLETED
        "on_hold" -> Status.PAUSED; "dropped" -> Status.DROPPED; else -> null
    }

    internal fun parseKitsu(o: JSONObject, manga: Boolean): List<Entry> {
        val kind = if (manga) "manga" else "anime"
        val included = HashMap<String, JSONObject>()
        o.optJSONArray("included")?.let { inc ->
            for (i in 0 until inc.length()) inc.optJSONObject(i)?.takeIf { it.optString("type") == kind }?.let { included[it.optString("id")] = it }
        }
        val data = o.optJSONArray("data") ?: return emptyList()
        return (0 until data.length()).mapNotNull { i ->
            val e = data.optJSONObject(i) ?: return@mapNotNull null
            val attrs = e.optJSONObject("attributes") ?: return@mapNotNull null
            val mid = e.optJSONObject("relationships")?.optJSONObject(kind)?.optJSONObject("data")?.optString("id") ?: return@mapNotNull null
            val media = included[mid]?.optJSONObject("attributes") ?: return@mapNotNull null
            val title = media.optString("canonicalTitle").ifBlank { return@mapNotNull null }
            val titles = media.optJSONObject("titles")
            val alt = names(titles?.optString("en"), titles?.optString("en_jp"), titles?.optString("ja_jp")) - title
            val status = kitsuStatus(attrs.optString("status")) ?: return@mapNotNull null
            val poster = media.optJSONObject("posterImage")?.let { it.optString("medium").ifBlank { it.optString("small") } }?.ifBlank { null }
            Entry(Service.KITSU, mid, title, poster, if (attrs.optBoolean("reconsuming")) Status.REPEATING else status, attrs.optInt("progress"),
                media.optInt(if (manga) "chapterCount" else "episodeCount").takeIf { it > 0 }, if (manga) Kind.MANGA else Kind.ANIME,
                media.optString("startDate").take(4).toIntOrNull(), altTitles = alt,
                score = score10(media.optString("averageRating").toDoubleOrNull(), 100))
        }
    }

    /** Entries for one status, most-progressed first within Watching, alphabetical otherwise. */
    fun filter(entries: List<Entry>, status: Status?): List<Entry> {
        val f = if (status == null) entries else entries.filter { it.status == status || (status == Status.CURRENT && it.status == Status.REPEATING) }
        return if (status == Status.CURRENT) f else f.sortedBy { it.title.lowercase() }
    }

    /** How many entries each status holds (for the chip counts). */
    fun counts(entries: List<Entry>): Map<Status, Int> = entries.groupingBy { if (it.status == Status.REPEATING) Status.CURRENT else it.status }.eachCount()
}
