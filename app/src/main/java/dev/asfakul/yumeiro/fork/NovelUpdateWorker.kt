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
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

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
            val order = (if (repair) saved else UpdateOptions.skipNovels(ctx, saved, ::known))
                .sortedBy { seen.optJSONObject(it.key)?.optLong("at") ?: 0L }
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
            try {
                // Like manga: up to 5 plugins at the same time, the titles of one plugin one after another.
                val gate = Semaphore(PARALLEL_SOURCES)
                coroutineScope {
                    order.groupBy { it.pluginId }.values.map { group ->
                        async { gate.withPermit { checkSource(ctx, group, seen, seenLock, file, progress, complete) } }
                    }.awaitAll()
                }
            } finally {
                log(UpdateLog.endLine((System.currentTimeMillis() - started) / 1000, order.size, okCount.get(), errCount.get(), 0, freshCount.get()) +
                    (if (isStopped) " · detenida: " + UpdateLog.stopReason(runCatching { stopReason }.getOrDefault(-1)) else "") + (if (UpdateProgress.cancelRequested) " · cancelada" else ""))
                progress.end(showSummary = !isStopped)
            }
            if (complete.get() && !isStopped && !UpdateProgress.cancelRequested) NewsHistory.checkedNovels(ctx)
            Result.success()
        }
    }

    /** The titles of one plugin. After [GIVE_UP_AFTER] failures in a row the rest of that plugin is skipped. */
    private suspend fun checkSource(
        ctx: Context, group: List<NovelLibrary.Entry>, seen: JSONObject, seenLock: Any, file: java.io.File,
        progress: UpdateProgress.Run, complete: AtomicBoolean,
    ) {
        var streak = 0
        var lastMessage = ""
        for (entry in group) {
            if (isStopped || UpdateProgress.cancelRequested) { complete.set(false); break }
            progress.checking(entry.name)
            try {
                if (streak >= GIVE_UP_AFTER) { fail(ctx, entry, lastMessage); continue }
                val all = withTimeoutOrNull(60_000) { latestChapters(ctx, entry.pluginId, entry.path) }
                if (all == null) { streak++; lastMessage = "La fuente no respondió a tiempo"; fail(ctx, entry, lastMessage); continue }
                if (all.isEmpty()) { fail(ctx, entry, "La fuente no devolvió capítulos"); continue }
                streak = 0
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
                        notify(ctx, entry, fresh)
                        if (UpdateOptions.Opt.AUTO_DOWNLOAD.get(ctx)) download(ctx, entry, fresh)
                    }
                }
                val now = JSONObject().put("at", System.currentTimeMillis())
                    .put("paths", JSONArray((oldPaths + all.map { it.path }).toList()))
                synchronized(seenLock) {
                    seen.put(entry.key, now)
                    SafeJsonFile.write(file, seen.toString())
                }
                log("OK · ${entry.name} [${NovelSources.plugin(entry.pluginId)?.name ?: entry.pluginId}] · ${all.size} capítulos" +
                    (if (first) " · primera revisión (se guarda como punto de partida)" else " · $freshFound nuevos"))
            } catch (e: kotlinx.coroutines.CancellationException) {
                // forkbycarl UPD-FIX: a cancel from inside the source only fails that title, not the whole run.
                if (!kotlinx.coroutines.currentCoroutineContext().isActive) throw e
                Log.w(TAG, "check cancelled inside the source", e)
            } catch (e: Throwable) {
                Log.w(TAG, "check failed: ${entry.name}", e)
                streak++
                lastMessage = e.message ?: e.javaClass.simpleName
                fail(ctx, entry, lastMessage)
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

    private fun notify(ctx: Context, entry: NovelLibrary.Entry, fresh: List<NovelChapter>) {
        val target = fresh.lastOrNull() ?: return
        val names = fresh.map { it.name }
        val shown = names.take(4).joinToString(", ") + if (names.size > 4) " y ${names.size - 4} más" else ""
        AppNotifier.post(
            ctx,
            Inbox.Item(
                id = "novel-${entry.key.hashCode()}-${fresh.map { it.path }.hashCode()}",
                kind = Inbox.Kind.EPISODE,
                title = entry.name + if (fresh.size == 1) ": capítulo nuevo" else ": ${fresh.size} capítulos nuevos",
                body = shown,
                at = System.currentTimeMillis(),
                link = NewsHistory.actionForEntry("n|${entry.key}|${target.path}"),
                imageUrl = entry.cover,
            ),
            notificationId = 0x8000 + (entry.key.hashCode() and 0xfff),
        )
    }
}
