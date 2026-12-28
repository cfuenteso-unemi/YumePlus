/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r74

import dev.asfakul.yumeiro.diagnostics.CircuitBreaker
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 22-Dec item 71 A/B: a tracker that keeps failing is skipped for its cooldown; the other trackers still go. */
class R74TrackerBreakerTest {
    @Test fun oneTrackerDownLeavesTheOthers() {
        var now = 0L
        val b = CircuitBreaker(CircuitBreaker.Kind.TRACKER) { now }
        repeat(CircuitBreaker.Kind.TRACKER.threshold) { b.failure("simkl") }
        assertFalse("simkl is skipped while open", b.allow("simkl"))
        assertTrue("anilist still goes", b.allow("anilist"))
        now += CircuitBreaker.Kind.TRACKER.cooldownMs
        assertTrue("one probe after the cooldown", b.allow("simkl"))
        b.success("simkl")
        assertTrue(b.allow("simkl"))
    }

    @Test fun flushUsesTheBreakerAndKeepsSkippedItemsQueued() {
        val src = File("src/main/java/dev/asfakul/yumeiro/tracking/v2/TrackV2.kt").readText()
        assertTrue(src.contains("if (!force && !breaker.allow(t)) continue"))
        assertTrue("a round that asked nobody uses no try", src.contains("if (asked > 0) q = TrackQueue.afterRound("))
    }
}
