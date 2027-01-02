/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.manga

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Saved manga plus reading progress, stored on the device (files/manga/library.json).
 * Incognito mode skips progress writes.
 */
object MangaLibrary {
    @Serializable
    data class Entry(
        val providerId: String,
        val url: String,
        val title: String,
        val cover: String? = null,
        val saved: Boolean = false,
        val lastChapterUrl: String? = null,
        val lastChapterName: String? = null,
        val lastPage: Int = 0,
        /** Group X (B5): how far into [lastPage] the top of the screen was (share of the page's height, 0..1). */
        val lastOffset: Float = 0f,
        val readChapters: List<String> = emptyList(),
        val updatedAt: Long = 0,
        val readAt: Long = 0,
        val addedAt: Long = 0,
        /** 22-Dec item 5: the title's score out of 10 (AniList / MangaDex / MangaBaka, from its page), for the Reading poster. */
        val score: Double? = null,
        val pageCount: Int = 0,
        val ageLabel: String? = null,
    ) { val key get() = "$providerId|$url" }

    private val json = Json { ignoreUnknownKeys = true }
    private val _entries = MutableStateFlow<List<Entry>>(emptyList())
    val entries: StateFlow<List<Entry>> = _entries.asStateFlow()
    @Volatile private var loaded = false

    /**
     * PROF-1: the library (saved titles and Continue reading) belongs to the current profile, like online history
     * (Profiles.file: the old path for the default profile, profiles/<id>/manga/library.json otherwise). It was one
     * file for everyone, so another profile's reading showed up in Continue reading.
     */
    private fun file(context: Context) = dev.asfakul.yumeiro.profiles.Profiles.file(context, "manga/library.json").also { it.parentFile?.mkdirs() }

    /** File of the profile that was loaded; writes go there even if the profile changes before the restart. */
    @Volatile private var loadedFile: File? = null

    @Synchronized
    fun load(context: Context) {
        if (loaded) return
        val f = file(context).also { loadedFile = it }
        // R16 (G5): an unreadable file is kept as .bad and a leftover .tmp is used (SafeJsonFile).
        _entries.value = dev.asfakul.yumeiro.data.SafeJsonFile.read(f) { json.decodeFromString<List<Entry>>(it) }.value.orEmpty()
        loaded = true
    }

    // R16 (G5): the reader saves on every page turn. This used to encode the whole library and write
    // it straight over the file on the main thread (a kill mid-write truncated it, and the next start
    // then lost everything). One background thread now writes the latest copy through a temp file;
    // a newer copy replaces one not yet written.
    // G5 LB-2: the file (filesDir + mkdirs) is resolved on the writer thread too; doing it here hit
    // the disk on main on every page turn (MangaLibraryMainThreadDeviceTest).
    private val pending = java.util.concurrent.atomic.AtomicReference<Pair<Context, List<Entry>>?>(null)
    private val writer = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "yu-manga-library").apply { isDaemon = true } }

    private fun save(context: Context) {
        if (pending.getAndSet((context.applicationContext ?: context) to _entries.value) != null) return
        writer.execute {
            pending.getAndSet(null)?.let { (c, list) ->
                runCatching { dev.asfakul.yumeiro.data.SafeJsonFile.write(loadedFile ?: file(c), json.encodeToString(list)) }
                    .onFailure { runCatching { android.util.Log.w("MangaLibrary", "save", it) } }
            }
        }
    }

    /** Blocks until queued writes are on disk (backup, tests). */
    fun flush() { runCatching { writer.submit {}.get(5, java.util.concurrent.TimeUnit.SECONDS) } }

    /** For tests: forget the loaded state, so the next call reads the file again. */
    @Synchronized internal fun unloadForTests() { flush(); _entries.value = emptyList(); loaded = false; loadedFile = null }

    fun get(providerId: String, url: String): Entry? = _entries.value.firstOrNull { it.providerId == providerId && it.url == url }

    private fun upsert(context: Context, base: Entry, change: (Entry) -> Entry) {
        load(context)
        val cur = get(base.providerId, base.url) ?: base
        val now = System.currentTimeMillis()
        val changed = change(cur)
        val addedAt = changed.addedAt.takeIf { it > 0L } ?: when {
            !changed.saved -> 0L
            !cur.saved -> now
            else -> cur.updatedAt.takeIf { it > 0L } ?: now
        }
        val next = changed.copy(updatedAt = now, addedAt = addedAt)
        _entries.value = listOf(next) + _entries.value.filterNot { it.key == next.key }
        save(context)
    }

    fun toggleSaved(context: Context, item: MangaItem) {
        upsert(context, Entry(item.providerId, item.url, item.title, item.cover)) { it.copy(saved = !it.saved, title = item.title, cover = item.cover ?: it.cover) }
        if (get(item.providerId, item.url)?.saved != true) dev.asfakul.yumeiro.fork.UpdateFailures.clear(context, "manga", "${item.providerId}|${item.url}")
        // B20: saving is a (small) taste signal of this profile.
        val now = get(item.providerId, item.url)?.saved == true
        runCatching { dev.asfakul.yumeiro.intel.TasteSignals.setSaved(context, dev.asfakul.yumeiro.intel.TasteRefs.manga(item.providerId, item.url, item.title, item.cover), now) }
    }

    /**
     * r48 item 19: titles from another app's backup (ForeignImport). New titles are added; for one already here the
     * read chapters are joined, saved stays on, and the reading spot is only filled in when there is none.
     * Returns how many titles were new or changed.
     */
    fun importAll(context: Context, incoming: List<Entry>): Int {
        if (incoming.isEmpty()) return 0
        load(context)
        val now = System.currentTimeMillis()
        val byKey = LinkedHashMap<String, Entry>().apply { _entries.value.forEach { put(it.key, it) } }
        var changed = 0
        incoming.distinctBy { it.key }.forEach { n ->
            val cur = byKey[n.key]
            val next = if (cur == null) n.copy(
                readChapters = n.readChapters.takeLast(5000), updatedAt = now,
                addedAt = n.addedAt.takeIf { it > 0L } ?: if (n.saved) now else 0L,
            ) else cur.copy(
                saved = cur.saved || n.saved,
                addedAt = cur.addedAt.takeIf { it > 0L } ?: if (n.saved && !cur.saved) now else cur.updatedAt.takeIf { cur.saved && it > 0L } ?: 0L,
                cover = cur.cover ?: n.cover,
                readChapters = (cur.readChapters + n.readChapters.filterNot { it in cur.readChapters }).takeLast(5000),
                lastChapterUrl = cur.lastChapterUrl ?: n.lastChapterUrl,
                lastChapterName = if (cur.lastChapterUrl == null) n.lastChapterName else cur.lastChapterName,
                lastPage = if (cur.lastChapterUrl == null) n.lastPage else cur.lastPage,
            )
            if (next != cur) { byKey[n.key] = next; changed++ }
        }
        if (changed > 0) { _entries.value = byKey.values.toList(); save(context) }
        return changed
    }

    /** Keeps a stored entry's title / cover current once the title page has loaded (no reorder). */
    fun refreshMeta(context: Context, providerId: String, url: String, title: String?, cover: String?) {
        load(context)
        val cur = get(providerId, url) ?: return
        val t = title?.takeIf { it.isNotBlank() } ?: cur.title
        val c = cover?.takeIf { it.isNotBlank() } ?: cur.cover
        if (t == cur.title && c == cur.cover) return
        _entries.value = _entries.value.map { if (it.key == cur.key) it.copy(title = t, cover = c) else it }
        save(context)
    }

    /** 22-Dec item 5: the title page found its score (0..100 %): the stored entry shows it out of 10. */
    fun setScore(context: Context, providerId: String, url: String, percent: Int?) {
        val s = percent?.takeIf { it in 1..100 }?.let { it / 10.0 } ?: return
        load(context)
        val cur = get(providerId, url)?.takeIf { it.score != s } ?: return
        _entries.value = _entries.value.map { if (it.key == cur.key) it.copy(score = s) else it }
        save(context)
    }

    fun progress(context: Context, item: MangaItem, chapter: MangaChapter, page: Int, finished: Boolean, offset: Float = 0f, isLast: Boolean = false, pageCount: Int = 0, ageLabel: String? = null) {
        if (dev.asfakul.yumeiro.security.Privacy.incognito.value) return
        // B20: a chapter counts as started past page 3 and as read at its last page; the last chapter completes it.
        runCatching {
            dev.asfakul.yumeiro.intel.TasteSignals.read(
                context, dev.asfakul.yumeiro.intel.TasteRefs.manga(item.providerId, item.url, item.title, item.cover), chapter.url,
                if (finished) 1f else 0f, engaged = page >= 3, done = finished, isLast = isLast && finished,
            )
        }
        upsert(context, Entry(item.providerId, item.url, item.title, item.cover)) {
            it.copy(
                pageCount = pageCount, ageLabel = ageLabel ?: it.ageLabel,
                lastChapterUrl = chapter.url, lastChapterName = chapter.name, lastPage = page, lastOffset = offset.coerceIn(0f, 0.999f),
                readAt = System.currentTimeMillis(),
                readChapters = if (finished && chapter.url !in it.readChapters) (it.readChapters + chapter.url).takeLast(5000) else it.readChapters,
            )
        }
        // TRACK-2: a chapter read to its last page goes to the trackers (Tracking V2 only; no-op when off).
        if (finished) dev.asfakul.yumeiro.tracking.v2.TrackV2.onMangaChapter(
            context, item.providerId, item.url, item.title, chapter.name, chapter.number.toDouble().takeIf { it >= 1.0 }, null,
        )
    }

    /**
     * r36 B1 (#62-1): marks chapters [urls] of [item] read or not read from the chapter's long-press sheet. Only
     * the read list changes: the reading spot stays, so a mark alone doesn't add the title to Continue reading.
     */
    fun markRead(context: Context, item: MangaItem, urls: List<String>, read: Boolean) {
        if (dev.asfakul.yumeiro.security.Privacy.incognito.value || urls.isEmpty()) return
        load(context)
        val cur = get(item.providerId, item.url) ?: Entry(item.providerId, item.url, item.title, item.cover)
        val next = if (read) (cur.readChapters + urls.filterNot { it in cur.readChapters }).takeLast(5000)
            else cur.readChapters.filterNot { it in urls.toSet() }
        if (read) MangaOffline.removeRead(context, item, urls, "manual")
        if (next == cur.readChapters && get(item.providerId, item.url) != null) return
        val e = cur.copy(readChapters = next)
        _entries.value = _entries.value.map { if (it.key == e.key) e else it }.let { if (it.any { x -> x.key == e.key }) it else it + e }
        save(context)
    }

    /** r34 item 1: titles in the reading history (a last chapter is known), newest first. */
    fun history(): List<Entry> = _entries.value.filter { it.lastChapterUrl != null }.sortedByDescending { it.updatedAt }

    /**
     * r34 item 1: removes [keys] (null = all) from the reading history. A saved title stays saved and keeps its
     * read-chapter marks; only its "where I was" pointer goes. A title that is only in the history leaves the
     * library. Returns the library as it was, for Undo ([restore]).
     */
    @Synchronized
    fun forgetHistory(context: Context, keys: Set<String>? = null): List<Entry> {
        load(context)
        val before = _entries.value
        _entries.value = dev.asfakul.yumeiro.sources.HistoryRules.forgetManga(before, keys)
        save(context)
        return before
    }

    /** Undo of [forgetHistory]: puts the library back exactly as it was. */
    @Synchronized
    fun restore(context: Context, snapshot: List<Entry>) { load(context); _entries.value = snapshot; save(context) }

    fun remove(context: Context, key: String) { load(context); _entries.value = _entries.value.filterNot { it.key == key }; save(context); dev.asfakul.yumeiro.fork.UpdateFailures.clear(context, "manga", key) }

    /** For backups. */
    fun export(context: Context): String { load(context); flush(); return json.encodeToString(_entries.value) }
    fun import(context: Context, text: String) {
        val incoming = json.decodeFromString<List<Entry>>(text)
        load(context)
        _entries.value = (incoming + _entries.value).distinctBy { it.key }
        save(context)
    }
}
