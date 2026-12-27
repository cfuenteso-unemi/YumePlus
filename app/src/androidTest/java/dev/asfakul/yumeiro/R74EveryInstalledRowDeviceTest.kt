/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.util.Log
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.ExtensionReview
import dev.asfakul.yumeiro.online.ExtensionSources
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry
import dev.asfakul.yumeiro.sources.UniversalAdd
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 22-Dec items 78 and 81 (owner, 25 Dec: "8 extensions installed from CNCVerse, hex-cdn, movielinkbd, Zenda-Cross Vega
 * show in Settings > Extension but not in Show videos from, not even by search"; "secondary profiles must see every
 * extension installed on them, not 5"). Real repositories, real installs through the app's own install path, in the
 * main profile and in two new profiles. For every enabled installed extension of the open profile, CloudStream or Vega,
 * the real sheet must have a row: its own name, or one of the providers it added. Searching "CNC Verse" must find the
 * providers that extension adds. One line per profile: "R74_ROWS <profile> PASS|FAIL installed=n missing=[...]".
 */
@RunWith(AndroidJUnit4::class)
class R74EveryInstalledRowDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private fun log(m: String) = Log.i("YuR74Rows", m)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun wait(what: String, ms: Long = 30_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r74rows_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }

    private val cnc = "https://raw.githubusercontent.com/NivinCNC/CNCVerse-Cloud-Stream-Extension/builds/CNC.json"
    private val vega = "https://raw.githubusercontent.com/Zenda-Cross/vega-providers/main/manifest.json"

    /** Installs CNCVerse (CloudStream) and 4 Vega providers in the open profile, as a person does from Settings. */
    private fun installHere(): Pair<Int, Int> = runBlocking {
        ExtensionManager.ensureLoaded(ctx)
        runCatching { ExtensionManager.addRepository(ctx, cnc) }.onFailure { log("repo cnc: $it") }
        val have = ExtensionManager.state.value.installed.map { it.key }.toHashSet()
        val remote = runCatching { ExtensionSources.repoPlugins(cnc).second }.getOrDefault(emptyList()).filter { it.status != 0 && it.key !in have }
        val gate = Semaphore(4)
        val cs = withContext(Dispatchers.IO) {
            remote.map { r -> async { gate.withPermit { runCatching { ExtensionManager.install(ctx, r, ExtensionReview.Mode.AUTO) }.onFailure { log("install ${r.name}: ${it.message?.take(100)}") }.isSuccess } } }.awaitAll()
        }.count { it }
        runCatching { UniversalAdd.add(ctx, vega) }.onFailure { log("repo vega: $it") }
        val offered = EcosystemRegistry.available(ctx).filter { it.first.url == vega }.take(4)
        val v = offered.count { (rp, e) -> EcosystemRegistry.install(ctx, rp, e).onFailure { log("vega ${e.id}: ${it.message}") }.isSuccess }
        log("installed cloudstream=$cs of ${remote.size} vega=$v of ${offered.size}")
        cs to v
    }

    private fun openAllProviders() {
        val tags = rule.onAllNodes(SemanticsMatcher("tag") { it.config.contains(SemanticsProperties.TestTag) && it.config[SemanticsProperties.TestTag].startsWith("online_filter_provider_") }, true)
            .fetchSemanticsNodes().map { it.config[SemanticsProperties.TestTag] }
        tags.asReversed().forEach { t ->
            val n = rule.onAllNodesWithTag(t, true)
            if (n.fetchSemanticsNodes().isNotEmpty() && n[0].fetchSemanticsNode().config.getOrElse(SemanticsProperties.StateDescription) { "" } == "Collapsed") { n[0].performClick(); rule.waitForIdle() }
        }
    }

    private fun rows(): Set<String> {
        val seen = HashSet<String>()
        fun collect() {
            rule.onAllNodes(SemanticsMatcher("tag") { it.config.contains(SemanticsProperties.TestTag) }, true).fetchSemanticsNodes().forEach { n ->
                val t = n.config[SemanticsProperties.TestTag]
                if (t.startsWith("online_filter_") && !t.startsWith("online_filter_provider_") && !t.startsWith("online_filter_group_")) seen += t.removePrefix("online_filter_").removePrefix("member_")
            }
            val shut = rule.onAllNodes(SemanticsMatcher("group") { it.config.contains(SemanticsProperties.TestTag) && it.config[SemanticsProperties.TestTag].startsWith("online_filter_group_") &&
                it.config.getOrElse(SemanticsProperties.StateDescription) { "" } == "Collapsed" }, true)
            repeat(shut.fetchSemanticsNodes().size) { runCatching { shut[0].performClick() }; rule.waitForIdle() }
        }
        collect()
        val sheet = hasScrollToIndexAction() and hasTestTag("online_filter_list")
        if (rule.onAllNodes(sheet, true).fetchSemanticsNodes().isEmpty()) return seen
        var i = 0
        while (i < 400) {
            runCatching { rule.onAllNodes(sheet, true)[0].performScrollToIndex(i) }.onFailure { collect(); return seen }
            rule.waitForIdle(); collect(); i += 6
        }
        return seen
    }

    /** Opens the real sheet; checks every enabled installed extension of the open profile has a row, and the search. */
    private fun check(label: String): Boolean {
        wait("extensions loaded ($label)", 600_000) { ExtensionManager.state.value.ready }
        rule.waitForIdle()
        FirstRun.toTabs(rule)
        FirstRun.tapVisible(rule, "nav_tab_yumix"); rule.waitForIdle()
        runCatching { FirstRun.tapVisible(rule, "quick_card_hues", 3_000) }; rule.waitForIdle()
        wait("Yumix with its filter ($label)", 180_000) { has("online_filter") }
        FirstRun.tapVisible(rule, "online_filter")
        wait("the Show videos from sheet ($label)") { has("online_filter_sheet") }
        openAllProviders()
        val seen = rows()
        FirstRun.shot("r74rows_sheet_$label")
        val lookup = ExtensionManager.extensionLookup()
        val byExt = ExtensionManager.providers().groupBy({ lookup(it)?.key }, { it.name })
        val adultHidden = !dev.asfakul.yumeiro.online.OnlineSettings.adult.value || dev.asfakul.yumeiro.online.OnlineSettings.adultPrivate.value
        val cs = ExtensionManager.state.value.installed.filter { it.enabled }
            .filterNot { e -> adultHidden && e.tvTypes.isNotEmpty() && e.tvTypes.all { dev.asfakul.yumeiro.online.AdultContent.isAdultType(it) } }
        val missingCs = cs.filter { e -> e.name !in seen && byExt[e.key].orEmpty().none { it in seen } }.map { it.name }
        val eco = EcosystemRegistry.state.value.installed.filter { it.ecosystem == SourceHub.Ecosystem.VEGA }
        val missingEco = eco.filter { p -> p.name !in seen && SourceHub.providers().none { it.sourcePlugin == "yumeiro-bridge:vega:" + p.key && it.name in seen } }.map { it.name }
        // Search by the extension's own name.
        var searchOk = true
        val cncExt = cs.firstOrNull { it.name.equals("CNC Verse", true) }
        if (cncExt != null && byExt[cncExt.key].orEmpty().isNotEmpty()) {
            runCatching { FirstRun.tapVisible(rule, "online_filter-search-open", 5_000) }
            rule.waitForIdle()
            runCatching { rule.onAllNodes(hasTestTag("online_filter_search") and hasSetTextAction(), true)[0].performTextInput("CNC Verse") }
            rule.waitForIdle(); Thread.sleep(800); rule.waitForIdle()
            val hits = rows()
            searchOk = byExt[cncExt.key].orEmpty().any { it in hits }
            log("search 'CNC Verse' -> ${hits.take(12)} ok=$searchOk")
        }
        runCatching { androidx.test.espresso.Espresso.pressBack() }; rule.waitForIdle()
        runCatching { androidx.test.espresso.Espresso.pressBack() }; rule.waitForIdle()
        val pass = cs.size >= 10 && missingCs.isEmpty() && missingEco.isEmpty() && searchOk
        log("R74_ROWS $label ${if (pass) "PASS" else "FAIL"} installed=${cs.size}+${eco.size} rows=${seen.size} missing=${missingCs + missingEco} search=$searchOk")
        return pass
    }

    @Test fun everyInstalledExtensionHasARowInEveryProfile() {
        val made = ArrayList<String>()
        val results = LinkedHashMap<String, Boolean>()
        try {
            installHere()
            results["main"] = check("main")
            for (n in listOf("R74 P2", "R74 P3")) {
                val p = Profiles.add(ctx, n, Profiles.all(ctx).first().tone); made += p.id
                Profiles.select(ctx, p.id)
                dev.asfakul.yumeiro.sources.hub.YumeiroHub.setEnabled(ctx, true)
                runBlocking { ExtensionManager.unloadAllForSpeedTest() }
                ExtensionManager.resetForTests(); dev.asfakul.yumeiro.profiles.ProfileScope.resetMemoryForTests()
                EcosystemRegistry.resetForTests(); EcosystemRegistry.start(ctx)
                rule.runOnUiThread { dev.asfakul.yumeiro.ui.screens.profiles.ProfileSession.chosen.value = true }
                rule.activityRule.scenario.recreate(); rule.waitForIdle(); Thread.sleep(1_500); rule.waitForIdle()
                if (runCatching { has("profile_gate") }.getOrDefault(false)) rule.onAllNodesWithTag("profile_pick_${p.id}", true)[0].performClick()
                rule.waitForIdle()
                installHere()
                results[n] = check(n.replace(" ", ""))
            }
        } finally {
            Profiles.select(ctx, Profiles.DEFAULT)
            made.forEach { runCatching { Profiles.remove(ctx, it) } }
        }
        log("R74_ROWS_RESULT ${if (results.values.all { it }) "PASS" else "FAIL"} $results")
        assertTrue("every installed extension has a row in Show videos from in every profile: $results", results.values.all { it })
    }
}
