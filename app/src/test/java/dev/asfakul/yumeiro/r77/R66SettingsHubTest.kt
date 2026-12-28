/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r77

import dev.asfakul.yumeiro.ui.screens.settings.SettingsCatalog.Category
import dev.asfakul.yumeiro.ui.screens.settings.addonGroups
import dev.asfakul.yumeiro.ui.screens.settings.libraryGroups
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 22-Dec item 66: the Add-ons and Library pages gather every area the item names, each once per group. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class R66SettingsHubTest {
    @Test fun addonsCoverExtensionsSourcesTrackersCloudSubtitles() {
        val all = addonGroups().flatMap { it.pages }
        listOf(Category.EXTENSIONS, Category.EXTENSION_MARKET, Category.SOURCES, Category.SOURCE_STATUS, Category.WEBSITES,
            Category.TELEGRAM, Category.YTG_CLOUD, Category.TRACKING, Category.SUBTITLES, Category.NETWORK).forEach {
            assertTrue("$it missing from Add-ons", it in all)
        }
        assertTrue("the page does not link to itself", Category.ADDONS !in all)
    }

    @Test fun libraryCoversHistoryMusicDownloadsBackup() {
        val all = libraryGroups().flatMap { it.pages }
        listOf(Category.TITLE_PAGES, Category.TRACKING, Category.MUSIC, Category.DOWNLOADS, Category.BACKUP).forEach {
            assertTrue("$it missing from Library", it in all)
        }
        assertTrue(Category.LIBRARY !in all)
    }

    @Test fun groupsHaveTitlesHintsAndNoRepeats() {
        (addonGroups() + libraryGroups()).forEach { g ->
            assertTrue(g.title.isNotBlank() && g.hint.isNotBlank() && g.kana.isNotBlank())
            assertEquals("repeat in ${g.id}", g.pages.size, g.pages.distinct().size)
        }
        assertEquals(addonGroups().size, addonGroups().map { it.id }.distinct().size)
    }
}
