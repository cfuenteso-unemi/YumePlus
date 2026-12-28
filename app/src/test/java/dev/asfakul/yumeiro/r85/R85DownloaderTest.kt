/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.download

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Item 85: the download queue (D5-D8), the retry policy (D1/D3) and the in-chunk resume record (D2). */
class R85DownloaderTest {
    private suspend fun settle() = repeat(20) { yield() }

    /** D5: limit 3, 5 queued: exactly 3 run, the others wait in order; each end lets the next one in. */
    @Test fun threeRunFiveQueuedAndEachEndStartsTheNext() = runBlocking {
        val slots = DownloadSlots(MutableStateFlow(3))
        val ends = (1..5).associate { "d$it" to CompletableDeferred<Unit>() }
        val jobs = ends.map { (id, end) -> launch { slots.acquire(id); try { end.await() } finally { slots.release(id) } } }
        settle()
        assertEquals(setOf("d1", "d2", "d3"), slots.runningNow())
        assertEquals(listOf("d4", "d5"), slots.waitingNow())
        ends.getValue("d2").complete(Unit); settle()
        assertEquals(setOf("d1", "d3", "d4"), slots.runningNow())
        ends.values.forEach { it.complete(Unit) }; jobs.forEach { it.join() }
        assertEquals(0, slots.active.value)
    }

    /** D6: 1 → 3 while running applies at once, with no restart. */
    @Test fun raisingTheLimitStartsWaitersAtOnce() = runBlocking {
        val limit = MutableStateFlow(1)
        val slots = DownloadSlots(limit)
        val hold = CompletableDeferred<Unit>()
        val jobs = (1..3).map { i -> launch { slots.acquire("d$i"); try { hold.await() } finally { slots.release("d$i") } } }
        settle()
        assertEquals(1, slots.active.value)
        limit.value = 3; settle()
        assertEquals(3, slots.active.value)
        hold.complete(Unit); jobs.forEach { it.join() }
    }

    /** D7: a cancelled running download gives its place back, and a cancelled waiter takes none. */
    @Test fun cancelGivesThePlaceBack() = runBlocking {
        val slots = DownloadSlots(MutableStateFlow(1))
        val forever = CompletableDeferred<Unit>()
        val a = launch { slots.acquire("a"); try { forever.await() } finally { slots.release("a") } }
        settle()
        val b = launch { slots.acquire("b"); try { forever.await() } finally { slots.release("b") } }
        val c = launch { slots.acquire("c"); try { forever.await() } finally { slots.release("c") } }
        settle()
        b.cancelAndJoin(); settle()
        assertEquals(listOf("c"), slots.waitingNow())
        a.cancelAndJoin(); settle()
        assertEquals(setOf("c"), slots.runningNow())
        c.cancelAndJoin()
        assertEquals(0, slots.active.value)
        assertTrue(slots.waitingNow().isEmpty())
    }

    /** D8: 100 failing / cancelled downloads leave no place taken. */
    @Test fun aHundredFailuresLeakNothing() = runBlocking {
        val slots = DownloadSlots(MutableStateFlow(3))
        val jobs = (1..100).map { i ->
            async {
                runCatching {
                    slots.acquire("f$i")
                    try { yield(); if (i % 2 == 0) error("fail $i") } finally { slots.release("f$i") }
                }
            }
        }
        val cancel: List<Job> = (1..20).map { i -> launch { slots.acquire("x$i"); try { CompletableDeferred<Unit>().await() } finally { slots.release("x$i") } } }
        jobs.forEach { it.await() }
        cancel.forEach { it.cancelAndJoin() }
        assertEquals(0, slots.active.value)
        assertTrue(slots.waitingNow().isEmpty())
        withTimeout(1_000) { slots.acquire("after"); slots.release("after") }
    }

    /** D1/D3: back-off 1, 2, 4, 8, 16, then 30 s; ~23 min without a byte before a connection gives up. */
    @Test fun backOffAndWhatIsRetried() {
        assertEquals(listOf(1_000L, 2_000L, 4_000L, 8_000L, 16_000L, 30_000L, 30_000L), (1..7).map { DownloadRetry.backoffMs(it) })
        assertEquals(5_000L, DownloadRetry.backoffMs(1, 5_000L))
        assertEquals(30_000L, DownloadRetry.backoffMs(1, 600_000L))
        val total = (1 until DownloadRetry.MAX_IDLE_TRIES).sumOf { DownloadRetry.backoffMs(it) }
        assertTrue("rides out over 20 minutes offline: $total", total > 20 * 60_000L)
        listOf(408, 429, 500, 502, 503, 504).forEach { assertTrue("$it", DownloadRetry.transient(it)) }
        listOf(200, 206, 401, 403, 404, 410, 416).forEach { assertFalse("$it", DownloadRetry.transient(it)) }
        assertEquals(120_000L, DownloadRetry.retryAfterMs(" 120 "))
        assertNull(DownloadRetry.retryAfterMs("Wed, 21 Oct 2026 07:28:00 GMT"))
    }

    /** D2: the in-chunk record round-trips and ignores offsets outside their chunk or in a finished chunk. */
    @Test fun pieceMarksRoundTrip() {
        val dir = java.nio.file.Files.createTempDirectory("r85").toFile()
        try {
            val f = File(dir, "x.part.pieces")
            val ranges = listOf(0L..99L, 100L..199L, 200L..299L)
            PieceMarks.write(f, mapOf(0 to 40L, 1 to 150L, 2 to 999L))
            assertEquals(mapOf(1 to 150L), PieceMarks.read(f, ranges, done = setOf(0)))
            assertEquals(mapOf(0 to 40L, 1 to 150L), PieceMarks.read(f, ranges, done = emptySet()))
            f.writeText("junk\n1:\n:5\n")
            assertTrue(PieceMarks.read(f, ranges, emptySet()).isEmpty())
            assertTrue(PieceMarks.read(File(dir, "none"), ranges, emptySet()).isEmpty())
        } finally { dir.deleteRecursively() }
    }

    /** D13: a finished part that does not match its size record fails the check; no record, no check. */
    @Test fun sizeCheck() {
        val dir = java.nio.file.Files.createTempDirectory("r85s").toFile()
        try {
            val part = File(dir, "x.mp4.part").apply { writeBytes(ByteArray(100)) }
            SizeCheck.verify(part)
            File(dir, "x.mp4.part.size").writeText("100")
            SizeCheck.verify(part)
            File(dir, "x.mp4.part.size").writeText("120")
            val e = runCatching { SizeCheck.verify(part) }.exceptionOrNull()
            assertTrue("$e", e is SizeMismatch && e.got == 100L && e.expected == 120L)
            assertTrue(DownloadRetry.stopsAtOnce(SizeMismatch(1, 2)))
            assertTrue("the part is kept", part.exists())
        } finally { dir.deleteRecursively() }
    }

    /** D13 message: sizes that round to the same text are shown in exact bytes. */
    @Test fun mismatchMessageNeverReadsTheSameSizeTwice() {
        val (a, b) = mismatchSizes(50_331_648L, 50_331_649L)
        assertTrue("$a vs $b", a != b)
        assertEquals("48 MB" to "96 MB", mismatchSizes(50_331_648L, 100_663_296L))
    }
}
