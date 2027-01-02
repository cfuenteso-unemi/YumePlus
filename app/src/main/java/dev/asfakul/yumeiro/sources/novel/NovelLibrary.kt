/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.novel

import android.content.Context
import dev.asfakul.yumeiro.data.SafeJsonFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * NOVEL-1 (owner item 26): the reader's library and progress. One entry per novel (plugin id + path): saved in
 * the library or not, the last chapter read, where in it (0..1 of its height), and when. Written atomically to
 * filesDir/novel/library.json; read once, off the main thread.
 */
object NovelLibrary {
    data class Entry(
        val pluginId: String,
        val path: String,
        val name: String,
        val cover: String?,
        val saved: Boolean = false,
        val chapterPath: String? = null,
        val chapterName: String? = null,
        val chapterIndex: Int = -1,
        val position: Float = 0f,
        val readAt: Long = 0L,
        val addedAt: Long = 0L,
        val readChapters: List<String> = emptyList(),
    ) {
        val key get() = key(pluginId, path)
    }

    private val _entries = MutableStateFlow<Map<String, Entry>>(emptyMap())
    val entries: StateFlow<Map<String, Entry>> = _entries.asStateFlow()
    @Volatile private var loaded = false
    private val lock = Any()

    fun key(pluginId: String, path: String) = "$pluginId\u0001$path"

    /** B20-A1: per profile (the default profile keeps filesDir/novel/library.json; others profiles/<id>/novel/). */
    private fun file(c: Context) = dev.asfakul.yumeiro.profiles.Profiles.file(c, FILE).also { it.parentFile?.mkdirs() }
    const val FILE = "novel/library.json"

    fun ensureLoaded(c: Context) = synchronized(lock) {
        if (loaded) return@synchronized
        val list = SafeJsonFile.read(file(c)) { t -> decode(t) }.value.orEmpty()
        _entries.value = list.associateBy { it.key } + _entries.value
        loaded = true
    }

    fun get(pluginId: String, path: String): Entry? = _entries.value[key(pluginId, path)]

    /** Saved novels, newest activity first. */
    fun saved(): List<Entry> = _entries.value.values.filter { it.saved }.sortedByDescending { maxOf(it.readAt, it.addedAt) }

    /** Novels with reading progress, last read first. */
    fun history(): List<Entry> = _entries.value.values.filter { it.readAt > 0 }.sortedByDescending { it.readAt }

    fun setSaved(c: Context, item: NovelItem, saved: Boolean, now: Long = System.currentTimeMillis()) {
        update(c, item) {
            it.copy(saved = saved, addedAt = if (saved && !it.saved) now else it.addedAt, name = item.name, cover = item.cover ?: it.cover)
        }
        if (!saved) dev.asfakul.yumeiro.fork.UpdateFailures.clear(c, "novel", key(item.pluginId, item.path))
        runCatching { dev.asfakul.yumeiro.intel.TasteSignals.setSaved(c, dev.asfakul.yumeiro.intel.TasteRefs.novel(item.pluginId, item.path, item.name, item.cover), saved) }
    }

    /** Reading progress: [position] is how far down the chapter (0..1). */
    fun progress(c: Context, item: NovelItem, chapter: NovelChapter, index: Int, position: Float, now: Long = System.currentTimeMillis(), total: Int = 0) {
        if (dev.asfakul.yumeiro.security.Privacy.incognito.value) return
        // B20: a fifth of a chapter starts it, its end reads it; the last chapter of the list completes the novel.
        runCatching {
            dev.asfakul.yumeiro.intel.TasteSignals.read(
                c, dev.asfakul.yumeiro.intel.TasteRefs.novel(item.pluginId, item.path, item.name, item.cover), chapter.path,
                position, engaged = position >= 0.2f, done = position >= 0.98f, isLast = total > 1 && index == total - 1,
            )
        }
        update(c, item) {
            // r36 B1: a chapter read to its end counts as read (shown dimmed, like a manga chapter).
            val read = if (position >= 0.98f && chapter.path !in it.readChapters) (it.readChapters + chapter.path).takeLast(MAX_READ) else it.readChapters
            it.copy(chapterPath = chapter.path, chapterName = chapter.name, chapterIndex = index, position = position.coerceIn(0f, 1f), readAt = now, readChapters = read)
        }
        // TRACK-2: read to the end goes to the trackers (Tracking V2 only; no-op when off).
        if (position >= 1f) dev.asfakul.yumeiro.tracking.v2.TrackV2.onNovelChapter(c, item.pluginId, item.path, item.name, chapter.name, chapter.number, index)
    }

    /** r36 B1 (#62-1): see MangaLibrary.markRead. The reading spot and readAt stay, so history is unchanged. */
    fun markRead(c: Context, item: NovelItem, paths: List<String>, read: Boolean) {
        if (dev.asfakul.yumeiro.security.Privacy.incognito.value || paths.isEmpty()) return
        update(c, item) { e ->
            e.copy(readChapters = if (read) (e.readChapters + paths.filterNot { it in e.readChapters }).takeLast(MAX_READ)
                else e.readChapters.filterNot { it in paths.toSet() })
        }
    }
    private const val MAX_READ = 5000

    /** r34 item 1: see MangaLibrary.forgetHistory. [keys] null = the whole novel reading history. */
    fun forgetHistory(c: Context, keys: Set<String>? = null): Map<String, Entry> = synchronized(lock) {
        ensureLoaded(c)
        val before = _entries.value
        _entries.value = dev.asfakul.yumeiro.sources.HistoryRules.forgetNovels(before, keys)
        write(c)
        before
    }

    /** Undo of [forgetHistory]. */
    fun restore(c: Context, snapshot: Map<String, Entry>) = synchronized(lock) { ensureLoaded(c); _entries.value = snapshot; write(c) }

    fun forget(c: Context, pluginId: String, path: String) = synchronized(lock) {
        dev.asfakul.yumeiro.fork.UpdateFailures.clear(c, "novel", key(pluginId, path))
        ensureLoaded(c)
        _entries.value = _entries.value - key(pluginId, path)
        write(c)
    }

    /** forkbycarl: the source has a new cover for a saved novel (nothing else changes, no reorder). */
    fun refreshCover(c: Context, pluginId: String, path: String, cover: String?) = synchronized(lock) {
        ensureLoaded(c)
        val new = cover?.takeIf { it.isNotBlank() } ?: return@synchronized
        val cur = get(pluginId, path) ?: return@synchronized
        if (cur.cover == new) return@synchronized
        _entries.value = _entries.value + (cur.key to cur.copy(cover = new))
        write(c)
    }

    private fun update(c: Context, item: NovelItem, f: (Entry) -> Entry) = synchronized(lock) {
        ensureLoaded(c)
        val k = key(item.pluginId, item.path)
        val old = _entries.value[k] ?: Entry(item.pluginId, item.path, item.name, item.cover)
        _entries.value = _entries.value + (k to f(old))
        write(c)
    }

    private fun write(c: Context) { SafeJsonFile.write(file(c), encode(_entries.value.values.toList())) }

    @androidx.annotation.VisibleForTesting
    internal fun resetForTests() = synchronized(lock) { loaded = false; _entries.value = emptyMap() }

    fun encode(list: List<Entry>): String = JSONArray().apply {
        for (e in list) put(JSONObject().apply {
            put("p", e.pluginId); put("u", e.path); put("n", e.name); e.cover?.let { put("i", it) }; put("s", e.saved)
            e.chapterPath?.let { put("cu", it) }; e.chapterName?.let { put("cn", it) }; put("ci", e.chapterIndex)
            put("pos", e.position.toDouble()); put("r", e.readAt); put("a", e.addedAt)
            if (e.readChapters.isNotEmpty()) put("rc", JSONArray(e.readChapters))
        })
    }.toString()

    fun decode(t: String): List<Entry> {
        val a = JSONArray(t)
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val p = o.optString("p"); val u = o.optString("u")
            if (p.isBlank() || u.isBlank()) return@mapNotNull null
            Entry(
                p, u, o.optString("n", u), o.optString("i").takeIf { it.isNotBlank() }, o.optBoolean("s"),
                o.optString("cu").takeIf { it.isNotBlank() }, o.optString("cn").takeIf { it.isNotBlank() }, o.optInt("ci", -1),
                o.optDouble("pos", 0.0).toFloat(), o.optLong("r"), o.optLong("a"),
                o.optJSONArray("rc")?.let { rc -> (0 until rc.length()).mapNotNull { j -> rc.optString(j).takeIf { it.isNotBlank() } } }.orEmpty(),
            )
        }
    }
}
