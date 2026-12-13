/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.library.LibraryCategories
import dev.asfakul.yumeiro.library.LibraryCategories.Domain
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.manga.MangaChapter
import dev.asfakul.yumeiro.sources.manga.MangaDetails
import dev.asfakul.yumeiro.sources.manga.MangaImage
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.sources.manga.MangaListPage
import dev.asfakul.yumeiro.sources.manga.MangaPageRef
import dev.asfakul.yumeiro.sources.manga.MangaProvider
import dev.asfakul.yumeiro.ui.screens.manga.MangaDetailScreen
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Q4 (r52, owner: "choose a category at save time for manga/novel/stream"). Real title page, real save button, real
 * library + category store on the device: saving a manga must ask for its categories at once, and the pick must land
 * on the title's Reading shelf. Written against the old code too (only shared, pre-existing APIs), so it fails there.
 */
@RunWith(AndroidJUnit4::class)
class Q4SaveCategoryDeviceTest {
    @get:Rule val compose = createComposeRule()

    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val pid = "yu_test_q4"
    private val url = "/title/q4"
    private val key = "m:$pid|$url"
    private fun log(s: String) = Log.i("YuQ4", s)
    private fun has(t: String) = compose.onAllNodesWithTag(t, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private val fake = object : MangaProvider {
        override val id = pid
        override val name = "YuQ4 source"
        override val lang = "en"
        override val ecosystem = "test"
        override val nsfw = false
        override val supportsLatest = false
        override val baseUrl: String? = null
        override suspend fun popular(page: Int) = MangaListPage(emptyList(), false)
        override suspend fun latest(page: Int) = MangaListPage(emptyList(), false)
        override suspend fun search(query: String, page: Int) = MangaListPage(emptyList(), false)
        override suspend fun details(url: String) = MangaDetails(id, url, "YuQ4 Loaded", null, author = "YuQ4 Author")
        override suspend fun chapters(url: String) = listOf(MangaChapter("$url/1", "YuQ4 Chapter 1", 1f))
        override suspend fun pages(chapterUrl: String) = emptyList<MangaPageRef>()
        override suspend fun image(page: MangaPageRef) = MangaImage(ByteArray(0), null)
    }

    @After fun tearDown() {
        runCatching { SourceHub.remove("yu_test_q4_bridge") }
        runCatching { MangaLibrary.remove(ctx, "$pid|$url") }
        runCatching { LibraryCategories.Store.update(ctx, Domain.READING) { d -> d.copy(categories = d.categories.filterNot { it.name == "YuQ4 Shelf" }) } }
    }

    @Test fun savingAMangaAsksForItsCategories() {
        runCatching { MangaLibrary.remove(ctx, "$pid|$url") }
        LibraryCategories.Store.ensureLoaded(ctx, Domain.READING)
        var shelf: LibraryCategories.Category? = null
        LibraryCategories.Store.update(ctx, Domain.READING) { d -> d.create("YuQ4 Shelf") { it.name.orEmpty() }.also { shelf = it.second }.first }
        val id = shelf?.id
        log("Q4 shelf=$id")
        SourceHub.publishManga("yu_test_q4_bridge", listOf(fake))
        compose.setContent { Box(Modifier.fillMaxSize()) { MangaDetailScreen(providerId = pid, url = url, title = "YuQ4 Title", onBack = {}, onRead = { _, _ -> }) } }
        compose.waitUntil(20_000) { compose.onAllNodesWithText("YuQ4 Loaded", substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(20_000) { has("manga_save") }
        compose.onNodeWithTag("manga_save", useUnmergedTree = true).performClick()
        compose.waitForIdle()
        val saved = MangaLibrary.entries.value.any { it.key == "$pid|$url" && it.saved }
        val asked = runCatching { compose.waitUntil(8_000) { has("lib_cat_pick_sheet") }; true }.getOrDefault(false)
        log("Q4 a_ saved=$saved asked=$asked")
        assertTrue("a_ the manga is saved", saved)
        assertTrue("a_ saving asks for the title's categories", asked)
        compose.onNodeWithTag("lib_cat_pick_$id", useUnmergedTree = true).performClick()
        compose.onNodeWithTag("lib_cat_pick_save", useUnmergedTree = true).performClick()
        compose.waitForIdle()
        val members = LibraryCategories.Store.state(Domain.READING).value.of(key)
        log("Q4 b_ members=$members closed=${!has("lib_cat_pick_sheet")}")
        assertTrue("b_ the picked category holds the title", id != null && id in members)
        assertTrue("b_ the sheet closes", !has("lib_cat_pick_sheet"))
        // Removing is a plain toggle again: no sheet.
        compose.onNodeWithTag("manga_save", useUnmergedTree = true).performClick()
        compose.waitForIdle(); Thread.sleep(800); compose.waitForIdle()
        log("Q4 c_ unsaved=${MangaLibrary.entries.value.none { it.key == "$pid|$url" && it.saved }} sheet=${has("lib_cat_pick_sheet")}")
        assertTrue("c_ un-saving does not ask", !has("lib_cat_pick_sheet"))
        log("Q4_RESULT PASS")
    }
}
