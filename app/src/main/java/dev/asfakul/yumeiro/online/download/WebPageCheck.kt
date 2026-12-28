/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.download

import java.io.File
import java.io.FileInputStream

/**
 * r72 item 42: a source plugin's extractor can hand over a site's address instead of the video's (seen on a real
 * phone: Mp4Upload gave "https://www.mp4upload.com"). The download then saved that web page as an .mp4 and called
 * it done; the file had no picture and no sound. A saved file that is a web page is now refused.
 * Later on a TV (Android 7) the same plugin gave the address of the site's style sheet (".../m4.css"): any saved
 * file that is plain text (a style sheet, a script, JSON, an error message) is refused too. Every video container
 * (MP4, TS, WebM/MKV, FLV) has binary control bytes in its first few hundred bytes; text never does.
 */
object WebPageCheck {
    private val MARKS = listOf("<!doctype html", "<html", "<head", "<body", "<script", "<meta", "<title")

    /** True when [f] starts (after a BOM and white space) like an HTML page. Media never starts with '<'. */
    fun isWebPage(f: File): Boolean = runCatching {
        val b = ByteArray(512)
        val n = FileInputStream(f).use { it.read(b) }
        if (n <= 0) return@runCatching false
        val text = String(b, 0, n, Charsets.ISO_8859_1).removePrefix("\u00EF\u00BB\u00BF").trimStart().lowercase()
        if (MARKS.any { text.startsWith(it) }) return@runCatching true
        // A playlist is left to the code that reads playlists; anything else that is all text is not a video.
        !text.startsWith("#extm3u") && n >= MIN_TEXT && (0 until n).none { isBinary(b[it].toInt() and 0xFF) }
    }.getOrDefault(false)

    private const val MIN_TEXT = 16

    /** NUL and the control bytes that text files do not use (tab, line breaks, form feed and escape are text). */
    private fun isBinary(c: Int): Boolean = c < 0x20 && c != 0x09 && c != 0x0A && c != 0x0D && c != 0x0C && c != 0x1B
}
