package eu.kanade.tachiyomi.network.interceptor

import android.webkit.CookieManager
import dev.asfakul.yumeiro.online.web.BrowserCheck
import okhttp3.Interceptor
import okhttp3.Response

/**
 * When a site answers with a browser check (Cloudflare, DDoS-Guard…), solve it once in Yumeiro's
 * WebView (headless first, then asks the user) and retry with the cleared cookies and the same
 * user agent. Same class name as Mihon's, which extensions-lib 1.6 sources check for.
 */
class CloudflareInterceptor(private val userAgent: () -> String) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)
        if (!BrowserCheck.isChallenge(response)) return response
        val url = request.url.toString()
        val cleared = runCatching { BrowserCheck.solveBlocking(url) }.getOrNull() ?: return response
        response.close()
        val cookies = CookieManager.getInstance().getCookie(url).orEmpty().split(';').mapNotNull { part ->
            val name = part.substringBefore('=').trim()
            if (name.isEmpty()) null else name to part.substringAfter('=', "").trim()
        }.toMap()
        // r57 SEC4-1: withClearance tags the cookies as this site's, so a redirect to another site drops them.
        val retry = if (cookies.isEmpty()) request.newBuilder().header("User-Agent", userAgent()).build()
        else BrowserCheck.withClearance(request, BrowserCheck.Clearance(cookies, userAgent()))
        @Suppress("UNUSED_VARIABLE") val unused = cleared
        return chain.proceed(retry)
    }
}
