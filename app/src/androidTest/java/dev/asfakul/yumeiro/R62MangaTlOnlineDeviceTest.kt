/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Rect
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.sources.manga.MangaTlEngineKind
import dev.asfakul.yumeiro.sources.manga.MangaTlKeys
import dev.asfakul.yumeiro.sources.manga.MangaTlOrder
import dev.asfakul.yumeiro.sources.manga.MangaTlPlan
import dev.asfakul.yumeiro.sources.manga.MangaTranslate
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * r62 item 10 (2, 3): online engines on a real manga page (assets/manga/tl_page.png: こんにちは in the top panel,
 * ありがとう in the bottom one, a page number and a face that must not be translated). Text is found on the device
 * by ML Kit; only the sentences go online.
 *  a: Google's free endpoint (no key): both bubbles translated, in reading order (top panel first).
 *  b: the same two bubbles placed side by side on one row: right to left (manga) reads ありがとう first, left to
 *     right reads こんにちは first, and the translations follow that order.
 *  c: Gemini with a key: the CI pushes the build secret to the device as a file (scripts/device-check.sh, only for
 *     R62MangaTlOnline*); the test reads it, never logs it, and deletes it. No key file = the test fails (it is meant
 *     to run with the secret).
 * Log tag R62TLO: RESULT_<x> PASS.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class R62MangaTlOnlineDeviceTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private fun log(s: String) = Log.i("R62TLO", s)
    private val page by lazy {
        val b = InstrumentationRegistry.getInstrumentation().context.assets.open("manga/tl_page.png").use { it.readBytes() }
        BitmapFactory.decodeByteArray(b, 0, b.size)
    }

    /** The page's two bubbles moved onto one row: こんにちは on the left, ありがとう on the right. */
    private val sideBySide by lazy {
        val out = Bitmap.createBitmap(1000, 600, Bitmap.Config.ARGB_8888)
        val cv = Canvas(out)
        cv.drawColor(android.graphics.Color.WHITE)
        cv.drawBitmap(page, Rect(55, 65, 465, 275), Rect(20, 150, 430, 360), null)
        cv.drawBitmap(page, Rect(295, 635, 745, 865), Rect(530, 140, 980, 370), null)
        out
    }

    private fun greeting(t: String) = t.lowercase().let { l -> listOf("hello", "good afternoon", "good day", "hi").any { g -> Regex("\\b$g\\b").containsMatchIn(l) } }
    private fun thanks(t: String) = "thank" in t.lowercase()

    @After fun tearDown() {
        MangaTlKeys.setKey(ctx, MangaTlEngineKind.GEMINI, null)
        MangaTranslate.release(); MangaTranslate.clear(ctx)
    }

    private fun summary(out: List<MangaTlPlan.Bubble>) = out.map { it.source + " -> " + it.text }

    @Test fun a_googleTranslatesTheRealPageInReadingOrder() = runBlocking<Unit> {
        MangaTranslate.clear(ctx)
        val s = MangaTranslate.Settings(true, "ja", "en", false, MangaTlEngineKind.GOOGLE)
        val out = MangaTranslate.page(ctx, "r62|tl_page|google", listOf(page), s)
        log("A bubbles=${summary(out)}")
        assertEquals("two bubbles (no page number, no face): ${summary(out)}", 2, out.size)
        assertTrue("first is こんにちは: ${summary(out)}", "にちは" in out[0].source && greeting(out[0].text))
        assertTrue("second is ありがとう: ${summary(out)}", "がとう" in out[1].source && thanks(out[1].text))
        log("RESULT_A PASS")
    }

    @Test fun b_googleFollowsTheReadingDirection() = runBlocking<Unit> {
        MangaTranslate.clear(ctx)
        val rtl = MangaTranslate.page(ctx, "r62|side|google", listOf(sideBySide), MangaTranslate.Settings(true, "ja", "en", false, MangaTlEngineKind.GOOGLE, order = MangaTlOrder.Dir.RTL))
        log("B rtl=${summary(rtl)}")
        assertEquals(2, rtl.size)
        assertTrue("RTL: ありがとう (right) first: ${summary(rtl)}", "がとう" in rtl[0].source && thanks(rtl[0].text) && greeting(rtl[1].text))
        val ltr = MangaTranslate.page(ctx, "r62|side|google", listOf(sideBySide), MangaTranslate.Settings(true, "ja", "en", false, MangaTlEngineKind.GOOGLE, order = MangaTlOrder.Dir.LTR))
        log("B ltr=${summary(ltr)}")
        assertTrue("LTR: こんにちは (left) first: ${summary(ltr)}", "にちは" in ltr[0].source && greeting(ltr[0].text) && thanks(ltr[1].text))
        // Auto on a Japanese page is right to left.
        val auto = MangaTranslate.page(ctx, "r62|side|google", listOf(sideBySide), MangaTranslate.Settings(true, "ja", "en", false, MangaTlEngineKind.GOOGLE))
        assertTrue("Auto (ja) = RTL: ${summary(auto)}", "がとう" in auto[0].source)
        log("RESULT_B PASS")
    }

    /** The key file the CI pushed (0600, shell-owned); read through the shell, never printed. */
    private fun keyFromDevice(): String {
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        val pfd = ui.executeShellCommand("cat /data/local/tmp/yu_gemini_key")
        val key = android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes().toString(Charsets.UTF_8).trim() }
        ui.executeShellCommand("rm -f /data/local/tmp/yu_gemini_key").close()
        return key
    }

    @Test fun c_geminiWithAKeyTranslatesBothOrders() = runBlocking<Unit> {
        val key = keyFromDevice()
        log("C key present=${key.isNotEmpty()}")
        assertTrue("no Gemini key on the device (run through device-check with the secret)", key.isNotEmpty())
        MangaTlKeys.setKey(ctx, MangaTlEngineKind.GEMINI, key)
        assertTrue(MangaTlKeys.usable(ctx, MangaTlEngineKind.GEMINI))
        MangaTranslate.clear(ctx)
        val s = MangaTranslate.Settings(true, "ja", "en", false, MangaTlEngineKind.GEMINI)
        val out = MangaTranslate.page(ctx, "r62|tl_page|gemini", listOf(page), s)
        log("C page=${summary(out)}")
        assertEquals(2, out.size)
        assertTrue("first is こんにちは: ${summary(out)}", "にちは" in out[0].source && greeting(out[0].text))
        assertTrue("second is ありがとう: ${summary(out)}", "がとう" in out[1].source && thanks(out[1].text))
        val rtl = MangaTranslate.page(ctx, "r62|side|gemini", listOf(sideBySide), s.copy(order = MangaTlOrder.Dir.RTL))
        log("C rtl=${summary(rtl)}")
        assertTrue("RTL: ありがとう first: ${summary(rtl)}", "がとう" in rtl[0].source && thanks(rtl[0].text) && greeting(rtl[1].text))
        log("RESULT_C PASS")
    }
}
