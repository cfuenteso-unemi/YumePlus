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
import dev.asfakul.yumeiro.notify.AutoDownloadRules
import dev.asfakul.yumeiro.notify.EpisodeAlerts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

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

        private const val MAX_CHECKS = 60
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
        fun checkSoon(context: Context) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            val last = prefs.getLong(KEY_LAST, 0L)
            if (now - last in 0 until FOREGROUND_GAP_MS) return
            prefs.edit().putLong(KEY_LAST, now).apply()
            val wm = runCatching { androidx.work.WorkManager.getInstance(context.applicationContext) }.getOrNull() ?: return
            val k = androidx.work.Constraints.Builder().setRequiredNetworkType(androidx.work.NetworkType.CONNECTED).build()
            runCatching {
                wm.enqueueUniqueWork("new_episodes_foreground", androidx.work.ExistingWorkPolicy.KEEP,
                    androidx.work.OneTimeWorkRequestBuilder<NewEpisodesWorker>().setConstraints(k).build())
            }
        }

        /** Highest episode count across dub/sub groups. */
        fun episodeCount(detail: OnlineDetail): Int = detail.episodes.values.maxOfOrNull { it.size } ?: 0

        /** r62 item 11: the version followed for alerts and auto-downloads: the one with the most episodes. */
        fun followedVersion(detail: OnlineDetail): String = detail.episodes.maxByOrNull { it.value.size }?.key ?: ""

        /** r62 item 11: one check's results are written and announced one title at a time, by one worker at a time. */
        private val ledgerLock = kotlinx.coroutines.sync.Mutex()

        // r62 item 11: device tests swap the source, the download queue and the network for fakes.
        @androidx.annotation.VisibleForTesting @Volatile internal var detailForTest: (suspend (OnlineBookmarks.Bookmark) -> OnlineDetail?)? = null
        @androidx.annotation.VisibleForTesting @Volatile internal var enqueueForTest: ((OnlineDetail, String, List<Pair<Int, OnlineEpisode>>) -> Int)? = null
        @androidx.annotation.VisibleForTesting @Volatile internal var unmeteredForTest: Boolean? = null
    }

    /** One title's answer: its episodes now, with their ledger keys. */
    private class Found(val b: OnlineBookmarks.Bookmark, val detail: OnlineDetail, val version: String, val eps: List<Pair<EpisodeAlerts.Ep, OnlineEpisode>>, val addedByCount: Int)

    /** Only used on Android 9-11 when a push wake-up runs this as expedited work. */
    override suspend fun getForegroundInfo(): androidx.work.ForegroundInfo = dev.asfakul.yumeiro.notify.PushWake.foregroundInfo(applicationContext)

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val ctx = applicationContext
        OnlineBookmarks.ensureLoaded(ctx)
        // Every followed series is checked so Home can badge it; only titles with the bell on notify.
        val watch = due(OnlineBookmarks.items.value)
        if (watch.isEmpty()) return@withContext Result.success()
        runCatching { ExtensionManager.ensureLoaded(ctx) }
        try {
            if (detailForTest == null) loadHeldPlugins(ctx, watch)
            check(ctx, watch)
        } finally {
            BackgroundLoad.checkInForeground = false
        }
        Result.success()
    }

    /**
     * r53 item 15: in a process with no screen, plugins that build WebViews are held back (r48 item 34), so their
     * followed titles were never checked. The check becomes a short foreground job and loads them first. When
     * Android refuses (Android 12+ from the background) those titles wait for the next check with the app open.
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

    private suspend fun load(b: OnlineBookmarks.Bookmark): OnlineDetail? {
        val fake = detailForTest
        val api = if (fake == null) ExtensionManager.provider(b.api) else null
        return when {
            fake != null -> fake(b)
            api == null -> null
            else -> withTimeoutOrNull(30_000) { runCatching { OnlineRepository.load(api, b.url, force = true) }.getOrNull() }
        }
    }

    private suspend fun check(ctx: Context, watch: List<OnlineBookmarks.Bookmark>) {
        val gate = kotlinx.coroutines.sync.Semaphore(3)
        val found = kotlinx.coroutines.coroutineScope {
            watch.take(MAX_CHECKS).map { b ->
                async {
                    gate.withPermit {
                        val detail = load(b) ?: return@withPermit null
                        // Q12 (r52): a reminder for this title follows the next episode its source lists now.
                        dev.asfakul.yumeiro.online.upcoming.ReleaseReminders.fromSource(detail.name, detail.kind == OnlineKind.ANIME, detail.posterUrl, detail.nextAiring, java.time.ZoneId.systemDefault())
                            ?.let { r -> runCatching { dev.asfakul.yumeiro.online.upcoming.ReleaseReminders.noteSource(ctx, r) } }
                        if (detail.kind != OnlineKind.SERIES && detail.episodes.isEmpty()) return@withPermit null
                        // R16 (G5): an answer with no episodes says nothing about new ones.
                        if (episodeCount(detail) == 0) return@withPermit null
                        // Home's badge ("2 new") keeps counting; alerts and downloads go by episode (r62 item 11).
                        val added = OnlineBookmarks.checked(ctx, b.api, b.url, episodeCount(detail))
                        val version = followedVersion(detail)
                        val eps = detail.episodes[version].orEmpty().mapIndexed { i, e ->
                            EpisodeAlerts.Ep(EpisodeAlerts.episodeKey(b.key, version, e.season, e.episode, i), i) to e
                        }
                        Found(b, detail, version, eps, added)
                    }
                }
            }.awaitAll().filterNotNull()
        }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong(KEY_LAST, System.currentTimeMillis()).apply()
        ledgerLock.withLock { found.forEach { f -> runCatching { settle(ctx, f) }.onFailure { Log.w(TAG, "settle ${f.b.key}", it) } } }
    }

    /**
     * r62 item 11: one title. The new episodes are written down (first seen, UTC) before anything is posted; a title
     * with its bell on gets one notification for them; titles chosen for auto-download get them queued as ordinary
     * downloads when the rules allow (else they wait, for a week, for a check on Wi-Fi / with room).
     */
    private fun settle(ctx: Context, f: Found) {
        val alerts = EpisodeAlerts
        val now = System.currentTimeMillis()
        val ledger = alerts.snapshot(ctx)
        val byKey = f.eps.associate { it.first.key to it }
        val plan = alerts.plan(ledger, f.b.key + "|", f.eps.map { it.first }, f.addedByCount, now)
        val rules = AutoDownloadRules
        val want = (plan.fresh + plan.retryDownload).distinctBy { it.key }
        val decision = if (want.isEmpty()) AutoDownloadRules.Decision.OFF else rules.decide(
            rules.init(ctx), f.b.key, unmeteredForTest ?: rules.unmetered(ctx),
            runCatching { dev.asfakul.yumeiro.online.download.OnlineDownloads.freeBytes(ctx) }.getOrDefault(-1L),
        )
        val waiting = if (decision == AutoDownloadRules.Decision.WAIT_WIFI || decision == AutoDownloadRules.Decision.WAIT_STORAGE) want.map { it.key } else emptyList()
        // Written first: a re-run, a second worker or a crash after posting can't announce these again.
        alerts.record(ctx, seen = f.eps.map { it.first.key }, notified = plan.toNotify.map { it.key }, now = now)
        alerts.markDownload(ctx, waiting, queued = false, now = now)
        if (plan.seededOnly) Log.i(TAG, "first check of ${f.b.key}: ${f.eps.size} episodes written down")
        if (f.b.notify && plan.toNotify.isNotEmpty()) notify(ctx, f.b, plan.toNotify, now)
        if (decision == AutoDownloadRules.Decision.DOWNLOAD) {
            val picks = want.mapNotNull { byKey[it.key] }.map { (ep, e) -> ep.index to e }
            val queued = runCatching { enqueueForTest?.invoke(f.detail, f.version, picks)
                ?: dev.asfakul.yumeiro.online.download.OnlineDownloads.enqueueEpisodes(ctx, f.detail, f.version, picks) }
                .onFailure { Log.w(TAG, "auto-download ${f.b.key}", it) }.isSuccess
            if (queued) alerts.markDownload(ctx, want.map { it.key }, queued = true, now = now)
            Log.i(TAG, "auto-download ${f.b.key}: ${picks.size} queued=$queued")
        } else if (want.isNotEmpty()) Log.i(TAG, "auto-download ${f.b.key}: ${decision.name}")
    }

    private fun notify(ctx: Context, b: OnlineBookmarks.Bookmark, eps: List<EpisodeAlerts.Ep>, now: Long) {
        val n = eps.size
        runCatching {
            dev.asfakul.yumeiro.notify.AppNotifier.post(
                ctx,
                dev.asfakul.yumeiro.notify.Inbox.Item(
                    // r62 item 11: one id per newest episode (was per clock hour, so two checks an hour apart posted twice).
                    id = "ep-${b.key}-${eps.last().key.substringAfterLast('|')}", kind = dev.asfakul.yumeiro.notify.Inbox.Kind.EPISODE,
                    title = "${b.name} has a new episode".let { if (n > 1) "${b.name}: $n new episodes" else it },
                    body = if (n == 1) tr(R.string.a_new_episode_is_out_tap, "A new episode is out. Tap to watch.") else tr(R.string.new_episodes_are_out_tap_to, "%1\$s new episodes are out. Tap to watch.", n),
                    at = now,
                    // r53 item 23: the tap opens this title (it used to open only the inbox).
                    link = dev.asfakul.yumeiro.notify.TitleLinks.online(b.key),
                ),
                notificationId = 0x6000 + (b.key.hashCode() and 0xfff),
            )
        }.onFailure { Log.w(TAG, "notify", it) }
    }
}
