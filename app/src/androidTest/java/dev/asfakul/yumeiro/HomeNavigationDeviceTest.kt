/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import android.appwidget.AppWidgetManager
import android.content.Context
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.ui.screens.TabPagerProbe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R16 Step 3, group 1 (Home and navigation) on an emulator, through the real UI:
 * H1 Home shows its list, H4 every bottom tab opens its page and back returns Home,
 * H10 the top-bar search suggests a recent search, H7 a VIEW intent for a web video opens the player, H8 the open tab survives the activity
 * being recreated, H13 the inbox opens from the top bar and back closes it, H12 the
 * "Continue" widget is offered to the launcher.
 */
@RunWith(AndroidJUnit4::class)
class HomeNavigationDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun log(s: String) = Log.i("YuHomeNavTest", s)
    private fun has(tag: String) = rule.onAllNodesWithTag(FirstRun.navTag(rule, tag), true).fetchSemanticsNodes().isNotEmpty()
    private fun waitTag(tag: String, ms: Long = 30_000) {
        val ok = runCatching { rule.waitUntil(ms) { has(tag) }; true }.getOrDefault(false)
        assertTrue("no '$tag' after ${ms}ms · ${FirstRun.onScreen(rule)}", ok)
    }
    private fun waitGone(tag: String, ms: Long = 10_000) {
        val ok = runCatching { rule.waitUntil(ms) { !has(tag) }; true }.getOrDefault(false)
        assertTrue("'$tag' still shown after ${ms}ms", ok)
    }
    private fun waitPage(p: Int, ms: Long = 8_000) {
        val ok = runCatching { rule.waitUntil(ms) { TabPagerProbe.page == p }; true }.getOrDefault(false)
        assertTrue("tab page ${TabPagerProbe.page}, wanted $p · ${FirstRun.onScreen(rule)}", ok)
    }
    private fun tap(tag: String) = FirstRun.tapVisible(rule, tag)
    // r76 (api33-lowram weekly 51937003276): right after the player opened, the window had no focus, so Android
    // cancelled the key ("Cancelling event (no window focus)") and the keyboard got it. Without focus, back goes
    // to the activity's back dispatcher, the same path the system back key ends in.
    private fun back() {
        closeGuide()
        var focused = true
        rule.runOnUiThread { focused = rule.activity.hasWindowFocus() }
        if (focused) FirstRun.shell("input keyevent 4") else rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
    }
    /** The "Keep notifications on time" guide opens by itself 8 s after start (ReminderHost);
     *  a back would close it instead of acting on the page under test. */
    private fun closeGuide() {
        FirstRun.dismissForeignDialog(rule)
        if (has("reliability_guide")) { log("closing the reliability guide first"); runCatching { tap("guide_close") }; waitGone("reliability_guide", 5_000) }
    }
    private fun focusedTags(): List<String> = runCatching {
        rule.onAllNodes(androidx.compose.ui.test.isFocused(), true).fetchSemanticsNodes()
            .mapNotNull { it.config.getOrNull(SemanticsProperties.TestTag) }
    }.getOrDefault(emptyList())

    @Before fun setUp() {
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        runCatching { ui.grantRuntimePermission(ctx.packageName, "android.permission.POST_NOTIFICATIONS") }
        FirstRun.toTabs(rule)
    }

    // r52: since r31 the pager holds three tabs (Yumix 0, Music 1, Library 2; Reading and Settings are fixed links),
    // and the start page is the Yumix feed (online_home). The old Home screen (home_screen_root) is no longer shown.
    @Test fun h1_h4_everyTabOpensAndBackReturnsHome() {
        waitTag("online_home")
        val tabs = listOf("nav_tab_yumix", "nav_tab_music", "nav_tab_library")
        tabs.forEach { waitTag(it) }
        for ((i, t) in tabs.withIndex().drop(1)) {
            tap(t); waitPage(i); log("tab $t → page $i")
        }
        back(); waitPage(0)
        waitTag("online_home")
    }

    /**
     * r52: the Yumix feed's "Continue watching" row (online_continue) replaced the old Home card. Nothing watched: no
     * row. Something watched (earlier classes in the suite): a card resumes it, in the player at the saved spot, or
     * on its title page when it can't play (r48 item 38). Either way Back returns to the feed.
     */
    private fun boundsOf(tag: String) = runCatching {
        // The first placed node: a lazy list's prefetched item is in the tree with empty bounds.
        val nodes = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes()
        rule.runOnUiThread { nodes.map { it.boundsInRoot }.firstOrNull { it.width > 0f && it.height > 0f } }
    }.getOrNull()

    /** Scrolls the feed so the first [tag] node is fully between the top header and the bottom dock. */
    private fun clearOfOverlays(tag: String) {
        repeat(3) {
            val card = boundsOf(tag) ?: return
            val dockTop = boundsOf("app_dock")?.top ?: Float.MAX_VALUE
            val headerBottom = boundsOf("hide_on_scroll_header")?.bottom ?: 0f
            log("$tag bounds=$card dockTop=$dockTop headerBottom=$headerBottom")
            val dy = when {
                card.bottom > dockTop - 16f -> card.bottom - dockTop + 48f
                card.top < headerBottom + 16f -> card.top - headerBottom - 48f
                else -> return
            }
            rule.onNodeWithTag("online_home_list", true).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollBy) { it(0f, dy) }
            rule.waitForIdle()
        }
    }

    @Test fun h2_continueWatchingCardResumes() {
        closeGuide()
        waitTag("online_home")
        // r52 (api36 run 49016559367): the card was in the tree but not placed (bounds 0,0,0,0: the feed had composed it
        // ahead, below the screen), so "has" skipped the scroll and the tap went nowhere. Always scroll to it.
        runCatching {
            rule.onNodeWithTag("online_home_list", true).performScrollToNode(androidx.compose.ui.test.hasTestTag("online_continue")); rule.waitForIdle()
        }
        if (!has("online_continue_card")) { log("continue: nothing watched, no row (by design)"); return }
        rule.waitUntil(10_000) { boundsOf("online_continue_card") != null }
        // r52 (api36 run 49011278197): the tap left no trace (no opening layer, no session line). performScrollToNode
        // only brings the card into the list's bounds, and the list runs under the dock (edge-to-edge on API 35+),
        // so the centre tap could land on the dock. Bring the card clear of the dock and the header, as a user would.
        clearOfOverlays("online_continue_card")
        log("online_continue_card tapped at ${boundsOf("online_continue_card")}")
        tap("online_continue_card")
        val until = android.os.SystemClock.uptimeMillis() + 60_000
        while (android.os.SystemClock.uptimeMillis() < until && !has("video_player_root") && !has("online_detail_screen")) Thread.sleep(300)
        log("continue card → player=${has("video_player_root")} detail=${has("online_detail_screen")}")
        assertTrue("continue card opened neither the player nor the title page · ${FirstRun.onScreen(rule)}", has("video_player_root") || has("online_detail_screen"))
        if (has("video_player_root")) {
            var presses = 0
            while (presses < 3 && !has("video_floating_player")) { back(); presses++; Thread.sleep(1_200) }
            waitTag("video_floating_player", 10_000)
            tap("floating_close"); waitGone("video_player_root", 15_000)
        } else {
            back(); waitGone("online_detail_screen", 15_000)
        }
        waitTag("online_home", 15_000)
    }

    @Test fun h3_navBarShortcutOpensItsPage() {
        val inst = InstrumentationRegistry.getInstrumentation()
        try {
            inst.runOnMainSync { dev.asfakul.yumeiro.ui.navigation.NavPrefs.setShortcut(ctx, dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.INBOX, true) }
            waitTag("nav_shortcut_inbox", 15_000)
            tap("nav_shortcut_inbox")
            waitTag("inbox_screen")
            back(); waitGone("inbox_screen")
        } finally {
            inst.runOnMainSync { dev.asfakul.yumeiro.ui.navigation.NavPrefs.setShortcut(ctx, dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.INBOX, false) }
        }
    }

    @Test fun h5_tvLayoutShowsTheRailAndDpadMovesTabs() {
        val inst = InstrumentationRegistry.getInstrumentation()
        try {
            inst.runOnMainSync { dev.asfakul.yumeiro.ui.tv.TvMode.set(ctx, dev.asfakul.yumeiro.ui.tv.TvMode.Pref.TV) }
            waitTag("tv_nav_rail", 15_000)
            waitTag("tv_nav_tab_music")
            // 44198639260 (TV api34): focus is on the rail's Home item from start-up (not touch mode).
            // A semantics tap there selected Music without moving focus, a state a remote can't make
            // (Right then re-selected Home). With focus on the rail, choose Music the remote way:
            // Down until Music has focus, then centre. On a touch emulator (api24) the tap stays.
            if (focusedTags().any { it.startsWith("tv_nav_") }) {
                var downs = 0
                while (downs < 6 && "tv_nav_tab_music" !in focusedTags()) {
                    FirstRun.shell("input keyevent KEYCODE_DPAD_DOWN"); Thread.sleep(500); rule.waitForIdle(); downs++
                }
                log("h5: remote path, $downs DOWN, focused=${focusedTags()}")
                assertTrue("D-pad Down never reached the Music rail item; focus ${focusedTags()}", "tv_nav_tab_music" in focusedTags())
                FirstRun.shell("input keyevent KEYCODE_DPAD_CENTER"); Thread.sleep(500); rule.waitForIdle()
            } else {
                tap("tv_nav_tab_music")
            }
            // 43765162241 (TV api24): the tap left the pager on page 0 and the app logged nothing.
            // Keep the failure, but record what the rail and the pager looked like.
            if (runCatching { rule.waitUntil(15_000) { TabPagerProbe.page == 1 }; true }.getOrDefault(false).not()) {
                FirstRun.shot("h5_rail_tap_no_page")
                val sel = rule.onAllNodesWithTag("tv_nav_tab_music", true).fetchSemanticsNodes()
                    .map { it.config.getOrElseNullable(SemanticsProperties.Selected) { null } }
                log("h5: tap on tv_nav_tab_music left page ${TabPagerProbe.page} · music selected=$sel focused=${focusedTags()}")
            }
            waitPage(1, 1_000)
            // After a tab change the TV layout puts focus into the page (43693532355: focus on
            // ytmusic_chip_explore), so do what a remote user does: LEFT to the rail (the first key
            // may only leave touch mode, so up to four), then DOWN to the next tab, then centre.
            var onRail = false
            // TV api34 44192958569 / 44195239132: the rail was entered on Home, not Music. Name the key
            // that did it, the touch mode and which rail tab reads as selected.
            fun railState(): String {
                var touch: Boolean? = null
                rule.runOnUiThread { touch = rule.activity.window.decorView.isInTouchMode }
                val selected = rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("tv tab") { it.config.getOrElseNullable(SemanticsProperties.TestTag) { null }?.startsWith("tv_nav_tab_") == true }, true).fetchSemanticsNodes()
                    .filter { it.config.getOrElseNullable(SemanticsProperties.Selected) { null } == true }
                    .map { it.config.getOrElseNullable(SemanticsProperties.TestTag) { null } }
                return "touch=$touch selected=$selected focused=${focusedTags()} page=${TabPagerProbe.page}"
            }
            log("tv rail: before LEFT ${railState()}")
            // If focus is still on the rail after choosing Music, go Right into the page first, as a
            // remote user does; Left back to the rail is what this test checks (X9-4).
            if (focusedTags().any { it.startsWith("tv_nav_") }) {
                FirstRun.shell("input keyevent KEYCODE_DPAD_RIGHT"); Thread.sleep(500); rule.waitForIdle()
                log("tv rail: focus started on the rail; after RIGHT ${railState()}")
                assertEquals("D-pad Right into the page must not change the tab", 1, TabPagerProbe.page)
            }
            for (i in 0 until 4) {
                FirstRun.shell("input keyevent KEYCODE_DPAD_LEFT"); Thread.sleep(500); rule.waitForIdle()
                log("tv rail: LEFT #${i + 1} ${railState()}")
                if (focusedTags().any { it.startsWith("tv_nav_") }) { onRail = true; break }
            }
            // X9-4: before the fix focus stayed on the pinned off-screen Home card and LEFT went nowhere.
            log("tv rail: after LEFT focused=${focusedTags()} onRail=$onRail")
            assertTrue("D-pad LEFT never reached the rail; focus ${focusedTags()}", onRail)
            // Entering the rail lands on the selected tab (Music), not on its first item.
            assertTrue("rail entered on ${focusedTags()}, not on the selected tab", "tv_nav_tab_music" in focusedTags())
            assertEquals("D-pad Left must open the rail, not change the tab", 1, TabPagerProbe.page)
            FirstRun.shell("input keyevent KEYCODE_DPAD_DOWN"); Thread.sleep(600); rule.waitForIdle()
            val next = focusedTags().firstOrNull { it.startsWith("tv_nav_") }
            log("tv rail: after DOWN focused=${focusedTags()}")
            assertTrue("D-pad Down did not move to the next rail item; focus ${focusedTags()}", next != null && next != "tv_nav_tab_music")
            FirstRun.shell("input keyevent KEYCODE_DPAD_CENTER")
            // r52: the rail is Yumix, Music, then the fixed Reading link (NavPrefs.FIXED), which opens the Reading page
            // over the tabs; a pager tab below Music changes the page instead. Either is "centre opened the item".
            val moved = runCatching { rule.waitUntil(10_000) { TabPagerProbe.page != 1 || (next == "tv_nav_tab_reading" && has("reading_page")) || (next == "tv_nav_tab_settings" && has("settings_layer_home")) }; true }.getOrDefault(false)
            log("tv rail: dpad down to $next + centre from page 1 → page ${TabPagerProbe.page} reading=${has("reading_page")} moved=$moved")
            assertTrue("D-pad down + centre on $next opened nothing (page ${TabPagerProbe.page}) · ${FirstRun.onScreen(rule)}", moved)
        } finally {
            inst.runOnMainSync { dev.asfakul.yumeiro.ui.tv.TvMode.set(ctx, dev.asfakul.yumeiro.ui.tv.TvMode.Pref.AUTO) }
        }
    }

    @Test fun h7_viewIntentForAWebVideoOpensThePlayer() {
        val url = "https://archive.org/download/f20110625mad/f20110625mad.mp4"
        val out = FirstRun.shell("am start -W -a android.intent.action.VIEW -d $url -t video/mp4 -n ${ctx.packageName}/dev.asfakul.yumeiro.MainActivity")
        log("am start: ${out.trim().take(200)}")
        waitTag("video_player_root", 60_000)
        // A key back first hides the controls (TV rule, VideoPlayerModal), the next one leaves
        // the full player; the default back action keeps the video in the floating window.
        var presses = 0
        while (presses < 3 && !has("video_floating_player")) { back(); presses++; Thread.sleep(1_200) }
        log("left the full player after $presses back presses; floating=${has("video_floating_player")}")
        waitTag("video_floating_player", 10_000)
        tap("floating_close"); waitGone("video_player_root", 15_000)
    }

    @Test fun h7b_sharedTextWithAVideoLinkOpensThePlayer() {
        // Share sheet → Yumeiro with text around the link (IncomingMedia.extractUrl).
        val url = "https://archive.org/download/f20110625mad/f20110625mad.mp4"
        val out = FirstRun.shell("am start -W -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT 'Watch_this:_$url' -n ${ctx.packageName}/dev.asfakul.yumeiro.MainActivity")
        log("am start SEND: ${out.trim().take(200)}")
        waitTag("video_player_root", 60_000)
        var presses = 0
        while (presses < 3 && !has("video_floating_player")) { back(); presses++; Thread.sleep(1_200) }
        waitTag("video_floating_player", 10_000)
        tap("floating_close"); waitGone("video_player_root", 15_000)
    }

    @Test fun h8_openTabSurvivesRecreate() {
        tap("nav_tab_library"); waitPage(2)
        rule.activityRule.scenario.recreate()
        FirstRun.toTabs(rule)
        waitPage(2, 15_000)
        log("after recreate page=${TabPagerProbe.page}")
    }

    @Test fun h13_inboxOpensFromTheTopBarAndBackCloses() {
        waitTag("topbar_inbox_action")
        tap("topbar_inbox_action")
        waitTag("inbox_screen")
        back(); waitGone("inbox_screen")
        assertEquals(0, TabPagerProbe.page)
    }

    @Test fun h10_topBarSearchSuggestsARecentSearch() {
        dev.asfakul.yumeiro.ui.components.RecentSearches.add(ctx, "library", "yumeiro nightfall")
        // r52: on the Yumix tab the search button opens the every-extension search page (by design, MTPlayerApp
        // onSearchClick); the bar's own field with recent "library" searches is the Library tab's search.
        tap("nav_tab_library"); waitPage(2)
        waitTag("topbar_search_action")
        tap("topbar_search_action")
        waitTag("topbar_search_input")
        // Compose text input, not `adb input text`: run 43688049790 (api36 run 2) lost the shell
        // keystrokes when they arrived before the field had focus.
        rule.onNodeWithTag("topbar_search_input", true).performTextInput("yumei")
        // Ranked off the main thread after a 120 ms pause in typing (MTPlayerApp produceState).
        val ok = runCatching { rule.waitUntil(10_000) { has("topbar_suggestions") }; true }.getOrDefault(false)
        val typed = runCatching { rule.onNodeWithTag("topbar_search_input", true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text }.getOrNull()
        log("h10: field text='$typed' suggestions=$ok")
        assertTrue("no 'topbar_suggestions' for field text '$typed' · ${FirstRun.onScreen(rule)}", ok)
        tap("search_close_button")
        waitGone("topbar_search_input")
    }

    @Test fun h13b_supportPageOpensAndBackCloses() {
        // Opened from the support reminder card and the Inbox; same AppPages host as the inbox.
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            dev.asfakul.yumeiro.ui.screens.extras.AppPages.open(dev.asfakul.yumeiro.ui.screens.extras.AppPages.Page.SUPPORT)
        }
        waitTag("support_screen")
        back(); waitGone("support_screen")
        waitTag("online_home")
    }

    @Test fun h12_continueWidgetIsOffered() {
        val providers = AppWidgetManager.getInstance(ctx).installedProviders.filter { it.provider.packageName == ctx.packageName }
        log("widgets: ${providers.map { it.provider.className }}")
        assertTrue("no Continue widget in ${providers.map { it.provider.className }}", providers.any { it.provider.className.endsWith("ContinueWidget") || it.provider.className.contains("Continue") })
    }
}
