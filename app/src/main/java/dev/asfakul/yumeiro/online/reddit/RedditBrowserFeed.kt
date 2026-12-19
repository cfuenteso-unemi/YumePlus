/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.reddit

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import dev.asfakul.yumeiro.online.web.SafeWebView
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * r37 item 20: "Couldn't load Reddit right now." Reddit's edge refuses plain HTTP clients from many networks
 * (403 "Blocked", 429 at once, old.reddit → login), while the same feed opens in a browser. When every host refused
 * the feed, it is read once more in an off-screen browser engine (Yumeiro's own WebView, with the person's Reddit
 * cookies), which Reddit answers like the site. The page is untrusted: hardened, no bridge, Reddit-only navigation.
 */
object RedditBrowserFeed {

    /** Only reddit.com addresses (and its feeds) may load here. */
    internal fun allowed(url: String): Boolean = runCatching {
        val u = java.net.URI(url)
        (u.scheme == "https" || u.scheme == "http") && (u.host == "reddit.com" || u.host.orEmpty().endsWith(".reddit.com") ||
            url.startsWith(RedditWeb.base.trimEnd('/') + "/"))
    }.getOrDefault(false)

    /**
     * The feed is fetched from inside a Reddit page (same origin, the browser's own connection and cookies). r39: the
     * feed address itself was loaded before, but Reddit answers it as application/atom+xml, which the browser engine
     * does not show as a page, so nothing could be read and "Couldn't load Reddit" stayed (device run 47759413553).
     */
    private fun fetchJs(url: String, origin: String) = "(function(){if(window.__yuFeedAsked)return;" +
        // Only from the site itself (not a browser error page, whose origin is \"null\").
        "if(location.origin+'/'!==" + org.json.JSONObject.quote(origin) + ")return;window.__yuFeedAsked=true;window.__yuFeed=null;" +
        "fetch(" + org.json.JSONObject.quote(url) + ",{credentials:'include',headers:{'Accept':'application/atom+xml, application/xml;q=0.9, */*;q=0.5'}})" +
        ".then(function(r){return r.text()}).then(function(t){window.__yuFeed=t}).catch(function(){window.__yuFeed=''})})()"
    private const val READ_FETCHED = "(function(){return window.__yuFeed==null?null:String(window.__yuFeed)})()"

    /** The feed's site origin ("https://www.reddit.com/"). */
    internal fun originOf(url: String): String? = runCatching {
        val u = java.net.URI(url)
        u.scheme + "://" + u.rawAuthority + "/"
    }.getOrNull()

    internal fun postsIn(text: String): List<RedditFeed.Post>? =
        if (text.contains("<entry")) runCatching { RedditFeed.parse(text.substring(text.indexOf("<feed").coerceAtLeast(0))) }.getOrNull() else null

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun load(context: Context, url: String, timeoutMs: Long = 20_000): List<RedditFeed.Post>? {
        if (!allowed(url)) return null
        val origin = originOf(url)?.takeIf { allowed(it) } ?: return null
        // The page the feed is fetched from: the site's small robots.txt (same origin, loads at once; Reddit's home
        // page is a heavy app). Any answer with a body gives the page the site's origin.
        val page = origin + "robots.txt"
        val app = context.applicationContext
        val main = Handler(Looper.getMainLooper())
        var view: WebView? = null
        return try {
            withTimeoutOrNull(timeoutMs) {
                suspendCancellableCoroutine { cont ->
                    main.post {
                        val wv = runCatching { WebView(app) }.getOrNull() ?: run { if (cont.isActive) cont.resume(null); return@post }
                        view = wv
                        SafeWebView.harden(wv)
                        wv.settings.allowFileAccess = false
                        wv.settings.allowContentAccess = false
                        wv.settings.javaScriptEnabled = true
                        wv.settings.domStorageEnabled = true
                        var polling = false
                        var done = false
                        fun poll() {
                            if (!cont.isActive) return
                            wv.evaluateJavascript(READ_FETCHED) { raw ->
                                val text = runCatching { org.json.JSONTokener(raw).nextValue() as? String }.getOrNull()
                                when {
                                    text == null -> main.postDelayed({ poll() }, 400)
                                    else -> if (cont.isActive) cont.resume(postsIn(text).takeUnless { it.isNullOrEmpty() })
                                }
                            }
                        }
                        fun ask() {
                            if (!cont.isActive || done) return
                            wv.evaluateJavascript(fetchJs(url, origin), null)
                            if (!polling) { polling = true; main.postDelayed({ poll() }, 300) }
                        }
                        // r62: all WebViews share one renderer; without a handler its death killed the whole app.
                        wv.webViewClient = dev.asfakul.yumeiro.diagnostics.RenderGoneGuard(object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(v: WebView?, request: WebResourceRequest?): Boolean =
                                !allowed(request?.url?.toString().orEmpty())
                            // The fetch only needs the page's origin, not the whole page: it starts once the page is visible.
                            override fun onPageCommitVisible(v: WebView?, u: String?) = ask()
                            override fun onPageFinished(v: WebView?, u: String?) {
                                ask()
                                // Still not on the site after the page finished (an error page): nothing to read.
                                v?.evaluateJavascript("location.origin+'/'") { o ->
                                    if (runCatching { org.json.JSONTokener(o).nextValue() as? String }.getOrNull() != origin) {
                                        done = true; if (cont.isActive) cont.resume(null)
                                    }
                                }
                            }
                        }, "reddit feed")
                        wv.loadUrl(page)
                    }
                }
            }
        } finally {
            main.post { view?.let { runCatching { it.stopLoading(); it.destroy() } } }
        }
    }
}
