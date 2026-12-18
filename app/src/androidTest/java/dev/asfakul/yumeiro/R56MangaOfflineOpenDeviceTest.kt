/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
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
import java.util.concurrent.atomic.AtomicInteger

/**
 * r56 item 28 (#102, "downloaded manga: black page / loading"): a saved chapter with big pages (photo-like JPEG,
 * 1080x3200, real decode work) opened while the source HANGS (captive Wi-Fi, a dead DNS answer: every call waits
 * forever instead of failing like MangaOfflineDeviceTest's source). The first page must show from disk at once.
 * Markers R56MO_RESULT; log tag YuR56MangaOffline.
 */
@RunWith(AndroidJUnit4::class)
class R56MangaOfflineOpenDeviceTest {
    @get:Rule val compose = createComposeRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("YuR56MangaOffline", s)
    private val pid = "yu_test_r56_offline"
    private val manga = MangaItem(pid, "yur56://m", "YuR56Offline", null)
    private val chapter = MangaChapter("yur56://m/1", "YuR56Offline Chapter 1", 1f)
    private val netCalls = AtomicInteger()
    private val pageCount = 12

    private fun bigJpeg(seed: Int): ByteArray {
        val w = 1080; val h = 3200
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val r = Random(seed.toLong()); val row = IntArray(w)
        for (y in 0 until h) {
            for (x in 0 until w) row[x] = Color.rgb((x + y + r.nextInt(64)) and 0xFF, (y / 13 + r.nextInt(64)) and 0xFF, r.nextInt(256))
            b.setPixels(row, 0, w, 0, y, w, 1)
        }
        return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 85, it); b.recycle() }.toByteArray()
    }

    private fun provider(hang: Boolean) = object : MangaProvider {
        override val id = pid
        override val name = "YuR56 test source"
        override val lang = "en"
        override val ecosystem = "test"
        override val nsfw = false
        override val supportsLatest = false
        override val baseUrl: String? = null
        private suspend fun net() { netCalls.incrementAndGet(); if (hang) awaitCancellation() }
        override suspend fun popular(page: Int) = MangaListPage(emptyList(), false).also { net() }
        override suspend fun latest(page: Int) = MangaListPage(emptyList(), false).also { net() }
        override suspend fun search(query: String, page: Int) = MangaListPage(emptyList(), false).also { net() }
        override suspend fun details(url: String) = MangaDetails(pid, url, "YuR56Offline", null).also { net() }
        override suspend fun chapters(url: String) = listOf(chapter).also { net() }
        override suspend fun pages(chapterUrl: String): List<MangaPageRef> { net(); return (0 until pageCount).map { MangaPageRef(it, "$chapterUrl/p$it", "yur56://img/$it") } }
        override suspend fun image(page: MangaPageRef): MangaImage { net(); return MangaImage(bigJpeg(page.index), "image/jpeg") }
    }

    private fun shown() = runCatching { compose.onAllNodesWithContentDescription("Page 1", substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun failed() = runCatching { compose.onAllNodesWithText("failed", substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)

    @After fun tearDown() {
        runCatching { MangaOffline.delete(ctx, pid, chapter.url) }
        runCatching { SourceHub.remove("yu_test_r56_offline_bridge") }
    }

    @Test fun savedBigChapterOpensAtOnceWhileTheSourceHangs() {
        MangaOffline.delete(ctx, pid, chapter.url)
        val saved = runBlocking { MangaOffline.save(ctx, provider(hang = false), manga, chapter) }
        log("saved ${saved.pages} pages ${saved.bytes} bytes")
        assertEquals(pageCount, saved.pages)
        SourceHub.publishManga("yu_test_r56_offline_bridge", listOf(provider(hang = true)))
        netCalls.set(0)
        val t0 = SystemClock.elapsedRealtime()
        compose.setContent { Box(Modifier.fillMaxSize()) { MangaReaderScreen(pid, manga.url, manga.title, chapter.url, chapter.name, onBack = {}) } }
        runCatching { compose.waitUntil(30_000) { shown() || failed() } }
        val ms = SystemClock.elapsedRealtime() - t0
        FirstRun.shot("r56_manga_offline_open")
        val ok = shown() && !failed() && ms < 5_000
        log("R56MO_RESULT ${if (ok) "PASS" else "FAIL"} shown=${shown()} failed=${failed()} firstPageMs=$ms netCalls=${netCalls.get()}")
        assertTrue("item 28: saved page 1 took $ms ms (shown=${shown()} failed=${failed()})", ok)
    }
}
