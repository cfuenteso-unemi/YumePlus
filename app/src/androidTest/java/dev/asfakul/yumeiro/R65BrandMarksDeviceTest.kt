/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.asfakul.yumeiro.ui.screens.settings.TrackingScreen
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 22-Dec item 14: Settings › Tracking shows each integration's real mark, not a letter box. Refract and SubDL have no
 * published mark (Simple Icons) and keep their letter. Log tag YuR65Brand; "R65_BRAND PASS".
 */
@RunWith(AndroidJUnit4::class)
class R65BrandMarksDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val rule = createComposeRule()
    private fun log(s: String) = Log.i("YuR65Brand", s)
    private fun count(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().size

    private fun reach(card: String) {
        runCatching {
            rule.onAllNodes(androidx.compose.ui.test.hasScrollAction(), true).onFirst().performScrollToNode(hasTestTag(card))
        }
        rule.waitForIdle()
    }

    @Test fun trackersShowTheirMarks() {
        rule.setContent { MTPlayerTheme { TrackingScreen(onBack = {}) } }
        rule.waitUntil(15_000) { count("tracker_anilist") > 0 }
        val marks = listOf("anilist", "mal", "kitsu", "trakt", "simkl", "lastfm")
        val seen = marks.associateWith { t -> reach("tracker_$t"); count("brand_mark_$t") }
        // Owner 2026-12-23: Refract and SubDL show their own logos (from Google), not a letter.
        val logos = listOf("refract", "subdl").associateWith { t -> reach("tracker_$t"); count("brand_logo_$t") to count("brand_letters_$t") }
        log("marks=$seen logos(logo,letters)=$logos")
        FirstRun.shot("r65_brand_tracking")
        marks.forEach { t -> assertTrue("$t has no real mark: $seen", (seen[t] ?: 0) > 0) }
        logos.forEach { (t, n) -> assertTrue("$t shows no logo: $logos", n.first > 0 && n.second == 0) }
        log("R65_BRAND PASS")
    }
}
