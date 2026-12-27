/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.network

import okhttp3.Interceptor
import okhttp3.Response

/**
 * r75 (owner, 25 Dec): the person's own TMDB key, as in Nuvio ("Personal API key", a shared key built in).
 * Yumeiro ships no TMDB key: titles, shelves and search come from Yumeiro Cloud, which keeps its small shared token
 * on the Worker. With a key saved here:
 *  - every Yumeiro Cloud hub call carries it (`X-Tmdb-Key`) and the Worker asks TMDB with it instead of the shared
 *    token, outside the shared per-address limit. A key TMDB refuses falls back to the shared token on the Worker,
 *    so a wrong key never empties a page;
 *  - Nuvio scrapers get it as `globalThis.TMDB_API_KEY`, as Nuvio gives them its own (a v3 key only, the form they
 *    put in `api_key=`). Without one they keep the key written in their own code, exactly as before.
 * The key is sealed on the device ([dev.asfakul.yumeiro.online.OnlineSettings]) and goes only to Yumeiro Cloud.
 */
object TmdbKey : Interceptor {
    const val HEADER = "X-Tmdb-Key"
    private val V3 = Regex("^[0-9a-f]{32}$")
    private val V4 = Regex("^eyJ[\\w-]{10,}\\.[\\w-]{10,}\\.[\\w-]{10,}$")

    /** Pure: a TMDB v3 API key (32 hex) or a v4 read access token (a JWT). */
    fun valid(key: String): Boolean = key.length <= MAX && (V3.matches(key) || V4.matches(key))

    /** Pure: the v3 form (what Nuvio scrapers put in `api_key=`). */
    fun isV3(key: String): Boolean = V3.matches(key)

    /** The saved key, or null for Yumeiro Cloud's shared one. */
    fun current(): String? = dev.asfakul.yumeiro.online.OnlineSettings.tmdbKey.value.takeIf(::valid)

    /** `TMDB_API_KEY` for a Nuvio scraper (JSON), or null to leave the global unset. */
    fun forScrapers(): String? = current()?.takeIf(::isV3)?.let { kotlinx.serialization.json.JsonPrimitive(it).toString() }

    /** Pure: a request that should carry the key: HTTPS to a Yumeiro Cloud host, under `/v1/hub/`. */
    internal fun applies(scheme: String, host: String, path: String, cloudHosts: Set<String>): Boolean =
        scheme == "https" && host in cloudHosts && path.startsWith("/v1/hub/")

    private val cloudHosts: Set<String> by lazy {
        setOf(dev.asfakul.yumeiro.BuildConfig.CLOUD_HOST, dev.asfakul.yumeiro.BuildConfig.CLOUD_HUB_FALLBACK).filter { it.isNotBlank() }.toSet()
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val req = chain.request()
        val key = if (applies(req.url.scheme, req.url.host, req.url.encodedPath, cloudHosts)) current() else null
        return chain.proceed(if (key == null || req.header(HEADER) != null) req else req.newBuilder().header(HEADER, key).build())
    }

    private const val MAX = 1024
}
