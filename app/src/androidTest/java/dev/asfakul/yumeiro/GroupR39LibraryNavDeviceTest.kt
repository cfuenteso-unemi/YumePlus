/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.library.LibraryCategories
import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.sources.manga.MangaItem
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.ui.navigation.NavPrefs
import dev.asfakul.yumeiro.ui.screens.profiles.ProfileSession
import dev.asfakul.yumeiro.ui.screens.settings.SettingsCatalog
import dev.asfakul.yumeiro.ui.screens.settings.SettingsLaunch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * r39 re-verification of r37 items 5–8 on a real phone / TV emulator (the r37 device test covered only part of them).
 *  a item 5: a saved manga is on Reading, never on the Library's Video tab.
 *  b item 6: My List is not on the bar, not offered in Settings → Navigation bar, and a bar saved with "mylist" drops it.
 *  c item 7: categories — create, rename, move, delete on Video; Reading has its own list (a Video category is not there).
 *  d item 8: a profile turned off is not on "Who's watching?"; a locked profile asks to unlock at start (default);
 *    turning "Locked profiles ask to unlock" off needs that unlock, then the start opens straight in.
 * Log tag YuR39Lib; a line "R39LIB_RESULT_<x> PASS" per test.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GroupR39LibraryNavDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val manga = MangaItem("yu_r39_provider", "yur39://manga/1", "Yu R39 Manga Shelf", null)
    private val show = OnlineItem("Yu R39 Cat Show", "yur39cat://show", "YuR39CatApi", null)
    private val addedProfiles = mutableListOf<String>()

    private fun log(s: String) = Log.i("YuR39Lib", s)
    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun hasText(t: String) = runCatching { rule.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun settle(ms: Long = 900) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + ms
        var done = false
        while (SystemClock.uptimeMillis() < end) { if (runCatching(ok).getOrDefault(false)) { done = true; break }; settle(250) }
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }
    /** Every test tag on screen that contains [part]. */
    private fun tagsWith(part: String): List<String> = runCatching {
        rule.onAllNodes(SemanticsMatcher("tag has $part") { n -> n.config.getOrNull(SemanticsProperties.TestTag)?.contains(part) == true }, true)
            .fetchSemanticsNodes().mapNotNull { it.config.getOrNull(SemanticsProperties.TestTag) }
    }.getOrDefault(emptyList())
    private fun back() { InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK); settle() }
    private fun openLibrary() {
        FirstRun.toTabs(rule)
        wait("bar") { FirstRun.hasNav(rule, "nav_tab_library") }
        FirstRun.clickTag(rule, "nav_tab_library"); settle()
        wait("Library page") { has("library_screen_root") }
    }
    private fun openSettings(c: SettingsCatalog.Category, root: String) {
        if (has(root)) return
        // A settings page restored after a restart hides the bar: step back to it first.
        repeat(4) { if (!FirstRun.hasNav(rule, "nav_tab_settings") && !has("profile_gate") && !has("pin_pad")) back() }
        FirstRun.toTabs(rule)
        SettingsLaunch.request(c)
        wait("bar") { FirstRun.hasNav(rule, "nav_tab_settings") }
        FirstRun.clickTag(rule, "nav_tab_settings"); settle()
        wait(root) { has(root) }
    }
    /** MainActivity.onCreate again (ProfileSession.decide runs there), as when Yumeiro is opened again. */
    private fun restart() {
        rule.runOnUiThread { ProfileSession.chosen.value = false }
        rule.activityRule.scenario.recreate(); settle(1_500)
    }

    @After fun clean() {
        runCatching { if (MangaLibrary.get(manga.providerId, manga.url)?.saved == true) MangaLibrary.toggleSaved(ctx, manga) }
        runCatching { OnlineBookmarks.remove(ctx, show.api, show.url) }
        runCatching { Profiles.select(ctx, Profiles.DEFAULT) }
        runCatching { Profiles.setPin(ctx, Profiles.DEFAULT, null) }
        addedProfiles.forEach { runCatching { Profiles.remove(ctx, it) } }
        runCatching { Profiles.setLockPrompt(ctx, true) }
        runCatching { Profiles.setAskPicker(ctx, true) }
        runCatching { rule.runOnUiThread { ProfileSession.chosen.value = true } }
        listOf(LibraryCategories.Domain.VIDEO, LibraryCategories.Domain.MANGA, LibraryCategories.Domain.NOVEL).forEach { d ->
            runCatching {
                LibraryCategories.Store.update(ctx, d) { data ->
                    data.categories.filter { it.name?.startsWith("Yu R39") == true }.fold(data) { acc, c -> acc.delete(c.id) }
                }
            }
        }
    }

    @Test fun a_readingTitlesStayOffTheVideoLibrary() {
        MangaLibrary.toggleSaved(ctx, manga)
        assertTrue("seed", MangaLibrary.get(manga.providerId, manga.url)?.saved == true)
        openLibrary()
        FirstRun.tapVisible(rule, "library_tab_video"); settle()
        // Walk the whole Video tab: the manga must not be on any shelf.
        val list = rule.onNodeWithTag("library_video", true)
        repeat(8) { runCatching { list.performScrollToNode(hasTestTag("video_empty")) }; settle(200) }
        assertFalse("manga shown on the Video library: ${tagsWith("lib_")}", hasText("Yu R39 Manga Shelf"))
        FirstRun.shot("r39_lib_a_video")
        FirstRun.tapVisible(rule, "library_tools_action"); settle()
        wait("Library tools") { has("lib_sc_reading") }
        FirstRun.tapVisible(rule, "lib_sc_reading"); settle(1_500)
        wait("Reading page shows the manga") { has("reading_page") && hasText("Yu R39 Manga Shelf") }
        FirstRun.shot("r39_lib_a_reading")
        log("R39LIB_RESULT_A PASS")
    }

    @Test fun b_myListIsNotANavigationLink() {
        // A bar saved before r37 with My List: it must load without it.
        ctx.getSharedPreferences(runCatching { Profiles.prefsName(ctx, "yu_nav") }.getOrDefault("yu_nav"), android.content.Context.MODE_PRIVATE)
            .edit().putString("shortcuts", "mylist,manga").commit()
        NavPrefs.unloadForTests(); NavPrefs.init(ctx)
        assertEquals(listOf(NavPrefs.Shortcut.MANGA), NavPrefs.config.value.shortcuts)
        assertTrue(NavPrefs.Shortcut.offered().none { it.id == "mylist" })
        FirstRun.toTabs(rule)
        wait("bar") { FirstRun.hasNav(rule, "nav_tab_settings") }
        assertTrue("My List on the bar: ${tagsWith("mylist")}", tagsWith("nav_tab_mylist").isEmpty())
        openSettings(SettingsCatalog.Category.NAVIGATION, "nav_order_row_nav_tab_settings")
        settle(800)
        wait("Navigation bar editor") { tagsWith("nav_order_row_").isNotEmpty() && tagsWith("nav_more_row_").isNotEmpty() }
        FirstRun.shot("r39_nav_b_editor")
        assertTrue("My List offered: ${tagsWith("mylist")}", tagsWith("mylist").isEmpty())
        runCatching { NavPrefs.setShortcut(ctx, NavPrefs.Shortcut.MANGA, false) }
        log("R39LIB_RESULT_B PASS")
    }

    @Test fun c_categoriesCreateRenameMoveDeleteAndReadingIsSeparate() {
        // The category tabs show once something is saved.
        OnlineBookmarks.save(ctx, show, OnlineBookmarks.Status.PLAN)
        openLibrary()
        runCatching { rule.onNodeWithTag("library_video", true).performScrollToNode(hasTestTag("lib_cat_video")) }; settle(400)
        wait("Video category row") { has("lib_cat_video_edit") }
        FirstRun.tapVisible(rule, "lib_cat_video_edit"); settle()
        wait("edit sheet") { has("lib_cat_edit_sheet") }
        // Create.
        FirstRun.tapVisible(rule, "lib_cat_new"); settle()
        wait("name dialog") { has("lib_cat_name_input") }
        rule.onNodeWithTag("lib_cat_name_input", true).performTextInput("Yu R39 Weekend"); settle(300)
        rule.onNodeWithTag("lib_cat_name_ok", true).performClick(); settle()
        val vid = LibraryCategories.Domain.VIDEO
        fun video() = LibraryCategories.Store.state(vid).value.categories
        wait("created") { video().any { it.name == "Yu R39 Weekend" } }
        val id = video().first { it.name == "Yu R39 Weekend" }.id
        wait("row on the sheet") { has("lib_cat_row_$id") }
        // Duplicate name is refused (problem shown, OK disabled).
        FirstRun.tapVisible(rule, "lib_cat_new"); settle()
        rule.onNodeWithTag("lib_cat_name_input", true).performTextInput("Yu R39 Weekend"); settle(400)
        wait("duplicate refused") { has("lib_cat_name_problem") }
        // The first Back may only close the keyboard.
        repeat(3) { if (has("lib_cat_name_input")) back() }
        wait("name dialog closed") { !has("lib_cat_name_input") }
        // Rename.
        FirstRun.tapVisible(rule, "lib_cat_rename_$id"); settle()
        wait("rename dialog") { has("lib_cat_name_input") }
        rule.onNodeWithTag("lib_cat_name_input", true).performTextClearance()
        rule.onNodeWithTag("lib_cat_name_input", true).performTextInput("Yu R39 Late night"); settle(300)
        rule.onNodeWithTag("lib_cat_name_ok", true).performClick(); settle()
        wait("rename dialog closed") { !has("lib_cat_name_input") }
        wait("renamed") { video().firstOrNull { it.id == id }?.name == "Yu R39 Late night" }
        // Move up one place.
        val before = video().indexOfFirst { it.id == id }
        FirstRun.tapVisible(rule, "lib_cat_up_$id"); settle()
        wait("moved up") { video().indexOfFirst { it.id == id } == before - 1 }
        FirstRun.shot("r39_lib_c_edit")
        // Delete (DANGER dialog → Delete).
        FirstRun.tapVisible(rule, "lib_cat_delete_$id"); settle()
        wait("delete dialog") { has("lib_cat_delete_ok") }
        rule.onNodeWithTag("lib_cat_delete_ok", true).performClick(); settle()
        wait("deleted") { video().none { it.id == id } }
        // Built-ins cannot be deleted.
        assertTrue("a default can be deleted", !has("lib_cat_delete_${LibraryCategories.Builtin.WATCHING.id}"))
        back()
        // Reading has its own list: a Reading category is not on Video, and the reverse.
        // The Reading category tabs show once a title is saved there.
        if (MangaLibrary.get(manga.providerId, manga.url)?.saved != true) MangaLibrary.toggleSaved(ctx, manga)
        LibraryCategories.Store.update(ctx, LibraryCategories.Domain.MANGA) { it.create("Yu R39 Manhwa") { c -> c.name ?: c.id }.first }
        FirstRun.tapVisible(rule, "library_tools_action"); settle()
        FirstRun.tapVisible(rule, "lib_sc_reading"); settle(1_500)
        wait("Reading page") { has("reading_page") }
        runCatching { rule.onNodeWithTag("reading_page", true).performScrollToNode(hasTestTag("lib_cat_manga")) }; settle(400)
        val rid = LibraryCategories.Store.state(LibraryCategories.Domain.MANGA).value.categories.first { it.name == "Yu R39 Manhwa" }.id
        runCatching { rule.onNodeWithTag("lib_cat_manga_tabs", true).performScrollToNode(hasTestTag("lib_cat_manga_$rid")) }; settle(400)
        wait("Reading category tab") { has("lib_cat_manga_$rid") }
        assertTrue("Reading category leaked to Video", video().none { it.name == "Yu R39 Manhwa" })
        FirstRun.shot("r39_lib_c_reading")
        log("R39LIB_RESULT_C PASS")
    }

    @Test fun d_whosWatchingProfilesOnOffAndLockedStart() {
        FirstRun.toTabs(rule)
        val kid = Profiles.add(ctx, "Yu R39 Kid", dev.asfakul.yumeiro.ui.theme.AccentTone.entries.first()).id.also { addedProfiles += it }
        val guest = Profiles.add(ctx, "Yu R39 Guest", dev.asfakul.yumeiro.ui.theme.AccentTone.entries.first()).id.also { addedProfiles += it }
        Profiles.setAskPicker(ctx, true); Profiles.setLockPrompt(ctx, true)
        openSettings(SettingsCatalog.Category.WHOS_WATCHING, "whos_watching_settings")
        wait("profile rows") { has("ww_show_$kid") && has("ww_show_$guest") }
        FirstRun.tapVisible(rule, "ww_show_$kid"); settle()
        wait("Kid hidden") { Profiles.find(ctx, kid)?.enabled == false }
        FirstRun.shot("r39_ww_d_settings")
        restart()
        wait("Who's watching? at start") { has("profile_gate") }
        assertTrue("Guest offered", has("profile_pick_$guest"))
        assertTrue("hidden Kid offered", !has("profile_pick_$kid"))
        FirstRun.shot("r39_ww_d_gate")
        rule.onAllNodesWithTag("profile_pick_${Profiles.DEFAULT}", true)[0].performClick(); settle(1_500)
        wait("gate closed") { !has("profile_gate") }
        // Only one profile offered + locked current → still asked (lock prompt default on).
        Profiles.setEnabled(ctx, guest, false)
        assertTrue(Profiles.setPin(ctx, Profiles.DEFAULT, "4826"))
        restart()
        wait("locked profile asks at start") { has("profile_gate") || has("pin_pad") }
        if (!has("pin_pad")) { rule.onAllNodesWithTag("profile_pick_${Profiles.DEFAULT}", true)[0].performClick(); settle() }
        wait("PIN pad") { has("pin_pad") }
        "4826".forEach { d -> rule.onAllNodesWithTag("pin_key_$d", true)[0].performClick(); rule.waitForIdle() }
        if (has("pin_key_ok")) rule.onAllNodesWithTag("pin_key_ok", true)[0].performClick()
        settle(1_500)
        wait("unlocked") { !has("profile_gate") && !has("pin_pad") }
        // Turning the lock prompt off asks for the unlock first.
        openSettings(SettingsCatalog.Category.WHOS_WATCHING, "whos_watching_settings")
        FirstRun.tapVisible(rule, "ww_lock"); settle()
        wait("unlock asked before turning it off") { has("pin_pad") }
        assertTrue("turned off without unlock", Profiles.lockPrompt(ctx))
        "4826".forEach { d -> rule.onAllNodesWithTag("pin_key_$d", true)[0].performClick(); rule.waitForIdle() }
        if (has("pin_key_ok")) rule.onAllNodesWithTag("pin_key_ok", true)[0].performClick()
        wait("lock prompt off") { !Profiles.lockPrompt(ctx) }
        restart()
        settle(1_500)
        assertTrue("asked at start with the prompt off: ${FirstRun.onScreen(rule)}", !has("profile_gate") && !has("pin_pad"))
        log("R39LIB_RESULT_D PASS")
    }
}
