/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.web

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import android.webkit.WebView
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

/**
 * r56 item 30: a SkyStream plugin's `solveCaptcha(siteKey, pageUrl)` — the site's own Cloudflare Turnstile widget,
 * run for the site's address, hands back the token the site asks for (CineFreak's player: "Update SkyStream to v2.9.0
 * or newer, which can pass it"). Nothing is made up: Cloudflare's widget decides, in a real WebView.
 *
 * Order: an off-screen WebView first (most widgets pass without a tap). If the widget wants a person, the same quiet
 * Verify card as other checks ([dev.asfakul.yumeiro.online.ExtensionCheckWindows]) is offered — never a window that
 * opens by itself, so nothing appears over a video — and Verify shows the widget in Yumeiro's check sheet. The wait is
 * bounded by the plugin call; a failure says why (unreachable, closed, WebView too old, site refused).
 *
 * Callers asking for the same site key on the same site at the same time share one check and its token. A finished
 * token is not handed out again later: Cloudflare accepts each token once (siteverify), so a kept one would only fail.
 */
object CaptchaTokens {
    private const val TAG = "CaptchaTokens"

    /** How long the widget gets off screen before the user is asked. */
    const val SILENT_MS = 12_000L

    enum class Fail(val message: String) {
        UNREACHABLE("Cloudflare's check could not be reached"),
        CANCELLED("The check was not completed"),
        OUTDATED("This device's Android System WebView is too old for this check; update it from the Play Store"),
        REFUSED("The site's check refused this request"),
        BAD_INPUT("This source asked for a check without a valid site key"),
    }

    /** One answer: a token, or why there is none. */
    data class Answer(val token: String? = null, val fail: Fail? = null)

    private val KEY = Regex("[0-9A-Za-z_-]{8,128}")
    private val NOT_KEY = Regex("[^0-9A-Za-z_-]")
    private val CHROME = Regex("Chrome/(\\d+)")

    private val running = ConcurrentHashMap<String, Deferred<Answer>>()
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.Default)

    /** Turnstile site keys are short base-62 words with - and _. Pure → unit-tested. */
    fun validKey(siteKey: String): Boolean = KEY.matches(siteKey)

    /** scheme://host/ of [pageUrl], or null unless it is a web address. Pure → unit-tested. */
    fun originOf(pageUrl: String): String? = runCatching {
        val u = java.net.URI(pageUrl.trim())
        val scheme = u.scheme?.lowercase()
        if ((scheme != "https" && scheme != "http") || u.host.isNullOrBlank()) null
        else "$scheme://${u.host}${if (u.port > 0) ":" + u.port else ""}/"
    }.getOrNull()

    /** The page the widget runs in (for the site's address). Pure → unit-tested. */
    fun pageFor(siteKey: String): String {
        val key = siteKey.replace(NOT_KEY, "")
        return """<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
<script>function yuSet(id,v){var e=document.getElementById(id);if(e&&!e.value)e.value=v;}
function yuReady(){try{turnstile.render('#yuw',{sitekey:'$key',callback:function(t){yuSet('yut',t);},
'error-callback':function(c){yuSet('yue','error:'+c);return true;},'unsupported-callback':function(){yuSet('yue','unsupported');},
'expired-callback':function(){try{turnstile.reset('#yuw');}catch(e){}}});}catch(e){yuSet('yue','unsupported');}}</script>
<script src="https://challenges.cloudflare.com/turnstile/v0/api.js?onload=yuReady&render=explicit" async defer
 onload="window.yuLoaded=1" onerror="yuSet('yue','unreachable')"></script></head>
<body style="margin:0;background:#fff;display:flex;justify-content:center;padding-top:48px">
<div id="yuw"></div><input type="hidden" id="yut"><input type="hidden" id="yue"></body></html>"""
    }

    /** Reads the page's state: "ok:<token>", "error:<code>", "unsupported", "unreachable", "loading", "waiting". */
    const val STATE_JS = "(function(){try{var t=document.getElementById('yut'),e=document.getElementById('yue');" +
        "if(t&&t.value)return 'ok:'+t.value;if(e&&e.value)return e.value;" +
        "if(window.yuLoaded&&typeof window.turnstile==='undefined')return 'unsupported';" +
        "return window.yuLoaded?'waiting':'loading';}catch(x){return 'loading'}})()"

    /** A WebView older than Chromium 90, where Turnstile's widget hangs. Pure → unit-tested. */
    fun oldWebView(userAgent: String): Boolean =
        CHROME.find(userAgent)?.groupValues?.get(1)?.toIntOrNull()?.let { it < 90 } ?: false

    /** What a [STATE_JS] answer means: a token, a final failure, or null (keep waiting). Pure → unit-tested. */
    fun read(raw: String?): Answer? {
        val s = raw?.trim()?.removeSurrounding("\"").orEmpty()
        return when {
            s.startsWith("ok:") && s.length > 3 -> Answer(token = s.removePrefix("ok:"))
            s == "unsupported" -> Answer(fail = Fail.OUTDATED)
            s == "unreachable" -> Answer(fail = Fail.UNREACHABLE)
            // Cloudflare's codes: 110xxx = the key or the address is not accepted, 200500 = its frame did not load.
            // Others (300xxx/600xxx: the challenge failed) are retried by the widget itself.
            s.startsWith("error:110") -> Answer(fail = Fail.REFUSED)
            s.startsWith("error:2005") -> Answer(fail = Fail.UNREACHABLE)
            else -> null
        }
    }

    /** The check the off-screen pass and the sheet run (tests swap it). */
    @Volatile internal var solver: suspend (siteKey: String, origin: String, label: String, waitMs: Long) -> Answer = ::check

    /**
     * A token for [siteKey] on [pageUrl], waiting at most [waitMs]. [label] is the extension's name on the Verify card.
     * Call off the main thread.
     */
    suspend fun turnstile(siteKey: String, pageUrl: String, label: String, waitMs: Long): Answer {
        val origin = originOf(pageUrl)
        if (!validKey(siteKey) || origin == null) return Answer(fail = Fail.BAD_INPUT)
        val id = "$siteKey@${VerificationPolicy.normalize(java.net.URI(origin).host)}"
        val job = running.computeIfAbsent(id) { _ ->
            scope.async {
                try { solver(siteKey, origin, label, waitMs) } finally { running.remove(id) }
            }
        }
        return withTimeoutOrNull(waitMs) { job.await() } ?: Answer(fail = Fail.CANCELLED)
    }

    private suspend fun check(siteKey: String, origin: String, label: String, waitMs: Long): Answer {
        val ctx = BrowserCheck.context()
        val host = VerificationPolicy.normalize(java.net.URI(origin).host)
        val html = pageFor(siteKey)
        val started = System.currentTimeMillis()
        Log.i(TAG, "$host: Turnstile check for $label")
        val silent = ctx?.let { offScreen(it, origin, html, minOf(SILENT_MS, waitMs)) }
        return when {
            ctx == null -> Answer(fail = Fail.UNREACHABLE)
            silent != null -> silent.also {
                it.token?.let { VerificationCenter.report(host, VerificationCenter.Outcome.PASSED, label) }
                Log.i(TAG, "$host: off screen -> ${if (it.token != null) "token" else it.fail}")
            }
            else -> withPerson(ctx, Page(host, origin, html, label), waitMs - (System.currentTimeMillis() - started))
        }
    }

    private class Page(val host: String, val origin: String, val html: String, val label: String)

    /** The widget wants a person: the Verify card (never a window over the video), then the check window. */
    private suspend fun withPerson(ctx: Context, p: Page, left: Long): Answer {
        val canAsk = left >= 5_000 && VerificationCenter.mayAsk(p.host) && !VerificationCenter.isBlocked(p.host)
        if (!canAsk) return Answer(fail = Fail.CANCELLED)
        VerificationCenter.report(p.host, VerificationCenter.Outcome.NEEDS_PERSON, p.label)
        val token = CompletableDeferred<String>()
        val shown = dev.asfakul.yumeiro.online.ExtensionCheckWindows.offerVerify(ctx, p.label, p.host) {
            BrowserCheck.openToken(p.origin, p.html, token)
        }
        val got = if (shown) withTimeoutOrNull(left) { token.await() } else null
        if (shown && got == null) BrowserCheck.closeToken(token)
        got?.let { VerificationCenter.report(p.host, VerificationCenter.Outcome.PASSED, p.label) }
        return got?.let { Answer(token = it) } ?: Answer(fail = Fail.CANCELLED)
    }

    /** The widget in an off-screen WebView: an answer, or null when it wants a person. */
    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun offScreen(ctx: Context, origin: String, html: String, ms: Long): Answer? {
        var web: WebView? = null
        var engine = ""
        return try {
            val made = withContext(Dispatchers.Main) {
                runCatching {
                    // Local + with(page), never WebView(..).apply {}: CodeQL counts apply's result as a new WebView.
                    val page = WebView(ctx)
                    page.settings.allowFileAccess = false
                    page.settings.allowContentAccess = false
                    engine = page.settings.userAgentString.orEmpty() // the real Chromium version, before ours
                    web = page
                    with(page) {
                        SafeWebView.harden(this)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.userAgentString = BrowserCheck.userAgent()
                        android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        webViewClient = object : SafeWebViewClient({ web = null }) {
                            override fun shouldOverrideUrlLoading(view: WebView?, request: android.webkit.WebResourceRequest?): Boolean =
                                request?.isForMainFrame == true // the widget page never navigates
                        }
                        measure(
                            android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
                            android.view.View.MeasureSpec.makeMeasureSpec(1920, android.view.View.MeasureSpec.EXACTLY),
                        )
                        layout(0, 0, 1080, 1920)
                        loadDataWithBaseURL(origin, html, "text/html", "utf-8", null)
                    }
                }.onFailure { Log.w(TAG, "off-screen check failed", it) }.isSuccess
            }
            if (!made) return Answer(fail = Fail.UNREACHABLE) // no WebView on this device
            withTimeoutOrNull(ms) {
                var answer: Answer? = null
                while (answer == null) {
                    delay(500)
                    val w = web ?: return@withTimeoutOrNull Answer(fail = Fail.UNREACHABLE) // renderer gone
                    answer = read(state(w))
                }
                answer
            } ?: Answer(fail = Fail.OUTDATED).takeIf { oldWebView(engine) } // TV24 50089809050: Chromium 53 never answers
        } finally {
            web?.let { w -> withContext(kotlinx.coroutines.NonCancellable + Dispatchers.Main) { SafeWebView.dispose(w) } }
        }
    }

    private suspend fun state(w: WebView): String? {
        val done = CompletableDeferred<String?>()
        withContext(Dispatchers.Main) { runCatching { w.evaluateJavascript(STATE_JS) { done.complete(it) } }.onFailure { done.complete(null) } }
        return withTimeoutOrNull(1_500) { done.await() }
    }
}
