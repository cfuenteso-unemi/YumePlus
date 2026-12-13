/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * forkbycarl: Explore › Sources sections (recently used, pinned, by language), as in Chimahon.
 */
package dev.asfakul.yumeiro.fork

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExploreSourceSectionsTest {
    private data class S(val id: String, val lang: String, val name: String)

    private fun arrange(list: List<S>, pinned: Set<String> = emptySet(), recent: List<String> = emptyList(), preferred: String = "es") =
        ExploreSourceSections.arrange(list, { it.id }, { it.lang }, { it.name }, pinned, recent, preferred)

    private val all = listOf(
        S("MANGA|a", "es", "Aedex"), S("MANGA|b", "en", "Batoto"), S("MANGA|c", "es", "Casa"),
        S("MANGA|d", "all", "Dex"), S("MANGA|e", "pt-BR", "Escala"),
    )

    @Test
    fun recentAndPinnedComeFirstThenLanguagesWithThePhoneLanguageFirstAndVariousLast() {
        val sections = arrange(all, pinned = setOf("MANGA|c"), recent = listOf("MANGA|b", "MANGA|x"))
        assertEquals(listOf("recent", "pinned", "lang:es", "lang:en", "lang:pt-br", "lang:multi"), sections.map { it.key })
        assertEquals(listOf("Batoto"), sections[0].items.map { it.name })
        assertEquals(listOf("Casa"), sections[1].items.map { it.name })
        // a pinned source leaves its language group; a recent one stays in it (Chimahon shows both)
        assertEquals(listOf("Aedex"), sections[2].items.map { it.name })
        assertEquals(listOf("Batoto"), sections[3].items.map { it.name })
        assertEquals("Varios", sections.last().title)
    }

    @Test
    fun recentShowsAtMostThreeNewestFirst() {
        val sections = arrange(all, recent = listOf("MANGA|e", "MANGA|d", "MANGA|c", "MANGA|b"))
        assertEquals(listOf("Escala", "Dex", "Casa"), sections.first().items.map { it.name })
    }

    @Test
    fun pushRecentMovesToFrontAndCaps() {
        assertEquals(listOf("b", "a", "c"), ExploreSourceSections.pushRecent(listOf("a", "b", "c"), "b"))
        assertEquals(8, ExploreSourceSections.pushRecent((1..20).map { "$it" }, "x").size)
        assertEquals(setOf("a"), ExploreSourceSections.togglePin(setOf("a", "b"), "b"))
        assertEquals(setOf("a", "b"), ExploreSourceSections.togglePin(setOf("a"), "b"))
    }

    @Test
    fun languageKeysAcceptCodesAndNames() {
        assertEquals("es", ExploreSourceSections.languageKey("ES"))
        assertEquals("es", ExploreSourceSections.languageKey("Español"))
        assertEquals("en", ExploreSourceSections.languageKey("English"))
        assertEquals("pt-br", ExploreSourceSections.languageKey("pt_BR"))
        assertEquals("multi", ExploreSourceSections.languageKey("all"))
        assertEquals("Español", ExploreSourceSections.languageName("es"))
        assertEquals("\uD83C\uDDEA\uD83C\uDDF8", ExploreSourceSections.flag("es"))
        assertTrue(ExploreSourceSections.flag("multi").isEmpty())
    }
}
