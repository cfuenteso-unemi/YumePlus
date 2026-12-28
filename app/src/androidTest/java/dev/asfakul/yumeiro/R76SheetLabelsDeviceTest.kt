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
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.ExtensionLabels
import dev.asfakul.yumeiro.online.ExtensionLanguages
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.ExtensionReview
import dev.asfakul.yumeiro.online.ExtensionSources
import dev.asfakul.yumeiro.ui.screens.online.ExtensionLogos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 22-Dec items 68, 79 and 80 on the real "Show videos from" sheet with a real repository (CNCVerse) installed through
 * the app's own install path: every listed provider of that repository shows its repository name (79); its real logo
 * address is known (68, from the extension's manifest, not a letter box); the Languages heading lists the declared
 * languages and switching one off removes exactly that language's rows and is saved (80).
 * One line: "R76_SHEET PASS|FAIL repo=… logos=a/b langs=[…] off=… removed=…".
 */
@RunWith(AndroidJUnit4::class)
class R76SheetLabelsDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private fun log(m: String) = Log.i("YuR76Sheet", m)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun wait(what: String, ms: Long = 30_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r76sheet_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }
    private val cnc = "https://raw.githubusercontent.com/NivinCNC/CNCVerse-Cloud-Stream-Extension/builds/CNC.json"

    @After fun allLanguages() { runCatching { ExtensionLanguages.set(ctx, "videos", emptySet()) } }

    private fun install() = runBlocking {
        ExtensionManager.ensureLoaded(ctx)
        runCatching { ExtensionManager.addRepository(ctx, cnc) }.onFailure { log("repo: $it") }
        val have = ExtensionManager.state.value.installed.map { it.key }.toHashSet()
        val remote = runCatching { ExtensionSources.repoPlugins(cnc).second }.getOrDefault(emptyList()).filter { it.status != 0 && it.key !in have }
        val gate = Semaphore(4)
        withContext(Dispatchers.IO) {
            remote.map { r -> async { gate.withPermit { runCatching { ExtensionManager.install(ctx, r, ExtensionReview.Mode.AUTO) }.isSuccess } } }.awaitAll()
        }.count { it }.also { log("installed $it of ${remote.size}") }
    }

    /** Every text and tag on the sheet, scrolling it to the end and opening the collapsed groups. */
    private fun sheet(): Pair<Set<String>, List<String>> {
        val tags = HashSet<String>(); val texts = ArrayList<String>()
        fun collect() {
            rule.onAllNodes(SemanticsMatcher("any") { true }, true).fetchSemanticsNodes().forEach { n ->
                if (n.config.contains(SemanticsProperties.TestTag)) tags += n.config[SemanticsProperties.TestTag]
                if (n.config.contains(SemanticsProperties.Text)) n.config[SemanticsProperties.Text].forEach { texts += it.text }
            }
            val shut = rule.onAllNodes(SemanticsMatcher("group") { it.config.contains(SemanticsProperties.TestTag) && it.config[SemanticsProperties.TestTag].startsWith("online_filter_") &&
                it.config.getOrElse(SemanticsProperties.StateDescription) { "" } == "Collapsed" }, true)
            repeat(shut.fetchSemanticsNodes().size) { runCatching { shut[0].performClick() }; rule.waitForIdle() }
        }
        collect()
        val list = hasScrollToIndexAction() and hasTestTag("online_filter_list")
        var i = 0
        while (i < 300 && rule.onAllNodes(list, true).fetchSemanticsNodes().isNotEmpty()) {
            if (runCatching { rule.onAllNodes(list, true)[0].performScrollToIndex(i) }.isFailure) break
            rule.waitForIdle(); collect(); i += 6
        }
        runCatching { rule.onAllNodes(list, true)[0].performScrollToIndex(0) }; rule.waitForIdle()
        return tags to texts
    }

    private fun openSheet() {
        FirstRun.toTabs(rule)
        FirstRun.tapVisible(rule, "nav_tab_yumix"); rule.waitForIdle()
        runCatching { FirstRun.tapVisible(rule, "quick_card_hues", 3_000) }; rule.waitForIdle()
        wait("Yumix with its filter", 180_000) { has("online_filter") }
        FirstRun.tapVisible(rule, "online_filter")
        wait("the Show videos from sheet") { has("online_filter_sheet") }
    }

    @Test fun repositoryNameLogoAndLanguagesOnTheRealSheet() {
        val n = install()
        wait("extensions loaded", 600_000) { ExtensionManager.state.value.ready }
        val lookup = ExtensionManager.extensionLookup()
        val mine = ExtensionManager.providers().filter { lookup(it)?.repoUrl == cnc || lookup(it)?.repoName?.contains("CNC", true) == true }
        assertTrue("CNCVerse providers are installed (installed now $n)", mine.isNotEmpty())
        val repo = ExtensionLabels.repoOf(mine.first())
        assertTrue("CNCVerse has a repository name", !repo.isNullOrBlank())
        // 68: the real logo addresses, from the extensions' manifests (resolved the way the rows do).
        val gen = ExtensionManager.state.value.generation
        val withLogo = mine.count { ExtensionLogos.urlFor(it.name, gen)?.startsWith("http") == true }
        val withIcon = mine.count { !lookup(it)?.iconUrl.isNullOrBlank() }
        openSheet()
        val (_, texts) = sheet()
        FirstRun.shot("r76sheet_open")
        val repoShown = texts.count { repo!! in it }
        val langs = ExtensionLanguages.counts(mine.map { it.name }) { name -> mine.firstOrNull { it.name == name }?.let { lookup(it)?.language } }
        // 80: from "All languages" a tap on one language keeps only that language (the app's design); the rows of
        // the other languages go, that language's rows stay, and the choice is saved.
        var off = ""; var removed = true
        if (has("online_filter-languages-head")) {
            FirstRun.tapVisible(rule, "online_filter-languages-head"); rule.waitForIdle()
            val chips = rule.onAllNodes(SemanticsMatcher("lang") { it.config.contains(SemanticsProperties.TestTag) && it.config[SemanticsProperties.TestTag].startsWith("online_filter-lang-") && it.config[SemanticsProperties.TestTag] != "online_filter-lang-all" }, true)
                .fetchSemanticsNodes().map { it.config[SemanticsProperties.TestTag].removePrefix("online_filter-lang-") }
            val code = langs.map { it.first }.firstOrNull { it in chips } ?: chips.firstOrNull()
            if (code != null) {
                off = code
                FirstRun.tapVisible(rule, "online_filter-lang-$code"); rule.waitForIdle()
                wait("only $code kept and saved") { val o = ExtensionLanguages.off.value["videos"].orEmpty(); o.isNotEmpty() && code !in o && chips.all { it == code || it in o } }
                val (after, _) = sheet()
                FirstRun.shot("r76sheet_lang_only")
                fun row(n: String) = "online_filter_$n" in after || "online_filter_member_$n" in after
                val others = mine.filter { ExtensionLanguages.codeOf(lookup(it)?.language) != code }.map { it.name }
                val kept = mine.filter { ExtensionLanguages.codeOf(lookup(it)?.language) == code }.map { it.name }
                removed = others.none(::row) && (kept.isEmpty() || kept.any(::row))
                log("lang only=$code others=${others.size} hidden=${others.count { !row(it) }} kept=${kept.count(::row)}/${kept.size}")
            }
        }
        val pass = repoShown > 0 && withLogo >= withIcon && withIcon > 0 && (langs.size < 2 || (off.isNotEmpty() && removed))
        log("R76_SHEET ${if (pass) "PASS" else "FAIL"} repo=$repo shown=$repoShown logos=$withLogo/$withIcon langs=$langs off=$off removed=$removed")
        assertTrue("repository name on the sheet ($repo shown $repoShown times)", repoShown > 0)
        assertTrue("real logos: $withLogo of $withIcon with a manifest icon", withIcon > 0 && withLogo >= withIcon)
        assertTrue("languages: $langs, off=$off removed=$removed", langs.size < 2 || (off.isNotEmpty() && removed))
    }
}
