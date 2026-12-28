/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r77

import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.intel.Interest
import dev.asfakul.yumeiro.intel.Interest.Kind
import dev.asfakul.yumeiro.intel.Interest.Lean
import dev.asfakul.yumeiro.intel.Interest.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 22-Dec items 58-64: the interest store (per kind, undo, persistence) and the pure discovery filter / ranking. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class R58InterestTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Before fun clean() {
        java.io.File(ctx.filesDir, Interest.FILE).delete()
        Interest.resetForTest()
        dev.asfakul.yumeiro.security.Privacy.setIncognito(ctx, false)
    }

    @org.junit.After fun leave() { dev.asfakul.yumeiro.security.Privacy.setIncognito(ctx, false) }

    @Test fun notInterestedHidesFromDiscoveryOnlyForItsKind() {
        Interest.setMark(ctx, Kind.ANIME, "o|a|1", "Frieren", State.NOT_INTERESTED)
        val s = Interest.snapshot(ctx)
        assertTrue(s.notInterested(Kind.ANIME, "o|a|1"))
        assertFalse("another kind with the same key is not touched", s.notInterested(Kind.MANGA, "o|a|1"))
        assertTrue("autocomplete hides the same name of that kind", s.hiddenTitle(setOf(Kind.ANIME, Kind.VIDEO), "  frieren "))
        assertFalse("but not a manga of the same name", s.hiddenTitle(setOf(Kind.MANGA), "Frieren"))
        val rows = listOf("o|a|1", "o|a|2", "o|a|3")
        assertEquals(listOf("o|a|2", "o|a|3"), Interest.discovery(s, { Kind.ANIME }, { it }, rows))
    }

    @Test fun undoRestoresTheSnapshotAndRemovePreferenceClears() {
        val before = Interest.setMark(ctx, Kind.VIDEO, "o|b|1", "Dune", State.NOT_INTERESTED)
        assertTrue(Interest.snapshot(ctx).notInterested(Kind.VIDEO, "o|b|1"))
        Interest.restore(ctx, before)
        assertFalse("undo", Interest.snapshot(ctx).notInterested(Kind.VIDEO, "o|b|1"))
        Interest.setMark(ctx, Kind.VIDEO, "o|b|1", "Dune", State.INTERESTED)
        Interest.setMark(ctx, Kind.VIDEO, "o|b|1", "Dune", null)
        assertEquals("Remove preference = Non-interacted", null, Interest.snapshot(ctx).mark(Kind.VIDEO, "o|b|1"))
    }

    @Test fun interestedAndMoreLikeThisMoveUpStably() {
        Interest.setMark(ctx, Kind.ANIME, "c", "C", State.INTERESTED)
        Interest.setLike(ctx, Kind.ANIME, "x", "X", Lean.MORE, listOf("Fantasy"))
        Interest.setWeight(ctx, Kind.ANIME, "Horror", Lean.LESS)
        val s = Interest.snapshot(ctx)
        val tags = mapOf("a" to listOf("Horror"), "b" to listOf("fantasy"), "c" to emptyList(), "d" to emptyList())
        val out = Interest.discovery(s, { Kind.ANIME }, { it }, listOf("a", "b", "c", "d"), { tags[it].orEmpty() })
        assertEquals(listOf("c", "b", "d", "a"), out)
    }

    @Test fun songsDontPlayAgainSnoozeAndPlaylistHide() {
        val now = 1_000_000L
        Interest.setSong(ctx, "s1", "Song", "Artist A", 0L)
        Interest.setSong(ctx, "", "", "Artist B", now + Interest.SNOOZE_MS, artistWide = true)
        Interest.setPlaylistHidden(ctx, "pl1", "s9", true)
        val s = Interest.snapshot(ctx)
        assertTrue("don't play again", s.blockedSong("s1", "Artist A", now))
        assertTrue("artist snoozed", s.blockedSong("s2", "artist b", now))
        assertFalse("snooze ends after 30 days", s.blockedSong("s2", "Artist B", now + Interest.SNOOZE_MS + 1))
        assertTrue(s.hiddenInPlaylist("pl1", "s9"))
        assertFalse("only in that playlist", s.hiddenInPlaylist("pl2", "s9"))
    }

    @Test fun autoDetectIsOffByDefaultAndMarksAfterFiveImpressions() {
        repeat(6) { Interest.impression(ctx, Kind.VIDEO, "o|z|1", "Z") }
        assertEquals("off by default: nothing recorded", null, Interest.snapshot(ctx).mark(Kind.VIDEO, "o|z|1"))
        Interest.setAutoDetect(ctx, true)
        repeat(4) { Interest.impression(ctx, Kind.VIDEO, "o|z|1", "Z") }
        Interest.impression(ctx, Kind.VIDEO, "o|z|1", "Z", tapped = true)
        repeat(4) { Interest.impression(ctx, Kind.VIDEO, "o|z|1", "Z") }
        assertEquals("a tap resets the count", null, Interest.snapshot(ctx).mark(Kind.VIDEO, "o|z|1"))
        Interest.impression(ctx, Kind.VIDEO, "o|z|1", "Z")
        val m = Interest.snapshot(ctx).mark(Kind.VIDEO, "o|z|1")
        assertTrue("5th impression marks it, flagged auto", m?.state == State.NOT_INTERESTED && m.auto)
        repeat(6) { Interest.impression(ctx, Kind.VIDEO, "o|lib|1", "L", protected = true) }
        assertEquals("Library titles are never auto-marked", null, Interest.snapshot(ctx).mark(Kind.VIDEO, "o|lib|1"))
        dev.asfakul.yumeiro.security.Privacy.setIncognito(ctx, true)
        repeat(6) { Interest.impression(ctx, Kind.VIDEO, "o|p|1", "P") }
        assertEquals("private session records nothing", null, Interest.snapshot(ctx).mark(Kind.VIDEO, "o|p|1"))
    }

    @Test fun jsonRoundTripAndClearAllPerKind() {
        Interest.setMark(ctx, Kind.MANGA, "m|p|1", "Berserk", State.NOT_INTERESTED)
        Interest.setMark(ctx, Kind.ANIME, "o|a|9", "Naruto", State.INTERESTED)
        Interest.setLike(ctx, Kind.NOVEL, "n|p|1", "Novel", Lean.LESS, listOf("Isekai"))
        Interest.setWeight(ctx, Kind.MUSIC, "Some Artist", Lean.MORE, creator = true)
        Interest.setSong(ctx, "s1", "S", "A", 5L)
        Interest.setPlaylistHidden(ctx, "pl", "s1", true)
        val s = Interest.snapshot(ctx)
        assertEquals("round trip", s, Interest.decode(Interest.encode(s)))
        Interest.clearAll(ctx, Kind.MANGA)
        val after = Interest.snapshot(ctx)
        assertEquals(null, after.mark(Kind.MANGA, "m|p|1"))
        assertTrue("other kinds kept", after.mark(Kind.ANIME, "o|a|9") != null)
        assertEquals(1, after.lean(Kind.MUSIC, "some artist", creator = true))
        Interest.clearAll(ctx, Kind.MUSIC)
        assertTrue("music clear takes songs and playlist hides", Interest.snapshot(ctx).songs.isEmpty() && Interest.snapshot(ctx).playlistHidden.isEmpty())
    }
}
