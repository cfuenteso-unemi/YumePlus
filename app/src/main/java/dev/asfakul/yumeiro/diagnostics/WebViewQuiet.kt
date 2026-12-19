/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.diagnostics

import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.webkit.WebView
import java.util.Collections
import java.util.WeakHashMap

/**
 * r62 (P0 "the app closes by itself during playback"): no WebView draws while the full-screen player covers the app.
 *
 * The Samsung A35 native crash (2.7.1, 11:22) had WebView's in-process compositor thread (VizWebView) and the main
 * thread inside `ExternalBeginFrameSourceAndroid.doFrame` while ExoPlayer played, at PSS 1012 MB after five
 * RUNNING_CRITICAL trims: a WebView was attached and drawing behind the player. Pages behind the player stay composed
 * (Back is instant), and a WebView in them that is VISIBLE keeps asking for frames, GPU buffers and compositor work.
 *
 * While [dev.asfakul.yumeiro.online.PlayingNow.covered] is true this walks every window root of the process (the
 * activity and every dialog / pop-up, also an extension's) and sets each attached, shown WebView to INVISIBLE (it then
 * gets no begin frames and frees its tiles); when the player goes away each one gets back the visibility it had,
 * unless its owner changed it meanwhile. A visible extension dialog drawn ABOVE the player is the user's (a captcha,
 * a settings page) and is left alone; one that is concealed (alpha 0) is quieted too.
 *
 * Renderer-gone safety: a WebView whose renderer dies (Android kills renderers first under memory pressure) takes the
 * whole app down unless its client handles onRenderProcessGone. Yumeiro's own clients do (SafeWebViewClient); an
 * attached WebView with a client that does not (extension code) gets [RenderGoneGuard] wrapped around its client.
 *
 * Cost: one main-thread tick every [TICK_MS] only while a screen is started (DiagLife), and a view-tree walk only
 * while the player covers the app or the set of windows changed; nothing runs in the background.
 */
object WebViewQuiet {
    private const val TAG = "YuWebQuiet"
    const val TICK_MS = 2_000L
    private const val GUARD_EVERY = 5
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private val quieted: MutableMap<WebView, Int> = Collections.synchronizedMap(WeakHashMap())
    private val handles = Collections.synchronizedMap(WeakHashMap<Class<*>, Boolean>())
    private val guarded: MutableSet<WebView> = Collections.newSetFromMap(Collections.synchronizedMap(WeakHashMap()))
    @Volatile private var running = false
    private var wasCovered = false
    private var lastRoots = -1
    private var ticks = 0

    /** For the device test and the memory trail: the last walk's numbers. */
    data class Stats(val roots: Int, val attached: Int, val drawing: Int, val quieted: Int, val guarded: Int, val at: Long)
    @Volatile var last = Stats(0, 0, 0, 0, 0, 0L); private set

    /** Test hook: what "the player covers the app" reads (PlayingNow.covered in the app). */
    @Volatile var coveredNow: () -> Boolean = { dev.asfakul.yumeiro.online.PlayingNow.covered }

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            runCatching { step() }.onFailure { Log.w(TAG, "walk failed: $it") }
            main.postDelayed(this, TICK_MS)
        }
    }

    /** DiagLife: the first screen started. Main thread. */
    fun start() {
        if (running) return
        running = true
        main.post(tick)
    }

    /** DiagLife: the last screen stopped. Main thread. */
    fun stop() {
        running = false
        main.removeCallbacks(tick)
    }

    /** One pass now (main thread). Also called by the device test. */
    fun step(): Stats {
        val covered = coveredNow()
        val roots = WindowRoots.all()
        // Every [GUARD_EVERY] ticks too: a WebView added to a window that was already there (or given a new client)
        // gets its renderer-gone guard within ~10 s.
        val walk = covered || covered != wasCovered || roots.size != lastRoots || ++ticks % GUARD_EVERY == 0
        lastRoots = roots.size
        if (!walk) return last
        if (!covered && wasCovered) restoreAll()
        wasCovered = covered
        var attached = 0
        var drawing = 0
        for (root in roots) {
            val quietHere = covered && (root === WindowRoots.activityRoot(roots) || WindowRoots.concealed(root))
            WindowRoots.forEachWebView(root) { w ->
                if (!w.isAttachedToWindow) return@forEachWebView
                attached++
                guard(w)
                if (quietHere && w.visibility == View.VISIBLE) quiet(w)
                if (w.isShown) drawing++
            }
        }
        last = Stats(roots.size, attached, drawing, quieted.size, guarded.size, SystemClock.uptimeMillis())
        return last
    }

    private fun quiet(w: WebView) {
        if (quieted.containsKey(w)) return
        quieted[w] = w.visibility
        w.visibility = View.INVISIBLE
        Log.i(TAG, "WebView ${w.javaClass.name} hidden while the player covers the app")
    }

    private fun restoreAll() {
        val list = synchronized(quieted) { quieted.toList().also { quieted.clear() } }
        // Only a view still as we left it gets its visibility back; its owner may have hidden or removed it meanwhile.
        list.forEach { (w, vis) -> if (w.visibility == View.INVISIBLE) runCatching { w.visibility = vis } }
        if (list.isNotEmpty()) Log.i(TAG, "${list.size} WebView(s) shown again after the player")
    }

    private fun guard(w: WebView) {
        if (Build.VERSION.SDK_INT < 26) return
        runCatching {
            // Checked on every walk: the owner may set a new client after the guard went on.
            val client = w.webViewClient
            if (client is RenderGoneGuard || handles.getOrPut(client.javaClass) { RenderGoneGuard.handlesRenderGone(client) }) return
            w.webViewClient = RenderGoneGuard(client)
            guarded.add(w)
            Log.i(TAG, "renderer-gone guard added to ${w.javaClass.name} (client ${client.javaClass.name})")
        }
    }

    /** For the memory trail: one short line. */
    fun summary(): String = last.let { "webviews attached=${it.attached} drawing=${it.drawing} quieted=${it.quieted} guarded=${it.guarded}" }
}
