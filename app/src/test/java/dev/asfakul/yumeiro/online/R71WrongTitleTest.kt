/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

import dev.asfakul.yumeiro.online.anticipation.LiveSources
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 22-Dec item 25: the tapped cover's title is the one that plays. */
class R71WrongTitleTest {
    private fun d(name: String, year: Int?, kind: OnlineKind) = OnlineDetail(
        api = "A", url = "https://a.test/$name", name = name, kind = kind, type = "", posterUrl = null, backgroundUrl = null,
        posterHeaders = emptyMap(), plot = null, year = year, tags = emptyList(), durationMin = null, score = null,
        contentRating = null, playData = "x", episodes = emptyMap(), seasonNames = emptyMap(), recommendations = emptyList(),
    )

    @Test fun anotherFilmIsNotTheTappedOne() {
        assertFalse(OpenFlow.sameTitle("Oppenheimer", "Barbie"))
        assertFalse(OpenFlow.sameTitle("The Batman (2022)", "Inside Out 2"))
    }

    @Test fun aFilmPlaysAtOnceOnlyWhenTheSiteAnsweredIt() {
        assertTrue(OpenFlow.playsAtOnce("Barbie (2023)", d("Barbie", 2023, OnlineKind.MOVIE)))
        assertFalse(OpenFlow.playsAtOnce("Oppenheimer", d("Barbie", 2023, OnlineKind.MOVIE)))
        assertFalse(OpenFlow.playsAtOnce("Barbie", null))
    }

    @Test fun theSameTitleWrittenAnotherWayStillPlays() {
        assertTrue(OpenFlow.sameTitle("Oppenheimer (2023)", "Oppenheimer"))
        assertTrue(OpenFlow.sameTitle("Spider-Man: No Way Home", "Spider Man No Way Home [Hindi Dub] 1080p"))
        assertTrue(OpenFlow.sameTitle("Dune: Part Two", "Dune Part 2"))
        assertTrue(OpenFlow.sameTitle("Kimetsu no Yaiba", "Demon Slayer: Kimetsu no Yaiba"))
    }

    @Test fun namesThatCannotBeComparedAreLeftAlone() {
        assertTrue(OpenFlow.sameTitle("দেবী চৌধুরানী", "Devi Chowdhurani"))
        assertTrue(OpenFlow.sameTitle("君の名は。", "Your Name"))
        assertTrue(OpenFlow.sameTitle("", "Anything"))
    }

    @Test fun anotherSourcesPageMustBeTheSameRelease() {
        val want = d("Dune", 2021, OnlineKind.MOVIE)
        assertTrue(LiveSources.accepts(want, d("Dune", 2021, OnlineKind.MOVIE)))
        assertTrue(LiveSources.accepts(want, d("Dune", null, OnlineKind.MOVIE)))
        assertFalse(LiveSources.accepts(want, d("Dune", 1984, OnlineKind.MOVIE)))
        assertFalse(LiveSources.accepts(want, d("Dune", 2021, OnlineKind.SERIES)))
    }
}
