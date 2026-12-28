/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r73

import dev.asfakul.yumeiro.online.MomentBookmarks
import dev.asfakul.yumeiro.online.MomentBookmarks.Moment
import dev.asfakul.yumeiro.online.OnlineEpisode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Calendar
import java.util.Locale

/** r73 item 54 (StreamLah #44): "S01E05 - 12:34 - 24 Dec 2026". */
@RunWith(RobolectricTestRunner::class)
class R73MomentBookmarksTest {
    private fun at(y: Int, m: Int, d: Int) = Calendar.getInstance().apply { clear(); set(y, m, d, 12, 0) }.timeInMillis
    private fun moment(s: Int?, e: Int?, name: String? = null, index: Int = 4, pos: Long = 754_000L) =
        Moment("id", "api", "url", "Show", "", "d$index", index, s, e, name, pos, at(2026, Calendar.DECEMBER, 24))

    @Test fun a_episodePart() {
        assertEquals("S01E05", MomentBookmarks.episodePart(1, 5, "Romance", 4))
        assertEquals("E12", MomentBookmarks.episodePart(null, 12, null, 0))
        assertEquals("the source's own name", "Episode 12", MomentBookmarks.episodePart(null, null, " Episode 12 ", 3))
        assertEquals("its place when bookmarked", "E7", MomentBookmarks.episodePart(null, null, null, 6))
        assertNull("a film", MomentBookmarks.episodePart(null, null, null, -1))
    }

    @Test fun b_line() {
        assertEquals("12:34", MomentBookmarks.clock(754_000L))
        assertEquals("1:02:03", MomentBookmarks.clock(3_723_000L))
        assertEquals("0:00", MomentBookmarks.clock(-5L))
        assertEquals("S01E05 - 12:34 - 24 Dec 2026", MomentBookmarks.line(moment(1, 5), Locale.UK))
        assertEquals("12:34 - 24 Dec 2026", MomentBookmarks.line(moment(null, null, index = -1), Locale.UK))
    }

    @Test fun c_findsTheEpisodeAgain() {
        val eps = (0..5).map { OnlineEpisode("d$it", null, 1, it + 1, null, null, null) }
        assertEquals(4, MomentBookmarks.indexIn(moment(1, 5), eps))
        assertEquals("moved in the list: found by its data", 1, MomentBookmarks.indexIn(moment(1, 5), listOf(eps[0], eps[4])))
        assertEquals("gone: its old place", 4, MomentBookmarks.indexIn(moment(1, 5).copy(episodeData = "x"), eps))
        assertEquals(-1, MomentBookmarks.indexIn(moment(1, 5).copy(episodeData = "x", episodeIndex = 9), eps))
    }

    @Test fun d_jsonRoundTrip() {
        val m = moment(1, 5, "Romance")
        val o = org.json.JSONObject().put("id", m.id).put("api", m.api).put("url", m.titleUrl).put("title", m.title).put("v", m.version)
            .put("data", m.episodeData).put("i", m.episodeIndex).put("s", 1).put("e", 5).put("n", "Romance").put("pos", m.positionMs).put("at", m.createdAt)
        assertEquals(m, MomentBookmarks.from(o))
    }
}
