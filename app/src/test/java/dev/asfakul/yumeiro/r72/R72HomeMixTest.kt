/*
 * Copyright (C) 2026 Yumeiro contributors.
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 */
package dev.asfakul.yumeiro.r72

import dev.asfakul.yumeiro.online.HomeMix
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.online.OnlineRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 22-Dec item 35 A: Home shelves mix in every allowed extension, one card per title, in a steady order. */
class R72HomeMixTest {
    private fun cat(n: String, type: String = "Movie") = OnlineItem(n, "catalog:movie:${n.hashCode()}", "Yumeiro", "https://p/$n.jpg", type = type)
    private fun ext(api: String, n: String, type: String? = "Movie") = OnlineItem(n, "https://$api/$n", api, "https://p/$api-$n.jpg", type = type)

    @Test fun shelvesKnowWhatTheyAskFor() {
        assertEquals(HomeMix.Spec(HomeMix.Intent.HOT, HomeMix.Kind.ANY), HomeMix.specOf("hot"))
        assertEquals(HomeMix.Spec(HomeMix.Intent.TOP, HomeMix.Kind.ANY), HomeMix.specOf("top_all"))
        assertEquals(HomeMix.Spec(HomeMix.Intent.HOT, HomeMix.Kind.ANIME), HomeMix.specOf("a_pop"))
        assertEquals(HomeMix.Spec(HomeMix.Intent.NEW, HomeMix.Kind.TV), HomeMix.specOf("t_new"))
        assertNull(HomeMix.specOf("services_all"))
    }

    @Test fun rowTitlesFitTheirIntentOnly() {
        assertTrue(HomeMix.rowFits("Trending Now", HomeMix.Intent.HOT))
        assertFalse(HomeMix.rowFits("Top Rated Movies", HomeMix.Intent.HOT))
        assertTrue(HomeMix.rowFits("Top Rated Movies", HomeMix.Intent.TOP))
        assertTrue(HomeMix.rowFits("Latest Episodes", HomeMix.Intent.NEW))
        assertFalse(HomeMix.rowFits("Action", HomeMix.Intent.HOT))
    }

    @Test fun mixFoldsDuplicatesTakesTurnsAndKeepsTheCatalogOrder() {
        val catalog = listOf(cat("Dune"), cat("Oppenheimer"), cat("Barbie"), cat("Wonka"))
        val homes = listOf(
            "A" to listOf(OnlineRow("A", "Trending", listOf(ext("A", "Dune (2021)"), ext("A", "Alien"), ext("A", "Heat")))),
            "B" to listOf(OnlineRow("B", "Popular", listOf(ext("B", "Alien"), ext("B", "Up"))), OnlineRow("B", "Top Rated", listOf(ext("B", "Seven")))),
        )
        val out = HomeMix.mix(catalog, homes, HomeMix.Spec(HomeMix.Intent.HOT, HomeMix.Kind.ANY))
        assertEquals(listOf("Dune", "Oppenheimer", "Alien", "Barbie", "Wonka", "Up", "Heat"), out.map { it.name })
        assertEquals("one Alien card, from the first extension", "A", out.single { it.name == "Alien" }.api)
        assertFalse("Top Rated is not hot", out.any { it.name == "Seven" })
        assertEquals(out, HomeMix.mix(catalog, homes, HomeMix.Spec(HomeMix.Intent.HOT, HomeMix.Kind.ANY)))
    }

    @Test fun kindAndAdultAreRespected() {
        val homes = listOf("A" to listOf(OnlineRow("A", "Popular", listOf(ext("A", "Naruto", "Anime"), ext("A", "Heat", "Movie"), ext("A", "Spicy", "NSFW")))))
        val anime = HomeMix.mix(emptyList(), homes, HomeMix.Spec(HomeMix.Intent.HOT, HomeMix.Kind.ANIME))
        assertEquals(listOf("Naruto"), anime.map { it.name })
        val any = HomeMix.mix(emptyList(), homes, HomeMix.Spec(HomeMix.Intent.HOT, HomeMix.Kind.ANY)) { _, t -> t == "NSFW" }
        assertEquals(listOf("Naruto", "Heat"), any.map { it.name })
    }

    @Test fun showVideosFromDecidesTheSources() {
        val all = listOf("A", "B", "C")
        assertEquals(listOf("B"), HomeMix.namesFor(all, "B", emptySet()))
        assertEquals(listOf("A", "C"), HomeMix.namesFor(all, null, setOf("A", "C")))
        assertEquals(all, HomeMix.namesFor(all, null, emptySet()))
        assertEquals(all, HomeMix.namesFor(all, "Gone", emptySet()))
    }
}
