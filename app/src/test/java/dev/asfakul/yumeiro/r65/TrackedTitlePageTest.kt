/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r65

import dev.asfakul.yumeiro.intel.Discovery
import dev.asfakul.yumeiro.sources.hub.YumeiroHub
import dev.asfakul.yumeiro.tracking.TrackerLists
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** 22-Dec item 15 (owner decision): a tracked title keeps the ids and names that find its catalog page. */
@RunWith(RobolectricTestRunner::class)
class TrackedTitlePageTest {
    @Test fun traktAndSimklKeepTheTmdbIdAndKind() {
        val trakt = JSONArray("""[{"movie":{"title":"Dune","year":2021,"ids":{"trakt":1,"tmdb":438631}}},
            {"show":{"title":"Severance","year":2022,"ids":{"trakt":2,"tmdb":"95396"}}}]""")
        val t = TrackerLists.parseTraktWatchlist(trakt)
        assertEquals(438631L to "movie", t[0].tmdb to t[0].tmdbKind)
        assertEquals(95396L to "tv", t[1].tmdb to t[1].tmdbKind)
        val simkl = JSONObject("""{"movies":[{"status":"completed","movie":{"title":"Up","year":2009,"ids":{"simkl":5,"tmdb":"14160"}}}]}""")
        val s = TrackerLists.parseSimkl(simkl).single()
        assertEquals(14160L to "movie", s.tmdb to s.tmdbKind)
    }

    @Test fun aniListKeepsEveryName() {
        val o = JSONObject("""{"data":{"MediaListCollection":{"lists":[{"entries":[{"status":"CURRENT","progress":3,
            "media":{"id":16498,"episodes":25,"seasonYear":2013,"title":{"userPreferred":"Shingeki no Kyojin",
            "english":"Attack on Titan","romaji":"Shingeki no Kyojin","native":"進撃の巨人"},"coverImage":{"large":"https://x/a.jpg"}}}]}]}}}""")
        val e = TrackerLists.parseAniList(o, manga = false).single()
        assertEquals(listOf("Attack on Titan", "進撃の巨人"), e.altTitles)
    }

    @Test fun aKnownTmdbIdOpensItsCatalogPageWithoutALookup() = runBlocking {
        val e = TrackerLists.Entry(TrackerLists.Service.TRAKT, "w1", "Dune", "https://x/p.jpg", TrackerLists.Status.PLANNING, 0, null,
            TrackerLists.Kind.VIDEO, 2021, tmdb = 438631L, tmdbKind = "movie")
        val item = Discovery.catalogFor(e)!!
        assertEquals(YumeiroHub.NAME, item.api)
        assertEquals("catalog:movie:438631", item.url)
        assertEquals("https://x/p.jpg", item.posterUrl)
    }
}
