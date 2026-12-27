/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r65

import dev.asfakul.yumeiro.intel.Discovery
import dev.asfakul.yumeiro.sources.hub.HubDiscover
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 22-Dec item 15: a tracked-list poster finds its catalog title page by name and year. */
class CatalogByNameTest {
    private fun item(title: String, year: Int?, anime: Boolean = false, id: Long = 1) =
        HubDiscover.Item(title, "tv", id, null, year, null, null, null, if (anime) listOf("Animation") else emptyList(), anime)

    @Test fun sameNameNearestYear() {
        val items = listOf(item("Dune", 1984, id = 1), item("Dune", 2021, id = 2), item("Dune: Part Two", 2024, id = 3))
        assertEquals(2L, Discovery.pickByName(items, "dune", 2021, animeOnly = false)?.id)
        assertEquals(1L, Discovery.pickByName(items, "Dune", null, animeOnly = false)?.id)
        assertNull("two years off is another title", Discovery.pickByName(items, "Dune", 2019, animeOnly = false))
    }

    @Test fun animeOnlyKeepsAnimation() {
        val items = listOf(item("Monster", 2004, anime = false, id = 1), item("Monster", 2004, anime = true, id = 2))
        assertEquals(2L, Discovery.pickByName(items, "Monster", 2004, animeOnly = true)?.id)
        assertNull(Discovery.pickByName(listOf(item("Other", 2004, anime = true)), "Monster", 2004, animeOnly = true))
    }
}
