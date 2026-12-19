/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.network.NetworkClient
import dev.asfakul.yumeiro.online.BackgroundLoad
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * r53 item 15 (periodic updates, every source): the new-episode check runs with no screen. Plugins whose code builds a
 * WebView (the real StreamPlay file, about half of all plugins in the Q18 sweep) were held back in such a process
 * (r48 item 34) and nothing loaded them, so their followed series were never checked. The check now runs as a short
 * foreground job ([BackgroundLoad.checkInForeground]) and those plugins load. No activity is started here: this is
 * the screenless process the worker runs in. Log tag YuR53i15; R53_I15_RESULT PASS.
 */
@RunWith(AndroidJUnit4::class)
class R53Item15DeviceTest {
    @get:Rule val hang = HangDumpRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("YuR53i15", s)

    /** Set by name so the same test runs on the code before the fix (no such flag there → stays held). */
    private fun foregroundCheck(on: Boolean): Boolean = runCatching {
        val f = BackgroundLoad::class.java.getDeclaredField("checkInForeground")
        f.isAccessible = true
        f.setBoolean(null, on); true
    }.getOrElse { runCatching { BackgroundLoad::class.java.getMethod("setCheckInForeground", Boolean::class.java).invoke(BackgroundLoad, on); true }.getOrDefault(false) }

    @After fun tearDown() {
        foregroundCheck(false)
        BackgroundLoad.testBackground = null
        BackgroundLoad.testSettled = null
    }

    @Test fun heldPluginLoadsForTheForegroundCheck() {
        val sp = runCatching {
            val f = File(ctx.cacheDir, "r53i15_streamplay.cs3")
            NetworkClient.get(ctx).newCall(okhttp3.Request.Builder().url("https://raw.githubusercontent.com/phisher98/cloudstream-extensions-phisher/builds/StreamPlay.cs3").build()).execute().use { r ->
                if (!r.isSuccessful) return@runCatching null
                f.outputStream().use { o -> r.body!!.byteStream().copyTo(o) }
            }
            f
        }.getOrNull()
        assumeTrue("StreamPlay's file could not be downloaded (network)", sp != null && sp.length() > 10_000)
        assumeTrue("an earlier test showed a screen in this process", !BackgroundLoad.settled && BackgroundLoad.firstScreenAt == 0L)
        assertTrue("StreamPlay's code constructs a WebView", BackgroundLoad.buildsWebViews(ctx, sp!!))
        // The worker's process after setForeground: a foreground service, no screen, never settled.
        BackgroundLoad.testBackground = false
        BackgroundLoad.testSettled = null
        val heldBefore = BackgroundLoad.holdsBack(ctx, sp)
        val set = foregroundCheck(true)
        val heldInCheck = BackgroundLoad.holdsBack(ctx, sp)
        foregroundCheck(false)
        val heldAfter = BackgroundLoad.holdsBack(ctx, sp)
        log("R53_I15 flag=$set heldBefore=$heldBefore heldInCheck=$heldInCheck heldAfter=$heldAfter")
        assertTrue("without the check StreamPlay still waits (r48/r50 rule kept)", heldBefore && heldAfter)
        assertFalse("the foreground update check still holds StreamPlay back: its followed series are never checked", heldInCheck)
        sp.delete()
        log("R53_I15_RESULT PASS")
    }
}
