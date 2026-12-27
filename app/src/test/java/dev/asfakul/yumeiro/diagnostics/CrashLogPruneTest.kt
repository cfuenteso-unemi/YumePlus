/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

/** Item 70: a new report survives pruning even when older reports carry a later file time (wall clock went back). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CrashLogPruneTest {
    @Test fun newReportIsNeverPruned() {
        val d = Files.createTempDirectory("crashlog").toFile()
        val future = System.currentTimeMillis() + 3_600_000L
        repeat(30) { i -> File(d, "crash-old$i.txt").apply { writeText("Kind: Crash\n"); setLastModified(future + i) } }
        val f = CrashLog.write(d, "Freeze", "test", CrashLog.MainThreadFrozen("frozen"))
        assertTrue("the report just written was deleted", f.exists())
        assertEquals(25, d.listFiles { x -> x.name.endsWith(".txt") }!!.size)
        d.deleteRecursively()
    }
}
