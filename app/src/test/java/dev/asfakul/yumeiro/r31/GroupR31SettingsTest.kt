/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r31

import dev.asfakul.yumeiro.ui.screens.settings.SettingsCatalog
import dev.asfakul.yumeiro.ui.screens.settings.SettingsCatalog.Category
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** r31 §7 (group E1): six Settings groups in the written order and no top shortcuts. */
class GroupR31SettingsTest {
    private fun src(rel: String) = (java.io.File(rel).takeIf { it.exists() } ?: java.io.File("app/$rel")).readText()

    @Test fun a_sixGroupsInTheWrittenOrder() {
        assertEquals(
            listOf("Profile & feel", "Providers & extensions", "Video & music", "Download & library", "Account & social", "About & developer"),
            SettingsCatalog.Group.entries.map { it.label },
        )
        assertEquals("every group has pages", 6, SettingsCatalog.byGroup().size)
    }

    @Test fun b_everyPageSitsInItsGroup() {
        val want = mapOf(
            "Profile & feel" to listOf(Category.PROFILES, Category.WHOS_WATCHING, Category.STATS, Category.APPEARANCE, Category.LANGUAGE, Category.NAVIGATION, Category.PRIVACY),
            "Providers & extensions" to listOf(Category.EXTENSIONS, Category.EXTENSION_MARKET, Category.SOURCES, Category.ADDONS, Category.SOURCE_STATUS, Category.TELEGRAM, Category.WEBSITES, Category.NETWORK),
            "Video & music" to listOf(Category.PLAYER, Category.VIDEO_QUALITY, Category.TITLE_PAGES, Category.SUBTITLES, Category.SHORTS, Category.MUSIC),
            "Download & library" to listOf(Category.DOWNLOADS, Category.LIBRARY, Category.YTG_CLOUD, Category.BACKUP),
            "Account & social" to listOf(Category.TRACKING, Category.AI, Category.YOUTUBE, Category.TOGETHER, Category.SYNC, Category.NOTIFICATIONS),
            "About & developer" to listOf(Category.BACKGROUND, Category.UPDATES, Category.SETUP, Category.GUIDE, Category.CRASHES, Category.ABOUT),
        )
        assertEquals(want, SettingsCatalog.byGroup().associate { (g, c) -> g.label to c })
        assertEquals("no page dropped", Category.entries.size, want.values.sumOf { it.size })
    }

    @Test fun c_noTopShortcutsOnSettingsHome() {
        val s = src("src/main/java/dev/asfakul/yumeiro/ui/screens/settings/SettingsScreen.kt")
        assertFalse("the health shortcut strip is still on Settings home", "HealthStrip(" in s || "settings_health_" in s)
        assertTrue("statuses still show on the page rows", "CategoryList(cats, statuses, onOpen)" in s)
    }

    @Test fun d_groupBarJumpsToTheRightItem() {
        // Home list: hero, then one item per group with the support card after Download & library.
        val idx = SettingsCatalog.Group.entries.map { dev.asfakul.yumeiro.ui.screens.settings.groupIndex(it) }
        assertEquals(listOf(1, 2, 3, 4, 6, 7), idx)
    }
}
