/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r54

import dev.asfakul.yumeiro.subtitles.dub.DubFollow
import dev.asfakul.yumeiro.subtitles.dub.DubPlan
import dev.asfakul.yumeiro.subtitles.translate.SubCues
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** r54 item 8 (D54-dub): which lines are spoken, their slots, what is made ahead, and how fast. */
class R54DubPlanTest {
    @Test fun spokenWordsLeaveOutTagsSoundsSpeakersAndSongs() {
        assertEquals("Where are you going?", DubPlan.spoken("<i>Where are you</i> {\\an8}going?"))
        assertEquals("Wait. I'm coming.", DubPlan.spoken("- Wait.\n- I'm coming."))
        assertEquals("Run!", DubPlan.spoken("[door slams] KENJI: Run!"))
        assertEquals("", DubPlan.spoken("(sighs)"))
        assertEquals("", DubPlan.spoken("♪ La la la ♪"))
        assertEquals("", DubPlan.spoken("..."))
        assertEquals("One two", DubPlan.spoken("One\\Ntwo"))
    }

    @Test fun slotsRunToTheNextLineAtMostATailPastTheEnd() {
        val l = DubPlan.lines(listOf(
            SubCues.Cue(5_000, 6_000, "Second"),
            SubCues.Cue(1_000, 2_000, "First"),
            SubCues.Cue(5_500, 5_900, "[noise]"),
            SubCues.Cue(20_000, 21_000, "Last"),
        ))
        assertEquals(listOf("First", "Second", "Last"), l.map { it.text })
        assertEquals(listOf(0, 1, 2), l.map { it.index })
        assertEquals(3_500L, l[0].slotEndMs) // 2000 + 1500 tail, before the next start at 5000
        assertEquals(5_500L, l[1].slotEndMs) // the next cue (even a silent one) starts at 5500
        assertEquals(22_500L, l[2].slotEndMs)
        assertEquals(2_500L, l[0].slotMs)
    }

    @Test fun dueLinesAreAheadNotMadeNotOverAndFollowTheDelay() {
        val l = (0 until 30).map { DubPlan.Line(it, it * 5_000L, it * 5_000L + 2_000, it * 5_000L + 4_000, "L$it") }
        val due = DubPlan.due(l, positionMs = 12_000, offsetMs = 0, have = setOf(3))
        assertEquals(listOf(2, 4, 5, 6, 7, 8, 9, 10), due.map { it.index }) // 2 is still in its slot, 3 is made, 11 is > 40 s out
        val dense = (0 until 100).map { DubPlan.Line(it, it * 1_000L, it * 1_000L + 800, it * 1_000L + 900, "D$it") }
        assertEquals((0 until DubPlan.MAX_AHEAD).toList(), DubPlan.due(dense, 0, 0, emptySet()).map { it.index })
        // A 3 s later subtitle: line 1 (slot 5–9 s) is in 8–12 s, so it is still due at 11 s.
        assertTrue(DubPlan.due(l, 11_000, 3_000, emptySet()).any { it.index == 1 })
        assertFalse(DubPlan.due(l, 11_000, 0, emptySet()).any { it.index == 1 })
        assertTrue(DubPlan.due(l, 200_000, 0, emptySet()).isEmpty())
        assertEquals(8_000_000L to 12_000_000L, DubPlan.timesUs(l[1], 3_000))
        assertEquals(0L to 1_000_000L, DubPlan.timesUs(l[0], -3_000))
    }

    @Test fun longLinesAreSaidFasterUpToTheCap() {
        assertEquals(1f, DubPlan.rateFor(1_800, 2_000))
        assertEquals(1.2f, DubPlan.rateFor(2_400, 2_000), 1e-4f)
        assertEquals(DubPlan.MAX_RATE, DubPlan.rateFor(6_000, 2_000))
        assertEquals(1f, DubPlan.rateFor(6_000, 0))
        assertFalse(DubPlan.tooLong(2_100, 2_000))
        assertTrue(DubPlan.tooLong(2_200, 2_000))
    }

    @Test fun theSpokenFileIsTheSelectedTracksOwn() {
        val files = listOf(
            Triple("http://x/en.srt", "English", "en"),
            Triple("file:///tl.srt", "English (translated)", "en"),
            Triple("http://x/fr.srt", "Français", "fr"),
        )
        assertEquals("file:///tl.srt" to "en", DubFollow.pick("English (translated)", "en", files))
        assertEquals("http://x/fr.srt" to "fr", DubFollow.pick(null, "fr", files))
        assertNull(DubFollow.pick(null, "en", files)) // two English files: not a guess
        assertNull(DubFollow.pick("Embedded", "ja", files))
    }
}
