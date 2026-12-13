/*
 * Yumeiro — Copyright (C) 2026 siamform
 * forkbycarl changes (2026-12-13): like Mihon / Chimahon, the chapters a title has when it is saved are its starting
 * point, so the next update shows in Novedades every chapter that came out after that (even one minute later).
 * Licensed under the GNU General Public License v3.0 or later.
 */
package dev.asfakul.yumeiro.fork

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject

object UpdateBaseline {
    private const val TAG = "UpdateBaseline"
    const val MANGA = "manga/fork_seen.json"
    const val NOVEL = "novel/fork_seen.json"
    private val lock = Any()

    /** Pure: the record a just-saved title starts from ("at" 0 so it is checked first). */
    fun record(urls: List<String>, numbers: List<String> = emptyList(), listName: String = "urls"): JSONObject =
        JSONObject().put("at", 0L).put(listName, JSONArray(urls.distinct())).apply { if (numbers.isNotEmpty()) put("numbers", JSONArray(numbers.distinct())) }

    /** Writes the starting point of [key] unless the update already knows the title. Call off the main thread. */
    fun remember(ctx: Context, file: String, key: String, record: JSONObject) {
        if (record.optJSONArray("urls")?.length() == 0 || record.optJSONArray("paths")?.length() == 0) return
        synchronized(lock) {
            runCatching {
                val f = dev.asfakul.yumeiro.profiles.Profiles.file(ctx, file).also { it.parentFile?.mkdirs() }
                val seen = runCatching { JSONObject(f.readText()) }.getOrElse { JSONObject() }
                if (seen.has(key)) return
                seen.put(key, record)
                val tmp = java.io.File(f.path + ".tmp")
                tmp.writeText(seen.toString())
                if (!tmp.renameTo(f)) f.writeText(seen.toString())
            }.onFailure { Log.w(TAG, "remember $key", it) }
        }
    }

    /** The starting point written for [key] after the update loaded its copy of the file (saved while it ran). */
    fun read(ctx: Context, file: String, key: String): JSONObject? = synchronized(lock) {
        runCatching { JSONObject(dev.asfakul.yumeiro.profiles.Profiles.file(ctx, file).readText()).optJSONObject(key) }.getOrNull()
    }

    fun mangaRecord(chapters: List<dev.asfakul.yumeiro.sources.manga.MangaChapter>): JSONObject =
        record(chapters.map { it.url }, chapters.filter { it.number >= 0 }.map { it.number.toString() })
}
