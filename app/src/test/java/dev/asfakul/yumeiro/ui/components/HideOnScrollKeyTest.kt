/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r33 item 29 (TV run 47289359732): Back from Stream Details showed the hidden category chips again and the
 * feed moved 48 dp down. A chip bar state kept across navigation only shows the bar for a new category.
 */
class HideOnScrollKeyTest {
    @Test fun comingBackWithTheSameCategoryKeepsTheBarAsItWas() {
        val s = HideOnScrollState()
        assertTrue("the first composition counts as new", s.keyChanged(null, true))
        assertFalse("the page came back with the same category", s.keyChanged(null, true))
        assertTrue("a new category shows the bar", s.keyChanged("Drama", true))
        assertFalse(s.keyChanged("Drama", true))
        assertTrue("switching the bar on again shows it", s.keyChanged("Drama", false))
    }

    /**
     * r77 (TV run 52050696238): coming back, the chips are empty for the first frames, so the bar measures 0 px.
     * Clamping to that height showed the bar again when the chips returned (feed pushed 96 px down).
     */
    @Test fun anEmptyLayoutOnTheWayBackKeepsTheBarHidden() {
        val s = HideOnScrollState()
        s.resized(96)
        s.consume(-200f)
        assertTrue("scrolled down: hidden", s.hidden)
        s.resized(0) // chips produced again: empty for a frame
        s.resized(96) // chips are back
        assertTrue("still hidden after the empty frame", s.hidden)
        assertEquals(-96f, s.offsetPx, 0.01f)
    }

    @Test fun aHalfHiddenBarKeepsItsFractionAcrossAHeightChange() {
        val s = HideOnScrollState()
        s.resized(100)
        s.consume(-50f)
        s.resized(0)
        s.resized(200)
        assertEquals(-100f, s.offsetPx, 0.01f)
    }

    @Test fun showWhileEmptyIsKeptWhenTheChipsReturn() {
        val s = HideOnScrollState()
        s.resized(96)
        s.consume(-96f)
        s.resized(0)
        s.show() // a new category while the chips are empty
        s.resized(96)
        assertFalse("shown, as asked", s.hidden)
        assertEquals(0f, s.offsetPx, 0.01f)
    }
}
