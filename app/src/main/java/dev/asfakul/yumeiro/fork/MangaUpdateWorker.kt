/*
 * Yumeiro — Copyright (C) 2026 siamform
 * forkbycarl changes (2026-12-12): periodic manga library update.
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
import dev.asfakul.yumeiro.notify.AppNotifier
import dev.asfakul.yumeiro.notify.Inbox
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.manga.MangaChapter
import dev.asfakul.yumeiro.sources.manga.MangaItem
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.sources.manga.MangaOffline
import dev.asfakul.yumeiro.sources.manga.MangaProvider
import dev.asfakul.yumeiro.sources.manga.MangaScanlators
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

/** Interval chosen by the user, shared by manga and anime. 0 = never. */
object UpdateInterval {
    private const val PREFS = "fork_updates"
    private const val KEY = "hours"
    val options = listOf(6, 12, 24, 0)

    fun get(c: Context): Int = c.getSharedPreferences(PREFS, 0).getInt(KEY, 12)
    fun set(c: Context, hours: Int) { c.getSharedPreferences(PREFS, 0).edit().putInt(KEY, hours).apply() }
    fun label(hours: Int) = if (hours == 0) "Nunca" else "Cada $hours h"
}

class MangaUpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    // forkbycarl UPD-LOG: what this run really did (written to update_logs/manga.log).
    private val okCount = java.util.concurrent.atomic.AtomicInteger()
    private val errCount = java.util.concurrent.atomic.AtomicInteger()
    private val skipCount = java.util.concurrent.atomic.AtomicInteger()
    private val freshCount = java.util.concurrent.atomic.AtomicInteger()
    private fun log(text: String) = UpdateLog.line(applicationContext, UpdateLog.MANGA, text)

    companion object {
        private const val WORK = "fork_manga_update"
        private const val TAG = "MangaUpdate"
        private const val KIND = "manga"
        private val running = Mutex()
        private const val PARALLEL_SOURCES = 5
        private const val PER_SOURCE_PARALLEL = 2
        private const val GIVE_UP_AFTER = 3
        private const val TIMEOUT_MS = 30_000L
        private const val RECENT_MS = 7L * 24 * 60 * 60 * 1000
        private const val RECENT_PER_TITLE = 5

        /** Called from BackgroundWork.apply so it follows the Background and Wi-Fi only switches. */
        fun schedule(context: Context, constraints: Constraints, enabled: Boolean) {
            val wm = WorkManager.getInstance(context.applicationContext)
            val hours = UpdateInterval.get(context)
            if (!enabled || hours == 0) { wm.cancelUniqueWork(WORK); return }
            wm.enqueueUniquePeriodicWork(
                WORK, ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<MangaUpdateWorker>(hours.toLong(), TimeUnit.HOURS)
                    // forkbycarl UPD-2: the first automatic check comes after the chosen hours, not right after
                    // installing or opening the app (a new periodic job used to run at once).
                    .setInitialDelay(hours.toLong(), TimeUnit.HOURS)
                    .setConstraints(UpdateOptions.restrict(context, constraints)).build(),
            )
        }

        /** Only these titles (the category open in Lectura). */
        fun runOnly(context: Context, keys: Set<String>) {
            context.getSharedPreferences("fork_only", Context.MODE_PRIVATE).edit().putStringSet("keys", keys).apply()
            val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                "${WORK}_category", ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<MangaUpdateWorker>().setConstraints(network)
                    .setInputData(androidx.work.Data.Builder().putBoolean("only", true).putBoolean("manual", true).build()).build(),
            )
        }

        fun runNow(context: Context) {
            val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                "${WORK}_now", UpdateWork.nowPolicy(),
                OneTimeWorkRequestBuilder<MangaUpdateWorker>().setConstraints(network)
                    .setInputData(androidx.work.Data.Builder().putBoolean("manual", true).build()).build(),
            )
        }
    }

    override suspend fun doWork(): Result {
        UpdateProgress.goForeground(this)
        log("--- tarea iniciada (${if (inputData.getBoolean("manual", false)) "manual" else "automática"}, intento ${runAttemptCount + 1})" +
            if (running.isLocked) " · espera a que termine otra actualización de manga" else "")
        return check()
    }

    private suspend fun check(): Result = running.withLock {
        val ctx = applicationContext
        MangaLibrary.load(ctx)
        val all = MangaLibrary.entries.value.filter { it.saved }
        val only = if (inputData.getBoolean("only", false)) {
            ctx.getSharedPreferences("fork_only", Context.MODE_PRIVATE).getStringSet("keys", emptySet()).orEmpty()
        } else null
        val repair = inputData.getBoolean("repair", false)
        val repairIds = if (repair) UpdateRepair.ids(ctx, KIND) else emptySet()
        val selected = when {
            repair -> all.filter { it.key in repairIds }
            only != null -> all.filter { it.key in only }
            else -> all
        }
        val saved = when {
            repair -> selected
            only != null -> selected
            else -> UpdateFilter.manga(ctx, selected)
        }
        val manual = inputData.getBoolean("manual", false)
        val started = System.currentTimeMillis()
        if (only == null && saved.size != all.size) log("CATEGORÍAS · " + runCatching { UpdateFilter.mangaReport(ctx, all) }.getOrElse { it.javaClass.simpleName })
        if (saved.isEmpty()) {
            log(UpdateLog.startLine(UpdateLog.trigger(manual, only != null), all.size, saved.size, 0))
            log("=== FIN · nada que revisar (todas las obras están en categorías excluidas)")
            NewsHistory.checked(ctx, anime = false)
            if (manual) UpdateProgress.start(ctx, 0, manual = true, category = KIND).end()
            return@withLock Result.success()
        }
        SourceReady.clearLegacy(ctx, KIND)

        val file = dev.asfakul.yumeiro.profiles.Profiles.file(ctx, "manga/fork_seen.json")
        file.parentFile?.mkdirs()
        val seen = runCatching { JSONObject(file.readText()) }.getOrElse { JSONObject() }
        val filtered = if (repair) saved else UpdateOptions.skipManga(
            ctx,
            saved,
            known = { strings(seen.optJSONObject(it.key)?.optJSONArray("urls")) },
            datesOf = { ChapterCalendar.datesOf(seen.optJSONObject(it.key)) },
        )
        val prioritizeRecent = UpdateOptions.Opt.PRIORITIZE_RECENT.get(ctx)
        val order = if (prioritizeRecent) {
            filtered.sortedWith(
                compareByDescending<MangaLibrary.Entry> { it.updatedAt }
                    .thenBy { seen.optJSONObject(it.key)?.optLong("at") ?: 0L }
            )
        } else {
            filtered.sortedBy { seen.optJSONObject(it.key)?.optLong("at") ?: 0L }
        }
        log(UpdateLog.startLine(UpdateLog.trigger(manual, only != null), all.size, saved.size, order.size))
        if (order.isEmpty()) {
            log("=== FIN · nada que revisar (las opciones «Omitir» dejaron fuera todas las obras)")
            if (manual) UpdateProgress.start(ctx, 0, manual = true, category = KIND).end()
            if (!isStopped) NewsHistory.checked(ctx, anime = false)
            return@withLock Result.success()
        }

        val progress = UpdateProgress.start(
            ctx, order.size, manual = manual, initialTitle = "Preparando fuentes…", category = KIND,
        )
        val pending = AtomicBoolean(false)
        val seenLock = Any()
        val pendingNotifications = java.util.concurrent.CopyOnWriteArrayList<Pair<MangaLibrary.Entry, List<MangaChapter>>>()
        var retryPending = false
        try {
            // Starts the source bridges (Mihon, Aniyomi, JS...) and waits for them: up to 2 minutes, less when they are all there.
            SourceReady.await(ctx) { order.any { SourceHub.manga(it.providerId) == null } }
            // Category by category (in the user's category order, never excluded ones), running up to PARALLEL_SOURCES
            // titles at once and up to PER_SOURCE_PARALLEL per source so large extensions don't bottleneck the run.
            val gate = Semaphore(PARALLEL_SOURCES)
            val sourceGates = java.util.concurrent.ConcurrentHashMap<String, Semaphore>()
            val streaks = java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.atomic.AtomicInteger>()
            val lastMessages = java.util.concurrent.ConcurrentHashMap<String, String>()
            val batches = byCategory(ctx, order)
            for ((catLabel, group) in batches) {
                if (isStopped || UpdateProgress.cancelRequested) {
                    log("CORTE · ${if (isStopped) "Android detuvo la tarea" else "cancelada"} antes de categoría «$catLabel»")
                    break
                }
                if (batches.size > 1) log("CATEGORÍA · «$catLabel» (${group.size} obras)")
                coroutineScope {
                    group.map { entry ->
                        async {
                            val srcGate = sourceGates.getOrPut(entry.providerId) { Semaphore(PER_SOURCE_PARALLEL) }
                            try {
                                gate.withPermit {
                                    srcGate.withPermit {
                                        checkEntry(ctx, entry, seen, seenLock, file, progress, pending, pendingNotifications, streaks, lastMessages)
                                    }
                                }
                            } catch (e: Throwable) {
                                val alive = kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive ?: true
                                if (e is kotlinx.coroutines.CancellationException && !alive) throw e
                                log("FALLO · ${entry.title} [${entry.providerId}] · ${e.javaClass.name}: ${e.message.orEmpty().take(200)}")
                            }
                        }
                    }.awaitAll()
                }
            }
            if (okCount.get() + errCount.get() + skipCount.get() == 0 && !isStopped && !UpdateProgress.cancelRequested) {
                log("AVISO · terminó sin revisar ninguna obra de las ${order.size} previstas: mira las líneas FALLO de arriba")
            }
            // The whole library, not only the titles checked: excluded categories also get their broken covers back.
            healCovers(ctx, all)
            // UPD-1: a manual run never ends in retry (it blocked the next "update now"); its missing sources are listed.
            retryPending = pending.get() && !isStopped && runAttemptCount < 2 && !inputData.getBoolean("manual", false)
        } catch (e: Throwable) {
            log("FALLO · ${e.javaClass.name}: ${e.message.orEmpty().take(200)} @ ${e.stackTrace.take(4).joinToString(" < ")}")
            if (e is kotlinx.coroutines.CancellationException && isStopped) throw e
        } finally {
            log(UpdateLog.endLine((System.currentTimeMillis() - started) / 1000, order.size, okCount.get(), errCount.get(), skipCount.get(), freshCount.get()) +
                (if (isStopped) " · detenida: " + UpdateLog.stopReason(runCatching { stopReason }.getOrDefault(-1)) else "") + (if (UpdateProgress.cancelRequested) " · cancelada" else "") +
                (if (retryPending) " · se reintentará cuando carguen las fuentes" else ""))
            progress.end(showSummary = !retryPending && !isStopped)
        }
        if (!isStopped && !UpdateProgress.cancelRequested) {
            pendingNotifications.forEach { (entry, fresh) -> notify(ctx, entry, fresh) }
        }
        if (retryPending) return@withLock Result.retry()
        if (!isStopped && !UpdateProgress.cancelRequested) NewsHistory.checked(ctx, anime = false)
        Result.success()
    }

    /** Groups [order] by the user's manga categories (skipping excluded ones), each title checked at most once. */
    private fun byCategory(ctx: Context, order: List<MangaLibrary.Entry>): List<Pair<String, List<MangaLibrary.Entry>>> {
        dev.asfakul.yumeiro.library.LibraryCategories.Store.ensureLoaded(ctx, dev.asfakul.yumeiro.library.LibraryCategories.Domain.MANGA)
        val data = dev.asfakul.yumeiro.library.LibraryCategories.Store.state(dev.asfakul.yumeiro.library.LibraryCategories.Domain.MANGA).value
        val excluded = UpdateFilter.excluded(ctx, UpdateFilter.Kind.MANGA)
        val included = UpdateFilter.included(ctx, UpdateFilter.Kind.MANGA)
        val picked = HashSet<String>()
        val batches = ArrayList<Pair<String, List<MangaLibrary.Entry>>>()
        for (cat in data.categories) {
            if (cat.id in excluded) continue
            if (included.isNotEmpty() && cat.id !in included) continue
            val items = order.filter { it.key !in picked && cat.id in data.of("m:" + it.key) }
            if (items.isNotEmpty()) {
                items.forEach { picked.add(it.key) }
                batches += (cat.name ?: cat.id) to items
            }
        }
        val rest = order.filter { it.key !in picked }
        if (rest.isNotEmpty()) batches += "Sin categoría" to rest
        return batches
    }

    /** Checks one title. After [GIVE_UP_AFTER] non-404 failures in a row on its source, remaining titles of that source are skipped. */
    private suspend fun checkEntry(
        ctx: Context, entry: MangaLibrary.Entry, seen: JSONObject, seenLock: Any, file: File,
        progress: UpdateProgress.Run, pending: AtomicBoolean,
        pendingNotifications: MutableList<Pair<MangaLibrary.Entry, List<MangaChapter>>>,
        streaks: java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.atomic.AtomicInteger>,
        lastMessages: java.util.concurrent.ConcurrentHashMap<String, String>,
    ) {
        if (isStopped || UpdateProgress.cancelRequested) return
        val streak = streaks.getOrPut(entry.providerId) { java.util.concurrent.atomic.AtomicInteger() }
        try {
            progress.checking(entry.title)
            val provider = SourceHub.manga(entry.providerId)
            if (provider == null) {
                val why = SourceReady.why(entry.providerId)
                // Sources still loading are not the title's fault: no error, and the run is tried again.
                if (why.pending && runAttemptCount < 2 && !inputData.getBoolean("manual", false)) {
                    pending.set(true); progress.skip(); skipCount.incrementAndGet()
                    log("OMITIDO · ${entry.title} [${why.source}] · la fuente aún está cargando (se reintenta)")
                }
                else fail(ctx, entry, why.source, if (why.pending) "La fuente no terminó de cargar tras los reintentos" else why.message)
                return
            }
            if (streak.get() >= GIVE_UP_AFTER) {
                fail(ctx, entry, provider.name, lastMessages[entry.providerId] ?: "La fuente falló repetidamente")
                return
            }
            kotlinx.coroutines.delay(150)
            val all = withTimeoutOrNull(TIMEOUT_MS) {
                try {
                    provider.chapters(entry.url)
                } catch (e: Throwable) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    // Fallback like MangaScreens: refresh details/session first and retry chapters once.
                    runCatching { provider.details(entry.url) }
                    provider.chapters(entry.url)
                }
            }
            if (all == null) {
                streak.incrementAndGet()
                val msg = "La fuente no respondió a tiempo"
                lastMessages[entry.providerId] = msg
                fail(ctx, entry, provider.name, msg)
                return
            }
            if (all.isEmpty()) { fail(ctx, entry, provider.name, "La fuente no devolvió capítulos"); return }
            streak.set(0)
                UpdateFailures.clear(ctx, KIND, entry.key)
                progress.ok(); okCount.incrementAndGet()
                val meta = if (UpdateOptions.refreshMeta(ctx)) refreshMeta(ctx, provider, entry) else null
                val old = synchronized(seenLock) { seen.optJSONObject(entry.key) }
                    ?: UpdateBaseline.read(ctx, UpdateBaseline.MANGA, entry.key)
                val oldUrls = strings(old?.optJSONArray("urls"))
                val oldNumbers = strings(old?.optJSONArray("numbers"))
                // First check, or the source changed all its addresses: remember silently.
                val baseline = old == null || all.none { it.url in oldUrls }
                var freshFound = 0
                if (!baseline) {
                    val visible = MangaScanlators.filter(all, MangaScanlators.hidden(ctx, entry.providerId, entry.url))
                    val fresh = visible.filter {
                        it.url !in oldUrls && it.url !in entry.readChapters &&
                            (it.number < 0 || it.number.toString() !in oldNumbers)
                    }.distinctBy { if (it.number < 0) it.url else it.number.toString() }
                    freshFound = fresh.size
                    if (fresh.isNotEmpty()) {
                        freshCount.incrementAndGet()
                        NewsHistory.addChapters(ctx, entry, fresh)
                        pendingNotifications.add(entry to fresh)
                        if (UpdateOptions.Opt.AUTO_DOWNLOAD.get(ctx)) download(ctx, provider, entry, fresh)
                    }
                }
                // forkbycarl CACHE-ALL: the update renews the kept title page (chapters, and the details when it
                // refreshes them), so the page opens up to date with no reload. A title never opened gets its page on the
                // first open (no extra request per title here).
                runCatching {
                    val book = dev.asfakul.yumeiro.sources.manga.MangaOfflineBook
                    val kept = book.get(ctx, entry.providerId, entry.url)
                    val details = when {
                        meta != null -> book.merge(meta, kept?.details)
                        else -> kept?.details
                    }
                    if (details != null) {
                        val list = all.distinctBy { it.url }
                        book.save(ctx, details, list)
                        dev.asfakul.yumeiro.ui.screens.manga.MangaDetailMemory.put(entry.providerId, entry.url, details, list)
                    }
                }
                // Like the Chimahon list: whatever the source published this week and is unread shows up, even when the
                // title was already recorded. NewsHistory drops repeats. No alert for these.
                val since = System.currentTimeMillis() - RECENT_MS
                val recent = MangaScanlators.filter(all, MangaScanlators.hidden(ctx, entry.providerId, entry.url))
                    .filter { it.dateUpload >= since && it.url !in entry.readChapters }
                    .distinctBy { if (it.number < 0) it.url else it.number.toString() }
                    .sortedByDescending { it.dateUpload }
                    .take(RECENT_PER_TITLE)
                if (recent.isNotEmpty()) NewsHistory.addChapters(ctx, entry, recent, byUploadDate = true)
                val now = JSONObject()
                    .put("latest", all.maxOf { it.dateUpload })
                    .put("at", System.currentTimeMillis())
                    // The days chapters came out: the calendar guesses the next one from them.
                    .put("dates", JSONArray(all.map { it.dateUpload }.filter { it > 0 }.distinct().sortedDescending().take(30)))
                    .put("urls", JSONArray((oldUrls + all.map { it.url }).toList()))
                    .put("numbers", JSONArray((oldNumbers + all.filter { it.number >= 0 }.map { it.number.toString() }).toList()))
                synchronized(seenLock) {
                    seen.put(entry.key, now)
                    save(file, seen)
                }
                log("OK · ${entry.title} [${provider.name}] · ${all.size} capítulos" +
                    (if (baseline) " · primera revisión (se guarda como punto de partida)" else " · $freshFound nuevos"))
            } catch (e: kotlinx.coroutines.CancellationException) {
                // forkbycarl UPD-FIX: a timeout or cancel from inside the extension is that title's error, not the end
                // of the whole run (it used to cancel every source at once and the run ended in 0 s with 0 checked).
                if (!kotlinx.coroutines.currentCoroutineContext().isActive) throw e
                Log.w(TAG, "check cancelled inside the source: ${entry.title}", e)
                streak.incrementAndGet()
                val msg = "La fuente canceló la consulta (${e.javaClass.simpleName})"
                lastMessages[entry.providerId] = msg
                fail(ctx, entry, SourceHub.manga(entry.providerId)?.name ?: entry.providerId, msg)
            } catch (e: Throwable) {
                Log.w(TAG, "check failed: ${entry.title}", e)
                val msg = e.message ?: e.javaClass.simpleName
                // A 404 on a single title should not abort the remaining titles of the same source.
                if (!msg.contains("404")) {
                    streak.incrementAndGet()
                    lastMessages[entry.providerId] = msg
                }
                fail(ctx, entry, SourceHub.manga(entry.providerId)?.name ?: entry.providerId, msg)
            } finally {
                try {
                    synchronized(seenLock) {
                        val attempted = seen.optJSONObject(entry.key) ?: JSONObject()
                        seen.put(entry.key, attempted.put("at", System.currentTimeMillis()))
                        save(file, seen)
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "could not save update checkpoint for ${entry.title}", e)
                } finally {
                    progress.done()
                }
            }
    }

    /** A cover built by the extension with a missing server ("null/galleries/…") can never load. */
    private fun isBadCover(c: String?) = c != null && (c.startsWith("null/") || c.startsWith("undefined/"))

    /**
     * forkbycarl COVER-HEAL: titles added before the Json fix kept a stored cover like "null/galleries/ID/thumb.jpg"
     * (HTTP 404 forever). The title page is asked again for a good one; if the source still gives none and it is
     * NHentai, the cover is rebuilt on its public thumbnail server. Only the broken ones, at most 60 per run.
     */
    private suspend fun healCovers(ctx: Context, library: List<MangaLibrary.Entry>) {
        val bad = library.filter { isBadCover(it.cover) }
        if (bad.isEmpty()) return
        log("PORTADAS · reparando ${bad.size} con dirección rota («null/…»)")
        var fixed = 0
        for (entry in bad.take(60)) {
            if (isStopped || UpdateProgress.cancelRequested) break
            val provider = SourceHub.manga(entry.providerId) ?: continue
            val details = withTimeoutOrNull(20_000) { runCatching { provider.details(entry.url) }.getOrNull() }
            val rescue = entry.cover?.takeIf { it.startsWith("null/galleries/") && provider.name.contains("nhentai", ignoreCase = true) }
                ?.let { "https://t.nhentai.net/" + it.removePrefix("null/") }
            val cover = details?.cover?.takeIf { it.isNotBlank() && !isBadCover(it) } ?: rescue
            if (cover == null) { log("PORTADA · sin arreglo · ${entry.title} [${provider.name}] · la fuente no da una portada válida"); continue }
            MangaLibrary.refreshMeta(ctx, entry.providerId, entry.url, null, cover)
            fixed++
            log("PORTADA · reparada · ${entry.title} [${provider.name}] → $cover")
        }
        if (fixed > 0) dev.asfakul.yumeiro.ui.image.CoverRetry.bump()
    }

    private fun fail(ctx: Context, entry: MangaLibrary.Entry, source: String, message: String) {
        errCount.incrementAndGet()
        log("ERROR · ${entry.title} [$source] · $message")
        UpdateFailures.add(ctx, KIND, entry.key, entry.title, source, message)
    }

    /** Queues the new chapters (oldest first) in the app's usual offline downloads. */
    private fun download(ctx: Context, provider: MangaProvider, entry: MangaLibrary.Entry, fresh: List<MangaChapter>) {
        val item = MangaItem(entry.providerId, entry.url, entry.title, entry.cover)
        fresh.sortedBy { it.number }.take(UpdateOptions.MAX_AUTO).forEach { MangaOffline.enqueue(ctx, provider, item, it) }
    }

    /** A new cover of the title, if the source has one (the title page is asked once per update). */
    private suspend fun refreshMeta(ctx: Context, provider: MangaProvider, entry: MangaLibrary.Entry): dev.asfakul.yumeiro.sources.manga.MangaDetails? {
        val details = withTimeoutOrNull(20_000) { runCatching { provider.details(entry.url) }.getOrNull() } ?: return null
        MangaLibrary.refreshMeta(ctx, entry.providerId, entry.url, null, details.cover)
        return details
    }

    private fun strings(a: JSONArray?): Set<String> =
        if (a == null) emptySet() else (0 until a.length()).mapTo(LinkedHashSet()) { a.getString(it) }

    private fun save(file: File, json: JSONObject) {
        val tmp = File(file.path + ".tmp")
        tmp.writeText(json.toString())
        if (!tmp.renameTo(file)) Log.w(TAG, "could not save ${file.name}")
    }

    private fun notify(ctx: Context, entry: MangaLibrary.Entry, fresh: List<MangaChapter>) {
        val target = fresh.maxByOrNull { it.number } ?: return
        val names = fresh.sortedBy { it.number }.map {
            if (it.number < 0) it.name else "Cap. " + it.number.toString().removeSuffix(".0")
        }
        val shown = names.take(8).joinToString(", ") + if (names.size > 8) " y ${names.size - 8} más" else ""
        AppNotifier.post(
            ctx,
            Inbox.Item(
                id = "manga-${entry.key.hashCode()}-${fresh.map { it.url }.hashCode()}",
                kind = Inbox.Kind.EPISODE,
                title = entry.title + if (fresh.size == 1) ": capítulo nuevo" else ": ${fresh.size} capítulos nuevos",
                body = shown,
                at = System.currentTimeMillis(),
                link = NewsHistory.actionForEntry("m|${entry.key}|${target.url}"),
                imageUrl = entry.cover,
            ),
            notificationId = 0x7000 + (entry.key.hashCode() and 0xfff),
        )
    }
}
