/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import leakcanary.LeakAssertions
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r51 P2 item 8: no memory leak after the main screens are used and the activity is destroyed and recreated.
 *
 * LeakCanary (debug builds) watches every destroyed activity, cleared view model and detached root view.
 * [LeakAssertions.assertNoLeaks] forces a GC, and if anything watched is still reachable it dumps the heap,
 * analyses it and fails with the leak trace (application leaks only; known Android/library leaks are not ours).
 * Runs in the weekly device check on the phone (current and low-RAM) and Android TV emulators.
 */
@RunWith(AndroidJUnit4::class)
class LeakDetectionDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun log(s: String) = Log.i("YuLeakTest", s)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()

    @Test fun mainScreensAndRecreateLeakNothing() {
        FirstRun.toTabs(rule)
        repeat(2) { round ->
            // Every tab of the bar (the TV rail on Yumeiro TV; FirstRun maps the tags), then back to Home.
            for (tab in listOf("nav_tab_music", "nav_tab_library", "nav_tab_yumix")) {
                FirstRun.tapVisible(rule, tab)
                rule.waitForIdle()
            }
            // Settings opens over the tabs and Back closes it.
            FirstRun.tapVisible(rule, "topbar_settings_action")
            rule.waitUntil(15_000) { has("settings_layer_home") }
            FirstRun.shell("input keyevent 4")
            rule.waitUntil(15_000) { !has("settings_layer_home") }
            // Destroy and recreate the activity (as on a configuration change): the old instance must be collectable.
            rule.activityRule.scenario.recreate()
            FirstRun.toTabs(rule)
            log("round $round done")
        }
        LeakAssertions.assertNoLeaks()
        log("no leaks")
    }
}
