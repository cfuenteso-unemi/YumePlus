/*
 * Yumeiro — Copyright (C) 2026 siamform
 * forkbycarl changes (2026-12-12): periodic update of saved novels (LNReader and other novel sources).
 * Licensed under the GNU General Public License v3.0 or later.
 */
package dev.asfakul.yumeiro.fork

import kotlinx.coroutines.isActive
import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.asfakul.yumeiro.data.SafeJsonFile
import dev.asfakul.yumeiro.notify.AppNotifier
import dev.asfakul.yumeiro.notify.Inbox
import dev.asfakul.yumeiro.sources.novel.NovelChapter
import dev.asfakul.yumeiro.sources.novel.NovelLibrary
import dev.asfakul.yumeiro.sources.novel.NovelOffline
import dev.asfakul.yumeiro.sources.novel.NovelSources
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private val NOVEL_RELEASE_RELATIVE = Regex("""^(\d+)\s+(seconds?|minutes?|hours?|days?|weeks?|months?|years?)\s+ago$""", RegexOption.IGNORE_CASE)
private val NOVEL_RELEASE_FORMATS = listOf(
    "yyyy-MM-dd'T'HH:mm:ss.SSSXXX", "yyyy-MM-dd'T'HH:mm:ssXXX", "yyyy-MM-dd'T'HH:mm:ss.SSSX",
    "yyyy-MM-dd'T'HH:mm:ssX", "yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd",
    "MMM d, yyyy", "d MMM yyyy", "MMMM d, yyyy", "d/M/yyyy",
)

internal fun novelReleaseTimestamp(raw: String?, now: Long = System.currentTimeMillis()): Long? {
    val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    text.toLongOrNull()?.takeIf { it > 0L }?.let { return if (it < 100_000_000_000L) it * 1000 else it }
    when (text.lowercase()) {
        "just now", "today" -> return now
        "yesterday" -> return now - TimeUnit.DAYS.toMillis(1)
    }
    val relative = NOVEL_RELEASE_RELATIVE.matchEntire(text)
    if (relative != null) {
        val amount = relative.groupValues[1].toLongOrNull()?.coerceAtMost(365_000L) ?: return null
        val unit = relative.groupValues[2].lowercase()
        val millis = when {
            unit.startsWith("second") -> 1_000L
            unit.startsWith("minute") -> TimeUnit.MINUTES.toMillis(1)
            unit.startsWith("hour") -> TimeUnit.HOURS.toMillis(1)
            unit.startsWith("day") -> TimeUnit.DAYS.toMillis(1)
            unit.startsWith("week") -> TimeUnit.DAYS.toMillis(7)
            unit.startsWith("month") -> TimeUnit.DAYS.toMillis(30)
            else -> TimeUnit.DAYS.toMillis(365)
        }
        return now - amount * millis
    }
    return NOVEL_RELEASE_FORMATS.firstNotNullOfOrNull { pattern ->
        runCatching {
            val parser = SimpleDateFormat(pattern, Locale.US).apply {
                isLenient = false
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val position = ParsePosition(0)
            parser.parse(text, position)?.time?.takeIf { position.index == text.length }
        }.getOrNull()
    }
}

class NovelUpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    // forkbycarl UPD-LOG: what this run really did (written to update_logs/novel.log).
    private val okCount = java.util.concurrent.atomic.AtomicInteger()
    private val errCount = java.util.concurrent.atomic.AtomicInteger()
    private val freshCount = java.util.concurrent.atomic.AtomicInteger()
    private fun log(text: String) = UpdateLog.line(applicationContext, UpdateLog.NOVEL, text)

    companion object {
        private const val WORK = "fork_novel_update"
        private const val TAG = "NovelUpdate"
        private const val KIND = "novel"
        private val running = Mutex()
        private const val PARALLEL_SOURCES = 5
        private const val PER_SOURCE_PARALLEL = 2
        private const val GIVE_UP_AFTER = 3

        /** Same interval and switches as manga. */
        fun schedule(context: Context, constraints: Constraints, enabled: Boolean) {
            val wm = WorkManager.getInstance(context.applicationContext)
            val hours = UpdateInterval.get(context)
            if (!enabled || hours == 0) { wm.cancelUniqueWork(WORK); return }
            wm.enqueueUniquePeriodicWork(
                WORK, ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<NovelUpdateWorker>(hours.toLong(), TimeUnit.HOURS)
                    // forkbycarl UPD-2: the first automatic check comes after the chosen hours, not at once.
                    .setInitialDelay(hours.toLong(), TimeUnit.HOURS)
                    .setConstraints(UpdateOptions.restrict(context, constraints)).build(),
            )
        }

        fun runNow(context: Context) {
            val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                "${WORK}_now", UpdateWork.nowPolicy(),
                OneTimeWorkRequestBuilder<NovelUpdateWorker>().setConstraints(network)
                    .setInputData(androidx.work.Data.Builder().putBoolean("manual", true).build()).build(),
            )
        }

        /**
         * The title page's chapters, plus the last two pages of a list split in pages (new chapters land there).
         */
        suspend fun latestChapters(context: Context, pluginId: String, path: String): List<NovelChapter> {
            val d = NovelSources.details(context, pluginId, path)
            val extra = ((d.totalPages - 1)..d.totalPages).filter { it >= 2 }
                .flatMap { NovelSources.chapterPage(context, pluginId, path, it) }
            return (d.chapters + extra).distinctBy { it.path }
        }
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        UpdateProgress.goForeground(this@NovelUpdateWorker)
        running.withLock {
            val ctx = applicationContext
            NovelLibrary.ensureLoaded(ctx)
            val library = NovelLibrary.saved()
            LibraryHealer.pruneOrphanedFilterCategories(ctx)
            val repair = inputData.getBoolean("repair", false)
            val repairIds = if (repair) UpdateRepair.ids(ctx, KIND) else emptySet()
            val selected = if (repair) library.filter { it.key in repairIds } else library
            val saved = if (repair) selected else UpdateFilter.novels(ctx, selected)
            val manual = inputData.getBoolean("manual", false)
            val started = System.currentTimeMillis()
            if (saved.isEmpty()) {
                log(UpdateLog.startLine(UpdateLog.trigger(manual), library.size, 0, 0))
                log("=== FIN · nada que revisar (todas las novelas están en categorías excluidas)")
                NewsHistory.checkedNovels(ctx)
                if (manual) UpdateProgress.start(ctx, 0, manual = true, category = KIND).end()
                return@withLock Result.success()
            }
            runCatching { NovelSources.ensureLoaded(ctx) }
            SourceReady.clearLegacy(ctx, KIND)

            val file = dev.asfakul.yumeiro.profiles.Profiles.file(ctx, "novel/fork_seen.json")
            val seen = SafeJsonFile.read(file) { JSONObject(it) }.value ?: JSONObject()
            // The titles checked longest ago go first, so a run Android cuts short doesn't starve the rest.
            fun known(e: NovelLibrary.Entry): Set<String> {
                val a = seen.optJSONObject(e.key)?.optJSONArray("paths") ?: return emptySet()
                return (0 until a.length()).mapTo(LinkedHashSet()) { a.getString(it) }
            }
            val filtered = if (repair) saved else UpdateOptions.skipNovels(ctx, saved, ::known)
            val prioritizeRecent = UpdateOptions.Opt.PRIORITIZE_RECENT.get(ctx)
            val order = if (prioritizeRecent) {
                filtered.sortedWith(
                    compareByDescending<NovelLibrary.Entry> { it.readAt }
                        .thenBy { seen.optJSONObject(it.key)?.optLong("at") ?: 0L }
                )
            } else {
                filtered.sortedBy { seen.optJSONObject(it.key)?.optLong("at") ?: 0L }
            }
            log(UpdateLog.startLine(UpdateLog.trigger(manual), library.size, saved.size, order.size))
            if (order.isEmpty()) {
                log("=== FIN · nada que revisar (las opciones «Omitir» dejaron fuera todas las novelas)")
                if (manual) UpdateProgress.start(ctx, 0, manual = true, category = KIND).end()
                NewsHistory.checkedNovels(ctx)
                return@withLock Result.success()
            }
            val progress = UpdateProgress.start(
                ctx, order.size, manual = manual, initialTitle = "Preparando fuentes…", category = KIND,
            )
            val complete = AtomicBoolean(true)
            val seenLock = Any()
            val pendingNotifications = java.util.concurrent.CopyOnWriteArrayList<Pair<NovelLibrary.Entry, List<NovelChapter>>>()
            try {
                SourceReady.await(ctx) { false }
                val gate = Semaphore(PARALLEL_SOURCES)
                val sourceGates = java.util.concurrent.ConcurrentHashMap<String, Semaphore>()
                val streaks = java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.atomic.AtomicInteger>()
                val lastMessages = java.util.concurrent.ConcurrentHashMap<String, String>()
                val batches = byCategory(ctx, order)
                for ((catLabel, group) in batches) {
                    if (isStopped || UpdateProgress.cancelRequested) { complete.set(false); break }
                    if (batches.size > 1) log("CATEGORÍA · «$catLabel» (${group.size} obras)")
                    coroutineScope {
                        group.map { entry ->
                            async {
                                val srcGate = sourceGates.getOrPut(entry.pluginId) { Semaphore(PER_SOURCE_PARALLEL) }
                                gate.withPermit {
                                    srcGate.withPermit {
                                        checkEntry(ctx, entry, seen, seenLock, file, progress, complete, pendingNotifications, streaks, lastMessages)
                                    }
                                }
                            }
                        }.awaitAll()
                    }
                }
            } finally {
                log(UpdateLog.endLine((System.currentTimeMillis() - started) / 1000, order.size, okCount.get(), errCount.get(), 0, freshCount.get()) +
                    (if (isStopped) " · detenida: " + UpdateLog.stopReason(if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) runCatching { stopReason }.getOrDefault(-1) else -1) else "") + (if (UpdateProgress.cancelRequested) " · cancelada" else ""))
                progress.end(showSummary = !isStopped)
            }
            if (!isStopped && !UpdateProgress.cancelRequested) {
                coroutineScope {
                    pendingNotifications.chunked(4).forEach { batch ->
                        batch.map { (entry, fresh) -> async { notify(ctx, entry, fresh) } }.awaitAll()
                    }
                }
            }
            if (complete.get() && !isStopped && !UpdateProgress.cancelRequested) NewsHistory.checkedNovels(ctx)
            Result.success()
        }
    }

    /** Groups [order] by the user's novel categories (skipping excluded ones), each title checked at most once. */
    private fun byCategory(ctx: Context, order: List<NovelLibrary.Entry>): List<Pair<String, List<NovelLibrary.Entry>>> {
        dev.asfakul.yumeiro.library.LibraryCategories.Store.ensureLoaded(ctx, dev.asfakul.yumeiro.library.LibraryCategories.Domain.NOVEL)
        val data = dev.asfakul.yumeiro.library.LibraryCategories.Store.state(dev.asfakul.yumeiro.library.LibraryCategories.Domain.NOVEL).value
        val excluded = UpdateFilter.excluded(ctx, UpdateFilter.Kind.NOVEL)
        val included = UpdateFilter.included(ctx, UpdateFilter.Kind.NOVEL)
        val picked = HashSet<String>()
        val batches = ArrayList<Pair<String, List<NovelLibrary.Entry>>>()
        for (cat in data.categories) {
            if (cat.id in excluded) continue
            if (included.isNotEmpty() && cat.id !in included) continue
            val items = order.filter { it.key !in picked && cat.id in data.of("n:" + it.key) }
            if (items.isNotEmpty()) {
                items.forEach { picked.add(it.key) }
                batches += (cat.name ?: cat.id) to items
            }
        }
        val rest = order.filter { it.key !in picked }
        if (rest.isNotEmpty()) batches += "Sin categoría" to rest
        return batches
    }

    /** Checks one novel. After [GIVE_UP_AFTER] failures in a row on its plugin, remaining titles of that plugin are skipped. */
    private suspend fun checkEntry(
        ctx: Context, entry: NovelLibrary.Entry, seen: JSONObject, seenLock: Any, file: java.io.File,
        progress: UpdateProgress.Run, complete: AtomicBoolean,
        pendingNotifications: MutableList<Pair<NovelLibrary.Entry, List<NovelChapter>>>,
        streaks: java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.atomic.AtomicInteger>,
        lastMessages: java.util.concurrent.ConcurrentHashMap<String, String>,
    ) {
        if (isStopped || UpdateProgress.cancelRequested) { complete.set(false); return }
        val streak = streaks.getOrPut(entry.pluginId) { java.util.concurrent.atomic.AtomicInteger() }
        progress.checking(entry.name)
        try {
            if (streak.get() >= GIVE_UP_AFTER) {
                fail(ctx, entry, lastMessages[entry.pluginId] ?: "La fuente falló repetidamente")
                return
            }
            val all = UpdateGuard.limit(60_000) { latestChapters(ctx, entry.pluginId, entry.path) }
            if (all == null) {
                streak.incrementAndGet()
                val msg = "La fuente no respondió a tiempo"
                lastMessages[entry.pluginId] = msg
                fail(ctx, entry, msg)
                return
            }
            if (all.isEmpty()) { fail(ctx, entry, "La fuente no devolvió capítulos"); return }
            streak.set(0)
                UpdateFailures.clear(ctx, KIND, entry.key)
                progress.ok(); okCount.incrementAndGet()
                // forkbycarl CACHE-ALL: the update renews the kept novel page (latestChapters just loaded it), so it
                // opens up to date with no reload. Novels whose list is split in pages keep theirs (only the ends load here).
                NovelSources.cachedDetails(entry.pluginId, entry.path)?.takeIf { it.totalPages <= 1 }?.let { d ->
                    runCatching { dev.asfakul.yumeiro.sources.novel.NovelOffline.keepPage(ctx, d.copy(chapters = all)) }
                }
                // latestChapters just loaded the title page: its cover is in the cache, no new request.
                if (UpdateOptions.refreshMeta(ctx)) {
                    NovelSources.cachedDetails(entry.pluginId, entry.path)?.cover
                        ?.let { NovelLibrary.refreshCover(ctx, entry.pluginId, entry.path, it) }
                }
                val old = synchronized(seenLock) { seen.optJSONObject(entry.key)?.optJSONArray("paths") }
                    ?: UpdateBaseline.read(ctx, UpdateBaseline.NOVEL, entry.key)?.optJSONArray("paths")
                val oldPaths = if (old == null) emptySet() else (0 until old.length()).mapTo(LinkedHashSet()) { old.getString(it) }
                // First check, or the source changed all its addresses: remember silently.
                val first = !all.any { it.path in oldPaths }
                var freshFound = 0
                if (!first) {
                    val fresh = all.filter { it.path !in oldPaths && it.path !in entry.readChapters }
                    freshFound = fresh.size
                    if (fresh.isNotEmpty()) {
                        freshCount.incrementAndGet()
                        NewsHistory.addNovelChapters(ctx, entry, fresh)
                        pendingNotifications.add(entry to fresh)
                        if (UpdateOptions.Opt.AUTO_DOWNLOAD.get(ctx)) download(ctx, entry, fresh)
                    }
                }
                val checkedAt = System.currentTimeMillis()
                val previousLatest = synchronized(seenLock) { seen.optJSONObject(entry.key)?.optLong("latest") ?: 0L }
                val latestAt = all.mapNotNull { novelReleaseTimestamp(it.released, checkedAt) }.maxOrNull() ?: 0L
                val now = JSONObject().put("at", checkedAt).put("latest", maxOf(previousLatest, latestAt))
                    .put("paths", JSONArray((oldPaths + all.map { it.path }).toList()))
                synchronized(seenLock) {
                    seen.put(entry.key, now)
                    SafeJsonFile.write(file, seen.toString())
                }
                log("OK · ${entry.name} [${NovelSources.plugin(entry.pluginId)?.name ?: entry.pluginId}] · ${all.size} capítulos" +
                    (if (first) " · primera revisión (se guarda como punto de partida)" else " · $freshFound nuevos"))
            } catch (e: kotlinx.coroutines.CancellationException) {
                // A source cancellation is a failed title, not a successful completed check.
                if (!kotlinx.coroutines.currentCoroutineContext().isActive) throw e
                Log.w(TAG, "check cancelled inside the source", e)
                streak.incrementAndGet()
                val msg = "La fuente canceló la consulta (${e.javaClass.simpleName})"
                lastMessages[entry.pluginId] = msg
                complete.set(false)
                fail(ctx, entry, msg)
            } catch (e: Throwable) {
                Log.w(TAG, "check failed: ${entry.name}", e)
                streak.incrementAndGet()
                val msg = e.message ?: e.javaClass.simpleName
                lastMessages[entry.pluginId] = msg
                fail(ctx, entry, msg)
            } finally {
                try {
                    synchronized(seenLock) {
                        val attempted = seen.optJSONObject(entry.key) ?: JSONObject()
                        seen.put(entry.key, attempted.put("at", System.currentTimeMillis()))
                        SafeJsonFile.write(file, seen.toString())
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "could not save update checkpoint for ${entry.name}", e)
                } finally {
                    progress.done()
                }
            }
    }

    private fun fail(ctx: Context, entry: NovelLibrary.Entry, message: String) {
        errCount.incrementAndGet()
        log("ERROR · ${entry.name} [${NovelSources.plugin(entry.pluginId)?.name ?: entry.pluginId}] · $message")
        UpdateFailures.add(ctx, KIND, entry.key, entry.name, NovelSources.plugin(entry.pluginId)?.name ?: entry.pluginId, message)
    }

    /** Queues the new chapters (the title page was just loaded, so it is in the cache). */
    private fun download(ctx: Context, entry: NovelLibrary.Entry, fresh: List<NovelChapter>) {
        val details = NovelSources.cachedDetails(entry.pluginId, entry.path) ?: return
        val pick = fresh.take(UpdateOptions.MAX_AUTO)
        // A chapter from a later page of the list is not in the title page's answer.
        NovelOffline.enqueue(ctx, details.copy(chapters = (details.chapters + pick).distinctBy { it.path }), pick)
    }

    private suspend fun notify(ctx: Context, entry: NovelLibrary.Entry, fresh: List<NovelChapter>) {
        val target = fresh.lastOrNull() ?: return
        val cover = NovelSources.cachedDetails(entry.pluginId, entry.path)?.cover?.takeIf { it.isNotBlank() }
            ?: NovelLibrary.get(entry.pluginId, entry.path)?.cover?.takeIf { it.isNotBlank() }
            ?: entry.cover
        val names = fresh.map { it.name }
        val shown = names.take(4).joinToString(", ") + if (names.size > 4) " y ${names.size - 4} más" else ""
        AppNotifier.postChapter(
            ctx,
            Inbox.Item(
                id = "novel-${entry.key.hashCode()}-${fresh.map { it.path }.hashCode()}",
                kind = Inbox.Kind.EPISODE,
                title = entry.name + if (fresh.size == 1) ": capítulo nuevo" else ": ${fresh.size} capítulos nuevos",
                body = shown,
                at = System.currentTimeMillis(),
                link = NewsHistory.actionForEntry("n|${entry.key}|${target.path}"),
                imageUrl = cover,
            ),

            imageHeaders = dev.asfakul.yumeiro.sources.novel.NovelImageHeaders.of(entry.pluginId),
        )
    }
}
