/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.download

import android.content.Context
import android.net.Uri
import android.util.Log
import dev.asfakul.yumeiro.cloud.CloudArchive
import dev.asfakul.yumeiro.sources.manga.MangaOffline
import dev.asfakul.yumeiro.sources.novel.NovelChapter
import dev.asfakul.yumeiro.sources.novel.NovelDetails
import java.io.File
import java.util.Locale
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * r73 item 52 (StreamLah #39): with a download folder picked in Settings › Downloads, every saved manga chapter is
 * also written there as `Manga/<Title>/<0012 - Chapter>.cbz` (the comic-book archive every reader opens) and every
 * novel chapter as `Novels/<Title>/<0012 - Chapter>.html`. The reader keeps its own copy, so these files are the
 * person's to move or delete. Runs on the download's own background thread; a failure never fails the download.
 */
object ReadingCopies {
    private const val TAG = "ReadingCopies"

    fun manga(context: Context, saved: MangaOffline.Saved): Uri? {
        if (DownloadFolders.root(context) == null) return null
        val pages = MangaOffline.pageFiles(context, saved.providerId, saved.chapterUrl)
        if (pages.isEmpty()) return null
        val tmp = File(context.cacheDir, "copy_" + System.nanoTime() + ".cbz")
        return try {
            ZipOutputStream(tmp.outputStream().buffered()).use { zip ->
                zip.setLevel(Deflater.NO_COMPRESSION) // pages are already compressed pictures
                pages.forEachIndexed { i, f ->
                    zip.putNextEntry(ZipEntry(String.format(Locale.ROOT, "%04d.%s", i + 1, CloudArchive.imageExt(f))))
                    f.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
            val title = saved.mangaTitle.ifBlank { saved.mangaUrl }
            DownloadFolders.write(context, DownloadFolders.Category.MANGA, title,
                DownloadFolders.chapterName(saved.number, 0, saved.chapterName, "cbz"), "application/vnd.comicbook+zip", tmp)
        } catch (t: Throwable) {
            Log.w(TAG, "manga copy", t); null
        } finally { tmp.delete() }
    }

    fun novel(context: Context, d: NovelDetails, chapter: NovelChapter, file: File): Uri? {
        if (DownloadFolders.root(context) == null) return null
        val index = d.chapters.indexOfFirst { it.path == chapter.path }.coerceAtLeast(0)
        val number = chapter.number?.toFloat() ?: -1f
        return runCatching {
            DownloadFolders.write(context, DownloadFolders.Category.NOVELS, d.name.ifBlank { d.path },
                DownloadFolders.chapterName(number, index, chapter.name, "html"), "text/html", file)
        }.onFailure { Log.w(TAG, "novel copy", it) }.getOrNull()
    }
}
