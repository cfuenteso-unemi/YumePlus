/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r52

import dev.asfakul.yumeiro.ui.components.ScrollMemory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/** r52 LEAK-SCROLL-1: kept list states (which hold their last layout) do not outlive the activity; positions do. */
class ScrollKeptLeakTest {
    @After fun tearDown() = ScrollMemory.clear()

    @Test fun destroyingTheHostDropsKeptStatesButKeepsPositions() {
        ScrollMemory.clear()
        ScrollMemory.hold("yumix", Any()); ScrollMemory.hold("music", Any())
        ScrollMemory.put("yumix", 7, 120)
        assertEquals(2, ScrollMemory.keptCount())
        ScrollMemory.onHostDestroyed()
        assertEquals("no state object survives the activity", 0, ScrollMemory.keptCount())
        val spot = ScrollMemory.get("yumix")
        assertNotNull("the page still knows where it was", spot)
        assertEquals(7, spot!!.index); assertEquals(120, spot.offset)
    }
}
