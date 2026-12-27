/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.asfakul.yumeiro.ui.feed.FeedCardKey
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * r33 item 29 in the real app: scroll Yumix down, open a title (Stream Details), press Back. Yumix must come back
 * exactly where it was: the same cards on screen at the same place, no loading placeholders, no jump to the top.
 * Log tag YuR33Back; R33BACK_RESULT_A PASS.
 */
@RunWith(AndroidJUnit4::class)
class GroupR33YumixBackDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private fun log(s: String) = Log.i("YuR33Back", s)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun settle(ms: Long = 900) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r33_back_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }
    private val screenH by lazy { rule.onAllNodes(androidx.compose.ui.test.isRoot(), true).fetchSemanticsNodes().maxOf { it.size.height } }

    /** The feed cards on screen, as key -> top (px), placed nodes only. */
    private fun cards(): Map<String, Float> = rule.onAllNodes(SemanticsMatcher.keyIsDefined(FeedCardKey), true).fetchSemanticsNodes()
        .filter { n -> generateSequence(n) { it.parent }.all { it.layoutInfo.isPlaced } }
        .mapNotNull { n -> n.config.getOrElseNullable(FeedCardKey) { null }?.let { it to n.boundsInRoot } }
        .filter { (_, b) -> b.bottom > 0 && b.top < screenH && b.width > 0 }
        .groupBy({ it.first }, { it.second.top }).filterValues { it.size == 1 }.mapValues { it.value[0] }

    private fun scrollValue(): Float = runCatching {
        rule.onAllNodesWithTag("online_home_list", true).fetchSemanticsNodes().first()
            .config[SemanticsProperties.VerticalScrollAxisRange].value()
    }.getOrDefault(-1f)

    /** r77 diagnostics: test tags on the path from the root to the focused node (TV: where Back put the D-pad focus). */
    private fun focusedTags(): String = runCatching {
        rule.onAllNodes(androidx.compose.ui.test.isFocused(), true).fetchSemanticsNodes().joinToString(";") { n ->
            generateSequence(n) { it.parent }.mapNotNull { it.config.getOrElseNullable(SemanticsProperties.TestTag) { null } }.toList().reversed().joinToString(">")
        }.ifEmpty { "none" }
    }.getOrDefault("?")

    private fun skeletons() = listOf("poster_row_skeleton", "online_row_skeleton", "poster_skeleton").filter { has(it) }

    @Test fun a_backFromStreamDetailsKeepsYumixWhereItWas() {
        FirstRun.toTabs(rule); settle()
        FirstRun.clickTag(rule, "nav_tab_yumix"); settle()
        wait("Yumix feed", 60_000) { has("online_home_list") }
        // Fresh install: the Yumeiro extension is off (item 35), so the feed is the built-in rows (hero, Coming up, ...).
        wait("cards in the feed", 180_000) { has("online_poster") || has("online_hero_card") || cards().isNotEmpty() }
        settle(4_000)
        // The once-a-day seasonal greeting (item 83 C) shows on a fresh install for 9 s just above the dock, where these
        // swipes start; a drag that begins on that card belongs to the card, not the feed. Close it the way a user would.
        if (has("seasonal_greeting_close")) {
            log("R33BACK closing the seasonal greeting")
            rule.onAllNodesWithTag("seasonal_greeting_close", true)[0].performClick()
            wait("seasonal greeting closed", 10_000) { !has("seasonal_greeting") }
            settle()
        }
        repeat(4) {
            rule.onAllNodesWithTag("online_home_list", true)[0].performTouchInput { swipeUp(startY = bottom * 0.8f, endY = bottom * 0.3f, durationMillis = 450) }
            settle(1_200)
        }
        wait("a poster on screen after scrolling", 60_000) { cards().keys.any { it.isNotEmpty() } }
        settle(2_000)
        // Pick a poster in the middle of the screen: the one most on screen with its centre on screen
        // (TV posters are tall next to a 540 dp screen).
        fun pick(): Int {
            val nodes = rule.onAllNodesWithTag("online_poster", true).fetchSemanticsNodes()
            return nodes.withIndex().filter { (_, n) -> val c = (n.boundsInRoot.top + n.boundsInRoot.bottom) / 2f; n.layoutInfo.isPlaced && c > screenH * 0.15f && c < screenH * 0.9f }
                .maxByOrNull { (_, n) -> minOf(n.boundsInRoot.bottom, screenH.toFloat()) - maxOf(n.boundsInRoot.top, 0f) }?.index ?: -1
        }
        var i = pick()
        assertTrue("a poster in the middle of the screen", i >= 0)
        if (Edition.isTv) {
            // On TV the person reaches a card with the D-pad first: it is focused (and scrolled fully into view)
            // before OK opens it, so "where it was" is the screen with that card focused.
            rule.onAllNodesWithTag("online_poster", true)[i].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
            settle(1_500)
            log("R33BACK focus after RequestFocus: ${focusedTags()}")
        }
        val before = cards(); val sBefore = scrollValue()
        log("R33BACK before scroll=$sBefore cards=${before.size} ${before.entries.take(6)}")
        FirstRun.shot("r33_back_a_before")
        assertTrue("the feed scrolled down (scroll $sBefore)", sBefore > 200f)
        if (Edition.isTv) {
            val focused = rule.onAllNodes(androidx.compose.ui.test.hasTestTag("online_poster") and androidx.compose.ui.test.isFocused(), true)
            assertTrue("a poster has the D-pad focus", focused.fetchSemanticsNodes().isNotEmpty())
            @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
            focused[0].performKeyInput { pressKey(androidx.compose.ui.input.key.Key.DirectionCenter) }
        } else rule.onAllNodesWithTag("online_poster", true)[i].performClick()
        wait("Stream Details opened", 60_000) { has("online_detail_screen") }
        settle(2_500)
        FirstRun.shot("r33_back_a_details")
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        // The first frames back: what the user sees at once.
        val samples = ArrayList<String>()
        var firstBack: Map<String, Float>? = null; var firstScroll = -1f; var sawSkeleton = false
        val t0 = SystemClock.uptimeMillis()
        while (SystemClock.uptimeMillis() - t0 < 3_000) {
            rule.waitForIdle()
            if (has("online_home_list") && !has("online_detail_screen")) {
                val c = cards(); val s = scrollValue(); val sk = skeletons()
                if (sk.isNotEmpty()) sawSkeleton = true
                if (firstBack == null && c.isNotEmpty()) { firstBack = c; firstScroll = s }
                samples += "${SystemClock.uptimeMillis() - t0}ms scroll=$s cards=${c.size} sk=$sk focus=${focusedTags()}"
            }
            SystemClock.sleep(150)
        }
        val after = cards(); val sAfter = scrollValue()
        FirstRun.shot("r33_back_a_after")
        samples.forEach { log("R33BACK sample $it") }
        log("R33BACK after scroll=$sAfter first=$firstScroll cards=${after.size} ${after.entries.take(6)}")
        val common = before.keys intersect after.keys
        val moved = common.map { abs(after[it]!! - before[it]!!) }
        log("R33BACK common=${common.size} moved=${moved.take(8)}")
        assertTrue("no loading placeholders after Back", !sawSkeleton)
        assertTrue("the same cards are back on screen (${common.size} of ${before.size})", before.isNotEmpty() && common.size >= (before.size + 1) / 2)
        assertTrue("they stand where they were (moved $moved)", moved.all { it <= 24f })
        assertTrue("the first frame back is already at the old spot (scroll $firstScroll vs $sBefore)", firstScroll > 0f && abs(firstScroll - sBefore) <= maxOf(48f, sBefore * 0.05f))
        log("R33BACK_RESULT_A PASS")
    }
}
