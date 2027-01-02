/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Checks saved series (My List) a few times a day, and when Home opens, for new episodes. Every
 * series with status Watching / Plan to watch / On hold is checked (Home badges it); only titles
 * with their bell on also get a notification.
 */
class NewEpisodesWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    companion object {
        private const val TAG = "NewEpisodes"
        const val WORK = "new_episodes_check"

        fun schedule(context: Context) = dev.asfakul.yumeiro.notify.BackgroundWork.apply(context, ExistingPeriodicWorkPolicy.KEEP)

        private const val PREFS = "new_episodes"
        private const val KEY_LAST = "last_check_at"
        private const val FOREGROUND_GAP_MS = 30L * 60 * 1000

        /** Series worth checking: not movies, not finished or dropped. */
        fun due(all: List<OnlineBookmarks.Bookmark>): List<OnlineBookmarks.Bookmark> = all.filter {
            it.status != OnlineBookmarks.Status.COMPLETED && it.status != OnlineBookmarks.Status.DROPPED &&
                // F-09: a Favorite outside My List is not followed for episodes unless the user turned alerts on.
                (it.status != OnlineBookmarks.Status.NONE || it.notify) &&
                it.type?.contains("movie", true) != true
        }.sortedByDescending { it.status == OnlineBookmarks.Status.WATCHING }

        /**
         * Home is open: check followed series now if the last check is older than 30 minutes. This
         * also works when background checks are turned off, because the app is in use.
         */
        /** forkbycarl: once the held-back plugins load, check the series that had to be skipped. */
        fun checkDeferred(context: Context) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (!prefs.getBoolean("deferred", false)) return
            prefs.edit().putBoolean("deferred", false).apply()
            val network = androidx.work.Constraints.Builder().setRequiredNetworkType(androidx.work.NetworkType.CONNECTED).build()
            runCatching {
                androidx.work.WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                    "new_episodes_deferred", androidx.work.ExistingWorkPolicy.APPEND_OR_REPLACE,
                    androidx.work.OneTimeWorkRequestBuilder<NewEpisodesWorker>().setConstraints(network).build(),
                )
            }
        }

        /**
         * forkbycarl UPD-2: opening Home no longer starts an anime check by itself (it ran every 30 minutes, besides
         * the interval). Checks run when the person asks (Actualizar) or at the interval chosen in Ajustes.
         */
        @Suppress("UNUSED_PARAMETER")
        fun checkSoon(context: Context) = Unit

        /** forkbycarl: "check now" from Settings, without the 30-minute wait of [checkSoon]. */
        fun runNow(context: Context) {
            val k = androidx.work.Constraints.Builder().setRequiredNetworkType(androidx.work.NetworkType.CONNECTED).build()
            androidx.work.WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                "new_episodes_now", dev.asfakul.yumeiro.fork.UpdateWork.nowPolicy(),
                androidx.work.OneTimeWorkRequestBuilder<NewEpisodesWorker>().setConstraints(k)
                    .setInputData(androidx.work.Data.Builder().putBoolean("manual", true).build()).build(),
            )
        }

        /** Highest episode count across dub/sub groups. */
        fun episodeCount(detail: OnlineDetail): Int = detail.episodes.values.maxOfOrNull { it.size } ?: 0
    }

    /** Only used on Android 9-11 when a push wake-up runs this as expedited work. */
    override suspend fun getForegroundInfo(): androidx.work.ForegroundInfo = dev.asfakul.yumeiro.notify.PushWake.foregroundInfo(applicationContext)

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val ctx = applicationContext
        dev.asfakul.yumeiro.fork.UpdateProgress.goForeground(this@NewEpisodesWorker)
        OnlineBookmarks.ensureLoaded(ctx)
        // forkbycarl UPD-LOG: what this run really did (update_logs/anime.log).
        fun log(text: String) = dev.asfakul.yumeiro.fork.UpdateLog.line(ctx, dev.asfakul.yumeiro.fork.UpdateLog.ANIME, text)
        val manual = inputData.getBoolean("manual", false)
        val started = System.currentTimeMillis()
        val ok = java.util.concurrent.atomic.AtomicInteger(); val errors = java.util.concurrent.atomic.AtomicInteger()
        val skipped = java.util.concurrent.atomic.AtomicInteger(); val withNews = java.util.concurrent.atomic.AtomicInteger()
        fun fail(b: OnlineBookmarks.Bookmark, message: String) {
            errors.incrementAndGet(); log("ERROR · ${b.name} [${b.api}] · $message")
            dev.asfakul.yumeiro.fork.UpdateFailures.add(ctx, "anime", b.key, b.name, b.api, message)
        }
        dev.asfakul.yumeiro.fork.LibraryHealer.pruneOrphanedFilterCategories(ctx)
        val repair = inputData.getBoolean("repair", false)
        val repairIds = if (repair) dev.asfakul.yumeiro.fork.UpdateRepair.ids(ctx, "anime") else emptySet()
        val followed = if (repair) OnlineBookmarks.items.value.filter { it.key in repairIds } else due(OnlineBookmarks.items.value)
        val allowed = if (repair) followed else dev.asfakul.yumeiro.fork.UpdateFilter.anime(ctx, followed)
        // Every followed series is checked so Home can badge it; only titles with the bell on notify.
        val watch = if (repair) allowed else dev.asfakul.yumeiro.fork.UpdateOptions.skipAnime(ctx, allowed)
        log(dev.asfakul.yumeiro.fork.UpdateLog.startLine(dev.asfakul.yumeiro.fork.UpdateLog.trigger(manual), followed.size, allowed.size, watch.size) +
            " · (en Mi lista sin Completados, Abandonados ni películas: ${followed.size} de ${OnlineBookmarks.items.value.size})")
        if (watch.isEmpty()) {
            log("=== FIN · nada que revisar")
            dev.asfakul.yumeiro.fork.NewsHistory.checked(ctx, anime = true)
            if (manual) dev.asfakul.yumeiro.fork.UpdateProgress.start(ctx, 0, manual = true, category = "anime").end()
            return@withContext Result.success()
        }
        dev.asfakul.yumeiro.fork.SourceReady.clearLegacy(ctx, "anime")
        val pending = java.util.concurrent.atomic.AtomicBoolean(false)
        val gate = kotlinx.coroutines.sync.Semaphore(5)
        // forkbycarl: a source that failed 3 times in a row is skipped for the rest of this run.
        val streaks = java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.atomic.AtomicInteger>()
        val progress = dev.asfakul.yumeiro.fork.UpdateProgress.start(
            ctx, watch.size, manual = manual, initialTitle = "Preparando fuentes…", category = "anime",
        )
        var retryPending = false
        val found = try {
            // forkbycarl: starts the Aniyomi / Mihon bridges and waits for them (before, only CloudStream plugins loaded here).
            // 2.7.x: where Android allows it, the held-back plugins are loaded first with a short foreground job.
            loadHeldPlugins(ctx, watch)
            dev.asfakul.yumeiro.fork.SourceReady.await(ctx) { watch.any { ExtensionManager.provider(it.api) == null } }
            val results = kotlinx.coroutines.coroutineScope {
            watch.map { b ->
                async {
                    gate.withPermit {
                        if (isStopped || dev.asfakul.yumeiro.fork.UpdateProgress.cancelRequested) return@withPermit null
                        progress.checking(b.name)
                        try {
                            val api = ExtensionManager.provider(b.api)
                            // forkbycarl: WebView plugins (StreamPlay…) are held back with no screen open. Not an error.
                            if (api == null && BackgroundLoad.waiting.isNotEmpty()) {
                                // forkbycarl UPD-LOG: it was skipped in silence and counted as checked ("293 títulos, sin
                                // errores" in one second). Now it is counted apart and said in the summary and the log.
                                ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("deferred", true).apply()
                                dev.asfakul.yumeiro.fork.UpdateFailures.clear(ctx, "anime", b.key)
                                progress.skip(); skipped.incrementAndGet()
                                log("OMITIDO · ${b.name} [${b.api}] · la extensión aún no cargó (se revisa cuando cargue)")
                                return@withPermit null
                            }
                            if (api == null) {
                                val stillLoading = !dev.asfakul.yumeiro.fork.SourceReady.settled()
                                if (stillLoading && runAttemptCount < 2 && !manual) {
                                    pending.set(true); progress.skip(); skipped.incrementAndGet()
                                    log("OMITIDO · ${b.name} [${b.api}] · la fuente aún está cargando (se reintenta)")
                                }
                                else fail(b, if (stillLoading) "La fuente no terminó de cargar tras los reintentos" else "La fuente no está instalada o no se pudo cargar")
                                return@withPermit null
                            }
                            val streak = streaks.getOrPut(b.api) { java.util.concurrent.atomic.AtomicInteger() }
                            if (streak.get() >= 3) {
                                fail(b, "La fuente falló 3 veces seguidas; se omite el resto de esta fuente")
                                return@withPermit null
                            }
                            val detail = dev.asfakul.yumeiro.fork.UpdateGuard.limit(30_000) { runCatching { OnlineRepository.load(api, b.url, force = true) }.getOrNull() }
                            if (detail == null) {
                                streak.incrementAndGet()
                                fail(b, "La fuente no respondió o falló")
                                return@withPermit null
                            }
                            streak.set(0)
                            // Q12 (r52): a reminder for this title follows the next episode its source lists now.
                            dev.asfakul.yumeiro.online.upcoming.ReleaseReminders.fromSource(detail.name, detail.kind == OnlineKind.ANIME, detail.posterUrl, detail.nextAiring, java.time.ZoneId.systemDefault())
                                ?.let { r -> runCatching { dev.asfakul.yumeiro.online.upcoming.ReleaseReminders.noteSource(ctx, r) } }
                            if (dev.asfakul.yumeiro.fork.UpdateOptions.refreshMeta(ctx)) OnlineBookmarks.refreshPoster(ctx, b.api, b.url, detail.posterUrl, detail.posterHeaders)
                            if (detail.kind != OnlineKind.SERIES && detail.episodes.isEmpty()) {
                                ok.incrementAndGet(); progress.ok(); log("OK · ${b.name} [${b.api}] · sin lista de episodios (película o especial)")
                                return@withPermit null
                            }
                            // R16 (G5): an answer with no episodes says nothing about new ones.
                            if (episodeCount(detail) == 0) {
                                fail(b, "La fuente no devolvió episodios")
                                return@withPermit null
                            }
                            dev.asfakul.yumeiro.fork.UpdateFailures.clear(ctx, "anime", b.key)
                            val added = OnlineBookmarks.checked(ctx, b.api, b.url, episodeCount(detail))
                            ok.incrementAndGet(); progress.ok(); if (added > 0) withNews.incrementAndGet()
                            log("OK · ${b.name} [${b.api}] · ${episodeCount(detail)} episodios · $added nuevos")
                            // forkbycarl: history for the Novedades page, with or without the bell.
                            if (added > 0) {
                                dev.asfakul.yumeiro.fork.NewsHistory.addEpisodes(ctx, b, detail, added)
                                if (b.status == OnlineBookmarks.Status.WATCHING &&
                                    dev.asfakul.yumeiro.fork.UpdateOptions.Opt.AUTO_DOWNLOAD_ANIME.get(ctx)
                                ) {
                                    autoDownload(ctx, b, detail, added)
                                }
                        kotlinx.coroutines.withTimeoutOrNull(8000L) {
                            try {
                                dev.asfakul.yumeiro.online.meta.TitleFacts.load(ctx, detail)
                            } catch (cancel: kotlinx.coroutines.CancellationException) {
                                throw cancel
                            } catch (error: Exception) {
                                log("Metadatos · ${b.name} · ${error.javaClass.simpleName}")
                            }
                        }
                            }
                            if (added > 0) b to added else null
                        } finally {
                            progress.done()
                        }
                    }
                }
            }.awaitAll().filterNotNull()
            }
            retryPending = pending.get() && runAttemptCount < 2 && !isStopped && !manual
            results
        } finally {
            BackgroundLoad.checkInForeground = false
            log(dev.asfakul.yumeiro.fork.UpdateLog.endLine((System.currentTimeMillis() - started) / 1000, watch.size, ok.get(), errors.get(), skipped.get(), withNews.get()) +
                (if (isStopped) " · detenida: " + dev.asfakul.yumeiro.fork.UpdateLog.stopReason(runCatching { stopReason }.getOrDefault(-1)) else "") + (if (dev.asfakul.yumeiro.fork.UpdateProgress.cancelRequested) " · cancelada" else "") +
                (if (retryPending) " · se reintentará cuando carguen las fuentes" else ""))
            progress.end(showSummary = !retryPending && !isStopped)
        }
        val toNotify = found.filter { it.first.notify }
        if (toNotify.isNotEmpty()) notify(ctx, toNotify)
        if (retryPending) return@withContext Result.retry()
        if (!isStopped && !dev.asfakul.yumeiro.fork.UpdateProgress.cancelRequested) {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong(KEY_LAST, System.currentTimeMillis()).apply()
            dev.asfakul.yumeiro.fork.NewsHistory.checked(ctx, anime = true)
        }
        Result.success()
    }

    private fun autoDownload(ctx: Context, bookmark: OnlineBookmarks.Bookmark, detail: OnlineDetail, added: Int) {
        val preferredVersion = OnlineHistory.entry(bookmark.api, bookmark.url)?.version
        val selection = dev.asfakul.yumeiro.online.download.AutoEpisodeDownload.select(
            detail.versions,
            detail.episodes,
            preferredVersion,
            added,
            dev.asfakul.yumeiro.fork.UpdateOptions.MAX_AUTO,
        ) ?: run {
            Log.w(TAG, "Skipped automatic episode download: the preferred audio list isn't complete and numbered")
            return
        }
        dev.asfakul.yumeiro.online.download.DownloadSettings.init(ctx)
        dev.asfakul.yumeiro.online.download.OnlineDownloads.enqueueEpisodes(
            ctx,
            detail,
            selection.version,
            selection.episodes,
            maxHeight = dev.asfakul.yumeiro.online.download.DownloadSettings.quality.value,
        )
    }

    /**
     * r53 item 15 (original 2.7.x): in a process with no screen, plugins that build WebViews are held back, so their
     * followed titles were never checked. The check becomes a short foreground job and loads them first. When Android
     * refuses, those titles keep waiting for [checkDeferred] (forkbycarl), which runs once they load.
     */
    private suspend fun loadHeldPlugins(ctx: Context, watch: List<OnlineBookmarks.Bookmark>) {
        if (BackgroundLoad.waiting.isEmpty() || watch.all { ExtensionManager.provider(it.api) != null }) return
        val fg = runCatching { setForeground(getForegroundInfo()) }
            .onFailure { Log.i(TAG, "held plugins wait: no foreground (${it.javaClass.simpleName})") }.isSuccess
        if (!fg) return
        BackgroundLoad.checkInForeground = true
        runCatching { ExtensionManager.loadHeldNow(ctx) }.onFailure { Log.w(TAG, "held plugins", it) }
        Log.i(TAG, "held plugins loaded; still waiting=${BackgroundLoad.waiting.size}")
    }

    private fun notify(ctx: Context, found: List<Pair<OnlineBookmarks.Bookmark, Int>>) {
        val now = System.currentTimeMillis()
        val newsEntries = dev.asfakul.yumeiro.fork.NewsHistory.read(ctx).entries
        found.forEach { (b, n) ->
            val newEpisodes = newsEntries.filter { it.anime && it.sourceId == b.api && it.url == b.url }.take(n)
            runCatching {
                dev.asfakul.yumeiro.notify.AppNotifier.post(
                    ctx,
                    dev.asfakul.yumeiro.notify.Inbox.Item(
                        id = "ep-${b.key}-${now / 3_600_000}", kind = dev.asfakul.yumeiro.notify.Inbox.Kind.EPISODE,
                        title = "${b.name} has a new episode".let { if (n > 1) "${b.name}: $n new episodes" else it },
                        body = newEpisodes.take(4).joinToString(", ") { it.label }.ifBlank {
                            if (n == 1) tr(R.string.a_new_episode_is_out_tap, "A new episode is out. Tap to watch.") else tr(R.string.new_episodes_are_out_tap_to, "%1\$s new episodes are out. Tap to watch.", n)
                        },
                        at = now,
                        link = newEpisodes.firstOrNull()?.let { dev.asfakul.yumeiro.fork.NewsHistory.actionForEntry(it.id) },
                        imageUrl = OnlineBookmarks.get(b.api, b.url)?.posterUrl ?: b.posterUrl,
                    ),
                    notificationId = 0x6000 + (b.key.hashCode() and 0xfff),
                    imageHeaders = OnlineBookmarks.get(b.api, b.url)?.posterHeaders ?: b.posterHeaders,
                )
            }.onFailure { Log.w(TAG, "notify", it) }
        }
    }
}
