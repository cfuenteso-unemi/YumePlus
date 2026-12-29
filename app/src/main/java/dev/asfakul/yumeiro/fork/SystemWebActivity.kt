/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.fork

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

/**
 * forkbycarl WEB-SYSTEM: a plain page on the phone's Android System WebView, like Mihon / Chimahon's WebView screen
 * (close · title and address · back · forward · menu). No ad filter, no request blocking and no forced pop-up rules,
 * which kept Cloudflare's check white and stuck in the old window. The cookies the site sets here (cf_clearance,
 * logins) go to that source's requests when the page closes ([dev.asfakul.yumeiro.online.web.BrowserCheck.openSite]).
 */
class SystemWebActivity : ComponentActivity() {
    private var web: WebView? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val start = intent?.getStringExtra(EXTRA_URL).orEmpty()
        if (!WebOpen.inApp(start)) { finish(); return }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                var title by remember { mutableStateOf("") }
                var address by remember { mutableStateOf(start) }
                var progress by remember { mutableIntStateOf(0) }
                var pageError by remember { mutableStateOf<String?>(null) }
                var browserInstance by remember { mutableIntStateOf(0) }
                var canBack by remember { mutableStateOf(false) }
                var canForward by remember { mutableStateOf(false) }
                var menu by remember { mutableStateOf(false) }
                BackHandler { if (web?.canGoBack() == true) web?.goBack() else finish() }
                Column(Modifier.fillMaxSize().background(Color(0xFF1E1B1A))) {
                    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { finish() }) { Icon(Icons.Default.Close, "Cerrar", tint = Color.White) }
                        Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                            Text(title.ifBlank { address }, color = Color.White, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(address, color = Color(0xFFBDBDBD), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { web?.goBack() }, enabled = canBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás", tint = if (canBack) Color.White else Color.Gray) }
                        IconButton(onClick = { web?.goForward() }, enabled = canForward) { Icon(Icons.AutoMirrored.Filled.ArrowForward, "Adelante", tint = if (canForward) Color.White else Color.Gray) }
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Más", tint = Color.White) }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(text = { Text("Recargar") }, onClick = { menu = false; web?.reload() })
                                DropdownMenuItem(text = { Text("Compartir") }, onClick = {
                                    menu = false
                                    runCatching { startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, address), null)) }
                                })
                                DropdownMenuItem(text = { Text("Abrir en el navegador") }, onClick = {
                                    menu = false
                                    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                                })
                                DropdownMenuItem(text = { Text("Borrar cookies de este sitio") }, onClick = {
                                    menu = false; clearCookies(address); web?.reload()
                                })
                            }
                        }
                    }
                    if (progress in 1..99) LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth().height(2.dp))
                    pageError?.let { error ->
                        androidx.compose.material3.TextButton(onClick = {
                            pageError = null
                            if (web == null) browserInstance++ else web?.reload()
                        }) { Text(error + " · Reintentar") }
                    }
                    androidx.compose.runtime.key(browserInstance) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize().navigationBarsPadding(),
                        factory = { ctx ->
                            val page = WebView(ctx)
                            page.settings.allowFileAccess = false
                            page.settings.allowContentAccess = false
                            dev.asfakul.yumeiro.online.web.SafeWebView.harden(page)
                            with(page.settings) {
                                // Sites and Cloudflare's check need JavaScript and storage (as in Mihon's WebView screen). No JS bridge.
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                databaseEnabled = true
                                useWideViewPort = true
                                loadWithOverviewMode = true
                                setSupportZoom(true)
                                builtInZoomControls = true
                                displayZoomControls = false
                                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                // The same agent the source's requests send, so the clearance made here fits them.
                                runCatching { dev.asfakul.yumeiro.online.web.BrowserCheck.userAgent() }.getOrNull()?.takeIf { it.isNotBlank() }?.let { userAgentString = it }
                            }
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(page, true)
                            page.webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) { progress = newProgress }
                                override fun onReceivedTitle(view: WebView?, t: String?) { title = t.orEmpty() }
                            }
                            page.webViewClient = object : dev.asfakul.yumeiro.online.web.SafeWebViewClient(
                                onPageError = { pageError = it; progress = 100 },
                                onGone = { web = null; pageError = "El navegador se cerró"; progress = 100 },
                            ) {
                                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                    val u = request?.url?.toString().orEmpty()
                                    // Web pages open here; app links (intent:, market:) are not followed.
                                    return !WebOpen.inApp(u)
                                }
                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    pageError = null
                                    url?.let { address = it }
                                    canBack = view?.canGoBack() == true; canForward = view?.canGoForward() == true
                                }
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    url?.let { address = it }
                                    canBack = view?.canGoBack() == true; canForward = view?.canGoForward() == true
                                    runCatching { CookieManager.getInstance().flush() }
                                }
                            }
                            web = page
                            val destination = address.takeIf(WebOpen::inApp) ?: start
                            if (browserInstance != 0 || savedInstanceState == null || page.restoreState(savedInstanceState) == null) {
                                page.loadUrl(destination)
                            }
                            page
                        },
                    )
                    }
                }
            }
        }
    }

    private fun clearCookies(url: String) {
        val host = runCatching { Uri.parse(url).host }.getOrNull() ?: return
        val cm = CookieManager.getInstance()
        cm.getCookie(url)?.split(';')?.map { it.substringBefore('=').trim() }?.filter { it.isNotEmpty() }?.forEach { name ->
            for (d in listOf(host, ".$host", host.substringAfter('.'), "." + host.substringAfter('.')))
                cm.setCookie("https://$host", "$name=; Max-Age=0; Domain=$d; Path=/")
        }
        runCatching { cm.flush() }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web?.saveState(outState)
    }

    override fun onDestroy() {
        runCatching { CookieManager.getInstance().flush() }
        if (isFinishing) {
            onClosed?.invoke(); onClosed = null
            // New cookies (a Cloudflare pass, a login): covers that failed are asked again.
            dev.asfakul.yumeiro.ui.image.CoverRetry.bump()
        }
        web?.let { w -> runCatching { w.stopLoading(); w.destroy() } }
        web = null
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_URL = "url"
        /** Told when the page closes (the opener then reads the site's cookies). One page at a time. */
        @Volatile private var onClosed: (() -> Unit)? = null

        /** Opens [url] on the system WebView. False when it couldn't open (the caller falls back). */
        fun open(context: Context, url: String, closed: (() -> Unit)? = null): Boolean {
            if (!WebOpen.inApp(url)) return false
            onClosed?.invoke()
            onClosed = closed
            return runCatching {
                context.startActivity(Intent(context, SystemWebActivity::class.java).putExtra(EXTRA_URL, url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.isSuccess.also { if (!it) onClosed = null }
        }
    }
}
