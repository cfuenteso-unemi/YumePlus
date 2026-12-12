/*
 * Yumeiro — Copyright (C) 2026 siamform
 * forkbycarl changes (2026-12-12): periodic update of saved novels (LNReader and other novel sources).
 * Licensed under the GNU General Public License v3.0 or later.
 */
package dev.asfakul.yumeiro.fork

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
import dev.asfakul.yumeiro.sources.novel.NovelSources
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

class NovelUpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    companion object {
        private const val WORK = "fork_novel_update"
        private const val TAG = "NovelUpdate"
        private val running = Mutex()

        /** Same interval and switches as manga. */
        fun schedule(context: Context, constraints: Constraints, enabled: Boolean) {
            val wm = WorkManager.getInstance(context.applicationContext)
            val hours = UpdateInterval.get(context)
            if (!enabled || hours == 0) { wm.cancelUniqueWork(WORK); return }
            wm.enqueueUniquePeriodicWork(
                WORK, ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<NovelUpdateWorker>(hours.toLong(), TimeUnit.HOURS)
                    .setConstraints(constraints).build(),
            )
        }

        fun runNow(context: Context) {
            val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                "${WORK}_now", ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<NovelUpdateWorker>().setConstraints(network).build(),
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
        running.withLock {
            val ctx = applicationContext
            NovelLibrary.ensureLoaded(ctx)
            val saved = NovelLibrary.saved()
            if (saved.isEmpty()) {
                NewsHistory.checkedNovels(ctx)
                return@withLock Result.success()
            }
            runCatching { NovelSources.ensureLoaded(ctx) }

            val file = dev.asfakul.yumeiro.profiles.Profiles.file(ctx, "novel/fork_seen.json")
            val seen = SafeJsonFile.read(file) { JSONObject(it) }.value ?: JSONObject()
            // The titles checked longest ago go first, so a run Android cuts short doesn't starve the rest.
            for (entry in saved.sortedBy { seen.optJSONObject(it.key)?.optLong("at") ?: 0L }) {
                if (isStopped) break
                try {
                    val all = withTimeoutOrNull(60_000) { latestChapters(ctx, entry.pluginId, entry.path) } ?: continue
                    if (all.isEmpty()) continue
                    val old = seen.optJSONObject(entry.key)?.optJSONArray("paths")
                    val oldPaths = if (old == null) emptySet() else (0 until old.length()).mapTo(LinkedHashSet()) { old.getString(it) }
                    // First check, or the source changed all its addresses: remember silently.
                    if (all.any { it.path in oldPaths }) {
                        val fresh = all.filter { it.path !in oldPaths && it.path !in entry.readChapters }
                        if (fresh.isNotEmpty()) {
                            NewsHistory.addNovelChapters(ctx, entry, fresh)
                            notify(ctx, entry, fresh)
                        }
                    }
                    seen.put(
                        entry.key,
                        JSONObject().put("at", System.currentTimeMillis())
                            .put("paths", JSONArray((oldPaths + all.map { it.path }).toList())),
                    )
                    SafeJsonFile.write(file, seen.toString())
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "check failed: ${entry.name}", e)
                }
            }
            if (!isStopped) NewsHistory.checkedNovels(ctx)
            Result.success()
        }
    }

    private fun notify(ctx: Context, entry: NovelLibrary.Entry, fresh: List<NovelChapter>) {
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
            ),
            notificationId = 0x8000 + (entry.key.hashCode() and 0xfff),
        )
    }
}
