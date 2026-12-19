/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.tracking

import dev.asfakul.yumeiro.tracking.TrackerLists.Status
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/** r61 (message 16): the Tracking sheet's Refract row: find a title by name, set its status, log what was watched. */
object RefractWrite {
    private val JSON = "application/json".toMediaType()

    /**
     * Sets [status] for the Refract title [id] (blocking), the watchlist with it (Planning = on it), logs a finished movie's
     * play, and a show's episodes [before]+1..[progress] by absolute number. Throws [TitleTrack.TrackError] (401 = add the key again).
     */
    fun save(client: OkHttpClient, id: String, status: Status, progress: Int, before: Int) {
        val key = Refract.key()?.takeIf { it.isNotBlank() } ?: throw TitleTrack.TrackError(401)
        val enc = java.net.URLEncoder.encode(id, "UTF-8")
        check(RefractApi.call(client, RefractApi.req("/v1/library/$enc", key).put(JSONObject().put("status", RefractParse.refractStatus(status)).toString().toRequestBody(JSON)).build()).first)
        val wl = RefractApi.req("/v1/watchlist/$enc", key)
        RefractApi.call(client, (if (status == Status.PLANNING) wl.put("{}".toRequestBody(JSON)) else wl.delete()).build())
        val item = RefractApi.call(client, RefractApi.req("/v1/library/$enc", key).get().build())
            .takeIf { it.first in 200..299 }?.second?.let { runCatching { JSONObject(it) }.getOrNull() }
        when {
            item == null -> Unit
            item.optString("type") == "movie" -> if (status == Status.COMPLETED && before == 0) logMovie(client, key, id)
            else -> item.optJSONObject("ids")?.optInt("tmdb")?.takeIf { it > 0 }?.let { logEpisodes(client, key, it, before, progress) }
        }
    }

    private fun logMovie(client: OkHttpClient, key: String, id: String) = check(RefractApi.call(client, RefractApi.req("/v1/history/movies", key)
        .header("Idempotency-Key", java.util.UUID.randomUUID().toString())
        .post(JSONObject().put("movie_id", id).toString().toRequestBody(JSON)).build()).first)

    private fun logEpisodes(client: OkHttpClient, key: String, tmdb: Int, before: Int, progress: Int) {
        for (n in TitleTrack.newEpisodes(before, progress).takeLast(MAX_EPISODES)) {
            val (code, body) = RefractApi.call(client, RefractApi.req(RefractApi.searchPath("tmdb", tmdb.toString(), null, n), key).get().build())
            val t = if (code in 200..299) RefractApi.parseSearch(body) else null
            if (t?.season != null && t.number != null) check(RefractApi.call(client, RefractApi.req("/v1/history/episodes/${t.id}/${t.season}/${t.number}", key).put("{}".toRequestBody(JSON)).build()).first)
        }
    }
    private const val MAX_EPISODES = 60

    private fun check(code: Int) {
        if (code == -1) throw java.io.IOException("Couldn't reach Refract")
        if (code !in 200..299) throw TitleTrack.TrackError(code)
    }

    /**
     * Titles on Refract for [query] (blocking): Refract finds titles only by another service's id, so the key-free Cinemeta
     * search names the IMDb ids and Refract's `/v1/search/imdb/{id}` turns each into its Refract title.
     */
    fun search(client: OkHttpClient, query: String): List<TitleTrack.Link> {
        val key = Refract.key()?.takeIf { it.isNotBlank() } ?: return emptyList()
        return RefractApi.cinemetaSearch(client, query).take(6).mapNotNull { h ->
            val type = if (h.kind == "series") "show" else "movie"
            val (code, body) = RefractApi.call(client, RefractApi.req("/v1/search/imdb/${h.imdb}?type=$type", key).get().build())
            val id = if (code in 200..299) RefractApi.parseSearch(body)?.id else null
            id?.let { TitleTrack.Link(it, h.name, h.year, null, type, poster = RefractParse.poster(h.imdb)) }
        }
    }
}
