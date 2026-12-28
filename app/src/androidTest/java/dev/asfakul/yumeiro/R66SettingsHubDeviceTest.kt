/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.asfakul.yumeiro.ui.screens.settings.SettingsCatalog.Category
import dev.asfakul.yumeiro.ui.screens.settings.SettingsHub
import dev.asfakul.yumeiro.ui.screens.settings.addonGroups
import dev.asfakul.yumeiro.ui.screens.settings.libraryGroups
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 22-Dec item 66 on a device: the Add-ons groups show with the first one open; a folded group opens; each row opens
 * its own settings page (Extensions, Tracking); the Library groups open Downloads and Backup.
 */
@RunWith(AndroidJUnit4::class)
class R66SettingsHubDeviceTest {
    @get:Rule val rule = createComposeRule()

    @Test fun addonsAndLibraryGroupsOpenTheirPages() {
        val opened = mutableListOf<Category>()
        rule.setContent {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                SettingsHub("addons", addonGroups()) { opened += it }
                SettingsHub("library", libraryGroups()) { opened += it }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("hub_row_extensions", true).assertExists().performClick()
        // Folded until opened (progressive disclosure).
        assertEquals(0, rule.onAllNodes(androidx.compose.ui.test.hasTestTag("hub_row_subtitles"), true).fetchSemanticsNodes().size)
        rule.onNodeWithTag("hub_addons_accounts", true).performScrollTo().performClick(); rule.waitForIdle()
        // Tracking is in both hubs (Add-ons: trackers; Library: auto-tracking); [0] is the Add-ons one.
        rule.onAllNodesWithTag("hub_row_tracking", true)[0].performScrollTo().performClick()
        rule.onNodeWithTag("hub_library_storage", true).performScrollTo().performClick(); rule.waitForIdle()
        rule.onNodeWithTag("hub_row_downloads", true).performScrollTo().performClick()
        rule.onNodeWithTag("hub_library_backup", true).performScrollTo().performClick(); rule.waitForIdle()
        rule.onNodeWithTag("hub_row_backup", true).performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(listOf(Category.EXTENSIONS, Category.TRACKING, Category.DOWNLOADS, Category.BACKUP), opened)
    }
}
