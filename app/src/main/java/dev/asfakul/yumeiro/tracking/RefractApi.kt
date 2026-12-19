/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.tracking

import dev.asfakul.yumeiro.BuildConfig
import dev.asfakul.yumeiro.sources.lookup.StreamLookup
import dev.asfakul.yumeiro.tracking.v2.TrackMatch
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/** r53 item 10: Refract's requests and answers ([Refract] keeps the key and the flow). */
internal object RefractApi {
    private val IMDB_ID = Regex("tt\\d{5,10}")

    fun req(path: String, key: String): Request.Builder = Request.Builder().url(Refract.hosts.api + path)
        .header("Authorization", "Bearer $key").header("Accept", "application/json").header("User-Agent", "Yumeiro/${BuildConfig.VERSION_NAME}")

    /** (HTTP code, body); -1 when the request could not be made. */
    fun call(client: OkHttpClient, r: Request): Pair<Int, String> =
        runCatching { client.newCall(r).execute().use { it.code to it.body.string() } }.getOrElse { -1 to "" }

    /** Pure → unit tested: the name to show for `/v1/me`. */
    fun memberName(body: String): String? = runCatching {
        val o = JSONObject(body)
        listOf(o.optString("display_name"), o.optString("username")).firstOrNull { it.isNotBlank() && it != "null" }
    }.getOrNull()

    /** Pure → unit tested: the search path for a title or an episode by another service's id. */
    fun searchPath(idType: String, id: String, season: Int?, episode: Int?): String {
        val api = Refract.hosts.api
        val b = (api + "/v1/search/$idType/$id").toHttpUrl().newBuilder()
        if (episode == null) b.addQueryParameter("type", "movie")
        else {
            b.addQueryParameter("type", "episode").addQueryParameter("number", episode.toString())
            if (season != null) b.addQueryParameter("season", season.toString()) else b.addQueryParameter("numbering", "absolute")
        }
        return b.build().toString().removePrefix(api)
    }

    /** A movie's or an episode's place on Refract. */
    data class Target(val id: String, val season: Int?, val number: Int?)

    /** Pure → unit tested: reads a `/v1/search` answer (`{data:[Work | SearchEpisode]}`). */
    fun parseSearch(body: String): Target? = runCatching {
        val d = JSONObject(body).optJSONArray("data")?.optJSONObject(0)
        val episode = d?.optJSONObject("episode")
        val showId = d?.optJSONObject("show")?.optJSONObject("ids")?.optString("refract")?.takeIf { it.isNotBlank() }
        val ownId = d?.optJSONObject("ids")?.optString("refract")?.takeIf { it.isNotBlank() }
        when {
            d == null -> null
            d.optString("type") != "episode" -> ownId?.let { Target(it, null, null) }
            showId == null || episode == null -> null
            else -> episode.optInt("number").takeIf { it > 0 }?.let { Target(showId, episode.optInt("season"), it) }
        }
    }.getOrNull()

    /** Pure → unit tested: the Cinemeta hit for [title] / [year] (alike enough, year within one), its IMDb id. */
    fun pickImdb(hits: List<StreamLookup.Hit>, title: String, year: Int?): String? {
        val t = TrackMatch.clean(title)
        return hits.filter { year == null || it.year == null || kotlin.math.abs(it.year - year) <= 1 }
            .map { it to TrackMatch.similarity(t, it.name) }
            .filter { it.second >= TitleTrack.MIN_AUTO }.maxByOrNull { it.second }?.first?.imdb
    }

    /** A key-free Cinemeta title search for the IMDb id. */
    private fun imdbByTitle(client: OkHttpClient, title: String, year: Int?, show: Boolean): String? {
        val kind = if (show) "series" else "movie"
        val q = java.net.URLEncoder.encode(title.trim().take(80), "UTF-8").replace("+", "%20")
        val body = runCatching {
            client.newCall(Request.Builder().url("${Refract.hosts.cinemeta}/catalog/$kind/top/search=$q.json").build()).execute()
                .use { if (it.isSuccessful) it.body.string() else null }
        }.getOrNull()
        return body?.let { pickImdb(StreamLookup.cinemetaHits(it, kind), title, year) }
    }

    /** Key-free Cinemeta title search, series then films (the IMDb ids Refract's `/v1/search/imdb` takes). */
    fun cinemetaSearch(client: OkHttpClient, title: String): List<StreamLookup.Hit> {
        val q = java.net.URLEncoder.encode(title.trim().take(80), "UTF-8").replace("+", "%20")
        return listOf("series", "movie").flatMap { kind ->
            val body = runCatching {
                client.newCall(Request.Builder().url("${Refract.hosts.cinemeta}/catalog/$kind/top/search=$q.json").build()).execute()
                    .use { if (it.isSuccessful) it.body.string() else null }
            }.getOrNull()
            StreamLookup.cinemetaHits(body, kind).take(3)
        }
    }

    /** (id type, id) to search with: TMDB, else IMDb, else the IMDb id Cinemeta finds by title and year. */
    fun reference(client: OkHttpClient, play: Refract.Play): Pair<String, String>? {
        val imdb = play.imdb?.trim()
        return when {
            play.tmdb != null && play.tmdb > 0 -> "tmdb" to play.tmdb.toString()
            imdb != null && imdb.matches(IMDB_ID) -> "imdb" to imdb
            else -> imdbByTitle(client, play.title, play.year, play.episode != null)?.let { "imdb" to it }
        }
    }
}
