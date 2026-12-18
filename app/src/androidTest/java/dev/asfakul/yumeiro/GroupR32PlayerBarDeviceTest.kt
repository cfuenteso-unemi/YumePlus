/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineEpisode
import dev.asfakul.yumeiro.online.OnlineKind
import dev.asfakul.yumeiro.online.OnlineSession
import dev.asfakul.yumeiro.ui.screens.online.OnlineWatchPanel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r32 items 20 + 21, the action bar under the player:
 *  a. Details, Subtitles, Download, Like and More fill the whole width in that order (Download after Subtitles,
 *     out of the three-dot menu), even segments, no empty space beside More.
 *  b. Download is no longer inside the More menu.
 *  c. Picking a rating under Like leaves the Like segment filled / active (and it stays so when the page reopens).
 * Log tag YuR32Player: R32PLAYER_RESULT_<case> PASS. Shots r32_player_*.
 */
@RunWith(AndroidJUnit4::class)
class GroupR32PlayerBarDeviceTest {
    @get:Rule val compose = createComposeRule()
    private fun log(s: String) = Log.i("YuR32Player", s)
    private val density get() = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density

    private val eps = (1..6).map { OnlineEpisode("yuq-s1e$it", "Lamp $it", 1, it, null, null, 24) } +
        (1..3).map { OnlineEpisode("yuq-s2e$it", "Wick $it", 2, it, null, null, 24) }
    private val detail = OnlineDetail(
        api = "YuQuill", url = "https://yu.test/q-show", name = "Yu Quill Road", kind = OnlineKind.ANIME, type = "Anime",
        posterUrl = null, backgroundUrl = null, posterHeaders = emptyMap(), plot = "A quill maker walks the night road.",
        year = 2026, tags = listOf("Drama"), durationMin = 24, score = 8.1, contentRating = null, playData = null,
        episodes = mapOf("" to eps), seasonNames = emptyMap(), recommendations = emptyList(),
    )

    @After fun tearDown() { OnlineSession.setStateForTest(null) }

    private fun has(tag: String) = runCatching { compose.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun texts(s: String) = runCatching { compose.onAllNodesWithText(s, substring = false, useUnmergedTree = true).fetchSemanticsNodes() }.getOrDefault(emptyList())
    private fun bounds(tag: String): Rect? = runCatching { compose.onAllNodesWithTag(tag, true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot }.getOrNull()
    private fun waitFor(ms: Long, ok: () -> Boolean): Boolean {
        val end = SystemClock.uptimeMillis() + ms
        while (SystemClock.uptimeMillis() < end) { compose.waitForIdle(); if (runCatching(ok).getOrDefault(false)) return true; SystemClock.sleep(100) }
        return runCatching(ok).getOrDefault(false)
    }
    private fun open() {
        OnlineSession.setStateForTest(OnlineSession.State(api = "YuQuill", detail = detail, version = "", episodes = eps, index = 0,
            phase = OnlineSession.Phase.PLAYING, linksDone = true,
            links = listOf(dev.asfakul.yumeiro.online.OnlineLink("Yu link", "YuQuill", "https://yu.test/q.m3u8", null, 1080, true, false, emptyMap()))))
        compose.setContent { FirstRun.AppBackground { Box(Modifier.fillMaxSize()) { OnlineWatchPanel(player = null, onOpenItem = {}) } } }
        waitFor(8_000) { has("online_watch_panel") }
        canReach("tabs")
    }
    private fun click(tag: String) = compose.onNodeWithTag(tag, true).let { n ->
        if (Edition.isTv) n.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) else n.performClick()
    }
    private fun canReach(key: String) = runCatching { compose.onNodeWithTag("online_watch_panel", true).performScrollToKey(key); compose.waitForIdle(); true }.getOrDefault(false)

    private val order = listOf("online_watch_tab_details", "online_watch_subtitles", "online_watch_download", "online_watch_mylist", "online_watch_tab_rate", "online_watch_more")

    @After fun clearRating() {
        runCatching { dev.asfakul.yumeiro.intel.TasteSignals.setFeedback(InstrumentationRegistry.getInstrumentation().targetContext,
            dev.asfakul.yumeiro.intel.TasteRefs.online(detail)!!, null) }
    }

    @Test fun a_barFillsTheWidthInOrder() {
        open()
        FirstRun.shot("r32_player_a_bar")
        val bar = bounds("online_watch_tabs")
        val b = order.map { bounds(it) }
        log("R32PLAYER_A bar=$bar segs=$b density=$density")
        assertTrue("the bar and all six segments (r60: My List after Download) are there · $b", bar != null && b.all { it != null })
        val r = b.map { it!! }
        val tol = 2f * density
        assertTrue("left to right: Details, Subtitles, Download, My List, Like, More · $r", r.zipWithNext().all { (x, y) -> x.right <= y.left + 1f })
        // r44 N5: navigation-bar style: the open tab (Details) is the wide pill with its label, the rest share evenly.
        val rest = r.drop(1)
        assertTrue("the open tab is the wide one · ${r.map { it.width / density }}dp", r[0].width > rest.maxOf { it.width } * 1.5f)
        assertTrue("the others are even · ${rest.map { it.width / density }}dp", rest.all { kotlin.math.abs(it.width - rest[0].width) < tol })
        assertTrue("its label shows", has("online_watch_tab_details_label"))
        // r53 item 25: the pill sits 8 dp inside the rim on every side (as the bottom navigation bar), so 9 dp max.
        assertTrue("the first segment starts at the bar's start · $bar ${r.first()}", r.first().left - bar!!.left <= 9f * density)
        assertTrue("More ends at the bar's end, no hole beside it · $bar ${r.last()}", bar.right - r.last().right <= 9f * density)
        val screenW = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.widthPixels
        assertTrue("the bar spans the width (16 dp margins) · $bar w=$screenW", bar.width >= screenW - 34f * density)
        assertTrue("one row · $r", r.all { kotlin.math.abs(it.center.y - r[0].center.y) < tol })
        log("R32PLAYER_RESULT_A PASS")
    }

    @Test fun b_downloadIsOutOfTheMenu() {
        open()
        click("online_watch_more")
        assertTrue("the More menu opens", waitFor(5_000) { has("online_watch_more_menu") || has("watch_light") })
        val inMenu = compose.onAllNodes(hasTestTag("online_watch_download") and androidx.compose.ui.test.hasAnyAncestor(hasTestTag("online_watch_more_menu")), true).fetchSemanticsNodes().size
        FirstRun.shot("r32_player_b_menu")
        log("R32PLAYER_B downloadInMenu=$inMenu")
        assertEquals("no Download inside More", 0, inMenu)
        log("R32PLAYER_RESULT_B PASS")
    }

    @Test fun c_likeStaysFilledAfterAPick() {
        clearRating()
        open()
        fun likeState() = compose.onAllNodesWithTag("online_watch_tab_rate", true).fetchSemanticsNodes().first().config
            .getOrElse(SemanticsProperties.StateDescription) { "" }
        log("R32PLAYER_C before='${likeState()}'")
        assertEquals("not liked before a pick", "", likeState())
        click("online_watch_tab_rate")
        assertTrue("Like opens the rating picks", waitFor(5_000) { has("taste_fb_liked") })
        click("taste_fb_liked")
        assertTrue("the Like segment reads liked after the pick", waitFor(3_000) { likeState().isNotEmpty() })
        click("online_watch_tab_details")
        assertTrue("still liked on another tab", waitFor(3_000) { likeState().isNotEmpty() })
        FirstRun.shot("r32_player_c_liked")
        log("R32PLAYER_C after='${likeState()}'")
        log("R32PLAYER_RESULT_C PASS")
    }
}
