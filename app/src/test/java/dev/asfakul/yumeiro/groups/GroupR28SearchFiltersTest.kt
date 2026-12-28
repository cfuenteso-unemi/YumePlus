/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.groups

import dev.asfakul.yumeiro.intel.MetaCache
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.online.search.CatalogueSearch
import dev.asfakul.yumeiro.online.search.NativeFilters
import dev.asfakul.yumeiro.online.search.SearchFilters
import dev.asfakul.yumeiro.online.search.SearchFilters.Format
import dev.asfakul.yumeiro.online.search.SearchFilters.Kind
import dev.asfakul.yumeiro.online.search.SearchFilters.Season
import dev.asfakul.yumeiro.online.search.SearchFilters.Sort
import dev.asfakul.yumeiro.online.search.SearchFilters.Status
import dev.asfakul.yumeiro.online.search.SearchMeta
import dev.asfakul.yumeiro.sources.hub.HubDiscover
import eu.kanade.tachiyomi.animesource.model.AnimeFilter
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * R28 item 42 (owner 2026-11-29): advanced search filters. The extension lane (filter + sort what extensions
 * returned, "doesn't say" held back and counted), the native lane (Aniyomi / Mihon filters set by name) and the
 * catalogue lane (AniList and the Yumeiro catalogue asked with the filters).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GroupR28SearchFiltersTest {
    private val oldAni = MetaCache.aniList
    private val oldHub = MetaCache.hubGet

    @After fun tearDown() {
        MetaCache.aniList = oldAni; MetaCache.hubGet = oldHub; HubDiscover.baseForTest = null
        NativeFilters.current = SearchFilters(); SearchMeta.clearForTest()
    }

    private fun item(name: String, api: String = "A", type: String? = null, score: Double? = null, year: Int? = null, eps: Int? = null) =
        OnlineItem(name = name, url = "u/$name", api = api, posterUrl = null, type = type, score = score, year = year, episodes = eps)

    // region the extension lane

    @Test fun noFilters_keepsEverythingInMatchOrder() {
        val list = listOf(item("B"), item("A"))
        val r = SearchFilters().applyTo(list)
        assertEquals(list, r.items); assertEquals(0, r.unknown)
    }

    @Test fun yearAndScore_filter_andUnknownIsHeldBackAndCounted() {
        val list = listOf(item("Old", year = 2001, score = 8.0), item("New", year = 2024, score = 8.4),
            item("Low", year = 2024, score = 5.0), item("NoYear", score = 9.0), item("Named (2024)", score = 7.5))
        val f = SearchFilters(yearFrom = 2020, minScore = 7)
        val r = f.applyTo(list)
        assertEquals(listOf("New", "Named (2024)"), r.items.map { it.name })
        assertEquals(1, r.unknown) // NoYear: doesn't say its year
        assertEquals(2, r.dropped)
        val shown = f.copy(showUnknown = true).applyTo(list)
        assertEquals(listOf("New", "NoYear", "Named (2024)"), shown.items.map { it.name })
    }

    @Test fun kindAndFormat_fromTheExtensionTypeLabel() {
        val list = listOf(item("M", type = "Movie"), item("S", type = "TV series"), item("A", type = "Anime"), item("O", type = "OVA"), item("V"))
        assertEquals(listOf("M"), SearchFilters(kinds = setOf(Kind.MOVIE)).applyTo(list).items.map { it.name })
        assertEquals(listOf("A", "O"), SearchFilters(kinds = setOf(Kind.ANIME)).applyTo(list).items.map { it.name })
        assertEquals(listOf("O"), SearchFilters(formats = setOf(Format.OVA)).applyTo(list).items.map { it.name })
        assertEquals(1, SearchFilters(kinds = setOf(Kind.MOVIE)).applyTo(list).unknown) // "V" has no type
    }

    @Test fun statusGenresSeason_comeFromSearchMeta() {
        val a = item("Frieren"); val b = item("Naruto"); val c = item("Quiet")
        SearchMeta.put("A", a.url, SearchMeta.Meta(status = Status.AIRING, genres = listOf("Adventure", "Fantasy"), season = Season.FALL))
        SearchMeta.put("A", b.url, SearchMeta.Meta(status = Status.FINISHED, genres = listOf("Action")))
        val f = SearchFilters(statuses = setOf(Status.AIRING), genres = setOf("Fantasy"))
        val r = f.applyTo(listOf(a, b, c), SearchMeta::of)
        assertEquals(listOf("Frieren"), r.items.map { it.name })
        assertEquals(1, r.unknown) // Quiet says nothing
        assertEquals(listOf("Frieren"), SearchFilters(season = Season.FALL).applyTo(listOf(a, b), SearchMeta::of).items.map { it.name })
    }

    @Test fun genreAliases_sciFiMatchesScienceFiction() {
        assertTrue(SearchFilters.genreMatches("Sci-Fi", "Science Fiction"))
        assertTrue(SearchFilters.genreMatches("Sci-Fi", "Sci-Fi & Fantasy"))
        assertTrue(SearchFilters.genreMatches("Mahou Shoujo", "Magical Girl"))
        assertFalse(SearchFilters.genreMatches("Action", "Drama"))
    }

    @Test fun episodes_rangeFromTheResult() {
        val list = listOf(item("Short", eps = 12), item("Long", eps = 500), item("?"))
        val r = SearchFilters(episodesMin = 2, episodesMax = 26).applyTo(list)
        assertEquals(listOf("Short"), r.items.map { it.name }); assertEquals(1, r.unknown)
    }

    @Test fun extensions_onlyThosePicked_neverUnknown() {
        val list = listOf(item("x", api = "A"), item("y", api = "B"))
        val r = SearchFilters(extensions = setOf("B")).applyTo(list)
        assertEquals(listOf("y"), r.items.map { it.name }); assertEquals(0, r.unknown)
    }

    @Test fun sorts_aToZIgnoresThe_topRated_newest_unknownLast() {
        val list = listOf(item("The Zebra", score = 6.0, year = 2010), item("Apple", score = 9.0), item("Mango", score = null, year = 2024))
        assertEquals(listOf("Apple", "Mango", "The Zebra"), SearchFilters(sort = Sort.A_Z).applyTo(list).items.map { it.name })
        assertEquals(listOf("The Zebra", "Mango", "Apple"), SearchFilters(sort = Sort.Z_A).applyTo(list).items.map { it.name })
        assertEquals(listOf("Apple", "The Zebra", "Mango"), SearchFilters(sort = Sort.TOP_RATED).applyTo(list).items.map { it.name })
        assertEquals(listOf("Mango", "The Zebra", "Apple"), SearchFilters(sort = Sort.NEWEST).applyTo(list).items.map { it.name })
        assertEquals(listOf("The Zebra", "Mango", "Apple"), SearchFilters(sort = Sort.OLDEST).applyTo(list).items.map { it.name })
        // Extensions report no popularity: match order kept.
        assertEquals(list, SearchFilters(sort = Sort.POPULAR).applyTo(list).items)
    }

    @Test fun yearInName_onlyBracketed() {
        assertEquals(2021, SearchFilters.yearInName("Dune (2021)"))
        assertEquals(2019, SearchFilters.yearInName("Joker [2019]"))
        assertNull(SearchFilters.yearInName("2001: A Space Odyssey"))
        assertNull(SearchFilters.yearInName("Show (Dub)"))
    }

    @Test fun encodeDecode_roundTrip_andBadInputIsDefault() {
        val f = SearchFilters(sort = Sort.TRENDING, kinds = setOf(Kind.ANIME), yearFrom = 2020, yearTo = 2024, statuses = setOf(Status.AIRING, Status.UPCOMING),
            minScore = 7, formats = setOf(Format.TV), genres = setOf("Action", "Slice of Life"), services = setOf(8, 337), extensions = setOf("Hue"),
            season = Season.SPRING, episodesMin = 13, episodesMax = 26, showUnknown = true)
        assertEquals(f, SearchFilters.decode(f.encode()))
        assertEquals(SearchFilters(), SearchFilters.decode("not json"))
        assertEquals(SearchFilters(), SearchFilters.decode(null))
        // Swapped years are put right, unknown genres and out-of-range scores dropped.
        val c = SearchFilters(yearFrom = 2024, yearTo = 2001, genres = setOf("action", "Nope"), minScore = 42).cleaned()
        assertEquals(2001, c.yearFrom); assertEquals(2024, c.yearTo); assertEquals(setOf("Action"), c.genres); assertNull(c.minScore)
    }

    @Test fun countAndActive() {
        assertFalse(SearchFilters().active)
        assertTrue(SearchFilters(sort = Sort.A_Z).active); assertFalse(SearchFilters(sort = Sort.A_Z).narrows)
        assertEquals(4, SearchFilters(sort = Sort.POPULAR, genres = setOf("Action", "Drama"), yearFrom = 2020, yearTo = 2024).count)
    }

    // endregion

    // region the native lane

    private class S(values: Array<String>) : AnimeFilter.Sort("Sort by", values)
    private class Sel(name: String, values: Array<String>) : AnimeFilter.Select<String>(name, values)
    private class Cb(name: String) : AnimeFilter.CheckBox(name)
    private class Tri(name: String) : AnimeFilter.TriState(name)
    private class G(name: String, list: List<AnimeFilter<*>>) : AnimeFilter.Group<AnimeFilter<*>>(name, list)

    @Test fun native_setsSortStatusGenresByName() {
        val sort = S(arrayOf("Relevance", "Most viewed", "Latest", "Title"))
        val status = Sel("Status", arrayOf("All", "Ongoing", "Completed"))
        val year = Sel("Year", arrayOf("All", "2023", "2024"))
        val action = Cb("Action"); val comedy = Cb("Comedy"); val scifi = Tri("Science Fiction")
        val genres = G("Genres", listOf(action, comedy, scifi))
        val other = Sel("Language", arrayOf("Sub", "Dub"))
        val f = SearchFilters(sort = Sort.POPULAR, statuses = setOf(Status.FINISHED), genres = setOf("Action", "Sci-Fi"), yearFrom = 2024, yearTo = 2024)
        val n = NativeFilters.applyAnime(listOf(sort, status, year, genres, other), f)
        assertEquals(1, sort.state?.index)
        assertEquals(2, status.state); assertEquals(2, year.state)
        assertTrue(action.state); assertFalse(comedy.state); assertEquals(AnimeFilter.TriState.STATE_INCLUDE, scifi.state)
        assertEquals(0, other.state)
        assertEquals(5, n)
    }

    @Test fun native_aToZIsAscending_noFiltersTouchesNothing() {
        val sort = S(arrayOf("Popular", "Name"))
        NativeFilters.applyAnime(listOf(sort), SearchFilters(sort = Sort.A_Z))
        assertEquals(AnimeFilter.Sort.Selection(1, true), sort.state)
        val untouched = S(arrayOf("Popular", "Name"))
        assertEquals(0, NativeFilters.applyAnime(listOf(untouched), SearchFilters()))
        assertNull(untouched.state)
    }

    @Test fun native_cacheKey_emptyWithoutFilters_differsWithThem() {
        assertEquals("", NativeFilters.key(SearchFilters()))
        assertEquals("", NativeFilters.key(SearchFilters(minScore = 7))) // score is checked here, not sent to the site
        assertTrue(NativeFilters.key(SearchFilters(sort = Sort.POPULAR)).isNotEmpty())
        assertTrue(NativeFilters.key(SearchFilters(genres = setOf("Action"))) != NativeFilters.key(SearchFilters(genres = setOf("Drama"))))
    }

    // endregion

    // region the catalogue lane

    @Test fun aniList_variablesCarryEveryFilter() {
        val v = CatalogueSearch.aniVars("", SearchFilters(sort = Sort.TRENDING, statuses = setOf(Status.AIRING), formats = setOf(Format.TV, Format.SHORT),
            genres = setOf("Action"), yearFrom = 2023, yearTo = 2024, season = Season.FALL, minScore = 7, episodesMin = 13, episodesMax = 26))!!
        assertEquals("TRENDING_DESC", v.getJSONArray("sort").getString(0))
        assertEquals("RELEASING", v.getJSONArray("status").getString(0))
        assertEquals(listOf("TV", "TV_SHORT"), (0 until 2).map { v.getJSONArray("format").getString(it) })
        assertEquals("Action", v.getJSONArray("genre").getString(0))
        assertEquals(20221231, v.getInt("after")); assertEquals(20250101, v.getInt("before"))
        assertEquals("FALL", v.getString("season")); assertEquals(69, v.getInt("score"))
        assertEquals(12, v.getInt("epMin")); assertEquals(27, v.getInt("epMax"))
        assertFalse(v.has("search"))
        assertEquals("SEARCH_MATCH", CatalogueSearch.aniVars("frieren", SearchFilters(minScore = 8))!!.getJSONArray("sort").getString(0))
    }

    @Test fun aniList_sitsOutWhenItCannotAnswer() {
        assertNull(CatalogueSearch.aniVars("x", SearchFilters(kinds = setOf(Kind.MOVIE))))
        assertNull(CatalogueSearch.aniVars("x", SearchFilters(services = setOf(8))))
        assertNull(CatalogueSearch.aniVars("x", SearchFilters(genres = setOf("Western"))))
        assertNull(CatalogueSearch.aniVars("x", SearchFilters(formats = setOf(Format.DOCUMENTARY))))
        assertNull(CatalogueSearch.aniVars("", SearchFilters()))
    }

    @Test fun tmdb_kindsAndWhy() {
        assertEquals(listOf("movie", "tv") to null, CatalogueSearch.tmdbKinds("", SearchFilters(genres = setOf("Drama"))))
        assertEquals(CatalogueSearch.Skip.TMDB_ANIME_ONLY, CatalogueSearch.tmdbKinds("", SearchFilters(season = Season.FALL)).second)
        assertEquals(CatalogueSearch.Skip.TMDB_ANIME_ONLY, CatalogueSearch.tmdbKinds("", SearchFilters(genres = setOf("Mecha"))).second)
        assertEquals(CatalogueSearch.Skip.TMDB_SERVICES_WITH_WORDS, CatalogueSearch.tmdbKinds("dune", SearchFilters(services = setOf(8))).second)
        assertEquals(listOf("movie") to CatalogueSearch.Skip.TMDB_SERIES_STATUS, CatalogueSearch.tmdbKinds("", SearchFilters(statuses = setOf(Status.FINISHED))))
        assertEquals(listOf("tv") to null, CatalogueSearch.tmdbKinds("", SearchFilters(kinds = setOf(Kind.SERIES))))
    }

    @Test fun tmdb_discoverQuery_mapsGenresServicesYearsScore() {
        val q = CatalogueSearch.tmdbQuery("movie", SearchFilters(sort = Sort.TOP_RATED, genres = setOf("Sci-Fi"), services = setOf(8), yearFrom = 2020, minScore = 7), "BD")!!
        assertEquals(HubDiscover.Sort.TOP, q.sort); assertEquals(listOf(878), q.genres); assertEquals(listOf(8), q.providers)
        assertEquals("BD", q.region); assertEquals(2020, q.yearFrom); assertEquals(7, q.minRating)
        assertEquals(listOf(10765), CatalogueSearch.tmdbQuery("tv", SearchFilters(genres = setOf("Sci-Fi")), "US")!!.genres)
        assertEquals(HubDiscover.Sort.UPCOMING, CatalogueSearch.tmdbQuery("movie", SearchFilters(statuses = setOf(Status.UPCOMING)), "US")!!.sort)
    }

    @Test fun tmdb_keeps_checksWhatTheHubCouldNot() {
        val today = LocalDate.of(2026, 11, 29)
        fun it(year: Int?, rating: Double?, date: LocalDate?, genres: List<String> = listOf("Drama")) =
            HubDiscover.Item("T", "movie", 1, null, year, date, rating, null, genres, false)
        assertTrue(CatalogueSearch.tmdbKeeps(it(2024, 7.5, null), SearchFilters(yearFrom = 2020, minScore = 7), today))
        assertFalse(CatalogueSearch.tmdbKeeps(it(2019, 7.5, null), SearchFilters(yearFrom = 2020), today))
        assertFalse(CatalogueSearch.tmdbKeeps(it(2024, null, null), SearchFilters(minScore = 6), today))
        assertTrue(CatalogueSearch.tmdbKeeps(it(2027, null, LocalDate.of(2027, 3, 1)), SearchFilters(statuses = setOf(Status.UPCOMING)), today))
        assertFalse(CatalogueSearch.tmdbKeeps(it(2024, null, LocalDate.of(2024, 3, 1)), SearchFilters(statuses = setOf(Status.UPCOMING)), today))
        assertFalse(CatalogueSearch.tmdbKeeps(it(2024, 8.0, null, listOf("Comedy")), SearchFilters(genres = setOf("Drama")), today))
    }

    @Test fun merge_takesTurns_orSortsForReal() {
        fun h(n: String, f: CatalogueSearch.From, score: Double?, year: Int?) =
            CatalogueSearch.Hit(OnlineItem(n, "u$n", f.name, null), f, year, score, null, null, null, null, emptyList())
        val a = listOf(h("a1", CatalogueSearch.From.ANILIST, 8.0, 2020), h("a2", CatalogueSearch.From.ANILIST, 6.0, 2024))
        val b = listOf(h("b1", CatalogueSearch.From.TMDB, 9.0, 2010))
        assertEquals(listOf("a1", "b1", "a2"), CatalogueSearch.merge(a, b, Sort.POPULAR).map { it.item.name })
        assertEquals(listOf("b1", "a1", "a2"), CatalogueSearch.merge(a, b, Sort.TOP_RATED).map { it.item.name })
        assertEquals(listOf("a2", "a1", "b1"), CatalogueSearch.merge(a, b, Sort.NEWEST).map { it.item.name })
    }

    private fun aniData() = JSONObject().put("Page", JSONObject().put("media", JSONArray()
        .put(JSONObject().put("id", 154587).put("title", JSONObject().put("romaji", "Sousou no Frieren").put("english", "Frieren: Beyond Journey's End"))
            .put("format", "TV").put("status", "FINISHED").put("seasonYear", 2023).put("averageScore", 90).put("popularity", 500000)
            .put("episodes", 28).put("coverImage", JSONObject().put("large", "https://img/f.jpg")).put("genres", JSONArray(listOf("Adventure", "Fantasy"))))
        .put(JSONObject().put("title", JSONObject().put("romaji", "no id")))))

    @Test fun aniHits_parsed_brokenRowsSkipped() {
        val hits = CatalogueSearch.aniHits(aniData())
        assertEquals(1, hits.size)
        val h = hits[0]
        assertEquals("Frieren: Beyond Journey's End", h.item.name); assertEquals(2023, h.year); assertEquals(9.0, h.score!!, 0.001)
        assertEquals(Status.FINISHED, h.status); assertEquals(Format.TV, h.format); assertEquals(28, h.episodes); assertEquals(154587, h.aniId)
    }

    @Test fun run_asksBothCatalogues_withTheFilters_andReportsAFailure() = runBlocking {
        HubDiscover.baseForTest = "https://hub.test"
        var aniVars: JSONObject? = null
        // The movie and TV pages are asked for at the same time (Dispatchers.IO): a plain list can lose one of the two adds.
        val hubPaths = java.util.concurrent.ConcurrentLinkedQueue<String>()
        MetaCache.aniList = { _, v -> aniVars = v; aniData() }
        MetaCache.hubGet = { p -> hubPaths += p
            JSONObject().put("items", JSONArray().put(JSONObject().put("type", if ("type=tv" in p) "tv" else "movie").put("id", "tm:7")
                .put("title", "Drama Film").put("year", 2024).put("rating", 7.8).put("genres", JSONArray(listOf("Drama"))))).toString() }
        val r = CatalogueSearch.run("", SearchFilters(sort = Sort.POPULAR, yearFrom = 2023, genres = setOf("Drama")), "BD")
        assertEquals(2022 * 10000 + 1231, aniVars!!.getInt("after"))
        assertTrue(hubPaths.any { it.startsWith("/discover?type=movie") && "genre=18" in it && "year_from=2023" in it })
        assertTrue(hubPaths.any { it.startsWith("/discover?type=tv") && "genre=18" in it })
        assertEquals(setOf(CatalogueSearch.From.ANILIST, CatalogueSearch.From.TMDB), r.hits.map { it.from }.toSet())
        assertTrue(r.failed.isEmpty())

        MetaCache.aniList = { _, _ -> throw java.io.IOException("down") }
        val r2 = CatalogueSearch.run("frieren", SearchFilters(minScore = 7), "BD")
        assertEquals(setOf(CatalogueSearch.From.ANILIST), r2.failed)
        assertTrue(hubPaths.any { it.startsWith("/search?q=frieren") })
    }

    // endregion
}
