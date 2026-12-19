/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.backup

import android.content.Context
import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.util.zip.GZIPOutputStream

/**
 * r53 item 3: the library as a `.tachibk` that Mihon (manga) and Aniyomi (manga + anime) restore — the reverse of
 * [ForeignImport]. Only titles from Mihon / Aniyomi extensions can go there (the other apps know nothing of
 * CloudStream plugins or Yumeiro's own sources); the rest is counted as skipped. Saved manga carry their read chapters,
 * the last read chapter and page; saved anime carry the title. The written fields follow the apps' documented backup
 * format (gzip + protobuf; field numbers as read by [ForeignImport]).
 */
object TachiExport {
    data class Result(val manga: Int, val anime: Int, val skipped: Int)

    /** One Aniyomi title to write: its source id and the bookmark. */
    internal data class Anime(val source: Long, val sourceName: String, val bookmark: OnlineBookmarks.Bookmark)

    private const val MIHON = "mihon:"

    /** Minimal protobuf writer (varint and length-delimited fields only). */
    internal class Proto {
        private val out = ByteArrayOutputStream()
        private fun raw(v: Long) {
            var x = v
            while (x and 0x7FL.inv() != 0L) { out.write(((x and 0x7F) or 0x80).toInt()); x = x ushr 7 }
            out.write(x.toInt())
        }
        fun long(field: Int, v: Long) = apply { raw((field.toLong() shl 3) or 0L); raw(v) }
        fun bool(field: Int, v: Boolean) = long(field, if (v) 1 else 0)
        fun bytes(field: Int, b: ByteArray) = apply { raw((field.toLong() shl 3) or 2L); raw(b.size.toLong()); out.write(b) }
        fun str(field: Int, s: String?) = apply { if (s != null) bytes(field, s.toByteArray(Charsets.UTF_8)) }
        fun msg(field: Int, m: Proto) = bytes(field, m.toBytes())
        fun toBytes(): ByteArray = out.toByteArray()
    }

    /** Pure → unit tested: the source id of a Yumeiro manga provider id, or null when the title isn't Mihon's. */
    internal fun mihonSource(providerId: String): Long? = providerId.takeIf { it.startsWith(MIHON) }?.removePrefix(MIHON)?.toLongOrNull()

    /** Pure → unit tested: the uncompressed backup. */
    internal fun build(manga: List<MangaLibrary.Entry>, mangaNames: Map<Long, String>, anime: List<Anime>): ByteArray {
        val root = Proto()
        val usedManga = LinkedHashSet<Long>()
        manga.forEach { e ->
            val source = mihonSource(e.providerId) ?: return@forEach
            usedManga += source
            val m = Proto().long(1, source).str(2, e.url).str(3, e.title).str(9, e.cover)
            val read = (e.readChapters + listOfNotNull(e.lastChapterUrl)).distinct()
            read.forEachIndexed { i, url ->
                val last = url == e.lastChapterUrl
                val ch = Proto().str(1, url).str(2, if (last) e.lastChapterName ?: url else url)
                if (url in e.readChapters) ch.bool(4, true)
                if (last && e.lastPage > 0) ch.long(6, e.lastPage.toLong())
                ch.long(10, i.toLong())
                m.msg(16, ch)
            }
            m.bool(100, e.saved)
            e.lastChapterUrl?.let { u -> m.msg(104, Proto().str(1, u).long(2, e.updatedAt.coerceAtLeast(0))) }
            root.msg(1, m)
        }
        usedManga.forEach { id -> root.msg(101, Proto().str(1, mangaNames[id].orEmpty()).long(2, id)) }
        val usedAnime = LinkedHashMap<Long, String>()
        anime.forEach { a ->
            usedAnime[a.source] = a.sourceName
            val b = a.bookmark
            root.msg(3, Proto().long(1, a.source).str(2, b.url).str(3, b.name).str(9, b.posterUrl).long(13, b.addedAt.coerceAtLeast(0)).bool(100, true))
        }
        usedAnime.forEach { (id, name) -> root.msg(103, Proto().str(1, name).long(2, id)) }
        return root.toBytes()
    }

    /** Writes this profile's library to [out] as a gzip `.tachibk`. */
    fun export(context: Context, out: OutputStream): Result {
        MangaLibrary.load(context)
        OnlineBookmarks.ensureLoaded(context)
        val reading = MangaLibrary.entries.value.filter { it.saved || it.readChapters.isNotEmpty() || it.lastChapterUrl != null }
        val manga = reading.filter { mihonSource(it.providerId) != null }
        val names = dev.asfakul.yumeiro.sources.SourceHub.mangaProviders()
            .mapNotNull { p -> mihonSource(p.id)?.let { it to p.name } }.toMap()
        val aniyomi = dev.asfakul.yumeiro.sources.SourceHub.providers().filterIsInstance<dev.asfakul.yumeiro.sources.tachiyomi.AniyomiProvider>()
            .associateBy { it.name }
        val videos = OnlineBookmarks.items.value
        val anime = videos.mapNotNull { b -> aniyomi[b.api]?.let { p -> Anime(p.source.id, p.name, b) } }
        GZIPOutputStream(out).use { it.write(build(manga, names, anime)) }
        return Result(manga.size, anime.size, (reading.size - manga.size) + (videos.size - anime.size))
    }

    fun suggestedName(): String =
        "yumeiro-" + java.text.SimpleDateFormat("yyyy-MM-dd_HH-mm", java.util.Locale.US).format(java.util.Date()) + ".tachibk"
}
