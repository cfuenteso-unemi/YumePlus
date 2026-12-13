/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r52

import dev.asfakul.yumeiro.ui.components.ScrollMemory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r52 STRESS-ANCHOR-1: the back-to-page anchor must settle on one card, never alternate between two.
 * A tiny list model stands in for LazyColumn: items with heights, a scroll position and a 1,000 px window.
 */
class ScrollAnchorFollowTest {
    private class Model(val heights: List<Pair<String, Int>>, var scroll: Int, val window: Int = 1_000) {
        fun onScreen(): List<Pair<String, Int>> {
            var y = -scroll
            val out = ArrayList<Pair<String, Int>>()
            for ((k, h) in heights) { if (y + h > 0 && y < window) out += k to y; y += h }
            return out
        }
        fun scrollBy(d: Int) { scroll = (scroll + d).coerceIn(0, heights.sumOf { it.second } - window) }
    }

    // Left with A 305 px above the top (as in run 47277756711) and B at 1,290. Back, A shrank to 100 px:
    // lining A up puts it fully above the window, B then comes first and pulls the list back, which shows A again.
    private val left = listOf("a" to -305, "b" to 1_290)
    private fun page() = Model(listOf("top" to 1_000, "a" to 100, "b" to 400, "c" to 3_000), scroll = 0, window = 2_000)

    @Test fun oldRuleAlternatesBetweenTwoCards() {
        // Fail-before evidence for the pure rule the Anchor used up to v2.6.3.
        val m = page()
        val seen = ArrayList<Int>()
        repeat(6) { val s = ScrollMemory.anchorShift(left, m.onScreen()) ?: return@repeat; seen += s; m.scrollBy(s) }
        assertEquals("old rule never settles: $seen", 6, seen.size)
        assertTrue("and reverses direction: $seen", seen.zipWithNext().all { (x, y) -> x * y < 0 })
    }

    @Test fun twoCardsThatCannotBothFitDoNotPingPong() {
        val m = page()
        val follow = ScrollMemory.AnchorFollow(left)
        var moves = 0
        repeat(50) { val s = follow.next(m.onScreen()) ?: return@repeat; moves++; m.scrollBy(s) }
        assertEquals("one move lines A up, then nothing", 1, moves)
        assertEquals("A sits where it was left", 1_305, m.scroll)
    }

    @Test fun followerKeepsItsCardAndGivesUpWhenTheListCannotMove() {
        val follow = ScrollMemory.AnchorFollow(listOf("a" to 0, "b" to 900))
        // The list is clamped: every layout reports the same positions, the shift never reaches zero.
        val stuck = listOf("b" to -100, "a" to 500)
        var moves = 0
        while (follow.next(stuck) != null) moves++
        assertEquals(ScrollMemory.MAX_ANCHOR_MOVES, moves)
        assertTrue(follow.done)
        assertNull("after giving up it does nothing", follow.next(listOf("a" to 300)))
    }

    @Test fun linedUpIsQuietAndNoCardIsNoMove() {
        val follow = ScrollMemory.AnchorFollow(listOf("a" to 40))
        assertNull(follow.next(listOf("a" to 40)))
        assertNull(follow.next(listOf("z" to 0)))
        assertNull(ScrollMemory.AnchorFollow(emptyList()).next(listOf("a" to 0)))
        assertEquals(-60, ScrollMemory.AnchorFollow(listOf("a" to 100)).next(listOf("a" to 40)))
    }
}
