/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r44

import dev.asfakul.yumeiro.tracking.TitleTrack
import dev.asfakul.yumeiro.tracking.TrackerLists
import dev.asfakul.yumeiro.tracking.TrackerLists.Service
import dev.asfakul.yumeiro.tracking.TrackerLists.Status
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** r44 (message 17): the title page's tracking sheet covers every tracker, not only MyAnimeList. */
class GroupR44TitleTrackTest {
    @Test fun everyTrackerForVideoAndTheReadingOnesForManga() {
        assertEquals(listOf(Service.ANILIST, Service.MAL, Service.KITSU, Service.SIMKL, Service.TRAKT, Service.REFRACT), TitleTrack.services(manga = false))
        assertEquals(listOf(Service.ANILIST, Service.MAL, Service.KITSU, Service.MANGABAKA), TitleTrack.services(manga = true)) // r75 Q1: MangaBaka is reading-only
        assertTrue(TitleTrack.forwardOnly(Service.SIMKL) && TitleTrack.forwardOnly(Service.TRAKT))
        assertFalse(TitleTrack.forwardOnly(Service.ANILIST) || TitleTrack.forwardOnly(Service.KITSU))
        assertFalse("Trakt has no paused/dropped", Status.PAUSED in TitleTrack.statuses(Service.TRAKT))
    }

    private fun e(s: Service, id: String, title: String, status: Status = Status.CURRENT, year: Int? = null) =
        TrackerLists.Entry(s, id, title, null, status, 3, 12, TrackerLists.Kind.ANIME, year)

    @Test fun findsTheTitleOnTheListByLinkOrByName() {
        val list = listOf(e(Service.ANILIST, "1", "Frieren: Beyond Journey's End", year = 2023), e(Service.ANILIST, "2", "Dungeon Meshi"))
        assertEquals("1", TitleTrack.findInList(list, null, "Frieren: Beyond Journey's End (Sub)", 2023)?.id)
        assertNull("a loose match is not taken", TitleTrack.findInList(list, null, "Frieren", null))
        assertEquals("the link wins over the name", "2", TitleTrack.findInList(list, TitleTrack.Link("2", "x"), "Frieren: Beyond Journey's End", null)?.id)
        // Trakt lists the same show on the watchlist ("w") and in the history ("h"): the history entry is used.
        val trakt = listOf(e(Service.TRAKT, "w55", "Show", Status.PLANNING), e(Service.TRAKT, "h55", "Show", Status.CURRENT))
        assertEquals(Status.CURRENT, TitleTrack.findInList(trakt, TitleTrack.Link("55", "Show"), "Show")?.status)
    }

    @Test fun linksSurviveEncodeDecode() {
        val m = mapOf(Service.ANILIST to TitleTrack.Link("901", "A", 2020, 12, "", Status.COMPLETED, 12),
            Service.TRAKT to TitleTrack.Link("55", "B", type = "movie"))
        assertEquals(m, TitleTrack.decode(TitleTrack.encode(m)))
        assertTrue(TitleTrack.decode("not json").isEmpty())
    }

    @Test fun historyOnlyAddsNewEpisodes() {
        assertEquals(listOf(4, 5), TitleTrack.newEpisodes(3, 5))
        assertTrue(TitleTrack.newEpisodes(5, 5).isEmpty() && TitleTrack.newEpisodes(6, 2).isEmpty())
        val show = TitleTrack.historyBody("trakt", 55L, "show", listOf(4, 5))
        assertEquals(2, show.getJSONArray("shows").getJSONObject(0).getJSONArray("seasons").getJSONObject(0).getJSONArray("episodes").length())
        assertTrue(TitleTrack.historyBody("simkl", 9L, "movie", listOf(1)).has("movies"))
    }

    @Test fun statusNamesPerTracker() {
        assertEquals("on_hold", TitleTrack.kitsuStatus(Status.PAUSED)); assertEquals("planned", TitleTrack.kitsuStatus(Status.PLANNING))
        assertEquals("plantowatch", TitleTrack.simklStatus(Status.PLANNING)); assertEquals("hold", TitleTrack.simklStatus(Status.PAUSED))
        assertEquals("COMPLETED", TitleTrack.aniListStatus(Status.COMPLETED))
    }

    @Test fun searchAnswersAreRead() {
        val al = TitleTrack.parseAniListSearch(JSONObject("""{"data":{"Page":{"media":[{"id":5,"chapters":40,"startDate":{"year":2019},"title":{"userPreferred":"M"},"coverImage":{"medium":"u"}}]}}}"""), true)
        assertEquals(TitleTrack.Link("5", "M", 2019, 40, poster = "u"), al.single())
        val ki = TitleTrack.parseKitsuSearch(JSONObject("""{"data":[{"id":"7","attributes":{"canonicalTitle":"K","startDate":"2011-04-01","episodeCount":24}}]}"""), false)
        assertEquals("7" to 2011, ki.single().id to ki.single().year)
        val si = TitleTrack.parseSimklSearch(JSONArray("""[{"title":"S","year":2020,"ids":{"simkl_id":123},"poster":"ab/cd"}]"""), "show")
        assertEquals("123", si.single().id); assertEquals("show", si.single().type)
        val tr = TitleTrack.parseTraktSearch(JSONArray("""[{"type":"movie","movie":{"title":"T","year":2001,"ids":{"trakt":9}}},{"type":"person","person":{}}]"""))
        assertEquals(TitleTrack.Link("9", "T", 2001, type = "movie"), tr.single())
    }
}
