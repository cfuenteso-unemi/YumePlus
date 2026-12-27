/*
 * Copyright (C) 2026 Yumeiro contributors.
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 */
package dev.asfakul.yumeiro.r71

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineKind
import dev.asfakul.yumeiro.online.OnlineLink
import dev.asfakul.yumeiro.online.OnlineSession
import dev.asfakul.yumeiro.online.SourceFacts
import dev.asfakul.yumeiro.online.StreamPrefs
import dev.asfakul.yumeiro.online.anime.AniSkip
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 22-Dec item 30: Settings → Streaming. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class R71StreamingTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()

    @After fun reset() {
        OnlineSession.setStateForTest(null)
        StreamPrefs.resetForTest()
        ctx.getSharedPreferences("yu_streaming", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun link(n: Int) = OnlineLink("Server $n", "S$n", "https://s$n.invalid/v.m3u8", null, 1080, true, false, emptyMap(), via = "Other")

    @Test fun choicesAreKeptAcrossARestart() {
        StreamPrefs.init(ctx)
        StreamPrefs.setPick(ctx, StreamPrefs.Pick.ASK)
        StreamPrefs.setAutoSwitch(ctx, false)
        StreamPrefs.setSkipRecap(ctx, false)
        StreamPrefs.setStreamBadges(ctx, false)
        StreamPrefs.setPosterBadges(ctx, false)
        StreamPrefs.resetForTest()
        StreamPrefs.init(ctx)
        assertEquals(StreamPrefs.Pick.ASK, StreamPrefs.pick.value)
        assertFalse(StreamPrefs.autoSwitch.value || StreamPrefs.skipRecap.value || StreamPrefs.streamBadges.value || StreamPrefs.posterBadges.value)
    }

    @Test fun recapsKeepTheirButtonWhenTurnedOff() {
        assertTrue(StreamPrefs.autoSkips(AniSkip.Kind.RECAP))
        StreamPrefs.setSkipRecap(ctx, false)
        assertFalse(StreamPrefs.autoSkips(AniSkip.Kind.RECAP))
        assertTrue(StreamPrefs.autoSkips(AniSkip.Kind.INTRO))
        assertTrue(StreamPrefs.autoSkips(AniSkip.Kind.OUTRO))
    }

    @Test fun qualityBadgeLeavesTheSourceLine() {
        val f = SourceFacts.Facts("1080p", "WEB-DL", "HLS", null, emptyList(), false)
        assertEquals("1080p · WEB-DL · HLS", StreamPrefs.factsLine(f))
        StreamPrefs.setStreamBadges(ctx, false)
        assertEquals("WEB-DL · HLS", StreamPrefs.factsLine(f))
    }

    @Test fun withAutoSwitchOffAFailedSourceWaitsForAPick() {
        StreamPrefs.setAutoSwitch(ctx, false)
        val d = OnlineDetail(api = "A", url = "https://a.invalid/t", name = "T", kind = OnlineKind.MOVIE, type = "", posterUrl = null, backgroundUrl = null,
            posterHeaders = emptyMap(), plot = null, year = null, tags = emptyList(), durationMin = null, score = null, contentRating = null,
            playData = "x", episodes = emptyMap(), seasonNames = emptyMap(), recommendations = emptyList())
        OnlineSession.setStateForTest(OnlineSession.State("A", d, "", emptyList(), -1, phase = OnlineSession.Phase.PLAYING,
            links = listOf(link(1), link(2)), linkIndex = 0, linksDone = true, videoId = "v1"))
        assertTrue(OnlineSession.failover(ctx, 42_000L, "v1"))
        val s = OnlineSession.state.value!!
        assertTrue("waits for a pick", s.picking)
        assertEquals(OnlineSession.Phase.RESOLVING, s.phase)
        assertEquals("the failed source stays current until a pick", 0, s.linkIndex)
        assertTrue(link(1).url in s.failed)
        assertFalse(link(2).url in s.failed)
    }
}
