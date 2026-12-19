/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.youtube

import android.content.Context
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/**
 * r54 item 19: the one way a request for the user's own YouTube / YouTube Music library goes out.
 *
 * - It carries the account ([YtAccount.libraryHeadersFor]) whatever the account mode.
 * - It uses a client without the shared session-cookie store, so cookies Google rotates on these answers never ride
 *   along on later anonymous requests (NewPipeDownloader does the same for its account retries).
 * - It sends no anonymous visitor id: that id belongs to the signed-out session.
 */
internal object YtAccountHttp {
    @Volatile private var client: OkHttpClient? = null

    /** Device tests: send the requests to a local server instead of YouTube (headers are still built for YouTube). */
    @Volatile
    @androidx.annotation.VisibleForTesting
    internal var redirectForTests: String? = null

    private fun client(context: Context): OkHttpClient = client ?: synchronized(this) {
        client ?: dev.asfakul.yumeiro.network.NetworkClient.get(context).newBuilder()
            .apply { networkInterceptors().removeAll { it is dev.asfakul.yumeiro.network.SessionCookies } }
            .build().also { client = it }
    }

    /** POSTs [json] to [url] (a youtubei endpoint) with the account and [headers]; the answer's text. Blocking. */
    fun post(context: Context, url: String, json: String, headers: Map<String, String>): String {
        YtAccount.init(context)
        // r55 item 19: a brand channel's library is only answered for that channel (X-Goog-PageId).
        YtAccount.ensureIdentity({ page(context) })
        val target = redirected(url)
        val req = Request.Builder().url(target)
            .post(json.toRequestBody("application/json".toMediaType()))
            .apply { headers.forEach { (k, v) -> header(k, v) } }
            .apply { YtAccount.libraryHeadersFor(url).forEach { (k, v) -> header(k, v) } }
            .build()
        return client(context).newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw IOException("YouTube answered ${r.code}")
            r.body.string()
        }
    }

    private fun redirected(url: String) = redirectForTests?.let { base -> base.trimEnd('/') + url.substringAfter("youtube.com") } ?: url

    /** youtube.com's account page with the account (its config names the channel the session acts as); null if not reached. */
    private fun page(context: Context): String? {
        val url = "https://www.youtube.com/account"
        val req = Request.Builder().url(redirected(url))
            .header("User-Agent", NewPipeDownloader.USER_AGENT).header("Accept-Language", "en-US,en;q=0.8")
            .apply { YtAccount.libraryHeadersFor(url).forEach { (k, v) -> header(k, v) } }
            .build()
        return client(context).newCall(req).execute().use { r ->
            if (!r.isSuccessful || r.request.url.host.endsWith("accounts.google.com")) null else r.peekBody(PAGE_MAX).string()
        }
    }

    private const val PAGE_MAX = 2_000_000L
}
