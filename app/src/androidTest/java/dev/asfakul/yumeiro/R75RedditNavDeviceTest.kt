/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.ui.navigation.NavPrefs
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * r75 Q3 in the real app: Reddit is still reached the same two ways, and both land on the browser-backed page.
 *  a Yumix → Space → Reddit opens the page with its "Open Reddit" card (phones and TV), no feed error.
 *  b Nav Customization: the Reddit shortcut turned on shows in the bar and opens the page; turned off it is gone.
 * Log tag YuR75RedditNav; R75REDDITNAV_RESULT_<x> PASS.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class R75RedditNavDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("YuR75RedditNav", s)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun settle(ms: Long = 900) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r75_redditnav_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }
    private fun onRedditPage(what: String) {
        wait(what) { has("reddit_screen") && has("reddit_open") }
        assertFalse("$what: no feed error", has("reddit_feed_error"))
    }

    @Before fun clean() { NavPrefs.reset(ctx) }
    @After fun tearDown() { runCatching { NavPrefs.reset(ctx) } }

    @Test fun a_spaceTileOpensTheBrowserPage() {
        FirstRun.toTabs(rule); settle()
        FirstRun.clickTag(rule, "yumix_logo"); settle()
        FirstRun.clickTag(rule, "space_tile_reddit"); settle(1_500)
        onRedditPage("Space → Reddit")
        FirstRun.shot("r75_redditnav_a_space")
        log("R75REDDITNAV_RESULT_A PASS tv=${Edition.isTv}")
    }

    @Test fun b_navShortcutToggles() {
        assumeFalse("phone bar only", Edition.isTv)
        val tag = NavPrefs.Shortcut.REDDIT.item.testTag
        assertTrue("shortcut on", NavPrefs.setShortcut(ctx, NavPrefs.Shortcut.REDDIT, true))
        FirstRun.toTabs(rule); settle()
        wait("Reddit in the bar") { has(tag) }
        FirstRun.tapVisible(rule, tag); settle(1_500)
        onRedditPage("bar → Reddit")
        FirstRun.shot("r75_redditnav_b_bar")
        androidx.test.espresso.Espresso.pressBackUnconditionally(); settle()
        assertTrue("shortcut off", NavPrefs.setShortcut(ctx, NavPrefs.Shortcut.REDDIT, false))
        settle()
        wait("Reddit gone from the bar") { !has(tag) }
        log("R75REDDITNAV_RESULT_B PASS")
    }
}
