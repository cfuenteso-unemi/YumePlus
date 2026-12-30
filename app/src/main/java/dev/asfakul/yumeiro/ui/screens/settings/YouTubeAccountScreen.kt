/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.settings

import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.CircularProgressIndicator
import dev.asfakul.yumeiro.ui.components.GlassOutlinedButton as OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.layout.heightIn
import dev.asfakul.yumeiro.youtube.YtCookiePaste
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import dev.asfakul.yumeiro.online.web.SafeWebView
import dev.asfakul.yumeiro.online.web.SafeWebViewClient
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.components.SubPageHeader
import dev.asfakul.yumeiro.ui.components.TsukiDialog
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.OnAccent
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.youtube.YtAccount
import java.text.DateFormat
import java.util.Date
import dev.asfakul.yumeiro.ui.theme.yuRound

private val YouTubeRed = Color(0xFFFF4E45)

/** Settings → YouTube account: optional sign-in used only to get past YouTube's sign-in walls. */
@Composable
fun YouTubeAccountScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    remember(context) { YtAccount.init(context); 0 }
    val st by YtAccount.state.collectAsState()
    var signingIn by rememberSaveable { mutableStateOf(false) }
    var askSignOut by remember { mutableStateOf(false) }
    var pasting by rememberSaveable { mutableStateOf(false) }

    if (pasting) {
        PasteCookiePage(onDone = { ok ->
            pasting = false
            if (ok) AppMessages.success(context, tr(R.string.signed_in_to_youtube_with_your, "Signed in to YouTube with your cookie"))
        })
        return
    }

    if (signingIn) {
        GoogleSignInPage(
            onDone = { ok ->
                signingIn = false
                if (ok) AppMessages.success(context, tr(R.string.signed_in_to_youtube, "Signed in to YouTube"))
            },
        )
        return
    }

    Column(Modifier.fillMaxSize().testTag("youtube_account")) {
        SubPageHeader(title = tr(R.string.yt_set_title, "YouTube"), onBack = onBack, subtitle = tr(R.string.yt_set_subtitle, "Playback, downloads and optional sign-in")) {
            GuideHelpButton(SetupGuides.youtube)
        }
        Column(Modifier.verticalScroll(dev.asfakul.yumeiro.ui.components.ScrollMemory.scroll("yt_account")).padding(horizontal = 16.dp).padding(bottom = 48.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            // r34 items 26 + 27: YouTube's own playback and download settings, above the account.
            YouTubePlaybackSettings()
            Text(tr(R.string.youtube_account, "YouTube account"), color = dev.asfakul.yumeiro.ui.theme.TextTertiary, fontSize = 12.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp))
            GlassGroup {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconTile(Icons.Default.AccountCircle, YouTubeRed, size = 46)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(if (st.signedIn) "Signed in" else tr(R.string.not_signed_in, "Not signed in"), color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                            Text(
                                if (st.signedIn) tr(R.string.since, "Since ") + DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(st.since.takeIf { it > 0 } ?: System.currentTimeMillis()))
                                else tr(R.string.youtube_plays_anonymously_like_newpipe, "YouTube plays anonymously, like NewPipe"),
                                color = TextTertiary, fontSize = 12.sp,
                            )
                        }
                        StatusChip(if (st.signedIn) "On" else tr(R.string.off, "Off"), if (st.signedIn) true else null)
                    }
                    Spacer(Modifier.height(12.dp))
                    if (st.signedIn) {
                        OutlinedButton(onClick = { askSignOut = true }, modifier = Modifier.fillMaxWidth().testTag("yt_sign_out")) {
                            Icon(Icons.AutoMirrored.Filled.Logout, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.sign_out))
                        }
                        TextButton(onClick = { pasting = true }, modifier = Modifier.fillMaxWidth().testTag("yt_paste_cookie")) {
                            Text(stringResource(R.string.replace_with_a_pasted_cookie), color = TextSecondary)
                        }
                    } else {
                        Button(
                            onClick = { signingIn = true },
                            colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = OnAccent),
                            modifier = Modifier.fillMaxWidth().testTag("yt_sign_in"),
                        ) { Icon(Icons.AutoMirrored.Filled.Login, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.sign_in_with_google), fontWeight = FontWeight.SemiBold) }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = { pasting = true }, modifier = Modifier.fillMaxWidth().testTag("yt_paste_cookie")) {
                            Icon(Icons.Default.ContentPaste, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.paste_cookie_advanced))
                        }
                        Text(
                            stringResource(R.string.use_this_if_google_says_the),
                            color = TextTertiary, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            }

            GroupLabel(tr(R.string.use_my_account, "Use my account"))
            GlassGroup {
                YtAccount.Mode.entries.forEach { m ->
                    Row(
                        Modifier.fillMaxWidth().clip(yuRound(14)).clickable { YtAccount.setMode(context, m) }
                            .padding(horizontal = 8.dp, vertical = 6.dp).testTag("yt_mode_${m.name.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = st.mode == m, onClick = { YtAccount.setMode(context, m) }, colors = RadioButtonDefaults.colors(selectedColor = SpotifyGreen))
                        Column(Modifier.weight(1f)) {
                            Text(m.label, color = TextPrimary, fontSize = 15.sp)
                            Text(m.detail, color = TextTertiary, fontSize = 12.sp)
                        }
                    }
                }
            }

        }
    }

    if (askSignOut) TsukiDialog(
        tone = dev.asfakul.yumeiro.ui.components.DialogTone.DANGER,
        onDismissRequest = { askSignOut = false },
        icon = { Icon(Icons.AutoMirrored.Filled.Logout, null) },
        title = { Text(stringResource(R.string.sign_out_of_youtube)) },
        text = { Text(stringResource(R.string.the_saved_sign_in_is_deleted)) },
        confirmButton = {
            TextButton(onClick = { askSignOut = false; YtAccount.signOut(context); AppMessages.success(context, "Signed out of YouTube") }, modifier = Modifier.testTag("yt_sign_out_confirm")) {
                Text(stringResource(R.string.sign_out), color = dev.asfakul.yumeiro.ui.theme.DangerTone)
            }
        },
        dismissButton = { TextButton(onClick = { askSignOut = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

/**
 * Google's sign-in page in a hardened WebView. Once youtube.com loads with a signed-in session,
 * its cookies are captured and sealed. App-store and other non-web links (the "Get the YouTube
 * app" prompt) are sent back to youtube.com instead of failing with ERR_UNKNOWN_URL_SCHEME.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun GoogleSignInPage(onDone: (Boolean) -> Unit) {
    val context = LocalContext.current
    var progress by remember { mutableIntStateOf(0) }
    var gone by remember { mutableStateOf(false) }
    var webFailure by remember { mutableStateOf<String?>(null) }
    var finished by remember { mutableStateOf(false) }
    var web by remember { mutableStateOf<WebView?>(null) }
    fun tryCapture(url: String?) {
        if (finished) return
        val host = url?.let { runCatching { Uri.parse(it).host }.getOrNull() }.orEmpty()
        if (!host.endsWith("youtube.com")) return
        CookieManager.getInstance().flush()
        val cookie = YtAccount.captureFromWebView() ?: return
        if (YtAccount.save(context, cookie)) { finished = true; onDone(true) }
    }
    BackHandler { if (web?.canGoBack() == true) web?.goBack() else onDone(false) }

    Column(Modifier.fillMaxSize().testTag("yt_login_page")) {
        SubPageHeader(title = tr(R.string.sign_in_with_google, "Sign in with Google"), onBack = { onDone(false) }, subtitle = tr(R.string.googles_own_page_yumeiro_never_sees, "Google's own page · YumePlus never sees your password"), handleBack = false)
        if (progress in 1..99) LinearProgressIndicator(progress = { progress / 100f }, color = SpotifyGreen, trackColor = GlassFill, modifier = Modifier.fillMaxWidth())
        webFailure?.let { androidx.compose.material3.Text(it) }
        if (gone) {
            Text(stringResource(R.string.the_sign_in_page_stopped_responding), color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(24.dp))
            return@Column
        }
        Surface(Modifier.fillMaxSize().padding(8.dp).border(1.dp, goldHairline(), yuRound(18)), shape = yuRound(18), color = Color.White) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    // Local + with(page), never WebView(..).apply {}: CodeQL counts apply's result as a new WebView and misses these settings.
                    val page = WebView(ctx)
                    page.settings.allowFileAccess = false
                    page.settings.allowContentAccess = false
                    with(page) {
                        SafeWebView.harden(this)
                        // Google's sign-in page needs JavaScript; local files and content:// stay blocked.
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        // Google refuses sign-in from user agents marked as an embedded WebView ("; wv").
                        settings.userAgentString = runCatching { WebSettings.getDefaultUserAgent(ctx) }.getOrNull()?.replace("; wv", "")
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) { progress = newProgress }
                        }
                        webViewClient = object : SafeWebViewClient(onGone = { gone = true }, onPageError = { webFailure = it; progress = 100 }) {
                            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                                webFailure = null
                            }
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                val scheme = request.url.scheme?.lowercase()
                                if (scheme == "http" || scheme == "https") return false
                                if (request.isForMainFrame) view.loadUrl("https://www.youtube.com/")
                                return true
                            }
                            override fun onPageFinished(view: WebView?, url: String?) { tryCapture(url) }
                            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                                super.doUpdateVisitedHistory(view, url, isReload); tryCapture(url)
                            }
                        }
                        web = this
                        loadUrl(YtAccount.LOGIN_URL)
                    }
                    page
                },
                onRelease = { if (web === it) web = null; SafeWebView.dispose(it) },
            )
        }
    }
}

/**
 * "Paste cookie (advanced)": the user brings a signed-in youtube.com cookie from a real browser
 * (see [SetupGuides.youtubeCookie]). It's parsed ([YtCookiePaste]), checked with youtube.com
 * and sealed like the web sign-in. The text box is cleared once saved.
 */
@Composable
private fun PasteCookiePage(onDone: (Boolean) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var unverified by remember { mutableStateOf<String?>(null) }
    BackHandler(enabled = !busy) { onDone(false) }

    fun save(cookie: String) {
        if (YtAccount.save(context, cookie)) { text = ""; onDone(true) } else error = tr(R.string.couldnt_save_the_cookie_try_again, "Couldn't save the cookie. Try again")
    }

    fun check() {
        val parsed = YtCookiePaste.parse(text)
        if (parsed is YtCookiePaste.Result.Error) { error = parsed.message; return }
        val ok = parsed as YtCookiePaste.Result.Ok
        error = null; busy = true
        scope.launch {
            val live = withContext(Dispatchers.IO) { YtAccount.verify(context, ok.cookie) }
            busy = false
            when (live) {
                true -> save(ok.cookie)
                false -> error = tr(R.string.youtube_says_this_cookie_is_signed, "YouTube says this cookie is signed out. It may have expired or been cancelled by signing out. Copy a fresh one")
                null -> unverified = ok.cookie
            }
        }
    }

    Column(Modifier.fillMaxSize().testTag("yt_paste_page")) {
        SubPageHeader(title = tr(R.string.paste_cookie, "Paste cookie"), onBack = { if (!busy) onDone(false) }, subtitle = tr(R.string.advanced_for_when_google_blocks_the, "Advanced · for when Google blocks the sign-in page"), handleBack = false) {
            GuideHelpButton(SetupGuides.youtubeCookie)
        }
        Column(Modifier.verticalScroll(dev.asfakul.yumeiro.ui.components.ScrollMemory.scroll("yt_account_2")).padding(horizontal = 16.dp).padding(bottom = 48.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            GlassGroup {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.Top) {
                    IconTile(Icons.Default.Lock, YouTubeRed, size = 38)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        stringResource(R.string.a_youtube_cookie_works_like_a),
                        color = TextSecondary, fontSize = 13.sp, lineHeight = 18.sp,
                    )
                }
            }
            OutlinedTextField(
                value = text,
                onValueChange = { text = it; error = null },
                modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp, max = 260.dp).testTag("yt_cookie_input"),
                placeholder = { Text(stringResource(R.string.cookie_header_cookies_txt_json_or), color = TextTertiary, fontSize = 13.sp) },
                textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = TextPrimary),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii),
                isError = error != null,
                enabled = !busy,
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = SpotifyGreen, cursorColor = SpotifyGreen),
            )
            error?.let { Text(it, color = dev.asfakul.yumeiro.ui.theme.DangerTone, fontSize = 13.sp, modifier = Modifier.testTag("yt_cookie_error")) }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = {
                        val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                        val clip = runCatching { cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString() }.getOrNull()
                        if (clip.isNullOrBlank()) error = tr(R.string.the_clipboard_is_empty, "The clipboard is empty") else { text = clip; error = null }
                    },
                    enabled = !busy,
                    modifier = Modifier.weight(1f).testTag("yt_cookie_from_clipboard"),
                ) { Icon(Icons.Default.ContentPaste, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.paste)) }
                Button(
                    onClick = { check() },
                    enabled = !busy && text.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = OnAccent),
                    modifier = Modifier.weight(1.4f).testTag("yt_cookie_save"),
                ) {
                    if (busy) CircularProgressIndicator(Modifier.width(18.dp).height(18.dp), color = OnAccent, strokeWidth = 2.dp)
                    else Text(stringResource(R.string.check_and_save), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }

    unverified?.let { cookie ->
        TsukiDialog(
            tone = dev.asfakul.yumeiro.ui.components.DialogTone.WARNING,
            onDismissRequest = { unverified = null },
            icon = { Icon(Icons.Default.Lock, null) },
            title = { Text(stringResource(R.string.couldnt_check_with_youtube)) },
            text = { Text(stringResource(R.string.the_cookie_looks_signed_in_but)) },
            confirmButton = { TextButton(onClick = { unverified = null; save(cookie) }, modifier = Modifier.testTag("yt_cookie_save_anyway")) { Text(stringResource(R.string.save_anyway)) } },
            dismissButton = { TextButton(onClick = { unverified = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
