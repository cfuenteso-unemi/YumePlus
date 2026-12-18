/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.sources.manga.MangaItem
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.sources.novel.NovelItem
import dev.asfakul.yumeiro.sources.novel.NovelLibrary
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * r53 item 22: search on the Library (Video tab) and on Reading's Manga and Novels shelves. Two titles are saved in
 * each through the app's own stores; typing "re zero" must leave only "R53 Re:Zero …" and drop "R53 Signal …".
 * Log tag YuR53I22; R53_I22_<x> lines; shots r53_i22_*.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class R53Item22DeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()

    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val hit = "R53 Re:Zero Search"
    private val miss = "R53 Signal Search"
    private val shows = listOf(OnlineItem(hit, "r53s://show/1", "R53SearchApi", null), OnlineItem(miss, "r53s://show/2", "R53SearchApi", null))
    private val mangas = listOf(MangaItem("r53s", "r53s://manga/1", hit, null), MangaItem("r53s", "r53s://manga/2", miss, null))
    private val novels = listOf(NovelItem("r53s", hit, "r53s/novel/1", null), NovelItem("r53s", miss, "r53s/novel/2", null))

    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun hasText(t: String) = rule.onAllNodesWithText(t, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun settle(ms: Long = 700) { runCatching { rule.waitForIdle() }; SystemClock.sleep(ms); runCatching { rule.waitForIdle() } }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r53_i22_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }

    @Before fun seed() {
        shows.forEach { OnlineBookmarks.save(ctx, it) }
        MangaLibrary.load(ctx)
        mangas.forEach { if (MangaLibrary.get(it.providerId, it.url)?.saved != true) MangaLibrary.toggleSaved(ctx, it) }
        NovelLibrary.ensureLoaded(ctx)
        novels.forEach { NovelLibrary.setSaved(ctx, it, true) }
    }

    @After fun clean() {
        shows.forEach { runCatching { OnlineBookmarks.remove(ctx, it.api, it.url) } }
        mangas.forEach { runCatching { MangaLibrary.remove(ctx, "${it.providerId}|${it.url}") } }
        novels.forEach { runCatching { NovelLibrary.forget(ctx, it.pluginId, it.path) } }
    }

    private fun search(list: String, field: String, label: String) {
        runCatching { rule.onNodeWithTag(list, true).performScrollToNode(hasTestTag(field)) }
        wait("$label search field") { has(field) }
        wait("$label both titles before searching") { hasText(hit) && hasText(miss) }
        rule.onNodeWithTag(field, true).performTextReplacement("re zero")
        settle()
        wait("$label keeps only the match") { hasText(hit) && !hasText(miss) }
        FirstRun.shot("r53_i22_$label")
        rule.onNodeWithTag(field, true).performTextReplacement("zzz nothing")
        wait("$label says nothing matches") { has("${list}_none") }
        rule.onNodeWithTag(field, true).performTextReplacement("")
        wait("$label clearing shows both again") { hasText(hit) && hasText(miss) }
        Log.i("YuR53I22", "R53_I22_${label.uppercase()} PASS")
    }

    @Test fun a_libraryVideoSearch() {
        FirstRun.toTabs(rule); FirstRun.dismissPrompts(rule)
        wait("bar") { FirstRun.hasNav(rule, "nav_tab_library") }
        FirstRun.clickTag(rule, "nav_tab_library"); settle()
        wait("Library page") { has("library_video") }
        search("library_video", "library_video_search", "video")
    }

    @Test fun b_mangaAndNovelSearch() {
        FirstRun.toTabs(rule); FirstRun.dismissPrompts(rule)
        wait("bar") { FirstRun.hasNav(rule, "nav_tab_reading") }
        FirstRun.clickTag(rule, "nav_tab_reading"); settle()
        wait("Manga tab") { has("reading_library") }
        search("reading_library", "reading_library_search", "manga")
        FirstRun.tapVisible(rule, "reading_tab_novels"); settle()
        wait("Novels tab") { has("reading_novels") }
        search("reading_novels", "reading_novels_search", "novels")
    }
}
