/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r48

import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.diagnostics.CrashLog
import dev.asfakul.yumeiro.diagnostics.DiagLog
import dev.asfakul.yumeiro.diagnostics.DiagNetwork
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** r48 item 30: the diagnostics log (categories, privacy, throttling, storage, crash-report tail). */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [36])
class DiagLogTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test fun keepsNoSecretsAndCutsUrls() {
        assertEquals("https://api.example.com/v1…", DiagLog.shortUrl("https://api.example.com/v1/users/42?token=abc#x"))
        assertEquals("cdn.example.org", DiagLog.shortUrl("cdn.example.org"))
        val c = DiagLog.clean("GET https://h.example/p?key=SECRET by me@mail.com\nnext token=abc", 300)
        assertFalse(c, c.contains("SECRET") || c.contains("me@mail.com") || c.contains("abc") || c.contains('\n'))
    }

    @Test fun throttlesRepeatsAndKeepsTheLatest() {
        DiagLog.clear(ctx)
        val t = 1_000_000L
        DiagLog.log(DiagLog.Cat.NETWORK, "h", "fail", key = "h|x", at = t)
        DiagLog.log(DiagLog.Cat.NETWORK, "h", "fail", key = "h|x", at = t + 5_000)
        DiagLog.log(DiagLog.Cat.NETWORK, "h", "fail", key = "h|x", at = t + 31_000)
        DiagLog.log(DiagLog.Cat.UI, "message", "Couldn't open", at = t + 32_000)
        assertEquals(3, DiagLog.events().size)
        assertEquals(mapOf(DiagLog.Cat.NETWORK to 2, DiagLog.Cat.UI to 1), DiagLog.counts(DiagLog.events()))
        repeat(DiagLog.KEEP + 20) { DiagLog.log(DiagLog.Cat.LIFECYCLE, "app", "e$it") }
        assertEquals(DiagLog.KEEP, DiagLog.events().size)
        assertEquals("e${DiagLog.KEEP + 19}", DiagLog.events().last().msg)
        assertTrue(DiagLog.tail(3).lines().size == 3 && DiagLog.tail(3).contains("LIFECYCLE"))
    }

    @Test fun storedLinesRoundTripAndBadLinesAreSkipped() {
        val e = DiagLog.Event(5L, DiagLog.Cat.STORAGE, "saved file", "recovered from backup")
        assertEquals(e, DiagLog.decode(DiagLog.encode(e)))
        assertNull(DiagLog.decode("{not json"))
        assertNull(DiagLog.decode("""{"t":1,"c":"NOPE","w":"","m":""}"""))
    }

    @Test fun installReadsEarlierRunsAndCrashReportsEndWithEvents() {
        DiagLog.clear(ctx)
        val dir = File(ctx.filesDir, "diag").apply { mkdirs() }
        Thread.sleep(200)
        DiagLog.forgetInstall() // the app (or an earlier test) already installed this same file in this JVM
        File(dir, "events.jsonl").writeText(DiagLog.encode(DiagLog.Event(1L, DiagLog.Cat.FREEZE, "main thread", "not responding for 3000 ms")) + "\nbroken\n")
        DiagLog.install(ctx)
        val until = System.currentTimeMillis() + 5_000
        while (DiagLog.events().none { it.cat == DiagLog.Cat.FREEZE } && System.currentTimeMillis() < until) Thread.sleep(20)
        assertTrue(DiagLog.events().any { it.cat == DiagLog.Cat.FREEZE })
        val f = CrashLog.write(File(ctx.filesDir, "crash-test"), "Handled", "test", RuntimeException("boom"))
        val text = f.readText()
        assertTrue(text, text.contains("Recent events (diagnostics log)") && text.contains("not responding for 3000 ms"))
    }

    @Test fun networkOutcomes() {
        assertNull(DiagNetwork.outcome(200, 300))
        assertNull(DiagNetwork.outcome(404, 300))
        assertEquals("refused (HTTP 403)", DiagNetwork.outcome(403, 10))
        assertEquals("server error (HTTP 503)", DiagNetwork.outcome(503, 10))
        assertEquals("slow (12 s, HTTP 200)", DiagNetwork.outcome(200, 12_400))
    }
}
