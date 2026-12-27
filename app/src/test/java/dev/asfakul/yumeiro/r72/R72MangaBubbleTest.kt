/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r72

import dev.asfakul.yumeiro.sources.manga.MangaTlBubble
import dev.asfakul.yumeiro.sources.manga.MangaTlPlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 22-Dec item 37: a translation is drawn inside the speech bubble the text sits in, never beside it. Pages here are
 * drawn as luma functions: grey art (120), a white oval bubble (255) with a black outline, dark letters inside.
 */
class R72MangaBubbleTest {
    private val pageW = 800
    private val pageH = 900

    /** An oval bubble centred at ([cx], [cy]) with half-axes [ax] × [ay], 4 px outline; letters fill [letters]. */
    private fun page(cx: Int, cy: Int, ax: Int, ay: Int, letters: IntArray): (Int, Int) -> Int = { x, y ->
        val dx = (x - cx).toDouble() / ax; val dy = (y - cy).toDouble() / ay
        val d = dx * dx + dy * dy
        val inLetters = x in letters[0] until letters[2] && y in letters[1] until letters[3] && (x / 6 + y / 9) % 3 == 0
        when {
            d > 1.06 -> 120
            d > 1.0 -> 0
            inLetters -> 10
            else -> 255
        }
    }

    private fun inOval(x: Int, y: Int, cx: Int, cy: Int, ax: Int, ay: Int): Boolean {
        val dx = (x - cx).toDouble() / ax; val dy = (y - cy).toDouble() / ay
        return dx * dx + dy * dy <= 1.0
    }

    private fun cornersIn(r: IntArray, cx: Int, cy: Int, ax: Int, ay: Int) =
        inOval(r[0], r[1], cx, cy, ax, ay) && inOval(r[2] - 1, r[1], cx, cy, ax, ay) &&
            inOval(r[0], r[3] - 1, cx, cy, ax, ay) && inOval(r[2] - 1, r[3] - 1, cx, cy, ax, ay)

    @Test fun theBubbleAroundTheTextIsFoundFromThePixels() {
        val text = intArrayOf(330, 270, 470, 330)
        val a = MangaTlBubble.area(MangaTlBubble.Area(text[0], text[1], text[2], text[3]), pageW, pageH, page(400, 300, 260, 150, text))
        assertTrue("contains the text: $a", a.contains(MangaTlBubble.Area(text[0], text[1], text[2], text[3])))
        assertTrue("grew over the paper: $a", a.w >= 140 * 2 && a.h >= 60 * 2)
        assertTrue("every corner is inside the oval: $a", cornersIn(intArrayOf(a.l, a.t, a.r, a.b), 400, 300, 260, 150))
    }

    @Test fun textOnTheArtKeepsItsOwnBox() {
        val text = intArrayOf(100, 100, 220, 140)
        val art: (Int, Int) -> Int = { x, y -> if ((x + y) % 7 == 0) 30 else 120 }
        assertEquals(MangaTlBubble.Area(100, 100, 220, 140), MangaTlBubble.area(MangaTlBubble.Area(100, 100, 220, 140), pageW, pageH, art))
    }

    @Test fun aRoundBubbleWithManyLettersStaysInside() {
        val text = intArrayOf(300, 500, 500, 620)
        val a = MangaTlBubble.area(MangaTlBubble.Area(text[0], text[1], text[2], text[3]), pageW, pageH, page(400, 560, 150, 110, text))
        assertTrue("corners inside: $a", cornersIn(intArrayOf(a.l, a.t, a.r, a.b), 400, 560, 150, 110))
        assertTrue("contains the text: $a", a.contains(MangaTlBubble.Area(300, 500, 500, 620)))
    }

    /**
     * The bug: a tall, narrow text box (a short vertical or stacked line) was widened around its centre up to 45 % of
     * the page, so the translation (Arabic runs wider) was drawn over the art beside the bubble.
     */
    @Test fun aTranslationIsPlacedInsideItsBubbleNotBesideIt() {
        val text = intArrayOf(370, 200, 430, 420)
        val area = MangaTlBubble.area(MangaTlBubble.Area(text[0], text[1], text[2], text[3]), pageW, pageH, page(400, 310, 75, 140, text))
        val b = MangaTlPlan.Bubble(text[0], text[1], text[2], text[3], "HEY! WAIT FOR ME", "مهلاً! انتظرني", area)
        val placed = MangaTlBubble.place(b, pageW)
        assertTrue("drawn inside the bubble: ${placed.toList()} area=$area", cornersIn(placed, 400, 310, 75, 140))
        assertTrue("keeps the text's own room: ${placed.toList()}", placed[0] <= text[0] && placed[2] >= text[2] && placed[1] <= text[1] && placed[3] >= text[3])
    }

    @Test fun aPageReadBeforeThisFixStillPlacesAsBefore() {
        val b = MangaTlPlan.Bubble(100, 100, 300, 160, "HI", "مرحبا")
        assertEquals(MangaTlPlan.layout(b, pageW).toList(), MangaTlBubble.place(b, pageW).toList())
    }

    @Test fun theBubbleIsKeptInThePageCache() {
        val list = listOf(MangaTlPlan.Bubble(1, 2, 3, 4, "a", "ب", MangaTlBubble.Area(0, 1, 5, 6)), MangaTlPlan.Bubble(5, 6, 7, 8, "c", "d"))
        assertEquals(list, MangaTlPlan.decode(MangaTlPlan.encode(list)))
        assertEquals("old cache entries without an area still read", MangaTlPlan.Bubble(1, 2, 3, 4, "s", "x"),
            MangaTlPlan.decode("""[{"l":1,"t":2,"r":3,"b":4,"s":"s","x":"x"}]""").single())
    }

    @Test fun arabicIsRightToLeft() {
        assertTrue(MangaTlBubble.isRtl("مهلاً! انتظرني"))
        assertTrue(MangaTlBubble.isRtl("«شكراً»"))
        assertFalse(MangaTlBubble.isRtl("Thank you"))
        assertFalse(MangaTlBubble.isRtl("!!!"))
    }
}
