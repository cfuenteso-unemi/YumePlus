/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToLog
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.asfakul.yumeiro.data.model.AudioTrack
import dev.asfakul.yumeiro.intel.Interest
import dev.asfakul.yumeiro.online.OnlineItem
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 22-Dec items 58 / 60 / 63 on a real device, with the app's own composables:
 * - long-press a poster > Not interested: the poster leaves the (Home-filtered) row at once;
 * - Settings > Privacy > Manage my feedback > Remove: it comes back;
 * - a queued song's menu > Don't play again: it leaves the queue and stays out of every new queue.
 * Log tag YuR58; one line "R58_RESULT PASS".
 */
@RunWith(AndroidJUnit4::class)
class R58FeedbackDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val rule = createComposeRule()
    private val appCtx get() = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private fun log(s: String) = Log.i("YuR58", s)
    private fun count(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().size }.getOrDefault(0)

    private val items = listOf(
        OnlineItem(name = "R58 Alpha", url = "https://example.invalid/r58/alpha", api = "R58Api", posterUrl = null, type = "Movie"),
        OnlineItem(name = "R58 Beta", url = "https://example.invalid/r58/beta", api = "R58Api", posterUrl = null, type = "Movie"),
    )
    private val songs = listOf(
        AudioTrack(id = "r58_s0", title = "R58 Song Zero", artist = "R58 Artist", album = "", durationMs = 1000, uri = ""),
        AudioTrack(id = "r58_s1", title = "R58 Song One", artist = "R58 Other", album = "", durationMs = 1000, uri = ""),
    )

    @After fun clear() { runCatching { Interest.clearAll(appCtx, null) } }

    @Test fun notInterestedHidesManageRestoresDontPlayAgain() {
        val ctx = appCtx
        Interest.clearAll(ctx, null)
        val removed = mutableListOf<Int>()
        val ops = dev.asfakul.yumeiro.ui.screens.player.QueueOps({ removed += it }, { _, _ -> })
        rule.waitForIdle()
        rule.setContent {
            dev.asfakul.yumeiro.ui.theme.MTPlayerTheme {
                val snap by Interest.state.collectAsState()
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Row {
                        dev.asfakul.yumeiro.ui.screens.online.interestFilter(snap, items).forEach {
                            dev.asfakul.yumeiro.ui.screens.online.PosterCard(it, onClick = {})
                        }
                    }
                    dev.asfakul.yumeiro.ui.screens.player.QueueSongMenu(songs[1], 1, 0, ops)
                    dev.asfakul.yumeiro.ui.screens.settings.ManageFeedbackCard()
                }
            }
        }
        val shown = runCatching { rule.waitUntil(15_000) { count("online_poster") == 2 }; true }.getOrDefault(false)
        log("shown=$shown posters=${count("online_poster")} alphaText=${runCatching { rule.onAllNodesWithText("R58 Alpha", useUnmergedTree = true).fetchSemanticsNodes().size }.getOrDefault(-1)} marks=${Interest.state.value.marks.size}")
        if (!shown) { FirstRun.shot("r58_missing"); runCatching { rule.onRoot(useUnmergedTree = true).printToLog("YuR58") } }
        assertTrue("two posters shown", shown)
        FirstRun.shot("r58_before")

        rule.onAllNodesWithTag("online_poster", true)[0].performTouchInput { longClick() }
        rule.waitUntil(10_000) { count("fb_not_interested") > 0 }
        rule.onAllNodesWithTag("fb_not_interested", true)[0].performClick()
        rule.waitUntil(10_000) { count("online_poster") == 1 }
        log("after Not interested posters=${count("online_poster")}")
        FirstRun.shot("r58_hidden")
        assertEquals("Not interested removes the poster at once", 1, count("online_poster"))

        rule.waitUntil(10_000) { count("feedback_remove") > 0 }
        rule.onAllNodesWithTag("feedback_remove", true)[0].performScrollTo().performClick()
        rule.waitUntil(10_000) { count("online_poster") == 2 }
        log("after Manage remove posters=${count("online_poster")}")
        assertEquals("Manage my feedback > Remove brings it back", 2, count("online_poster"))

        rule.onAllNodesWithTag("queue_menu_1", true)[0].performScrollTo().performClick()
        rule.waitUntil(10_000) { count("queue_dont_play") > 0 }
        rule.onAllNodesWithTag("queue_dont_play", true)[0].performClick()
        rule.waitUntil(10_000) { removed.isNotEmpty() }
        val now = System.currentTimeMillis()
        val kept = Interest.playable(Interest.snapshot(ctx), songs, null, now) { it.id to it.artist }
        log("removed=$removed kept=${kept.map { it.id }}")
        FirstRun.shot("r58_queue")
        assertEquals("Don't play again removes it from the queue", listOf(1), removed)
        assertEquals("and keeps it out of new queues", listOf("r58_s0"), kept.map { it.id })
        log("R58_RESULT PASS")
    }
}
