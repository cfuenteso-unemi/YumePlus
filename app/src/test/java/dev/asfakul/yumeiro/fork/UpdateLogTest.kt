package dev.asfakul.yumeiro.fork

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** forkbycarl UPD-LOG: the summary counts only titles really asked to their source; the log says why. */
class UpdateLogTest {
    @Test fun skippedTitlesAreNotCountedAsChecked() {
        val m = UpdateProgress.completionMessage(0, 293, 0, 293)
        assertTrue(m, m.startsWith("Se revisaron 0 de 293 títulos"))
        assertTrue(m, m.contains("293 sin revisar"))
    }

    @Test fun aFullRunSaysOnlyTheCount() {
        val m = UpdateProgress.completionMessage(2, 10, 10, 0)
        assertTrue(m, m.startsWith("Se revisaron 10 títulos · se encontraron 2 errores"))
    }

    @Test fun startAndEndLinesCarryTheCounts() {
        assertEquals(
            "=== INICIO (manual) · en biblioteca: 700 · tras categorías excluidas: 450 · a revisar tras «Omitir»: 293",
            UpdateLog.startLine(UpdateLog.trigger(manual = true), 700, 450, 293),
        )
        assertTrue(UpdateLog.endLine(61, 293, 280, 5, 8, 3).contains("revisados: 280 · errores: 5 · omitidos: 8"))
        assertEquals("automática", UpdateLog.trigger(manual = false))
    }
}
