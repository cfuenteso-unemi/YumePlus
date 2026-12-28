/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.tracking

import android.content.Context
import dev.asfakul.yumeiro.BuildConfig
import dev.asfakul.yumeiro.online.anime.AniList
import dev.asfakul.yumeiro.online.anime.MyAnimeList
import dev.asfakul.yumeiro.tracking.TrackerLists.Service
import dev.asfakul.yumeiro.tracking.TrackerLists.Status
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * r44 (message 17): the title page's Tracking sheet lists every tracker, not only MyAnimeList. This holds, per
 * title, which entry it is on each of AniList, Kitsu, Simkl and Trakt (MyAnimeList keeps its own [mal.MalTrack]
 * links and editor), finds the title in the user's list, and writes a status and progress the user sets.
 *
 * Simkl and Trakt only add to the watch history, so their progress only moves forward. Nothing is written
 * without the user pressing Save.
 */
object TitleTrack {
    /** Trackers that make sense for this kind of title: films and series trackers only for video. */
    fun services(manga: Boolean): List<Service> =
        if (manga) listOf(Service.ANILIST, Service.MAL, Service.KITSU, Service.MANGABAKA)
        else listOf(Service.ANILIST, Service.MAL, Service.KITSU, Service.SIMKL, Service.TRAKT, Service.REFRACT)

    fun signedIn(s: Service): Boolean = when (s) {
        Service.ANILIST -> AniList.signedIn
        Service.MAL -> MyAnimeList.signedIn
        Service.KITSU -> Kitsu.signedIn
        Service.SIMKL -> Simkl.signedIn
        Service.TRAKT -> Trakt.signedIn
        Service.REFRACT -> Refract.signedIn
        Service.MANGABAKA -> MangaBaka.signedIn
    }

    /** The statuses a tracker can hold. Trakt has no list statuses: only the watchlist and the history. */
    fun statuses(s: Service): List<Status> = when (s) {
        Service.TRAKT -> listOf(Status.PLANNING, Status.CURRENT, Status.COMPLETED)
        else -> listOf(Status.CURRENT, Status.PLANNING, Status.COMPLETED, Status.PAUSED, Status.DROPPED)
    }

    /** True when progress can't go down on this tracker (history-based). */
    fun forwardOnly(s: Service): Boolean = s == Service.SIMKL || s == Service.TRAKT || s == Service.REFRACT

    /** A search hit or a linked entry. [type] is Simkl/Trakt's "show" or "movie" (empty elsewhere). */
    data class Link(
        val id: String, val title: String, val year: Int? = null, val total: Int? = null, val type: String = "",
        val status: Status? = null, val progress: Int = 0, val poster: String? = null,
    )

    // ---- links per title (persisted) ----

    private const val PREFS = "title_track_v1"
    private val _links = MutableStateFlow<Map<String, Map<Service, Link>>>(emptyMap())
    val links: StateFlow<Map<String, Map<Service, Link>>> get() = _links
    @Volatile private var loaded = false

    fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val p = context.getSharedPreferences(PREFS, 0)
            _links.value = p.all.mapNotNull { (k, v) -> (v as? String)?.let { k to decode(it) } }.toMap()
            loaded = true
        }
    }

    fun link(context: Context, key: String, service: Service, l: Link) {
        ensureLoaded(context)
        val next = _links.value.toMutableMap()
        next[key] = (next[key].orEmpty() + (service to l))
        _links.value = next
        context.getSharedPreferences(PREFS, 0).edit().putString(key, encode(next[key]!!)).apply()
    }

    fun unlink(context: Context, key: String, service: Service) {
        ensureLoaded(context)
        val next = _links.value.toMutableMap()
        val m = next[key].orEmpty() - service
        if (m.isEmpty()) next.remove(key) else next[key] = m
        _links.value = next
        context.getSharedPreferences(PREFS, 0).edit().apply { if (m.isEmpty()) remove(key) else putString(key, encode(m)) }.apply()
    }

    internal fun encode(m: Map<Service, Link>): String = JSONObject().apply {
        m.forEach { (s, l) ->
            put(s.name, JSONObject().put("id", l.id).put("title", l.title).put("type", l.type).put("progress", l.progress)
                .apply { l.year?.let { put("year", it) }; l.total?.let { put("total", it) }; l.status?.let { put("status", it.name) }; l.poster?.let { put("poster", it) } })
        }
    }.toString()

    internal fun decode(s: String): Map<Service, Link> = runCatching {
        val o = JSONObject(s)
        o.keys().asSequence().mapNotNull { k ->
            val svc = Service.entries.firstOrNull { it.name == k } ?: return@mapNotNull null
            val j = o.optJSONObject(k) ?: return@mapNotNull null
            val id = j.optString("id").ifBlank { return@mapNotNull null }
            svc to Link(id, j.optString("title"), j.optInt("year").takeIf { it > 0 }, j.optInt("total").takeIf { it > 0 }, j.optString("type"),
                Status.entries.firstOrNull { it.name == j.optString("status") }, j.optInt("progress"), j.optString("poster").ifBlank { null })
        }.toMap()
    }.getOrDefault(emptyMap())

    // ---- the user's list entry for a title ----

    /** A list entry id without the Trakt list prefix ("w123" watchlist, "h123" history). */
    internal fun bareId(e: TrackerLists.Entry): String = if (e.service == Service.TRAKT) e.id.drop(1) else e.id

    /**
     * The entry for this title in the user's list: the linked id when there is one, else the closest title
     * (at least [MIN_AUTO] alike), so a title already on the list shows its status without a search. Pure.
     */
    fun findInList(entries: List<TrackerLists.Entry>, linked: Link?, title: String, year: Int? = null): TrackerLists.Entry? {
        if (linked != null) {
            val same = entries.filter { bareId(it) == linked.id }
            // Trakt lists a title twice when it is on the watchlist and in the history: the history wins.
            return same.maxByOrNull { if (it.status == Status.PLANNING) 0 else 1 }
        }
        val t = dev.asfakul.yumeiro.tracking.v2.TrackMatch.clean(title)
        return entries.map { it to dev.asfakul.yumeiro.tracking.v2.TrackMatch.similarity(t, it.title) + yearBonus(year, it.year) }
            .filter { it.second >= MIN_AUTO }.maxByOrNull { it.second }?.first
    }

    private fun yearBonus(a: Int?, b: Int?) = if (a == null || b == null) 0.0 else if (a == b) 0.03 else if (kotlin.math.abs(a - b) >= 2) -0.1 else 0.0
    const val MIN_AUTO = 0.9

    fun fromEntry(e: TrackerLists.Entry, type: String = ""): Link =
        Link(bareId(e), e.title, e.year, e.total, type, e.status, e.progress, e.poster)

    // ---- search ----

    private val JSON = "application/json".toMediaType()
    private val VND = "application/vnd.api+json".toMediaType()
    private fun ua() = "Yumeiro/${BuildConfig.VERSION_NAME}"

    class TrackError(val code: Int) : java.io.IOException("tracker HTTP $code")

    private fun call(client: OkHttpClient, req: Request): String = client.newCall(req).execute().use { r ->
        if (!r.isSuccessful) throw TrackError(r.code)
        r.body.string()
    }

    /** Titles on [service] for [query] (blocking; call off the main thread). [novel] narrows AniList to novels. */
    fun search(client: OkHttpClient, service: Service, query: String, manga: Boolean, novel: Boolean = false): List<Link> {
        // MangaBaka reads `id:123` and links itself, so it gets the query before it is cleaned.
        if (service == Service.MANGABAKA) return if (manga) MangaBakaApi.search(client, query, novel) else emptyList()
        val q = dev.asfakul.yumeiro.tracking.v2.TrackMatch.clean(query).take(100)
        if (q.isBlank()) return emptyList()
        val h = TrackerLists.hosts
        return when (service) {
            Service.ANILIST -> {
                val format = when { novel -> ",format_in:[NOVEL]"; manga -> ",format_not_in:[NOVEL]"; else -> "" }
                val gql = "query(\$s:String){Page(perPage:10){media(search:\$s,type:${if (manga) "MANGA" else "ANIME"}$format){id episodes chapters " +
                    "startDate{year} title{userPreferred} coverImage{medium}}}}"
                val body = JSONObject().put("query", gql).put("variables", JSONObject().put("s", q)).toString()
                parseAniListSearch(JSONObject(call(client, Request.Builder().url(h.anilist).header("Accept", "application/json").header("User-Agent", ua())
                    .post(body.toRequestBody(JSON)).build())), manga)
            }
            Service.KITSU -> {
                val kind = if (manga) "manga" else "anime"
                val url = "${h.kitsu}/$kind".toHttpUrl().newBuilder().addQueryParameter("filter[text]", q).addQueryParameter("page[limit]", "10").build()
                parseKitsuSearch(JSONObject(call(client, Request.Builder().url(url).header("Accept", "application/vnd.api+json").header("User-Agent", ua()).build())), manga)
            }
            Service.SIMKL -> {
                if (manga) return emptyList()
                listOf("anime", "tv", "movie").flatMap { t ->
                    val url = "${h.simkl}/search/$t".toHttpUrl().newBuilder().addQueryParameter("q", q).addQueryParameter("limit", "5")
                        .addQueryParameter("client_id", Simkl.clientId()).addQueryParameter("app-name", "yumeiro")
                        .addQueryParameter("app-version", BuildConfig.VERSION_NAME).build()
                    val text = call(client, Request.Builder().url(url).header("Accept", "application/json").header("User-Agent", ua()).build()).trim()
                    if (text.startsWith("[")) parseSimklSearch(JSONArray(text), if (t == "movie") "movie" else "show") else emptyList()
                }
            }
            Service.TRAKT -> {
                if (manga) return emptyList()
                val url = "${h.trakt}/search/show,movie".toHttpUrl().newBuilder().addQueryParameter("query", q).addQueryParameter("limit", "10").build()
                parseTraktSearch(JSONArray(call(client, traktReq(url.toString(), null).build())))
            }
            Service.MAL -> emptyList() // MyAnimeList's own sheet searches
            Service.REFRACT -> if (manga) emptyList() else RefractWrite.search(client, q)
            Service.MANGABAKA -> emptyList() // answered above
        }
    }

    internal fun parseAniListSearch(o: JSONObject, manga: Boolean): List<Link> {
        val a = o.optJSONObject("data")?.optJSONObject("Page")?.optJSONArray("media") ?: return emptyList()
        return (0 until a.length()).mapNotNull { i ->
            val m = a.optJSONObject(i) ?: return@mapNotNull null
            val id = m.optInt("id").takeIf { it > 0 } ?: return@mapNotNull null
            val title = m.optJSONObject("title")?.optString("userPreferred").orEmpty().ifBlank { return@mapNotNull null }
            Link(id.toString(), title, m.optJSONObject("startDate")?.optInt("year")?.takeIf { it > 0 },
                m.optInt(if (manga) "chapters" else "episodes").takeIf { it > 0 }, poster = m.optJSONObject("coverImage")?.optString("medium")?.ifBlank { null })
        }
    }

    internal fun parseKitsuSearch(o: JSONObject, manga: Boolean): List<Link> {
        val a = o.optJSONArray("data") ?: return emptyList()
        return (0 until a.length()).mapNotNull { i ->
            val d = a.optJSONObject(i) ?: return@mapNotNull null
            val id = d.optString("id").ifBlank { return@mapNotNull null }
            val at = d.optJSONObject("attributes") ?: return@mapNotNull null
            val title = at.optString("canonicalTitle").ifBlank { return@mapNotNull null }
            Link(id, title, at.optString("startDate").take(4).toIntOrNull(), at.optInt(if (manga) "chapterCount" else "episodeCount").takeIf { it > 0 },
                poster = at.optJSONObject("posterImage")?.optString("small")?.ifBlank { null })
        }
    }

    internal fun parseSimklSearch(a: JSONArray, type: String): List<Link> = (0 until a.length()).mapNotNull { i ->
        val m = a.optJSONObject(i) ?: return@mapNotNull null
        val ids = m.optJSONObject("ids")
        val id = (ids?.opt("simkl_id") ?: ids?.opt("simkl"))?.toString()?.takeIf { it.isNotBlank() && it != "0" } ?: return@mapNotNull null
        val title = m.optString("title").ifBlank { return@mapNotNull null }
        Link(id, title, m.optInt("year").takeIf { it > 0 }, m.optInt("ep_count").takeIf { it > 0 }, type, poster = TrackerLists.simklPoster(m.optString("poster")))
    }

    internal fun parseTraktSearch(a: JSONArray): List<Link> = (0 until a.length()).mapNotNull { i ->
        val row = a.optJSONObject(i) ?: return@mapNotNull null
        val type = row.optString("type").takeIf { it == "show" || it == "movie" } ?: return@mapNotNull null
        val m = row.optJSONObject(type) ?: return@mapNotNull null
        val id = m.optJSONObject("ids")?.optLong("trakt")?.takeIf { it > 0 } ?: return@mapNotNull null
        Link(id.toString(), m.optString("title").ifBlank { return@mapNotNull null }, m.optInt("year").takeIf { it > 0 }, type = type)
    }

    // ---- save ----

    private fun traktReq(url: String, token: String?) = Request.Builder().url(url).header("Content-Type", "application/json")
        .header("trakt-api-version", "2").header("trakt-api-key", Trakt.clientId()).header("User-Agent", ua())
        .apply { if (token != null) header("Authorization", "Bearer $token") }

    private fun simklReq(path: String, token: String): Request.Builder {
        val url = "${TrackerLists.hosts.simkl}$path".toHttpUrl().newBuilder().addQueryParameter("client_id", Simkl.clientId())
            .addQueryParameter("app-name", "yumeiro").addQueryParameter("app-version", BuildConfig.VERSION_NAME).build()
        return Request.Builder().url(url).header("Accept", "application/json").header("Authorization", "Bearer $token")
            .header("simkl-api-key", Simkl.clientId()).header("User-Agent", ua())
    }

    internal fun aniListStatus(s: Status) = s.name
    internal fun kitsuStatus(s: Status) = when (s) {
        Status.CURRENT, Status.REPEATING -> "current"; Status.PLANNING -> "planned"; Status.COMPLETED -> "completed"
        Status.PAUSED -> "on_hold"; Status.DROPPED -> "dropped"
    }
    internal fun simklStatus(s: Status) = when (s) {
        Status.CURRENT, Status.REPEATING -> "watching"; Status.PLANNING -> "plantowatch"; Status.COMPLETED -> "completed"
        Status.PAUSED -> "hold"; Status.DROPPED -> "dropped"
    }

    /** Episodes after [from] up to [to] (season 1), for a history post. Empty when nothing is new. Pure. */
    internal fun newEpisodes(from: Int, to: Int): List<Int> = if (to <= from) emptyList() else ((from + 1)..to).toList().takeLast(500)

    /** The body that marks [episodes] of a show (or the movie) watched on Simkl/Trakt. Pure. */
    internal fun historyBody(idKey: String, id: Any, type: String, episodes: List<Int>): JSONObject {
        val ids = JSONObject().put(idKey, id)
        return if (type == "movie") JSONObject().put("movies", JSONArray().put(JSONObject().put("ids", ids)))
        else JSONObject().put("shows", JSONArray().put(JSONObject().put("ids", ids).put("seasons", JSONArray().put(
            JSONObject().put("number", 1).put("episodes", JSONArray().apply { episodes.forEach { put(JSONObject().put("number", it)) } })))))
    }

    /**
     * Writes [status] and [progress] for [link] on [service] (blocking). [before] is the progress the list had,
     * so Simkl and Trakt only add the episodes after it. Throws [TrackError] (401 = sign in again) or IOException.
     */
    fun save(context: Context, client: OkHttpClient, service: Service, link: Link, manga: Boolean, status: Status, progress: Int, before: Int) {
        val h = TrackerLists.hosts
        when (service) {
            Service.ANILIST -> {
                val token = AniList.token() ?: throw TrackError(401)
                val gql = "mutation(\$id:Int,\$s:MediaListStatus,\$p:Int){SaveMediaListEntry(mediaId:\$id,status:\$s,progress:\$p){id}}"
                val body = JSONObject().put("query", gql).put("variables", JSONObject().put("id", link.id.toInt()).put("s", aniListStatus(status)).put("p", progress)).toString()
                val o = JSONObject(call(client, Request.Builder().url(h.anilist).header("Authorization", "Bearer $token").header("Accept", "application/json")
                    .header("User-Agent", ua()).post(body.toRequestBody(JSON)).build()))
                if (o.optJSONArray("errors")?.length() ?: 0 > 0) throw TrackError(400)
            }
            Service.KITSU -> {
                val token = Kitsu.validToken(context, client) ?: throw TrackError(401)
                val uid = Kitsu.userId() ?: throw TrackError(401)
                val kind = if (manga) "manga" else "anime"
                val auth = { b: Request.Builder -> b.header("Authorization", "Bearer $token").header("Accept", "application/vnd.api+json").header("User-Agent", ua()) }
                val existing = JSONObject(call(client, auth(Request.Builder().url("${h.kitsu}/library-entries?filter[userId]=$uid&filter[${kind}Id]=${link.id}")).build()))
                    .optJSONArray("data")?.optJSONObject(0)
                val data = JSONObject().put("type", "libraryEntries").put("attributes", JSONObject().put("status", kitsuStatus(status)).put("progress", progress))
                val req = if (existing != null) {
                    val eid = existing.getString("id"); data.put("id", eid)
                    Request.Builder().url("${h.kitsu}/library-entries/$eid").patch(JSONObject().put("data", data).toString().toRequestBody(VND))
                } else {
                    data.put("relationships", JSONObject()
                        .put("user", JSONObject().put("data", JSONObject().put("id", uid).put("type", "users")))
                        .put(kind, JSONObject().put("data", JSONObject().put("id", link.id).put("type", kind))))
                    Request.Builder().url("${h.kitsu}/library-entries").post(JSONObject().put("data", data).toString().toRequestBody(VND))
                }
                call(client, auth(req).build())
            }
            Service.SIMKL -> {
                val token = Simkl.validToken(context, client) ?: throw TrackError(401)
                val key = if (link.type == "movie") "movies" else "shows"
                val list = JSONObject().put(key, JSONArray().put(JSONObject().put("to", simklStatus(status)).put("ids", JSONObject().put("simkl", link.id.toLongOrNull() ?: link.id))))
                call(client, simklReq("/sync/add-to-list", token).post(list.toString().toRequestBody(JSON)).build())
                val eps = if (link.type == "movie") (if (status == Status.COMPLETED && before == 0) listOf(1) else emptyList()) else newEpisodes(before, progress)
                if (eps.isNotEmpty()) call(client, simklReq("/sync/history", token)
                    .post(historyBody("simkl", link.id.toLongOrNull() ?: link.id, link.type, eps).toString().toRequestBody(JSON)).build())
            }
            Service.TRAKT -> {
                val token = Trakt.validToken(context, client) ?: throw TrackError(401)
                val key = if (link.type == "movie") "movies" else "shows"
                val item = JSONObject().put(key, JSONArray().put(JSONObject().put("ids", JSONObject().put("trakt", link.id.toLong()))))
                // Planning = on the watchlist; any other status takes it off (Trakt drops it there itself once watched).
                val path = if (status == Status.PLANNING) "/sync/watchlist" else "/sync/watchlist/remove"
                call(client, traktReq(h.trakt + path, token).post(item.toString().toRequestBody(JSON)).build())
                val eps = if (link.type == "movie") (if (status == Status.COMPLETED && before == 0) listOf(1) else emptyList()) else newEpisodes(before, progress)
                if (eps.isNotEmpty()) call(client, traktReq(h.trakt + "/sync/history", token)
                    .post(historyBody("trakt", link.id.toLong(), link.type, eps).toString().toRequestBody(JSON)).build())
            }
            Service.MAL -> Unit // MyAnimeList's own sheet saves
            Service.REFRACT -> RefractWrite.save(client, link.id, status, progress, before)
            Service.MANGABAKA -> MangaBakaApi.save(context, client, link.id, MangaBakaApi.Change(status, progress))
        }
        TrackerLists.forget()
    }
}
