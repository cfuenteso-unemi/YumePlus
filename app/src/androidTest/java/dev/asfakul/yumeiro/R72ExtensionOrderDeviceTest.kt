/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.util.Log
import android.view.KeyEvent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.ExtensionOrder
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 22-Dec item 38 (owner: "custom extension reordering in Show videos from: drag to reorder, saved per profile,
 * the order is the source priority, works with the D-pad on TV").
 *
 * The real Yumix "Show videos from" sheet: Reorder › move the first extension down (arrow), drag the new first one
 * down by its handle (touch) or press the arrow with the D-pad (TV), Save. The saved order must be what the sheet
 * showed, must survive a restart of the store, and must be the order the feed asks its providers in.
 * Old code: there is no Reorder row (online_filter-reorder), so the first wait fails.
 * Log tag YuR72Order.
 */
@RunWith(AndroidJUnit4::class)
class R72ExtensionOrderDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private val tv get() = ctx.packageManager.hasSystemFeature("android.software.leanback")
    private fun log(m: String) = Log.i("YuR72Order", m)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun wait(what: String, ms: Long = 30_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r72order_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }
    private var before: List<String> = emptyList()
    private var hubWasOn = true

    @Before fun setUp() {
        FirstRun.toTabs(rule)
        runBlocking {
            ExtensionManager.ensureLoaded(ctx)
            // Run 51447873327: a fresh emulator has only the built-in Yumeiro source; the editor needs three rows to
            // move (a, b, c). Two small real extensions (CNC Verse repo, ~40 KB each) make a list worth ordering.
            val names = com.lagradost.cloudstream3.APIHolder.allProviders.map { it.name }
            for ((name, url) in EXTRA_SOURCES) if (names.none { it.contains(name, true) }) runCatching {
                ExtensionManager.installFromUrl(ctx, url, dev.asfakul.yumeiro.online.ExtensionReview.Mode.AUTO)
            }.onFailure { log("extra source $name install failed: $it") }
        }
        ExtensionOrder.init(ctx)
        before = ExtensionOrder.order.value
        rule.runOnUiThread { ExtensionOrder.set(ctx, emptyList()) }
        hubWasOn = dev.asfakul.yumeiro.sources.hub.YumeiroHub.switchedOn(ctx)
        if (!hubWasOn) dev.asfakul.yumeiro.sources.hub.YumeiroHub.setEnabled(ctx, true)
    }

    @After fun restore() {
        rule.runOnUiThread { ExtensionOrder.set(ctx, before) }
        if (!hubWasOn) runCatching { dev.asfakul.yumeiro.sources.hub.YumeiroHub.setEnabled(ctx, false) }
    }

    /** The editor's rows top to bottom (by their place on screen). */
    private fun rows(): List<String> {
        val pre = "online_filter_order_row_"
        return rule.onAllNodes(SemanticsMatcher("row") { it.config.contains(SemanticsProperties.TestTag) && it.config[SemanticsProperties.TestTag].startsWith(pre) }, true)
            .fetchSemanticsNodes().sortedBy { it.boundsInRoot.top }.map { it.config[SemanticsProperties.TestTag].removePrefix(pre) }
    }

    private fun openEditor() {
        FirstRun.dismissPrompts(rule)
        FirstRun.tapVisible(rule, "nav_tab_yumix"); rule.waitForIdle()
        runCatching { FirstRun.tapVisible(rule, "quick_card_hues", 3_000) }; rule.waitForIdle()
        wait("Yumix with its filter", 180_000) { has("online_filter") }
        wait("extensions settled", 300_000) { ExtensionManager.state.value.ready }
        FirstRun.tapVisible(rule, "online_filter")
        wait("the Show videos from sheet") { has("online_filter_sheet") }
        wait("the Reorder row (item 38)") { has("online_filter-reorder") }
        FirstRun.shot("r72order_sheet")
        rule.onAllNodesWithTag("online_filter-reorder", true)[0].performClick(); rule.waitForIdle()
        wait("the order editor") { has("online_filter_order") && rows().size >= 3 }
    }

    private fun press(tag: String) {
        val n = rule.onAllNodesWithTag(tag, true)[0]
        if (tv) {
            // As with a remote: focus the arrow, then OK.
            n.performSemanticsAction(SemanticsActions.RequestFocus); rule.waitForIdle()
            InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
        } else n.performClick()
        rule.waitForIdle()
    }

    @Test fun theOrderIsSavedAndIsTheFeedOrder() = runBlocking<Unit> {
        openEditor()
        val start = rows()
        log("start: ${start.take(5)}")
        val (a, b, c) = start
        press("online_filter_order_down_$a")
        wait("$a moved below $b") { rows().take(2) == listOf(b, a) }
        if (!tv) {
            // A real drag on the handle: the new top row ($b) down by 1.4 rows lands below $a.
            rule.onAllNodesWithTag("online_filter_order_handle_$b", true)[0].performTouchInput {
                swipe(center, center.copy(y = center.y + height * 1.6f), durationMillis = 900)
            }
            rule.waitForIdle()
            wait("$b dragged below $a") { rows().take(2) == listOf(a, b) }
            press("online_filter_order_down_$a")
        } else {
            // With the remote: $a back up with its up arrow, then down again (the top row's up arrow is off).
            press("online_filter_order_up_$a")
            wait("$a back on top") { rows().take(2) == listOf(a, b) }
            press("online_filter_order_down_$a")
        }
        wait("top two are $b, $a") { rows().take(3) == listOf(b, a, c) }
        val shown = rows()
        FirstRun.shot("r72order_editor")
        press("online_filter_order_save")
        wait("saved") { ExtensionOrder.order.value.take(3) == listOf(b, a, c) }
        log("saved: ${ExtensionOrder.order.value.take(5)}")

        // Kept across a restart of the store (the saved file of this profile).
        ExtensionOrder.resetForTest(); ExtensionOrder.init(ctx)
        assertEquals(shown.take(3), ExtensionOrder.order.value.take(3))

        // The feed asks its providers in this order.
        val feed = ExtensionManager.feedProviders(false, false).map { it.name }
        val want = ExtensionOrder.order.value.filter { it in feed }
        assertEquals("feed order", want, feed.filter { it in want })
        log("feed: ${feed.take(5)}")

        // Opening the editor again shows the saved order; Default order clears it.
        wait("sheet back") { has("online_filter-reorder") }
        rule.onAllNodesWithTag("online_filter-reorder", true)[0].performClick(); rule.waitForIdle()
        wait("editor shows the saved order") { rows().take(3) == listOf(b, a, c) }
        press("online_filter_order_reset")
        wait("default order") { ExtensionOrder.order.value.isEmpty() }
        log("R72_ORDER PASS tv=$tv")
    }

    private companion object {
        const val CNC = "https://raw.githubusercontent.com/NivinCNC/CNCVerse-Cloud-Stream-Extension/builds/"
        val EXTRA_SOURCES = listOf("Clown" to CNC + "ClownIPTVProvider.cs3", "Radio" to CNC + "RadioIndiaProvider.cs3")
    }
}
