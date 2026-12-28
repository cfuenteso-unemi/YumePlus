/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

private val FONT_FILE_UNSAFE = Regex("[^A-Za-z0-9._ -]")

/**
 * 22-Dec item 18: the subtitle font. Built-in choices are the phone's own font families; "Add font" copies a .ttf /
 * .otf file into the app (so it stays after the original is moved) and lists it with its real family name. The
 * chosen font is [SubtitleStyle.font]: Media3 draws captions with [typeface]; libmpv gets [mpvFamily] plus the
 * fonts folder ([dir]), and its ASS / SSA styles take the same font.
 */
object SubtitleFonts {
    const val DEFAULT = "default"
    private const val FILE_PREFIX = "file:"
    private const val MAX_BYTES = 40L * 1024 * 1024
    private val EXTENSIONS = setOf("ttf", "otf", "ttc")

    /** One choice: a built-in family (an Android family name) or a file the user added. */
    data class Font(val id: String, val label: String, val family: String?, val file: File? = null) {
        val custom: Boolean get() = file != null
    }

    val BUILT_IN = listOf(
        Font(DEFAULT, "Default", null),
        Font("sans-serif", "Sans", "sans-serif"),
        Font("serif", "Serif", "serif"),
        Font("monospace", "Mono", "monospace"),
        Font("sans-serif-condensed", "Condensed", "sans-serif-condensed"),
        Font("casual", "Casual", "casual"),
        Font("cursive", "Handwriting", "cursive"),
    )

    private val typefaces = java.util.concurrent.ConcurrentHashMap<String, Typeface>()

    /** Where added fonts live (app storage; also libmpv's sub-fonts-dir). */
    fun dir(context: Context): File = File(context.applicationContext.filesDir, "subtitle_fonts")

    /** The fonts the user added, by name. Disk work. */
    fun custom(context: Context): List<Font> =
        dir(context).listFiles().orEmpty().filter { it.isFile && it.extension.lowercase() in EXTENSIONS }.sortedBy { it.name.lowercase() }
            .map { f -> FontFile.familyName(f).let { fam -> Font(FILE_PREFIX + f.name, fam ?: f.nameWithoutExtension, fam, f) } }

    fun all(context: Context): List<Font> = BUILT_IN + custom(context)

    /** The font for [id]; an unknown or removed file falls back to the default. */
    fun find(context: Context, id: String): Font =
        BUILT_IN.firstOrNull { it.id == id }
            ?: id.takeIf { it.startsWith(FILE_PREFIX) }?.let { File(dir(context), it.removePrefix(FILE_PREFIX)) }?.takeIf { it.isFile }
                ?.let { f -> FontFile.familyName(f).let { fam -> Font(id, fam ?: f.nameWithoutExtension, fam, f) } }
            ?: BUILT_IN.first()

    /** The Android typeface Media3 draws captions with. Never throws (a broken file draws the default). */
    fun typeface(context: Context, id: String, bold: Boolean): Typeface {
        val style = if (bold) Typeface.BOLD else Typeface.NORMAL
        if (id == DEFAULT) return if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        return typefaces.getOrPut("$id|$bold") {
            val f = find(context, id)
            val base = runCatching { f.file?.let { Typeface.createFromFile(it) } ?: Typeface.create(f.family, Typeface.NORMAL) }.getOrNull() ?: Typeface.DEFAULT
            Typeface.create(base, style)
        }
    }

    /** The family name libmpv / libass looks for, or null for its default. */
    fun mpvFamily(context: Context, id: String): String? = if (id == DEFAULT) null else find(context, id).family

    /**
     * Copies the font at [uri] into the app. Checks it really is a TrueType / OpenType font that Android can load;
     * returns the new choice, or the reason it was refused.
     */
    fun import(context: Context, uri: Uri): Result<Font> = runCatching {
        val name = safeName(displayName(context, uri))
        val out = dir(context).apply { mkdirs() }
        val tmp = File(out, ".import_" + System.nanoTime())
        try {
            val input = context.contentResolver.openInputStream(uri) ?: throw IOException(tr(R.string.sub_font_err_open, "The file can't be opened"))
            if (!input.use { FontFile.copyLimited(it, tmp, MAX_BYTES) }) throw IOException(tr(R.string.sub_font_err_big, "The font is too big"))
            if (!FontFile.isFont(tmp)) throw IOException(tr(R.string.sub_font_err_type, "This is not a .ttf or .otf font"))
            runCatching { Typeface.createFromFile(tmp) }.getOrNull() ?: throw IOException(tr(R.string.sub_font_err_read, "Android can't read this font"))
            val target = File(out, name)
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) throw IOException(tr(R.string.sub_font_err_save, "The font couldn't be saved"))
            typefaces.keys.removeAll { it.startsWith(FILE_PREFIX + name + "|") }
            find(context, FILE_PREFIX + name)
        } finally {
            tmp.delete()
        }
    }

    private fun displayName(context: Context, uri: Uri): String = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull() ?: uri.lastPathSegment ?: "font.ttf"

    /** Removes an added font; a style using it goes back to the default font. */
    fun remove(context: Context, id: String) {
        if (!id.startsWith(FILE_PREFIX)) return
        File(dir(context), id.removePrefix(FILE_PREFIX)).delete()
        typefaces.keys.removeAll { it.startsWith("$id|") }
        if (SubtitleStyleSettings.style.value.font == id) SubtitleStyleSettings.set(context, SubtitleStyleSettings.style.value.copy(font = DEFAULT))
    }

    /** A file name that is safe in the fonts folder, keeping a font extension. Pure. */
    internal fun safeName(shown: String): String {
        val base = shown.substringAfterLast('/').replace(FONT_FILE_UNSAFE, "_").trim().trimStart('.').take(80)
        val ext = base.substringAfterLast('.', "").lowercase()
        return if (ext in EXTENSIONS && base.length > ext.length + 1) base else (base.ifBlank { "font" } + ".ttf")
    }
}

/** 22-Dec item 18: reading TrueType / OpenType files (the magic number and the family name). */
internal object FontFile {
    /** Copies [input] to [to]; false (and [to] cut short) when it is over [max] bytes. */
    fun copyLimited(input: java.io.InputStream, to: File, max: Long): Boolean = to.outputStream().use { o ->
        val buf = ByteArray(64 * 1024)
        var total = 0L
        var n = input.read(buf)
        while (n >= 0 && total + n <= max) { o.write(buf, 0, n); total += n; n = input.read(buf) }
        n < 0
    }

    /** TrueType (00 01 00 00 / "true"), OpenType CFF ("OTTO") or a collection ("ttcf"). Pure on the first 4 bytes. */
    fun isFontMagic(b: ByteArray): Boolean {
        if (b.size < 4) return false
        val tag = String(b, 0, 4, Charsets.ISO_8859_1)
        return (b[0] == 0.toByte() && b[1] == 1.toByte() && b[2] == 0.toByte() && b[3] == 0.toByte()) || tag == "OTTO" || tag == "true" || tag == "ttcf"
    }

    fun isFont(f: File): Boolean = runCatching {
        f.inputStream().use { val b = ByteArray(4); it.read(b) == 4 && isFontMagic(b) }
    }.getOrDefault(false)

    /**
     * The font's family name from its 'name' table (name id 1, Windows Unicode first, then Mac Roman), which is what
     * libass matches on. Null when the file has none (or is a collection).
     */
    fun familyName(f: File): String? = runCatching {
        RandomAccessFile(f, "r").use { r -> nameTableAt(r)?.let { readFamily(r, it) } }
    }.getOrNull()

    /** Where the 'name' table starts, or null. */
    private fun nameTableAt(r: RandomAccessFile): Long? {
        r.seek(4); val tables = r.readUnsignedShort()
        for (i in 0 until tables) {
            r.seek(12L + i * 16)
            val tag = ByteArray(4).also { r.readFully(it) }
            if (String(tag, Charsets.ISO_8859_1) == "name") { r.skipBytes(4); return r.readInt().toLong() and 0xFFFFFFFFL }
        }
        return null
    }

    /** Name id 1 from the table at [at]: Unicode / Windows first, Mac Roman as a fallback. */
    private fun readFamily(r: RandomAccessFile, at: Long): String? {
        r.seek(at + 2); val count = r.readUnsignedShort(); val strings = at + r.readUnsignedShort()
        var mac: String? = null
        for (i in 0 until count) {
            r.seek(at + 6 + i * 12L)
            val platform = r.readUnsignedShort(); val encoding = r.readUnsignedShort(); r.readUnsignedShort()
            val nameId = r.readUnsignedShort(); val len = r.readUnsignedShort(); val off = r.readUnsignedShort()
            if (nameId != 1 || len == 0) continue
            val bytes = ByteArray(len); r.seek(strings + off); r.readFully(bytes)
            val unicode = platform == 0 || (platform == 3 && encoding <= 1)
            if (unicode) return String(bytes, Charsets.UTF_16BE).trim().takeIf { it.isNotEmpty() }
            if (platform == 1 && mac == null) mac = String(bytes, Charsets.ISO_8859_1).trim()
        }
        return mac?.takeIf { it.isNotEmpty() }
    }
}
