/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.SearchResponseList
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newMovieSearchResponse
import com.lagradost.cloudstream3.newSearchResponseList
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.OtherSources
import dev.asfakul.yumeiro.sources.SourceHub
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r73 item 56 (StreamLah #31): a title page button searches the title on every installed source.
 *  a. the title page of a title on source Alpha has "Search all sources"; it asks for the text, filled with the title;
 *  b. the edited text is searched on every source (Alpha and Beta are both asked with it, both are listed);
 *  c. a result from Beta opens Beta's title page.
 * Log tag R73SA: R73SA_RESULT <part> PASS, RESULT PASS.
 */
@RunWith(AndroidJUnit4::class)
class R73SearchAllDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private fun log(s: String) = Log.i("R73SA", s)
    private val asked = CopyOnWriteArrayList<String>()
    private val loaded = CopyOnWriteArrayList<String>()

    private inner class Site(override var name: String, private val tag: String) : MainAPI() {
        override var mainUrl = "https://r73-$tag.yumeiro.invalid"
        override val supportedTypes = setOf(TvType.Movie)
        override suspend fun search(query: String, page: Int): SearchResponseList {
            asked += "$name|$query"
            return newSearchResponseList(listOf(newMovieSearchResponse("$query on $name", "$mainUrl/t/1", TvType.Movie)), false)
        }
        override suspend fun load(url: String): LoadResponse {
            loaded += tag
            return newMovieLoadResponse(if (tag == "alpha") "R73 Wide Title" else "R73 Beta Page", url, TvType.Movie, url)
        }
    }

    @Before fun setUp() {
        FirstRun.grant()
        OtherSources.init(ctx); OtherSources.setMode(ctx, OtherSources.Mode.OFF)
        SourceHub.publishVideo(BRIDGE, SourceHub.Ecosystem.CLOUDSTREAM, listOf(Site("YuR73 Alpha", "alpha"), Site("YuR73 Beta", "beta")))
        OnlineRepository.clearCaches()
        FirstRun.toTabs(rule)
        FirstRun.dismissPrompts(rule)
    }

    @After fun tearDown() {
        SourceHub.remove(BRIDGE)
        OtherSources.setMode(ctx, OtherSources.defaultMode(DeviceClass.lowEnd))
    }

    private fun has(t: String) = runCatching { rule.onAllNodesWithTag(t, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun hasText(t: String) = runCatching { rule.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun wait(what: String, ms: Long, cond: () -> Boolean) {
        val end = android.os.SystemClock.uptimeMillis() + ms
        var ok = false
        while (android.os.SystemClock.uptimeMillis() < end) {
            if (runCatching { cond() }.getOrDefault(false)) { ok = true; break }
            runCatching { rule.waitForIdle() }; Thread.sleep(400)
        }
        if (!ok) FirstRun.shot("r73sa_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after $ms ms) · asked=$asked · ${FirstRun.onScreen(rule)}", ok)
    }
    private fun tap(tag: String) {
        val n = rule.onAllNodesWithTag(tag, true)[0]
        if (Edition.isTv) n.performSemanticsAction(SemanticsActions.OnClick) else n.performClick()
        runCatching { rule.waitForIdle() }
    }
    private fun group(name: String) {
        runCatching { rule.onAllNodesWithTag("online_search_groups", true)[0].performScrollToKey("g_$name") }
        runCatching { rule.waitForIdle() }
    }

    // The tagged node or one inside it holds the text (merged and unmerged trees; TV api24 run 51608593636 read "").
    private fun fieldText(tag: String): String = listOf(false, true).firstNotNullOfOrNull { unmerged ->
        runCatching {
            rule.onAllNodesWithTag(tag, unmerged).fetchSemanticsNodes().firstNotNullOfOrNull { n ->
                (listOf(n) + n.children).firstNotNullOfOrNull { c -> c.config.getOrNull(SemanticsProperties.EditableText)?.text?.takeIf { it.isNotEmpty() } }
            }
        }.getOrNull()
    }.orEmpty()

    @Test fun searchTheTitleOnEverySource() {
        // a. the title page on Alpha
        wait("app open", 30_000) { com.lagradost.cloudstream3.utils.AppContextUtils.opener != null }
        rule.runOnUiThread { com.lagradost.cloudstream3.utils.AppContextUtils.opener?.invoke("https://r73-alpha.yumeiro.invalid/t/1", "YuR73 Alpha", "") }
        wait("Alpha's title page", 30_000) { has("online_detail_list") && hasText("R73 Wide Title") }
        wait("Search all sources on the title page", 10_000) { has("online_detail_search_all") }
        tap("online_detail_search_all")
        wait("the search text box", 8_000) { has("online_detail_search_all_field") }
        runCatching { rule.waitUntil(5_000) { fieldText("online_detail_search_all_field").isNotEmpty() } }
        FirstRun.shot("r73sa_a_box")
        log("R73SA box editable=" + runCatching {
            rule.onAllNodes(androidx.compose.ui.test.hasSetTextAction(), true).fetchSemanticsNodes()
                .map { "${it.config.getOrNull(SemanticsProperties.TestTag)}='${it.config.getOrNull(SemanticsProperties.EditableText)?.text}'" }
        }.getOrElse { it.toString() })
        assertEquals("the box starts with the title · ${FirstRun.onScreen(rule)}", "R73 Wide Title", fieldText("online_detail_search_all_field"))
        FirstRun.shot("r73sa_a_dialog")
        log("R73SA_RESULT a PASS")

        // b. edited text, every source
        rule.onAllNodesWithTag("online_detail_search_all_field", true)[0].performTextReplacement("R73 Wide Edited")
        runCatching { rule.waitForIdle() }
        tap("online_detail_search_all_go")
        wait("the search page", 15_000) { has("online_search_screen") }
        wait("both sources asked with the edited text", 30_000) { "YuR73 Alpha|R73 Wide Edited" in asked && "YuR73 Beta|R73 Wide Edited" in asked }
        // Once answers come the box steps aside (R31c item 9; run 51573162034 read it after that): checked only while shown.
        if (has("online_search_input") && fieldText("online_search_input").isNotEmpty())
            assertEquals("the search box shows the edited text", "R73 Wide Edited", fieldText("online_search_input"))
        // With more sources installed (TV run 51585560081 had 15) a group can be below the lazy list's composed rows.
        wait("Alpha's result listed", 20_000) { group("YuR73 Alpha"); hasText("R73 Wide Edited on YuR73 Alpha") }
        wait("Beta's result listed", 20_000) { group("YuR73 Beta"); hasText("R73 Wide Edited on YuR73 Beta") }
        FirstRun.shot("r73sa_b_results")
        log("R73SA_RESULT b PASS asked=$asked")

        // c. pick Beta
        val beta = rule.onAllNodesWithText("R73 Wide Edited on YuR73 Beta", substring = true, useUnmergedTree = true)[0]
        if (Edition.isTv) runCatching { beta.performSemanticsAction(SemanticsActions.OnClick) }.onFailure { beta.performClick() } else beta.performClick()
        // A movie result plays straight away from search (run 51576892411 opened the watch screen): Beta is the source asked.
        // The TV opens the player full screen (no side panel; run 51592845637): its loading or resolving view counts.
        wait("Beta opened (title page or player) · loaded=$loaded", 30_000) {
            "beta" in loaded && ((has("online_detail_list") && hasText("R73 Beta Page")) || has("online_watch_panel") ||
                (Edition.isTv && (has("online_watch_loading") || has("online_resolving") || has("online_resolve_error"))))
        }
        log("R73SA_RESULT c PASS")
        log("RESULT PASS")
    }

    private companion object { const val BRIDGE = "yu-r73-search-all" }
}
