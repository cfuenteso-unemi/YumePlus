package dev.asfakul.yumeiro.ui.screens.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExploreSourceFilterTest {
    @Test
    fun mihonAndAniyomiShareOneFilter() {
        assertEquals("Mihon / Aniyomi", ExploreSourceFilter.label("Mihon"))
        assertEquals("Mihon / Aniyomi", ExploreSourceFilter.label("Aniyomi"))
    }

    @Test
    fun usesExtensionSourceNameInsteadOfInternalProviderId() {
        assertEquals("MangaDex", ExploreSourceFilter.displayName("  MangaDex  ", "mihon:691541826598362561"))
        assertEquals("mihon:691541826598362561", ExploreSourceFilter.displayName(" ", "mihon:691541826598362561"))
    }

    @Test
    fun catalogSearchMatchesNamesLanguagesAndEcosystems() {
        assertTrue(ExploreSourceFilter.matches("mangadex", "MangaDex", "es", "Mihon / Aniyomi"))
        assertTrue(ExploreSourceFilter.matches("es", "MangaDex", "es", "Mihon / Aniyomi"))
        assertTrue(ExploreSourceFilter.matches("aniyomi", "MangaDex", "es", "Mihon / Aniyomi"))
        assertFalse(ExploreSourceFilter.matches("id-123", "MangaDex", "es", "Mihon / Aniyomi"))
        assertTrue(ExploreSourceFilter.matches("", "MangaDex", "es", "Mihon / Aniyomi"))
    }

    @Test
    fun selectedFiltersIncludeOnlyMatchingSourceFamilies() {
        val selected = setOf("Mihon / Aniyomi", "CloudStream")

        assertTrue(ExploreSourceFilter.includes(selected, "Mihon"))
        assertTrue(ExploreSourceFilter.includes(selected, "Aniyomi"))
        assertTrue(ExploreSourceFilter.includes(selected, "CloudStream"))
        assertFalse(ExploreSourceFilter.includes(selected, "JavaScript"))
        assertTrue(ExploreSourceFilter.includes(emptySet(), "JavaScript"))
    }
}
