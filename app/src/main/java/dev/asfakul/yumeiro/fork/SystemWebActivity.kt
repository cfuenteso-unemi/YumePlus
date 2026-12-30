/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.fork

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnPreDraw
import dev.asfakul.yumeiro.online.web.BrowserCheck
import dev.asfakul.yumeiro.online.web.SafeWebView
import dev.asfakul.yumeiro.online.web.SafeWebViewClient

/** Browser used by BrowserCheck. Uses the same WebView cookies and user agent as the source. */
class SystemWebActivity : ComponentActivity() {
    private var web: WebView? = null
    private var pageFailed = false
    private val loadHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var loadDeadline: Runnable? = null
    private lateinit var content: FrameLayout
    private lateinit var pageTitle: TextView
    private lateinit var urlLabel: TextView
    private lateinit var back: TextView
    private lateinit var forward: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var address: String

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val start = intent?.getStringExtra(EXTRA_URL).orEmpty()
        if (!WebOpen.inApp(start)) {
            finish()
            return
        }
        pageFailed = savedInstanceState?.getBoolean(STATE_PAGE_FAILED) ?: false
        address = savedInstanceState?.getString(STATE_ADDRESS)?.takeIf(WebOpen::inApp) ?: start
        val backgroundColor = Color.rgb(30, 27, 26)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(backgroundColor)
        }
        val toolbar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(56)
        }
        toolbar.addView(action("×", "Cerrar") { finish() })
        val labels = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        pageTitle = label("Navegador", 17f, Color.WHITE)
        urlLabel = label(address, 12f, Color.LTGRAY)
        labels.addView(pageTitle)
        labels.addView(urlLabel)
        toolbar.addView(labels, LinearLayout.LayoutParams(0, -2, 1f))
        back = action("‹", "Atrás") { web?.goBack() }
        forward = action("›", "Adelante") { web?.goForward() }
        toolbar.addView(back)
        toolbar.addView(forward)
        toolbar.addView(action("⋮", "Más opciones", ::showMenu))
        root.addView(toolbar, LinearLayout.LayoutParams(-1, -2))

        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progressTintList = ColorStateList.valueOf(Color.rgb(86, 201, 139))
            visibility = View.INVISIBLE
        }
        root.addView(progressBar, LinearLayout.LayoutParams(-1, dp(2)))
        content = FrameLayout(this).apply { setBackgroundColor(backgroundColor) }
        root.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))

        WindowCompat.setDecorFitsSystemWindows(window, false)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom)
            insets
        }
        updateHistory()
        setContentView(root)
        if (window.peekDecorView() != null) {
            runCatching {
                WindowCompat.getInsetsController(window, root).apply {
                    isAppearanceLightStatusBars = false
                    isAppearanceLightNavigationBars = false
                }
            }.onFailure { android.util.Log.w("SystemWebActivity", "Insets controller unavailable", it) }
        }
        ViewCompat.requestApplyInsets(root)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (web?.canGoBack() == true) web?.goBack() else finish()
            }
        })

        // Give the toolbar its first frame before creating Chromium on the main thread.
        root.doOnPreDraw {
            root.postOnAnimation {
                if (!isFinishing && !isDestroyed && web == null) {
                    openPage(savedInstanceState?.getBundle(STATE_WEB))
                }
            }
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

    private fun label(value: String, size: Float, color: Int) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }

    private fun action(symbol: String, description: String, run: (View) -> Unit) =
        label(symbol, 26f, Color.WHITE).apply {
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
            gravity = Gravity.CENTER
            contentDescription = description
            isFocusable = true
            val style = android.util.TypedValue()
            if (theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, style, true)) {
                setBackgroundResource(style.resourceId)
            }
            setOnClickListener { run(it) }
        }

    @SuppressLint("SetJavaScriptEnabled")
    private fun openPage(savedState: Bundle? = null) {
        try {
            val page = WebView(this)
            web = page
            SafeWebView.harden(page)
            page.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                useWideViewPort = true
                loadWithOverviewMode = true
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
                BrowserCheck.userAgent().takeIf { it.isNotBlank() }?.let { userAgentString = it }
            }
            CookieManager.getInstance().apply {
                setAcceptCookie(true)
                setAcceptThirdPartyCookies(page, true)
            }
            page.webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    if (view !== web || pageFailed) return
                    if (loadDeadline != null && newProgress > progressBar.progress) armLoadDeadline(page)
                    progressBar.progress = newProgress
                    progressBar.visibility = if (newProgress < 100) View.VISIBLE else View.INVISIBLE
                }

                override fun onReceivedTitle(view: WebView?, title: String?) {
                    if (view === web) pageTitle.text = title.orEmpty().ifBlank { "Navegador" }
                }
            }
            page.webViewClient = object : SafeWebViewClient(
                onGone = {
                    if (web === page) {
                        web = null
                        updateHistory()
                        showError("El navegador se cerró")
                    }
                },
                onPageError = { if (web === page) showError(it) },
            ) {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    return request?.isForMainFrame == true && !WebOpen.inApp(request.url.toString())
                }

                override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                    if (view !== web) return
                    updateAddress(url)
                    updateHistory()
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                    if (view !== web) return
                    pageFailed = false
                    progressBar.progress = 0
                    if (loadDeadline == null) armLoadDeadline(page)
                }

                override fun onPageCommitVisible(view: WebView?, url: String?) {
                    if (view === web) cancelLoadDeadline()
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    if (view !== web) return
                    cancelLoadDeadline()
                    updateAddress(url)
                    updateHistory()
                    flushCookies()
                }
            }
            content.removeAllViews()
            content.addView(page, FrameLayout.LayoutParams(-1, -1))
            armLoadDeadline(page)
            if (savedState == null || page.restoreState(savedState) == null) page.loadUrl(address)
        } catch (error: Exception) {
            android.util.Log.w("SystemWebActivity", "WebView initialization failed: ${error.javaClass.simpleName}")
            SafeWebView.dispose(web)
            web = null
            updateHistory()
            showError("No se pudo iniciar Android System WebView")
        }
    }

    private fun updateAddress(url: String?) {
        url?.takeIf(WebOpen::inApp)?.let {
            address = it
            urlLabel.text = it
        }
    }

    private fun updateHistory() {
        back.isEnabled = web?.canGoBack() == true
        forward.isEnabled = web?.canGoForward() == true
        back.alpha = if (back.isEnabled) 1f else 0.45f
        forward.alpha = if (forward.isEnabled) 1f else 0.45f
    }

    private fun armLoadDeadline(page: WebView) {
        cancelLoadDeadline()
        val deadline = Runnable {
            loadDeadline = null
            if (web !== page) return@Runnable
            page.stopLoading()
            showError("La página tardó demasiado en mostrar contenido")
        }
        loadDeadline = deadline
        loadHandler.postDelayed(deadline, LOAD_IDLE_TIMEOUT_MS)
    }

    private fun cancelLoadDeadline() {
        loadDeadline?.let { loadHandler.removeCallbacks(it) }
        loadDeadline = null
    }

    private fun showError(message: String) {
        cancelLoadDeadline()
        pageFailed = true
        progressBar.visibility = View.INVISIBLE
        content.findViewWithTag<View>("web_error")?.let(content::removeView)
        val retry = android.widget.Button(this).apply {
            tag = "web_error"
            text = "$message · Reintentar"
            setOnClickListener { reloadPage() }
        }
        content.addView(retry, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
    }

    private fun reloadPage() {
        content.findViewWithTag<View>("web_error")?.let(content::removeView)
        val page = web
        pageFailed = false
        if (page == null) {
            openPage()
        } else {
            progressBar.progress = 0
            armLoadDeadline(page)
            page.reload()
        }
    }

    private fun showMenu(anchor: View) {
        PopupMenu(this, anchor).apply {
            menu.add("Recargar").setOnMenuItemClickListener { reloadPage(); true }
            menu.add("Abrir en el navegador").setOnMenuItemClickListener {
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address))) }
                true
            }
            menu.add("Copiar URL").setOnMenuItemClickListener {
                getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("URL", address))
                true
            }
            menu.add("Borrar cookies de este sitio").setOnMenuItemClickListener {
                runCatching { clearCookies(address) }
                reloadPage()
                true
            }
            show()
        }
    }

    private fun flushCookies() {
        runCatching { CookieManager.getInstance().flush() }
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
        outState.putBoolean(STATE_PAGE_FAILED, pageFailed)
        if (::address.isInitialized) outState.putString(STATE_ADDRESS, address)
        web?.let { page -> outState.putBundle(STATE_WEB, Bundle().apply { page.saveState(this) }) }
    }

    override fun onDestroy() {
        cancelLoadDeadline()
        flushCookies()
        SafeWebView.dispose(web)
        web = null
        if (isFinishing && ::address.isInitialized) {
            val token = intent.getStringExtra(EXTRA_CALLBACK)
            onClosed?.takeIf { it.first == token }?.let { (_, callback) ->
                onClosed = null
                callback(pageFailed)
            }
            dev.asfakul.yumeiro.ui.image.CoverRetry.bump()
        }
        super.onDestroy()
    }

    companion object {
        private const val LOAD_IDLE_TIMEOUT_MS = 25_000L
        private const val EXTRA_URL = "url"
        private const val STATE_ADDRESS = "browser_address"
        private const val STATE_WEB = "browser_webview"
        private const val STATE_PAGE_FAILED = "browser_page_failed"
        private const val EXTRA_CALLBACK = "browser_callback"
        @Volatile private var onClosed: Pair<String, (Boolean?) -> Unit>? = null

        /** Opens [url] on the system WebView. False when it couldn't open (the caller falls back). */
        fun open(context: Context, url: String, closed: (() -> Unit)? = null): Boolean =
            openWithResult(context, url) { closed?.invoke() }

        /** Reports a page error at close, or null when another browser replaces this session. */
        internal fun openWithResult(context: Context, url: String, closed: (Boolean?) -> Unit): Boolean {
            if (!WebOpen.inApp(url)) return false
            val token = java.util.UUID.randomUUID().toString()
            onClosed?.second?.invoke(null)
            onClosed = token to closed
            return runCatching {
                context.startActivity(Intent(context, SystemWebActivity::class.java)
                    .putExtra(EXTRA_URL, url).putExtra(EXTRA_CALLBACK, token).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.isSuccess.also { if (!it && onClosed?.first == token) onClosed = null }
        }
    }
}
