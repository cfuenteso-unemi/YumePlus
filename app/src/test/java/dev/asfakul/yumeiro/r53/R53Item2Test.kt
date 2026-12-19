/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r53

import dev.asfakul.yumeiro.ui.navigation.NavPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** r53 item 2: a tab switched off the bar is not a swipe page; a shortcut may still open it. */
class R53Item2Test {
    private val pages = listOf("music", "library", "videos", "reading")
    private val tabs = listOf("music", "library")

    @Test fun aSwipeOntoAPageOffTheBarGoesBackToTheLastTab() {
        assertEquals(1, NavPrefs.hiddenPageBack(pages, tabs, 2, asked = null))
        assertEquals(1, NavPrefs.hiddenPageBack(pages, tabs, 3, asked = "music"))
    }

    @Test fun barTabsAndShortcutTargetsStay() {
        assertNull(NavPrefs.hiddenPageBack(pages, tabs, 0, asked = null))
        assertNull(NavPrefs.hiddenPageBack(pages, tabs, 1, asked = null))
        assertNull("a Home / bar shortcut opened it", NavPrefs.hiddenPageBack(pages, tabs, 2, asked = "videos"))
        assertNull("no tabs at all: nothing to go back to", NavPrefs.hiddenPageBack(pages, emptyList(), 2, asked = null))
        assertNull(NavPrefs.hiddenPageBack(pages, tabs, 9, asked = null))
    }
}
