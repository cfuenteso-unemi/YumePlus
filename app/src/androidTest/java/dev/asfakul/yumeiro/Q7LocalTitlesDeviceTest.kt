/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.util.Log
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.library.LocalLibrary
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Q7 (r52, issue #97): the person's own titles show in the Library itself (a My titles row on the Video tab), and a
 * title's Poster / Rename / Find details / Remove sit in a top-right three-dot menu. Real app (MainActivity's own
 * navigation, no setContent), real LocalLibrary store. Only tags and APIs from before the change, so it also runs on
 * the old code (fail-before). Log tag YuQ7.
 */
@RunWith(AndroidJUnit4::class)
@org.junit.FixMethodOrder(org.junit.runners.MethodSorters.NAME_ASCENDING)
class Q7LocalTitlesDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "YuQ7 Own Title"
    private var id: String? = null

    private fun log(s: String) = Log.i("YuQ7", s)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun waitOk(ms: Long = 20_000, ok: () -> Boolean) = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
    private fun settle() { rule.waitForIdle(); Thread.sleep(500); rule.waitForIdle() }

    @Before fun setUp() {
        LocalLibrary.init(ctx)
        LocalLibrary.titles.value.filter { it.name == name }.forEach { LocalLibrary.remove(ctx, it.id) }
        id = LocalLibrary.create(ctx, name)
        FirstRun.toTabs(rule)
    }

    @After fun tearDown() { runCatching { id?.let { LocalLibrary.remove(ctx, it) } } }

    private fun openLibraryVideo() {
        assertTrue("nav bar", waitOk(30_000) { FirstRun.hasNav(rule, "nav_tab_library") })
        FirstRun.clickTag(rule, "nav_tab_library"); settle()
        assertTrue("Library page", waitOk { has("library_screen_root") })
        FirstRun.tapVisible(rule, "library_tab_video"); settle()
    }

    @Test fun a_ownTitlesShowInTheLibrary() {
        openLibraryVideo()
        runCatching { rule.onNodeWithTag("library_video", true).performScrollToNode(hasTestTag("lib_my_titles")) }
        val row = waitOk(15_000) { has("lib_my_titles") }
        val card = row && rule.onAllNodes(hasTestTag("lib_my_title_card") and androidx.compose.ui.test.hasAnyDescendant(hasText(name, substring = true)), true)
            .fetchSemanticsNodes().isNotEmpty()
        log("Q7_A row=$row card=$card")
        FirstRun.shot("q7_a_library_row")
        assertTrue("a_ the Library shows a My titles row", row)
        assertTrue("a_ the own title is in the row", card)
        val cardNode = rule.onAllNodes(hasTestTag("lib_my_title_card") and androidx.compose.ui.test.hasAnyDescendant(hasText(name, substring = true)), true)[0]
        // TV (run 49031279610, tv-api24): a touch at the card's centre lands on the expanded rail floating over the
        // row; a remote presses the focused card, which is the click action (as FirstRun.openClip does).
        if (dev.asfakul.yumeiro.Edition.isTv) cardNode.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        else cardNode.performClick()
        assertTrue("a_ the card opens the title page", waitOk { has("local_title") })
        log("Q7_A_RESULT PASS")
    }

    @Test fun b_titleActionsAreInATopRightMenu() {
        openLibraryVideo()
        FirstRun.tapVisible(rule, "library_tools_action"); settle()
        FirstRun.tapVisible(rule, "lib_sc_local_titles"); settle()
        assertTrue("My titles grid", waitOk { has("local_titles_grid") })
        val card = hasTestTag("local_title_card") and androidx.compose.ui.test.hasAnyDescendant(hasText(name, substring = true))
        runCatching { rule.onNodeWithTag("local_titles_grid", true).performScrollToNode(card) }
        assertTrue("own title card", waitOk { rule.onAllNodes(card, true).fetchSemanticsNodes().isNotEmpty() })
        rule.onAllNodes(card, true)[0].performClick()
        assertTrue("title page", waitOk { has("local_title") })
        settle()
        val loose = listOf("local_title_find", "local_title_cover", "local_title_rename", "local_title_remove").filter { has(it) }
        val menu = has("local_title_menu")
        log("Q7_B before menu: menu=$menu loose=$loose")
        assertTrue("b_ a three-dot menu is on the title page", menu)
        assertTrue("b_ the actions are not loose on the page: $loose", loose.isEmpty())
        val m = rule.onAllNodesWithTag("local_title_menu", true).fetchSemanticsNodes()[0]
        val w = rule.onAllNodes(androidx.compose.ui.test.isRoot(), true).fetchSemanticsNodes().maxOf { it.size.width }
        val poster = rule.onAllNodesWithTag("local_title_poster", true).fetchSemanticsNodes().firstOrNull()
        val mb = rule.runOnUiThread { m.boundsInRoot }; val pb = poster?.let { rule.runOnUiThread { it.boundsInRoot } }
        val right = mb.right > w * 0.8f && pb != null && mb.bottom <= pb.top
        FirstRun.tapVisible(rule, "local_title_menu"); settle()
        val inMenu = listOf("local_title_find", "local_title_cover", "local_title_rename", "local_title_remove").filter { has(it) }
        log("Q7_B top-right=$right inMenu=$inMenu")
        FirstRun.shot("q7_b_title_menu")
        assertTrue("b_ the menu sits top-right", right)
        assertTrue("b_ the menu holds Find details, Poster, Rename and Remove: $inMenu", inMenu.size == 4)
        FirstRun.tapVisible(rule, "local_title_rename")
        assertTrue("b_ Rename opens its sheet", waitOk { has("local_title_rename_sheet_field") })
        log("Q7_B_RESULT PASS")
    }
}
