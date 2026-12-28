/*
 * Copyright (C) 2026 Yumeiro contributors.
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.newMovieLoadResponse
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.meta.TitleFacts
import dev.asfakul.yumeiro.online.meta.TitlePagePrefs
import dev.asfakul.yumeiro.online.meta.TrackerRatings
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CopyOnWriteArrayList

/**
 * 22-Dec items 29 and 31 on a phone / TV emulator: the real title page shows Kitsu's score (the JSON Kitsu sends for
 * a MAL id, served through the app's fetch hook), then the real Settings page turns Trakt off, moves MyAnimeList to
 * the front and hides the poster, and the title page follows at once. Fail-before: no Kitsu chip, no such settings.
 * Log tag R71_TITLE_PAGES, RESULT_TITLE_PAGES PASS.
 */
@RunWith(AndroidJUnit4::class)
class R71TitlePagesDeviceTest {
    @get:Rule val rule = createComposeRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("R71_TITLE_PAGES", s)

    private val run = (System.currentTimeMillis() % 100_000).toInt()
    private val imdb = "tt71${run.toString().padStart(5, '0')}"
    private val aniList = 971_000 + run
    private val mal = 71_000 + run
    private val asked = CopyOnWriteArrayList<String>()
    private val oldHub = TitleFacts.hubGet
    private val oldAl = TitleFacts.aniList
    private val oldHttp = TrackerRatings.http
    private var oldTrakt: String? = null

    private inner class Source : MainAPI() {
        override var name = "YuR71 Title Pages"
        override var mainUrl = "https://r71tp.invalid"
        override val supportedTypes = setOf(TvType.Movie)
        override suspend fun load(url: String): LoadResponse = newMovieLoadResponse("R71 Title Page Film", url, TvType.Movie, url) {
            with(LoadResponse) { addImdbId(imdb); addAniListId(aniList) }
            posterUrl = "https://r71tp.invalid/poster.jpg"
        }
    }

    @Before fun setUp() {
        dev.asfakul.yumeiro.online.OnlineRuntime.init(ctx)
        dev.asfakul.yumeiro.online.OnlineSettings.init(ctx)
        TitlePagePrefs.init(ctx)
        TitlePagePrefs.update(ctx) { TitlePagePrefs.State() }
        oldTrakt = dev.asfakul.yumeiro.online.OnlineSettings.secret("trakt_client")
        dev.asfakul.yumeiro.online.OnlineSettings.setSecret(ctx, "trakt_client", "r71client")
        TitleFacts.hubGet = { null }
        TitleFacts.aniList = { q, _ -> if (q.contains("averageScore")) JSONObject("""{"Media":{"averageScore":76,"idMal":$mal}}""") else null }
        TrackerRatings.http = { url, _ ->
            asked += url
            when {
                url.endsWith("/v4/anime/$mal") -> """{"data":{"mal_id":$mal,"score":8.62,"scored_by":9000}}"""
                url.contains("/mappings?") && url.contains("externalId%5D=$mal") ->
                    """{"data":[{"id":"1","type":"mappings","attributes":{"externalSite":"myanimelist/anime","externalId":"$mal"}}],"included":[{"id":"9","type":"anime","attributes":{"averageRating":"83.06"}}]}"""
                url.endsWith("/movies/$imdb/ratings") -> """{"rating":7.4321,"votes":3400}"""
                else -> null
            }
        }
    }

    @After fun down() {
        TitleFacts.hubGet = oldHub; TitleFacts.aniList = oldAl; TrackerRatings.http = oldHttp; TrackerRatings.resetForTests()
        dev.asfakul.yumeiro.online.OnlineSettings.setSecret(ctx, "trakt_client", oldTrakt)
        TitlePagePrefs.update(ctx) { TitlePagePrefs.State() }
    }

    private fun chip(text: String) = rule.onAllNodes(hasText(text, substring = true) and hasAnyAncestor(hasTestTag("online_detail_ratings")), useUnmergedTree = true)
        .fetchSemanticsNodes()
    private fun tagged(t: String) = rule.onAllNodesWithTag(t, true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(what: String, ms: Long = 30_000, ok: () -> Boolean) {
        runCatching { rule.waitUntil(ms) { ok() } }.onFailure { throw AssertionError("timed out: $what · asked=$asked") }
    }
    /** Reading order in the chips' FlowRow: line first, then left to right. */
    private fun before(a: String, b: String): Boolean {
        val x = chip(a).first().boundsInRoot; val y = chip(b).first().boundsInRoot
        return x.top < y.top - 4 || (kotlin.math.abs(x.top - y.top) <= 4 && x.left < y.left)
    }

    @Test fun settingsChooseTheScoresAndThePosterOnTheTitlePage() {
        val api = Source()
        SourceHub.publishVideo(BRIDGE, SourceHub.Ecosystem.CLOUDSTREAM, listOf(api))
        OnlineRepository.clearCaches()
        val d = runBlocking { OnlineRepository.load(api, "https://r71tp.invalid/title/$run") }
        var settings by mutableStateOf(false)
        rule.setContent {
            MTPlayerTheme {
                if (settings) Column(Modifier.verticalScroll(rememberScrollState())) { dev.asfakul.yumeiro.ui.screens.settings.TitlePageSettings() }
                else dev.asfakul.yumeiro.ui.screens.online.OnlineDetailScreen(d.api, d.url, onBack = {}, onOpenTitle = {}, onOpenExtensions = {})
            }
        }
        waitFor("Kitsu, MyAnimeList and Trakt chips") { listOf("Kitsu", "MyAnimeList", "Trakt", " 8.3", " 8.6", " 7.4").all { chip(it).isNotEmpty() } }
        assertTrue("Kitsu's real mark", tagged("brand_mark_kitsu"))
        assertTrue("the poster is shown", tagged("online_detail_poster"))
        assertTrue("default order: AniList before MyAnimeList", before("AniList", "MyAnimeList"))
        log("RESULT_KITSU PASS asked=${asked.size}")

        settings = true
        rule.onNodeWithTag("tp_switch_trakt").performScrollTo().performClick()
        repeat(TitlePagePrefs.Service.entries.size) {
            val up = rule.onNodeWithTag("tp_up_mal").performScrollTo()
            if (TitlePagePrefs.state.value.order.first() != TitlePagePrefs.Service.MAL) up.performClick()
        }
        rule.onNodeWithTag("tp_poster").performScrollTo().performClick()
        rule.waitForIdle()
        val s = TitlePagePrefs.state.value
        assertTrue("Trakt off", TitlePagePrefs.Service.TRAKT in s.off)
        assertTrue("MyAnimeList first: ${s.order}", s.order.first() == TitlePagePrefs.Service.MAL)
        assertFalse("poster off", s.poster)

        settings = false
        waitFor("chips again") { chip("MyAnimeList").isNotEmpty() && chip("Kitsu").isNotEmpty() }
        assertTrue("Trakt hidden", chip("Trakt").isEmpty())
        assertTrue("MyAnimeList now before AniList", before("MyAnimeList", "AniList"))
        assertFalse("poster hidden", tagged("online_detail_poster"))
        log("RESULT_TITLE_PAGES PASS")
    }

    private companion object { const val BRIDGE = "yu-r71-title-pages" }
}
