/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r48

import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.backup.ForeignImport
import dev.asfakul.yumeiro.backup.ProtobufWriter
import dev.asfakul.yumeiro.backup.TachiyomiBackupExport
import dev.asfakul.yumeiro.library.LibraryCategories
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

/** r48 item 19: Mihon / Aniyomi (.tachibk) and CloudStream (.json) libraries come over; nothing here is lost. */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [36])
class ForeignImportTest {
    /** Tiny protobuf writer (wire types 0 and 2), enough to build a backup like the other apps write. */
    private class W {
        val o = ByteArrayOutputStream()
        private fun v(x: Long) { var n = x; while (true) { if (n and 0x7fL.inv() == 0L) { o.write(n.toInt()); return }; o.write(((n and 0x7f) or 0x80).toInt()); n = n ushr 7 } }
        fun int(f: Int, x: Long) = apply { v((f shl 3).toLong()); v(x) }
        fun bytes(f: Int, b: ByteArray) = apply { v(((f shl 3) or 2).toLong()); v(b.size.toLong()); o.write(b) }
        fun str(f: Int, s: String) = bytes(f, s.toByteArray())
        fun msg(f: Int, w: W) = bytes(f, w.o.toByteArray())
        fun gz(): ByteArray = ByteArrayOutputStream().also { b -> GZIPOutputStream(b).use { it.write(o.toByteArray()) } }.toByteArray()
    }

    private fun chapter(url: String, name: String, read: Boolean, page: Long = 0) =
        W().str(1, url).str(2, name).int(4, if (read) 1 else 0).int(6, page)

    @Test fun mihonBackupBringsSavedMangaReadChaptersAndLastSpot() {
        val backup = W()
            .msg(1, W().int(1, 2499283573021220255).str(2, "/manga/one").str(3, "One Piece").str(9, "https://c/1.jpg")
                .msg(16, chapter("/c/1", "Chapter 1", true)).msg(16, chapter("/c/2", "Chapter 2", false, 7))
                .msg(104, W().str(1, "/c/1").int(2, 100)).msg(104, W().str(1, "/c/2").int(2, 200)))
            // Not in the library and never read: skipped.
            .msg(1, W().int(1, 5L).str(2, "/manga/browsed").str(3, "Browsed").int(100, 0))
            .msg(101, W().str(1, "MangaDex").int(2, 2499283573021220255))
            .gz()
        val p = ForeignImport.parse(backup)!!
        assertEquals(ForeignImport.Format.TACHI, p.format)
        val m = p.manga.single()
        assertEquals(listOf("/c/1"), m.read)
        assertEquals("/c/2", m.lastUrl); assertEquals("Chapter 2", m.lastName); assertEquals(7, m.lastPage)
        assertTrue(m.saved); assertEquals("MangaDex", p.mangaSources[m.source])
    }

    @Test fun aniyomiAnimeCurrentAndOlderLayouts() {
        for ((animeField, srcField) in listOf(3 to 103, 501 to 503)) {
            val b = W().msg(animeField, W().int(1, 77).str(2, "/anime/x").str(3, "Frieren").msg(16, W().str(1, "/e/1").str(2, "Ep 1").int(4, 1)))
                .msg(srcField, W().str(1, "AllAnime").int(2, 77)).gz()
            val v = ForeignImport.parse(b)!!.video.single()
            assertEquals("AllAnime", v.api); assertEquals("WATCHING", v.status); assertEquals(77L, v.sourceId)
        }
    }

    @Test fun cloudStreamBookmarksStatusesAndFavorites() {
        fun data(id: Int, name: String) = JSONObject().put("id", id).put("name", name).put("url", "https://s/$id").put("apiName", "HiAnime")
            .put("type", "Anime").put("posterUrl", "https://p/$id").toString()
        val strings = JSONObject()
            .put("0/result_watch_state_data/1", data(1, "Watching one")).put("0/result_watch_state/1", "0")
            .put("0/result_watch_state_data/2", data(2, "Done one")).put("0/result_watch_state/2", "1")
            .put("0/result_favorites_state_data/3", data(3, "Fav only"))
            .put("0/result_watch_state_data/4", data(4, "Removed")).put("0/result_watch_state/4", "5")
        val text = JSONObject().put("datastore", JSONObject().put("_String", strings)).put("settings", JSONObject()).toString()
        val p = ForeignImport.parse(text.toByteArray())!!
        assertEquals(ForeignImport.Format.CLOUDSTREAM, p.format)
        val by = p.video.associateBy { it.title }
        assertEquals(setOf("Watching one", "Done one", "Fav only"), by.keys)
        assertEquals("WATCHING", by["Watching one"]!!.status); assertEquals("COMPLETED", by["Done one"]!!.status)
        assertEquals("NONE", by["Fav only"]!!.status); assertTrue(by["Fav only"]!!.favorite)
    }

    @Test fun exportedStringsAndMessagesUseLengthDelimitedWireType() {
        val bytes = ProtobufWriter().apply {
            writeString(2, "A")
            writeBytes(3, byteArrayOf(8, 1))
        }.toByteArray()
        assertEquals(listOf(0x12, 0x01, 0x41, 0x1a, 0x02, 0x08, 0x01), bytes.map { it.toInt() and 0xff })
    }

    @Test fun tachiyomiExportPreservesMangaCategoryMembership() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val categoryFile = Profiles.file(context, "library_categories_manga.json")
        val categoryBackup = java.io.File(categoryFile.parentFile, categoryFile.name + ".bak")
        val entry = MangaLibrary.Entry("mihon:839", "/export/category-${System.nanoTime()}", "Export category", saved = true)
        MangaLibrary.unloadForTests()
        LibraryCategories.Store.resetForTests()
        categoryFile.delete()
        categoryBackup.delete()
        try {
            MangaLibrary.importAll(context, listOf(entry))
            LibraryCategories.Store.update(context, LibraryCategories.Domain.MANGA) { data ->
                val (created, category) = data.create("Export test") { it.name ?: it.id }
                created.assign("m:${entry.key}", setOf(category!!.id))
            }
            val output = ByteArrayOutputStream()
            TachiyomiBackupExport.export(context, output)
            val parsed = ForeignImport.parse(output.toByteArray())!!
            val exportedCategoryId = parsed.categories.entries.single { it.value == "Export test" }.key
            assertEquals(listOf(exportedCategoryId), parsed.manga.single { it.url == entry.url }.categoryIds)
        } finally {
            MangaLibrary.remove(context, entry.key)
            MangaLibrary.unloadForTests()
            categoryFile.delete()
            categoryBackup.delete()
            LibraryCategories.Store.resetForTests()
        }
    }

    @Test fun tachiMangaCategoryIdsAreReadFromFieldEleven() {
        val parsed = ForeignImport.parse(
            W().msg(102, W().int(1, 7).str(2, "Readers"))
                .msg(1, W().int(1, 17).str(2, "/manga/category").str(3, "Title").int(11, 7)).gz(),
        )!!
        assertEquals("Readers", parsed.categories[7L])
        assertEquals(listOf(7L), parsed.manga.single().categoryIds)
    }

    @Test fun otherFilesAreNotMistakenForABackup() {
        assertNull(ForeignImport.parse("PK\u0003\u0004 yumeiro".toByteArray()))
        assertNull(ForeignImport.parse("{\"hello\":1}".toByteArray()))
        assertNull(ForeignImport.parse(byteArrayOf(0x1f, 0x8b.toByte(), 1, 2, 3)))
    }

    @Test fun importAddsAndJoinsButNeverRemoves() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        MangaLibrary.unloadForTests()
        val here = MangaLibrary.Entry("mihon:1", "/m", "Here", saved = false, lastChapterUrl = "/c/9", lastChapterName = "Ch 9", lastPage = 3, readChapters = listOf("/c/9"))
        assertEquals(1, MangaLibrary.importAll(ctx, listOf(here)))
        val n = MangaLibrary.importAll(ctx, listOf(
            MangaLibrary.Entry("mihon:1", "/m", "Here", saved = true, lastChapterUrl = "/c/1", lastChapterName = "Ch 1", readChapters = listOf("/c/1", "/c/9")),
            MangaLibrary.Entry("mihon:2", "/new", "New", saved = true),
        ))
        assertEquals(2, n)
        val e = MangaLibrary.get("mihon:1", "/m")!!
        assertTrue(e.saved); assertEquals("/c/9", e.lastChapterUrl); assertEquals(3, e.lastPage)
        assertEquals(setOf("/c/1", "/c/9"), e.readChapters.toSet())
        assertEquals(0, MangaLibrary.importAll(ctx, listOf(MangaLibrary.Entry("mihon:2", "/new", "New", saved = true))))
        MangaLibrary.unloadForTests()
    }
}
