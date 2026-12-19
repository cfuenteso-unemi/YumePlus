/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.manga.MangaChapter
import dev.asfakul.yumeiro.sources.manga.MangaDetails
import dev.asfakul.yumeiro.sources.manga.MangaImage
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.sources.manga.MangaListPage
import dev.asfakul.yumeiro.sources.manga.MangaPageLoad
import dev.asfakul.yumeiro.sources.manga.MangaPageRef
import dev.asfakul.yumeiro.sources.manga.MangaProvider
import dev.asfakul.yumeiro.ui.screens.manga.MangaReaderScreen
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.ByteArrayOutputStream
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/**
 * r53 item 28 (reader), the real reader with a test source (8 chapters, solid PNG pages; every image takes 150 ms):
 *  a: Preload next chapters = 5 — while chapter 1 is open, every page of chapters 2–6 is downloaded and chapter 7 is
 *     not; Next chapter then opens chapter 2 without asking the source for its page list again and without
 *     downloading its pages again.
 *  b: Load the whole chapter at once — a 14-page chapter has every page downloaded while page 1 is read (without it,
 *     only the next 4 are).
 *  c: Original quality — a 2400 px wide page is decoded 2400 px wide (normally 1200, under the 1600 px limit).
 * Log tag R53_I28R: RESULT_<x> PASS.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class R53Item28ReaderDeviceTest {
    @get:Rule val compose = createComposeRule()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("R53_I28R", s)
    private fun shown(tag: String) = runCatching { compose.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)

    private val run = System.currentTimeMillis().toString(36)
    private val imagesAsked = ConcurrentHashMap<String, Int>()
    private val listsAsked: MutableList<String> = Collections.synchronizedList(ArrayList())
    private var pagesPerChapter = 3
    private var imgWidth = 720

    private fun png(w: Int, h: Int): ByteArray {
        val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        bmp.eraseColor(0xFF3050E0.toInt())
        return ByteArrayOutputStream().also { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it); bmp.recycle() }.toByteArray()
    }

    private val provider = object : MangaProvider {
        override val id = "yu_r53_load_$run"
        override val name = "R53 loading test source"
        override val lang = "en"
        override val ecosystem = "test"
        override val nsfw = false
        override val supportsLatest = false
        override val baseUrl: String? = null
        override suspend fun popular(page: Int) = MangaListPage(emptyList(), false)
        override suspend fun latest(page: Int) = MangaListPage(emptyList(), false)
        override suspend fun search(query: String, page: Int) = MangaListPage(emptyList(), false)
        override suspend fun details(url: String) = MangaDetails(id, url, "R53", null)
        override suspend fun chapters(url: String) = (8 downTo 1).map { MangaChapter("$url/$it", "R53 Chapter $it", it.toFloat()) }
        override suspend fun pages(chapterUrl: String): List<MangaPageRef> {
            listsAsked += chapterUrl
            return (0 until pagesPerChapter).map { MangaPageRef(it, "$chapterUrl/p$it", "$chapterUrl/img$it") }
        }
        override suspend fun image(page: MangaPageRef): MangaImage {
            imagesAsked.merge(page.url.substringBeforeLast("/p"), 1, Int::plus)
            kotlinx.coroutines.delay(150)
            return MangaImage(png(imgWidth, 1_000), "image/png")
        }
    }
    private val base get() = "r53l-$run://t"

    private fun open(prefs: android.content.SharedPreferences.Editor.() -> Unit) {
        ctx.getSharedPreferences("manga_reader", 0).edit().clear().putBoolean("vertical", true).apply(prefs).commit()
        MangaLibrary.load(ctx)
        SourceHub.publishManga("yu_r53_load_bridge", listOf(provider))
        compose.setContent { FirstRun.AppBackground { Box(Modifier.fillMaxSize()) { MangaReaderScreen(provider.id, base, "R53 loading", "$base/1", "R53 Chapter 1", onBack = {}) } } }
        compose.waitUntil(60_000) { shown("reader_strip") && imagesAsked.isNotEmpty() }
    }

    @After fun tearDown() { ctx.getSharedPreferences("manga_reader", 0).edit().clear().commit() }

    private fun asked(ch: Int) = imagesAsked["$base/$ch"] ?: 0

    @Test fun a_preloadNextChapters() {
        open { putInt("preload_chapters", 5) }
        val ok = runCatching { compose.waitUntil(60_000) { (2..6).all { asked(it) == pagesPerChapter } }; true }.getOrDefault(false)
        log("R_A asked=${(1..8).map { asked(it) }} lists=$listsAsked")
        assertTrue("chapters 2–6 were not downloaded ahead: ${(1..8).map { asked(it) }}", ok)
        Thread.sleep(2_000)
        assertEquals("chapter 7 was downloaded (only 5 ahead)", 0, asked(7))
        val listsBefore = listsAsked.count { it == "$base/2" }
        // The menu hides by itself while reading: a tap in the middle brings it back.
        if (!shown("reader_next")) compose.onNodeWithTag("manga_reader", true).performTouchInput { click(androidx.compose.ui.geometry.Offset(width * 0.5f, height * 0.5f)) }
        compose.waitUntil(5_000) { shown("reader_next") }
        compose.onNodeWithTag("reader_next", true).performClick()
        compose.waitUntil(20_000) { runCatching { compose.onAllNodesWithContentDescription("Page ", substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false) }
        Thread.sleep(1_500)
        log("R_A after next: lists=$listsAsked asked2=${asked(2)}")
        assertEquals("chapter 2's page list was asked for again", listsBefore, listsAsked.count { it == "$base/2" })
        assertEquals("chapter 2's pages were downloaded again", pagesPerChapter, asked(2))
        log("RESULT_A PASS")
    }

    @Test fun b_loadTheWholeChapter() {
        pagesPerChapter = 14
        open { putBoolean("load_all", true) }
        val ok = runCatching { compose.waitUntil(30_000) { asked(1) == 14 }; true }.getOrDefault(false)
        log("R_B asked=${asked(1)}")
        assertTrue("not every page was downloaded with Load the whole chapter at once (${asked(1)}/14)", ok)
        log("RESULT_B PASS")
    }

    @Test fun c_originalQuality() {
        imgWidth = 2_400
        MangaPageLoad.resetPeak()
        open { putBoolean("original_quality", true) }
        compose.waitUntil(30_000) { MangaPageLoad.widestDecoded > 0 }
        Thread.sleep(1_000)
        log("R_C widest=${MangaPageLoad.widestDecoded}")
        assertEquals("Original quality narrowed the page", 2_400, MangaPageLoad.widestDecoded)
        log("RESULT_C PASS")
    }
}
