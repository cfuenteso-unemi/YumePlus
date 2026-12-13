/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkManager
import dev.asfakul.yumeiro.notify.BackgroundWork
import dev.asfakul.yumeiro.notify.Inbox
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.manga.MangaChapter
import dev.asfakul.yumeiro.sources.manga.MangaDetails
import dev.asfakul.yumeiro.sources.manga.MangaImage
import dev.asfakul.yumeiro.sources.manga.MangaItem
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.sources.manga.MangaListPage
import dev.asfakul.yumeiro.sources.manga.MangaPageRef
import dev.asfakul.yumeiro.sources.manga.MangaProvider
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Q5 (r52, owner: "periodic library updates like Mihon, with a notification for new chapters"). A saved manga
 * from a local source (no network) has 3 chapters, then 5. The real background catch-up (the one that runs when
 * the app comes to the foreground) runs twice; after the second run the inbox must hold a "new chapters" notice
 * for it. Before the fix only streams were checked, so nothing appears. Log tag YuQ5.
 */
@RunWith(AndroidJUnit4::class)
class Q5ChapterUpdatesDeviceTest {
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("YuQ5", s)
    @Volatile private var chapters = 3

    private val source = object : MangaProvider {
        override val id = "yu-q5-src"
        override val name = "YuQ5 Source"
        override val lang = "en"
        override val ecosystem = "test"
        override val nsfw = false
        override val supportsLatest = false
        override val baseUrl: String? = null
        override suspend fun popular(page: Int) = MangaListPage(emptyList(), false)
        override suspend fun latest(page: Int) = MangaListPage(emptyList(), false)
        override suspend fun search(query: String, page: Int) = MangaListPage(emptyList(), false)
        override suspend fun details(url: String) = MangaDetails(id, url, TITLE, null)
        override suspend fun chapters(url: String) = (1..chapters).map { MangaChapter("$url/c$it", "Chapter $it", it.toFloat()) }
        override suspend fun pages(chapterUrl: String) = emptyList<MangaPageRef>()
        override suspend fun image(page: MangaPageRef): MangaImage = error("no pages")
    }

    private companion object {
        const val BRIDGE = "yu-q5"
        const val URL = "/q5/manga"
        const val TITLE = "Yu Q5 Manga"
    }

    /** The foreground catch-up, as when the app is opened (its 15-minute throttle cleared first). */
    private fun catchUp(wait: Long) {
        ctx.getSharedPreferences("background_work", Context.MODE_PRIVATE).edit().remove("catch_up_at").commit()
        BackgroundWork.catchUp(ctx)
        val wm = WorkManager.getInstance(ctx)
        val end = SystemClock.uptimeMillis() + wait
        while (SystemClock.uptimeMillis() < end) {
            val infos = runCatching { wm.getWorkInfosForUniqueWork("background_catch_up_chapters").get() }.getOrDefault(emptyList())
            if (infos.isNotEmpty() && infos.all { it.state.isFinished }) { log("chapter check finished: ${infos.map { it.state }}"); return }
            SystemClock.sleep(500)
        }
        log("no finished chapter check after ${wait}ms")
    }

    private fun notice(): Inbox.Item? = Inbox.items.value.firstOrNull { it.id.startsWith("ch-") && it.id.contains("yu-q5-src") }

    @Test fun a_newChaptersOfASavedMangaAreNoticed() {
        Inbox.ensureLoaded(ctx)
        SourceHub.publishManga(BRIDGE, listOf(source))
        dev.asfakul.yumeiro.profiles.Profiles.file(ctx, "reading/chapter_counts.json").delete()
        MangaLibrary.load(ctx)
        if (MangaLibrary.get(source.id, URL)?.saved != true) MangaLibrary.toggleSaved(ctx, MangaItem(source.id, URL, TITLE, null))
        chapters = 3
        catchUp(60_000)
        chapters = 5
        catchUp(60_000)
        val end = SystemClock.uptimeMillis() + 10_000
        while (notice() == null && SystemClock.uptimeMillis() < end) SystemClock.sleep(300)
        val n = notice()
        log("Q5 notice=${n?.id} title=${n?.title} body=${n?.body}")
        assertTrue("a new-chapters notice for the saved manga is in the inbox", n != null)
        assertTrue("it says how many (${n?.title})", n!!.title.contains("2"))
        log("Q5_RESULT PASS")
    }

    @After fun tearDown() {
        runCatching { if (MangaLibrary.get(source.id, URL)?.saved == true) MangaLibrary.toggleSaved(ctx, MangaItem(source.id, URL, TITLE, null)) }
        SourceHub.remove(BRIDGE)
    }
}
