/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.app.Dialog
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

/**
 * r62 (A35 native crash / Pixel silent deaths): every WebView of the app shares ONE renderer process, and Chromium
 * ends the whole app when that renderer dies and any WebView's client does not answer onRenderProcessGone
 * (SIGKILL when the renderer was killed — "killed for memory" — or an abort when it crashed; see
 * android_webview/browser/aw_browser_terminator.cc). Android kills the renderer first under memory pressure, which
 * the A35 tombstone shows (five TRIM level 15 callbacks, PSS 1 GB).
 *
 * Here an extension-like dialog holds a WebView whose client has no handler (CloudStream's WebViewResolver and
 * extension pop-ups are like that), then a page of ours opens chrome://kill and later chrome://crash. The app must
 * survive both. Before r62 nothing guarded the dialog's WebView and the process died (instrumentation reports
 * "Process crashed"). Uses no r62 classes so it also runs on the pre-fix commit. Log tag YuSoak.
 */
@RunWith(AndroidJUnit4::class)
class R62RendererGoneDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ins get() = InstrumentationRegistry.getInstrumentation()

    @Test fun aDeadRendererDoesNotCloseTheApp() {
        assumeTrue("onRenderProcessGone needs API 26", Build.VERSION.SDK_INT >= 26)
        rule.waitForIdle()
        dev.asfakul.yumeiro.online.OnboardingGate.release()
        var dialog: Dialog? = null
        var plain: WebView? = null
        val gone = AtomicInteger(0)
        try {
            ins.runOnMainSync {
                val d = Dialog(rule.activity)
                val w = WebView(rule.activity)
                w.webViewClient = object : WebViewClient() {} // an extension's client: no renderer-gone handler
                w.loadData("<html><body><h1>extension page</h1></body></html>", "text/html", "utf-8")
                d.setContentView(w)
                d.window?.attributes = d.window?.attributes?.apply { alpha = 0f } // concealed, like a kept check window
                d.show()
                dialog = d; plain = w
            }
            // Yumeiro's watcher walks the windows every few seconds and puts its guard on that client.
            SystemClock.sleep(14_000)
            for (url in listOf("chrome://kill", "chrome://crash")) {
                val before = gone.get()
                var ours: WebView? = null
                ins.runOnMainSync {
                    val w = WebView(rule.activity)
                    w.webViewClient = dev.asfakul.yumeiro.online.web.SafeWebViewClient(onGone = { gone.incrementAndGet() })
                    w.loadUrl(url)
                    ours = w
                }
                val until = SystemClock.elapsedRealtime() + 20_000
                while (gone.get() == before && SystemClock.elapsedRealtime() < until) SystemClock.sleep(200)
                // Chromium decides within ~1 s of the renderer's exit; stay a little longer to be sure.
                SystemClock.sleep(4_000)
                val client = AtomicInteger(0)
                ins.runOnMainSync {
                    client.set(if (plain?.webViewClient?.javaClass?.name?.contains("RenderGoneGuard") == true) 1 else 0)
                    ours?.let { runCatching { it.destroy() } }
                }
                Log.i("YuSoak", "R62_RENDERER $url gone=${gone.get() - before} plainGuarded=${client.get() == 1} alive=true")
                assertTrue("$url did not end the page renderer (our client never heard of it)", gone.get() > before)
                // A fresh page for the next round: the old dialog WebView is dead now; give the dialog a new plain one.
                ins.runOnMainSync {
                    val w = WebView(rule.activity)
                    w.webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, url: String?) = Unit
                    }
                    w.loadData("<html><body>again</body></html>", "text/html", "utf-8")
                    dialog?.setContentView(w)
                    plain = w
                }
                SystemClock.sleep(14_000)
            }
            Log.i("YuSoak", "RESULT R62_RENDERER PASS (the app lived through chrome://kill and chrome://crash)")
        } finally {
            ins.runOnMainSync { runCatching { dialog?.dismiss() } }
        }
    }
}
