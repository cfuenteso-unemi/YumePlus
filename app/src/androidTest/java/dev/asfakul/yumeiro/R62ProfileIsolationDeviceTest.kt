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
import dev.asfakul.yumeiro.backup.PendingRestore
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.online.OnlineHistory
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.profiles.ProfileReset
import dev.asfakul.yumeiro.profiles.ProfileScope
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.ui.screens.profiles.ProfileSession
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * r62 item 7 on a real phone / TV emulator: every profile is a complete clone keyed by its id.
 * History, My List and a setting written in profile 2 are not in profile 1 (main) or profile 3; deleting profile 3
 * leaves 1 and 2 as they were; the main profile cannot be deleted; resetting it (staged, applied at the next start
 * as the app does) empties it and leaves profile 2 alone.
 * Log tag YuR62Iso; one line "R62_ISO_RESULT PASS" at the end.
 */
@RunWith(AndroidJUnit4::class)
class R62ProfileIsolationDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private val added = mutableListOf<String>()
    private val tag = System.nanoTime().toString().takeLast(6)
    private fun log(s: String) = Log.i("YuR62Iso", s)
    private fun settle(ms: Long = 700) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun prefs() = ctx.getSharedPreferences("mt_player", Context.MODE_PRIVATE)

    private fun switchTo(id: String) {
        Profiles.select(ctx, id)
        reload()
        rule.runOnUiThread { ProfileSession.chosen.value = true }
        rule.activityRule.scenario.recreate(); settle(1_500)
        if (runCatching { rule.onAllNodesWithTag("profile_gate", true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false))
            rule.onAllNodesWithTag("profile_pick_$id", true)[0].performClick()
        settle()
    }

    private fun reload() {
        ExtensionManager.resetForTests(); ProfileScope.resetMemoryForTests()
        OnlineHistory.resetForTests(); OnlineBookmarks.unloadForTests()
        runBlocking { ExtensionManager.ensureLoaded(ctx) }
        OnlineHistory.ensureLoaded(ctx); OnlineBookmarks.ensureLoaded(ctx)
    }

    @After fun tearDown() {
        runCatching { switchTo(Profiles.DEFAULT) }
        added.forEach { runCatching { Profiles.remove(ctx, it) } }
    }

    private fun mine(): Triple<Boolean, Boolean, String?> =
        Triple(OnlineHistory.entry(API, URL) != null, OnlineBookmarks.isSaved(API, URL), prefs().getString(KEY, null))

    @Test fun profilesAreFullyIsolatedAndDeleteResetFollowTheRules() {
        FirstRun.toTabs(rule)
        switchTo(Profiles.DEFAULT)
        // The main profile has its own history entry (kept through the delete of profile 3).
        val mainItem = OnlineItem("Main $tag", MAIN_URL, API, null)
        OnlineHistory.seedForTests(ctx, OnlineHistory.entries.value + entry(mainItem, MAIN_URL))
        OnlineHistory.flush()
        val tone = Profiles.all(ctx).first().tone
        val p2 = Profiles.add(ctx, "R62 Two $tag", tone).id.also { added += it }
        val p3 = Profiles.add(ctx, "R62 Three $tag", tone).id.also { added += it }

        // Profile 2 writes history, My List and a setting.
        switchTo(p2)
        val item = OnlineItem("Frieren $tag", URL, API, null)
        OnlineHistory.seedForTests(ctx, OnlineHistory.entries.value + entry(item, URL))
        OnlineBookmarks.save(ctx, item); OnlineHistory.flush()
        prefs().edit().putString(KEY, "two").commit()
        assertEquals(Triple(true, true, "two"), mine())
        FirstRun.shot("r62iso_p2")

        switchTo(Profiles.DEFAULT)
        log("main sees ${mine()}")
        assertEquals("profile 1 sees nothing of profile 2", Triple(false, false, null), mine())
        assertTrue("the main profile's own history", OnlineHistory.entry(API, MAIN_URL) != null)
        switchTo(p3)
        log("p3 sees ${mine()}")
        assertEquals("profile 3 sees nothing of profile 2", Triple(false, false, null), mine())
        assertNull("nor of the main profile's history", OnlineHistory.entry(API, MAIN_URL))
        prefs().edit().putString(KEY, "three").commit()
        val p3Files = File(ctx.filesDir, "profiles/$p3").takeIf { it.exists() }

        // Delete profile 3: 1 and 2 are intact, nothing of 3 is left.
        switchTo(Profiles.DEFAULT)
        assertTrue("profile 3 deleted", Profiles.remove(ctx, p3)); added -= p3
        val prefsDir = File(ctx.applicationInfo.dataDir, "shared_prefs")
        val left = prefsDir.listFiles().orEmpty().map { it.name }.filter { it.contains("@p$p3.") || it.endsWith("@p$p3") }
        log("after delete of $p3: leftover prefs=$left dir=${p3Files?.exists()}")
        assertTrue("no settings of profile 3 left: $left", left.isEmpty())
        assertFalse("no files of profile 3 left", p3Files?.exists() == true)
        reload()
        assertTrue("main intact", OnlineHistory.entry(API, MAIN_URL) != null)
        switchTo(p2)
        assertEquals("profile 2 intact", Triple(true, true, "two"), mine())

        // The main profile can't be deleted, only reset.
        switchTo(Profiles.DEFAULT)
        assertFalse("the main profile can't be deleted", Profiles.remove(ctx, Profiles.DEFAULT))
        assertTrue(Profiles.find(ctx, Profiles.DEFAULT) != null)
        prefs().edit().putString(KEY, "main").commit()
        assertTrue("reset staged", ProfileReset.stage(ctx, Profiles.DEFAULT))
        // The app restarts here; the staged reset runs first thing at start.
        PendingRestore.applyIfAny(ctx)
        reload()
        log("main after reset: ${mine()} mainHistory=${OnlineHistory.entry(API, MAIN_URL) != null}")
        assertNull("the main profile's history is gone after its reset", OnlineHistory.entry(API, MAIN_URL))
        assertNull("its settings are reset", prefs().getString(KEY, null))
        assertTrue("the main profile still exists", Profiles.find(ctx, Profiles.DEFAULT) != null)
        switchTo(p2)
        assertEquals("profile 2 untouched by the main profile's reset", Triple(true, true, "two"), mine())
        FirstRun.shot("r62iso_done")
        log("R62_ISO_RESULT PASS")
    }

    private fun entry(item: OnlineItem, url: String) = OnlineHistory.Entry(
        API, url, item.name, null, emptyMap(), "Anime", "", "ep1", "Episode 1", 60_000, 1_440_000, System.currentTimeMillis(),
    )

    private companion object {
        const val API = "Yu R62 Profiles"
        const val URL = "https://yu-r62.example/frieren"
        const val MAIN_URL = "https://yu-r62.example/main-only"
        const val KEY = "r62_probe"
    }
}
