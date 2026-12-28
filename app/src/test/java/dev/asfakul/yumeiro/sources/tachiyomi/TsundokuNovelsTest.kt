/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.tachiyomi

import dev.asfakul.yumeiro.sources.novel.NovelBackends
import eu.kanade.tachiyomi.source.model.Page
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** r73 item 48: the pure parts of the Tsundoku (NovelSourcery) bridge, and the call into an extension's fetchPageText. */
class TsundokuNovelsTest {
    // Stand-ins written for this test: a Mihon-format novel source exposes `suspend fun fetchPageText(Page): String`.
    class TextSource {
        suspend fun fetchPageText(page: Page): String { delay(5); return "<p>page ${page.index}: ${page.url}</p>" }
    }
    class FailingSource {
        suspend fun fetchPageText(page: Page): String { delay(1); throw IllegalStateException("site said no for ${page.url}") }
    }
    class ImageSource { suspend fun getImageUrl(page: Page): String = page.url }

    @Test fun novelPackagesAreRecognised() {
        assertTrue(TsundokuNovels.isNovelPackage("eu.kanade.tachiyomi.novelextension.en.royalroad"))
        assertFalse(TsundokuNovels.isNovelPackage("eu.kanade.tachiyomi.extension.en.mangadex"))
        assertFalse(TsundokuNovels.isNovelPackage("eu.kanade.tachiyomi.animeextension.en.x"))
    }

    @Test fun idsRoundTrip() {
        val id = TsundokuNovels.idOf("eu.kanade.tachiyomi.novelextension.all.gutenberg")
        assertEquals("tsundoku:eu.kanade.tachiyomi.novelextension.all.gutenberg", id)
        assertEquals("eu.kanade.tachiyomi.novelextension.all.gutenberg", TsundokuNovels.packageOf(id))
        assertEquals("eu.kanade.tachiyomi.novelextension.all.gutenberg", TsundokuNovels.packageOf("$id:123456789"))
        assertNull(TsundokuNovels.packageOf("lnreader.royalroad"))
    }

    @Test fun indexEntryBecomesANovelRow() {
        val repo = TachiyomiExtensions.Repo("https://raw.githubusercontent.com/example/novels/repo", TachiyomiExtensions.Kind.NOVEL, "Example", "abc")
        val e = TachiyomiExtensions.IndexEntry("Tachiyomi: Example Novels", "eu.kanade.tachiyomi.novelextension.en.example", "x.apk", "en", 7, "1.6.7",
            apkUrl = "https://example.org/x.apk", iconUrl = "https://example.org/x.png", lib = "1.6")
        val p = TsundokuNovels.pluginOf(TachiyomiExtensions.Available(repo, e))
        assertEquals("tsundoku:eu.kanade.tachiyomi.novelextension.en.example", p.id)
        assertEquals("Example Novels", p.name)
        assertEquals("English", p.language)
        assertEquals("1.6.7", p.version)
        assertEquals(NovelBackends.TSUNDOKU, p.format)
        assertEquals("Tsundoku", p.formatLabel)
        assertEquals("https://example.org/x.apk", p.url)
        assertNull(p.owner) // installable from Novels
    }

    @Test fun languageCodesBecomeNames() {
        assertEquals("Japanese", TsundokuNovels.langName("ja"))
        assertEquals("Multi", TsundokuNovels.langName("all"))
        assertEquals("Multi", TsundokuNovels.langName(""))
        assertEquals("Chinese", TsundokuNovels.langName("zh"))
    }

    @Test fun fetchPageTextIsCalledAsASuspendFunction() = runBlocking {
        val m = TsundokuNovels.textMethod(TextSource::class.java)
        assertNotNull(m)
        assertEquals("<p>page 2: /c/9</p>", TsundokuNovels.callText(m!!, TextSource(), Page(2, "/c/9", null)))
    }

    @Test fun theSourcesOwnErrorComesOut() = runBlocking {
        val m = TsundokuNovels.textMethod(FailingSource::class.java)!!
        try {
            TsundokuNovels.callText(m, FailingSource(), Page(0, "/c/1", null)); fail("no error")
        } catch (e: IllegalStateException) {
            assertEquals("site said no for /c/1", e.message)
        }
    }

    @Test fun aMangaSourceHasNoTextMethod() {
        assertNull(TsundokuNovels.textMethod(ImageSource::class.java))
    }

    @Test fun novelKindIsKnown() {
        assertEquals("Tsundoku", TachiyomiExtensions.Kind.NOVEL.label)
        assertTrue(TachiyomiExtensions.NOVEL_REPO_HERE.contains("Novels"))
    }
}
