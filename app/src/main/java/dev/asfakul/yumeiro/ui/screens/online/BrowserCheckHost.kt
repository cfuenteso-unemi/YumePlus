/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.online

import dev.asfakul.yumeiro.ui.theme.pageBackground
import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebChromeClient
import dev.asfakul.yumeiro.online.web.SafeWebView
import dev.asfakul.yumeiro.online.web.SafeWebViewClient
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.VerifiedUser
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.asfakul.yumeiro.online.web.BrowserCheck
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.yuRound

/**
 * Shows a site's "verify you're human" page when it can't pass on its own. The user completes the
 * check in a normal web page; the cookie it sets is then used for that site's requests.
 * Add once near the app root.
 *
 * The page loaded is the site's own page (an API / video URL is solved on the home page, see
 * [BrowserCheck.challengePage]). If the site answers with a firewall block instead of a check, the
 * page closes and explains it, instead of leaving the user on "Sorry, you have been blocked".
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserCheckHost() {
    val pending by BrowserCheck.pending.collectAsState()
    val p = pending ?: return
    var progress by remember(p) { mutableIntStateOf(0) }
    var rendererGone by remember(p) { mutableStateOf(false) }
    var webFailure by remember(p) { mutableStateOf<String?>(null) }
    var visible by remember(p) { mutableStateOf(false) }
    var blocked by remember(p) { mutableIntStateOf(0) }
    var lastBlocked by remember(p) { mutableStateOf<String?>(null) }
    // "Open anyway" loads the held-back page in the check page. Holds a loader, not the WebView itself,
    // so no WebView object lives in Compose state (and none outlives the dialog).
    var openInPage by remember(p) { mutableStateOf<((String) -> Unit)?>(null) }
    Dialog(onDismissRequest = { BrowserCheck.cancel(pageFailed = p.purpose == BrowserCheck.Purpose.CHECK && (webFailure != null || rendererGone)) }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        FullScreenDialogBars()
        Column(Modifier.fillMaxSize().pageBackground().testTag("browser_check")) {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.VerifiedUser, null, tint = SpotifyGreen, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    val login = p.purpose == BrowserCheck.Purpose.LOGIN
                    Text(if (!p.manual) tr(R.string.verify_youre_human, "Verify you're human") else if (login) "Sign in to ${p.host}" else "Open ${p.host}",
                        color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1)
                    Text(
                        when {
                            !p.manual -> "${p.host} checks visitors — tap the box if one is shown. This closes on its own."
                            login -> tr(R.string.sign_in_on_the_site_then, "Sign in on the site, then tap Done. YumePlus keeps the login for this site only.")
                            else -> tr(R.string.solve_the_captcha_or_sign_in, "Solve the captcha or sign in if the site asks, then tap Done.")
                        },
                        color = TextSecondary, fontSize = 11.sp, lineHeight = 14.sp,
                    )
                }
                if (p.manual) androidx.compose.material3.TextButton(onClick = { BrowserCheck.finish(webFailure != null || rendererGone) }, modifier = Modifier.testTag("browser_check_done")) {
                    Text(stringResource(R.string.done), color = SpotifyGreen, fontWeight = FontWeight.Bold)
                }
                IconButton(onClick = { BrowserCheck.cancel(pageFailed = p.purpose == BrowserCheck.Purpose.CHECK && (webFailure != null || rendererGone)) }, modifier = Modifier.testTag("browser_check_cancel")) { Icon(Icons.Default.Close, stringResource(R.string.cancel), tint = TextPrimary) }
            }
            if (p.manual && p.purpose == BrowserCheck.Purpose.LOGIN) SignupGuide(p.host)
            if (progress in 1..99) {
                LinearProgressIndicator(progress = { progress / 100f }, color = SpotifyGreen, modifier = Modifier.fillMaxWidth().height(2.dp))
            } else Spacer(Modifier.height(2.dp))
            webFailure?.let { androidx.compose.material3.Text(it) }
            if (rendererGone) {
                Text(stringResource(R.string.the_page_stopped_responding_close_this), color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(24.dp))
                return@Column
            }
            androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        // Local + with(page), never WebView(..).apply {}: CodeQL counts apply's result as a new WebView and misses these settings.
                        // Local files and content:// stay blocked (also set in harden()).
                        val page = WebView(ctx)
                        page.settings.allowFileAccess = false
                        page.settings.allowContentAccess = false
                        with(page) {
                            SafeWebView.harden(this)
                            SafeWebView.addAdShield(this)
                            // Never flash black while the first page paints.
                            setBackgroundColor(android.graphics.Color.WHITE)
                            // Captcha / sign-in pages need JavaScript (reviewed, docs/security/AUDIT.md). No JS bridge is added.
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.userAgentString = BrowserCheck.userAgent()
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            val root = BrowserCheck.challengePage(p.url, method = "POST") // scheme://host/
                            var triedRoot = p.url == root
                            val login = p.purpose == BrowserCheck.Purpose.LOGIN
                            val main = this
                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) { progress = newProgress; if (newProgress >= 80) visible = true }
                                // Pop-ups / new tabs: read where they go, then drop them (ads) or, for the
                                // site's own sign-in pages, open them in this page.
                                override fun onCreateWindow(view: WebView?, isDialog: Boolean, isUserGesture: Boolean, resultMsg: android.os.Message?): Boolean {
                                    val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                                    // Throwaway view that only learns where the pop-up wants to go; it never runs the
                                    // pop-up's scripts and can't read local files or content:// URIs.
                                    val probe = WebView(ctx)
                                    probe.settings.javaScriptEnabled = false
                                    probe.settings.allowFileAccess = false
                                    probe.settings.allowContentAccess = false
                                    var probeDone = false
                                    // r62 (crash lane): a renderer that dies must not take the app with it: this detached
                                    // probe answers onRenderProcessGone too (every WebView client must).
                                    probe.webViewClient = object : SafeWebViewClient(onGone = { probeDone = true }) {
                                        private var handled = false
                                        private fun route(target: String?) {
                                            if (handled) return
                                            handled = true
                                            probeDone = true
                                            val decision = dev.asfakul.yumeiro.online.web.AdShield.decidePopup(p.url, main.url, target, login)
                                            if (decision == dev.asfakul.yumeiro.online.web.AdShield.Decision.ALLOW && target != null) main.loadUrl(target)
                                            else { blocked++; if (target != null && target.startsWith("http")) lastBlocked = target }
                                            main.post { SafeWebView.dispose(probe) }
                                        }
                                        override fun shouldOverrideUrlLoading(v: WebView?, request: android.webkit.WebResourceRequest?): Boolean { route(request?.url?.toString()); return true }
                                        override fun onPageStarted(v: WebView?, url: String?, favicon: android.graphics.Bitmap?) { route(url) }
                                    }
                                    transport.webView = probe
                                    resultMsg.sendToTarget()
                                    // window.open() with no URL never navigates: dispose the probe instead of leaking it.
                                    // Main-looper handler, not main.postDelayed: that never runs once the dialog is closed.
                                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ if (!probeDone) { probeDone = true; SafeWebView.dispose(probe) } }, POPUP_PROBE_TIMEOUT_MS)
                                    return true
                                }
                            }
                            webViewClient = object : SafeWebViewClient(onGone = { rendererGone = true }, onPageError = { webFailure = it; progress = 100 }) {
                                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                                    webFailure = null
                                }
                                override fun shouldOverrideUrlLoading(view: WebView?, request: android.webkit.WebResourceRequest?): Boolean {
                                    val r = request ?: return false
                                    if (!r.isForMainFrame) return false
                                    val target = r.url.toString()
                                    val d = dev.asfakul.yumeiro.online.web.AdShield.decideNavigation(p.url, view?.url, target, r.hasGesture(), r.isRedirect, login)
                                    if (d == dev.asfakul.yumeiro.online.web.AdShield.Decision.ALLOW) return false
                                    blocked++
                                    if (target.startsWith("http")) lastBlocked = target
                                    return true
                                }
                                override fun shouldInterceptRequest(view: WebView?, request: android.webkit.WebResourceRequest?): android.webkit.WebResourceResponse? {
                                    val url = request?.url?.toString() ?: return null
                                    if (request.isForMainFrame || !dev.asfakul.yumeiro.online.web.AdShield.blockRequest(url)) return null
                                    return dev.asfakul.yumeiro.online.web.AdFilter.blocked()
                                }
                                override fun onPageCommitVisible(view: WebView?, url: String?) { visible = true }
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    visible = true
                                    CookieManager.getInstance().flush()
                                    BrowserCheck.onPageLoaded(url ?: p.url)
                                    // "Sorry, you have been blocked" is a firewall answer, not a captcha.
                                    if (p.manual || p.html != null) return
                                    view?.evaluateJavascript(BrowserCheck.IS_BLOCK_JS) { r ->
                                        if (r != "true") return@evaluateJavascript
                                        if (!triedRoot) { triedRoot = true; view.loadUrl(root) }
                                        else BrowserCheck.onBlocked(p.host)
                                    }
                                }
                            }
                            openInPage = { u -> main.loadUrl(u) }
                            val widget = p.html
                            if (widget == null) loadUrl(p.url)
                            else {
                                // r56: a SkyStream plugin's Turnstile check, for the site's address; its token is read
                                // from the page every half second (no JS bridge).
                                loadDataWithBaseURL(p.url, widget, "text/html", "utf-8", null)
                                val tick = object : Runnable {
                                    override fun run() {
                                        if (p.done.isCompleted) return
                                        runCatching {
                                            main.evaluateJavascript(dev.asfakul.yumeiro.online.web.CaptchaTokens.STATE_JS) { r ->
                                                dev.asfakul.yumeiro.online.web.CaptchaTokens.read(r)?.token?.let(BrowserCheck::deliverToken)
                                            }
                                        }
                                        main.postDelayed(this, 500)
                                    }
                                }
                                main.postDelayed(tick, 500)
                            }
                        }
                        page
                    },
                    onRelease = { openInPage = null; SafeWebView.dispose(it) },
                )
                if (!visible) Column(
                    Modifier.fillMaxSize().pageBackground().testTag("browser_check_loading"),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                ) {
                    androidx.compose.material3.CircularProgressIndicator(color = SpotifyGreen, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.height(12.dp))
                    Text(stringResource(R.string.opening, p.host), color = TextSecondary, fontSize = 13.sp)
                    Text(stringResource(R.string.ads_and_pop_ups_are_blocked), color = TextSecondary.copy(alpha = 0.7f), fontSize = 11.sp)
                }
                if (blocked > 0) AdShieldBar(
                    count = blocked, canOpen = lastBlocked != null,
                    onOpen = { lastBlocked?.let { u -> openInPage?.invoke(u) }; lastBlocked = null },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    }
}

/**
 * Makes the check page's own window draw behind the status / navigation bars with the app's colours.
 * A dialog window otherwise keeps the platform defaults (DayNight → a white status bar with light
 * icons over the dark header) — that was the white top bar on captcha pages.
 */
@Composable
internal fun FullScreenDialogBars() {
    val view = androidx.compose.ui.platform.LocalView.current
    val window = (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window ?: return
    val bg = MaterialTheme.colorScheme.background
    val dark = (dev.asfakul.yumeiro.ui.theme.LocalAppPalette.current ?: dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current).isDark
    androidx.compose.runtime.SideEffect {
        @Suppress("DEPRECATION")
        window.apply {
            setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
            setDimAmount(0f)
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(bg.toArgb()))
            statusBarColor = android.graphics.Color.TRANSPARENT
            navigationBarColor = android.graphics.Color.TRANSPARENT
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                isStatusBarContrastEnforced = false
                isNavigationBarContrastEnforced = false
            }
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                attributes = attributes.apply {
                    layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
        }
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
}

/** How long a pop-up probe may wait for its first navigation before it is destroyed. */
private const val POPUP_PROBE_TIMEOUT_MS = 5_000L

/** Slim bar: "Blocked 3 ads & pop-ups" with an "Open anyway" for the last page the shield held back. */
@Composable
internal fun AdShieldBar(count: Int, canOpen: Boolean, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().padding(12.dp)
            .background(dev.asfakul.yumeiro.ui.theme.DarkSurfaceContainerHigh.copy(alpha = 0.96f), dev.asfakul.yumeiro.ui.theme.yuRound(14))
            .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp).testTag("ad_shield_bar"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Default.VerifiedUser, null, tint = SpotifyGreen, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(dev.asfakul.yumeiro.online.web.AdShieldText.blocked(count), color = dev.asfakul.yumeiro.ui.theme.TextPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f))
        if (canOpen) androidx.compose.material3.TextButton(onClick = onOpen, modifier = Modifier.testTag("ad_shield_open")) {
            Text(stringResource(R.string.open_anyway), color = SpotifyGreen, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        } else Spacer(Modifier.height(40.dp))
    }
}

/** Steps for signing in to a site, and for making an account when the user has none. Pure text → [SignupSteps]. */
object SignupSteps {
    fun steps(host: String): List<String> = listOf(
        tr(R.string.look_for_sign_up_register_or, "Look for Sign up, Register or Create account on %1\$s (often in the top menu or ☰).", host),
        tr(R.string.use_a_spare_email_you_can, "Use a spare email you can open, and a password you don't use anywhere else."),
        tr(R.string.open_the_confirmation_email_if_the, "Open the confirmation email if the site sends one — the link opens here or in your mail app."),
        tr(R.string.sign_in_on_this_page_then, "Sign in on this page, then tap Done. If a captcha shows, solve it first."),
        tr(R.string.never_pay_or_enter_card_details, "Never pay or enter card details for a free site — close it and pick another source instead."),
    )
}

@Composable
private fun SignupGuide(host: String) {
    var open by remember(host) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().background(SpotifyGreen.copy(alpha = 0.08f)).padding(horizontal = 16.dp, vertical = 8.dp).testTag("signup_guide")) {
        androidx.compose.material3.TextButton(onClick = { open = !open }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
            Text(if (open) tr(R.string.hide_the_guide, "Hide the guide") else tr(R.string.no_account_quick_sign_up_guide, "No account? Quick sign-up guide"), color = SpotifyGreen, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        if (open) SignupSteps.steps(host).forEachIndexed { i, step ->
            Text("${i + 1}. $step", color = TextSecondary, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(bottom = 4.dp))
        }
    }
}
