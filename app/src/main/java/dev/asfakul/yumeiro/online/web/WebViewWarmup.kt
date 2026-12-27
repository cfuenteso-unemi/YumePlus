/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.web

import android.content.Context
import android.util.Log
import androidx.webkit.ProcessGlobalConfig
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import androidx.webkit.WebViewStartUpConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * r76 item 73 (root cause of the last app-owned stall, run 51872561669: 717 ms in BrowserCheck.headless at
 * `WebView(ctx)`): the first WebView of a process loads the WebView provider (its classes and native library) on
 * whichever thread asks, and BrowserCheck asked on the main thread. This loads it once on a background thread first
 * (androidx.webkit startUpWebView). UI-thread start-up tasks stay off, so the worker never waits for the main thread
 * (the dead lock BrowserCheck.userAgent avoids). Where the provider supports async start-up it also prepares itself
 * off the main thread; elsewhere only the provider load moves. r76 run 51880106025 showed the rest: Chromium's own
 * UI-thread start-up (809 ms there) at the first WebView(ctx); [configure] makes it short async tasks where the
 * provider supports it.
 */
@androidx.annotation.OptIn(WebViewCompat.ExperimentalAsyncStartUp::class)
object WebViewWarmup {
    private const val TAG = "WebViewWarmup"
    private const val MAX_WAIT_MS = 4_000L
    private val started = AtomicBoolean(false)
    private val configured = AtomicBoolean(false)
    private val done = CompletableDeferred<Unit>()

    /** One worker, FIFO, gone when idle: configure() always runs before start(). */
    private val worker = ThreadPoolExecutor(0, 1, 30, TimeUnit.SECONDS, LinkedBlockingQueue()) { r ->
        Thread(r, "yu-webview-warm").apply { priority = Thread.NORM_PRIORITY - 1 }
    }

    /** True when the provider runs its UI-thread start-up in short async tasks (newer WebView builds). */
    @Volatile var asyncUi: Boolean = false
        private set

    val isDone: Boolean get() = done.isCompleted

    /**
     * Application.onCreate, before anything creates a WebView: where the WebView provider supports it, its UI-thread
     * start-up runs as short tasks (ProcessGlobalConfig ASYNC) instead of one long main-thread task at the first
     * WebView(ctx). Older providers keep the normal start-up. The check is a package lookup, done on the worker.
     */
    fun configure(context: Context) {
        if (!configured.compareAndSet(false, true)) return
        val app = context.applicationContext ?: context
        worker.execute {
            val t0 = android.os.SystemClock.uptimeMillis()
            runCatching {
                // V2 only: androidx.webkit 1.15 accepts no other start-up mode feature (the V1 one is not public).
                if (WebViewFeature.isStartupFeatureSupported(app, WebViewFeature.STARTUP_FEATURE_SET_UI_THREAD_STARTUP_MODE_V2)) {
                    val config = ProcessGlobalConfig()
                    config.setUiThreadStartupModeV2(app, ProcessGlobalConfig.UI_THREAD_STARTUP_MODE_ASYNC)
                    ProcessGlobalConfig.apply(config)
                    asyncUi = true
                }
            }.onFailure { Log.w(TAG, "start-up mode not set: ${it.javaClass.simpleName}") }
            Log.i(TAG, "UI-thread start-up ${if (asyncUi) "async" else "sync (provider has no async start-up)"}, checked in ${android.os.SystemClock.uptimeMillis() - t0} ms")
        }
    }

    /** Starts loading the WebView provider in the background (once per process). Any thread. */
    fun start(context: Context) {
        if (!started.compareAndSet(false, true)) return
        val app = context.applicationContext ?: context
        configure(app)
        worker.execute {
            val t0 = android.os.SystemClock.uptimeMillis()
            runCatching {
                // UI-thread tasks only where they are short (async provider); never block this worker on the main
                // thread otherwise (BrowserCheck.userAgent's dead lock).
                val config = WebViewStartUpConfig.Builder(worker).setShouldRunUiThreadStartUpTasks(asyncUi).build()
                WebViewCompat.startUpWebView(app, config) {
                    Log.i(TAG, "WebView ready in ${android.os.SystemClock.uptimeMillis() - t0} ms (asyncUi=$asyncUi)")
                    done.complete(Unit)
                }
            }.onFailure { Log.w(TAG, "warm-up not available: ${it.javaClass.simpleName}"); done.complete(Unit) }
        }
    }

    /** Off the main thread: starts the warm-up and waits for it (bounded), so the next WebView(ctx) is cheap. */
    suspend fun await(context: Context) {
        start(context)
        withTimeoutOrNull(MAX_WAIT_MS) { done.await() }
    }
}
