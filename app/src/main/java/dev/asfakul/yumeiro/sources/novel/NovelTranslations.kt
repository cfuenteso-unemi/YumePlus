/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.novel

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * #109 item 2: chapter translations kept on the phone. One file per chapter and target language in app storage
 * (`novel_translations/<hash>.json`): reopening a translated chapter shows the translation at once, with no network
 * and after an app restart. A saved translation belongs to the chapter's text it was made from: if the source
 * changes that text, the old translation is not shown (and is translated again on request). Written to `.part` and
 * renamed, so a cut never leaves half a file. Removed only by the person (reader menu) or with the app's data.
 */
object NovelTranslations {
    private const val DIR = "novel_translations"

    private fun sha(s: String): String =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    /** One chapter of one source, translated into [dst]. */
    data class Key(val pluginId: String, val chapterPath: String, val dst: String)

    private fun file(c: Context, k: Key): File =
        File(File(c.filesDir, DIR), sha("${k.pluginId}\u0000${k.chapterPath}\u0000${k.dst}").take(40) + ".json")

    /** What the translation was made from: the paragraphs, in order. */
    internal fun sourceKey(originals: List<String>): String = sha(originals.joinToString("\u0001"))

    /** The saved translation of this chapter's [originals] into [dst], or null (none, other text, unreadable). */
    fun load(c: Context, k: Key, originals: List<String>): List<String>? = runCatching {
        val f = file(c, k)
        val o = if (f.isFile) JSONObject(f.readText()) else null
        val a = o?.takeIf { it.optString("src") == sourceKey(originals) }?.getJSONArray("texts")
        a?.takeIf { it.length() == originals.size }?.let { List(it.length()) { i -> it.getString(i) } }
    }.getOrNull()

    /** Keeps [texts] (one per paragraph of [originals]) as this chapter's translation into [dst]. */
    fun save(c: Context, k: Key, originals: List<String>, texts: List<String>): Boolean {
        if (texts.size != originals.size || originals.isEmpty()) return false
        val f = file(c, k)
        return runCatching {
            f.parentFile?.mkdirs()
            val o = JSONObject().put("plugin", k.pluginId).put("chapter", k.chapterPath).put("dst", k.dst)
                .put("src", sourceKey(originals)).put("texts", JSONArray(texts)).put("at", System.currentTimeMillis())
            val part = File(f.path + ".part")
            part.writeText(o.toString())
            if (!part.renameTo(f)) { f.delete(); check(part.renameTo(f)) }
            true
        }.getOrDefault(false)
    }

    fun has(c: Context, k: Key): Boolean = file(c, k).isFile

    fun delete(c: Context, k: Key): Boolean = file(c, k).delete()

    /** A translation worth keeping: every paragraph that had text got some back. */
    fun complete(originals: List<String>, texts: List<String>): Boolean =
        texts.size == originals.size && originals.indices.all { originals[it].isBlank() || texts[it].isNotBlank() }
}
