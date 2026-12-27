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
import dev.asfakul.yumeiro.sources.tachiyomi.TachiyomiExtensions
import dev.asfakul.yumeiro.ui.screens.sources.TachiOpenSite
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r73 item 50 (StreamLah #34): an installed Aniyomi/Mihon/Tsundoku extension row offers "Open site in the app": one
 * site opens directly, several sites show a menu by host. (New row data, so no fail-before of its own: the screen
 * tests R73OpenSiteDeviceTest / R73OpenSiteRowsDeviceTest carry the fail-before.) Log tag R73OSR.
 */
@RunWith(AndroidJUnit4::class)
class R73OpenSiteTachiDeviceTest {
    @get:Rule val rule = createComposeRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun click(tag: String) { rule.onAllNodesWithTag(tag, true)[0].performClick(); rule.waitForIdle() }
    private fun opened(): String? = BrowserCheck.pending.value?.url

    @Before fun setUp() { BrowserCheck.init(ctx); runCatching { BrowserCheck.cancel() } }
    @After fun tearDown() { runCatching { BrowserCheck.cancel() } }

    @Test fun b_tachiyomiRowOpensItsSite() {
        fun ext(pkg: String, sites: List<String>) = TachiyomiExtensions.Installed(pkg, "Yu $pkg", TachiyomiExtensions.Kind.MANGA, "1.0", 1, 1.5, false, "sig", true, sites.size, sites = sites)
        val one = ext("yu.one", listOf("https://one.example.org/"))
        val two = ext("yu.two", listOf("https://a.example.org/", "https://b.example.net/"))
        rule.setContent { MTPlayerTheme { androidx.compose.foundation.layout.Column { TachiOpenSite(one); TachiOpenSite(two) } } }
        rule.waitUntil(10_000) { has("tachi_open_site_yu.one") }
        click("tachi_open_site_yu.one")
        rule.waitUntil(10_000) { opened() != null }
        Log.i(TAG, "R73OSR_CASE b one opened=${opened()}")
        assertEquals("https://one.example.org/", opened())
        rule.runOnIdle { BrowserCheck.cancel() }
        rule.waitUntil(5_000) { opened() == null }
        click("tachi_open_site_yu.two")
        rule.waitUntil(5_000) { rule.onAllNodesWithText("b.example.net", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        assertTrue("the menu lists both sites", rule.onAllNodesWithText("a.example.org", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        rule.onAllNodesWithText("b.example.net", useUnmergedTree = true)[0].performClick(); rule.waitForIdle()
        rule.waitUntil(10_000) { opened() != null }
        Log.i(TAG, "R73OSR_CASE b two opened=${opened()}")
        assertEquals("https://b.example.net/", opened())
        Log.i(TAG, "R73OSR_RESULT b PASS")
    }

    private companion object { const val TAG = "R73OSR" }
}
