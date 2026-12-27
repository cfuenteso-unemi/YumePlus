/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.ui.space.SpacePrefs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import kotlin.math.abs

/**
 * r31 §5 in the real app: the Yumix logo opens Yumeiro Space (centred title, 18 default tools, 5 a row, the
 * last row centred), a tool opens and the sheet closes, Back closes it and Yumix keeps its place, Add tool
 * edits persist, and on TV the tiles take focus. Log tag YuR31Space; R31SPACE_RESULT_<x> PASS; shots r31_space_*.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GroupR31SpaceDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("YuR31Space", s)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun settle(ms: Long = 900) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r31_space_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }
    private fun bounds(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().first().boundsInRoot
    private fun scrollY(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().firstOrNull()
        ?.config?.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.value?.invoke()

    @Before fun clean() { SpacePrefs.reset(ctx) }
    @After fun tearDown() { runCatching { SpacePrefs.reset(ctx) } }

    private fun openYumix() {
        FirstRun.toTabs(rule); settle()
        FirstRun.clickTag(rule, "nav_tab_yumix"); settle()
        wait("Yumix logo in the header") { has("yumix_logo") }
    }

    private fun openSpace() {
        FirstRun.clickTag(rule, "yumix_logo")
        wait("Yumeiro Space opens from the logo") { has("space_sheet") && has("space_tile_audio") }
        settle(700)
    }

    @Test fun a_logoOpensSpaceFiveARow() {
        openYumix(); openSpace()
        assertTrue("centred title", has("space_title"))
        val ids = SpacePrefs.DEFAULTS.map { it.id }
        assertEquals(18, ids.size) // r53 Cloud, 22-Dec items 19/23 Audio stories + Offline, r76 Shorts
        ids.forEach { assertTrue("tile $it", has("space_tile_$it")) }
        assertTrue("Add tool tile", has("space_add_tool"))
        // 22-Dec item 32: the "Add anything" tile sits before "Add tool" in the grid.
        val adds = listOfNotNull("space_add_anything".takeIf { has(it) }, "space_add_tool")
        val cells = ids.map { bounds("space_tile_$it") } + adds.map { bounds(it) }
        val rows = cells.chunked(5)
        log("R31SPACE a rows=${rows.map { r -> r.map { it.left.toInt() } }}")
        rows.forEach { r -> r.forEach { assertTrue("tiles of one row level", abs(it.top - r[0].top) < 2f) } }
        rows.zipWithNext().forEach { (a, b) -> assertTrue("next row below", b[0].top >= a[0].bottom - 1f) }
        val mid = (rows[0].first().left + rows[0].last().right) / 2
        // The last row (full or not) is centred under the first.
        val last = rows.last()
        assertTrue("last row centred", abs((last.first().left + last.last().right) / 2 - mid) < 4f)
        FirstRun.shot("r31_space_a_sheet")
        log("R31SPACE_RESULT_A PASS")
    }

    @Test fun b_galleryOpensDeviceVideosAndCloses() {
        openYumix(); openSpace()
        FirstRun.clickTag(rule, "space_tile_device_videos")
        wait("Space closes on selection") { !has("space_sheet") }
        wait("Gallery (device videos) opens") { has("video_screen_root") }
        FirstRun.shot("r31_space_b_gallery")
        log("R31SPACE_RESULT_B PASS")
    }

    @Test fun c_backClosesAndYumixKeepsItsPlace() {
        openYumix()
        val list = has("online_home_list")
        if (list) runCatching { rule.onAllNodesWithTag("online_home_list", true)[0].performScrollToIndex(2) }
        settle()
        // Phones hide the header on scroll (by design, since r3x): a short pull down brings the logo back, as a
        // person would do before tapping it. The position is read after that.
        if (list && !has("yumix_logo")) {
            runCatching { rule.onAllNodesWithTag("online_home_list", true)[0].performTouchInput { swipeDown(centerY, centerY + 120f, 300) } }
            settle()
        }
        val before = scrollY("online_home_list")
        openSpace()
        androidx.test.espresso.Espresso.pressBackUnconditionally(); settle()
        wait("Back closes Space") { !has("space_sheet") }
        assertTrue("still on Yumix", has("yumix_logo"))
        val after = scrollY("online_home_list")
        log("R31SPACE c list=$list before=$before after=$after")
        if (before != null) assertEquals("Yumix kept its scroll position", before, after!!, 2f)
        FirstRun.shot("r31_space_c_back")
        log("R31SPACE_RESULT_C PASS")
    }

    @Test fun d_addToolEditsPersist() {
        openYumix(); openSpace()
        FirstRun.clickTag(rule, "space_add_tool")
        wait("Add tool sheet") { has("space_edit_sheet") && has("space_remove_telegram") }
        rule.onAllNodesWithTag("space_remove_telegram", true)[0].performSemanticsAction(SemanticsActions.OnClick); settle(400)
        rule.onAllNodesWithTag("space_up_audio", true)[0].performSemanticsAction(SemanticsActions.OnClick); settle(400)
        FirstRun.shot("r31_space_d_edit")
        val ids = SpacePrefs.current(ctx).map { it.id }
        assertFalse("Telegram removed", "telegram" in ids)
        // Audio swaps with the tool before it in the defaults (r76: Offline gallery sits between Device videos and Audio).
        val want = SpacePrefs.DEFAULTS.map { it.id }.filter { it != "telegram" }.toMutableList()
        val a = want.indexOf("audio"); java.util.Collections.swap(want, a, a - 1)
        assertEquals("Audio moved up one", want, ids)
        assertTrue("Telegram now in More tools", has("space_add_telegram"))
        androidx.test.espresso.Espresso.pressBackUnconditionally(); settle()
        if (has("space_edit_sheet")) { androidx.test.espresso.Espresso.pressBackUnconditionally(); settle() }
        if (has("space_sheet")) { androidx.test.espresso.Espresso.pressBackUnconditionally(); settle() }
        wait("sheets closed") { !has("space_sheet") && !has("space_edit_sheet") }
        openSpace()
        assertFalse("removed tool stays removed", has("space_tile_telegram"))
        assertEquals(ids, SpacePrefs.current(ctx).map { it.id })
        log("R31SPACE_RESULT_D PASS")
    }

    @Test fun e_tvTilesTakeFocus() {
        assumeTrue("TV only", Edition.isTv)
        openYumix(); openSpace()
        rule.onAllNodesWithTag("space_tile_youtube", true)[0].performSemanticsAction(SemanticsActions.RequestFocus); settle(400)
        val focused = rule.onAllNodesWithTag("space_tile_youtube", true).fetchSemanticsNodes().first()
            .config.getOrNull(SemanticsProperties.Focused)
        FirstRun.shot("r31_space_e_tv_focus")
        assertEquals("tile focusable with the remote", true, focused)
        log("R31SPACE_RESULT_E PASS")
    }
}
