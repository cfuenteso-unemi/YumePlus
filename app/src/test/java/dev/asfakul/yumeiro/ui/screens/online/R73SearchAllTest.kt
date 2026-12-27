/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** r73 item 56 (StreamLah #31): the text the title page's "Search all sources" searches for. */
class R73SearchAllTest {
    @Test fun query() {
        assertEquals("One Piece", searchAllQuery("One Piece"))
        assertEquals("edited, spaces tidied", "One Piece Film Red", searchAllQuery("  One  Piece\tFilm Red "))
        assertNull(searchAllQuery("   "))
        assertNull(searchAllQuery(""))
    }

    @org.junit.Test
    fun theKeyboardCannotWipeTheTitleAsItOpens() {
        assertEquals(true, keepSeedOnWipe("R73 Wide Title", "R73 Wide Title", "", touched = false, sinceOpenMs = 400))
        assertEquals("after typing, clearing is the person's choice", false, keepSeedOnWipe("R73 Wide Title", "R73 Wide Title", "", touched = true, sinceOpenMs = 400))
        assertEquals("one letter deleted is kept", false, keepSeedOnWipe("R73 Wide Title", "R73 Wide Title", "R73 Wide Titl", touched = false, sinceOpenMs = 400))
        assertEquals("later, select-all + delete works", false, keepSeedOnWipe("R73 Wide Title", "R73 Wide Title", "", touched = false, sinceOpenMs = 5_000))
        assertEquals("no title, nothing to keep", false, keepSeedOnWipe("", "", "", touched = false, sinceOpenMs = 400))
    }
}
