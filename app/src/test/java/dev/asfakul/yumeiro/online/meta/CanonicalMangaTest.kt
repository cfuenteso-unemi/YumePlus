package dev.asfakul.yumeiro.online.meta

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class CanonicalMangaTest {
    @Test fun normalizedKeysAndSmallTypos() {
        assertEquals(MangaFacts.canonical("El \"Árbol\" de la Vida!"), MangaFacts.canonical("arbol en vida"))
        assertTrue(MangaFacts.equivalent("Cazador del otro Mundo", "CAZADOR de Otro Mundo!"))
        assertTrue(MangaFacts.equivalent("Los viajeros eternos", "Los viajers eternos"))
        assertFalse(MangaFacts.equivalent("Los viajeros eternos 2", "Los viajeros eternos 3"))
    }

    @Test fun catalogIsSharedIndependentlyOfSourceAndAuthor() = runBlocking {
        val cache = mutableMapOf<String, String>()
        var requests = 0
        suspend fun open(source: String, title: String): MangaFacts.Info {
            var result = MangaFacts.Info()
            MangaFacts.resolve(source, title, "", "es", MangaFacts.local(listOf("🔞 manhwa"), "", source),
                shared = true, readWork = cache::get, writeWork = { key, value -> cache[key] = value },
                read = { null }, save = {}, fetch = { _, _ ->
                    requests++
                    """{"Page":{"media":[{"title":{"romaji":"Cazador de Milfs de otro Mundo"},"format":"MANGA",
                       "countryOfOrigin":"KR","isAdult":true,"genres":["Fantasy"],"averageScore":78,
                       "status":"FINISHED","startDate":{"year":2020}}]}}"""
                }) { result = it }
            return result
        }
        val first = open("MangaOni", "Cazador de MIlfs de otro mundo")
        val second = open("Submanhwa", "Cazador de Milfs en otro Mundo")
        assertEquals(1, requests)
        assertEquals("AniList 7.8/10", second.score)
        assertEquals(first.genres, second.genres)
        assertEquals("Manhwa", second.type)
        assertEquals("18+", second.age)
        for (field in listOf("author", "chapters", "cover", "language")) {
            assertFalse(cache.values.any { it.contains("\"$field\"") })
        }
    }
}
