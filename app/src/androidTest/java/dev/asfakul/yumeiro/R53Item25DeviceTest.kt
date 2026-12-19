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
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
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
import dev.asfakul.yumeiro.ui.components.NavCapsule
import dev.asfakul.yumeiro.ui.screens.online.OnlineWatchPanel
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r53 item 25: the tab bar under the player (Details, Subtitles, Download, Like, More). The lit pill must sit evenly
 * inside the capsule, the same inset on the sides as on top and bottom (the bottom navigation bar's 8 dp), and every
 * segment on the bar's centre line. Log tag YuR53I25; R53_I25 lines; shots r53_i25_*.
 */
@RunWith(AndroidJUnit4::class)
class R53Item25DeviceTest {
    @get:Rule val compose = createComposeRule()
    private val density get() = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density
    private fun log(s: String) = Log.i("YuR53I25", s)

    private val eps = (1..4).map { OnlineEpisode("r53p-e$it", "Bar $it", 1, it, null, null, 24) }
    private val detail = OnlineDetail(
        api = "R53Bar", url = "https://r53.invalid/bar", name = "R53 Bar Show", kind = OnlineKind.ANIME, type = "Anime",
        posterUrl = null, backgroundUrl = null, posterHeaders = emptyMap(), plot = "A bar.", year = 2026, tags = emptyList(),
        durationMin = 24, score = null, contentRating = null, playData = null, episodes = mapOf("" to eps), seasonNames = emptyMap(),
        recommendations = emptyList(),
    )

    @After fun tearDown() { OnlineSession.setStateForTest(null) }

    // r57: a failure here is logged, not only swallowed (TV34 run 50093943965 crashed later in a draw with "measure
    // layout" left open, which is what an exception thrown inside a measure the test started looks like).
    private fun bounds(tag: String): Rect? = runCatching { compose.onAllNodesWithTag(tag, true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot }
        .onFailure { Log.e("YuR53I25", "bounds($tag) failed", it) }.getOrNull()
    private fun waitFor(ms: Long, ok: () -> Boolean): Boolean {
        val end = SystemClock.uptimeMillis() + ms
        while (SystemClock.uptimeMillis() < end) { compose.waitForIdle(); if (runCatching(ok).onFailure { Log.e("YuR53I25", "wait check failed", it) }.getOrDefault(false)) return true; SystemClock.sleep(100) }
        return runCatching(ok).getOrDefault(false)
    }
    private fun click(tag: String) = compose.onNodeWithTag(tag, true).let { n ->
        if (Edition.isTv) n.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) else n.performClick()
    }

    private fun open() {
        OnlineSession.setStateForTest(OnlineSession.State(api = "R53Bar", detail = detail, version = "", episodes = eps, index = 0,
            phase = OnlineSession.Phase.PLAYING, linksDone = true,
            links = listOf(dev.asfakul.yumeiro.online.OnlineLink("R53 link", "R53Bar", "https://r53.invalid/b.m3u8", null, 1080, true, false, emptyMap()))))
        compose.setContent { FirstRun.AppBackground { Box(Modifier.fillMaxSize()) { OnlineWatchPanel(player = null, onOpenItem = {}) } } }
        waitFor(8_000) { bounds("online_watch_tabs") != null }
        runCatching { compose.onNodeWithTag("online_watch_panel", true).performScrollToKey("tabs") }
        SystemClock.sleep(600); compose.waitForIdle()
    }

    /** Insets of the lit pill (segment width x the capsule pill height, centred in the segment) inside the bar, in dp. */
    private fun insets(seg: Rect, bar: Rect): List<Float> {
        val pillH = NavCapsule.Height.value * density
        val top = seg.center.y - pillH / 2f - bar.top
        val bottom = bar.bottom - (seg.center.y + pillH / 2f)
        return listOf(seg.left - bar.left, top, bottom, bar.right - seg.right).map { it / density }
    }

    @Test fun a_litPillSitsEvenlyInsideTheBar() {
        open()
        val bar = bounds("online_watch_tabs")
        val first = bounds("online_watch_tab_details")
        val more = bounds("online_watch_more")
        FirstRun.shot("r53_i25_details")
        assertTrue("bar and segments are there · $bar $first $more", bar != null && first != null && more != null)
        val i = insets(first!!, bar!!)
        val m = insets(more!!, bar)
        log("R53_I25 bar=$bar details=$first more=$more insets(details l,t,b)=${i.take(3)} moreRight=${m[3]} density=$density")
        val tol = 1.5f
        assertTrue("pill side inset equals its top inset · l=${i[0]} t=${i[1]}", kotlin.math.abs(i[0] - i[1]) < tol)
        assertTrue("pill top and bottom insets are equal · t=${i[1]} b=${i[2]}", kotlin.math.abs(i[1] - i[2]) < tol)
        assertTrue("the end segment has the same inset as the start one · start=${i[0]} end=${m[3]}", kotlin.math.abs(i[0] - m[3]) < tol)
        assertTrue("the inset is the bottom navigation bar's (8 dp) · ${i[0]}", kotlin.math.abs(i[0] - 8f) < tol)
        log("R53_I25_RESULT_A PASS")
    }

    @Test fun b_everyTabSitsOnTheCentreLine() {
        open()
        val tags = listOf("online_watch_tab_details", "online_watch_subtitles", "online_watch_download", "online_watch_tab_rate", "online_watch_more")
        for (t in listOf("online_watch_subtitles", "online_watch_tab_details")) {
            click(t); SystemClock.sleep(700); compose.waitForIdle()
            val bar = bounds("online_watch_tabs")!!
            val segs = tags.mapNotNull { bounds(it) }
            FirstRun.shot("r53_i25_" + t.substringAfterLast('_'))
            log("R53_I25 picked=$t bar=$bar segs=$segs")
            assertTrue("all five segments · $segs", segs.size == 5)
            assertTrue("each segment centred on the bar ($t picked) · bar=${bar.center.y} ${segs.map { it.center.y }}",
                segs.all { kotlin.math.abs(it.center.y - bar.center.y) < 1.5f * density })
            assertTrue("segments touch end to end, in order · $segs", segs.zipWithNext().all { (a, b) -> b.left >= a.right - 1f && b.left - a.right < 3f * density })
        }
        log("R53_I25_RESULT_B PASS")
    }
}
