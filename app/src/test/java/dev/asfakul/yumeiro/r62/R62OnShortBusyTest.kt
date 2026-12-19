/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r62

import dev.asfakul.yumeiro.sources.drama.DramaSeries
import dev.asfakul.yumeiro.sources.drama.GateLane
import dev.asfakul.yumeiro.sources.drama.OnShortCatalog
import dev.asfakul.yumeiro.sources.drama.OnShortGate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * r62: onshort.net answered HTTP 503 for minutes (2.7.1 diagnostics on a Galaxy A35 and a Pixel 6a, just before both
 * deaths). Retries must not pile up: a host-wide breaker, and an abandoned lookup stops.
 */
class R62OnShortBusyTest {
    private val clock = AtomicLong(1_000_000L)
    private fun gate() = OnShortGate(minGapMs = 0, backoffMs = { 0L }, now = { clock.get() }, breaker = OnShortGate.Breaker(after = 8, openMs = 20_000L))

    @Test fun aBusyHostOpensTheBreakerAndFeedCallsStopHittingIt() = runBlocking {
        val g = gate()
        val hits = AtomicInteger()
        repeat(2) { g.call("u") { hits.incrementAndGet(); 503 to "busy" } } // 2 x 4 tries
        assertEquals(8, hits.get())
        assertTrue(g.breakerOpen())
        // 50 more shelf / prefetch calls while it is open: no network at all.
        repeat(50) { assertEquals(503, g.call("u") { hits.incrementAndGet(); 503 to "busy" }.first) }
        assertEquals(8, hits.get())
        assertEquals(50, g.shortCircuited.get())
        // A call the user waits on still gets exactly one try.
        withContext(GateLane(GateLane.INTERACTIVE)) { g.call("u") { hits.incrementAndGet(); 503 to "busy" } }
        assertEquals(9, hits.get())
    }

    @Test fun theBreakerClosesAfterItsTimeAndOnARealAnswer() = runBlocking {
        val g = gate()
        repeat(2) { g.call("u") { 503 to "busy" } }
        assertTrue(g.breakerOpen())
        clock.addAndGet(20_001L)
        val hits = AtomicInteger()
        assertEquals(200, g.call("u") { hits.incrementAndGet(); 200 to "ok" }.first)
        assertEquals(1, hits.get())
        assertTrue(!g.breakerOpen())
    }

    @Test fun theBreakerStaysOpenLongerWhileTheHostStaysBusy() = runBlocking {
        val g = gate()
        repeat(2) { g.call("u") { 503 to "busy" } }
        clock.addAndGet(20_001L)
        repeat(2) { g.call("u") { 503 to "busy" } } // busy again right after: open 40 s now
        clock.addAndGet(39_000L)
        assertTrue(g.breakerOpen())
    }

    /** Ten minutes of 503s with a screen asking every 5 s: bounded host calls (before: 4 per ask, ~480). */
    @Test fun tenMinutesOfBusyAnswersStayBounded() = runBlocking {
        val g = gate()
        val hits = AtomicInteger()
        repeat(120) { g.call("u") { hits.incrementAndGet(); 503 to "busy" }; clock.addAndGet(5_000L) }
        assertTrue("host calls ${hits.get()}", hits.get() <= 60)
    }

    @Test fun anAbandonedEpisodeLookupStopsRetrying() = runBlocking {
        val hits = AtomicInteger()
        val cat = OnShortCatalog(
            fetch = { _, _ -> hits.incrementAndGet(); delay(20); 503 to "busy" },
            gate = OnShortGate(minGapMs = 0, backoffMs = { 50L }, breaker = OnShortGate.Breaker(after = 10_000)),
            post = { _, _, _ -> hits.incrementAndGet(); 503 to "busy" },
        )
        val series = DramaSeries("A", "https://onshort.net/a/", null, null, "X", 5, null,
            hints = mapOf("runtime" to "https://onshort.net/wp-json/rt", "post" to "7", "endpoint" to "https://onshort.net/wp-json/ep"))
        val job = launch(Dispatchers.Default) { runCatching { cat.streams(series, 1) } }
        delay(150)
        job.cancel(); job.join()
        val atCancel = hits.get()
        delay(600)
        assertTrue("calls after the screen left: ${hits.get() - atCancel}", hits.get() - atCancel <= 1)
    }
}
