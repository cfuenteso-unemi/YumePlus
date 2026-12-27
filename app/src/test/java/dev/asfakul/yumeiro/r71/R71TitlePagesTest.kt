/*
 * Copyright (C) 2026 Yumeiro contributors.
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 */
package dev.asfakul.yumeiro.r71

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.online.meta.TitleFacts.Rating
import dev.asfakul.yumeiro.online.meta.TitlePagePrefs
import dev.asfakul.yumeiro.online.meta.TitlePagePrefs.Service
import dev.asfakul.yumeiro.online.meta.TrackerRatings
import dev.asfakul.yumeiro.ui.screens.online.DetailTab
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 22-Dec items 29 and 31: Settings → Title pages & ratings, and Kitsu's score. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class R71TitlePagesTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val all = listOf(
        Rating("IMDb", 8.1, votes = 1000), Rating("HiAnime", 7.9), Rating("TMDB", 8.0), Rating("MyAnimeList", 8.6),
        Rating("Kitsu", 8.3), Rating(TrackerRatings.REFRACT_OWN, 9.0), Rating("Trakt", 8.2),
    )

    @After fun reset() { TitlePagePrefs.resetForTest(); ctx.getSharedPreferences("title_page", Context.MODE_PRIVATE).edit().clear().commit() }

    @Test fun everyScoreIsShownByDefaultInTheDefaultOrder() {
        val shown = TitlePagePrefs.arrange(all, TitlePagePrefs.State()).map { it.source }
        assertEquals(listOf("HiAnime", "IMDb", "TMDB", "Trakt", "MyAnimeList", "Kitsu", TrackerRatings.REFRACT_OWN), shown)
    }

    @Test fun aServiceTurnedOffIsNotShownAndTheOrderIsThePersons() {
        TitlePagePrefs.setShown(ctx, Service.IMDB, false)
        TitlePagePrefs.setShown(ctx, Service.SOURCE, false)
        repeat(9) { TitlePagePrefs.move(ctx, Service.MAL, -1) } // to the top (clamped)
        val shown = TitlePagePrefs.arrange(all, TitlePagePrefs.state.value).map { it.source }
        assertEquals(listOf("MyAnimeList", "TMDB", "Trakt", "Kitsu", TrackerRatings.REFRACT_OWN), shown)
    }

    @Test fun theChoicesAreKeptAcrossARestart() {
        TitlePagePrefs.setShown(ctx, Service.KITSU, false)
        TitlePagePrefs.move(ctx, Service.REFRACT, -8)
        TitlePagePrefs.update(ctx) { it.copy(poster = false, posterSize = TitlePagePrefs.PosterSize.LARGE, people = false, posterScores = false) }
        TitlePagePrefs.resetForTest() // a new process
        TitlePagePrefs.init(ctx)
        val s = TitlePagePrefs.state.value
        assertTrue(Service.KITSU in s.off)
        assertEquals(Service.REFRACT, s.order.first())
        assertFalse(s.poster); assertFalse(s.people); assertFalse(s.posterScores)
        assertEquals(TitlePagePrefs.PosterSize.LARGE, s.posterSize)
        assertTrue(s.related && s.similar && s.progress && s.ageRating)
    }

    @Test fun aSavedOrderSurvivesUnknownNamesAndGainsNewServices() {
        val s = TitlePagePrefs.decode("KITSU,GONE,IMDB,KITSU", "TRAKT,NOPE")
        assertEquals(listOf(Service.KITSU, Service.IMDB), s.order.take(2))
        assertEquals(Service.entries.toSet(), s.order.toSet())
        assertEquals(Service.entries.size, s.order.size)
        assertEquals(setOf(Service.TRAKT), s.off)
    }

    @Test fun tabsTurnedOffAreLeftOut() {
        val tabs = DetailTab.available(episodes = true, details = true, relations = true, cast = true, production = true, trailer = true,
            overview = true, characters = true, similar = true, staff = true)
        val off = DetailTab.shownBy(TitlePagePrefs.State(people = false, related = false, similar = false), tabs)
        assertEquals(listOf(DetailTab.EPISODES, DetailTab.OVERVIEW, DetailTab.DETAILS, DetailTab.PRODUCTION, DetailTab.TRAILER), off)
        assertEquals(tabs, DetailTab.shownBy(TitlePagePrefs.State(), tabs))
    }

    @Test fun kitsuScoreIsReadFromItsMapping() {
        // The real answer for MAL 5114 (Fullmetal Alchemist: Brotherhood), 2026-12-24, trimmed.
        val body = """{"data":[{"id":"412","type":"mappings","attributes":{"externalSite":"myanimelist/anime","externalId":"5114"}}],
            "included":[{"id":"3936","type":"anime","attributes":{"averageRating":"83.06","canonicalTitle":"Fullmetal Alchemist: Brotherhood"}}]}"""
        assertEquals(Rating("Kitsu", 8.3, 10), TrackerRatings.parseKitsu(body))
        assertNull(TrackerRatings.parseKitsu("""{"data":[],"included":[]}"""))
        assertNull(TrackerRatings.parseKitsu("""{"included":[{"type":"anime","attributes":{"averageRating":null}}]}"""))
        assertNull(TrackerRatings.parseKitsu("not json"))
    }
}
