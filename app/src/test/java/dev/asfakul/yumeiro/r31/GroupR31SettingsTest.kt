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

/** r31 §7 (group E1): seven Settings groups in the written order and no top shortcuts. */
class GroupR31SettingsTest {
    private fun src(rel: String) = (java.io.File(rel).takeIf { it.exists() } ?: java.io.File("app/$rel")).readText()

    @Test fun a_settingsGroupsInTheWrittenOrder() {
        assertEquals(
            listOf("Profile & feel", "Video & music", "Download & library", "Providers & extensions", "Account & social", "Yumeiro Plus", "About & developer"),
            SettingsCatalog.Group.entries.map { it.label },
        )
        assertEquals("every group has pages", 7, SettingsCatalog.byGroup().size)
    }

    @Test fun b_everyPageSitsInItsGroup() {
        val want = mapOf(
            "Profile & feel" to listOf(Category.APPEARANCE, Category.LANGUAGE, Category.PRIVACY, Category.PROFILES, Category.WHOS_WATCHING, Category.STATS, Category.NOTIFICATIONS, Category.BACKGROUND),
            "Video & music" to listOf(Category.MANGA_READER, Category.PLAYER, Category.VIDEO_QUALITY, Category.SUBTITLES, Category.MUSIC),
            "Download & library" to listOf(Category.LIBRARY, Category.DOWNLOADS),
            "Providers & extensions" to listOf(Category.NETWORK, Category.ADDONS, Category.EXTENSIONS, Category.EXTENSION_MARKET, Category.SOURCES, Category.SOURCE_STATUS, Category.TELEGRAM, Category.WEBSITES),
            "Account & social" to listOf(Category.TRACKING, Category.YOUTUBE),
            "Yumeiro Plus" to listOf(Category.NAVIGATION, Category.FORK_UPDATES, Category.FORK_LOGS, Category.FORK_BACKUP, Category.YTG_CLOUD, Category.AI, Category.TOGETHER),
            "About & developer" to listOf(Category.CRASHES, Category.ABOUT, Category.UPDATES, Category.SETUP, Category.GUIDE),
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
        // One hero, followed by one list item per group.
        val idx = SettingsCatalog.Group.entries.map { dev.asfakul.yumeiro.ui.screens.settings.groupIndex(it) }
        assertEquals((1..7).toList(), idx)
    }

    @Test fun backupHasOneDestinationAndKeepsLegacyName() {
        assertEquals(Category.FORK_BACKUP, SettingsCatalog.fromName("BACKUP"))
        assertEquals(Category.FORK_BACKUP, Category.entries.single { it.route == "backup" })
        assertEquals(Category.FORK_BACKUP, SettingsCatalog.search("tachibk").single())
    }
}
