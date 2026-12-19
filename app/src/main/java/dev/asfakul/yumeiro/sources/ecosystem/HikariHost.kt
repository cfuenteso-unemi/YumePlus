/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.ecosystem

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import com.hikari.ext.HikariResponse
import com.hikari.ext.HikariWebViewResult
import com.lagradost.cloudstream3.network.WebViewResolver
import dev.asfakul.yumeiro.network.NetworkClient
import dev.asfakul.yumeiro.online.web.SafeWebView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import kotlin.coroutines.resume

/**
 * R28 item 19: what [com.hikari.ext.HikariNet] runs on. Yumeiro's shared OkHttp client (one
 * dispatcher, DNS and proxy settings), a size cap per response so an extension can't fill memory
 * on a 2 GB phone, and Yumeiro's own WebView helpers for rendered pages and request capture.
 */
object HikariHost {
    const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36"
    const val MAX_BODY = 8L * 1024 * 1024

    @Volatile internal var app: Context? = null

    private fun request(method: String, url: String, headers: Map<String, String>, body: String?, contentType: String?): Request {
        val b = Request.Builder().url(url)
        if (headers.keys.none { it.equals("User-Agent", true) }) b.header("User-Agent", UA)
        headers.forEach { (k, v) -> if (v.isNotBlank()) runCatching { b.header(k, v) } }
        if (method == "POST") b.post((body ?: "").toRequestBody((contentType ?: "application/json; charset=utf-8").toMediaTypeOrNull()))
        return b.build()
    }

    private fun capped(r: okhttp3.Response): ByteArray? {
        val src = r.body.source()
        src.request(MAX_BODY + 1)
        if (src.buffer.size > MAX_BODY) return null
        return src.buffer.readByteArray()
    }

    suspend fun text(method: String, url: String, headers: Map<String, String>, body: String?, contentType: String?): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                NetworkClient.get(app).newCall(request(method, url, headers, body, contentType)).execute().use { r ->
                    if (!r.isSuccessful) null else capped(r)?.toString(Charsets.UTF_8)
                }
            }.getOrNull()
        }

    suspend fun bytes(url: String, headers: Map<String, String>): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            NetworkClient.get(app).newCall(request("GET", url, headers, null, null)).execute().use { r -> if (!r.isSuccessful) null else capped(r) }
        }.getOrNull()
    }

    suspend fun response(url: String, headers: Map<String, String>): HikariResponse? = withContext(Dispatchers.IO) {
        runCatching {
            NetworkClient.get(app).newCall(request("GET", url, headers, null, null)).execute().use { r ->
                HikariResponse(r.code, r.request.url.toString(), capped(r)?.toString(Charsets.UTF_8))
            }
        }.getOrNull()
    }

    private val BLOCK_MARKERS = listOf(
        "cf-chl-", "challenge-platform", "cf-turnstile", "cf-browser-verification", "Just a moment...",
        "Attention Required!", "Checking your browser", "Verify you are human", "hcaptcha", "datadome",
    )

    /** True for a bot-check page instead of content. */
    fun looksBlocked(html: String): Boolean = html.take(40_000).let { p -> BLOCK_MARKERS.any { p.contains(it, ignoreCase = true) } }

    /** Only http(s) pages are rendered; intent:, file:, content:, javascript: and the rest are refused. */
    internal fun isWebUrl(url: String): Boolean = url.trim().let { it.startsWith("https://", true) || it.startsWith("http://", true) }

    /** The page's DOM after it ran its scripts, in an off-screen WebView; null on timeout. */
    suspend fun rendered(url: String, timeoutMs: Long): String? {
        val ctx = app?.takeIf { isWebUrl(url) } ?: return null
        return pages.withPermit { renderedNow(ctx, url, timeoutMs) }
    }

    /**
     * r53 item 14 (same fix as BrowserCheck): a search across many Hikari sources asked for one off-screen WebView
     * each, all built on the main thread together. At most 2 hidden pages run at once; the rest wait their turn.
     */
    private val pages = Semaphore(2)

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun renderedNow(ctx: Context, url: String, timeoutMs: Long): String? {
        val main = Handler(Looper.getMainLooper())
        var view: WebView? = null
        return try {
            withTimeoutOrNull(timeoutMs.coerceIn(3_000, 60_000)) {
                suspendCancellableCoroutine { cont ->
                    main.post {
                        val wv = runCatching { WebView(ctx) }.getOrNull() ?: run { if (cont.isActive) cont.resume(null); return@post }
                        view = wv
                        // The page is remote and untrusted (CQ-125/126): the common hardening (no file:// or content://,
                        // no automatic windows, the user's proxy), no JavaScript bridge, and only http(s) navigations.
                        SafeWebView.harden(wv)
                        wv.settings.allowFileAccess = false
                        wv.settings.allowContentAccess = false
                        wv.settings.javaScriptEnabled = true
                        wv.settings.domStorageEnabled = true
                        wv.settings.userAgentString = UA
                        fun poll(n: Int) {
                            if (!cont.isActive) return
                            wv.evaluateJavascript("document.documentElement.outerHTML") { raw ->
                                val html = runCatching { org.json.JSONTokener(raw).nextValue() as? String }.getOrNull()
                                if (html != null && html.length > 200 && !looksBlocked(html)) { if (cont.isActive) cont.resume(html) }
                                else main.postDelayed({ poll(n + 1) }, 700)
                            }
                        }
                        // r62 crash: a detached page whose renderer dies must not take the app with it (SafeWebViewClient
                        // answers onRenderProcessGone); the call then ends with no page.
                        wv.webViewClient = object : dev.asfakul.yumeiro.online.web.SafeWebViewClient(onGone = { if (cont.isActive) cont.resume(null) }) {
                            override fun shouldOverrideUrlLoading(v: WebView?, request: WebResourceRequest?): Boolean =
                                !isWebUrl(request?.url?.toString().orEmpty())
                            override fun onPageFinished(v: WebView?, u: String?) { main.postDelayed({ poll(0) }, 400) }
                        }
                        wv.loadUrl(url)
                    }
                }
            }
        } finally {
            main.post { view?.let { runCatching { it.stopLoading(); it.destroy() } } }
        }
    }

    /** Requests the page makes that match [capture] (and [additional]), with their headers and cookies. */
    suspend fun capture(url: String, capture: Regex, additional: List<Regex>, timeoutMs: Long, script: String?): List<HikariWebViewResult> =
        withContext(Dispatchers.IO) {
            pages.withPermit { runCatching {
                val resolver = WebViewResolver(interceptUrl = capture, additionalUrls = additional, script = script, timeout = timeoutMs.coerceIn(5_000, 60_000))
                val (hit, extra) = resolver.resolveUsingWebView(url)
                (listOfNotNull(hit) + extra).map { r ->
                    val h = r.headers.toMap().filterValues { it.isNotBlank() }.toMutableMap()
                    if (h.keys.none { it.equals("Cookie", true) }) {
                        runCatching { CookieManager.getInstance().getCookie(r.url.toString()) }.getOrNull()?.takeIf { it.isNotBlank() }?.let { h["Cookie"] = it }
                    }
                    HikariWebViewResult(r.url.toString(), h)
                }
            }.getOrDefault(emptyList()) }
        }
}
