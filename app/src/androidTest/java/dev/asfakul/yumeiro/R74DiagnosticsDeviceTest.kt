/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.asfakul.yumeiro.diagnostics.DiagLog
import dev.asfakul.yumeiro.diagnostics.FeatureContainment
import dev.asfakul.yumeiro.diagnostics.FeatureContainment.Feature
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 22-Dec items 72 and 75 on a real device: Settings > Crash reports / Diagnostics.
 * - Feature health: three errors from the website-source code read "Failing" on that feature only; a tap resets it.
 * - Kill switch: turning Website sources off forces its flag off at once; turning it on restores it.
 * - Diagnostics log: the time windows and the search box are there; searching shows only the matching line.
 * Log tag YuR74Diag; one line "R74DIAG_RESULT PASS".
 */
@RunWith(AndroidJUnit4::class)
class R74DiagnosticsDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val rule = createComposeRule() // a plain host: MainActivity drew over the cards (run 51742688316)
    private fun log(s: String) = Log.i("YuR74Diag", s)
    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun text(tag: String): String = runCatching {
        rule.onAllNodes(hasTestTag(tag) or hasAnyAncestor(hasTestTag(tag)), true).fetchSemanticsNodes().joinToString(" ") { n ->
            (n.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }).orEmpty()
        }
    }.getOrDefault("")

    @After fun restore() {
        val ctx = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
        runCatching { FeatureContainment.setOff(ctx, Feature.WEBSITE_SOURCE, false) }
        FeatureContainment.reset()
    }

    @Test fun healthKillSwitchAndLogFilters() {
        val ctx = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
        FeatureContainment.reset()
        repeat(3) { FeatureContainment.noteError("dev.asfakul.yumeiro.sources.websites.SiteLoader", null) }
        rule.setContent {
            dev.asfakul.yumeiro.ui.theme.MTPlayerTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    dev.asfakul.yumeiro.ui.screens.settings.FeatureHealthCard()
                    dev.asfakul.yumeiro.ui.screens.settings.CrashReportsCard()
                }
            }
        }
        val shown = runCatching { rule.waitUntil(10_000) { has("diag_health_website_source") }; true }.getOrDefault(false)
        log("cards shown=$shown")
        assertTrue("Feature health card is shown", shown)
        val site = text("diag_health_website_source")
        val player = text("diag_health_player")
        log("website=$site | player=$player")
        FirstRun.shot("r74diag_health")
        assertTrue("website sources read Failing: $site", site.contains("Failing", true))
        assertFalse("the player is not touched: $player", player.contains("Failing", true))
        rule.onAllNodesWithTag("diag_health_website_source", true)[0].performScrollTo().performClick()
        rule.waitUntil(5_000) { !text("diag_health_website_source").contains("Failing", true) }

        assertTrue("website tab on before", FeatureFlags.isOn(FeatureFlags.Flag.WEBSITE_TAB))
        rule.onAllNodesWithTag("diag_switch_website_source", true)[0].performScrollTo().performClick()
        rule.waitUntil(5_000) { Feature.WEBSITE_SOURCE in FeatureContainment.off.value }
        assertFalse("switch off forces the flag off", FeatureFlags.isOn(FeatureFlags.Flag.WEBSITE_TAB))
        FirstRun.shot("r74diag_switch_off")
        rule.onAllNodesWithTag("diag_switch_website_source", true)[0].performScrollTo().performClick()
        rule.waitUntil(5_000) { Feature.WEBSITE_SOURCE !in FeatureContainment.off.value }
        assertTrue("switch on restores the flag", FeatureFlags.isOn(FeatureFlags.Flag.WEBSITE_TAB))

        val marker = "zzR74marker" + System.currentTimeMillis() % 10_000
        DiagLog.log(DiagLog.Cat.FEATURE, "r74test", "found $marker here")
        rule.onAllNodesWithTag("diag_log_open", true)[0].performScrollTo().performClick()
        rule.waitUntil(10_000) { has("diag_search") }
        listOf("HOUR", "DAY", "WEEK", "ALL").forEach { assertTrue("window chip $it", has("diag_window_$it")) }
        rule.onAllNodesWithTag("diag_window_HOUR", true)[0].performClick()
        rule.onAllNodesWithTag("diag_search", true)[0].performTextInput(marker)
        rule.waitUntil(5_000) { text("diag_text").contains(marker) }
        val logText = text("diag_text")
        log("shown=${logText.take(300)}")
        FirstRun.shot("r74diag_search")
        assertTrue("search shows the marker line", marker in logText)
        assertFalse("search hides other lines: ${logText.take(200)}", "started ·" in logText)
        log("R74DIAG_RESULT PASS")
    }
}
