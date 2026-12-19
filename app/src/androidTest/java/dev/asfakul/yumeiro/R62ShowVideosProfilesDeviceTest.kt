/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.InstalledExtension
import dev.asfakul.yumeiro.profiles.ProfileScope
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.ui.screens.profiles.ProfileSession
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * r62 item 7 (owner bug, reported before and not fixed: "on profiles 2,3,5,6,7 the Show videos from section lists
 * only 5 extensions even when 400+ are installed").
 *
 * 400 CloudStream extensions are put into the real extension store (its state file and plugin folder, owned by the
 * main profile as after installing them there), then profiles 2 to 7 are made. On every profile the real Yumix
 * "Show videos from" sheet must have a row for each of the 400. Old code: the profiles own none of them (r41's
 * migration gave every extension to the main profile and new profiles started empty), so the sheet lists only
 * Yumeiro's built-in sources.
 * Log tag YuR62Show; one line "R62_SHOW <profile> PASS|FAIL rows=<n>/400" per profile.
 */
@RunWith(AndroidJUnit4::class)
class R62ShowVideosProfilesDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private fun log(m: String) = Log.i("YuR62Show", m)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun settle(ms: Long = 700) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun wait(what: String, ms: Long = 30_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r62show_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }

    private val extDir get() = File(ctx.filesDir, "extensions")
    private val stateFile get() = File(extDir, "state.json")
    private val scopeFile get() = File(ctx.filesDir, "profile_scope.json")
    private var stateBefore: String? = null
    private var scopeBefore: String? = null
    private val added = mutableListOf<String>()
    private val fakes = (1..COUNT).map { i ->
        InstalledExtension(
            internalName = "R62Fake%03d".format(i), name = "R62 Fake %03d".format(i), version = 1,
            repoUrl = REPO, repoName = "R62 fake repo", fileName = "R62Fake%03d.cs3".format(i),
            sourceUrl = "https://r62.invalid/R62Fake%03d.cs3".format(i), sha256 = "0", enabled = true,
        )
    }
    private val fakeNames = fakes.map { it.name }.toSet()

    @Before fun putFourHundredExtensionsIntoTheStore() {
        // r63: the files below are written under a running app. On the 2 GB phone its own start (extension store and
        // profile scope loading and saving) was still going and saved over them (run 50490023937: installed=0), so
        // the app is let finish starting first.
        FirstRun.toTabs(rule)
        runBlocking { ExtensionManager.ensureLoaded(ctx) }
        runCatching { rule.waitUntil(300_000) { ExtensionManager.state.value.ready } }
        settle(1_500)
        stateBefore = stateFile.takeIf { it.isFile }?.readText()
        scopeBefore = scopeFile.takeIf { it.isFile }?.readText()
        Profiles.select(ctx, Profiles.DEFAULT)
        // The fake entries never load as providers, and the Yumeiro extension is off on a fresh install, so Yumix
        // would show "Turn on the Yumeiro extension" instead of its filter. On, as on the owner's phone; restored after.
        hubWasOn = dev.asfakul.yumeiro.sources.hub.YumeiroHub.switchedOn(ctx)
        if (!hubWasOn) dev.asfakul.yumeiro.sources.hub.YumeiroHub.setEnabled(ctx, true)
        val o = stateBefore?.let { runCatching { JSONObject(it) }.getOrNull() } ?: JSONObject().put("version", 1).put("repos", JSONArray()).put("removedDefaults", JSONArray())
        val list = o.optJSONArray("installed") ?: JSONArray()
        val plugins = File(extDir, "plugins").apply { mkdirs() }
        fakes.forEach { e -> list.put(e.toJson()); File(plugins, e.fileName).writeText("not a plugin") }
        o.put("installed", list)
        stateFile.writeText(o.toString())
        // As after installing them in the main profile (ExtensionManager.install claims each for the open profile).
        fakes.forEach { ProfileScope.claim(ctx, ProfileScope.EXTENSIONS, it.key) }
        log("store: ${list.length()} installed (${fakes.size} fake)")
    }

    private var hubWasOn = true

    @After fun restore() {
        runCatching { switchTo(Profiles.DEFAULT) }
        if (!hubWasOn) runCatching { dev.asfakul.yumeiro.sources.hub.YumeiroHub.setEnabled(ctx, false) }
        added.forEach { runCatching { Profiles.remove(ctx, it) } }
        stateBefore?.let { stateFile.writeText(it) } ?: stateFile.delete()
        scopeBefore?.let { scopeFile.writeText(it) } ?: scopeFile.delete()
        fakes.forEach { File(File(extDir, "plugins"), it.fileName).let { f -> f.setWritable(true); f.delete() } }
        ExtensionManager.resetForTests(); ProfileScope.resetMemoryForTests()
    }

    /** What a profile switch does (the app restarts): the stores load again for the open profile. */
    private fun switchTo(id: String) {
        Profiles.select(ctx, id)
        ExtensionManager.resetForTests(); ProfileScope.resetMemoryForTests()
        runBlocking { ExtensionManager.ensureLoaded(ctx) }
        rule.runOnUiThread { ProfileSession.chosen.value = true }
        rule.activityRule.scenario.recreate(); settle(1_500)
        if (runCatching { has("profile_gate") }.getOrDefault(false)) rule.onAllNodesWithTag("profile_pick_$id", true)[0].performClick()
        settle()
    }

    private fun openAllProviders() {
        val tags = rule.onAllNodes(SemanticsMatcher("tag") { it.config.contains(SemanticsProperties.TestTag) && it.config[SemanticsProperties.TestTag].startsWith("online_filter_provider_") }, true)
            .fetchSemanticsNodes().map { it.config[SemanticsProperties.TestTag] }
        tags.asReversed().forEach { t ->
            val n = rule.onAllNodesWithTag(t, true)
            if (n.fetchSemanticsNodes().isNotEmpty() && n[0].fetchSemanticsNode().config.getOrElse(SemanticsProperties.StateDescription) { "" } == "Collapsed") { n[0].performClick(); rule.waitForIdle() }
        }
    }

    /** The sheet's rows ("online_filter_<name>") among [names], scrolling the sheet's own list to the end. */
    private fun rowsSeen(names: Set<String>): Set<String> {
        val seen = HashSet<String>()
        fun collect() {
            rule.onAllNodes(SemanticsMatcher("tag") { it.config.contains(SemanticsProperties.TestTag) }, true).fetchSemanticsNodes().forEach { n ->
                val t = n.config[SemanticsProperties.TestTag]
                if (t.startsWith("online_filter_")) t.removePrefix("online_filter_").let { if (it in names) seen += it }
            }
        }
        collect()
        val sheet = hasScrollToIndexAction() and hasTestTag("online_filter_list")
        if (rule.onAllNodes(sheet, true).fetchSemanticsNodes().isEmpty()) return seen
        var i = 0
        while (i < names.size + 80 && seen.size < names.size) {
            runCatching { rule.onAllNodes(sheet, true)[0].performScrollToIndex(i) }.onFailure { collect(); return seen }
            rule.waitForIdle(); collect(); i += 6
        }
        return seen
    }

    /** The real sheet of profile [label]: every fake extension is a row. */
    private fun sheetRows(label: String): Int {
        FirstRun.toTabs(rule)
        FirstRun.tapVisible(rule, "nav_tab_yumix"); rule.waitForIdle()
        runCatching { FirstRun.tapVisible(rule, "quick_card_hues", 3_000) }; rule.waitForIdle()
        wait("Yumix with its filter ($label)", 180_000) { has("online_filter") }
        wait("extensions settled ($label)", 300_000) { ExtensionManager.state.value.ready }
        FirstRun.tapVisible(rule, "online_filter")
        wait("the Show videos from sheet ($label)") { has("online_filter_sheet") }
        openAllProviders()
        val seen = rowsSeen(fakeNames)
        FirstRun.shot("r62show_sheet_$label")
        runCatching { androidx.test.espresso.Espresso.pressBack() }; settle(400)
        return seen.size
    }

    @Test fun everyProfileListsEveryInstalledExtension() {
        switchTo(Profiles.DEFAULT)
        val installedMain = ExtensionManager.state.value.installed.count { it.name in fakeNames }
        val mainRows = sheetRows("main")
        log("R62_SHOW main ${if (mainRows >= COUNT) "PASS" else "FAIL"} installed=$installedMain rows=$mainRows/$COUNT")
        assertTrue("the main profile lists all $COUNT: rows=$mainRows installed=$installedMain", mainRows >= COUNT)
        val tone = Profiles.all(ctx).first().tone
        // Profiles 2 to 7 (six more; the phone allows 8).
        val room = Profiles.MAX_PROFILES - Profiles.all(ctx).size
        val ids = (2..7).take(room.coerceAtLeast(0)).map { n -> Profiles.add(ctx, "R62 Profile $n", tone).id.also { added += it } }
        assertTrue("room for six more profiles (${Profiles.all(ctx).size} exist)", ids.size == 6)
        val fails = ArrayList<String>()
        ids.forEachIndexed { i, id ->
            switchTo(id)
            val installed = ExtensionManager.state.value.installed.count { it.name in fakeNames }
            val rows = sheetRows("p${i + 2}")
            val ok = installed == COUNT && rows >= COUNT
            log("R62_SHOW p${i + 2} (id $id) ${if (ok) "PASS" else "FAIL"} installed=$installed rows=$rows/$COUNT")
            if (!ok) fails += "profile ${i + 2}: installed=$installed rows=$rows"
        }
        log("R62_SHOW_RESULT ${if (fails.isEmpty()) "PASS" else "FAIL"} $fails")
        assertTrue("every profile shows all $COUNT installed extensions like the main profile: $fails", fails.isEmpty())
    }

    private companion object {
        const val COUNT = 400
        const val REPO = "https://r62.invalid/repo.json"
    }
}
