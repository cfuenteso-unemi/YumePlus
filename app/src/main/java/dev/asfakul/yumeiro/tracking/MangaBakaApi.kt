/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.tracking

import android.content.Context
import dev.asfakul.yumeiro.BuildConfig
import dev.asfakul.yumeiro.tracking.TrackerLists.Status
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * r75 Q1: MangaBaka's catalogue and the person's library over the network ([MangaBaka] is the account,
 * [MangaBakaRules] the sync rules, [MangaBakaParse] the JSON).
 *
 *  - Every write reads the entry first; a failed read writes nothing. One write per entry at a time ([writeLock]).
 *  - 429: reads wait once for a short Retry-After (up to 5 s), otherwise [MangaBaka.RateLimited]; writes are never
 *    repeated right away (the tracking queue tries again later, after reading again).
 *  - 401: one refresh, then sign out (unless a newer sign-in was saved meanwhile).
 *  - A merged series (`merged_with`) is followed to the series it went into.
 */
object MangaBakaApi {
    private val JSON = "application/json".toMediaType()
    private const val MAX_PAGES = 6
    private val writeLock = Any()

    /** The sheet's or the queue's change: status and chapter, plus the sheet-only [extra] fields. */
    data class Change(val status: Status, val progress: Int, val extra: MangaBakaRules.Extra? = null)

    /** Signs out when [stale] is still saved, then fails with 401 (sign in again). */
    private fun signedOut(context: Context, stale: String?): Nothing {
        stale?.let { MangaBaka.dropIfStill(context, it) }
        throw TitleTrack.TrackError(401)
    }

    /** A read with the person's credential and one 401 refresh; the second 401 signs out. */
    private fun authedGet(context: Context, client: OkHttpClient, url: String): Pair<Int, String> {
        val t = MangaBaka.validToken(context, client) ?: signedOut(context, null)
        val first = MangaBakaHttp.read(client) { MangaBaka.authed(Request.Builder().url(url), t).get().build() }
        if (first.first != 401) return first
        val fresh = MangaBaka.validToken(context, client, force = true)?.takeIf { it != t } ?: signedOut(context, t)
        val second = MangaBakaHttp.read(client) { MangaBaka.authed(Request.Builder().url(url), fresh).get().build() }
        return if (second.first == 401) signedOut(context, fresh) else second
    }

    /** Catalogue search (no sign-in needed): novels for a novel, comics otherwise; `id:` finds one series. */
    fun search(client: OkHttpClient, query: String, novel: Boolean): List<TitleTrack.Link> {
        MangaBakaRules.idQuery(query)?.let { id -> return listOfNotNull(series(client, id)) }
        val q = dev.asfakul.yumeiro.tracking.v2.TrackMatch.clean(query).take(100)
        return if (q.isBlank()) emptyList() else {
            val url = "${MangaBaka.hosts.api}/v2/series/search".toHttpUrl().newBuilder().addQueryParameter("q", q).addQueryParameter("limit", "10")
                .apply { MangaBakaRules.typesFor(novel).forEach { addQueryParameter("type", it) } }.build()
            val (code, body) = MangaBakaHttp.read(client) { Request.Builder().url(url).get().build() }
            if (code !in 200..299) throw TitleTrack.TrackError(code)
            MangaBakaParse.search(body)
        }
    }

    /** One series by id, following a merge. Null when it does not exist. */
    fun series(client: OkHttpClient, id: Long): TitleTrack.Link? {
        val (code, body) = MangaBakaHttp.read(client) { Request.Builder().url("${MangaBaka.hosts.api}/v2/series/$id").get().build() }
        if (code != 404 && code !in 200..299) throw TitleTrack.TrackError(code)
        return if (code == 404) null else runCatching { JSONObject(body).optJSONObject("data") }.getOrNull()?.let(MangaBakaParse::series)
    }

    /** MangaBaka's series for an AniList id (the catalogue bridge), or null. */
    fun fromAniList(client: OkHttpClient, aniListId: Int): String? {
        val (code, body) = MangaBakaHttp.read(client) { Request.Builder().url("${MangaBaka.hosts.api}/v1/source/anilist/$aniListId").get().build() }
        return if (code == 200) MangaBakaParse.bridge(body) else null
    }

    /** The library entry for [seriesId]; null when the series is not in the library. Throws when it can't be read. */
    fun entry(context: Context, client: OkHttpClient, seriesId: String): MangaBakaRules.Entry? {
        val (code, body) = authedGet(context, client, "${MangaBaka.hosts.api}/v1/my/library/$seriesId")
        TrackerHttp.check("MangaBaka", code)
        if (code != 404 && code !in 200..299) throw TitleTrack.TrackError(code)
        return if (code == 404) null
        else MangaBakaParse.entry(runCatching { JSONObject(body).optJSONObject("data") }.getOrNull()) ?: throw java.io.IOException("MangaBaka read: no entry")
    }

    /** The person's library (comics and novels), up to [MAX_PAGES] pages. */
    fun library(context: Context, client: OkHttpClient): List<TrackerLists.Entry> {
        val out = ArrayList<TrackerLists.Entry>()
        var page = 1
        var more = true
        while (more && page <= MAX_PAGES) {
            val url = "${MangaBaka.hosts.api}/v2/my/library".toHttpUrl().newBuilder().addQueryParameter("limit", "100").addQueryParameter("page", "$page").build()
            val (code, body) = authedGet(context, client, url.toString())
            if (code !in 200..299) throw TrackerLists.ListError(code)
            val (rows, next) = MangaBakaParse.library(body)
            out += rows; more = next; page++
        }
        return out
    }

    /** Sends [patch] (POST to add, PATCH to change); never repeated on 429. Throws on anything but success. */
    private fun write(context: Context, client: OkHttpClient, seriesId: String, patch: JSONObject, create: Boolean) {
        val t = MangaBaka.validToken(context, client) ?: signedOut(context, null)
        val body = patch.toString().toRequestBody(JSON)
        val b = MangaBaka.authed(Request.Builder().url("${MangaBaka.hosts.api}/v1/my/library/$seriesId"), t)
        val (code, _) = MangaBakaHttp.call(client, (if (create) b.post(body) else b.patch(body)).build())
        if (code == 401) { MangaBaka.validToken(context, client, force = true); throw TitleTrack.TrackError(401) }
        TrackerHttp.check("MangaBaka", code)
        if (code !in 200..299) throw TitleTrack.TrackError(code)
    }

    /**
     * The sheet's Save: status and chapter chosen there, plus the [Change.extra] fields the person changed. Reads
     * first; adds the series to the library only here (the person asked for it). An unknown state is not overwritten.
     */
    fun save(context: Context, client: OkHttpClient, seriesId: String, change: Change) = synchronized(writeLock) {
        val cur = entry(context, client, seriesId)
        val state = cur?.state
        if (state != null && state !in MangaBakaRules.WRITE_STATES) throw java.io.IOException("MangaBaka state '$state' is not known here; nothing was changed")
        val p = JSONObject().put("state", MangaBakaRules.stateFor(change.status, state)).put("progress_chapter", change.progress.coerceIn(0, 10_000))
        change.extra?.let { x ->
            x.volume?.let { p.put("progress_volume", it.coerceIn(0, 10_000)) }
            x.rating?.let { p.put("rating", MangaBakaRules.snapScore(it, MangaBaka.steps())) }
            x.start?.let { p.put("start_date", if (it.isBlank()) JSONObject.NULL else it) }
            x.finish?.let { p.put("finish_date", if (it.isBlank()) JSONObject.NULL else it) }
        }
        write(context, client, seriesId, p, create = cur == null)
    }

    /** A chapter read to its end ([MangaBakaRules.autoPatch]); returns a note for the tracking log. Throws to retry later. */
    fun progress(context: Context, client: OkHttpClient, seriesId: String, unit: Int): String = synchronized(writeLock) {
        val cur = entry(context, client, seriesId)
        val patch = MangaBakaRules.autoPatch(cur, unit)
        when {
            cur == null -> "not in your MangaBaka library, not sent"
            patch == null -> "MangaBaka entry left as it is (${cur.state ?: "no state"})"
            else -> { write(context, client, seriesId, patch, create = false); "MangaBaka chapter $unit" }
        }
    }
}

/** r75 Q1: MangaBaka's HTTP: one call, and a read that waits once for a short Retry-After. Never logs a request. */
internal object MangaBakaHttp {
    private const val SHORT_WAIT_SEC = 5L

    /** One HTTP call: (code, body); -1 for no network. Never logs the request. */
    fun call(client: OkHttpClient, req: Request): Pair<Int, String> = runCatching {
        client.newCall(req.newBuilder().header("User-Agent", "Yumeiro/${BuildConfig.VERSION_NAME}").header("Accept", "application/json").build())
            .execute().use { r ->
                if (r.code == 429) throw MangaBaka.RateLimited(MangaBaka.retryAfter(r.header("Retry-After")))
                r.code to r.body.string()
            }
    }.getOrElse { e -> if (e is MangaBaka.RateLimited) throw e else -1 to "" }

    /** A read that waits once for a short Retry-After. */
    fun read(client: OkHttpClient, req: () -> Request): Pair<Int, String> = try {
        call(client, req())
    } catch (e: MangaBaka.RateLimited) {
        if (e.retryAfterSec > SHORT_WAIT_SEC) throw e
        Thread.sleep(e.retryAfterSec * 1000)
        call(client, req())
    }
}

/** r75 Q1: MangaBaka's JSON (pure, unit tested). */
internal object MangaBakaParse {
    fun entry(o: JSONObject?): MangaBakaRules.Entry? = o?.let {
        fun num(k: String) = if (it.isNull(k)) null else it.optDouble(k).takeIf { d -> !d.isNaN() }
        fun day(k: String) = if (it.isNull(k)) null else it.optString(k).take(10).takeIf { d -> d.length == 10 }
        MangaBakaRules.Entry(it.optString("state").takeIf { s -> s.isNotBlank() }, num("progress_chapter"), num("progress_volume"),
            if (it.isNull("rating")) null else it.optInt("rating"), day("start_date"), day("finish_date"))
    }

    /** A catalogue hit as a [TitleTrack.Link]; a merged series points at the series it went into. */
    fun series(o: JSONObject): TitleTrack.Link? {
        val merged = if (o.isNull("merged_with")) null else o.optLong("merged_with").takeIf { it > 0 }
        val id = merged ?: o.optLong("id").takeIf { it > 0 } ?: return null
        val year = o.optJSONObject("published")?.optString("start_date")?.take(4)?.toIntOrNull()
        val total = if (o.isNull("total_chapters")) null else o.optString("total_chapters").toDoubleOrNull()?.toInt()?.takeIf { it > 0 }
        return TitleTrack.Link(id.toString(), title(o), year, total, o.optString("type"), poster = cover(o))
    }

    /** The plain `title`, else the primary English title, else any English, primary or first one. */
    fun title(o: JSONObject): String {
        val plain = o.optString("title").takeIf { it.isNotBlank() && it != "null" }
        val t = o.optJSONArray("titles")
        val all = if (t == null) emptyList() else (0 until t.length()).mapNotNull { t.optJSONObject(it) }
        fun en(x: JSONObject) = x.optString("language").startsWith("en")
        val pick = all.firstOrNull { it.optBoolean("is_primary") && en(it) } ?: all.firstOrNull(::en)
            ?: all.firstOrNull { it.optBoolean("is_primary") } ?: all.firstOrNull()
        return plain ?: pick?.optString("title")?.takeIf { it.isNotBlank() } ?: "MangaBaka #${o.optLong("id")}"
    }

    private fun cover(o: JSONObject): String? {
        val c = o.optJSONObject("cover")
        val x = c?.opt("x150")
        val url = (x as? String) ?: (x as? JSONObject)?.optString("x1") ?: c?.optString("raw")
        return url?.takeIf { it.startsWith("https://") }
    }

    fun search(body: String): List<TitleTrack.Link> {
        val a = runCatching { JSONObject(body).optJSONArray("data") }.getOrNull() ?: return emptyList()
        return (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let(::series) }.distinctBy { it.id }
    }

    /** `/v1/source/anilist/{id}`: the first MangaBaka series it names. */
    fun bridge(body: String): String? {
        val d = runCatching { JSONObject(body).opt("data") }.getOrNull()
        val first = (d as? JSONObject)?.optJSONArray("series")?.optJSONObject(0) ?: (d as? JSONArray)?.optJSONObject(0) ?: (d as? JSONObject)
        return first?.let { series(it)?.id }
    }

    /** One page of `/v2/my/library` (rows of entry + series) and whether another page follows. Unknown states are skipped. */
    fun library(body: String): Pair<List<TrackerLists.Entry>, Boolean> {
        val o = runCatching { JSONObject(body) }.getOrNull() ?: return emptyList<TrackerLists.Entry>() to false
        val a = o.optJSONArray("data") ?: JSONArray()
        val list = (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let(::row) }
        val next = o.optJSONObject("pagination")?.let { p -> !p.isNull("next") && p.optString("next").isNotBlank() } == true
        return list to next
    }

    private fun row(r: JSONObject): TrackerLists.Entry? {
        val s = r.optJSONObject("series")?.let(::series)
        val e = entry(r.optJSONObject("entry"))
        val st = MangaBakaRules.statusOf(e?.state)
        return if (s == null || e == null || st == null) null
        else TrackerLists.Entry(TrackerLists.Service.MANGABAKA, s.id, s.title, s.poster, st, e.chapter?.toInt() ?: 0, s.total,
            TrackerLists.Kind.MANGA, s.year, score = e.rating?.takeIf { it > 0 }?.let { it / 10.0 })
    }
}
