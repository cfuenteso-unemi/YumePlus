/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lagradost.cloudstream3.MainAPI
import dev.asfakul.yumeiro.online.SourceHealthRules
import dev.asfakul.yumeiro.online.SourceStatusLog
import dev.asfakul.yumeiro.ui.screens.sources.SourceActions
import dev.asfakul.yumeiro.ui.screens.sources.SourceRow
import dev.asfakul.yumeiro.ui.screens.sources.SourceRowState
import dev.asfakul.yumeiro.ui.screens.sources.StatusHero
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 22-Dec item 67 on a device: a source with 12 of 15 good fetches (latest failed) shows Degraded with its rate, opens
 * to its last attempts, Retry now turns it Healthy, Reset clears it, and the notify switch is saved.
 */
@RunWith(AndroidJUnit4::class)
class R67SourceStatusDeviceTest {
    @get:Rule val rule = createComposeRule()
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val api = object : MainAPI() { override var name = "R67 Probe"; override var mainUrl = "https://r67.invalid" }

    @After fun clean() { SourceStatusLog.reset(api.name); SourceStatusLog.setNotify(ctx, api.name, false) }

    @Test fun degradedRetryResetNotify() {
        SourceStatusLog.init(ctx)
        SourceStatusLog.reset(api.name)
        "OOOOOFOOOFOOOOF".forEach { SourceStatusLog.record(api.name, ok = it == 'O', ms = 640, error = if (it == 'F') "Timed out" else null) }
        assertEquals(SourceStatusLog.Health.DEGRADED, SourceStatusLog.summary(api.name, false).health)
        rule.setContent {
            var open by remember { mutableStateOf(false) }
            var tick by remember { mutableStateOf(0) }
            val s = remember(tick) { SourceStatusLog.summary(api.name, false) }
            Column {
                StatusHero(SourceHealthRules.totals(listOf(s)))
                SourceRow(
                    api,
                    SourceRowState(s, null, open),
                    onToggle = { open = !open },
                    actions = SourceActions(
                        onRetry = { SourceStatusLog.record(api.name, ok = true, ms = 500); tick++ },
                        onReset = { SourceStatusLog.reset(api.name); tick++ },
                        onDisable = null,
                    ),
                )
            }
        }
        rule.onNodeWithTag("ss_row_${api.name}").assertIsDisplayed()
        rule.onNodeWithText("Degraded · ", substring = true).assertIsDisplayed()
        rule.onNodeWithText("12 of 15", substring = true).assertIsDisplayed()
        rule.onNodeWithText(api.name, useUnmergedTree = true).performClick()
        rule.onNodeWithTag("ss_detail_${api.name}").assertIsDisplayed()
        assertTrue("last errors listed", rule.onAllNodesWithText("Timed out", substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())

        rule.onNodeWithTag("ss_retry_${api.name}").performClick()
        rule.waitForIdle()
        assertEquals(SourceStatusLog.Health.HEALTHY, SourceStatusLog.summary(api.name, false).health)
        rule.onNodeWithText("Healthy · ", substring = true).assertIsDisplayed()

        rule.onNodeWithTag("ss_notify_${api.name}").assertIsOff().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("ss_notify_${api.name}").assertIsOn()
        assertTrue(api.name in ctx.getSharedPreferences("yu_source_status", 0).getStringSet("notify", emptySet()).orEmpty())

        rule.onNodeWithTag("ss_reset_${api.name}").performClick()
        rule.waitForIdle()
        assertEquals(SourceStatusLog.Health.UNKNOWN, SourceStatusLog.summary(api.name, false).health)
        rule.onNodeWithText("Not checked yet · ", substring = true).assertIsDisplayed()
        Log.i("YuR67", "degraded -> retry healthy -> notify saved -> reset unknown: PASS")
    }
}
