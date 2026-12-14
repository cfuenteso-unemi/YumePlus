/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.image

import android.content.Context
import dev.asfakul.yumeiro.BuildConfig
import dev.asfakul.yumeiro.network.NetworkClient
import okhttp3.Interceptor
import okhttp3.OkHttpClient

/**
 * NBUG-14 (NB14-2, ADR-026): the HTTP client for pictures (posters, channel logos, the widget).
 *
 * It is the shared [NetworkClient] (same DNS, pool, request cap) plus a named User-Agent on requests
 * that have none. Without it OkHttp sends `okhttp/<version>`, which some image hosts refuse:
 * upload.wikimedia.org answers 403 "Please set a user-agent and respect our robot policy" (thousands
 * of IPTV channel logos live there). A request's own User-Agent (a channel's headers) still wins.
 */
object ImageHttp {
    fun userAgent(): String = "Yumeiro/${BuildConfig.VERSION_NAME} (https://github.com/siamform/yumeiro)"

    /** Adds [userAgent] when the request has no User-Agent of its own. */
    val namedAgent = Interceptor { chain ->
        val req = chain.request()
        chain.proceed(if (req.header("User-Agent").isNullOrBlank()) req.newBuilder().header("User-Agent", userAgent()).build() else req)
    }

    /**
     * forkbycarl COVER-1: like Mihon's cookie jar (the system WebView's cookies), a picture request with no Cookie of its
     * own carries the cookies the site set in the WebView: a Cloudflare pass (cf_clearance) or a login made there.
     * Covers of Aniyomi extensions and LNReader plugins behind Cloudflare load then, as in Chimahon.
     */
    val webCookies = Interceptor { chain ->
        val req = chain.request()
        if (!req.header("Cookie").isNullOrBlank()) return@Interceptor chain.proceed(req)
        val c = runCatching { android.webkit.CookieManager.getInstance().getCookie(req.url.toString()) }.getOrNull()
        chain.proceed(if (c.isNullOrBlank()) req else req.newBuilder().header("Cookie", c).build())
    }

    @Volatile private var client: OkHttpClient? = null

    fun client(context: Context): OkHttpClient = client ?: synchronized(this) {
        client ?: NetworkClient.get(context).newBuilder().addInterceptor(namedAgent).addInterceptor(webCookies).build().also { client = it }
    }
}
