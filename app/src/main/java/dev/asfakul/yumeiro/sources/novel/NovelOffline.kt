/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.novel

import dev.asfakul.yumeiro.online.download.DownloadPolicy

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.storage.StorageRoot

/**
 * r39 item 31: novel chapters saved on the phone (app storage; kept until the person removes them — never
 * auto-deleted). Per novel one folder: `book.json` (title, cover, author, the whole chapter list, so the title page
 * and Previous / Next work with no connection or with the source removed) and one `<hash>.html` per chapter.
 * A chapter is written to `.part` and renamed only when complete, so a cut connection never leaves half a chapter.
 *
 * Downloads run one chapter at a time per source, with a pause between chapters (sources rate-limit; LNReader-style
 * cool-down) and one retry after a rate-limit answer. The reader reads text only, so pictures are not saved.
 */
object NovelOffline {
    private const val TAG = "NovelOffline"
    private const val DIR = "novel_offline"
    private const val MIN_FREE_BYTES = 50L * 1024 * 1024
    internal var pauseMs = 600L // tests set 0
    internal var rateLimitWaitMs = 3_500L

    data class Book(val pluginId: String, val path: String, val name: String, val cover: String?, val author: String?,
                    val chapters: List<NovelChapter>, val saved: Set<String>, val bytes: Long)

    /** Chapters waiting or downloading, keyed by [chapterKey]: 0 = waiting, (0,1] = progress. */
    private val _progress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val progress: StateFlow<Map<String, Float>> = _progress.asStateFlow()
    private val _changes = MutableStateFlow(0)
    val changes: StateFlow<Int> = _changes.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queue = ArrayDeque<Task>()
    private val activeSources = mutableSetOf<String>()


    private class Task(val app: Context, val details: NovelDetails, val chapter: NovelChapter, val onDone: (Throwable?) -> Unit)

    private fun hash(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).take(12).joinToString("") { "%02x".format(it) }
    fun chapterKey(pluginId: String, chapterPath: String) = "n_" + hash("$pluginId|$chapterPath")
    /** r42: per profile, like manga ([Profiles.file]). */
    private fun roots(c: Context, profile: String): List<File> {
        val app = c.applicationContext
        val privateRoot = if (profile == dev.asfakul.yumeiro.profiles.Profiles.DEFAULT) File(app.filesDir, DIR)
        else File(File(dev.asfakul.yumeiro.profiles.Profiles.root(app), profile), DIR)
        return listOfNotNull(privateRoot, StorageRoot.existingOfflineFolder(c, "novels", profile))
    }

    private fun bookDir(c: Context, pluginId: String, path: String): File {
        val key = "b_" + hash("$pluginId|$path")
        val dirs = roots(c, dev.asfakul.yumeiro.profiles.Profiles.currentId(c)).map { File(it, key) }
        return dirs.firstOrNull { it.isDirectory } ?: dirs.first()
    }
    private fun chapterFile(dir: File, chapterPath: String) = File(dir, hash(chapterPath) + ".html")
    /** r55 item 27: the saved file of one chapter (for the YTG Cloud .zip), or null. */
    internal fun savedFile(c: Context, pluginId: String, path: String, chapterPath: String): File? =
        chapterFile(bookDir(c, pluginId, path), chapterPath).takeIf { it.isFile }

    // ---- reading (off the main thread) ----

    /** The saved text of one chapter, or null. */
    fun read(c: Context, pluginId: String, path: String, chapterPath: String): String? =
        chapterFile(bookDir(c, pluginId, path), chapterPath).takeIf { it.isFile }?.let { runCatching { it.readText() }.getOrNull() }

    /** Chapter paths of [path] saved on the phone. */
    fun savedPaths(c: Context, pluginId: String, path: String): Set<String> = book(bookDir(c, pluginId, path))?.saved.orEmpty()

    /** The saved title page (offline fallback for [NovelSources.details]). */
    fun details(c: Context, pluginId: String, path: String): NovelDetails? = bookDir(c, pluginId, path).let { dir -> book(dir)?.let { b ->
        // r39 item 38: status, summary and genres too, so the offline page is the one seen online.
        val o = runCatching { JSONObject(File(dir, "book.json").readText()) }.getOrNull()
        val g = o?.optJSONArray("genres")
        NovelDetails(b.pluginId, b.path, b.name, b.cover, b.author, o?.optString("status")?.ifBlank { null }, o?.optString("summary")?.ifBlank { null },
            g?.let { a -> List(a.length()) { a.optString(it) } }.orEmpty(), b.chapters)
    } }

    /** Every novel with at least one saved chapter, newest change first. */
    fun books(c: Context): List<Book> = indexed(c, dev.asfakul.yumeiro.profiles.Profiles.currentId(c))
        .sortedByDescending { it.first.lastModified() }.map { it.second }

    private fun indexed(c: Context, profile: String): List<Pair<File, Book>> = roots(c, profile)
        .flatMap { root -> root.listFiles { f -> f.isDirectory }.orEmpty().mapNotNull { dir ->
            book(dir)?.takeIf { it.saved.isNotEmpty() }?.let { dir to it }
        } }.distinctBy { (_, book) -> book.pluginId to book.path }

    internal fun publishIndexed(c: Context, profile: String): Boolean {
        var success = true
        for ((dir, book) in indexed(c, profile)) {
            for (chapter in book.chapters.filter { it.path in book.saved }) {
                try {
                    if (dev.asfakul.yumeiro.storage.SafDownloads.novel(c, profile, book.pluginId, book.name, book.path,
                            chapter.name, chapter.path, chapterFile(dir, chapter.path)) == null) success = false
                } catch (failure: dev.asfakul.yumeiro.storage.SafDownloads.ReadingPublicationException) {
                    Log.w(TAG, "Could not republish " + chapter.path, failure)
                    success = false
                }
            }
        }
        return success
    }

    private fun book(dir: File): Book? = runCatching {
        val f = File(dir, "book.json").takeIf { it.isFile } ?: return null
        val o = JSONObject(f.readText())
        val arr = o.optJSONArray("chapters") ?: JSONArray()
        val chapters = (0 until arr.length()).map { i -> arr.getJSONObject(i).let { ch ->
            NovelChapter(ch.optString("name"), ch.getString("path"), if (ch.has("num")) ch.optDouble("num") else null, ch.optString("rel").ifBlank { null })
        } }
        var bytes = 0L
        val saved = chapters.filter { ch -> chapterFile(dir, ch.path).let { file -> file.isFile.also { if (it) bytes += file.length() } } }.map { it.path }.toSet()
        Book(o.getString("plugin"), o.getString("path"), o.optString("name"), o.optString("cover").ifBlank { null },
            o.optString("author").ifBlank { null }, chapters, saved, bytes)
    }.getOrNull()

    private fun writeBook(dir: File, d: NovelDetails) {
        val arr = JSONArray()
        d.chapters.forEach { ch -> arr.put(JSONObject().put("name", ch.name).put("path", ch.path).also { o ->
            ch.number?.let { o.put("num", it) }; ch.released?.let { o.put("rel", it) } }) }
        val o = JSONObject().put("plugin", d.pluginId).put("path", d.path).put("name", d.name).put("cover", d.cover.orEmpty())
            .put("author", d.author.orEmpty()).put("status", d.status.orEmpty()).put("summary", d.summary.orEmpty())
            .put("genres", JSONArray(d.genres)).put("chapters", arr)
        val target = File(dir, "book.json")
        val temporary = File.createTempFile("book-", ".part", dir)
        try {
            temporary.writeText(o.toString())
            android.system.Os.rename(temporary.path, target.path)
        } finally {
            if (!temporary.delete() && temporary.exists()) {
                android.util.Log.w(TAG, "Could not remove temporary book index: $temporary")
            }
        }
    }

    /** r39 item 38: keeps the stored page current when the title loads online (only for a novel with downloads). */
    /** forkbycarl CACHE-ALL: keeps the page of any opened novel (not only downloaded ones), so it opens with no reload. */
    fun keepPage(c: Context, d: NovelDetails) {
        if (d.chapters.isEmpty()) return
        val dir = bookDir(c, d.pluginId, d.path)
        runCatching { dir.mkdirs(); writeBook(dir, merge(d, details(c, d.pluginId, d.path))) }
        with(d) {
            val summaryJson = JSONObject().put("title", name).put("synopsis", summary)
                .put("genres", JSONArray(genres)).put("author", author).put("status", status)
                .put("chapters", this.chapters.size)
            dev.asfakul.yumeiro.storage.StorageRoot.mirrorTitle(c, "metadata", "novel|$pluginId|$path",
                "application/json", summaryJson.toString().toByteArray())
        }
    }

    fun refreshBook(c: Context, d: NovelDetails) {
        val dir = bookDir(c, d.pluginId, d.path)
        // Issue #79: an empty answer never wipes the kept summary, genres or status.
        if (File(dir, "book.json").isFile && d.chapters.isNotEmpty()) runCatching { writeBook(dir, merge(d, details(c, d.pluginId, d.path))) }
    }

    /** Issue #79: what the source answered, its blanks (summary, genres, status, chapters) filled from the kept page. */
    internal fun merge(online: NovelDetails, kept: NovelDetails?): NovelDetails = if (kept == null) online else online.copy(
        name = online.name.ifBlank { kept.name },
        cover = online.cover?.takeIf { it.isNotBlank() } ?: kept.cover,
        author = online.author?.takeIf { it.isNotBlank() } ?: kept.author,
        status = online.status?.takeIf { it.isNotBlank() } ?: kept.status,
        summary = online.summary?.takeIf { it.isNotBlank() } ?: kept.summary,
        genres = online.genres.ifEmpty { kept.genres },
        chapters = online.chapters.ifEmpty { kept.chapters },
    )

    /**
     * Issue #79: novels saved before the summary was kept (an older version) get their page now, while online.
     * At most [max] titles.
     */
    suspend fun backfill(c: Context, max: Int = 20): Int {
        var n = 0
        for (b in books(c)) {
            if (n >= max) break
            val kept = details(c, b.pluginId, b.path)
            if (kept != null && !kept.summary.isNullOrBlank() && kept.chapters.isNotEmpty()) continue
            val d = try { NovelSources.details(c, b.pluginId, b.path) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { continue }
            refreshBook(c, d); n++
        }
        return n
    }

    // ---- saving ----

    /** Saves one chapter now. [fetch] returns the chapter's HTML (the source call); throws when it fails. */
    internal suspend fun save(c: Context, d: NovelDetails, chapter: NovelChapter, fetch: suspend () -> String) = withContext(Dispatchers.IO) {
        val profile = Profiles.currentId(c)
        val dir = bookDir(c, d.pluginId, d.path)
        dir.mkdirs()
        if (dir.usableSpace in 1 until MIN_FREE_BYTES) error("Not enough free space on this device")
        // The chapter list is refreshed with every save (new chapters show offline too).
        writeBook(dir, d)
        val out = chapterFile(dir, chapter.path)
        if (out.isFile) {
            dev.asfakul.yumeiro.storage.SafDownloads.novel(c, profile, d.pluginId, d.name, d.path, chapter.name, chapter.path, out)
            return@withContext
        }
        while (!DownloadPolicy.wifiAllowed(c)) delay(3000)
        val html = try { fetch() } catch (e: Exception) {
            if (!isRateLimit(e)) throw e
            delay(rateLimitWaitMs); fetch()
        }
        val text = NovelBackends.asHtml(html)
        if (NovelText.paragraphs(text).isEmpty()) error("This chapter has no text")
        val part = File(out.path + ".part")
        part.writeText(text)
        if (!part.renameTo(out)) { part.delete(); error("Couldn't save the chapter") }
        dev.asfakul.yumeiro.storage.SafDownloads.novel(c, profile, d.pluginId, d.name, d.path, chapter.name, chapter.path, out)
        dir.setLastModified(System.currentTimeMillis())
        // r73 item 52: a copy in the picked download folder (Novels/<title>/<chapter>.html); never fails the save.
        runCatching { dev.asfakul.yumeiro.online.download.ReadingCopies.novel(c, d, chapter, out) }
    }

    internal fun isRateLimit(e: Throwable): Boolean {
        val m = e.message.orEmpty()
        return "429" in m || m.contains("rate limit", true) || m.contains("too many requests", true)
    }

    /** Queues [chapters] of [details] (one at a time, in order). [onDone] runs on the main thread per chapter. */
    fun enqueue(c: Context, details: NovelDetails, chapters: List<NovelChapter>, onDone: (Throwable?) -> Unit = {}) {
        val app = c.applicationContext
        synchronized(queue) {
            chapters.forEach { ch ->
                val key = chapterKey(details.pluginId, ch.path)
                if (key in _progress.value) return@forEach
                _progress.update { it + (key to 0f) }
                queue.addLast(Task(app, details, ch, onDone))
            }
            scheduleSources()
        }
    }

    // All source reservations and queue changes use the same monitor.
    private fun scheduleSources() {
        val sources = queue.map { it.details.pluginId }.distinct().filterNot(activeSources::contains)
        for (source in sources.take((DownloadPolicy.sources(queue.firstOrNull()?.app ?: return) - activeSources.size).coerceAtLeast(0))) {
            activeSources += source
            scope.launch { drain(source) }
        }
    }

    private suspend fun drain(source: String) {
        try {
            while (true) {
                val task = synchronized(queue) {
                    val index = queue.indexOfFirst { it.details.pluginId == source }
                    if (index < 0) null else queue.removeAt(index).also {
                        val key = chapterKey(it.details.pluginId, it.chapter.path)
                        _progress.update { entries -> entries + (key to 0.5f) }
                    }
                } ?: return
                val key = chapterKey(task.details.pluginId, task.chapter.path)
                val error = try {
                    save(task.app, task.details, task.chapter) {
                        NovelSources.chapterHtml(task.app, task.details.pluginId, task.chapter.path)
                    }
                    null
                } catch (error: kotlinx.coroutines.CancellationException) {
                    throw error
                } catch (error: Exception) {
                    Log.w(TAG, "save: ${error.message}", error)
                    error
                } finally {
                    _progress.update { it - key }
                    _changes.update { it + 1 }
                }
                withContext(Dispatchers.Main) { task.onDone(error) }
                if (pauseMs > 0) delay(pauseMs)
            }
        } finally {
            synchronized(queue) {
                activeSources -= source
                scheduleSources()
            }
        }
    }

    /** Stops waiting chapters of one novel (the one being fetched finishes or fails on its own). */
    fun cancel(pluginId: String, chapters: List<NovelChapter>) {
        val keys = chapters.map { chapterKey(pluginId, it.path) }.toSet()
        synchronized(queue) {
            val removed = queue.map { chapterKey(it.details.pluginId, it.chapter.path) }.filter { it in keys }.toSet()
            queue.removeAll { chapterKey(it.details.pluginId, it.chapter.path) in removed }
            _progress.update { it - removed }
        }
    }

    fun delete(c: Context, pluginId: String, path: String, chapterPath: String): Boolean {
        val had = chapterFile(bookDir(c, pluginId, path), chapterPath).delete()
        if (had) _changes.value++
        return had
    }

    /** Removes every saved chapter of one novel. */
    fun deleteBook(c: Context, pluginId: String, path: String): Boolean {
        val had = bookDir(c, pluginId, path).deleteRecursively()
        _changes.value++
        return had
    }
}
