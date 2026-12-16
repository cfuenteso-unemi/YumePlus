/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.backup

import android.content.Context
import dev.asfakul.yumeiro.library.LibraryCategories
import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import java.io.OutputStream
import java.util.zip.GZIPOutputStream

/**
 * Exports Yumeiro's manga library, anime bookmarks (including CloudStream / non-Aniyomi items as migratable placeholder entries),
 * and categories into Mihon / Aniyomi compatible `.tachibk` format (GZIP + Protobuf).
 */
object TachiyomiBackupExport {
    private const val CLOUDSTREAM_PLACEHOLDER_SOURCE_ID = 999999L

    fun export(context: Context, out: OutputStream) {
        MangaLibrary.load(context)
        OnlineBookmarks.ensureLoaded(context)
        LibraryCategories.Store.ensureLoaded(context, LibraryCategories.Domain.MANGA)

        val mangaEntries = MangaLibrary.entries.value.filter { it.saved && it.providerId.startsWith("mihon:") }
        val bookmarks = OnlineBookmarks.items.value
        val categoryData = LibraryCategories.Store.state(LibraryCategories.Domain.MANGA).value
        val categories = categoryData.categories
        val categoryIds = categories.withIndex().associate { (index, category) -> category.id to (index + 1L) }

        GZIPOutputStream(out.buffered()).use { gz ->
            val pb = ProtobufWriter()

            // 102: Categories
            categories.forEachIndexed { index, cat ->
                val catMsg = ProtobufWriter().apply {
                    writeVarint(1, (index + 1).toLong())
                    writeString(2, cat.name ?: cat.id)
                    writeVarint(3, index.toLong())
                }.toByteArray()
                pb.writeBytes(102, catMsg)
            }

            // 1: Manga (Mihon / Tachiyomi extensions only)
            mangaEntries.forEach { entry ->
                val sourceId = entry.providerId.removePrefix("mihon:").toLongOrNull() ?: return@forEach
                val mangaMsg = ProtobufWriter().apply {
                    writeVarint(1, sourceId)
                    writeString(2, entry.url)
                    writeString(3, entry.title)
                    if (!entry.cover.isNullOrBlank()) writeString(9, entry.cover)
                    writeVarint(100, 1L) // favorite
                    categoryData.of("m:${entry.key}").mapNotNull { categoryIds[it] }.forEach { writeVarint(11, it) }
                    entry.readChapters.forEach { chUrl ->
                        val chMsg = ProtobufWriter().apply {
                            writeString(1, chUrl)
                            writeString(2, "Capítulo")
                            writeBool(field = 4, value = true) // read
                        }.toByteArray()
                        writeBytes(16, chMsg)
                    }
                }.toByteArray()
                pb.writeBytes(1, mangaMsg)
            }

            // 103: Anime Source for CloudStream / non-Aniyomi bookmarks so Chimahon / Aniyomi recognizes the source name
            val sourceMsg = ProtobufWriter().apply {
                writeVarint(1, CLOUDSTREAM_PLACEHOLDER_SOURCE_ID)
                writeString(2, "Yumeiro CloudStream / Stremio (Migratable)")
            }.toByteArray()
            pb.writeBytes(103, sourceMsg)

            // 3: Anime Bookmarks & CloudStream items (exported with metadata so Chimahon shows them ready for migration)
            bookmarks.forEach { b ->
                val animeMsg = ProtobufWriter().apply {
                    writeVarint(1, CLOUDSTREAM_PLACEHOLDER_SOURCE_ID)
                    writeString(2, b.url)
                    writeString(3, b.name)
                    if (!b.posterUrl.isNullOrBlank()) writeString(9, b.posterUrl)
                    writeVarint(100, if (b.favorite) 1L else 0L)
                }.toByteArray()
                pb.writeBytes(3, animeMsg)
            }

            gz.write(pb.toByteArray())
        }
    }
}

internal class ProtobufWriter {
    private val buffer = java.io.ByteArrayOutputStream()

    fun writeVarint(field: Int, value: Long) {
        writeTag(field, 0)
        var v = value
        while ((v and 0x7f.inv()) != 0L) {
            buffer.write(((v and 0x7f) or 0x80).toInt())
            v = v ushr 7
        }
        buffer.write((v and 0x7f).toInt())
    }

    fun writeString(field: Int, value: String) = writeLengthDelimited(field, value.toByteArray(Charsets.UTF_8))

    fun writeBytes(field: Int, bytes: ByteArray) = writeLengthDelimited(field, bytes)

    private fun writeLengthDelimited(field: Int, bytes: ByteArray) {
        writeTag(field, 2)
        writeRawVarint(bytes.size.toLong())
        buffer.write(bytes)
    }

    fun writeBool(field: Int, value: Boolean) {
        writeVarint(field, if (value) 1L else 0L)
    }

    private fun writeTag(field: Int, wireType: Int = 0) {
        writeRawVarint(((field shl 3) or wireType).toLong())
    }

    private fun writeRawVarint(value: Long) {
        var v = value
        while ((v and 0x7f.inv()) != 0L) {
            buffer.write(((v and 0x7f) or 0x80).toInt())
            v = v ushr 7
        }
        buffer.write((v and 0x7f).toInt())
    }

    fun toByteArray(): ByteArray = buffer.toByteArray()
}
