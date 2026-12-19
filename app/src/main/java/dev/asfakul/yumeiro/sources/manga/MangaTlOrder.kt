/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.manga

/**
 * r62 item 10 (3): what OCR found, put into speech bubbles and reading order. Pure, unit tested.
 *
 * ML Kit returns text blocks in no promised order, and one Japanese bubble written in vertical columns often comes
 * back as one block per column (each column then translated on its own, as half-sentences). Here:
 *  - [group] joins blocks that belong to one bubble: their rectangles, grown by a fraction of the letter size, touch,
 *    and their letters are about the same size (a caption beside a bubble keeps its own box).
 *  - [order] sorts bubbles the way the page is read: rows from the top; in each row right to left (manga), left to
 *    right (comics, manhwa), or simply top to bottom (long strips).
 * The order matters twice: the online AI engines get the bubbles in reading order (context for the translation), and
 * the overlay's box numbers follow it (device tests assert it).
 */
object MangaTlOrder {
    /** How the page is read. AUTO: right to left for Japanese and pages turned right to left, else left to right. */
    enum class Dir(val key: String) {
        AUTO("auto"), RTL("rtl"), LTR("ltr"), TTB("ttb");
        companion object { fun of(k: String?) = entries.firstOrNull { it.key == k } ?: AUTO }
    }

    /** The concrete direction for a page: [dir] unless AUTO, then from the language and the reader's mode. */
    fun resolve(dir: Dir, from: String, pagedRtl: Boolean): Dir = when {
        dir != Dir.AUTO -> dir
        pagedRtl || from == "ja" -> Dir.RTL
        else -> Dir.LTR
    }

    /** Letter size of a box: the short side of one line (a block of [MangaTlPlan.Box.lines] lines or columns). */
    fun letter(b: MangaTlPlan.Box): Int {
        val w = (b.r - b.l).coerceAtLeast(1); val h = (b.b - b.t).coerceAtLeast(1)
        val n = b.lines.coerceAtLeast(1)
        return if (vertical(b)) (w / n).coerceAtLeast(1) else (h / n).coerceAtLeast(1)
    }

    /** A box of CJK columns: clearly taller than wide (one-line vertical text, or several columns). */
    fun vertical(b: MangaTlPlan.Box): Boolean = (b.b - b.t) > (b.r - b.l) * 3 / 2

    /** Gap allowed between two parts of one bubble, as a share of the letter size. */
    const val JOIN_GAP = 0.6f

    /** Two blocks of one bubble: same letter size (within 1.6x) and closer than [JOIN_GAP] letters on both axes. */
    fun sameBubble(a: MangaTlPlan.Box, b: MangaTlPlan.Box): Boolean {
        val la = letter(a); val lb = letter(b)
        val pad = (minOf(la, lb) * JOIN_GAP).toInt().coerceAtLeast(2)
        val gx = maxOf(a.l, b.l) - minOf(a.r, b.r) // > 0: horizontal gap
        val gy = maxOf(a.t, b.t) - minOf(a.b, b.b)
        // Side by side (columns) they must overlap in height; one above the other (lines) they must overlap in width.
        val overlapY = minOf(a.b, b.b) - maxOf(a.t, b.t)
        val overlapX = minOf(a.r, b.r) - maxOf(a.l, b.l)
        return maxOf(la, lb) <= minOf(la, lb) * 8 / 5 && gx <= pad && gy <= pad && (overlapY > 0 || overlapX > 0)
    }

    /**
     * Joins the blocks of each bubble. The text of a joined bubble is in reading order inside it: vertical CJK
     * columns right to left, lines top to bottom. [src] decides spaces (CJK none, Latin one).
     */
    fun group(boxes: List<MangaTlPlan.Box>, src: MangaTlPlan.Src): List<MangaTlPlan.Box> {
        if (boxes.size < 2) return boxes
        val parent = IntArray(boxes.size) { it }
        fun find(i: Int): Int { var x = i; while (parent[x] != x) { parent[x] = parent[parent[x]]; x = parent[x] }; return x }
        for (i in boxes.indices) for (j in i + 1 until boxes.size) {
            val a = find(i); val b = find(j)
            if (a != b && sameBubble(boxes[i], boxes[j])) parent[b] = a
        }
        return boxes.indices.groupBy { find(it) }.values.map { idx -> joinParts(idx.map { boxes[it] }, src) }
    }

    private fun joinParts(parts: List<MangaTlPlan.Box>, src: MangaTlPlan.Src): MangaTlPlan.Box {
        if (parts.size == 1) return parts[0]
        val cols = src.cjk && parts.all { vertical(it) }
        val sorted = if (cols) parts.sortedByDescending { it.r } else parts.sortedWith(compareBy<MangaTlPlan.Box> { it.t }.thenBy { it.l })
        return MangaTlPlan.Box(
            parts.minOf { it.l }, parts.minOf { it.t }, parts.maxOf { it.r }, parts.maxOf { it.b },
            MangaTlPlan.join(sorted.map { it.text }, src), parts.sumOf { it.lines.coerceAtLeast(1) },
        )
    }

    /**
     * Reading order. Rows: a box joins the current row when it overlaps the row's band by half its own height (or
     * the row's, if shorter). Rows go top to bottom; inside a row [Dir.RTL] sorts by right edge, highest first,
     * [Dir.LTR] by left edge. [Dir.TTB] is top edge, then left.
     */
    fun <T> order(items: List<T>, dir: Dir, box: (T) -> IntArray): List<T> = when {
        items.size < 2 -> items
        dir == Dir.TTB -> items.sortedWith(compareBy<T> { box(it)[1] }.thenBy { box(it)[0] })
        else -> rows(items, box).flatMap { row -> if (dir == Dir.RTL) row.sortedByDescending { box(it)[2] } else row.sortedBy { box(it)[0] } }
    }

    private fun <T> rows(items: List<T>, box: (T) -> IntArray): List<List<T>> {
        val rows = ArrayList<MutableList<T>>()
        var rowT = 0; var rowB = 0
        for (it in items.sortedBy { box(it)[1] }) {
            val r = box(it); val t = r[1]; val b = r[3]
            val h = (b - t).coerceAtLeast(1)
            val overlap = minOf(b, rowB) - maxOf(t, rowT)
            if (rows.isNotEmpty() && overlap * 2 >= minOf(h, (rowB - rowT).coerceAtLeast(1))) {
                rows.last() += it; rowB = maxOf(rowB, b)
            } else { rows += mutableListOf(it); rowT = t; rowB = b }
        }
        return rows
    }

    fun boxes(list: List<MangaTlPlan.Box>, dir: Dir): List<MangaTlPlan.Box> = order(list, dir) { intArrayOf(it.l, it.t, it.r, it.b) }
}
