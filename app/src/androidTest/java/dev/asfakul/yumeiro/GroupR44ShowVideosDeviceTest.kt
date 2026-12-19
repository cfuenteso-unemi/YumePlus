/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.util.Log
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.ExtensionReview
import dev.asfakul.yumeiro.online.ExtensionSources
import dev.asfakul.yumeiro.online.OnlineSettings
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
 * r44 N2/N8 (owner): "Show videos from" listed only about 30 extensions while 100+ CloudStream extensions were
 * installed. Installs two real public CloudStream repositories (Phisher 94, CNCVerse 47), then counts the extension
 * rows that the real Yumix sheet can show. Log tag YuR44Show, result line GR44_SHOW.
 */
@RunWith(AndroidJUnit4::class)
class GroupR44ShowVideosDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private fun log(m: String) = Log.i("YuR44Show", m)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun wait(what: String, ms: Long = 30_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("gr44show_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }

    private val repos = listOf(
        "https://raw.githubusercontent.com/phisher98/cloudstream-extensions-phisher/builds/repo.json",
        "https://raw.githubusercontent.com/NivinCNC/CNCVerse-Cloud-Stream-Extension/builds/CNC.json",
    )

    private fun installRepos(): Int = runBlocking {
        ExtensionManager.ensureLoaded(ctx)
        val have = ExtensionManager.state.value.installed.map { it.key }.toHashSet()
        val remote = repos.flatMap { url ->
            runCatching { ExtensionManager.addRepository(ctx, url) }.onFailure { log("repo $url: $it") }
            runCatching { ExtensionSources.repoPlugins(url).second }.getOrDefault(emptyList())
        }.filter { it.status != 0 && it.key !in have }.distinctBy { it.key }
        log("remote extensions to install: ${remote.size}")
        val gate = Semaphore(4)
        val ok = withContext(Dispatchers.IO) {
            remote.map { r -> async { gate.withPermit { runCatching { ExtensionManager.install(ctx, r, ExtensionReview.Mode.AUTO) }.isSuccess } } }.awaitAll()
        }.count { it }
        log("installed $ok of ${remote.size}")
        added += remote.map { it.key }
        ok
    }

    private val added = HashSet<String>()

    /** The 90+ extensions and both repositories go again, so the classes after this one start as a normal phone. */
    @org.junit.After fun removeWhatThisInstalled() {
        runBlocking {
            added.forEach { k -> runCatching { ExtensionManager.uninstall(ctx, k) } }
            repos.forEach { u -> runCatching { ExtensionManager.removeRepository(ctx, u) } }
        }
        log("cleanup: removed ${added.size} extensions")
    }

    /** Rows of the sheet: every "online_filter_<name>" row tag that names a feed provider. */
    private fun rowsSeen(names: Set<String>?): Set<String> {
        val seen = HashSet<String>()
        fun collect() {
            rule.onAllNodes(SemanticsMatcher("tag") { it.config.contains(SemanticsProperties.TestTag) }, true).fetchSemanticsNodes().forEach { n ->
                val t = n.config[SemanticsProperties.TestTag]
                if (t.startsWith("online_filter_")) t.removePrefix("online_filter_").let { if (names == null || it in names) seen += it }
            }
        }
        // r37 item 26: a name installed from several repositories is one heading that opens to its copies;
        // open every such heading as it scrolls into view, then count its rows.
        fun openGroups() {
            val shut = rule.onAllNodes(SemanticsMatcher("group") { it.config.contains(SemanticsProperties.TestTag) && it.config[SemanticsProperties.TestTag].startsWith("online_filter_group_") &&
                it.config.getOrElse(SemanticsProperties.StateDescription) { "" } == "Collapsed" }, true)
            repeat(shut.fetchSemanticsNodes().size) { runCatching { shut[0].performClick() }; rule.waitForIdle() }
            collect()
        }
        collect(); openGroups()
        // The sheet's own list (the tallest scrollable was the Yumix feed behind the sheet, so the old count never
        // scrolled the sheet at all).
        val sheet = hasScrollToIndexAction() and hasTestTag("online_filter_list")
        if (rule.onAllNodes(sheet, true).fetchSemanticsNodes().isEmpty()) return seen
        var i = 0
        while (i < (names?.size ?: 400) + 60) {
            runCatching { rule.onAllNodes(sheet, true)[0].performScrollToIndex(i) }.onFailure { return seen.also { collect() } }
            rule.waitForIdle(); collect(); openGroups(); i += 6
        }
        return seen
    }

    @Test fun a_everyInstalledExtensionIsInShowVideosFrom() {
        installRepos()
        wait("extensions loaded", 600_000) { ExtensionManager.state.value.ready }
        val installed = ExtensionManager.state.value.installed.count { it.enabled }
        val feed = ExtensionManager.feedProviders(OnlineSettings.adult.value, OnlineSettings.adultPrivate.value).map { it.name }
        log("installed(enabled)=$installed providers=${ExtensionManager.providers().size} feed=${feed.size}")
        FirstRun.toTabs(rule)
        FirstRun.tapVisible(rule, "nav_tab_yumix"); rule.waitForIdle()
        FirstRun.tapVisible(rule, "quick_card_hues"); rule.waitForIdle()
        wait("Yumix with its filter", 180_000) { has("online_filter") }
        FirstRun.tapVisible(rule, "online_filter")
        wait("the Show videos from sheet") { has("online_filter_sheet") }
        FirstRun.shot("gr44show_sheet_top")
        // r44 N8: provider headers first (CloudStream, Yumeiro, ...); open every one so all rows can be counted.
        rule.onAllNodes(SemanticsMatcher("tag") { it.config.contains(SemanticsProperties.TestTag) && it.config[SemanticsProperties.TestTag].startsWith("online_filter_provider_") }, true)
            .fetchSemanticsNodes().size.let { log("provider headers: $it") }
        openAllProviders()
        val seen = rowsSeen(feed.toSet())
        FirstRun.shot("gr44show_sheet_end")
        val line = "installed=$installed feed=${feed.size} rows=${seen.size} missing=${(feed - seen).take(10)}"
        log(line)
        val pass = feed.size >= 100 && seen.size >= feed.size
        log("GR44_SHOW ${if (pass) "PASS" else "FAIL"} $line")
        assertTrue("every feed extension is a row in Show videos from: $line", pass)
    }

    /**
     * r62 item 7 (owner: "every profile shows all its installed extensions exactly like the default profile"; this
     * replaces r44 N3's "start empty"): a new profile is a complete clone of the main profile's extensions, so its feed
     * has every CloudStream extension the main profile has; back on the main profile everything is still there.
     */
    @Test fun b_newProfileStartsWithTheMainProfilesExtensions() {
        installRepos()
        val adult = OnlineSettings.adult.value; val priv = OnlineSettings.adultPrivate.value
        runBlocking { ExtensionManager.ensureLoaded(ctx) }
        val mainNames = ExtensionManager.feedProviders(adult, priv).map { it.name }.toSet()
        val prof = dev.asfakul.yumeiro.profiles.Profiles.add(ctx, "R44 Second", dev.asfakul.yumeiro.profiles.Profiles.all(ctx).first().tone)
        try {
            dev.asfakul.yumeiro.profiles.Profiles.select(ctx, prof.id)
            runBlocking { ExtensionManager.unloadAllForSpeedTest(); ExtensionManager.ensureLoaded(ctx) }
            val second = ExtensionManager.feedProviders(adult, priv).map { it.name }.toSet()
            val missing = mainNames - second
            log("main=${mainNames.size} second=${second.size} missing=${missing.take(10)}")
            val ok = mainNames.size >= 100 && missing.isEmpty()
            log("GR44_PROFILE ${if (ok) "PASS" else "FAIL"} main=${mainNames.size} second=${second.size} missing=${missing.size}")
            assertTrue("a new profile has every one of the main profile's extensions: missing $missing", ok)
        } finally {
            dev.asfakul.yumeiro.profiles.Profiles.select(ctx, dev.asfakul.yumeiro.profiles.Profiles.DEFAULT)
            runBlocking { ExtensionManager.unloadAllForSpeedTest(); ExtensionManager.ensureLoaded(ctx) }
            runCatching { dev.asfakul.yumeiro.profiles.Profiles.remove(ctx, prof.id) }
        }
        val mainCount = mainNames.size
        val back = ExtensionManager.feedProviders(adult, priv).size
        log("GR44_PROFILE_BACK main again=$back (was $mainCount)")
        assertTrue("the main profile keeps its extensions: $back vs $mainCount", back >= mainCount)
    }

    /**
     * r44 N2: the sheet opened while extensions are still loading (as on a phone right after start) names every
     * installed extension: the loaded ones by their providers, the rest by their own name ("Loading…").
     */
    @Test fun c_sheetOpenedWhileLoadingNamesEveryExtension() {
        installRepos()
        wait("extensions loaded", 600_000) { ExtensionManager.state.value.ready }
        val enabled = ExtensionManager.state.value.installed.filter { it.enabled }
        FirstRun.toTabs(rule)
        FirstRun.tapVisible(rule, "nav_tab_yumix"); rule.waitForIdle()
        FirstRun.tapVisible(rule, "quick_card_hues"); rule.waitForIdle()
        wait("Yumix with its filter", 180_000) { has("online_filter") }
        // Loading 90+ extensions takes ~2 s on the emulator, so it restarts right before the sheet opens (as on a
        // phone just after start).
        runBlocking { ExtensionManager.unloadAllForSpeedTest() }
        val loading = kotlinx.coroutines.CoroutineScope(Dispatchers.IO).async { ExtensionManager.ensureLoaded(ctx) }
        val loadedAtOpen = ExtensionManager.state.value.runtime.count { it.value.loaded }
        FirstRun.tapVisible(rule, "online_filter")
        wait("the Show videos from sheet") { has("online_filter_sheet") }
        openAllProviders()
        // Every row is kept: extensions that finish loading during the count show up under their provider
        // names, which weren't known yet when the sheet opened.
        val seen = rowsSeen(null)
        FirstRun.shot("gr44show_loading_sheet")
        runBlocking { loading.await() }
        val runtime = ExtensionManager.state.value.runtime
        val missing = enabled.filter { e -> e.name !in seen && runtime[e.key]?.providers.orEmpty().none { it in seen } }
            .filterNot { e -> e.tvTypes.isNotEmpty() && e.tvTypes.all { dev.asfakul.yumeiro.online.AdultContent.isAdultType(it) } }
            // A helper that loads with no video source (WatchParty: "Loaded WatchParty: []") has nothing to show.
            .filterNot { e -> runtime[e.key]?.let { it.loaded && it.providers.isEmpty() } == true }
        val line = "enabled=${enabled.size} loadedAtOpen=$loadedAtOpen rows=${seen.size} missing=${missing.size} ${missing.take(10).map { it.name }}"
        val pass = enabled.size >= 100 && loadedAtOpen < enabled.size && missing.isEmpty()
        log("GR44_SHOW_LOADING ${if (pass) "PASS" else "FAIL"} $line")
        assertTrue("every installed extension is named while loading: $line", pass)
    }

    private fun openAllProviders() {
        val tags = rule.onAllNodes(SemanticsMatcher("tag") { it.config.contains(SemanticsProperties.TestTag) && it.config[SemanticsProperties.TestTag].startsWith("online_filter_provider_") }, true)
            .fetchSemanticsNodes().map { it.config[SemanticsProperties.TestTag] }
        // Bottom-up: opening a big provider first pushed the later headings out of the lazy list, so they stayed shut.
        tags.asReversed().forEach { t ->
            val n = rule.onAllNodesWithTag(t, true)
            if (n.fetchSemanticsNodes().isNotEmpty() && n[0].fetchSemanticsNode().config.getOrElse(SemanticsProperties.StateDescription) { "" } == "Collapsed") { n[0].performClick(); rule.waitForIdle() }
        }
    }
}
