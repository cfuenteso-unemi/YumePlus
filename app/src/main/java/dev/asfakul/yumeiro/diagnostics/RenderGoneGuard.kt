/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.diagnostics

import android.graphics.Bitmap
import android.net.http.SslError
import android.os.Message
import android.view.KeyEvent
import android.webkit.ClientCertRequest
import android.webkit.HttpAuthHandler
import android.webkit.RenderProcessGoneDetail
import android.webkit.SafeBrowsingResponse
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient

/**
 * r62: wraps the WebViewClient of a WebView Yumeiro did not create (extension code) whose client does not handle
 * onRenderProcessGone. Without a handler, Android kills the whole app when that page's renderer dies (it is the
 * first thing the system kills under memory pressure). Every other call goes to the extension's own client
 * unchanged; only a gone renderer is answered here: the dead WebView is detached and destroyed, the app lives.
 * Also used for Yumeiro's own small detached WebViews (pop-up sink, Reddit feed) whose clients had no handler:
 * all WebViews share one renderer, so one unhandled WebView is enough for Chromium to kill the app.
 */
@Suppress("TooManyFunctions", "DEPRECATION", "OVERRIDE_DEPRECATION")
class RenderGoneGuard(val inner: WebViewClient, private val label: String = "extension WebView") : WebViewClient() {
    @androidx.annotation.RequiresApi(26)
    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail?): Boolean {
        val own = runCatching { inner.onRenderProcessGone(view, detail) }.getOrDefault(false)
        DiagLog.log(DiagLog.Cat.ERROR, label, "page renderer gone (crashed=${detail?.didCrash()}) · the app kept running")
        if (!own) dev.asfakul.yumeiro.online.web.SafeWebView.dispose(view)
        return true
    }

    override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean = inner.shouldOverrideUrlLoading(view, url)
    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = inner.shouldOverrideUrlLoading(view, request)
    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) = inner.onPageStarted(view, url, favicon)
    override fun onPageFinished(view: WebView?, url: String?) = inner.onPageFinished(view, url)
    override fun onLoadResource(view: WebView?, url: String?) = inner.onLoadResource(view, url)
    override fun onPageCommitVisible(view: WebView?, url: String?) = inner.onPageCommitVisible(view, url)
    override fun shouldInterceptRequest(view: WebView?, url: String?): WebResourceResponse? = inner.shouldInterceptRequest(view, url)
    override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? = inner.shouldInterceptRequest(view, request)
    override fun onTooManyRedirects(view: WebView?, cancelMsg: Message?, continueMsg: Message?) = inner.onTooManyRedirects(view, cancelMsg, continueMsg)
    override fun onReceivedError(view: WebView?, errorCode: Int, description: String?, failingUrl: String?) = inner.onReceivedError(view, errorCode, description, failingUrl)
    override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) = inner.onReceivedError(view, request, error)
    override fun onReceivedHttpError(view: WebView?, request: WebResourceRequest?, errorResponse: WebResourceResponse?) = inner.onReceivedHttpError(view, request, errorResponse)
    override fun onFormResubmission(view: WebView?, dontResend: Message?, resend: Message?) = inner.onFormResubmission(view, dontResend, resend)
    override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) = inner.doUpdateVisitedHistory(view, url, isReload)
    override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: SslError?) = inner.onReceivedSslError(view, handler, error)
    override fun onReceivedClientCertRequest(view: WebView?, request: ClientCertRequest?) = inner.onReceivedClientCertRequest(view, request)
    override fun onReceivedHttpAuthRequest(view: WebView?, handler: HttpAuthHandler?, host: String?, realm: String?) = inner.onReceivedHttpAuthRequest(view, handler, host, realm)
    override fun shouldOverrideKeyEvent(view: WebView?, event: KeyEvent?): Boolean = inner.shouldOverrideKeyEvent(view, event)
    override fun onUnhandledKeyEvent(view: WebView?, event: KeyEvent?) = inner.onUnhandledKeyEvent(view, event)
    override fun onScaleChanged(view: WebView?, oldScale: Float, newScale: Float) = inner.onScaleChanged(view, oldScale, newScale)
    override fun onReceivedLoginRequest(view: WebView?, realm: String?, account: String?, args: String?) = inner.onReceivedLoginRequest(view, realm, account, args)
    @androidx.annotation.RequiresApi(27)
    override fun onSafeBrowsingHit(view: WebView?, request: WebResourceRequest?, threatType: Int, callback: SafeBrowsingResponse?) =
        inner.onSafeBrowsingHit(view, request, threatType, callback)

    companion object {
        /** True when [client]'s class (or a parent below WebViewClient) answers onRenderProcessGone itself. */
        @androidx.annotation.RequiresApi(26)
        fun handlesRenderGone(client: WebViewClient): Boolean = client is RenderGoneGuard || runCatching {
            client.javaClass.getMethod("onRenderProcessGone", WebView::class.java, RenderProcessGoneDetail::class.java).declaringClass != WebViewClient::class.java
        }.getOrDefault(true)
    }
}
