/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.newTvSeriesLoadResponse
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.ui.components.Entrance
import dev.asfakul.yumeiro.ui.components.LocalReducedMotion
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 22-Dec item 7 "add animations" (tab switches) on a phone / TV emulator: on the real title page, tapping a tab
 * (Audio and Season → Details) used to put the new tab's rows on screen in the same frame. Now they glide in from
 * the side of the tapped tab and settle, like every other in-page tab; with reduced motion they just appear.
 * Read from the row's place on screen (the graphics layer moves it), on the test clock. Fail-before: old code has
 * the row at its resting place on the first frame (dx = 0). Log tag R70_TABS, RESULT_TABS PASS.
 */
@RunWith(AndroidJUnit4::class)
class R70TabMotionDeviceTest {
    @get:Rule val rule = createComposeRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("R70_TABS", s)

    private class Source : MainAPI() {
        override var name = "YuR70 Tabs"
        override var mainUrl = "https://r70.invalid"
        override val supportedTypes = setOf(TvType.TvSeries)
        override suspend fun load(url: String): LoadResponse =
            newTvSeriesLoadResponse("R70 Tabs Series", url, TvType.TvSeries, (1..6).map { n -> newEpisode("$url/e$n") { season = 1; episode = n } }) {
                year = 2026
            }
    }

    @Before fun setUp() {
        dev.asfakul.yumeiro.online.OnlineRuntime.init(ctx)
        dev.asfakul.yumeiro.cache.DataCache.init(ctx)
    }

    private fun about(): Offset = rule.onAllNodesWithTag("online_detail_about", true).fetchSemanticsNodes().first().positionInRoot

    /** Opens the page, waits for its tabs, switches to Details and returns (first frames' offset, resting offset). */
    private fun switchToDetails(reduced: Boolean, tag: String): Pair<Offset, Offset> {
        val api = Source()
        SourceHub.publishVideo(BRIDGE, SourceHub.Ecosystem.CLOUDSTREAM, listOf(api))
        val d = runBlocking { OnlineRepository.load(api, "https://r70.invalid/series/$tag") }
        Entrance.resetForTest()
        rule.setContent {
            MTPlayerTheme {
                CompositionLocalProvider(LocalReducedMotion provides reduced) {
                    dev.asfakul.yumeiro.ui.screens.online.OnlineDetailScreen(d.api, d.url, onBack = {}, onOpenTitle = {}, onOpenExtensions = {})
                }
            }
        }
        rule.waitUntil(30_000) { rule.onAllNodesWithTag("online_tab_details", true).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("online_tab_details", true).performClick()
        repeat(3) { rule.mainClock.advanceTimeByFrame() }
        val start = about()
        rule.mainClock.advanceTimeBy(1_000)
        val rest = about()
        rule.mainClock.advanceTimeBy(500)
        assertTrue("the row settles", about() == rest)
        rule.mainClock.autoAdvance = true
        return start to rest
    }

    @Test fun aTitlePageTabSlidesInFromTheTappedSide() {
        val (start, rest) = switchToDetails(reduced = false, tag = "motion")
        val dx = start.x - rest.x
        log("start=$start rest=$rest dx=$dx")
        // Low-RAM phones skip this motion on purpose (as the feed's card entrance does): rows just appear there.
        val lowRam = Entrance.lowRam(ctx)
        val ok = if (lowRam) kotlin.math.abs(dx) < 1f else dx > 8f
        log("RESULT_TABS ${if (ok) "PASS" else "FAIL"} dx=$dx lowRam=$lowRam")
        assertTrue("Details rows come in from the right (the tab is to the right of Audio and Season): dx=$dx lowRam=$lowRam", ok)
    }

    @Test fun withReducedMotionTheRowsJustAppear() {
        val (start, rest) = switchToDetails(reduced = true, tag = "reduced")
        log("reduced start=$start rest=$rest")
        assertTrue("no movement with reduced motion: $start vs $rest", kotlin.math.abs(start.x - rest.x) < 1f)
    }

    private companion object { const val BRIDGE = "yu-r70-tabs" }
}
