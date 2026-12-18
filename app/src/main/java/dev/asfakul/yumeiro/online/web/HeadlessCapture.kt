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
import android.util.Log
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import dev.asfakul.yumeiro.stream.MediaKind
import dev.asfakul.yumeiro.stream.StreamRequest
import dev.asfakul.yumeiro.ui.screens.stream.CapturedStream
import dev.asfakul.yumeiro.ui.screens.stream.PageStreamCapture
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Last-resort recovery for links the host refuses everywhere except inside its own page.
 *
 * Loads the embed / episode page in an off-screen WebView (real Chromium: browser TLS fingerprint,
 * JavaScript, cookies, Cloudflare clearance), nudges its player to start muted, and captures the
 * manifest the page itself requests — together with the exact User-Agent, Referer, Origin and
 * cookies the page used. Playing that request natively then works for hosts that bind tokens to
 * the browser session. This automates the old advice "open it once in its own page".
 *
 * Nothing is decrypted or bypassed: DRM and sign-in stay with the site.
 */
object HeadlessCapture {
    private const val TAG = "HeadlessCapture"
    // Lazy so the pure helpers below (isTurnstile, askedForHumanCheck) load on a plain JVM too.
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private const val PROGRESSIVE_GRACE_MS = 2_500L

    /**
     * r58 (item 33b, hamyra.xyz): pages whose off-screen load ran Cloudflare's Turnstile widget (a per-play human
     * check). Kept so a page that then gave no stream can say why, instead of only "no stream". Host -> last time.
     */
    private val humanCheck = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private const val HUMAN_CHECK_KEEP_MS = 10 * 60_000L

    /** Pure → unit-tested: a request of Cloudflare's Turnstile widget. */
    fun isTurnstile(url: String): Boolean {
        val u = runCatching { java.net.URI(url) }.getOrNull() ?: return false
        return u.host.equals("challenges.cloudflare.com", true) && u.path.orEmpty().contains("turnstile", true)
    }

    /** True when an off-screen load of a page on [host] met a Turnstile check in the last few minutes. */
    fun askedForHumanCheck(host: String?): Boolean {
        val at = host?.lowercase()?.removePrefix("www.")?.let { humanCheck[it] }
        return at != null && System.currentTimeMillis() - at < HUMAN_CHECK_KEEP_MS
    }

    /** JS that starts the page's player (muted autoplay is allowed) and clicks common play buttons. */
    private const val NUDGE_JS = """
(function(){
  function go(){
    try { document.querySelectorAll('video').forEach(function(v){ v.muted = true; var p = v.play(); if (p && p.catch) p.catch(function(){}); }); } catch(e) {}
    try {
      var sel = ['.vjs-big-play-button','.jw-icon-display','.plyr__control--overlaid','.play-button','#play','.btn-play','[aria-label=Play]','button[aria-label^=Play]','.fp-ui','.playbtn'];
      sel.forEach(function(s){ var b = document.querySelector(s); if (b) b.click(); });
    } catch(e) {}
  }
  go(); setTimeout(go, 1200); setTimeout(go, 3000); setTimeout(go, 6000); setTimeout(go, 10000);
})();
"""

    /**
     * Loads [pageUrl] (with [referer] if given) and returns a playable request for the first stream
     * the page requests, or null after [timeoutMs].
     */
    suspend fun capture(
        context: Context,
        pageUrl: String,
        title: String,
        referer: String? = null,
        timeoutMs: Long = 22_000,
    ): StreamRequest? = withContext(Dispatchers.Main) {
        val result = CompletableDeferred<StreamRequest?>()
        val capture = PageStreamCapture()
        var web: WebView? = null
        try {
            web = create(context.applicationContext, pageUrl, title, capture, result)
            val headers = referer?.takeIf { it.isNotBlank() }?.let { mapOf("Referer" to it) } ?: emptyMap()
            SafeWebView.loadUrl(web, pageUrl, headers)
            withTimeoutOrNull(timeoutMs) { result.await() }
        } catch (t: Throwable) {
            Log.w(TAG, "capture failed for ${android.net.Uri.parse(pageUrl).host}", t)
            null
        } finally {
            web?.let { w -> main.post { SafeWebView.dispose(w) } }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun create(
        context: Context,
        pageUrl: String,
        title: String,
        capture: PageStreamCapture,
        result: CompletableDeferred<StreamRequest?>,
    ): WebView {
        val web = WebView(context)
        // Web pages must never read app files or content providers (default is "on" before Android 11).
        // File / content:// access set on the local in this function so CodeQL credits it (harden()-only is missed).
        web.settings.allowFileAccess = false
        web.settings.allowContentAccess = false
        val cookies = CookieManager.getInstance().apply { setAcceptCookie(true); setAcceptThirdPartyCookies(web, true) }
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            loadsImagesAutomatically = false
            blockNetworkImage = true
        }
        val ua = web.settings.userAgentString

        var pendingFile: Runnable? = null
        fun finish(c: CapturedStream) {
            if (result.isCompleted) return
            val cookie = runCatching { cookies.getCookie(c.url) }.getOrNull()
            result.complete(capture.toRequest(c, pageUrl, title, ua, cookie, base = null))
        }
        fun deliver(c: CapturedStream) {
            if (result.isCompleted) return
            if (c.kind == MediaKind.HLS || c.kind == MediaKind.DASH || c.kind == MediaKind.SMOOTH) {
                // A manifest is final (and wins over any earlier plain file).
                pendingFile?.let { main.removeCallbacks(it) }; pendingFile = null
                finish(c); return
            }
            // A plain file is often a short pre-roll that plays before the real HLS master: give
            // the page a moment to reveal the manifest before settling on the file.
            if (pendingFile != null) return
            pendingFile = Runnable { pendingFile = null; finish(capture.all().firstOrNull() ?: c) }.also { main.postDelayed(it, PROGRESSIVE_GRACE_MS) }
        }

        web.addJavascriptInterface(object {
            @JavascriptInterface fun onMedia(url: String) {
                if (AdFilter.isAd(url)) return
                capture.onRequest(url, "GET", emptyMap())?.let { c -> main.post { deliver(c) } }
            }
            // X7 (MASVS-PLATFORM-2): page script calls this; same bounds as the stream finder.
            @JavascriptInterface fun onDrm(system: String) {
                val clean = pageDrmSystemName(system)
                synchronized(capture) { capture.drmSystem = clean }
            }
        }, "MTFinder")

        SafeWebView.harden(web)
        // r57 item 33: the nudge also runs in every frame, from its start: a player inside a frame of another site
        // (kissasian's Byse server: its Play button lives in a bxpway.org frame) is never reached from the page itself.
        val everyFrame = runCatching {
            androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.DOCUMENT_START_SCRIPT) &&
                androidx.webkit.WebViewCompat.addDocumentStartJavaScript(web, NUDGE_JS, setOf("*")) != null
        }.getOrDefault(false)
        // A crashed page renderer must not take the app down: give up on this page instead.
        web.webViewClient = object : SafeWebViewClient(onGone = { if (!result.isCompleted) result.complete(null) }) {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                // Ads never load, so they can't be captured as "the stream" (black screen bug).
                if (AdFilter.isAd(request.url.toString())) return AdFilter.blocked()
                if (isTurnstile(request.url.toString())) {
                    android.net.Uri.parse(pageUrl).host?.lowercase()?.removePrefix("www.")?.let { humanCheck[it] = System.currentTimeMillis() }
                }
                val c = capture.onRequest(request.url.toString(), request.method, request.requestHeaders.orEmpty())
                if (c != null) main.post { deliver(c) }
                return null
            }

            override fun onPageFinished(view: WebView, url: String?) {
                if (result.isCompleted) return
                view.evaluateJavascript(PageStreamCapture.HOOK_JS, null)
                if (!everyFrame) view.evaluateJavascript(NUDGE_JS, null)
            }
        }
        return web
    }
}

/**
 * X7-4 (MASVS-PLATFORM-2): the DRM system name a page script reports through `MTFinder.onDrm`
 * (HeadlessCapture and the stream finder). The page controls the string, so it is cut to 40
 * characters and kept to letters, digits and `.-_ ` before it is stored or shown.
 */
internal fun pageDrmSystemName(raw: String): String = raw.take(40).filter { it.isLetterOrDigit() || it in ".-_ " }
