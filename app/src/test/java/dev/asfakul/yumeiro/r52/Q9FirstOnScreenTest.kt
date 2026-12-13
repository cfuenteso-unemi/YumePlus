/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r52

import dev.asfakul.yumeiro.ui.components.ScrollMemory
import org.junit.Assert.assertEquals
import org.junit.Test

/** Q9 (r52): the item that reaches the top edge is the one on screen, not an item laid out above it. */
class Q9FirstOnScreenTest {
    @Test fun anItemThatEndedAboveTheTopIsSkipped() {
        // Run 49023897139 (api36): tg_chats@-715+683 (ends at -32), then cw_head@0+56.
        assertEquals(1, ScrollMemory.firstOnScreen(listOf(-715 + 683, 0 + 56, 88 + 473)))
    }

    @Test fun aListAtTheTopUsesItsFirstItem() {
        assertEquals(0, ScrollMemory.firstOnScreen(listOf(56, 561)))
        assertEquals(0, ScrollMemory.firstOnScreen(listOf(-10 + 56, 561))) // partly scrolled first item
    }

    @Test fun anEmptyLayoutGivesTheFirstSlot() {
        assertEquals(0, ScrollMemory.firstOnScreen(emptyList()))
    }
}
