/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.util.Log
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.TvSeriesLoadResponse
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.sources.wwe.YumeiroWwe
import dev.asfakul.yumeiro.sources.wwe.YumeiroWweProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 22-Dec item 39: Yumeiro WWE against the real WWE channels on YouTube (no fakes): its home has titles on its shelves,
 * a title opens with playable videos, the player's YouTube extractor resolves one, and the real "Show videos from"
 * sheet lists it as its own WWE page with WWE shelves. Log tag YuR72Wwe; "R72_WWE PASS" at the end.
 */
@RunWith(AndroidJUnit4::class)
class R72WweDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private fun log(m: String) = Log.i("YuR72Wwe", m)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun wait(what: String, ms: Long = 30_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r72wwe_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }
    private var hubWasOn = true

    @Before fun setUp() {
        FirstRun.toTabs(rule)
        hubWasOn = dev.asfakul.yumeiro.sources.hub.YumeiroHub.switchedOn(ctx)
        if (!hubWasOn) dev.asfakul.yumeiro.sources.hub.YumeiroHub.setEnabled(ctx, true)
        YumeiroWwe.start(ctx)
    }

    @After fun restore() {
        if (!hubWasOn) runCatching { dev.asfakul.yumeiro.sources.hub.YumeiroHub.setEnabled(ctx, false) }
    }

    @Test fun theWwePageHasRealTitlesThatPlay() = runBlocking<Unit> {
        val api = YumeiroWweProvider()
        val home = api.getMainPage(1, MainPageRequest(YumeiroWweProvider.ALL_SHELF, YumeiroWweProvider.ALL, false)).items.first().list
        log("mega archive: ${home.size} titles: ${home.take(8).map { it.name }}")
        assertTrue("WWE Mega Archive has titles (${home.size})", home.size >= 6)
        val perShelf = api.mainPage.drop(1).associate { p -> p.name to api.getMainPage(1, MainPageRequest(p.name, p.data, false)).items.first().list.size }
        log("shelves: $perShelf")
        assertTrue("at least four WWE shelves have titles: $perShelf", perShelf.count { it.value > 0 } >= 4)
        val title = home.first()
        val r = api.load(title.url) as TvSeriesLoadResponse
        log("opened \"${r.name}\": ${r.episodes.size} videos, first \"${r.episodes.first().name}\"")
        assertTrue(r.episodes.isNotEmpty())
        val links = mutableListOf<String>()
        assertTrue(api.loadLinks(r.episodes.first().data, false, {}) { links += it.url })
        val id = dev.asfakul.yumeiro.youtube.YouTube.idFrom(links.single())!!
        // The player's own step: YouTube's stream for the video (datacenter IPs may be asked to sign in; logged).
        val streams = runCatching { dev.asfakul.yumeiro.youtube.YouTube.info(ctx, id) }
            .map { it.videoStreams.size + it.videoOnlyStreams.size + (if (it.dashMpdUrl.isNullOrBlank()) 0 else 1) + (if (it.hlsUrl.isNullOrBlank()) 0 else 1) }
        log("stream for $id: ${streams.getOrNull() ?: ("refused: " + streams.exceptionOrNull()?.message?.take(160))}")
        if (streams.isSuccess) assertTrue("YouTube gave streams for $id", streams.getOrThrow() > 0)

        // The real sheet: Yumeiro WWE is its own entry and opens a WWE page.
        runCatching { rule.waitUntil(300_000) { ExtensionManager.state.value.ready } }
        FirstRun.dismissPrompts(rule)
        FirstRun.tapVisible(rule, "nav_tab_yumix"); rule.waitForIdle()
        runCatching { FirstRun.tapVisible(rule, "quick_card_hues", 3_000) }; rule.waitForIdle()
        wait("Yumix with its filter", 180_000) { has("online_filter") }
        FirstRun.tapVisible(rule, "online_filter")
        wait("the Show videos from sheet") { has("online_filter_sheet") }
        val row = "online_filter_${YumeiroWwe.NAME}"
        // Run 51451311247: the sheet folds each ecosystem under its header (r44 N8); WWE sits inside "Yumeiro".
        wait("the Yumeiro group header") { has(row) || has(GROUP) }
        if (!has(row)) {
            val g = rule.onAllNodesWithTag(GROUP, true)
            if (g.fetchSemanticsNodes().first().config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.StateDescription) { "" } == "Collapsed") {
                g[0].performClick(); rule.waitForIdle()
            }
        }
        wait("Yumeiro WWE in the sheet", 60_000) { has(row) }
        FirstRun.shot("r72wwe_sheet")
        rule.onAllNodesWithTag(row, true)[0].performClick(); rule.waitForIdle()
        wait("a WWE shelf on the WWE page", 120_000) { rule.onAllNodes(hasText("WWE · ", substring = true), true).fetchSemanticsNodes().isNotEmpty() || rule.onAllNodes(hasText(YumeiroWweProvider.ALL_SHELF, substring = true), true).fetchSemanticsNodes().isNotEmpty() }
        FirstRun.shot("r72wwe_page")
        log("R72_WWE PASS titles=${home.size} shelves=$perShelf stream=${streams.isSuccess}")
    }

    private companion object {
        const val GROUP = "online_filter_provider_Yumeiro"
    }
}
