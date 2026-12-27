/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.profiles

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.InstalledExtension
import dev.asfakul.yumeiro.ui.theme.AccentTone
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * r41 item 57: each profile has its own extensions and repositories (r37 item 9 had made them one shared list, so
 * Profile 1's extensions showed in Profile 2). Extensions installed while sharing was on (no ownership record)
 * belong to the main profile after the update. The file stays shared: removing it in one profile keeps it for a
 * profile that still has it. A profile switch restarts the app, modelled by ExtensionManager.resetForTests() +
 * ensureLoaded().
 * Old code (scoping off): the second profile sees the main profile's extensions and the guest's repository leaks.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProfileExtensionsTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()
    private val dir get() = File(ctx.filesDir, "extensions")
    private lateinit var server: MockWebServer

    private fun ext(name: String) = InstalledExtension(
        internalName = name, name = name, version = 1, repoUrl = "https://r.example/repo.json", repoName = "R",
        fileName = "$name.cs3", sourceUrl = "https://r.example/$name.cs3", sha256 = "0", enabled = false,
    )

    private fun writeState(vararg list: InstalledExtension) {
        dir.mkdirs()
        list.forEach { File(dir, "plugins").mkdirs(); File(File(dir, "plugins"), it.fileName).writeText("x") }
        File(dir, "state.json").writeText(JSONObject().put("version", 1).put("installed", JSONArray().apply { list.forEach { put(it.toJson()) } })
            .put("repos", JSONArray()).put("removedDefaults", JSONArray()).toString())
    }

    private fun restartAs(id: String) = runBlocking {
        Profiles.select(ctx, id)
        ExtensionManager.resetForTests(); ProfileScope.resetMemoryForTests()
        ExtensionManager.ensureLoaded(ctx)
    }
    private fun names() = ExtensionManager.state.value.installed.map { it.name }.sorted()

    @Before fun setUp() {
        dir.deleteRecursively(); Profiles.resetForTests(ctx); ProfileScope.resetForTests(ctx); ExtensionManager.resetForTests()
        server = MockWebServer(); server.start()
    }
    @After fun tearDown() { server.close(); ExtensionManager.resetForTests(); ProfileScope.resetForTests(ctx); Profiles.resetForTests(ctx) }

    @Test fun tableRules() {
        val t = ProfileScope.Table().seeded(listOf("a"), listOf("0", "1"))
        assertTrue(t.visible("a", "0") && t.visible("a", "1"))
        assertTrue("no record = everyone (restored backup)", t.visible("restored", "1"))
        val c = t.claim("b", "1")
        assertFalse(c.visible("b", "0")); assertTrue(c.visible("b", "1"))
        val r = c.release("a", "1", listOf("0", "1"))
        assertFalse(r.visible("a", "1")); assertTrue(r.keptByOthers("a"))
        assertFalse(c.release("b", "1", listOf("0", "1")).keptByOthers("b"))
        assertTrue(c.dropProfile("1").orphan("b"))
        assertEquals(c, ProfileScope.Table.fromJson(c.toJson()))
        assertEquals("seeding runs once", t, t.seeded(listOf("x"), listOf("9")))
        // r41 item 57: keys with no record go to the main profile once; recorded owners stay.
        val o = c.owned(listOf("a", "b", "old"), "0")
        assertTrue(o.visible("old", "0")); assertFalse("installed while shared: main profile only", o.visible("old", "1"))
        assertTrue("a recorded owner keeps it", o.visible("b", "1") && o.visible("a", "1"))
        assertEquals("runs once", o, o.owned(listOf("later"), "0"))
        assertEquals(o, ProfileScope.Table.fromJson(o.toJson()))
    }

    /**
     * 22-Dec item 21: a new profile is a fresh instance (no extension of the main profile's); what it installs is
     * only its own, and the main profile keeps exactly its own.
     */
    @Test fun eachProfileHasItsOwnExtensions() {
        assertTrue(ProfileScope.enabled())
        val kid = Profiles.add(ctx, "Kid", AccentTone.SAKURA)
        writeState(ext("Alpha"), ext("Beta"))
        restartAs(Profiles.DEFAULT)
        assertEquals(listOf("Alpha", "Beta"), names())
        restartAs(kid.id)
        assertEquals("a new profile starts with no extension", emptyList<String>(), names())
        // The kid installs two of its own (written while it is open, as an install does).
        writeState(ext("Alpha"), ext("Beta"), ext("KidOne"), ext("KidTwo"))
        restartAs(kid.id)
        assertEquals("exactly the two it installed", listOf("KidOne", "KidTwo"), names())
        restartAs(Profiles.DEFAULT)
        assertEquals("the main profile keeps exactly its own", listOf("Alpha", "Beta"), names())
        restartAs(kid.id)
        runBlocking { ExtensionManager.uninstall(ctx, ext("KidOne").key) }
        restartAs(kid.id)
        assertEquals(listOf("KidTwo"), names())
        restartAs(Profiles.DEFAULT)
        assertEquals(listOf("Alpha", "Beta"), names())
    }

    @Test fun aGuestsRepositoryIsItsOwn() {
        writeState(ext("Alpha"), ext("Beta"), ext("Gamma"))
        restartAs(Profiles.DEFAULT)
        val guest = Profiles.add(ctx, "Guest", AccentTone.MATCHA)
        restartAs(guest.id)
        assertEquals("22-Dec item 21: a fresh instance", 0, names().size)
        server.enqueue(MockResponse.Builder().body("""{"name":"Guest repo","pluginLists":["plugins.json"]}""").build())
        val url = server.url("/repo.json").toString()
        runBlocking { ExtensionManager.addRepository(ctx, url) }
        assertEquals(listOf("Guest repo"), ExtensionManager.state.value.repos.map { it.name })
        restartAs(Profiles.DEFAULT)
        assertEquals(3, names().size)
        assertEquals("the parent does not get the guest's repository", emptyList<String>(), ExtensionManager.state.value.repos.map { it.name })
        assertTrue(Profiles.remove(ctx, guest.id))
        restartAs(Profiles.DEFAULT)
        assertEquals("removing a profile keeps the main profile's sources", 3, names().size)
        assertEquals("and drops what only it had", emptyList<String>(), ExtensionManager.state.value.repos.map { it.name })
    }

    /**
     * 22-Dec item 21, the owner's bug: the main profile has hundreds of extensions; profiles 2 to 7 see none of them,
     * and an extension one of them installs shows in that profile only (it used to show in the others too).
     */
    @Test fun sixMoreProfilesStartFreshAndSeeOnlyTheirOwn() {
        val all = (1..400).map { ext("E%03d".format(it)) }
        writeState(*all.toTypedArray())
        restartAs(Profiles.DEFAULT)
        assertEquals(400, names().size)
        val ids = (2..7).map { Profiles.add(ctx, "P$it", AccentTone.SAKURA).id }
        ids.forEach { id -> restartAs(id); assertEquals("profile $id starts empty", emptyList<String>(), names()) }
        restartAs(ids[0])
        writeState(*(all + ext("OnlyP2")).toTypedArray())
        restartAs(ids[0])
        assertEquals(listOf("OnlyP2"), names())
        ids.drop(1).forEach { id -> restartAs(id); assertEquals("profile $id never sees profile 2's", emptyList<String>(), names()) }
        restartAs(Profiles.DEFAULT)
        assertEquals(400, names().size)
    }

    /**
     * 22-Dec item 21: clones recorded by r62 that were not applied yet are dropped; a profile keeps what it already
     * has (nothing is taken away on update).
     */
    @Test fun pendingClonesAreDroppedAndOwnedKeysKept() {
        writeState(ext("Alpha"), ext("Beta"), ext("Gamma"))
        val empty = Profiles.add(ctx, "Old", AccentTone.SAKURA)
        val own = Profiles.add(ctx, "OwnOne", AccentTone.FUJI)
        ProfileScope.resetForTests(ctx)
        val t = JSONObject().put("init", true).put("v2", true).put("owners", JSONObject()
            .put(ext("Alpha").key, JSONArray(listOf("0"))).put(ext("Beta").key, JSONArray(listOf("0")))
            .put(ext("Gamma").key, JSONArray(listOf("0", own.id))))
        val clones = JSONObject().put(empty.id, JSONObject().put("from", "0").put("ifEmpty", false))
        File(ctx.filesDir, ProfileScope.FILE).writeText(JSONObject().put(ProfileScope.EXTENSIONS, t).put("_clones", clones).put("_v3", true).toString())
        restartAs(empty.id)
        assertEquals("a pending clone is not applied", emptyList<String>(), names())
        restartAs(own.id)
        assertEquals("one that has its own keeps exactly those", listOf("Gamma"), names())
        assertFalse(File(ctx.filesDir, ProfileScope.FILE).readText().contains("_clones"))
    }

    /** 22-Dec item 21: a reset profile starts empty like a new install; nothing of another profile is touched. */
    @Test fun resetRules() {
        writeState(ext("Alpha"), ext("Beta"))
        restartAs(Profiles.DEFAULT)
        val kid = Profiles.add(ctx, "Kid", AccentTone.SAKURA)
        val other = Profiles.add(ctx, "Other", AccentTone.FUJI)
        restartAs(kid.id)
        writeState(ext("Alpha"), ext("Beta"), ext("Kid1"))
        restartAs(kid.id)
        assertEquals(listOf("Kid1"), names())
        ProfileScope.resetProfile(ctx, kid.id)
        restartAs(kid.id)
        assertEquals("a reset profile starts empty", emptyList<String>(), names())
        ProfileScope.resetProfile(ctx, Profiles.DEFAULT)
        restartAs(Profiles.DEFAULT)
        assertEquals("the main profile starts like a new install", emptyList<String>(), names())
        restartAs(other.id)
        assertEquals("nothing of another profile is touched", emptyList<String>(), names())
    }
}
