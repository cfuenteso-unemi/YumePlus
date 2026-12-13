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

    private fun strings(a: JSONArray?): Set<String> = if (a == null) emptySet() else (0 until a.length()).mapTo(LinkedHashSet()) { a.getString(it) }

    /**
     * forkbycarl NEWS-NOW: like Chimahon, refreshing a saved title's page counts as an update for it: the chapters the
     * update has not seen yet go to Novedades at once, and the update's record moves on (so the next update doesn't
     * list them again). Same rules as [MangaUpdateWorker]. Returns the new chapters. Call off the main thread.
     */
    fun mangaSeen(ctx: Context, entry: dev.asfakul.yumeiro.sources.manga.MangaLibrary.Entry, all: List<dev.asfakul.yumeiro.sources.manga.MangaChapter>): List<dev.asfakul.yumeiro.sources.manga.MangaChapter> {
        if (all.isEmpty()) return emptyList()
        return synchronized(lock) {
            runCatching {
                val f = dev.asfakul.yumeiro.profiles.Profiles.file(ctx, MANGA).also { it.parentFile?.mkdirs() }
                val seen = runCatching { JSONObject(f.readText()) }.getOrElse { JSONObject() }
                val old = seen.optJSONObject(entry.key)
                val oldUrls = strings(old?.optJSONArray("urls"))
                val oldNumbers = strings(old?.optJSONArray("numbers"))
                val fresh = if (old == null || all.none { it.url in oldUrls }) emptyList() else {
                    val visible = dev.asfakul.yumeiro.sources.manga.MangaScanlators.filter(all, dev.asfakul.yumeiro.sources.manga.MangaScanlators.hidden(ctx, entry.providerId, entry.url))
                    visible.filter { it.url !in oldUrls && it.url !in entry.readChapters && (it.number < 0 || it.number.toString() !in oldNumbers) }
                        .distinctBy { if (it.number < 0) it.url else it.number.toString() }
                }
                val now = (old ?: JSONObject().put("at", 0L))
                    .put("urls", JSONArray((oldUrls + all.map { it.url }).toList()))
                    .put("numbers", JSONArray((oldNumbers + all.filter { it.number >= 0 }.map { it.number.toString() }).toList()))
                seen.put(entry.key, now)
                val tmp = java.io.File(f.path + ".tmp"); tmp.writeText(seen.toString())
                if (!tmp.renameTo(f)) f.writeText(seen.toString())
                fresh
            }.getOrElse { Log.w(TAG, "mangaSeen", it); emptyList() }
        }
    }

    /** forkbycarl NEWS-NOW for novels: same as [mangaSeen], keyed by chapter path. Returns the new chapters. Off main. */
    fun novelSeen(ctx: Context, entry: dev.asfakul.yumeiro.sources.novel.NovelLibrary.Entry, all: List<dev.asfakul.yumeiro.sources.novel.NovelChapter>): List<dev.asfakul.yumeiro.sources.novel.NovelChapter> {
        if (all.isEmpty()) return emptyList()
        return synchronized(lock) {
            runCatching {
                val f = dev.asfakul.yumeiro.profiles.Profiles.file(ctx, NOVEL).also { it.parentFile?.mkdirs() }
                val seen = runCatching { JSONObject(f.readText()) }.getOrElse { JSONObject() }
                val old = seen.optJSONObject(entry.key)
                val oldPaths = strings(old?.optJSONArray("paths"))
                val fresh = if (old == null || all.none { it.path in oldPaths }) emptyList()
                    else all.filter { it.path !in oldPaths && it.path !in entry.readChapters }.distinctBy { it.path }
                seen.put(entry.key, (old ?: JSONObject().put("at", 0L)).put("paths", JSONArray((oldPaths + all.map { it.path }).toList())))
                val tmp = java.io.File(f.path + ".tmp"); tmp.writeText(seen.toString())
                if (!tmp.renameTo(f)) f.writeText(seen.toString())
                fresh
            }.getOrElse { Log.w(TAG, "novelSeen", it); emptyList() }
        }
    }
}
