/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r74

import dev.asfakul.yumeiro.diagnostics.FeatureContainment
import dev.asfakul.yumeiro.diagnostics.StartupGuard
import dev.asfakul.yumeiro.metrics.CrashStreak
import dev.asfakul.yumeiro.metrics.HealthWindow
import org.junit.Assert.assertEquals
import org.junit.Test

/** 22-Dec item 74: the rules moved to :core-metrics give the same answers the app gave before the move. */
class R74CoreMetricsTest {
    private val w = FeatureContainment.WINDOW_MS
    private val now = 100 * w

    @Test fun windowCountsOnlyTheLastWindow() {
        val at = listOf(now - w - 1, now - w, now - w + 1, now - 1, now, now + 5)
        assertEquals(3, HealthWindow.count(at, now, w))
    }

    @Test fun levelsMatchTheFeatureHealthCard() {
        assertEquals(FeatureContainment.Health.HEALTHY, FeatureContainment.healthOf(emptyList(), now))
        assertEquals(FeatureContainment.Health.HEALTHY, FeatureContainment.healthOf(listOf(now - w - 1), now))
        assertEquals(FeatureContainment.Health.DEGRADED, FeatureContainment.healthOf(listOf(now - 1), now))
        assertEquals(FeatureContainment.Health.DEGRADED, FeatureContainment.healthOf(listOf(now - 1, now - 2), now))
        assertEquals(FeatureContainment.Health.FAILING, FeatureContainment.healthOf(listOf(now - 1, now - 2, now - 3), now))
        assertEquals(HealthWindow.Level.FAILING, HealthWindow.level(listOf(now, now, now), now, w, FeatureContainment.FAILING_AT))
    }

    @Test fun safeModeAfterThreeCrashedStarts() {
        assertEquals(1 to false, StartupGuard.next(0))
        assertEquals(2 to false, StartupGuard.next(1))
        assertEquals(3 to true, StartupGuard.next(2))
        assertEquals(CrashStreak.next(5, StartupGuard.SAFE_AFTER), StartupGuard.next(5))
    }
}
