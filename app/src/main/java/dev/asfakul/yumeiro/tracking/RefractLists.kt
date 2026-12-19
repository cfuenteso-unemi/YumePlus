/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.tracking

import dev.asfakul.yumeiro.tracking.TrackerLists.Entry
import dev.asfakul.yumeiro.tracking.TrackerLists.Status
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject

/**
 * r61 (owner message 16): Refract's data in the app, not only "Connected". Reads the member's Library (`GET /v1/library`),
 * Watchlist (`GET /v1/watchlist`), custom Lists (`GET /v1/lists`, `GET /v1/lists/{id}/items`) with the personal key, and
 * writes a status (`PUT /v1/library/{id}`), the watchlist (`PUT|DELETE /v1/watchlist/{id}`) and new episodes
 * (`/v1/search/tmdb/{id}?type=episode&numbering=absolute` → `PUT /v1/history/episodes/{id}/{s}/{n}`) from the Tracking sheet.
 * Pages follow `next_cursor` while `has_more`. Contract: https://getrefract.app/v1/openapi.json (format only).
 *
 * Refract answers no poster; one comes from the IMDb id (Metahub's key-free poster images, as Cinemeta uses), else the
 * card shows its initial. Parsers are pure (JSON in, entries out) and unit-tested.
 */
object RefractLists {
    /** The three views of the Refract tab. */
    enum class View { LIBRARY, WATCHLIST, LISTS }

    /** One custom list. Smart lists are computed by Refract from filters and are not served in v1. */
    data class UserList(val id: String, val name: String, val count: Int, val smart: Boolean)

    /** A read Refract refused for the key's scopes (403): the key needs a new scope. */
    class ScopeMissing(val scope: String) : java.io.IOException("Refract key lacks $scope")

    private const val MAX_PAGES = 20
    private val cache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, Any>>()

    fun forget() = cache.clear()

    private fun key(): String = Refract.key()?.takeIf { it.isNotBlank() } ?: throw TrackerLists.ListError(401)

    /** All pages of [path] (blocking); each page's `data` handed to [each]. */
    private fun pages(client: OkHttpClient, path: String, scope: String, each: (JSONArray) -> Unit) {
        val key = key()
        var cursor: String? = null
        var n = 0
        do {
            val sep = if ('?' in path) '&' else '?'
            val url = path + sep + "limit=100" + (cursor?.let { "&cursor=" + java.net.URLEncoder.encode(it, "UTF-8") } ?: "")
            val (code, body) = RefractApi.call(client, RefractApi.req(url, key).get().build())
            when {
                code == 403 -> throw ScopeMissing(scope)
                code !in 200..299 -> throw TrackerLists.ListError(code)
            }
            val o = JSONObject(body)
            o.optJSONArray("data")?.let(each)
            cursor = o.optString("next_cursor").takeIf { o.optBoolean("has_more") && it.isNotBlank() && it != "null" }
        } while (cursor != null && ++n < MAX_PAGES)
    }

    fun library(client: OkHttpClient): List<Entry> = read(client, "/v1/library", "Library read") { RefractParse.parseItems(it) }
    fun watchlist(client: OkHttpClient): List<Entry> = read(client, "/v1/watchlist", "Library read") { RefractParse.parseItems(it, Status.PLANNING) }
    fun lists(client: OkHttpClient): List<UserList> = read(client, "/v1/lists", "Lists read") { RefractParse.parseLists(it) }
    fun listItems(client: OkHttpClient, id: String): List<Entry> =
        read(client, "/v1/lists/${java.net.URLEncoder.encode(id, "UTF-8")}/items", "Lists read") { RefractParse.parseItems(it, Status.PLANNING) }

    private fun <T> read(client: OkHttpClient, path: String, scope: String, parse: (JSONArray) -> List<T>): List<T> {
        val out = ArrayList<T>()
        pages(client, path, scope) { out += parse(it) }
        cache[path] = System.currentTimeMillis() to out
        return out
    }
}
