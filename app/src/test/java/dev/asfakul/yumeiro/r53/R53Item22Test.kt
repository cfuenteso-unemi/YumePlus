/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r53

import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.ui.screens.library.LibrarySearch
import dev.asfakul.yumeiro.ui.screens.library.MyListOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** r53 item 22: one library search rule (Video My List, Library Video tab, Manga, Novels). */
class R53Item22Test {
    @Test fun punctuationCaseAndAccentsAreIgnored() {
        assertTrue(LibrarySearch.matches("Re:Zero kara Hajimeru Isekai Seikatsu", "re zero"))
        assertTrue(LibrarySearch.matches("Re:Zero kara Hajimeru Isekai Seikatsu", "rezero"))
        assertTrue(LibrarySearch.matches("Pokémon Horizons", "pokemon"))
        assertTrue(LibrarySearch.matches("Kimetsu no Yaiba", "kimetsu yaiba"))
        assertTrue(LibrarySearch.matches("Spy×Family", "spy family"))
        assertFalse(LibrarySearch.matches("Kimetsu no Yaiba", "one piece"))
        assertTrue("a blank query keeps everything", LibrarySearch.matches("Anything", "  "))
    }

    @Test fun filterKeepsOrderAndOnlyMatches() {
        val names = listOf("One Piece", "Re:Zero", "One Punch Man")
        assertEquals(listOf("One Piece", "One Punch Man"), LibrarySearch.filter(names, "one") { it })
        assertEquals(names, LibrarySearch.filter(names, "") { it })
    }

    @Test fun myListUsesTheSameRule() {
        val a = OnlineBookmarks.Bookmark("A", "u1", "Re:Zero", null, emptyMap(), null, OnlineBookmarks.Status.PLAN, 0L)
        val b = OnlineBookmarks.Bookmark("A", "u2", "Signal", null, emptyMap(), null, OnlineBookmarks.Status.PLAN, 0L)
        val r = MyListOrder.apply(listOf(a, b), "re zero", null, false, MyListOrder.Sort.TITLE, false, emptyMap(), emptyMap())
        assertEquals(listOf(a), r)
    }
}
