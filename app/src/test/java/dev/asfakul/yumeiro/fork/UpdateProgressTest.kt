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
}
