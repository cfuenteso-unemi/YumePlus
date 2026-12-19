/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r62

import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.notify.AutoDownloadRules
import dev.asfakul.yumeiro.notify.AutoDownloadRules.Decision
import dev.asfakul.yumeiro.notify.EpisodeAlerts
import dev.asfakul.yumeiro.notify.EpisodeAlerts.Ep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.TimeZone

/** r62 item 11: the per-episode ledger behind new-episode alerts, and the auto-download rules. */
@RunWith(RobolectricTestRunner::class)
class R62EpisodeAlertsTest {
    private val t = "api|https://x/show"
    private fun eps(n: Int) = (1..n).map { Ep(EpisodeAlerts.episodeKey(t, "sub", 1, it, it - 1), it - 1) }
    private val day = 24 * 3_600_000L

    @Test fun keysUseNumbersWhenTheSourceHasThem() {
        assertEquals("$t|sub|s1e3", EpisodeAlerts.episodeKey(t, "sub", 1, 3, 9))
        assertEquals("$t|sub|i9", EpisodeAlerts.episodeKey(t, "sub", null, null, 9))
    }

    @Test fun firstCheckOnlyAnnouncesWhatTheCountGrew() {
        val p = EpisodeAlerts.plan(emptyMap(), "$t|", eps(12), 0, 1_000)
        assertTrue(p.fresh.isEmpty()); assertTrue(p.seededOnly)
        val q = EpisodeAlerts.plan(emptyMap(), "$t|", eps(12), 1, 1_000)
        assertEquals(listOf("$t|sub|s1e12"), q.toNotify.map { it.key })
    }

    @Test fun aKnownTitleAnnouncesEachNewEpisodeOnce() {
        val ledger = eps(12).associate { it.key to EpisodeAlerts.Entry(1_000) }.toMutableMap()
        val p = EpisodeAlerts.plan(ledger, "$t|", eps(13), 0, 2_000)
        assertEquals(listOf("$t|sub|s1e13"), p.toNotify.map { it.key })
        ledger[p.fresh.single().key] = EpisodeAlerts.Entry(2_000, notified = true)
        assertTrue(EpisodeAlerts.plan(ledger, "$t|", eps(13), 1, 3_000).toNotify.isEmpty())
    }

    @Test fun aRenumberedListIsNotAFloodOfAlerts() {
        val ledger = eps(12).associate { it.key to EpisodeAlerts.Entry(1_000) }
        val renamed = (1..12).map { Ep(EpisodeAlerts.episodeKey(t, "sub", 2, it, it - 1), it - 1) }
        assertTrue(EpisodeAlerts.plan(ledger, "$t|", renamed, 0, 2_000).toNotify.isEmpty())
    }

    @Test fun heldDownloadsAreRetriedForAWeek() {
        val k = eps(1).single()
        val ledger = mapOf(k.key to EpisodeAlerts.Entry(0, notified = true, waiting = true))
        assertEquals(1, EpisodeAlerts.plan(ledger, "$t|", listOf(k), 0, 6 * day).retryDownload.size)
        assertTrue(EpisodeAlerts.plan(ledger, "$t|", listOf(k), 0, 8 * day).retryDownload.isEmpty())
        val done = mapOf(k.key to EpisodeAlerts.Entry(0, notified = true, waiting = false, downloaded = true))
        assertTrue(EpisodeAlerts.plan(done, "$t|", listOf(k), 0, day).retryDownload.isEmpty())
    }

    @Test fun ledgerRoundTripsAndIsUtc() {
        val m = mapOf("a" to EpisodeAlerts.Entry(1_700_000_000_000, notified = true, lastSeenUtc = 1_700_000_500_000),
            "b" to EpisodeAlerts.Entry(5, downloaded = true, waiting = true))
        val before = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Dhaka")); val s1 = EpisodeAlerts.encode(m)
            TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles")); val s2 = EpisodeAlerts.encode(m)
            assertEquals(s1, s2)
            assertEquals(m, EpisodeAlerts.decode(s2))
        } finally { TimeZone.setDefault(before) }
    }

    @Test fun stillListedEpisodesAreNeverForgotten() {
        val c = ApplicationProvider.getApplicationContext<android.content.Context>()
        EpisodeAlerts.resetForTests(c)
        val k = eps(1).single().key
        EpisodeAlerts.record(c, listOf(k), notified = listOf(k), now = 0)
        EpisodeAlerts.record(c, listOf(k), now = EpisodeAlerts.KEEP_MS)
        EpisodeAlerts.record(c, listOf(k), now = EpisodeAlerts.KEEP_MS * 2)
        assertTrue(EpisodeAlerts.snapshot(c).getValue(k).notified)
        EpisodeAlerts.record(c, emptyList(), now = EpisodeAlerts.KEEP_MS * 4)
        assertFalse(k in EpisodeAlerts.snapshot(c))
        EpisodeAlerts.resetForTests(c)
    }

    @Test fun autoDownloadRules() {
        val on = AutoDownloadRules.Rules(enabled = true, wifiOnly = true, minFreeMb = 1024, titles = setOf(t))
        val gb = 1024L * 1024 * 1024
        assertEquals(Decision.OFF, AutoDownloadRules.decide(on.copy(enabled = false), t, true, 10 * gb))
        assertEquals(Decision.NOT_THIS_TITLE, AutoDownloadRules.decide(on, "other", true, 10 * gb))
        assertEquals(Decision.WAIT_WIFI, AutoDownloadRules.decide(on, t, false, 10 * gb))
        assertEquals(Decision.DOWNLOAD, AutoDownloadRules.decide(on.copy(wifiOnly = false), t, false, 10 * gb))
        assertEquals(Decision.WAIT_STORAGE, AutoDownloadRules.decide(on, t, true, gb / 2))
        assertEquals(Decision.DOWNLOAD, AutoDownloadRules.decide(on, t, true, 2 * gb))
        assertEquals(Decision.DOWNLOAD, AutoDownloadRules.decide(on, t, true, -1))
    }
}
