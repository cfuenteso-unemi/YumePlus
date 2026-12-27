/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r65 item 16 (22-Dec list): switching a Yumix card off in Settings › Layout › Yumix cards must also hide the
 * shelf that card stands for on Home. Before the fix the Genres grid, the Streaming service tiles and the
 * If you like row stayed on Home with their cards switched off.
 */
class YumixCardShelvesTest {
    private val all = Discover.Section.entries

    @Test fun nothingHiddenKeepsEveryShelf() {
        all.forEach { s -> assertEquals(Discover.shelves(s), Discover.shelves(s, emptySet())) }
    }

    @Test fun genresOffHidesEveryGenreGrid() {
        all.forEach { s ->
            val left = Discover.shelves(s, setOf(YumixDeck.Card.GENRES))
            assertTrue(s.name, left.none { it is Discover.Genres })
            assertEquals(Discover.shelves(s).count { it !is Discover.Genres }, left.size)
        }
    }

    @Test fun servicesOffHidesServiceTiles() {
        all.forEach { s -> assertTrue(Discover.shelves(s, setOf(YumixDeck.Card.SERVICES)).none { it is Discover.Services }) }
    }

    @Test fun ifYouLikeOffHidesItsRow() {
        all.forEach { s -> assertTrue(Discover.shelves(s, setOf(YumixDeck.Card.IF_YOU_LIKE)).none { it is Discover.IfYouLike }) }
    }

    @Test fun otherCardsLeaveShelvesAlone() {
        val other = setOf(YumixDeck.Card.COMING_UP, YumixDeck.Card.LAST_WATCHED, YumixDeck.Card.RANDOM_FOR_YOU)
        all.forEach { s -> assertEquals(Discover.shelves(s), Discover.shelves(s, other)) }
    }
}
