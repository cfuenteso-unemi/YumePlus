/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r52

import dev.asfakul.yumeiro.online.OnlineNextAiring
import dev.asfakul.yumeiro.online.upcoming.ReleaseReminders
import dev.asfakul.yumeiro.online.upcoming.Upcoming
import dev.asfakul.yumeiro.online.upcoming.UpcomingFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Q12 (r52): reminders from the next episode an extension lists, and how they follow a changed date. */
class Q12SourceReminderTest {
    private val utc = ZoneId.of("UTC")
    private val at = Instant.parse("2026-12-20T14:30:00Z").epochSecond

    @Test fun aListedNextEpisodeMakesAReminderWithTheCalendarsKey() {
        val r = ReleaseReminders.fromSource("Signal", anime = false, poster = null, next = OnlineNextAiring(12, 1, at), zone = utc)!!
        assertEquals("SERIES:" + UpcomingFilter.fold("Signal"), r.key)
        assertEquals(Upcoming.Kind.SERIES, r.kind)
        assertEquals(LocalDate.of(2026, 12, 20), r.day)
        assertEquals("14:30", r.time.toString())
        assertEquals("S1 E12", r.label)
        assertEquals("E3", ReleaseReminders.fromSource("X", true, null, OnlineNextAiring(3, null, at), utc)!!.label)
    }

    @Test fun noListedEpisodeNoReminder() {
        assertNull(ReleaseReminders.fromSource("Signal", false, null, null, utc))
        assertNull(ReleaseReminders.fromSource("Signal", false, null, OnlineNextAiring(1, 1, 0), utc))
    }

    @Test fun anExistingReminderFollowsTheSourcesNextEpisode() {
        val r12 = ReleaseReminders.fromSource("Signal", false, null, OnlineNextAiring(12, 1, at), utc)!!
        val r13 = ReleaseReminders.fromSource("Signal", false, null, OnlineNextAiring(13, 1, at + 7 * 86_400), utc)!!
        // E12 already notified: the reminder moves on to E13.
        val fired = r12.copy(lastFired = ReleaseReminders.fireKey(r12))
        assertEquals("S1 E13", ReleaseReminders.refreshFrom(listOf(fired), r13).single().label)
        // E12 still to come: a later date from the source does not replace it.
        assertEquals("S1 E12", ReleaseReminders.refreshFrom(listOf(r12), r13).single().label)
        // No reminder for the title: nothing is added on its own.
        assertEquals(0, ReleaseReminders.refreshFrom(emptyList(), r13).size)
    }
}
