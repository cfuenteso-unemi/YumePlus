/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.newMovieLoadResponse
import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.OnlineSettings
import dev.asfakul.yumeiro.online.meta.TitleFacts
import dev.asfakul.yumeiro.online.meta.TrackerRatings
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.ui.screens.library.ShelfCard
import dev.asfakul.yumeiro.ui.screens.library.ShelfLayout
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CopyOnWriteArrayList

/**
 * 22-Dec item 5 "show tracker ratings directly in Yumeiro" on a phone / TV emulator. A source title (an anime with an
 * IMDb, TMDB and AniList id) opens on the real title page; each tracker's answer is the JSON that tracker sends,
 * served through the app's own fetch hooks (no network): TMDB (hub), AniList, MyAnimeList (Jikan), Trakt and the
 * person's own Refract rating appear as named chips beside IMDb. The saved title keeps the score for its Library
 * poster, which shows it. Real accounts: MANUAL_TESTS M69-5. Fail-before: old code has none of these chips or badges.
 * Log tag R69_RATINGS, RESULT_RATINGS PASS.
 */
@RunWith(AndroidJUnit4::class)
class R69RatingsDeviceTest {
    @get:Rule val rule = createComposeRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("R69_RATINGS", s)

    private val run = (System.currentTimeMillis() % 100_000).toInt()
    private val imdb = "tt69${run.toString().padStart(5, '0')}"
    private val tmdb = 690_000 + run
    private val aniList = 960_000 + run
    private val mal = 69_000 + run
    private val asked = CopyOnWriteArrayList<String>()

    private val oldHub = TitleFacts.hubGet
    private val oldAl = TitleFacts.aniList
    private val oldHttp = TrackerRatings.http
    private var oldTrakt: String? = null
    private var oldRefract: String? = null

    private inner class Source : MainAPI() {
        override var name = "YuR69 Ratings"
        override var mainUrl = "https://r69.invalid"
        override val supportedTypes = setOf(TvType.Movie)
        override suspend fun load(url: String): LoadResponse = newMovieLoadResponse("R69 Ratings Film", url, TvType.Movie, url) {
            with(LoadResponse) { addImdbId(imdb); addTMDbId(tmdb.toString()); addAniListId(aniList) }
        }
    }

    @Before fun setUp() {
        // The app's start-up: CloudStream's id keys (without them AniList / IMDb ids share one key).
        dev.asfakul.yumeiro.online.OnlineRuntime.init(ctx)
        OnlineSettings.init(ctx)
        oldTrakt = OnlineSettings.secret("trakt_client"); oldRefract = OnlineSettings.secret("refract_key")
        OnlineSettings.setSecret(ctx, "trakt_client", "r69client")
        OnlineSettings.setSecret(ctx, "refract_key", "rfk_r69testkey0000")
        TitleFacts.hubGet = { path -> asked += "hub $path"; if (path.contains("id=$tmdb")) """{"rating":7.6,"votes":420,"companies":[]}""" else null }
        TitleFacts.aniList = { q, v -> asked += "anilist $v"; if (q.contains("averageScore")) JSONObject("""{"Media":{"averageScore":84,"idMal":$mal}}""") else null }
        TrackerRatings.http = { url, headers ->
            asked += "get $url"
            when {
                url.endsWith("/v4/anime/$mal") -> """{"data":{"mal_id":$mal,"score":8.31,"scored_by":9000}}"""
                url.endsWith("/movies/$imdb/ratings") && headers["trakt-api-key"] == "r69client" && headers["trakt-api-version"] == "2" ->
                    """{"rating":8.1234,"votes":3400,"distribution":{"10":1}}"""
                url.contains("/v1/ratings?target=movie") && headers["Authorization"] == "Bearer rfk_r69testkey0000" ->
                    """{"data":[{"target":"movie","value":9,"work":{"type":"movie","is_anime":true,"ids":{"refract":"r69","tmdb":$tmdb,"imdb":"$imdb","tvdb":null},"title":"R69","original_title":"R69","year":2026}}],"next_cursor":null,"has_more":false}"""
                else -> null
            }
        }
    }

    @After fun down() {
        TitleFacts.hubGet = oldHub; TitleFacts.aniList = oldAl; TrackerRatings.http = oldHttp; TrackerRatings.resetForTests()
        OnlineSettings.setSecret(ctx, "trakt_client", oldTrakt); OnlineSettings.setSecret(ctx, "refract_key", oldRefract)
    }

    private fun shown(text: String) = rule.onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    /** [text] inside the page's ratings row (not the links or tabs that also name the trackers). */
    private fun chip(text: String) = rule.onAllNodes(
        androidx.compose.ui.test.hasText(text, substring = true) and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("online_detail_ratings")),
        useUnmergedTree = true,
    ).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(what: String, ms: Long = 30_000, ok: () -> Boolean) {
        runCatching { rule.waitUntil(ms) { ok() } }.onFailure { throw AssertionError("timed out: $what · asked=$asked") }
    }

    @Test fun titlePageShowsEveryTrackersScoreAndTheLibraryPosterKeepsIt() {
        val api = Source()
        SourceHub.publishVideo(BRIDGE, SourceHub.Ecosystem.CLOUDSTREAM, listOf(api))
        OnlineRepository.clearCaches()
        // IMDb as the free sources gave it (cached; after clearCaches, which empties the data cache), so the page asks
        // no real server. Clock-tick safe: the cache drops entries written in the same millisecond as the clear.
        dev.asfakul.yumeiro.cache.DataCache.init(ctx)
        assertTrue("data cache on (Settings)", dev.asfakul.yumeiro.cache.DataCache.Settings.enabled)
        val cleared = System.currentTimeMillis(); while (System.currentTimeMillis() <= cleared) java.util.concurrent.locks.LockSupport.parkNanos(100_000)
        dev.asfakul.yumeiro.cache.DataCache.write("facts", imdb, """{"rating":8.0,"votes":120000}""")
        val url = "https://r69.invalid/title/$run"
        val d = runBlocking { OnlineRepository.load(api, url) }
        assertEquals(aniList, d.aniListId)
        OnlineBookmarks.ensureLoaded(ctx)
        OnlineBookmarks.save(ctx, OnlineItem(d.name, d.url, d.api, null))
        var page by mutableStateOf(true)
        rule.setContent {
            MTPlayerTheme {
                if (page) dev.asfakul.yumeiro.ui.screens.online.OnlineDetailScreen(d.api, d.url, onBack = {}, onOpenTitle = {}, onOpenExtensions = {})
                else ShelfCard(d.name, null, ShelfLayout.Card.STANDARD, "r69_shelf", onClick = {}) { dev.asfakul.yumeiro.ui.components.ScoredCover(OnlineBookmarks.get(d.api, d.url)?.score) {} }
            }
        }
        val facts = runBlocking { TitleFacts.load(ctx, d) }
        log("facts rating=${facts.rating} ratings=${facts.ratings} imdb=${d.imdbId} tmdb=${d.tmdbId}")
        assertEquals("IMDb from the cached free sources", 8.0, facts.rating ?: 0.0, 0.0)
        waitFor("rating chips") { listOf("TMDB", "AniList", "MyAnimeList", "Trakt", "Your Refract").all(::chip) }
        assertTrue("IMDb chip", rule.onAllNodesWithTag("online_detail_imdb", true).fetchSemanticsNodes().isNotEmpty())
        // 22-Dec item 12: every chip shows its source's real mark (Simple Icons) or logo, never letters in a box.
        fun tagged(t: String) = rule.onAllNodesWithTag(t, true).fetchSemanticsNodes().isNotEmpty()
        val marks = listOf("imdb", "tmdb", "mal", "anilist", "trakt").filterNot { tagged("brand_mark_$it") }
        assertTrue("real marks on the rating chips, missing: $marks", marks.isEmpty())
        assertTrue("Refract's own logo on its chip", tagged("brand_logo_refract"))
        assertTrue("no letters as a mark", !tagged("brand_letters_imdb") &&
            rule.onAllNodes(androidx.compose.ui.test.hasTestTag("online_detail_ratings"), true).fetchSemanticsNodes().isNotEmpty())
        log("RESULT_MARKS PASS")
        // Each with the tracker's own number, nothing rounded up: AniList 84 % → 8.4, Trakt 8.1234 → 8.1, Refract 9/10.
        listOf(" 8.0", " 7.6", " 8.4", " 8.3", " 8.1", " 9.0").forEach { assertTrue("score $it shown", chip(it)) }
        log("chips shown; asked=$asked")
        assertTrue("Trakt asked with Yumeiro's client id: $asked", asked.any { it.contains("/movies/$imdb/ratings") })
        assertTrue("MyAnimeList by the MAL id AniList gave: $asked", asked.any { it.endsWith("/v4/anime/$mal") })

        // The saved title keeps the page's first community score (IMDb 8.0) for its Library poster.
        waitFor("bookmark score") { OnlineBookmarks.get(d.api, d.url)?.score == 8.0 }
        page = false
        waitFor("poster badge") { rule.onAllNodesWithTag("poster_score", true).fetchSemanticsNodes().isNotEmpty() && shown("8.0") }
        log("library poster shows 8.0")
        OnlineBookmarks.remove(ctx, d.api, d.url)
        log("RESULT_RATINGS PASS")
    }

    private companion object { const val BRIDGE = "yu-r69-ratings" }
}
