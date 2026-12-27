/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.web

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebResourceRequest
import android.webkit.WebView
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import kotlin.coroutines.resume

/**
 * A page's DOM after it ran its own scripts, read from an off-screen WebView. Used by extension hosts that let a
 * source ask for a rendered page (Hikari `rendered`, MiruTime `webview_fetch`). Moved out of HikariHost in r75
 * unchanged, plus two optional extras for MiruTime: one click on a CSS selector and a marker the DOM must contain.
 */
object HiddenPage {
    /**
     * r53 item 14 (same fix as BrowserCheck): a search across many sources asked for one off-screen WebView each,
     * all built on the main thread together. At most 2 hidden pages run at once (rendering and request capture
     * together); the rest wait their turn.
     */
    val pages = Semaphore(2)

    /** Only http(s) pages are rendered; intent:, file:, content:, javascript: and the rest are refused. */
    fun isWebUrl(url: String): Boolean = url.trim().let { it.startsWith("https://", true) || it.startsWith("http://", true) }

    /**
     * What to render. [accept] picks the DOM to return (polled every 0.7 s after each load). [click] is a CSS
     * selector (never script): the page's first match is clicked once per loaded document.
     */
    class Ask(val url: String, val timeoutMs: Long, val userAgent: String, val click: String? = null, val accept: (String) -> Boolean)

    /** The first DOM [ask] accepts; null for a non-web address, on timeout or a dead renderer. */
    suspend fun render(ctx: Context, ask: Ask): String? =
        if (!isWebUrl(ask.url)) null else pages.withPermit { renderNow(ctx, ask) }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun renderNow(ctx: Context, ask: Ask): String? {
        val main = Handler(Looper.getMainLooper())
        // The selector is passed as a JSON string literal, so plugin text is data, never code.
        val clickJs = ask.click?.let { "(function(){if(window.__yumClicked)return;try{var e=document.querySelector(${JSONObject.quote(it)});if(e){window.__yumClicked=1;e.click();}}catch(x){}})()" }
        var view: WebView? = null
        return try {
            withTimeoutOrNull(ask.timeoutMs.coerceIn(3_000, 60_000)) {
                suspendCancellableCoroutine { cont ->
                    fun done(html: String?) { if (cont.isActive) cont.resume(html) }
                    main.post {
                        val wv = runCatching { WebView(ctx) }.getOrNull() ?: return@post done(null)
                        view = wv
                        // The page is remote and untrusted (CQ-125/126): the common hardening (no file:// or content://,
                        // no automatic windows, the user's proxy), no JavaScript bridge, and only http(s) navigations.
                        SafeWebView.harden(wv)
                        wv.settings.allowFileAccess = false
                        wv.settings.allowContentAccess = false
                        wv.settings.javaScriptEnabled = true
                        wv.settings.domStorageEnabled = true
                        wv.settings.userAgentString = ask.userAgent
                        fun poll(n: Int) {
                            if (!cont.isActive) return
                            clickJs?.let { wv.evaluateJavascript(it, null) }
                            wv.evaluateJavascript("document.documentElement.outerHTML") { raw ->
                                val html = runCatching { org.json.JSONTokener(raw).nextValue() as? String }.getOrNull()
                                if (html != null && ask.accept(html)) done(html)
                                else main.postDelayed({ poll(n + 1) }, 700)
                            }
                        }
                        // r62 crash: a detached page whose renderer dies must not take the app with it (SafeWebViewClient
                        // answers onRenderProcessGone); the call then ends with no page.
                        wv.webViewClient = object : SafeWebViewClient(onGone = { done(null) }) {
                            override fun shouldOverrideUrlLoading(v: WebView?, request: WebResourceRequest?): Boolean =
                                !isWebUrl(request?.url?.toString().orEmpty())
                            override fun onPageFinished(v: WebView?, u: String?) { main.postDelayed({ poll(0) }, 400) }
                        }
                        wv.loadUrl(ask.url)
                    }
                }
            }
        } finally {
            main.post { view?.let { runCatching { it.stopLoading(); it.destroy() } } }
        }
    }
}
