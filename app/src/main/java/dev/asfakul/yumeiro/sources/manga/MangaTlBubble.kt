/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.manga

/**
 * 22-Dec item 37: the speech bubble around a block of text OCR found, read from the page's own pixels.
 *
 * OCR gives the box of the text lines only. A translation drawn in that box (or in a box widened around it) can land
 * on the art beside the bubble — worst with Arabic, which runs longer and taller than the English it replaces. Here the
 * text box grows outward over the bubble's paper (light pixels) until it meets the outline, side by side; then the
 * whole rectangle is checked: its border must lie on paper, else it is drawn back toward the text box until it does
 * (an oval bubble's corners are art). Text on the art itself (no paper around it) keeps its own box.
 */
object MangaTlBubble {
    /** Luma (0–255) counted as bubble paper. Screentone and art are darker; paper is near white. */
    const val PAPER = 200

    /** Share of a sampled edge that must be paper to grow over it (letters near the edge are tolerated). */
    const val PAPER_SHARE = 0.9f

    /** A side grows at most this many times the box's own size (a bubble is rarely much wider than its text). */
    const val MAX_GROW = 1.2f

    /** Points sampled along one edge. */
    const val SAMPLES = 24

    /** Pixels a side grows per look (a 2 px slip at the outline is inside the inset [place] keeps). */
    private const val STEP = 2

    /** Tries at drawing the rectangle back toward the text box before giving up on growth. */
    private const val SHRINK_TRIES = 10

    data class Area(val l: Int, val t: Int, val r: Int, val b: Int) {
        val w get() = r - l
        val h get() = b - t
        fun contains(o: Area) = o.l >= l && o.t >= t && o.r <= r && o.b <= b
    }

    /**
     * Pure: the bubble area for the text box [box] on a [w] × [h] page whose luma at a pixel is [luma].
     * Always contains the text box; equals it when there is no paper around the text.
     */
    fun area(box: Area, w: Int, h: Int, luma: (Int, Int) -> Int): Area {
        val text = Area(box.l.coerceIn(0, maxOf(w, 0)), box.t.coerceIn(0, maxOf(h, 0)), box.r.coerceIn(0, maxOf(w, 0)), box.b.coerceIn(0, maxOf(h, 0)))
        if (text.w <= 0 || text.h <= 0) return text
        val paper = { x0: Int, y0: Int, x1: Int, y1: Int -> share(x0, y0, x1, y1, luma) >= PAPER_SHARE }
        val gx = (text.w * MAX_GROW).toInt(); val gy = (text.h * MAX_GROW).toInt()
        val grown = Area(
            grow(text.l, -1, maxOf(0, text.l - gx)) { x -> paper(x, text.t, x, text.b - 1) },
            grow(text.t, -1, maxOf(0, text.t - gy)) { y -> paper(text.l, y, text.r - 1, y) },
            grow(text.r - 1, 1, minOf(w - 1, text.r - 1 + gx)) { x -> paper(x, text.t, x, text.b - 1) } + 1,
            grow(text.b - 1, 1, minOf(h - 1, text.b - 1 + gy)) { y -> paper(text.l, y, text.r - 1, y) } + 1,
        )
        return fitInside(text, grown, paper)
    }

    /** The last position from [from] (exclusive) toward [limit] whose line is paper; [from] when none is. */
    private inline fun grow(from: Int, dir: Int, limit: Int, isPaper: (Int) -> Boolean): Int {
        var at = from
        var next = from + dir * STEP
        while ((next - limit) * dir <= 0) {
            if (!isPaper(next)) break
            at = next
            next += dir * STEP
        }
        return at
    }

    /** [grown], drawn back toward [text] until its whole border is paper; [text] if that never happens. */
    private fun fitInside(text: Area, grown: Area, paper: (Int, Int, Int, Int) -> Boolean): Area {
        val tries = (0 until SHRINK_TRIES).asSequence().map { step ->
            val k = 1f - step.toFloat() / SHRINK_TRIES
            Area(
                text.l - ((text.l - grown.l) * k).toInt(), text.t - ((text.t - grown.t) * k).toInt(),
                text.r + ((grown.r - text.r) * k).toInt(), text.b + ((grown.b - text.b) * k).toInt(),
            )
        }
        return tries.firstOrNull { it == text || borderOnPaper(it, text, paper) } ?: text
    }

    /**
     * Each side of [a] that moved off [text] lies on paper (a side still on the text box is the text's own edge), and
     * so does each corner, with a margin: an oval's outline crosses a rectangle at its corners first.
     */
    private fun borderOnPaper(a: Area, text: Area, paper: (Int, Int, Int, Int) -> Boolean): Boolean =
        cornersOnPaper(a, text, paper) && (a.l == text.l || paper(a.l, a.t, a.l, a.b - 1)) &&
            (a.r == text.r || paper(a.r - 1, a.t, a.r - 1, a.b - 1)) &&
            (a.t == text.t || paper(a.l, a.t, a.r - 1, a.t)) &&
            (a.b == text.b || paper(a.l, a.b - 1, a.r - 1, a.b - 1))

    private fun cornersOnPaper(a: Area, text: Area, paper: (Int, Int, Int, Int) -> Boolean): Boolean {
        if (a == text) return true
        val m = CORNER_MARGIN
        val l = (a.l - m).coerceAtLeast(0); val t = (a.t - m).coerceAtLeast(0)
        val r = a.r - 1 + m; val b = a.b - 1 + m
        return listOf(l to t, r to t, l to b, r to b).all { (x, y) -> paper(x, y, x, y) }
    }

    /** Pixels past each corner that must be paper too (antialiased outlines fade over a few pixels). */
    private const val CORNER_MARGIN = 3

    /** Share of [SAMPLES] points on the segment ([x0], [y0])–([x1], [y1]) that are paper. */
    private fun share(x0: Int, y0: Int, x1: Int, y1: Int, luma: (Int, Int) -> Int): Float {
        var light = 0
        for (i in 0 until SAMPLES) {
            val f = if (SAMPLES == 1) 0f else i.toFloat() / (SAMPLES - 1)
            val x = x0 + ((x1 - x0) * f).toInt(); val y = y0 + ((y1 - y0) * f).toInt()
            if (luma(x, y) >= PAPER) light++
        }
        return light.toFloat() / SAMPLES
    }

    /**
     * Pure: where a translation is drawn, in page pixels. Inside the bubble [area] when one was found (a tall CJK box
     * may widen up to the bubble's sides, never past them); without one, the text box as [MangaTlPlan.layout] gives it.
     * A small inset keeps the letters off the outline.
     */
    fun place(b: MangaTlPlan.Bubble, pageW: Int): IntArray {
        val a = b.area?.takeIf { it.w > b.r - b.l || it.h > b.b - b.t } ?: return MangaTlPlan.layout(b, pageW)
        val ix = minOf(a.w / INSET_DIV, (a.w - (b.r - b.l)) / 2).coerceAtLeast(0)
        val iy = minOf(a.h / INSET_DIV, (a.h - (b.b - b.t)) / 2).coerceAtLeast(0)
        return intArrayOf(a.l + ix, a.t + iy, a.r - ix, a.b - iy)
    }

    private const val INSET_DIV = 16

    private val RTL_BLOCKS = setOf(
        Character.UnicodeBlock.ARABIC, Character.UnicodeBlock.ARABIC_SUPPLEMENT, Character.UnicodeBlock.ARABIC_PRESENTATION_FORMS_A,
        Character.UnicodeBlock.ARABIC_PRESENTATION_FORMS_B, Character.UnicodeBlock.HEBREW, Character.UnicodeBlock.SYRIAC, Character.UnicodeBlock.THAANA,
    )

    /** Pure: is [text] written right to left (its first letter Arabic, Hebrew, …)? */
    fun isRtl(text: String): Boolean = text.firstOrNull { it.isLetter() }?.let { Character.UnicodeBlock.of(it) in RTL_BLOCKS } == true
}
