/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.manga

import dev.asfakul.yumeiro.online.download.DownloadPolicy

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.first
import dev.asfakul.yumeiro.notify.AppNotifier
import dev.asfakul.yumeiro.notify.TitleLinks
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import dev.asfakul.yumeiro.storage.StorageRoot

/**
 * F-13 (ADR-040): manga chapters saved on the phone (app storage, removed with the app). A chapter is written
 * to a `.part` folder page by page and renamed only when every page is on disk, so a cut connection or a
 * closed app never leaves a half chapter. Reading a saved chapter needs neither the network nor the source:
 * [provider] serves the pages from disk. One chapter downloads at a time (2 GB phones).
 */
object MangaOffline {
    private const val TAG = "MangaOffline"
    private const val DIR = "manga_offline"
    /** Leave this much free space; a chapter is usually 5–40 MB. */
    private const val MIN_FREE_BYTES = 150L * 1024 * 1024

    data class Saved(
        val providerId: String, val mangaUrl: String, val mangaTitle: String,
        val chapterUrl: String, val chapterName: String, val pages: Int, val bytes: Long, val savedAt: Long,
        /** MANGA-ORDER-1: the chapter's number (source's, else read from the name); -1 = none. */
        val number: Float = -1f,
    ) {
        fun chapter() = MangaChapter(chapterUrl, chapterName, number)
    }

    /** Download progress per chapter key ([folderName]): 0..1, or absent when idle. */
    private val _progress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val progress: StateFlow<Map<String, Float>> = _progress.asStateFlow()
    /** Bumped whenever a chapter is saved or removed, so screens re-read [saved]. */
    private val _changes = MutableStateFlow(0)
    val changes: StateFlow<Int> = _changes.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val gate = dev.asfakul.yumeiro.online.download.DownloadSlots(
        DownloadPolicy.sourceLimit, MutableStateFlow(1),
    )

    private suspend fun withSource(task: Task, run: suspend () -> Unit) {
        DownloadPolicy.sourceLimit.value = DownloadPolicy.sources(task.context)
        gate.acquire(task.id, task.provider.id)
        try { run() } finally { gate.release(task.id) }
    }

    private val jobs = HashMap<String, Job>()
    private val tasks = HashMap<String, Task>()
    private val _notificationRequests = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val notificationRequests = _notificationRequests.asSharedFlow()

    private class Task(
        val context: Context, val profile: String, val provider: MangaProvider,
        val item: MangaItem, val chapter: MangaChapter, val done: (Throwable?) -> Unit,
    ) {
        val key = folderName(provider.id, chapter.url)
        val id = "$profile:$key"
        val paused = MutableStateFlow(false)
        @Volatile var counts = 0 to 0
        @Volatile var artwork: android.graphics.Bitmap? = null
        @Volatile var failed = false

        fun post(notice: AppNotifier.DownloadNotice, failure: String? = null) {
            val (completed, total) = counts
            AppNotifier.mangaDownload(context, id, "${item.title} - ${chapter.name}",
                TitleLinks.manga("${item.providerId}|${item.url}"), notice, completed, total, artwork, failure)
        }
    }

    fun folderName(providerId: String, chapterUrl: String): String =
        "c_" + MessageDigest.getInstance("SHA-256").digest("$providerId|$chapterUrl".toByteArray()).take(12).joinToString("") { "%02x".format(it) }

    /** r42 (owner: downloads showed in every profile): the open profile's own folder ([Profiles.file]); removed with it. */
    private fun root(c: Context, profile: String): File {
        val app = c.applicationContext
        return if (profile == dev.asfakul.yumeiro.profiles.Profiles.DEFAULT) File(app.filesDir, DIR)
        else File(File(dev.asfakul.yumeiro.profiles.Profiles.root(app), profile), DIR)
    }

    private fun roots(c: Context, profile: String): List<File> =
        listOfNotNull(root(c, profile), StorageRoot.existingOfflineFolder(c, "manga", profile))

    private fun folder(c: Context, providerId: String, chapterUrl: String,
        profile: String = dev.asfakul.yumeiro.profiles.Profiles.currentId(c),
    ): File {
        val key = folderName(providerId, chapterUrl)
        return roots(c, profile).map { File(it, key) }.firstOrNull { read(it) != null } ?: File(root(c, profile), key)
    }
    @Suppress("DEPRECATION")
    private suspend fun splitPages(dir: File, count: Int): Int {
        val staging = File(dir, "slices").apply { mkdirs() }
        var output = 0
        for (i in 0 until count) {
            val page = pageFile(dir, i)
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(page.path, bounds)
            val decoder = if (bounds.outHeight > 4096 && bounds.outHeight > bounds.outWidth * 3)
                runCatching { android.graphics.BitmapRegionDecoder.newInstance(page.path, false) }.getOrNull() else null
            if (decoder == null) {
                check(page.renameTo(pageFile(staging, output++)))
                continue
            }
            try {
                for (y in 0 until decoder.height step 2048) {
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    val region = android.graphics.Rect(0, y, decoder.width, minOf(y + 2048, decoder.height))
                    val bitmap = checkNotNull(decoder.decodeRegion(region, null))
                    try {
                        pageFile(staging, output++).outputStream().use {
                            check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
                        }
                    } finally { bitmap.recycle() }
                }
            } finally { decoder.recycle() }
            check(page.delete())
        }
        for (i in 0 until output) check(pageFile(staging, i).renameTo(pageFile(dir, i)))
        staging.delete()
        return output
    }

    internal fun removeRead(c: Context, item: MangaItem, urls: List<String>, option: String) {
        if (!DownloadPolicy.enabled(c, option)) return
        val profile = dev.asfakul.yumeiro.profiles.Profiles.currentId(c)
        scope.launch {
            if (!DownloadPolicy.removable(c, dev.asfakul.yumeiro.library.LibraryCategories.Domain.MANGA,
                    "${item.providerId}|${item.url}")) return@launch
            urls.forEach { url ->
                if (profile == dev.asfakul.yumeiro.profiles.Profiles.currentId(c) &&
                    saved(c, item.providerId, url)?.mangaUrl == item.url) delete(c, item.providerId, url)
            }
        }
    }

    private fun pageFile(dir: File, i: Int) = File(dir, String.format(java.util.Locale.ROOT, "%04d.img", i))
    /** r55 item 27: the page files of a saved chapter in order (for the YTG Cloud .cbz); empty when not saved. */
    internal fun pageFiles(c: Context, providerId: String, chapterUrl: String): List<File> =
        folder(c, providerId, chapterUrl).takeIf { it.isDirectory }?.let { d -> generateSequence(0) { it + 1 }.map { pageFile(d, it) }.takeWhile { it.isFile }.toList() }.orEmpty()

    private fun read(dir: File): Saved? = runCatching {
        val o = JSONObject(File(dir, "meta.json").readText())
        Saved(o.getString("provider"), o.getString("manga"), o.optString("title"), o.getString("chapter"),
            o.optString("name"), o.getInt("pages"), o.optLong("bytes"), o.optLong("at"),
            // Saves from before MANGA-ORDER-1 have no number: read it from the name.
            if (o.has("number")) o.optDouble("number", -1.0).toFloat() else MangaChapterOrder.number(o.optString("name")))
            .takeIf { s -> (0 until s.pages).all { pageFile(dir, it).isFile } }
    }.getOrNull()

    fun saved(c: Context, providerId: String, chapterUrl: String): Saved? = folder(c, providerId, chapterUrl).takeIf { it.isDirectory }?.let(::read)

    /**
     * MANGA-ORDER-1: the saved chapters of one title, newest first by chapter number (the order the title page and
     * [MangaChapterNav] expect), never by download time. Reads the disk: call off the main thread.
     */
    fun chapters(c: Context, providerId: String, mangaUrl: String): List<MangaChapter> =
        MangaChapterOrder.newestFirst(list(c).filter { it.providerId == providerId && it.mangaUrl == mangaUrl }.map { it.chapter() })

    /** Every saved chapter, newest download first. */
    private data class Index(val profile: String, val revision: Int, val time: Long, val entries: List<Saved>)
    @Volatile private var index: Index? = null

    internal fun invalidateIndex() { index = null; _changes.update { it + 1 } }

    fun list(c: Context): List<Saved> {
        val profile = dev.asfakul.yumeiro.profiles.Profiles.currentId(c)
        val revision = _changes.value
        val now = android.os.SystemClock.elapsedRealtime()
        val hours = DownloadPolicy.prefs(c).getInt("hours", 0)
        index?.takeIf { it.profile == profile && it.revision == revision &&
            (hours == 0 || now - it.time < hours * 3600000L) }?.let { return it.entries }
        val entries = indexed(c, profile).map { it.second }.sortedByDescending { it.savedAt }
        index = Index(profile, revision, now, entries)
        return entries
    }

    private fun indexed(c: Context, profile: String): List<Pair<File, Saved>> =
        roots(c, profile).flatMap { root ->
            root.listFiles { file -> file.isDirectory && !file.name.endsWith(".part") }
                .orEmpty().mapNotNull { dir -> read(dir)?.let { dir to it } }
        }.distinctBy { (_, saved) -> saved.providerId to saved.chapterUrl }

    internal fun publishIndexed(c: Context, profile: String): Boolean {
        if (!DownloadPolicy.enabled(c, "cbz")) return true
        var success = true
        for ((dir, item) in indexed(c, profile)) {
            try {
                if (dev.asfakul.yumeiro.storage.SafDownloads.manga(c, profile, item.providerId, item.mangaTitle,
                        item.mangaUrl, item.chapterName, item.chapterUrl, (0 until item.pages).map { pageFile(dir, it) }) == null) {
                    success = false
                }
            } catch (failure: dev.asfakul.yumeiro.storage.SafDownloads.ReadingPublicationException) {
                Log.w(TAG, "Could not republish " + item.chapterUrl, failure)
                success = false
            }
        }
        return success
    }

    fun delete(c: Context, providerId: String, chapterUrl: String): Boolean {
        val key = folderName(providerId, chapterUrl)
        val dirs = roots(c, dev.asfakul.yumeiro.profiles.Profiles.currentId(c)).map { File(it, key) }
        val had = dirs.any { it.exists() }
        dirs.forEach { dir ->
            dir.deleteRecursively()
            File(dir.path + ".part").deleteRecursively()
        }
        if (had) _changes.value++
        return had
    }

    /** Downloads every page of [chapter] now (suspends until done); throws when a page fails. */
    suspend fun save(c: Context, provider: MangaProvider, item: MangaItem, chapter: MangaChapter): Saved =
        save(c, provider, item, chapter, dev.asfakul.yumeiro.profiles.Profiles.currentId(c), null)

    private suspend fun save(c: Context, provider: MangaProvider, item: MangaItem, chapter: MangaChapter, profile: String, task: Task?): Saved =
        withContext(Dispatchers.IO) {
        val key = folderName(provider.id, chapter.url)
        val dir = folder(c, provider.id, chapter.url, profile)
        read(dir)?.let { existing ->
            if (DownloadPolicy.enabled(c, "cbz")) dev.asfakul.yumeiro.storage.SafDownloads.manga(
                c, profile, provider.id, item.title, item.url, chapter.name, chapter.url,
                (0 until existing.pages).map { pageFile(dir, it) }, provider.name, provider.lang,
            )
            return@withContext existing
        }
        root(c, profile).mkdirs()
        if (root(c, profile).usableSpace in 1 until MIN_FREE_BYTES) error("Not enough free space on this device")
        val part = File(dir.path + ".part")
        part.deleteRecursively(); part.mkdirs()
        try {
            while (!DownloadPolicy.wifiAllowed(c)) kotlinx.coroutines.delay(3000)
            val refs = provider.pages(chapter.url)
            if (refs.isEmpty()) error("This chapter has no pages")
            var completed = 0
            task?.counts = 0 to refs.size
            task?.post(if (task.paused.value) AppNotifier.DownloadNotice.PAUSED else AppNotifier.DownloadNotice.RUNNING)
            for (batch in refs.indices.chunked(DownloadPolicy.prefs(c).getInt("pages", 3).coerceIn(1, 10))) {
                task?.paused?.first { !it }
                ensureActive()
                coroutineScope {
                    batch.map { index ->
                        async {
                            while (!DownloadPolicy.wifiAllowed(c)) kotlinx.coroutines.delay(3000)
                        val image = provider.image(refs[index])
                            pageFile(part, index).writeBytes(image.bytes)
                            }
                    }.awaitAll()
                }
                completed += batch.size
                task?.counts = completed to refs.size
                task?.post(if (task.paused.value) AppNotifier.DownloadNotice.PAUSED else AppNotifier.DownloadNotice.RUNNING)
                _progress.update { it + (key to completed.toFloat() / refs.size) }
            }
            task?.paused?.first { !it }
            val count = if (DownloadPolicy.enabled(c, "split")) splitPages(part, refs.size) else refs.size
            val bytes = (0 until count).sumOf { pageFile(part, it).length() }
            val saved = Saved(provider.id, item.url, item.title, chapter.url, chapter.name, count, bytes, System.currentTimeMillis(),
                MangaChapterOrder.numberOf(chapter))
            File(part, "meta.json").writeText(JSONObject().put("provider", saved.providerId).put("manga", saved.mangaUrl)
                .put("title", saved.mangaTitle).put("chapter", saved.chapterUrl).put("name", saved.chapterName)
                .put("pages", saved.pages).put("bytes", saved.bytes).put("at", saved.savedAt).put("number", saved.number.toDouble()).toString())
            dir.deleteRecursively()
            if (!part.renameTo(dir)) error("Couldn't save the chapter")
            _changes.update { it + 1 }
            if (DownloadPolicy.enabled(c, "cbz")) dev.asfakul.yumeiro.storage.SafDownloads.manga(
                c, profile, provider.id, item.title, item.url, chapter.name, chapter.url,
                (0 until count).map { pageFile(dir, it) }, provider.name, provider.lang,
            )
            // r73 item 52: a copy in the picked download folder (Manga/<title>/<chapter>.cbz); never fails the save.
            if (DownloadPolicy.enabled(c, "cbz")) runCatching { dev.asfakul.yumeiro.online.download.ReadingCopies.manga(c, saved) }
            saved
        } catch (t: Throwable) {
            part.deleteRecursively()
            throw t
        } finally {
            _progress.update { it - key }
        }
    }

    /** Queues [save] in the background, one chapter per source at a time; [onDone] gets null on success or the error. */
    fun enqueue(c: Context, provider: MangaProvider, item: MangaItem, chapter: MangaChapter, onDone: (Throwable?) -> Unit = {}) {
        val app = c.applicationContext
        val task = Task(app, dev.asfakul.yumeiro.profiles.Profiles.currentId(app), provider, item, chapter, onDone)
        if (android.os.Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(
                app, android.Manifest.permission.POST_NOTIFICATIONS,
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED) _notificationRequests.tryEmit(Unit)
        start(task)
    }

    private fun start(task: Task) = synchronized(jobs) {
        if (jobs[task.id]?.isActive == true) return@synchronized
        task.failed = false
        task.paused.value = false
        task.counts = 0 to 0
        tasks[task.id] = task
        _progress.update { it + (task.key to 0f) }
        jobs[task.id] = scope.launch {
            var error: Throwable? = null
            try {
                withSource(task) {
                    AppNotifier.clearMangaDownload(task.context, task.id)
                    task.post(AppNotifier.DownloadNotice.RUNNING)
                    val artwork = launch {
                        task.artwork = AppNotifier.mangaDownloadArtwork(task.context, task.provider.id, task.item.cover)
                    }
                    try {
                        task.paused.first { !it }
                        save(task.context, task.provider, task.item, task.chapter, task.profile, task)
                    } finally {
                        artwork.cancel()
                    }
                    task.post(AppNotifier.DownloadNotice.DONE)
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                synchronized(jobs) {
                    if (tasks[task.id] === task) AppNotifier.clearMangaDownload(task.context, task.id)
                }
                throw cancelled
            } catch (failure: Exception) {
                error = failure
                task.failed = true
                Log.w(TAG, "save", failure)
                task.post(AppNotifier.DownloadNotice.FAILED, failure.localizedMessage)
            } finally {
                synchronized(jobs) {
                    if (tasks[task.id] === task) {
                        jobs.remove(task.id)
                        if (!task.failed) tasks.remove(task.id)
                    }
                }
                _progress.update { it - task.key }
            }
            withContext(Dispatchers.Main) { task.done(error) }
        }
    }

    internal fun notificationAction(context: Context, id: String, action: String) {
        val task = synchronized(jobs) { tasks[id] } ?: return
        if (task.profile != dev.asfakul.yumeiro.profiles.Profiles.currentId(context)) return
        when (action) {
            dev.asfakul.yumeiro.notify.MangaDownloadReceiver.PAUSE -> if (!task.failed) {
                task.paused.value = true
                task.post(AppNotifier.DownloadNotice.PAUSED)
            }
            dev.asfakul.yumeiro.notify.MangaDownloadReceiver.RESUME -> if (!task.failed) {
                task.paused.value = false
                task.post(AppNotifier.DownloadNotice.RUNNING)
            }
            dev.asfakul.yumeiro.notify.MangaDownloadReceiver.RETRY -> if (task.failed) start(task)
        }
    }

    internal fun queuedTitle(context: Context, key: String): MangaItem? {
        val profile = dev.asfakul.yumeiro.profiles.Profiles.currentId(context)
        return synchronized(jobs) {
            tasks.values.firstOrNull { it.profile == profile && "${it.item.providerId}|${it.item.url}" == key }?.item
        }
    }

    fun cancel(providerId: String, chapterUrl: String) {
        val key = folderName(providerId, chapterUrl)
        synchronized(jobs) {
            tasks.values.filter { it.key == key }.forEach { task ->
                tasks.remove(task.id)
                jobs.remove(task.id)?.cancel()
                AppNotifier.clearMangaDownload(task.context, task.id)
            }
        }
        _progress.update { it - key }
    }

    /** Reads a saved chapter from disk; works with the source removed and with no connection. */
    fun provider(c: Context, providerId: String, chapterUrl: String, fallbackName: String): MangaProvider? {
        val dir = folder(c, providerId, chapterUrl)
        val s = read(dir) ?: return null
        return object : MangaProvider {
            override val id = providerId
            override val name = fallbackName
            override val lang = ""
            override val ecosystem = "offline"
            override val nsfw = false
            override val supportsLatest = false
            override val baseUrl: String? = null
            override suspend fun popular(page: Int) = MangaListPage(emptyList(), false)
            override suspend fun latest(page: Int) = MangaListPage(emptyList(), false)
            override suspend fun search(query: String, page: Int) = MangaListPage(emptyList(), false)
            override suspend fun details(url: String) = MangaDetails(providerId, s.mangaUrl, s.mangaTitle, null)
            // MANGA-ORDER-1: every saved chapter of the title, so Previous / Next work offline.
            override suspend fun chapters(url: String) = withContext(Dispatchers.IO) { chapters(c, providerId, s.mangaUrl) }.ifEmpty { listOf(s.chapter()) }
            override suspend fun pages(chapterUrl: String) = (0 until s.pages).map { MangaPageRef(it, "offline:${dir.name}/$it", null) }
            override suspend fun image(page: MangaPageRef) = withContext(Dispatchers.IO) { MangaImage(pageFile(dir, page.index).readBytes(), null) }
        }
    }
}
