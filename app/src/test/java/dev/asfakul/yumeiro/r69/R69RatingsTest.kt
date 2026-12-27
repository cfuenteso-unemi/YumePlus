/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r69

import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.online.meta.TitleFacts
import dev.asfakul.yumeiro.online.meta.TrackerRatings
import dev.asfakul.yumeiro.tracking.TrackerLists
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 22-Dec item 5: tracker ratings on the title page and scores on the list posters. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class R69RatingsTest {
    private val oldHub = TitleFacts.hubGet
    private val oldAl = TitleFacts.aniList
    private val oldHttp = TrackerRatings.http

    @After fun tearDown() {
        TitleFacts.hubGet = oldHub; TitleFacts.aniList = oldAl; TrackerRatings.http = oldHttp; TrackerRatings.resetForTests()
    }

    @Test fun parsers_readEachTrackersScore() {
        assertEquals(TitleFacts.Rating("TMDB", 8.4, 10, 1234), TrackerRatings.parseHub("""{"rating":8.4,"votes":1234,"companies":[]}"""))
        assertNull(TrackerRatings.parseHub("""{"companies":[]}"""))
        val (al, mal) = TrackerRatings.parseAniList("""{"Media":{"averageScore":86,"idMal":5114}}""")!!
        assertEquals(TitleFacts.Rating("AniList", 8.6, 10), al)
        assertEquals(5114, mal)
        assertNull(TrackerRatings.parseAniList("""{"Media":{"averageScore":null,"idMal":0}}""")!!.first)
        assertEquals(TitleFacts.Rating("MyAnimeList", 9.1, 10, 2_000_000), TrackerRatings.parseJikan("""{"data":{"score":9.1,"scored_by":2000000}}"""))
        assertNull(TrackerRatings.parseJikan("""{"data":{"score":null}}"""))
        assertEquals(TitleFacts.Rating("Trakt", 8.7, 10, 5000), TrackerRatings.parseTrakt("""{"rating":8.6745,"votes":5000,"distribution":{}}"""))
        assertNull(TrackerRatings.parseTrakt("""{"rating":0,"votes":0}"""))
    }

    @Test fun refract_findsThePersonsOwnRatingByImdbOrTmdb() {
        val page = """{"data":[{"target":"movie","value":6,"work":{"ids":{"refract":"a","tmdb":1,"imdb":"tt0000001","tvdb":null}}},
            {"target":"movie","value":9,"work":{"ids":{"refract":"b","tmdb":603,"imdb":"tt0133093","tvdb":null}}}],"next_cursor":null,"has_more":false}"""
        val byImdb = TrackerRatings.Ids("tt0133093", null, false, null, null, false)
        val byTmdb = TrackerRatings.Ids(null, 603, false, null, null, false)
        assertEquals(TitleFacts.Rating(TrackerRatings.REFRACT_OWN, 9.0, 10), TrackerRatings.parseRefract(page, byImdb))
        assertEquals(9.0, TrackerRatings.parseRefract(page, byTmdb)!!.value, 0.0)
        assertNull(TrackerRatings.parseRefract(page, TrackerRatings.Ids("tt9", 9, false, null, null, false)))
    }

    @Test fun load_addsEverySourceAndSkipsFailingOnes() = runBlocking {
        TitleFacts.hubGet = { """{"rating":7.9,"votes":50}""" }
        TitleFacts.aniList = { _, _ -> JSONObject("""{"Media":{"averageScore":81,"idMal":777}}""") }
        TrackerRatings.http = { url, _ -> if (url.contains("/v4/anime/777")) """{"data":{"score":8.2,"scored_by":10}}""" else null }
        val ids = TrackerRatings.Ids("tt1234567", 4242, true, 99001, null, true)
        val got = TrackerRatings.load(ids, emptySet())
        assertEquals(listOf("TMDB", "AniList", "MyAnimeList"), got.map { it.source })
        // MyAnimeList already shown (Simkl): not asked twice; TMDB already the title's own score: not repeated.
        assertEquals(listOf("AniList"), TrackerRatings.load(ids.copy(aniList = 99002, tmdb = 4243), setOf("TMDB", "MyAnimeList")).map { it.source })
    }

    @Test fun ratingChips_keepTheOwnScoreFirstAndNameEachSource() {
        val facts = TitleFacts.Facts(rating = 8.0, votes = 10, ratings = listOf(TitleFacts.Rating("Simkl", 7.5), TitleFacts.Rating("TMDB", 7.7), TitleFacts.Rating("AniList", 8.1)))
        assertEquals(listOf("TMDB", "IMDb", "Simkl", "AniList"), TitleFacts.ratingChips(7.9, "TMDB", facts).map { it.source })
        assertEquals(7.9, TitleFacts.ratingChips(7.9, "TMDB", facts).first().value, 0.0)
    }

    @Test fun trackerLists_carryTheTitlesScoreOutOfTen() {
        assertEquals(8.6, TrackerLists.score10(86.0, 100))
        assertEquals(7.8, TrackerLists.score10(7.83, 10))
        assertNull(TrackerLists.score10(Double.NaN, 100))
        assertNull(TrackerLists.score10(0.0, 10))
        val al = JSONObject("""{"data":{"MediaListCollection":{"lists":[{"entries":[{"status":"CURRENT","progress":3,
            "media":{"id":1,"title":{"userPreferred":"A"},"averageScore":72,"episodes":12}}]}]}}}""")
        assertEquals(7.2, TrackerLists.parseAniList(al, false).single().score)
        val mal = JSONObject("""{"data":[{"node":{"id":5,"title":"B","mean":8.46},"list_status":{"status":"watching"}}]}""")
        assertEquals(8.5, TrackerLists.parseMal(mal, false).single().score)
        val trakt = JSONArray("""[{"movie":{"title":"C","year":1999,"rating":7.12,"ids":{"trakt":3,"tmdb":603}}}]""")
        assertEquals(7.1, TrackerLists.parseTraktWatchlist(trakt).single().score)
    }

    @Test fun bookmark_keepsItsScoreAcrossSaves() {
        val o = JSONObject("""{"api":"X","url":"u","name":"N","status":"PLAN","at":1,"score":8.3}""")
        assertEquals(8.3, OnlineBookmarks.from(o)!!.score)
        assertNull(OnlineBookmarks.from(JSONObject("""{"api":"X","url":"u","name":"N","score":42}"""))!!.score)
        assertNull(OnlineBookmarks.from(JSONObject("""{"api":"X","url":"u","name":"N"}"""))!!.score)
    }
}
