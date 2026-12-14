package dev.asfakul.yumeiro.fork

import org.junit.Assert.assertEquals
import org.junit.Test

class UpdateProgressTest {
    @Test
    fun countsEachFailedTitleOncePerKind() {
        val errors = UpdateErrorCounter()
        errors.add("manga", "title-1")
        errors.add("manga", "title-1")
        errors.add("anime", "title-1")

        assertEquals(2, errors.count())
    }

    @Test
    fun completionMessageReportsErrorCount() {
        assertEquals("No se encontraron errores", UpdateProgress.completionMessage(0))
        assertEquals("Se encontró 1 error", UpdateProgress.completionMessage(1))
        assertEquals("Se encontraron 4 errores", UpdateProgress.completionMessage(4))
    }

    @Test
    fun completionMessageSaysHowManyTitlesWereChecked() {
        assertEquals("Se revisaron 12 títulos · no se encontraron errores", UpdateProgress.completionMessage(0, 12))
        assertEquals("Se revisó 1 título · se encontró 1 error", UpdateProgress.completionMessage(1, 1))
        assert(UpdateProgress.completionMessage(0, 0).startsWith("No había títulos que revisar"))
    }

    @Test
    fun progressNotificationNamesTheActiveUpdateCategories() {
        assertEquals("Actualizando categoría de manga", UpdateProgress.categoryTitle(setOf("manga")))
        assertEquals("Actualizando categoría de novelas", UpdateProgress.categoryTitle(setOf("novel")))
        assertEquals("Actualizando categorías: manga, anime y novelas", UpdateProgress.categoryTitle(setOf("manga", "anime", "novel")))
    }

    @Test
    fun updateFailuresAreGroupedByKindInStableOrder() {
        val failures = listOf(
            UpdateFailures.Failure("novel", "n1", "Novel", "source", "timeout", 1),
            UpdateFailures.Failure("manga", "m1", "Manga", "source", "timeout", 2),
            UpdateFailures.Failure("anime", "a1", "Anime", "source", "timeout", 3),
            UpdateFailures.Failure("manga", "m2", "Manga 2", "source", "offline", 4),
        )

        assertEquals(
            listOf("manga", "anime", "novel"),
            UpdateFailures.byKind(failures).map { it.first },
        )
        assertEquals(listOf("m1", "m2"), UpdateFailures.byKind(failures).first().second.map { it.id })
    }
}
