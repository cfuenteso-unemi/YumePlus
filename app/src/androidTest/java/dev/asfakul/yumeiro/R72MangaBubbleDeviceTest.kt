/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.sources.manga.MangaTlBubble
import dev.asfakul.yumeiro.sources.manga.MangaTlPlan
import dev.asfakul.yumeiro.sources.manga.MangaTlStyle
import dev.asfakul.yumeiro.sources.manga.MangaTranslate
import dev.asfakul.yumeiro.ui.screens.manga.TlOverlay
import dev.asfakul.yumeiro.ui.screens.manga.TlPageBoxes
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 22-Dec item 37 on the device, with real ML Kit (on-device OCR, the en→ar pack downloaded once): an English page with
 * a wide oval bubble and a tall narrow one is read and translated to Arabic, and every Arabic box is drawn inside its
 * own bubble — right to left, fitted, clipped — never on the art beside it. Log tag R72_BUBBLE.
 */
@RunWith(AndroidJUnit4::class)
class R72MangaBubbleDeviceTest {
    @get:Rule val compose = createComposeRule()
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private val s = MangaTranslate.Settings(true, "en", "ar", false)
    private val w = 900
    private val h = 1300

    /** The page's bubbles: centre x, centre y, half-width, half-height, lines. */
    private val ovals = listOf(
        intArrayOf(450, 300, 330, 150) to listOf("WHERE IS MY CAT?", "I LOST HIM TODAY"),
        intArrayOf(450, 900, 120, 260) to listOf("WAIT", "FOR", "ME", "PLEASE"),
    )

    private fun drawnPage(): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(b)
        cv.drawColor(android.graphics.Color.rgb(150, 150, 150))
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE }
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK; style = Paint.Style.STROKE; strokeWidth = 6f }
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK; textSize = 48f; typeface = Typeface.DEFAULT_BOLD }
        for ((o, lines) in ovals) {
            val (cx, cy, ax, ay) = o.toList()
            cv.drawOval((cx - ax).toFloat(), (cy - ay).toFloat(), (cx + ax).toFloat(), (cy + ay).toFloat(), fill)
            cv.drawOval((cx - ax).toFloat(), (cy - ay).toFloat(), (cx + ax).toFloat(), (cy + ay).toFloat(), line)
            val top = cy - lines.size * 30
            lines.forEachIndexed { i, t -> cv.drawText(t, cx - ink.measureText(t) / 2f, top + 48f + i * 60f, ink) }
        }
        return b
    }

    private fun inOval(x: Float, y: Float, o: IntArray): Boolean {
        val dx = (x - o[0]) / o[2]; val dy = (y - o[1]) / o[3]
        return dx * dx + dy * dy <= 1.0f
    }

    @After fun tearDown() {
        MangaTranslate.release()
        MangaTranslate.clear(ctx)
    }

    @Test fun arabicIsDrawnInsideEachBubble() = runBlocking<Unit> {
        MangaTranslate.clear(ctx)
        val prep = MangaTranslate.prepare(ctx, s)
        assertTrue("en→ar pack: ${prep.exceptionOrNull()}", prep.isSuccess)
        val page = drawnPage()
        val out = MangaTranslate.page(ctx, "fixture|r72_bubble", listOf(page), s)
        Log.i("R72_BUBBLE", "bubbles=${out.map { "${it.source} -> ${it.text} box=${it.l},${it.t},${it.r},${it.b} area=${it.area}" }}")
        assertTrue("both bubbles read: $out", out.size >= 2)
        // Page pixels: every placed box has all four corners inside the oval its text came from.
        out.forEach { b ->
            val o = ovals.first { (o, _) -> inOval((b.l + b.r) / 2f, (b.t + b.b) / 2f, o) }.first
            val p = MangaTlBubble.place(b, w)
            assertTrue("found the bubble around ${b.source}: ${b.area}", b.area != null && b.area!!.w > b.r - b.l)
            val corners = listOf(p[0] to p[1], p[2] to p[1], p[0] to p[3], p[2] to p[3])
            assertTrue("${b.source} placed ${p.toList()} inside its bubble", corners.all { (x, y) -> inOval(x.toFloat(), y.toFloat(), o) })
            assertTrue("${b.text} is Arabic, right to left", MangaTlBubble.isRtl(b.text))
        }
        // On screen: the real overlay over the page image; each drawn box stays in its bubble.
        compose.setContent {
            Box(Modifier.fillMaxWidth().wrapContentHeight().testTag("r72_page")) {
                Image(page.asImageBitmap(), null, Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
                TlOverlay(TlPageBoxes(out, 0, w, h), fillWidth = true, style = MangaTlStyle.Style(), modifier = Modifier.matchParentSize())
            }
        }
        compose.waitForIdle()
        val root = compose.onNodeWithTag("r72_page").getBoundsInRoot()
        val k = (root.right - root.left).value / w
        out.indices.forEach { i ->
            val r = compose.onNodeWithTag("tl_box_0_$i", useUnmergedTree = true).getBoundsInRoot()
            val o = ovals.first { (o, _) -> inOval((out[i].l + out[i].r) / 2f, (out[i].t + out[i].b) / 2f, o) }.first
            // Corners in page pixels, one pixel in (dp rounding).
            val l = (r.left - root.left).value / k + 1; val t = (r.top - root.top).value / k + 1
            val rr = (r.right - root.left).value / k - 1; val bb = (r.bottom - root.top).value / k - 1
            val px = listOf(l to t, rr to t, l to bb, rr to bb)
            assertTrue("box $i on screen $px inside its bubble", px.all { (x, y) -> inOval(x, y, o) })
        }
        FirstRun.shot("r72_manga_bubble_ar")
        Log.i("R72_BUBBLE", "RESULT PASS ${out.map { it.text }}")
    }
}
