/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r77

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.online.SourceHealthRules
import dev.asfakul.yumeiro.online.SourceStatusLog
import dev.asfakul.yumeiro.online.SourceStatusLog.Attempt
import dev.asfakul.yumeiro.online.SourceStatusLog.Health
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 22-Dec item 67: health classes, the 24 h rate, the summary counts, the daily down notice and the saved log. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class R67SourceStatusTest {
    private val c: Context = ApplicationProvider.getApplicationContext()
    private val now = 10 * SourceStatusLog.DAY_MS
    private fun at(minAgo: Long, ok: Boolean, ms: Long = 500) = Attempt(now - minAgo * 60_000, ok, ms)

    @After fun clean() = SourceStatusLog.resetForTests()

    @Test fun healthyDegradedDownUnknown() {
        assertEquals(Health.UNKNOWN, SourceHealthRules.summarize(emptyList(), false, now).health)
        assertEquals(Health.DOWN, SourceHealthRules.summarize(emptyList(), true, now).health)
        assertEquals(Health.HEALTHY, SourceHealthRules.summarize(List(5) { at(60L - it, true) }, false, now).health)
        // The last attempt failed: degraded, not down.
        assertEquals(Health.DEGRADED, SourceHealthRules.summarize(List(5) { at(60L - it, true) } + at(1, false), false, now).health)
        // Three failures in a row: down, since the first of them.
        val down = SourceHealthRules.summarize(listOf(at(90, true), at(30, false), at(20, false), at(10, false)), false, now)
        assertEquals(Health.DOWN, down.health)
        assertEquals(now - 30 * 60_000, down.downSince)
        // The breaker open: down even with a success last.
        assertEquals(Health.DOWN, SourceHealthRules.summarize(listOf(at(5, true)), true, now).health)
    }

    @Test fun twelveOfFifteenIsDegradedAndRetryMakesItHealthy() {
        // 12 of 15 in 24 h, the latest one failed (the spec's example).
        val pattern = "OOOOOFOOOFOOOOF"
        val list = pattern.mapIndexed { i, ch -> at(200L - i * 10, ch == 'O', 800) }
        val s = SourceHealthRules.summarize(list, false, now)
        assertEquals(15, s.total24)
        assertEquals(12, s.ok24)
        assertEquals(Health.DEGRADED, s.health)
        // Retry now works: healthy again.
        assertEquals(Health.HEALTHY, SourceHealthRules.summarize(list + at(1, true, 700), false, now).health)
        // Under 60% working stays degraded even when the latest worked.
        assertEquals(Health.DEGRADED, SourceHealthRules.summarize("FOFOFFO".mapIndexed { i, ch -> at(100L - i, ch == 'O') }, false, now).health)
        assertEquals(800L, SourceHealthRules.summarize(List(3) { at(10L - it, true, 800) }, false, now).avgMs)
    }

    @Test fun oldAttemptsLeaveTheDayRateAndTheLogIsCapped() {
        val s = SourceHealthRules.summarize(listOf(Attempt(now - 2 * SourceStatusLog.DAY_MS, false, 1), at(5, true)), false, now)
        assertEquals(1, s.total24)
        assertEquals(Health.HEALTHY, s.health)
        var l = emptyList<Attempt>()
        repeat(50) { l = SourceHealthRules.appended(l, at(it.toLong(), true)) }
        assertEquals(SourceStatusLog.MAX, l.size)
    }

    @Test fun totalsForTheHeader() {
        val sums = listOf(
            SourceHealthRules.summarize(listOf(at(1, true)), false, now),
            SourceHealthRules.summarize(listOf(at(1, true)), false, now),
            SourceHealthRules.summarize(listOf(at(2, true), at(1, false)), false, now),
            SourceHealthRules.summarize(emptyList(), true, now),
            SourceHealthRules.summarize(emptyList(), false, now),
        )
        assertEquals(SourceStatusLog.Totals(5, 2, 1, 1, 1), SourceHealthRules.totals(sums))
    }

    @Test fun oneDownNoticePerDayAfterADay() {
        val since = now - SourceStatusLog.DAY_MS - 60_000
        val list = listOf(Attempt(since, false, 1), Attempt(since + 1, false, 1), Attempt(since + 2, false, 1))
        val s = SourceHealthRules.summarize(list, false, now)
        val id = SourceHealthRules.noticeId("Alpha", s, now)
        assertNotNull(id)
        assertEquals("same id all day, so the inbox keeps one", id, SourceHealthRules.noticeId("Alpha", s, now + 60_000))
        assertTrue("a new id the next day", id != SourceHealthRules.noticeId("Alpha", s, now + SourceStatusLog.DAY_MS))
        assertNull("not before a day", SourceHealthRules.noticeId("Alpha", SourceHealthRules.summarize(list.map { it.copy(at = now - 60_000) }, false, now), now))
        assertNull("not when healthy", SourceHealthRules.noticeId("Alpha", SourceHealthRules.summarize(listOf(at(1, true)), false, now), now))
    }

    @Test fun recordResetNotifyAndSavedForm() {
        SourceStatusLog.init(c)
        SourceStatusLog.record("Beta", ok = true, ms = 300)
        SourceStatusLog.record("Beta", ok = false, ms = 900, error = "Timed out")
        assertEquals(2, SourceStatusLog.attempts("Beta").size)
        assertEquals(Health.DEGRADED, SourceStatusLog.summary("Beta", false).health)
        val back = SourceHealthRules.fromJson(SourceHealthRules.toJson(SourceStatusLog.attempts("Beta")))
        assertEquals(SourceStatusLog.attempts("Beta"), back)
        SourceStatusLog.reset("Beta")
        assertEquals(Health.UNKNOWN, SourceStatusLog.summary("Beta", false).health)
        SourceStatusLog.setNotify(c, "Beta", true)
        assertTrue("Beta" in SourceStatusLog.notify.value)
        SourceStatusLog.setNotify(c, "Beta", false)
        assertTrue("Beta" !in SourceStatusLog.notify.value)
    }
}
