/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.SearchResponseList
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.mainPageOf
import com.lagradost.cloudstream3.newHomePageResponse
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newMovieSearchResponse
import com.lagradost.cloudstream3.newSearchResponseList
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.YumixDefaults
import dev.asfakul.yumeiro.sources.SourceHub
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * Q2 (r52, owner: "a setting to choose the catalogue at the start", like Zangetsu): Settings → Video quality &
 * playback → "Yumix opens on". Real app, two local extensions (no network). The mode is written to the profile's
 * saved settings (as the setting does), so this test runs unchanged on the code before the fix (fail-before).
 *  a: "Ask at start" with a saved pick → Yumix shows the source list by itself and does not jump to the pick.
 *  b: "All sources" with a saved pick → Yumix opens on the mix, no list.
 *  c: "Last used" (default) → Yumix opens on the saved pick (B18 unchanged).
 * Log tag YuQ2: Q2_RESULT_A/B/C PASS.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class Q2YumixOpenModeDeviceTest {
    private val hang = HangDumpRule()
    val rule = createAndroidComposeRule<MainActivity>()

    /**
     * r52 (run 49023897139, c_ also failed on the old code): Yumix is the start page, so it was built with the
     * settings of the moment MainActivity started, before @Before or the test body wrote them. A person's saved
     * settings exist before the app starts; so the sources and the saved state are now set up before the launch.
     */
    private val prep = object : TestWatcher() {
        override fun starting(description: Description) {
            SourceHub.publishVideo(BRIDGE, SourceHub.Ecosystem.CLOUDSTREAM, listOf(Local(A, "Yu Q2 Film A"), Local(B, "Yu Q2 Film B")))
            OnlineRepository.clearCaches()
            when {
                description.methodName.startsWith("a_") -> savedState("ask", B)
                description.methodName.startsWith("b_") -> savedState("all", B)
                else -> savedState(null, B)
            }
        }
    }
    @get:Rule val chain: RuleChain = RuleChain.outerRule(hang).around(prep).around(rule)
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = inst.targetContext
    private fun log(s: String) = Log.i("YuQ2", s)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun waitTag(tag: String, ms: Long = 30_000) {
        val ok = runCatching { rule.waitUntil(ms) { has(tag) }; true }.getOrDefault(false)
        assertTrue("no '$tag' after ${ms}ms · ${FirstRun.onScreen(rule)}", ok)
    }

    private class Local(override var name: String, private val film: String) : MainAPI() {
        override var mainUrl = "https://${name.lowercase().replace(' ', '-')}.invalid"
        override val hasMainPage = true
        override val supportedTypes = setOf(TvType.Movie)
        override val mainPage = mainPageOf("$mainUrl/latest" to "Latest")
        override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse =
            newHomePageResponse(request.name, listOf(newMovieSearchResponse(film, "$mainUrl/film", TvType.Movie)))
        override suspend fun search(query: String, page: Int): SearchResponseList = newSearchResponseList(emptyList(), false)
        override suspend fun load(url: String): LoadResponse = newMovieLoadResponse(film, url, TvType.Movie, url)
    }

    private companion object {
        const val BRIDGE = "yu-q2-open"
        const val A = "YuQ2 Alpha"
        const val B = "YuQ2 Beta"
    }

    /** What the setting saves: the mode and the last pick, in the profile's Yumix settings; read back like a new start. */
    private fun savedState(mode: String?, pick: String?) {
        ctx.getSharedPreferences(dev.asfakul.yumeiro.profiles.Profiles.prefsName(ctx, "yumix_defaults"), Context.MODE_PRIVATE).edit().apply {
            if (mode == null) remove("open_mode") else putString("open_mode", mode)
            if (pick == null) remove("picked") else putString("picked", pick)
        }.commit()
        YumixDefaults.resetForTest()
        YumixDefaults.init(ctx)
    }

    @Before fun setUp() {
        runCatching { inst.uiAutomation.grantRuntimePermission(ctx.packageName, "android.permission.POST_NOTIFICATIONS") }
        FirstRun.toTabs(rule)
    }

    @After fun tearDown() { savedState(null, null); SourceHub.remove(BRIDGE) }

    private fun openYumix() {
        FirstRun.tapVisible(rule, "nav_tab_yumix"); rule.waitForIdle()
        FirstRun.tapVisible(rule, "quick_card_hues"); rule.waitForIdle()
        waitTag("online_filter", 120_000)
    }

    /** The page settled for [ms]: what it opened on, and whether the source list came up. */
    private fun settle(ms: Long = 6_000): Pair<String?, Boolean> {
        val end = SystemClock.uptimeMillis() + ms
        var sheet = false
        while (SystemClock.uptimeMillis() < end) { rule.waitForIdle(); if (has("online_filter_sheet")) sheet = true; SystemClock.sleep(150) }
        return dev.asfakul.yumeiro.ui.screens.online.YumixPick.selected.value to sheet
    }

    private fun openProviders() {
        val heads = rule.onAllNodes(SemanticsMatcher("provider header") { n ->
            n.config.getOrElseNullable(SemanticsProperties.TestTag) { null }?.startsWith("online_filter_provider_") == true
        }, true).fetchSemanticsNodes().map { it.config[SemanticsProperties.TestTag] }
        heads.forEach { h -> val node = rule.onNodeWithTag(h, true); runCatching { node.performScrollTo() }; node.performClick(); rule.waitForIdle() }
        log("opened provider headers: $heads")
        rule.waitUntil(10_000) { has("online_filter_$A") }
    }

    @Test fun a_askAtStartShowsTheSourceList() {
        openYumix()
        val (on, sheet) = settle()
        log("Q2_A opened on=$on sheet=$sheet")
        FirstRun.shot("q2_a_ask")
        assertTrue("the source list opens by itself", sheet)
        assertEquals("does not jump to the last pick", null, on)
        openProviders() // r44 N8: sources sit under one collapsed header per provider
        val row = rule.onAllNodesWithTag("online_filter_$A", true)[0]
        runCatching { row.performScrollTo() }
        row.performClick(); rule.waitForIdle()
        rule.waitUntil(30_000) { dev.asfakul.yumeiro.ui.screens.online.YumixPick.selected.value == A }
        log("Q2_RESULT_A PASS")
    }

    @Test fun b_allSourcesOpensTheMix() {
        openYumix()
        val (on, sheet) = settle()
        log("Q2_B opened on=$on sheet=$sheet")
        assertEquals("opens on the mix", null, on)
        assertTrue("no list", !sheet)
        log("Q2_RESULT_B PASS")
    }

    @Test fun c_lastUsedOpensOnThePick() {
        openYumix()
        val ok = runCatching { rule.waitUntil(60_000) { dev.asfakul.yumeiro.ui.screens.online.YumixPick.selected.value == B }; true }.getOrDefault(false)
        log("Q2_C opened on=${dev.asfakul.yumeiro.ui.screens.online.YumixPick.selected.value}")
        assertTrue("Last used opens on $B", ok)
        assertTrue("no list", !settle(2_000).second)
        log("Q2_RESULT_C PASS")
    }
}
