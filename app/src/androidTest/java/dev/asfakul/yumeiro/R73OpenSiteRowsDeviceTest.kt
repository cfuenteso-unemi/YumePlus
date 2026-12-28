/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.web.BrowserCheck
import dev.asfakul.yumeiro.sources.novel.NovelPlugin
import dev.asfakul.yumeiro.sources.novel.NovelSources
import dev.asfakul.yumeiro.ui.screens.novel.NovelSourcesScreen
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r73 item 50 (StreamLah #34): the installed rows of the other source kinds offer "Open site in the app" too, and it
 * opens Yumeiro's browser on that source's site (the same browser sheet as the CloudStream menu, recorded by
 * BrowserCheck.openSite). The sheet itself is drawn by MainActivity; R73OpenSiteDeviceTest drives it end to end.
 *
 *  - [a_novelSourceRowOpensItsSite]: an installed novel source (Novels › Novel sources). Before: no such button.
 *  - The Aniyomi/Mihon/Tsundoku row button is checked by R73OpenSiteTachiDeviceTest (it needs the new row data).
 *
 * Log tag R73OSR.
 */
@RunWith(AndroidJUnit4::class)
class R73OpenSiteRowsDeviceTest {
    @get:Rule val rule = createComposeRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun click(tag: String) { rule.onAllNodesWithTag(tag, true)[0].performClick(); rule.waitForIdle() }
    private fun opened(): String? = BrowserCheck.pending.value?.url

    @Before fun setUp() { BrowserCheck.init(ctx); runCatching { BrowserCheck.cancel() } }
    @After fun tearDown() {
        runCatching { BrowserCheck.cancel() }
        NovelSources.setForTest(NovelSources.State(), null)
    }

    @Test fun a_novelSourceRowOpensItsSite() {
        val p = NovelPlugin("r73.os", "Yu Site Novels", "https://novels.example.org", "English", "1.0", "https://novels.example.org/p.js", "")
        NovelSources.setForTest(NovelSources.State(repos = listOf("https://r.example/plugins.min.json"), installed = listOf(p)), emptyList())
        rule.setContent { MTPlayerTheme { NovelSourcesScreen(onBack = {}) } }
        rule.waitUntil(15_000) { has("novel_plugin_r73.os") }
        rule.waitUntil(5_000) { has("novel_plugin_open_site") }
        click("novel_plugin_open_site")
        rule.waitUntil(10_000) { opened() != null }
        Log.i(TAG, "R73OSR_CASE a opened=${opened()}")
        assertEquals("https://novels.example.org/", opened())
        Log.i(TAG, "R73OSR_RESULT a PASS")
    }

    private companion object { const val TAG = "R73OSR" }
}
