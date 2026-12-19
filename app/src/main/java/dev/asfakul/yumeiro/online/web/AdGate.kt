/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.web

import android.os.Handler
import android.os.Looper
import android.os.Message
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient

/**
 * r37 item 29: players locked behind "watch an ad to unlock" (hamyra.xyz's Unlock → "Watch ad now": the ad opens in a
 * new tab and the channel unlocks when the visitor comes back). Yumeiro blocks that ad window, so `window.open`
 * returned null and the player never unlocked; the video detector had nothing to find.
 *
 * Now a blocked window the person's own tap opened gets a sink: an invisible, script-less window that loads nothing
 * (every navigation and request refused) and closes itself. The page sees its window open and close and gets the
 * "visitor is back" events, so it unlocks; no ad ever loads or shows.
 */
object AdGate {
    /** How long the sink stays "open" before the page is told the visitor came back (also in [SINK_FN]). */
    const val SINK_MS = 1_200L

    /** A blocked window gets a sink only when the person tapped (an automatic pop-up stays plainly blocked). */
    fun sinks(blocked: Boolean, gesture: Boolean): Boolean = blocked && gesture

    /** The page is told the visitor left for the ad tab and came back (focus, visibility, pageshow). */
    const val RETURN_FN = """var yuBack=function(){try{
var d=document,w=window;
var set=function(h){try{Object.defineProperty(d,'hidden',{configurable:true,get:function(){return h}});Object.defineProperty(d,'visibilityState',{configurable:true,get:function(){return h?'hidden':'visible'}});}catch(e){}};
set(true);try{w.dispatchEvent(new Event('blur'));d.dispatchEvent(new Event('visibilitychange'));}catch(e){}
setTimeout(function(){set(false);try{d.dispatchEvent(new Event('visibilitychange'));w.dispatchEvent(new Event('focus'));w.dispatchEvent(new PageTransitionEvent('pageshow',{persisted:true}));}catch(e){}
setTimeout(function(){try{delete d.hidden;delete d.visibilityState;}catch(e){}},50);},300);
}catch(e){}};"""

    /**
     * Page-script helper for the shields' `window.open`: right after a real tap the page gets a stand-in window (it
     * looks open, loads nothing) instead of null, and [RETURN_FN] tells it the visitor came back [SINK_MS] later.
     */
    const val SINK_FN = RETURN_FN + """var yuSink=function(u){var w={closed:false,opener:window,name:'',document:null,
location:{href:String(u||'about:blank'),replace:function(){},assign:function(){}},
close:function(){w.closed=true;},focus:function(){},blur:function(){},postMessage:function(){},addEventListener:function(){},removeEventListener:function(){}};
setTimeout(yuBack,1200);return w;};"""

    /** [RETURN_FN] run once, for the native sink window. */
    const val RETURN_JS = "(function(){" + RETURN_FN + "yuBack();})()"

    /** How recent a tap must be for `window.open` to get a stand-in (ms). */
    const val TAP_WINDOW_MS = 1_500L

    /**
     * Hands [resultMsg]'s window to a sink owned by [page]. Returns false when there is no message to answer (the
     * caller then just blocks). Main thread only.
     */
    fun sink(page: WebView, resultMsg: Message?): Boolean {
        val msg = resultMsg ?: return false
        val transport = msg.obj as? WebView.WebViewTransport ?: return false
        val sink = runCatching { WebView(page.context) }.getOrNull() ?: return false
        sink.settings.javaScriptEnabled = false
        sink.settings.allowFileAccess = false
        sink.settings.allowContentAccess = false
        // r62: every WebView shares one renderer; an unhandled renderer death in this sink killed the whole app.
        sink.webViewClient = dev.asfakul.yumeiro.diagnostics.RenderGoneGuard(
            object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true
                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse = AdFilter.blocked()
            },
            "pop-up sink",
        )
        transport.webView = sink
        msg.sendToTarget()
        val main = Handler(Looper.getMainLooper())
        main.postDelayed({
            runCatching { sink.stopLoading(); sink.destroy() }
            runCatching { page.evaluateJavascript(RETURN_JS, null) }
        }, SINK_MS)
        return true
    }
}
