/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.asfakul.yumeiro.ui.screens.sources.LocalOpenSourceStatus
import dev.asfakul.yumeiro.ui.screens.sources.ProvidersBody
import dev.asfakul.yumeiro.ui.screens.sources.ProvidersPage
import dev.asfakul.yumeiro.ui.screens.sources.SourcePage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 22-Dec item 69 on a device: the Providers page shows its hero and shortcuts, groups by type, a group closes and
 * opens, Search narrows the rows, Sort and Turn on/off open their sheets, Source status opens, a row opens its page.
 */
@RunWith(AndroidJUnit4::class)
class R69ProvidersPageDeviceTest {
    @get:Rule val rule = createComposeRule()
    private fun count(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().size

    @Test fun groupsSearchSortStatusOpen() {
        val rows = ProvidersPage.Entry.entries.map { e ->
            ProvidersPage.Row(e, e.name.lowercase().replaceFirstChar { it.uppercase() }, "about " + e.name, if (e.ordinal % 2 == 0) "Not set up" else "2 sources", if (e == ProvidersPage.Entry.SORA) "1 not loaded" else null, e.ordinal % 2 == 1)
        }
        val opened = mutableListOf<ProvidersPage.Entry>()
        var status = 0
        val focus = SourcePage.entries.associateWith { FocusRequester() }
        rule.setContent {
            CompositionLocalProvider(LocalOpenSourceStatus provides { status++ }) {
                ProvidersBody(rows, focus) { opened += it }
            }
        }
        rule.onNodeWithTag("prov_hero").assertIsDisplayed()
        rule.onNodeWithTag("prov_sc_search").assertIsDisplayed()
        rule.onNodeWithTag("src_section_video").assertIsDisplayed()
        assertEquals(1, count("src_page_cloudstream"))

        // Close Video: its rows go, the group header stays; open again.
        rule.onNodeWithTag("prov_group_video").performClick()
        rule.waitForIdle()
        assertEquals(0, count("src_page_cloudstream"))
        rule.onNodeWithTag("prov_group_video").performClick()
        rule.waitForIdle()
        assertEquals(1, count("src_page_cloudstream"))

        // Search.
        rule.onNodeWithTag("prov_sc_search").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("prov_search_field", true).performTextInput("stremio")
        rule.waitForIdle()
        assertEquals(1, count("src_page_stremio"))
        assertEquals(0, count("src_page_cloudstream"))
        rule.onNodeWithTag("prov_sc_search").performClick()
        rule.waitForIdle()
        assertEquals(1, count("src_page_cloudstream"))

        // Sort sheet: set up first.
        rule.onNodeWithTag("prov_sc_sort").performClick()
        rule.onNodeWithTag("prov_sort_setup").performClick()
        rule.waitForIdle()

        rule.onNodeWithTag("prov_sc_status").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(1, status)
        // Turn on / off sheet shows the CloudStream state.
        rule.onNodeWithTag("prov_sc_bulk").performScrollTo().performClick()
        rule.onNodeWithTag("prov_bulk_state", true).assertExists()
        rule.onNodeWithTag("prov_bulk_on", true).assertExists()

        Log.i("YuR69", "groups/search/sort/bulk/status ok; opened=$opened")
    }

    @Test fun rowOpensItsPage() {
        val rows = listOf(ProvidersPage.Row(ProvidersPage.Entry.STREMIO, "Stremio", "Catalogs and streams", "3 add-ons", null, true))
        var opened: ProvidersPage.Entry? = null
        rule.setContent {
            val focus = androidx.compose.runtime.remember { SourcePage.entries.associateWith { FocusRequester() } }
            ProvidersBody(rows, focus) { opened = it }
        }
        rule.onNodeWithTag("src_page_stremio").performClick()
        rule.waitForIdle()
        assertTrue(opened == ProvidersPage.Entry.STREMIO)
    }
}
