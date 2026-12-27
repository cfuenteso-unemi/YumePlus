/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r74

import dev.asfakul.yumeiro.diagnostics.Backoff
import dev.asfakul.yumeiro.diagnostics.CircuitBreaker
import dev.asfakul.yumeiro.diagnostics.CircuitBreaker.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 22-Dec item 71: closed → open after 3 → one probe after 30 s → closed on success, longer open on failure. */
class R74CircuitBreakerTest {
    private var now = 1_000_000L
    private val b = CircuitBreaker(CircuitBreaker.Kind.SOURCE_FETCH) { now }

    @Test fun opensAfterThreeFailuresInARow() {
        repeat(2) { b.failure("A") }
        assertTrue(b.allow("A"))
        b.failure("A")
        assertEquals(State.OPEN, b.state("A"))
        assertFalse("open fails fast", b.allow("A"))
        assertTrue("others unaffected", b.allow("B"))
    }

    @Test fun successInBetweenResetsTheCount() {
        b.failure("A"); b.failure("A"); b.success("A"); b.failure("A"); b.failure("A")
        assertEquals(State.CLOSED, b.state("A"))
    }

    @Test fun halfOpenLetsExactlyOneProbeAndSuccessCloses() {
        repeat(3) { b.failure("A") }
        now += 29_999
        assertFalse(b.allow("A"))
        now += 1
        assertTrue("the probe", b.allow("A"))
        assertFalse("only one probe", b.allow("A"))
        b.success("A")
        assertEquals(State.CLOSED, b.state("A"))
        assertTrue(b.allow("A"))
    }

    @Test fun failedProbeOpensLongerUpToTheMax() {
        repeat(3) { b.failure("A") }
        var cooldown = 30_000L
        repeat(6) {
            now += cooldown
            assertTrue(b.allow("A")); b.failure("A")
            cooldown = (cooldown * 2).coerceAtMost(CircuitBreaker.Kind.SOURCE_FETCH.maxCooldownMs)
            now += cooldown - 1
            assertFalse(b.allow("A"))
            now += 1
            assertTrue(b.allow("A")); b.failure("A")
            cooldown = (cooldown * 2).coerceAtMost(CircuitBreaker.Kind.SOURCE_FETCH.maxCooldownMs)
        }
        assertEquals(CircuitBreaker.Kind.SOURCE_FETCH.maxCooldownMs, b.snapshot("A").retryInMs)
    }

    @Test fun snapshotCountsFailureRateAndReset() {
        b.success("A"); b.failure("A"); b.failure("A"); b.success("A")
        val s = b.snapshot("A")
        assertEquals(0.5f, s.failureRate)
        repeat(3) { b.failure("A") }
        assertEquals(30_000L, b.snapshot("A").retryInMs)
        b.reset("A")
        assertEquals(State.CLOSED, b.state("A"))
    }

    @Test fun backoffDoublesToThirtySecondsWithMaxTries() {
        assertEquals(listOf(1_000L, 2_000L, 4_000L, 8_000L), (1..4).map { Backoff.delayMs(it, now = now) })
        assertNull("at most 5 tries", Backoff.delayMs(5, now = now))
        assertEquals(10_000L, Backoff.delayMs(1, "10", now))
        assertEquals(30_000L, Backoff.delayMs(2, "600", now))
        assertEquals(5_000L, Backoff.retryAfterMs("Thu, 01 Jan 1970 00:16:45 GMT", 1_000_000L))
    }
}
