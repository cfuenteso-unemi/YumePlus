/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r53

import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineKind
import dev.asfakul.yumeiro.online.OtherSources
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** r53 item 9: another source's same-named title is the same release only when its page agrees on year and kind. */
class R53GroupCTest {
    private fun d(year: Int?, kind: OnlineKind = OnlineKind.SERIES) = OnlineDetail(
        api = "A", url = "u", name = "Signal", kind = kind, type = "TvSeries", posterUrl = null, backgroundUrl = null, posterHeaders = emptyMap(),
        plot = null, year = year, tags = emptyList(), durationMin = null, score = null, contentRating = null, playData = null,
        episodes = emptyMap(), seasonNames = emptyMap(), recommendations = emptyList(),
    )

    @Test fun sameReleaseChecksYearAndKind() {
        assertTrue(OtherSources.sameRelease(d(2016), d(2016)))
        assertTrue("air vs release year", OtherSources.sameRelease(d(2016), d(2017)))
        assertFalse("the 2018 remake", OtherSources.sameRelease(d(2016), d(2018)))
        assertTrue("unknown year stays allowed", OtherSources.sameRelease(d(2016), d(null)))
        assertFalse("a movie is not the series", OtherSources.sameRelease(d(2016), d(2016, OnlineKind.MOVIE)))
        assertTrue("anime / other kinds are not judged", OtherSources.sameRelease(d(2016), d(2016, OnlineKind.ANIME)))
    }
}
