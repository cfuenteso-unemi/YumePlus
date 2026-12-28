/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.intel

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * 22-Dec item 61 B/C: "Fans of X also play" for the music mix. Similar artists come from Last.fm's free
 * artist.getSimilar (read-only, no sign-in, the app's own key); each answer is kept for a day in memory. Artists the
 * user said Don't recommend, already-seeded artists and the seed itself are left out.
 */
object SimilarArtists {
    private const val API = "https://ws.audioscrobbler.com/2.0/"
    private const val DAY_MS = 24 * 60 * 60 * 1000L
    private val cache = ConcurrentHashMap<String, Pair<Long, List<String>>>()

    /** The similar artists' names, best match first, from an artist.getSimilar answer; bad input gives none. */
    fun parse(json: String?): List<String> = runCatching {
        val arr = JSONObject(json ?: return emptyList()).getJSONObject("similarartists").getJSONArray("artist")
        (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.optString("name")?.trim()?.takeIf { it.isNotEmpty() } }
    }.getOrDefault(emptyList())

    /** Up to [max] of [similar] that are not [seed], not in [exclude] and not refused by [allowed] (case-insensitive). */
    fun pick(seed: String, similar: List<String>, exclude: Collection<String>, max: Int, allowed: (String) -> Boolean = { true }): List<String> {
        val skip = (exclude + seed).map { it.trim().lowercase() }.toSet()
        return similar.filter { it.trim().lowercase() !in skip && allowed(it) }.distinctBy { it.lowercase() }.take(max)
    }

    /** Similar artists of [artist] (network; call off the main thread). Empty without a key or on any failure. */
    fun fetch(client: OkHttpClient, artist: String, key: String, now: Long = System.currentTimeMillis()): List<String> {
        val k = artist.trim().lowercase()
        val kept = cache[k]?.takeIf { now - it.first < DAY_MS }?.second
        if (key.isBlank() || k.isEmpty() || kept != null) return kept.orEmpty()
        val url = API.toHttpUrl().newBuilder().addQueryParameter("method", "artist.getsimilar").addQueryParameter("artist", artist)
            .addQueryParameter("autocorrect", "1").addQueryParameter("limit", "20").addQueryParameter("api_key", key)
            .addQueryParameter("format", "json").build()
        val list = runCatching {
            client.newCall(Request.Builder().url(url).header("User-Agent", "Yumeiro (https://github.com/siamform/yumeiro)").build()).execute()
                .use { if (it.isSuccessful) parse(it.body.string()) else emptyList() }
        }.getOrDefault(emptyList())
        if (list.isNotEmpty()) cache[k] = now to list
        return list
    }
}
