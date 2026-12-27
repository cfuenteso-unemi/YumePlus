/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.profiles

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.backup.HistoryWipe
import dev.asfakul.yumeiro.backup.PendingRestore
import dev.asfakul.yumeiro.backup.ProfileBackup
import dev.asfakul.yumeiro.backup.ResetCenter
import dev.asfakul.yumeiro.ui.theme.AccentTone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * r62 item 7 (owner: "every profile is fully isolated, a complete clone keyed by profile ID: its own history, data,
 * extensions, library, reading progress, settings, downloads, YTG Cloud state, tracker state. No shared data between
 * profiles, ever ... Default profile cannot be deleted, only reset ... reset/delete must remove everything of that
 * profile and nothing of others").
 *
 * Old code: extension settings, tracker links, the scrobble queue, scanlator picks, song edits, the Show videos from
 * layout and more were one file for every profile; "yumix_defaults", title art, notes, offline chapters and other
 * files of the main profile went into another profile's backup; a deleted profile's data / extension settings files
 * stayed; the Reset centre wiped every profile's history; the default profile could not be reset.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProfileIsolationTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()
    private fun prefs(name: String) = ctx.getSharedPreferences(name, Context.MODE_PRIVATE)
    private fun prefFile(name: String) = File(File(ctx.applicationInfo.dataDir, "shared_prefs"), "$name.xml")
    private val touched = listOf("mt_player", "title_track_v1", "scrobble", "song_edits", "source_4242", "js_source_x", "script_kv_y",
        "rebuild_preference", "yumix_layout", "yumix_defaults", "mt_network", "online_history_test", "local_library", "online")

    private fun wipeAll() {
        touched.forEach { n -> ProfilePrefs.raw(ctx, n).edit().clear().commit() }
        ProfilePrefs.raw(ctx, "_profile_prefs_seeded").edit().clear().commit()
        File(ctx.applicationInfo.dataDir, "shared_prefs").listFiles()?.filter { it.name.contains("@p") }?.forEach { ctx.deleteSharedPreferences(it.name.removeSuffix(".xml")) }
        ProfileData.OWN_FILES.forEach { File(ctx.filesDir, it.trimEnd('/')).deleteRecursively() }
        PendingRestore.discard(ctx)
        ProfilePrefs.forgetMemoryForTests()
        ProfileScope.resetForTests(ctx)
        Profiles.resetForTests(ctx)
    }

    @Before fun setUp() = wipeAll()
    @After fun tearDown() { runCatching { Profiles.select(ctx, Profiles.DEFAULT) }; wipeAll() }

    // region routing of every store

    @Test fun everyPersonalStoreIsRoutedAndDeviceStoresStayShared() {
        val kid = Profiles.add(ctx, "Kid", AccentTone.SAKURA)
        Profiles.select(ctx, kid.id)
        for (n in listOf("mt_player", "yumix_layout", "rebuild_preference", "title_track_v1", "scrobble", "manga_scanlators_v1",
                "song_edits", "new_episodes", "source_4242", "source_-17", "js_source_x", "script_kv_y", "yumeiro_catalog",
                "home_servers", "provider_overrides", "tracking_v2", ctx.packageName + "_preferences")) {
            assertEquals("$n is the profile's own", "$n@p${kid.id}", ProfilePrefs.route(ctx, n))
        }
        for (n in listOf("mt_network", "online_settings", "online_secrets", "profiles", "feature_flags", "_profile_guard")) {
            assertEquals("$n stays device-wide", n, ProfilePrefs.route(ctx, n))
        }
        Profiles.select(ctx, Profiles.DEFAULT)
        assertEquals("the main profile keeps the plain names", "scrobble", ProfilePrefs.route(ctx, "scrobble"))
    }

    @Test fun aNewProfileStartsAtTheDefaults() {
        prefs("title_track_v1").edit().putString("anilist|show", "123").commit()
        prefs("mt_player").edit().putFloat("speed", 1.5f).commit()
        prefs("source_4242").edit().putString("quality", "1080").commit()
        val kid = Profiles.add(ctx, "Kid", AccentTone.SAKURA)
        Profiles.select(ctx, kid.id)
        assertNull("a new profile sees none of the main profile's tracker links", prefs("title_track_v1").getString("anilist|show", null))
        // 22-Dec item 21: a fresh instance, no copy of the main profile's settings or extension settings.
        assertEquals("settings start at the defaults", 1f, prefs("mt_player").getFloat("speed", 1f))
        assertNull("an extension's settings start empty", prefs("source_4242").getString("quality", null))
        prefs("source_4242").edit().putString("quality", "720").commit()
        prefs("title_track_v1").edit().putString("anilist|kid", "9").commit()
        Profiles.select(ctx, Profiles.DEFAULT)
        assertEquals("the kid's change stays the kid's", "1080", prefs("source_4242").getString("quality", null))
        assertFalse(prefs("title_track_v1").contains("anilist|kid"))
    }

    @Test fun aProfileFromBeforeR62InheritsTheOnceSharedDataOnce() {
        val old = Profiles.add(ctx, "Old", AccentTone.SAKURA)
        // As r61 left it: no "made in r62" marks for its data files, and the data was one shared file.
        ProfilePrefs.raw(ctx, "_profile_prefs_seeded").edit().clear().commit()
        prefs("scrobble").edit().putString("q", "[1]").commit()
        Profiles.select(ctx, old.id)
        assertEquals("what it saw until now does not disappear", "[1]", prefs("scrobble").getString("q", null))
        Profiles.select(ctx, Profiles.DEFAULT)
        prefs("scrobble").edit().putString("q", "[1,2]").commit()
        Profiles.select(ctx, old.id)
        assertEquals("copied once, then its own", "[1]", prefs("scrobble").getString("q", null))
    }

    // endregion

    // region history, library and settings of profile 2 are invisible to 1 and 3

    private fun writeEverything() {
        Profiles.file(ctx, "online_history.json").writeText("""[{"t":"p2"}]""")
        Profiles.file(ctx, "online_bookmarks.json").writeText("""{"p2":1}""")
        Profiles.file(ctx, "title_notes.json").writeText("""{"p2":"note"}""")
        File(Profiles.file(ctx, "title_art"), "x.jpg").apply { parentFile?.mkdirs() }.writeText("img")
        prefs(Profiles.prefsName(ctx, "local_library")).edit().putString("x", "p2").commit()
        prefs("mt_player").edit().putFloat("speed", 2f).commit()
        prefs("song_edits").edit().putString("s", "p2").commit()
    }

    private fun seesNothingOfProfile2() {
        assertFalse(Profiles.file(ctx, "online_history.json").readTextOrEmpty().contains("p2"))
        assertFalse(Profiles.file(ctx, "online_bookmarks.json").readTextOrEmpty().contains("p2"))
        assertFalse(Profiles.file(ctx, "title_notes.json").readTextOrEmpty().contains("p2"))
        assertFalse(File(Profiles.file(ctx, "title_art"), "x.jpg").exists())
        assertNull(prefs(Profiles.prefsName(ctx, "local_library")).getString("x", null))
        assertEquals(1f, prefs("mt_player").getFloat("speed", 1f))
        assertNull(prefs("song_edits").getString("s", null))
    }

    private fun File.readTextOrEmpty() = if (isFile) readText() else ""

    @Test fun profile2sHistoryLibraryAndSettingsAreInvisibleToProfiles1And3() {
        val p2 = Profiles.add(ctx, "Two", AccentTone.SAKURA)
        val p3 = Profiles.add(ctx, "Three", AccentTone.FUJI)
        Profiles.select(ctx, p2.id); writeEverything()
        Profiles.select(ctx, Profiles.DEFAULT); seesNothingOfProfile2()
        Profiles.select(ctx, p3.id); seesNothingOfProfile2()
    }

    // endregion

    // region delete and reset

    @Test fun deletingProfile3LeavesProfiles1And2Intact() {
        val p2 = Profiles.add(ctx, "Two", AccentTone.SAKURA)
        val p3 = Profiles.add(ctx, "Three", AccentTone.FUJI)
        prefs("song_edits").edit().putString("s", "main").commit()
        Profiles.file(ctx, "online_history.json").writeText("main")
        Profiles.select(ctx, p2.id); writeEverything()
        Profiles.select(ctx, p3.id)
        Profiles.file(ctx, "online_history.json").writeText("three")
        prefs("song_edits").edit().putString("s", "three").commit()
        prefs("source_4242").edit().putString("q", "three").commit()
        Profiles.select(ctx, Profiles.DEFAULT)
        assertTrue(Profiles.remove(ctx, p3.id))
        assertNull(Profiles.find(ctx, p3.id))
        assertFalse("its folder goes", File(Profiles.root(ctx), p3.id).exists())
        assertTrue("every one of its preference files goes", File(ctx.applicationInfo.dataDir, "shared_prefs").listFiles()!!.none { it.name.endsWith("@p${p3.id}.xml") })
        assertEquals("the main profile keeps its own", "main", Profiles.file(ctx, "online_history.json").readText())
        assertEquals("main", prefs("song_edits").getString("s", null))
        Profiles.select(ctx, p2.id)
        assertTrue("profile 2 keeps its own", Profiles.file(ctx, "online_history.json").readText().contains("p2"))
        assertEquals("p2", prefs("song_edits").getString("s", null))
        assertEquals(2f, prefs("mt_player").getFloat("speed", 1f))
    }

    @Test fun theDefaultProfileCanNotBeDeletedOnlyReset() {
        assertFalse(Profiles.remove(ctx, Profiles.DEFAULT))
        assertNotNull(Profiles.find(ctx, Profiles.DEFAULT))
        val p2 = Profiles.add(ctx, "Two", AccentTone.SAKURA)
        Profiles.select(ctx, p2.id); writeEverything()
        Profiles.select(ctx, Profiles.DEFAULT)
        Profiles.rename(ctx, Profiles.DEFAULT, "Mum")
        Profiles.setPin(ctx, Profiles.DEFAULT, "2468")
        Profiles.file(ctx, "online_history.json").writeText("main")
        File(ctx.filesDir, "title_art").apply { mkdirs() }.resolve("a.jpg").writeText("x")
        File(ctx.filesDir, "intel").apply { mkdirs() }.resolve("feed.json").writeText("{}")
        prefs("mt_player").edit().putFloat("speed", 0.5f).commit()
        prefs("song_edits").edit().putString("s", "main").commit()
        prefs("source_4242").edit().putString("q", "main").commit()
        prefs("mt_network").edit().putString("dns", "keep").commit()
        assertTrue(Profiles.reset(ctx, Profiles.DEFAULT))
        assertFalse("history goes", File(ctx.filesDir, "online_history.json").exists())
        assertFalse("title art goes", File(ctx.filesDir, "title_art").exists())
        assertFalse("taste data goes", File(ctx.filesDir, "intel").exists())
        assertEquals("settings go back to defaults", 1f, prefs("mt_player").getFloat("speed", 1f))
        assertNull(prefs("song_edits").getString("s", null))
        assertNull("extension settings go", prefs("source_4242").getString("q", null))
        assertEquals("device-wide settings stay", "keep", prefs("mt_network").getString("dns", null))
        val main = Profiles.find(ctx, Profiles.DEFAULT)!!
        assertEquals("identity stays", "Mum", main.name)
        assertTrue("its lock stays", main.hasPin)
        Profiles.select(ctx, p2.id)
        assertTrue("nothing of another profile is touched", Profiles.file(ctx, "online_history.json").readText().contains("p2"))
        assertEquals(2f, prefs("mt_player").getFloat("speed", 1f))
        assertEquals("p2", prefs("song_edits").getString("s", null))
    }

    @Test fun resettingAnotherProfileKeepsItButEmptiesIt() {
        prefs("mt_player").edit().putFloat("speed", 1.25f).commit()
        val p2 = Profiles.add(ctx, "Two", AccentTone.SAKURA)
        val p3 = Profiles.add(ctx, "Three", AccentTone.FUJI)
        Profiles.select(ctx, p3.id); prefs("song_edits").edit().putString("s", "three").commit()
        Profiles.select(ctx, p2.id); writeEverything()
        assertTrue(Profiles.reset(ctx, p2.id))
        assertNotNull("a reset profile stays", Profiles.find(ctx, p2.id))
        assertFalse(Profiles.file(ctx, "online_history.json").readTextOrEmpty().contains("p2"))
        assertEquals("22-Dec item 21: its settings start again at the defaults", 1f, prefs("mt_player").getFloat("speed", 1f))
        assertNull(prefs("song_edits").getString("s", null))
        Profiles.select(ctx, p3.id)
        assertEquals("profile 3 is untouched", "three", prefs("song_edits").getString("s", null))
    }

    @Test fun resettingTheOpenProfileIsStagedForTheNextStart() {
        val p2 = Profiles.add(ctx, "Two", AccentTone.SAKURA)
        assertTrue(ProfileReset.stage(ctx, p2.id))
        assertEquals("the app restarts into the profile being reset", p2.id, Profiles.currentId(ctx))
        assertTrue(PendingRestore.hasPending(ctx))
        writeEverything()
        // The next start (PendingRestore runs first thing in MTApplication.onCreate).
        assertTrue(PendingRestore.applyIfAny(ctx))
        assertFalse(Profiles.file(ctx, "online_history.json").readTextOrEmpty().contains("p2"))
        assertNull(prefs("song_edits").getString("s", null))
        assertEquals(listOf("2"), ProfileReset.idsIn(listOf("history", "profile:2")))
    }

    // endregion

    // region leftovers, backups, the Reset centre

    @Test fun leftoversOfAProfileThatIsGoneAreSweptAndOnlyThose() {
        val p2 = Profiles.add(ctx, "Two", AccentTone.SAKURA)
        File(Profiles.root(ctx), "99").apply { mkdirs() }.resolve("online_history.json").writeText("ghost")
        ProfilePrefs.raw(ctx, "mt_player@p99").edit().putFloat("speed", 3f).commit()
        Profiles.select(ctx, p2.id); writeEverything(); Profiles.select(ctx, Profiles.DEFAULT)
        ProfileData.sweepOrphans(ctx)
        assertFalse(File(Profiles.root(ctx), "99").exists())
        assertFalse(prefFile("mt_player@p99").exists())
        assertTrue("a profile that exists keeps its files", File(Profiles.root(ctx), p2.id).resolve("online_history.json").isFile)
        assertTrue(prefFile("mt_player@p${p2.id}").exists())
        // A damaged profile list never costs a profile its data.
        ProfilePrefs.raw(ctx, Profiles.PREFS).edit().putString("list", "{broken").commit()
        ProfileData.sweepOrphans(ctx)
        assertTrue(File(Profiles.root(ctx), p2.id).exists())
    }

    @Test fun backupsCarryOnlyTheProfilesOwnFiles() {
        for (n in listOf("yumix_defaults", "source_12", "js_source_a", "script_kv_b", "rebuild_preference", "scrobble", "title_track_v1", "yumix_layout"))
            assertTrue("$n of the main profile stays out of profile 2's backup", ProfileBackup.prefHidden(n, "2"))
        assertFalse("device-wide files travel", ProfileBackup.prefHidden("mt_network", "2"))
        for (f in listOf("title_art/a.jpg", "title_notes.json", "manga_offline/x/1.jpg", "novel_offline/b/book.json", "intel/feed.json",
                "ytg_cloud_index.json", "library_categories_video.json", "next_vault.json", "anticipation.json", "online_history.json.tmp"))
            assertTrue("$f of the main profile stays out of profile 2's backup", ProfileBackup.fileHidden(f, "2"))
        assertFalse(ProfileBackup.fileHidden("stremio/addons.json", "2"))
        assertEquals("profiles/3/title_art/a.jpg", ProfileBackup.mapFile("title_art/a.jpg", Profiles.DEFAULT, "3"))
        assertEquals("source_12@p3", ProfileBackup.mapPref("source_12", Profiles.DEFAULT, "3"))
    }

    @Test fun theResetCentreResetsOnlyTheOpenProfile() {
        val p2 = Profiles.add(ctx, "Two", AccentTone.SAKURA)
        val main = { n: String -> n == "song_edits" }
        assertTrue(ResetCenter.prefOfOther("song_edits@p3", p2.id, main))
        assertFalse(ResetCenter.prefOfOther("song_edits@p${p2.id}", p2.id, main))
        assertTrue("the main profile's own file is not profile 2's", ResetCenter.prefOfOther("song_edits", p2.id, main))
        assertFalse("device-wide files are reset as before", ResetCenter.prefOfOther("mt_network", p2.id, main))
        File(ctx.filesDir, "online_history.json").writeText("main")
        Profiles.select(ctx, p2.id); Profiles.file(ctx, "online_history.json").writeText("two")
        HistoryWipe.deleteFiles(ctx, p2.id)
        assertFalse(Profiles.file(ctx, "online_history.json").exists())
        assertTrue("the main profile's history stays", File(ctx.filesDir, "online_history.json").isFile)
    }

    /** Every `Profiles.file(..)` store in the app is in ProfileData's list (so delete / reset / backups know it). */
    @Test fun everyProfileFileIsKnownToProfileData() {
        val src = listOf(File("src/main/java"), File("app/src/main/java")).first { it.exists() }
        val missing = ArrayList<String>()
        src.walkTopDown().filter { it.extension == "kt" && it.name != "ProfileData.kt" }.forEach { f ->
            val t = f.readText()
            val consts = Regex("""const val (\w+) = "([^"]+)"""").findAll(t).associate { it.groupValues[1] to it.groupValues[2] }
            Regex("""Profiles\.file\([^,()]+,\s*("([^"]+)"|(\w+))""").findAll(t).forEach { m ->
                val name = m.groupValues[2].ifEmpty { consts[m.groupValues[3]] } ?: return@forEach
                if (!ProfileData.ownTopLevel(name)) missing += "${f.name}: $name"
            }
        }
        listOf("library_categories_video.json", "library_categories_reading.json").forEach { assertTrue(ProfileData.ownTopLevel(it)) }
        assertTrue("per-profile files unknown to ProfileData: $missing", missing.isEmpty())
    }

    // endregion
}
