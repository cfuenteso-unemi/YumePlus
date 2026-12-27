/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.stream.debrid

import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody

/**
 * 22-Dec item 4: one Debrid service's HTTP side: the key goes as the Bearer header (Premiumize: its `apikey`
 * parameter), AllDebrid gets its required `agent`, every answer is read as JSON and a refusal becomes a
 * [Debrid.DebridException] with the service's own words (a bad key, too many requests: a plain sentence).
 */
internal class DebridApi(private val service: Debrid.Service, private val key: String, private val http: OkHttpClient, private val waitMs: Long, private val pollMs: Long) {
    private val base: String get() = Debrid.baseOverride ?: service.base

    fun get(path: String, auth: Boolean = true): JsonObject = call(Request.Builder().url(url(path)).get(), auth)
    fun post(path: String, body: RequestBody): JsonObject = call(Request.Builder().url(url(path)).post(body), true)

    /** AllDebrid / TorBox envelope: its `data`, or the error it carries. */
    fun data(o: JsonObject): JsonObject {
        if (o.s("status") == "error" || o.s("success") == "false") throw Debrid.DebridException(Debrid.Words.serviceSays(service, errorText(o)))
        return (o["data"] as? JsonObject) ?: o
    }

    /** Premiumize: `status: error` with a message. */
    fun ok(o: JsonObject): JsonObject {
        if (o.s("status") == "error") throw Debrid.DebridException(Debrid.Words.serviceSays(service, o.s("message")))
        return o
    }

    /** Asks again every [pollMs] until [done] or [waitMs] has gone by (a cached torrent is done at once). */
    suspend fun <T> waitFor(next: suspend () -> T, first: T, done: (T) -> Boolean): T {
        var cur = first
        var waited = 0L
        while (!done(cur) && waited < waitMs) { delay(pollMs); waited += pollMs; cur = next() }
        return cur
    }

    private fun url(path: String): String {
        val u = (base + path).toHttpUrl().newBuilder()
        if (service == Debrid.Service.ALL_DEBRID) u.addQueryParameter("agent", "yumeiro")
        // Premiumize takes the account's API key as `apikey` (its Bearer header is for OAuth tokens).
        if (service == Debrid.Service.PREMIUMIZE) u.addQueryParameter("apikey", key)
        return u.build().toString()
    }

    private fun call(b: Request.Builder, auth: Boolean): JsonObject {
        if (auth && service != Debrid.Service.PREMIUMIZE) b.header("Authorization", "Bearer $key")
        http.newCall(b.header("Accept", "application/json").build()).execute().use { r ->
            val text = r.body.string()
            val json = runCatching { JSON.parseToJsonElement(text.ifBlank { "{}" }) }.getOrNull()
            val o = (json as? JsonObject) ?: JsonObject(mapOf("data" to (json ?: JsonPrimitive(text))))
            if (!r.isSuccessful) throw Debrid.DebridException(Debrid.Words.httpError(service, r.code, errorText(o)))
            return o
        }
    }

    private companion object { val JSON = Json { ignoreUnknownKeys = true; isLenient = true } }
}
