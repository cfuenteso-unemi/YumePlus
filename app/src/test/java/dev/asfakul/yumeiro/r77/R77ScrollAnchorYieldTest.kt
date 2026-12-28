/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r77

import dev.asfakul.yumeiro.ui.components.ScrollMemory
import dev.asfakul.yumeiro.ui.components.ScrollMemory.Placed
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r77: the back-to-page anchor must yield to a scroll it did not make (group chip, TalkBack / test scroll-to-item,
 * TV bring-into-view), and keep following content that loads or collapses (r33 item 29).
 * Layouts are taken from PR #111 run 52039960719 (Settings home, api33-lowram).
 */
class R77ScrollAnchorYieldTest {
    // Settings home as it came back from Network: Providers 601 px above the top, Media below.
    private val back = listOf(Placed("g_PROVIDERS", -601, 1_630), Placed("g_MEDIA", 1_057, 1_276))

    @Test fun scrollToTopIsSomeoneElse() {
        // The walk scrolled to index 0: hero, Profile & feel, and Providers again, 2,292 px lower, same size.
        val top = listOf(Placed("hero", 0, 198), Placed("g_PROFILE", 226, 1_437), Placed("g_PROVIDERS", 1_691, 1_630))
        assertTrue(ScrollMemory.scrolledByOther(back, top))
    }

    @Test fun smallUniformScrollIsSomeoneElse() {
        assertTrue(ScrollMemory.scrolledByOther(back, back.map { it.copy(offset = it.offset - 120) }))
    }

    @Test fun aShelfThatCollapsesIsContentNotAScroll() {
        // Providers shrank (a section loaded empty); Media moved up with it. The anchor must keep following.
        val collapsed = listOf(Placed("g_PROVIDERS", -601, 900), Placed("g_MEDIA", 327, 1_276))
        assertFalse(ScrollMemory.scrolledByOther(back, collapsed))
    }

    @Test fun anItemWithoutAStringKeyThatGrowsIsContent() {
        // An item keyed by index (no string key) above the cards grew 96 px: the cards below all move by 96.
        val was = listOf(Placed(7, -90, 200)) + back.map { it.copy(offset = it.offset + 110) }
        val grown = listOf(Placed(7, -90, 296)) + back.map { it.copy(offset = it.offset + 206) }
        assertFalse(ScrollMemory.scrolledByOther(was, grown))
    }

    @Test fun rowsInsertedBetweenCardsAreContent() {
        val inserted = listOf(Placed("g_PROVIDERS", -601, 1_630), Placed("new", 1_057, 300), Placed("g_MEDIA", 1_357, 1_276))
        assertFalse(ScrollMemory.scrolledByOther(back, inserted))
    }

    @Test fun skeletonsReplacedByContentAreContent() {
        val loaded = listOf(Placed("a", 0, 400), Placed("b", 400, 400))
        assertFalse(ScrollMemory.scrolledByOther(listOf(Placed("sk0", 0, 187), Placed("sk1", 187, 187)), loaded))
    }

    @Test fun noChangeAndFirstLayoutAreNotScrolls() {
        assertFalse(ScrollMemory.scrolledByOther(back, back))
        assertFalse(ScrollMemory.scrolledByOther(null, back))
    }
}
