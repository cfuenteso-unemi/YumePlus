/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.settings

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.discord.DiscordPresence
import dev.asfakul.yumeiro.discord.TokenRules
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.web.SafeWebView
import dev.asfakul.yumeiro.online.web.SafeWebViewClient
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.components.SubPageHeader
import dev.asfakul.yumeiro.ui.components.TsukiDialog
import dev.asfakul.yumeiro.ui.screens.online.FullScreenDialogBars
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.pageBackground
import dev.asfakul.yumeiro.ui.theme.yuRound
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal val DiscordBlurple = Color(0xFF5865F2)

/** The exact notice the owner asked for (r76 brief); shown once per profile before the first sign-in. */
internal const val DISCORD_TOS_TEXT = "Discord Rich Presence uses your Discord account session. This may violate Discord's Terms of Service and your account could be restricted. Use at your own risk."

/**
 * r76 DRP: the Discord card on Settings → Tracking (same TrackerCard as Last.fm), its ToS notice, the sign-in page
 * and, once signed in, what is shared plus a Reconnect button. Nothing runs until the person turns it on.
 */
@Suppress("LongMethod", "CyclomaticComplexMethod")
@Composable
internal fun DiscordSection(onChanged: () -> Unit, card: @Composable (user: String?, onSignIn: () -> Unit, onSignOut: () -> Unit) -> Unit) {
    val context = LocalContext.current
    remember { DiscordPresence.init(context); true }
    val ui by DiscordPresence.ui.collectAsState()
    val on by DiscordPresence.enabled.collectAsState()
    val o by DiscordPresence.options.collectAsState()
    var warn by remember { mutableStateOf(false) }
    var page by remember { mutableStateOf(false) }
    val signedIn = DiscordPresence.signedIn()
    fun start() { if (DiscordPresence.warned(context)) page = true else warn = true }

    GroupLabel("Discord")
    card(if (signedIn) ui.user ?: tr(R.string.discord_signed_in, "Signed in") else null, ::start) { DiscordPresence.signOut(context); onChanged() }
    GlassGroup(Modifier.testTag("discord_presence_group")) {
        Box(Modifier.padding(horizontal = 12.dp)) {
            Column {
                SettingsToggleRow(
                    tr(R.string.discord_show_activity, "Show what I'm doing on Discord"), statusLine(ui.status),
                    on && signedIn, { v -> if (!v) DiscordPresence.setEnabled(context, false) else if (signedIn) DiscordPresence.setEnabled(context, true) else start() },
                    "discord_presence_toggle",
                )
                if (on && signedIn) {
                    SettingsToggleRow(tr(R.string.discord_share_watching, "Watching"), tr(R.string.discord_share_watching_sub, "Anime, movies, series, live TV, sports, YouTube and Telegram"), o.watching, { DiscordPresence.setOptions(context, o.copy(watching = it)) }, "discord_watching")
                    SettingsToggleRow(tr(R.string.discord_share_reading, "Reading"), tr(R.string.discord_share_reading_sub, "Manga and novels"), o.reading, { DiscordPresence.setOptions(context, o.copy(reading = it)) }, "discord_reading")
                    SettingsToggleRow(tr(R.string.discord_share_listening, "Listening"), tr(R.string.discord_share_listening_sub, "Music and audio stories"), o.listening, { DiscordPresence.setOptions(context, o.copy(listening = it)) }, "discord_listening")
                    SettingsToggleRow(tr(R.string.discord_share_browsing, "Browsing"), tr(R.string.discord_share_browsing_sub, "Websites and Reddit · the site's name only"), o.browsing, { DiscordPresence.setOptions(context, o.copy(browsing = it)) }, "discord_browsing")
                    SettingsToggleRow(tr(R.string.discord_share_progress, "Show progress"), tr(R.string.discord_share_progress_sub, "Elapsed and remaining time"), o.progress, { DiscordPresence.setOptions(context, o.copy(progress = it)) }, "discord_progress")
                    SettingsToggleRow(tr(R.string.discord_share_numbers, "Show episode or chapter"), tr(R.string.discord_share_numbers_sub, "Adds the episode or chapter under the title"), o.numbers, { DiscordPresence.setOptions(context, o.copy(numbers = it)) }, "discord_numbers")
                    if (ui.status == DiscordPresence.Status.RECONNECTING || ui.status == DiscordPresence.Status.PAUSED) {
                        TextButton(onClick = { DiscordPresence.reconnect() }, modifier = Modifier.testTag("discord_reconnect")) {
                            Text(tr(R.string.discord_reconnect, "Reconnect"), color = DiscordBlurple)
                        }
                    }
                }
            }
        }
    }
    Text(tr(R.string.discord_tos_risk, "ToS risk: this uses your own Discord session, which Discord's Terms don't allow. Artwork isn't shown. Paused while incognito."),
        color = TextTertiary, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp).testTag("discord_tos_note"))

    if (warn) {
        TsukiDialog(
            onDismissRequest = { warn = false },
            title = { Text(tr(R.string.discord_rich_presence, "Discord Rich Presence")) },
            text = { Text(DISCORD_TOS_TEXT, color = TextSecondary, fontSize = 14.sp, modifier = Modifier.testTag("discord_tos_text")) },
            confirmButton = {
                TextButton(onClick = { DiscordPresence.markWarned(context); warn = false; page = true }, modifier = Modifier.testTag("discord_tos_accept")) {
                    Text(tr(R.string.discord_tos_accept, "I understand — enable"), color = DiscordBlurple)
                }
            },
            dismissButton = { TextButton(onClick = { warn = false }, modifier = Modifier.testTag("discord_tos_cancel")) { Text(tr(R.string.cancel, "Cancel")) } },
        )
    }
    if (page) {
        Dialog(onDismissRequest = { page = false }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            FullScreenDialogBars()
            DiscordSignInPage { ok ->
                page = false
                if (ok) { AppMessages.success(context, tr(R.string.discord_connected, "Discord connected")); onChanged() }
            }
        }
    }
}

@Composable
private fun statusLine(s: DiscordPresence.Status): String = when (s) {
    DiscordPresence.Status.OFF -> tr(R.string.discord_status_off, "Off")
    DiscordPresence.Status.SIGNED_OUT -> tr(R.string.discord_status_signed_out, "Sign in to Discord first")
    DiscordPresence.Status.IDLE -> tr(R.string.discord_status_idle, "On · shows when something plays")
    DiscordPresence.Status.CONNECTING -> tr(R.string.discord_status_connecting, "Connecting…")
    DiscordPresence.Status.CONNECTED -> tr(R.string.discord_status_connected, "Connected")
    DiscordPresence.Status.RECONNECTING -> tr(R.string.discord_status_reconnecting, "Connection lost · trying again")
    DiscordPresence.Status.PAUSED -> tr(R.string.discord_status_paused, "Discord isn't answering · paused for a moment")
    DiscordPresence.Status.AUTH_FAILED -> tr(R.string.discord_status_auth_failed, "Discord signed you out · sign in again")
}

/**
 * Discord's own sign-in page in a hardened WebView (https discord.com / discordapp.com only). Once the app view opens,
 * the session is read in the main frame, checked, sealed in this profile's secrets store, and the page's own copy
 * (cookies and storage of Discord's origins) is wiped so no plain copy stays on disk.
 */
@SuppressLint("SetJavaScriptEnabled")
@Suppress("CyclomaticComplexMethod")
@Composable
private fun DiscordSignInPage(onDone: (Boolean) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var progress by remember { mutableIntStateOf(0) }
    var gone by remember { mutableStateOf(false) }
    var webFailure by remember { mutableStateOf<String?>(null) }
    var finished by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf(false) }
    var web by remember { mutableStateOf<WebView?>(null) }
    fun finish(token: String) {
        if (finished) return
        finished = true
        DiscordPresence.signIn(context, token)
        wipeDiscordWebData()
        onDone(true)
    }
    @Suppress("ReturnCount")
    fun tryRead(view: WebView?, url: String?) {
        if (finished || reading || view == null) return
        val u = url?.let { runCatching { Uri.parse(it) }.getOrNull() } ?: return
        if (!TokenRules.mayRead(u.scheme, u.host, u.path)) return
        reading = true
        scope.launch {
            // Discord stores the session a moment after the app view opens; ask a few times.
            repeat(READ_TRIES) {
                if (finished || web !== view) return@launch
                var got: String? = null
                var answered = false
                view.evaluateJavascript(TokenRules.READ_JS) { raw -> got = TokenRules.fromJs(raw); answered = true }
                repeat(READ_WAIT_STEPS) { if (!answered) delay(READ_STEP_MS) }
                got?.let { finish(it); return@launch }
                delay(READ_GAP_MS)
            }
            reading = false
        }
    }
    BackHandler { if (web?.canGoBack() == true) web?.goBack() else onDone(false) }

    Column(Modifier.fillMaxSize().pageBackground().statusBarsPadding().testTag("discord_login_page")) {
        SubPageHeader(title = tr(R.string.discord_sign_in, "Sign in to Discord"), onBack = { onDone(false) },
            subtitle = tr(R.string.discord_sign_in_sub, "Discord's own page · YumePlus never sees your password"), handleBack = false)
        if (progress in 1..99) LinearProgressIndicator(progress = { progress / 100f }, color = DiscordBlurple, trackColor = GlassFill, modifier = Modifier.fillMaxWidth())
        webFailure?.let { androidx.compose.material3.Text(it) }
        if (gone) {
            Text(tr(R.string.the_sign_in_page_stopped_responding, "The sign-in page stopped responding. Go back and try again."), color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(24.dp))
            return@Column
        }
        Surface(Modifier.fillMaxSize().padding(8.dp).border(1.dp, goldHairline(), yuRound(18)), shape = yuRound(18), color = Color(0xFF313338)) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    // Local + with(page), never WebView(..).apply {}: CodeQL counts apply's result as a new WebView and misses these settings.
                    val page = WebView(ctx)
                    page.settings.allowFileAccess = false
                    page.settings.allowContentAccess = false
                    with(page) {
                        SafeWebView.harden(this)
                        // Discord's page needs JavaScript and storage; files and content:// stay blocked.
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.userAgentString = runCatching { WebSettings.getDefaultUserAgent(ctx) }.getOrNull()?.replace("; wv", "")
                        CookieManager.getInstance().setAcceptCookie(true)
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) { progress = newProgress }
                        }
                        webViewClient = object : SafeWebViewClient(onGone = { gone = true }, onPageError = { webFailure = it; progress = 100 }) {
                            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                                webFailure = null
                            }
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                val scheme = request.url.scheme?.lowercase()
                                if (scheme == "https") return false
                                if (request.isForMainFrame) view.loadUrl(TokenRules.LOGIN_URL)
                                return true
                            }
                            override fun onPageFinished(view: WebView?, url: String?) { tryRead(view, url) }
                            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                                super.doUpdateVisitedHistory(view, url, isReload); tryRead(view, url)
                            }
                        }
                        web = this
                        loadUrl(TokenRules.LOGIN_URL)
                    }
                    page
                },
                onRelease = {
                    if (web === it) web = null
                    SafeWebView.dispose(it)
                },
            )
        }
    }
}

/** Drops the sign-in page's own cookies and storage for Discord's origins (the sealed copy is the only one kept). */
private fun wipeDiscordWebData() {
    runCatching {
        val storage = WebStorage.getInstance()
        TokenRules.ORIGINS.forEach { storage.deleteOrigin(it) }
        val cm = CookieManager.getInstance()
        TokenRules.ORIGINS.forEach { origin ->
            cm.getCookie(origin)?.split(';')?.map { it.substringBefore('=').trim() }?.filter { it.isNotEmpty() }?.forEach { name ->
                val host = Uri.parse(origin).host.orEmpty().removePrefix("www.")
                cm.setCookie(origin, "$name=; Max-Age=0; Path=/")
                cm.setCookie(origin, "$name=; Max-Age=0; Path=/; Domain=.$host")
            }
        }
        cm.flush()
    }
}

private const val READ_TRIES = 8
private const val READ_WAIT_STEPS = 10
private const val READ_STEP_MS = 100L
private const val READ_GAP_MS = 1_000L
