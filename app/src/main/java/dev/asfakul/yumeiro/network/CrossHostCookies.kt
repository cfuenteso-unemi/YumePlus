/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.network

import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response

/**
 * r57 SEC4-1: the app adds WebView cookies as a `Cookie` header (a site the user signed in to, a browser-check pass).
 * OkHttp copies a request's headers onto a redirect and drops only `Authorization` when the host changes, so those
 * cookies followed a redirect to any other site. Each such request carries an [Added] tag (never sent); as a network
 * interceptor on the shared client this removes exactly those pairs on a hop to an unrelated host. A redirect within
 * the site (example.com ⇄ www.example.com), the extension's own headers and the cookie jar of the new host are
 * unchanged. Browsers never send one site's cookies to another; CloudStream / Mihon do here.
 */
object CrossHostCookies : Interceptor {
    /** Cookie pairs (`name=value`) the app added for [host]. */
    class Added(val host: String, val pairs: Set<String>)

    /** [builder] (made from [request]) tagged with [pairs] added for the request's host. */
    fun tag(request: Request, builder: Request.Builder, pairs: Collection<String>): Request.Builder {
        val host = request.url.host
        val earlier = request.tag(Added::class.java)?.takeIf { it.host == host }?.pairs.orEmpty()
        return builder.tag(Added::class.java, Added(host, earlier + pairs))
    }

    private fun sameSite(a: String, b: String) = a == b || a.endsWith(".$b") || b.endsWith(".$a")

    /** [request] without the cookies the app added for another site. Pure → unit tested. */
    fun strip(request: Request): Request {
        val added = request.tag(Added::class.java)
        if (added == null || sameSite(request.url.host, added.host)) return request
        val kept = request.headers("Cookie").flatMap { it.split(';') }.map { it.trim() }
            .filter { it.isNotEmpty() && it !in added.pairs }
        val b = request.newBuilder().removeHeader("Cookie").tag(Added::class.java, null)
        if (kept.isNotEmpty()) b.header("Cookie", kept.joinToString("; "))
        return b.build()
    }

    override fun intercept(chain: Interceptor.Chain): Response = chain.proceed(strip(chain.request()))
}
