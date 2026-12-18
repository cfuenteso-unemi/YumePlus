/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.graphics.Bitmap
import android.graphics.Color
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.manga.MangaChapter
import dev.asfakul.yumeiro.sources.manga.MangaDetails
import dev.asfakul.yumeiro.sources.manga.MangaImage
import dev.asfakul.yumeiro.sources.manga.MangaItem
import dev.asfakul.yumeiro.sources.manga.MangaListPage
import dev.asfakul.yumeiro.sources.manga.MangaOffline
import dev.asfakul.yumeiro.sources.manga.MangaPageRef
import dev.asfakul.yumeiro.sources.manga.MangaProvider
import dev.asfakul.yumeiro.sources.manga.MangaReaderControls
import dev.asfakul.yumeiro.sources.manga.MangaReaderPrefs
import dev.asfakul.yumeiro.ui.screens.manga.MangaReaderScreen
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.util.Random

/**
 * r57 item 28 (#102, "downloaded manga shows a black page and keeps loading"): a saved chapter of tall pages
 * (1080x3200, the size of a webtoon / manhwa page) read in the strip. The reader decodes the next pages ahead while
 * one is read; scrolling on to the next page must show its picture on the first frame it is on screen — not the
 * black box with the page number while it is decoded again. Markers R57MT_RESULT; log tag R57MT.
 */
@RunWith(AndroidJUnit4::class)
class R57MangaOfflineTurnDeviceTest {
    @get:Rule val compose = createComposeRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("R57MT", s)
    private val pid = "yu_test_r57_turn"
    private val manga = MangaItem(pid, "yur57t://m", "YuR57Turn", null)
    private val chapter = MangaChapter("yur57t://m/1", "YuR57Turn Chapter 1", 1f)
    private val pageCount = 12

    private fun tallJpeg(seed: Int): ByteArray {
        val w = 1080; val h = 3200
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val r = Random(seed.toLong()); val row = IntArray(w)
        for (y in 0 until h) {
            for (x in 0 until w) row[x] = Color.rgb((x + y + r.nextInt(64)) and 0xFF, (y / 13 + seed * 20) and 0xFF, r.nextInt(256))
            b.setPixels(row, 0, w, 0, y, w, 1)
        }
        return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 85, it); b.recycle() }.toByteArray()
    }

    private fun provider(hang: Boolean) = object : MangaProvider {
        override val id = pid
        override val name = "YuR57 test source"
        override val lang = "en"
        override val ecosystem = "test"
        override val nsfw = false
        override val supportsLatest = false
        override val baseUrl: String? = null
        private suspend fun net() { if (hang) awaitCancellation() }
        override suspend fun popular(page: Int) = MangaListPage(emptyList(), false).also { net() }
        override suspend fun latest(page: Int) = MangaListPage(emptyList(), false).also { net() }
        override suspend fun search(query: String, page: Int) = MangaListPage(emptyList(), false).also { net() }
        override suspend fun details(url: String) = MangaDetails(pid, url, "YuR57Turn", null).also { net() }
        override suspend fun chapters(url: String) = listOf(chapter).also { net() }
        override suspend fun pages(chapterUrl: String): List<MangaPageRef> { net(); return (0 until pageCount).map { MangaPageRef(it, "$chapterUrl/p$it", "yur57t://img/$it") } }
        override suspend fun image(page: MangaPageRef): MangaImage { net(); return MangaImage(tallJpeg(page.index), "image/jpeg") }
    }

    private fun picture(n: Int) = runCatching {
        compose.onAllNodesWithContentDescription("Page $n", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }.getOrDefault(false)
    private fun placeholder(n: Int) = runCatching {
        compose.onAllNodesWithText("$n", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }.getOrDefault(false)

    @After fun tearDown() {
        compose.mainClock.autoAdvance = true
        runCatching { MangaOffline.delete(ctx, pid, chapter.url) }
        runCatching { MangaReaderPrefs.clearMode(ctx, pid, manga.url) }
        runCatching { SourceHub.remove("yu_test_r57_turn_bridge") }
    }

    @Test fun nextSavedPageShowsOnItsFirstFrame() {
        MangaOffline.delete(ctx, pid, chapter.url)
        val saved = runBlocking { MangaOffline.save(ctx, provider(hang = false), manga, chapter) }
        assertEquals(pageCount, saved.pages)
        MangaReaderPrefs.setMode(ctx, MangaReaderControls.Mode.WEBTOON, pid, manga.url)
        SourceHub.publishManga("yu_test_r57_turn_bridge", listOf(provider(hang = true)))
        compose.setContent { Box(Modifier.fillMaxSize()) { MangaReaderScreen(pid, manga.url, manga.title, chapter.url, chapter.name, onBack = {}) } }
        compose.waitUntil(30_000) { picture(1) }
        val rt = Runtime.getRuntime()
        log("open maxHeapMb=${rt.maxMemory() / 1048576}")
        val misses = ArrayList<Int>()
        for (k in 1 until 8) {
            // The person reads page k for a while: the reader has time to get the next pages ready.
            // r58 (diag run 50123914194: no page was ever read ahead): the test clock only moves on frames, and a still
            // page asks for none, so the reader's 250 ms pause before reading ahead never ended. Time is moved
            // along with the wall clock here, as it does on a phone.
            compose.mainClock.autoAdvance = false
            repeat(30) { compose.mainClock.advanceTimeBy(100); Thread.sleep(100) }
            compose.waitForIdle()
            compose.onNodeWithTag("reader_strip").performScrollToIndex(k)
            var first = "none"
            for (f in 0 until 6) {
                compose.mainClock.advanceTimeByFrame()
                if (picture(k + 1)) { first = "picture@$f"; break }
                if (placeholder(k + 1)) { first = "placeholder@$f"; break }
            }
            var waitMs = 0L
            if (!first.startsWith("picture")) {
                misses += k + 1
                compose.mainClock.autoAdvance = true
                val t0 = android.os.SystemClock.elapsedRealtime()
                runCatching { compose.waitUntil(10_000) { picture(k + 1) } }
                waitMs = android.os.SystemClock.elapsedRealtime() - t0
            }
            log("R57MT page=${k + 1} first=$first blackMs=$waitMs")
        }
        compose.mainClock.autoAdvance = true
        val ok = misses.isEmpty()
        log("R57MT_RESULT ${if (ok) "PASS" else "FAIL"} blackPages=$misses of 7")
        assertTrue("item 28: saved pages shown black first: $misses", ok)
    }
}
