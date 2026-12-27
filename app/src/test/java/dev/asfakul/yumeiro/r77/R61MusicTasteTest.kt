/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r77

import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.intel.MusicTaste
import dev.asfakul.yumeiro.intel.MusicTaste.Outcome
import dev.asfakul.yumeiro.security.Privacy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 22-Dec items 60-E / 61 / 62-D: the on-device music taste profile. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class R61MusicTasteTest {

    @Test fun earlySkipIsNegativeFullPlayPositive() {
        assertEquals(Outcome.SKIPPED_EARLY, MusicTaste.outcome(3_000, ended = false, repeated = false))
        assertEquals(Outcome.STARTED, MusicTaste.outcome(60_000, ended = false, repeated = false))
        assertEquals(Outcome.FINISHED, MusicTaste.outcome(1_000, ended = true, repeated = false))
        assertEquals(Outcome.REPEATED, MusicTaste.outcome(1_000, ended = false, repeated = true))
        var p = MusicTaste.Profile()
        p = MusicTaste.apply(p, "s1", "Aimer", Outcome.FINISHED)
        p = MusicTaste.apply(p, "s2", "LiSA", Outcome.SKIPPED_EARLY)
        assertEquals(2, p.songs["s1"]); assertEquals(-2, p.songs["s2"])
        assertEquals(1, p.artists["aimer"]); assertEquals(-1, p.artists["lisa"])
    }

    @Test fun seedsHonourFeedback() {
        var p = MusicTaste.Profile()
        repeat(3) { p = MusicTaste.apply(p, "s$it", "Aimer", Outcome.REPEATED) }
        p = MusicTaste.apply(p, "x", "LiSA", Outcome.SKIPPED_EARLY)
        // Recommend more first, then score; Don't recommend and negative-score artists never seed.
        assertEquals(listOf("YOASOBI", "Aimer"), MusicTaste.seeds(p, listOf("LiSA", "Eve"), setOf("YOASOBI"), emptySet(), 2))
        assertEquals(listOf("Eve"), MusicTaste.seeds(p, listOf("LiSA", "Eve"), emptySet(), setOf("aimer"), 2))
    }

    @Test fun storeRoundTripsAndIncognitoRecordsNothing() {
        val c = ApplicationProvider.getApplicationContext<android.app.Application>()
        MusicTaste.clear(c)
        MusicTaste.record(c, "s1", "Aimer", Outcome.FINISHED)
        MusicTaste.searched(c, "aimer kataomoi")
        val back = MusicTaste.decode(MusicTaste.encode(MusicTaste.profile(c)))
        assertEquals(2, back.songs["s1"]); assertEquals(listOf("aimer kataomoi"), back.searches)
        Privacy.setIncognito(c, true)
        try {
            MusicTaste.record(c, "s9", "Eve", Outcome.FINISHED)
            assertTrue("s9" !in MusicTaste.profile(c).songs)
        } finally { Privacy.setIncognito(c, false) }
        MusicTaste.clear(c)
        assertTrue(MusicTaste.profile(c).songs.isEmpty())
    }
}
