/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.ExtensionReview
import dev.asfakul.yumeiro.online.ExtensionSources
import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.online.OnlineHistory
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.profiles.ProfileScope
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.ui.screens.profiles.ProfileSession
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * r41 item 57 on a real phone / TV emulator: every profile is its own identity.
 *  a the real Internet Archive extension installed in the main profile is not in a second profile's sources (the
 *    Yumix tab is shown there too); switching back, it is still in the main profile.
 *  b watch history, My List and a player setting made in the main profile are not in the second profile; a setting
 *    changed in the second profile does not change the main profile's.
 * A profile switch restarts the app; here each store is reloaded the same way (resetForTests + load).
 * Log tag YuR41Prof; a line "R41_57_RESULT_<x> PASS" per test.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GroupR41ProfilesDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext.applicationContext // the Application routes settings per profile
    private val installedKeys = mutableListOf<String>()
    private val addedProfiles = mutableListOf<String>()
    private val tag = System.nanoTime().toString().takeLast(6)

    private fun log(s: String) = Log.i("YuR41Prof", s)
    private fun settle(ms: Long = 700) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }

    /** What a profile switch does to the stores: they load again for the now open profile. */
    private fun switchTo(id: String) {
        Profiles.select(ctx, id)
        ExtensionManager.resetForTests(); ProfileScope.resetMemoryForTests()
        OnlineHistory.resetForTests(); OnlineBookmarks.unloadForTests()
        runBlocking { ExtensionManager.ensureLoaded(ctx) }
        OnlineHistory.ensureLoaded(ctx); OnlineBookmarks.ensureLoaded(ctx)
        rule.runOnUiThread { ProfileSession.chosen.value = true }
        rule.activityRule.scenario.recreate(); settle(1_500)
        if (runCatching { rule.onAllNodesWithTag("profile_gate", true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false))
            rule.onAllNodesWithTag("profile_pick_$id", true)[0].performClick()
        settle()
    }

    private fun newProfile(): String = Profiles.add(ctx, "Yu R41 Second $tag", dev.asfakul.yumeiro.ui.theme.AccentTone.entries.first()).id.also { addedProfiles += it }

    @After fun tearDown() {
        runCatching { switchTo(Profiles.DEFAULT) }
        runBlocking { installedKeys.forEach { k -> runCatching { ExtensionManager.uninstall(ctx, k) } } }
        addedProfiles.forEach { runCatching { Profiles.remove(ctx, it) } }
        runCatching { OnlineHistory.remove(ctx, API, URL) }
        runCatching { OnlineBookmarks.remove(ctx, API, URL) }
        runCatching { ctx.getSharedPreferences("mt_player", Context.MODE_PRIVATE).edit().remove(KEY).commit() }
    }

    @Test fun a_extensionsAreEachProfilesOwn() {
        assertTrue("per-profile extensions on", ProfileScope.enabled())
        FirstRun.toTabs(rule)
        val ia = runCatching {
            runBlocking { ExtensionSources.repoPlugins(ExtensionManager.DEFAULT_REPO).second }
                .first { it.internalName == ExtensionManager.DEFAULT_INTERNAL_NAME }
        }.onFailure { log("repo read failed: $it") }.getOrNull()
        assumeTrue("Internet Archive extension repository not reachable (no network)", ia != null)
        val had = ExtensionManager.state.value.installed.any { it.internalName == ia!!.internalName }
        if (!had) installedKeys += runBlocking { ExtensionManager.install(ctx, ia!!, ExtensionReview.Mode.AUTO) }.key
        fun iaHere() = ExtensionManager.state.value.installed.any { it.internalName == ia!!.internalName }
        assertTrue("installed in the main profile", iaHere())
        val mainProviders = ExtensionManager.providers().map { it.name }
        log("a main installed=${ExtensionManager.state.value.installed.map { it.name }} providers=$mainProviders")
        val second = newProfile()
        switchTo(second)
        val secondProviders = ExtensionManager.providers().map { it.name }
        log("a second installed=${ExtensionManager.state.value.installed.map { it.name }} providers=$secondProviders")
        // 22-Dec item 21: a new profile is a fresh instance: none of the main profile's extensions.
        assertFalse("a new profile starts without the main profile's extension", iaHere())
        runCatching { FirstRun.tapVisible(rule, "nav_tab_yumix"); settle(1_500) }
        FirstRun.shot("r41_57_a_second_profile_sources")
        // It installs its own; removing it there keeps the main profile's.
        installedKeys += runBlocking { ExtensionManager.install(ctx, ia!!, ExtensionReview.Mode.AUTO) }.key
        switchTo(second)
        assertTrue("installed in the second profile", iaHere())
        runBlocking { ExtensionManager.uninstall(ctx, ExtensionManager.state.value.installed.first { it.internalName == ia!!.internalName }.key) }
        switchTo(second)
        assertFalse("removed in the second profile", iaHere())
        switchTo(Profiles.DEFAULT)
        assertTrue("still in the main profile", iaHere())
        log("R41_57_RESULT_A PASS main=${mainProviders.size} second=${secondProviders.size}")
    }

    @Test fun b_historyLibraryAndSettingsAreEachProfilesOwn() {
        FirstRun.toTabs(rule)
        val item = OnlineItem("Solo Leveling $tag", URL, API, null)
        val entry = OnlineHistory.Entry(API, URL, item.name, null, emptyMap(), "Anime", "", "ep1", "Episode 1", 60_000, 1_440_000, System.currentTimeMillis())
        OnlineHistory.seedForTests(ctx, OnlineHistory.entries.value + entry)
        OnlineBookmarks.save(ctx, item)
        OnlineHistory.flush()
        val prefs = { ctx.getSharedPreferences("mt_player", Context.MODE_PRIVATE) }
        prefs().edit().putString(KEY, "main").commit()
        val second = newProfile()
        switchTo(second)
        log("b second history=${OnlineHistory.entries.value.size} list=${OnlineBookmarks.items.value.size} setting=${prefs().getString(KEY, null)}")
        assertTrue("history is the profile's own", OnlineHistory.entry(API, URL) == null)
        assertFalse("My List is the profile's own", OnlineBookmarks.isSaved(API, URL))
        assertEquals("22-Dec item 21: a new profile starts at the default settings", null, prefs().getString(KEY, null))
        prefs().edit().putString(KEY, "second").commit()
        FirstRun.shot("r41_57_b_second_profile_home")
        switchTo(Profiles.DEFAULT)
        assertTrue("the main profile's history is still there", OnlineHistory.entry(API, URL) != null)
        assertTrue("and its list", OnlineBookmarks.isSaved(API, URL))
        assertEquals("the second profile's change stayed there", "main", prefs().getString(KEY, null))
        switchTo(second)
        assertEquals("second", prefs().getString(KEY, null))
        log("R41_57_RESULT_B PASS")
    }

    private companion object {
        const val API = "Yu R41 Profiles"
        const val URL = "https://yu-r41.example/solo-leveling"
        const val KEY = "r41_57_probe"
    }
}
