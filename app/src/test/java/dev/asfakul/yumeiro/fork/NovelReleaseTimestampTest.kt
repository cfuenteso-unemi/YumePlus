/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.fork

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.util.concurrent.TimeUnit

class NovelReleaseTimestampTest {
    @Test fun parsesIsoReleaseDate() {
        assertEquals(Instant.parse("2024-01-02T03:04:05Z").toEpochMilli(), novelReleaseTimestamp("2024-01-02T03:04:05Z"))
    }

    @Test fun parsesRelativeReleaseAgeAgainstProvidedClock() {
        val now = 1_700_000_000_000L
        assertEquals(now - TimeUnit.DAYS.toMillis(2), novelReleaseTimestamp("2 days ago", now))
    }

    @Test fun rejectsUnknownReleaseText() {
        assertNull(novelReleaseTimestamp("not a date", 1_700_000_000_000L))
    }
}
