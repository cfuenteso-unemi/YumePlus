/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.cloud

import java.time.LocalDate

/**
 * r53 item 27 (5): the YTG Cloud file name from a template. Tokens (case-insensitive): {Title} {Season} {Episode}
 * {Quality} {Source} {ext} {Date} {Custom}. A token with no value is dropped together with the separator in front of
 * it, so a movie reads "Title - 1080p - Source.mkv". Pure.
 */
object CloudNaming {
    const val DEFAULT = "{Title} - S{Season}E{Episode} - {Quality} - {Source}.{ext}"
    private const val MAX = 180
    private val ILLEGAL = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")
    private val SPACES = Regex("\\s+")

    data class Fields(
        val title: String,
        val season: Int? = null,
        val episode: Int? = null,
        val quality: String = "",
        val source: String = "",
        val ext: String = "",
        val date: LocalDate? = null,
        val custom: String = "",
    )

    fun render(template: String, f: Fields): String {
        val tpl = template.ifBlank { DEFAULT }
        val values = mapOf(
            "title" to f.title, "quality" to f.quality, "source" to f.source, "ext" to f.ext,
            "date" to (f.date?.toString() ?: ""), "custom" to f.custom,
            "season" to (f.season?.let { String.format(java.util.Locale.ROOT, "%02d", it) } ?: ""), "episode" to (f.episode?.let { String.format(java.util.Locale.ROOT, "%02d", it) } ?: ""),
        )
        val ext = f.ext.trim().trimStart('.')
        // The extension is added at the end, whatever the template does with it.
        val body = tpl.replace(EXT, "")
        val filled = segments(body).mapNotNull { seg -> fill(seg, values) }.joinToString(" - ")
        return sanitize(filled.ifBlank { f.title }, ext)
    }

    /** "{Title} - S{Season}E{Episode} - {Quality}" → its " - " separated pieces. */
    private fun segments(t: String) = t.split(" - ").map { it.trim() }.filter { it.isNotEmpty() }

    /** A piece with its tokens filled; null when every token in it is empty (the piece and its separator go). */
    private fun fill(seg: String, values: Map<String, String>): String? {
        val tokens = TOKEN.findAll(seg).map { it.groupValues[1].lowercase() }.toList()
        if (tokens.isNotEmpty() && tokens.all { values[it].isNullOrBlank() }) return null
        return TOKEN.replace(seg) { m -> values[m.groupValues[1].lowercase()].orEmpty() }.trim().ifEmpty { null }
    }
    private val EXT = Regex("\\.?\\{ext\\}", RegexOption.IGNORE_CASE)
    private val TOKEN = Regex("\\{(\\w+)\\}")

    /**
     * r54: [name] without a typed extension ([ext] or another media one, any case); the file keeps its own. A dot
     * inside a typed name stays: "Ep. 2" renamed an .mp4 to "Ep.mp4" (everything after the last dot was dropped).
     */
    fun withoutExt(name: String, ext: String): String {
        val tail = name.substringAfterLast('.', "")
        val typed = tail.isNotEmpty() && tail.length < name.length - 1 && (tail.equals(ext, true) || tail.lowercase() in MEDIA_EXT)
        return if (typed) name.dropLast(tail.length + 1) else name
    }
    private val MEDIA_EXT = setOf("mp4", "mkv", "webm", "m4a", "mp3", "ts", "avi", "mov", "m4v", "aac", "opus")

    /** Safe on every file system and in a Telegram caption; at most [MAX] characters before the extension. */
    fun sanitize(name: String, ext: String = ""): String {
        val clean = SPACES.replace(ILLEGAL.replace(name, " "), " ").trim().trim('.', ' ').take(MAX).trim()
        val base = clean.ifEmpty { "Untitled" }
        return if (ext.isBlank()) base else "$base.${ext.lowercase()}"
    }
}
