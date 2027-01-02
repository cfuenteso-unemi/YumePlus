/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.download

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import dev.asfakul.yumeiro.network.NetworkClient
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.LinkEvent
import kotlinx.coroutines.async
import dev.asfakul.yumeiro.online.OnlineLink
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.web.BrowserCheck
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException

/** Runs one download from [OnlineDownloads] with a progress notification. */
class DownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    companion object {
        /** Fastest the download list is updated with progress (G8/BUG-3). */
        internal const val PROGRESS_MS = 250L
        const val TAG = "online_download"
        const val KEY_ID = "id"
        private const val CHANNEL = "downloads"
        /** Notification tap: opens the Downloads page ([dev.asfakul.yumeiro.MainActivity]). */
        const val ACTION_OPEN_DOWNLOADS = "dev.asfakul.yumeiro.OPEN_DOWNLOADS"
        private const val LOG = "DownloadWorker"
        private const val LINK_TIMEOUT_MS = 90_000L
        /** Item 85: [OnlineDownloads.Item.stage] of a download waiting to try again after a lost connection. */
        const val STAGE_RETRY = "retry"
        /** Extensions the worker may switch between once the real container is known. */
        private val RENAMEABLE = setOf("ts", "mp4", "webm")
    }

    private val notifications = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private var lastNotified = 0L
    private val progressGate = ProgressGate(PROGRESS_MS)

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        OnlineDownloads.ensureLoaded(applicationContext)
        DownloadSettings.init(applicationContext)
        val id = inputData.getString(KEY_ID) ?: return@withContext Result.failure()
        val first = OnlineDownloads.get(id) ?: return@withContext Result.failure()
        if (first.status == OnlineDownloads.Status.DONE) return@withContext Result.success()
        if (!DownloadPolicy.wifiAllowed(applicationContext)) return@withContext Result.retry()
        // Item 85: one shared limit sized by Settings > Downloads at once, read live. forkbycarl: plus the optional
        // per-extension limit (Settings > Downloads > Per extension); YouTube downloads have no extension.
        val extension = if (first.kind == OnlineDownloads.Kind.YT_VIDEO || first.kind == OnlineDownloads.Kind.YT_AUDIO) null else first.api.trim().lowercase(java.util.Locale.ROOT)
        DownloadGate.acquire(id, extension)
        val wifi = DownloadLocks.wifi(applicationContext)
        try {
            if (DownloadPolicy.wifiAllowed(applicationContext)) run(id) else Result.retry()
        } finally {
            DownloadLocks.release(wifi)
            DownloadGate.release(id)
        }
    }

    private suspend fun run(id: String): Result {
        var item = OnlineDownloads.get(id) ?: return Result.failure()
        if (item.status == OnlineDownloads.Status.DONE || item.status == OnlineDownloads.Status.PAUSED) return Result.success()
        val label = listOfNotNull(item.title.takeIf { it.isNotBlank() }, item.episodeLabel?.takeIf { item.kind == OnlineDownloads.Kind.EPISODE }).joinToString(" · ")
        val notifId = DownloadNotices.idFor(id)
        OnlineDownloads.stage(id, null) // item 85: a retry that runs again is no longer "trying again"
        DownloadNotices.open(id)
        runCatching { setForeground(foreground(notifId, label, 0, 0, true)) }
        val client = NetworkClient.forTransfer(applicationContext).newBuilder().addInterceptor(BrowserCheck.MediaInterceptor).build()
        try {
            OnlineDownloads.progress(id, item.bytes, item.total)
            if (item.kind == OnlineDownloads.Kind.EPISODE && (item.url.isBlank() || item.fileName.isBlank() || runAttemptCount > 0)) {
                item = resolveEpisode(item)
            }
            var out = OnlineDownloads.fileOf(applicationContext, item)
            val part = File(out.parentFile, out.name + ".part")
            val named = out // side files are named after this one even if [out] becomes .webm
            val onProgress: (Long, Long) -> Unit = { done, total ->
                val now = System.currentTimeMillis()
                if (progressGate.pass(now, done, total)) OnlineDownloads.progress(id, done, total)
                if (now - lastNotified > 900) {
                    lastNotified = now
                    val pct = if (total > 0) ((done * 100) / total).toInt() else 0
                    if (!isStopped) DownloadNotices.post(applicationContext, id, notifId, notification(label, pct, 100, total <= 0).build())
                }
            }
            // r62 new 11: a file picked on the device goes up part by part from its content:// address.
            if (CloudSave.deviceFile(item)) {
                CloudSave.fromUri(applicationContext, item, onProgress)
                done(id, notifId, label, tr(R.string.saved_to_ytg_cloud, "Saved to YTG Cloud"))
                return Result.success()
            }
            // r53 item 27: a direct link saved to YTG Cloud streams up part by part; no whole file on the phone.
            if (item.cloud != null && CloudSave.streamable(item)) {
                val total = CloudSave.total(client, item)
                if (total != null) {
                    CloudSave.fromLink(applicationContext, client, item, total, onProgress)
                    done(id, notifId, label, tr(R.string.saved_to_ytg_cloud, "Saved to YTG Cloud"))
                    return Result.success()
                }
            }
            // r54: a cloud save whose file is already here (its upload stopped: signed out, no passphrase) is only
            // uploaded on retry; it used to be downloaded again in full.
            if (item.cloud != null && !part.exists() && out.length() > 0) {
                CloudSave.fromFile(applicationContext, item, out, onProgress)
                done(id, notifId, label, tr(R.string.saved_to_ytg_cloud, "Saved to YTG Cloud"))
                return Result.success()
            }
            val bytes = when (item.kind) {
                OnlineDownloads.Kind.YT_VIDEO, OnlineDownloads.Kind.YT_AUDIO -> YtDownloads.download(applicationContext, client, item, part, onProgress)
                else -> {
                    val onExt: (String) -> Unit = { ext ->
                        // A DASH stream whose tracks are both WebM is saved as .webm. G8-6: an fMP4 or joined
                        // HLS stream is an MP4 file; it was named .ts and published as video/mp2t. NF-2b-4: HLS is
                        // named .mp4 up front and goes back to .ts when the TS file could not be remuxed.
                        if (!out.extension.equals(ext, true) && out.extension.lowercase() in RENAMEABLE) {
                            val renamed = File(out.parentFile, out.nameWithoutExtension + "." + ext)
                            OnlineDownloads.resolved(id) { it.copy(fileName = it.fileName.substringBeforeLast('.') + "." + ext) }
                            out = renamed
                        }
                    }
                    // r39 item 34: AnimePahe's (kwik) links are short-lived and tied to the session that found them; a
                    // queued episode whose link was refused (401/403/404/410) gets one fresh link at once instead of
                    // failing with "tap retry".
                    val n = try { forced(client, item, part, onProgress, onExt) } catch (e: HttpStatus) {
                        if (item.kind != OnlineDownloads.Kind.EPISODE || e.code !in REFRESH_CODES) throw e
                        Log.i(LOG, "HTTP ${e.code}: a fresh link for ${item.title}")
                        item = resolveEpisode(item)
                        // r48 item 16: the saved part is kept. The engines resume it only when the fresh link serves a
                        // file of the size the part was started for (ForceGrab's ".size" record / chunk map), else
                        // they start over. Deleting it here sent every expired-link retry back to 0 %.
                        forced(client, item, part, onProgress, onExt)
                    }
                    // r72 item 42: a web page saved in place of the video (a plugin gave the site's address).
                    refuseWebPage(part)
                    indexForSeeking(id, part, n, onExt)
                }
            }
            // G8 (R17): deleted while the last bytes came in: don't leave an untracked file behind.
            if (OnlineDownloads.get(id) == null) { OnlineDownloads.removeFiles(named); OnlineDownloads.removeFiles(out); return Result.success() }
            if (bytes <= 0L || !part.isFile || part.length() != bytes) {
                throw java.io.IOException("Descarga incompleta: ${part.length()} de $bytes bytes")
            }
            // Both paths are siblings. A failed atomic replace leaves the old destination intact.
            java.io.RandomAccessFile(part, "rw").use { it.fd.sync() }
            try {
                android.system.Os.rename(part.absolutePath, out.absolutePath)
            } catch (e: android.system.ErrnoException) {
                throw java.io.IOException("No se pudo publicar la descarga", e)
            }
            OnlineDownloads.removeSideFiles(part) // G8-3: the resume records stay until the file is in place
            // r53 item 27: any other download (HLS, DASH, YouTube…) for YTG Cloud is uploaded now and leaves the phone.
            if (item.cloud != null) {
                CloudSave.fromFile(applicationContext, OnlineDownloads.get(id) ?: item, out, onProgress)
                done(id, notifId, label, tr(R.string.saved_to_ytg_cloud, "Saved to YTG Cloud"))
                return Result.success()
            }
            // OL-5: subtitles picked in the popup, saved next to the file (never fails the download).
            if (dev.asfakul.yumeiro.FeatureFlags.on(applicationContext, dev.asfakul.yumeiro.FeatureFlags.Flag.DOWNLOAD_TRACKS))
                runCatching { SubtitleSaver.save(client, OnlineDownloads.get(id) ?: item, out) }
            // r37 item 22: intro / outro times kept next to the file, so Skip works offline (never fails the download).
            runCatching { OfflineSkips.save(client, OnlineDownloads.get(id) ?: item, out) }
            YtDownloads.afterDownload(applicationContext, item, out)
            // r46 Q2: a Permanent download goes to the phone's Movies/Yumeiro (gallery, file manager); Offline stays here.
            OnlineDownloads.get(id)?.let { now -> runCatching { PhoneCopy.ensure(applicationContext, now, out) } }
            OnlineDownloads.finished(id, bytes)
            done(id, notifId, label, if (OnlineDownloads.get(id)?.keep == true) tr(R.string.saved_permanent_tap_to_open_downloads, "Saved · Permanent · tap to open Downloads") else tr(R.string.saved_offline_tap_to_open_downloads, "Saved · Offline · tap to open Downloads"))
            return Result.success()
        } catch (e: CancellationException) {
            // R16 (G8): a stop by the system (network lost, quota) used to mark the item PAUSED, so the
            // rerun WorkManager makes when the network is back saw PAUSED and quit: stuck until tapped.
            // A user pause or delete already set its own state; only a running item goes back to QUEUED.
            OnlineDownloads.stopped(id)
            // r34 item 32: no progress bar left behind by a stop (the rerun posts its own).
            runCatching { notifications.cancel(notifId) }
            // G8 (R17): a delete cancels the work, but a connection that was mid-read finishes its
            // piece and can write a side file after delete removed them; clean up once it stopped.
            if (OnlineDownloads.get(id) == null && item.fileName.isNotBlank()) runCatching { OnlineDownloads.removeFiles(OnlineDownloads.fileOf(applicationContext, item)) }
            throw e
        } catch (e: MediaMux.JoinFailed) {
            return joinFailed(id, notifId, label, item, e)
        } catch (e: Throwable) {
            Log.w(LOG, "download ${item.title}", e)
            val diskFull = e is DiskFull || DiskFull.isDiskFull(e)
            val cloudStop = cloudStopText(e)
            val msg = when {
                diskFull -> (e as? DiskFull)?.message ?: tr(R.string.storage_full_free_up_space_then, "Storage full — free up space, then tap retry")
                cloudStop != null -> cloudStop
                else -> when (e) {
                is HttpStatus -> "Server answered HTTP ${e.code}" + if (e.code == 401 || e.code == 403) {
                    if (item.kind == OnlineDownloads.Kind.LINK) " — the link may have expired; play the episode again and retry" else " — tap retry for a fresh link"
                } else ""
                is NoLink -> e.message ?: tr(R.string.no_downloadable_source, "No downloadable source")
                is SizeMismatch -> tr(R.string.download_size_mismatch_r85, "The file is not the expected size (%1\$s of %2\$s) — the part is kept, tap retry", mismatchSizes(e.got, e.expected).first, mismatchSizes(e.got, e.expected).second)
                is IOException -> e.message?.takeIf { it.isNotBlank() && !it.startsWith("HTTP") && !dev.asfakul.yumeiro.online.OnlineErrors.looksTechnical(it) }?.let { "Network error — $it" } ?: "Network error — will retry"
                // 22-Dec item 76 A: no exception text in the list or the notification.
                else -> e.message?.takeUnless { dev.asfakul.yumeiro.online.OnlineErrors.looksTechnical(it) } ?: tr(R.string.download_failed, "Download failed")
            } }
            // A full disk doesn't get better by retrying; the partial file stays for a later resume.
            // r54: YTG Cloud's own stops (not signed in, no passphrase, another account) wait for the person, not the network.
            // Item 85: a network error was a permanent failure from the 4th run on (a long download met its 4th Wi-Fi
            // blip and failed "after 3 GB"). Each run already rides out ~23 min without a byte (DownloadRetry), so
            // only [DownloadRetry.MAX_RUN_RETRIES] runs in a row that end that way are a failure.
            val retry = cloudStop == null && (!diskFull && e is IOException && e !is HttpStatus && e !is NoLink && !DownloadRetry.wrongSize(e) && runAttemptCount < DownloadRetry.MAX_RUN_RETRIES)
            // r57: waiting for the retry shows as queued; item 85: with its own line ("Connection lost · trying again").
            if (retry) { OnlineDownloads.stopped(id); OnlineDownloads.stage(id, STAGE_RETRY); return Result.retry() }
            OnlineDownloads.failed(id, msg)
            done(id, notifId, label, tr(R.string.download_failed_tap_to_retry_in, "Download failed: %1\$s · tap to retry in Downloads", msg))
            return Result.failure()
        }
    }

    /**
     * r57: the tracks downloaded but couldn't be joined (MediaMux.JoinFailed). The same files fail the same way every
     * time, so it stops now (it was retried as a network error and showed "downloading" for minutes). The tracks
     * are removed, so "tap retry" downloads them afresh; on a full disk they stay for the join after space is freed.
     */
    private fun joinFailed(id: String, notifId: Int, label: String, item: OnlineDownloads.Item, e: MediaMux.JoinFailed): Result {
        Log.w(LOG, "join ${item.title}", e)
        val diskFull = DiskFull.isDiskFull(e)
        if (!diskFull && item.fileName.isNotBlank()) {
            val part = OnlineDownloads.fileOf(applicationContext, item).let { File(it.parentFile, it.name + ".part") }
            part.delete(); OnlineDownloads.removeSideFiles(part)
        }
        val msg = if (diskFull) tr(R.string.storage_full_free_up_space_then, "Storage full — free up space, then tap retry") else e.message.orEmpty()
        OnlineDownloads.failed(id, msg)
        done(id, notifId, label, tr(R.string.download_failed_tap_to_retry_in, "Download failed: %1\$s · tap to retry in Downloads", msg))
        return Result.failure()
    }

    /** r72 item 42: a saved web page is deleted and the download fails (no retries: the same link gives the same page). */
    private fun refuseWebPage(part: File) {
        if (!WebPageCheck.isWebPage(part)) return
        part.delete()
        OnlineDownloads.removeSideFiles(part)
        throw NoLink(tr(R.string.download_got_web_page, "The server sent a web page, not the video — pick another server, then tap retry"))
    }

    /** r54: what a YTG Cloud stop says (it was "Network error — …" and retried 3 times); null for any other error. */
    private fun cloudStopText(e: Throwable): String? = when (e) {
        is dev.asfakul.yumeiro.cloud.CloudUpload.NotSignedIn, is dev.asfakul.yumeiro.cloud.CloudUpload.NeedsPassphrase,
        is dev.asfakul.yumeiro.cloud.CloudUpload.OtherAccount -> e.message
        else -> null
    }

    /** OL-5: the height picked for this download (any height the stream offered, when the flag is on). */
    private fun OnlineDownloads.Item.heightWanted(): Int =
        if (dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.DOWNLOAD_TRACKS)) DownloadSettings.heightForPick(maxHeight)
        else DownloadSettings.heightFor(maxHeight)

    /** OL-5: audio track picked in the popup, when the flag is on. */
    private fun OnlineDownloads.Item.audioWantOf(): String? =
        audioPref.takeIf { dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.DOWNLOAD_TRACKS) }

    /** Finds a fresh link for a queued episode and names its file. */
    private suspend fun resolveEpisode(item: OnlineDownloads.Item): OnlineDownloads.Item {
        val data = item.data ?: throw NoLink(tr(R.string.episode_data_missing, "Episode data missing"))
        ExtensionManager.ensureLoaded(applicationContext)
        val provider = ExtensionManager.provider(item.api) ?: throw NoLink("Extension \"${item.api}\" isn't installed")
        val links = ArrayList<OnlineLink>()
        val torrents = ArrayList<String>()
        val subs = ArrayList<Pair<String, String>>()
        var error: String? = null
        withTimeoutOrNull(LINK_TIMEOUT_MS) {
            OnlineRepository.links(provider, data).collect { ev ->
                when (ev) {
                    is LinkEvent.Link -> links += ev.link
                    is LinkEvent.Skipped -> ev.url?.let { torrents += it }
                    is LinkEvent.Done -> if (!ev.ok) error = ev.error
                    // OL-5: kept so the subtitles picked in the popup can be saved next to the file.
                    is LinkEvent.Subtitle -> subs += ev.subtitle.language to ev.subtitle.url
                    else -> Unit
                }
            }
        }
        // Q1 (r52): DRM links (now playable) and inline data: links are never saved.
        val sorted = OnlineRepository.sortLinks(links.filter { it.drm == null && dev.asfakul.yumeiro.online.UrlFix.isHttp(it.url) })
        // Links that need a separate audio file can't be saved as one file; use them only as a last resort.
        // R15 forced download: a plain file first, then split video/audio, then DASH (ForceGrab).
        val link = DownloadNaming.pickLink(sorted.filter { it.audioTracks.isEmpty() }, item.heightWanted())
            ?: DownloadNaming.pickLink(sorted, item.heightWanted())
            ?: DownloadNaming.pickLink(sorted, item.heightWanted(), allowDash = true)
            ?: torrents.firstOrNull()?.let { t -> OnlineLink("Torrent", "Torrent", t, null, -1, false, false, emptyMap()) }
            ?: throw NoLink(error ?: if (links.isEmpty()) tr(R.string.no_sources_found_for_this_episode, "No sources found for this episode") else tr(R.string.no_downloadable_source, "No downloadable source"))
        val ext = DownloadNaming.extensionFor(link)
        val base = item.baseName ?: DownloadNaming.clean(item.episodeLabel ?: "Episode ${item.order + 1}", 90)
        // Same file name on retries so a partial file resumes.
        val name = if (item.fileName.isNotBlank() && DownloadNaming.sameFile(item.fileName, ext, link.isHls)) item.fileName else DownloadNaming.episodeFile(base, item.id, ext)
        OnlineDownloads.resolved(item.id) {
            it.copy(url = link.url, isHls = link.isHls, headers = OnlineDownloads.headersFor(link), fileName = name, quality = link.qualityLabel.ifBlank { null },
                isDash = link.isDash, audioUrl = link.audioTracks.firstOrNull()?.first, moreAudio = link.audioTracks.drop(1).map { a -> a.first },
                subs = subs.distinctBy { s -> s.second }.take(40).ifEmpty { it.subs })
        }
        return OnlineDownloads.get(item.id) ?: throw NoLink("Removed")
    }

    /**
     * R29 (seek bug, offline): a file saved as fMP4 fragments (HLS with EXT-X-MAP, one-track DASH, a fragmented
     * direct file) has no seek index, so the player could not jump in it even offline. It is rewritten once as a
     * normal MP4 here ("Converting…" in the list). A direct .ts file gets the same treatment (HLS TS was already
     * handled). On any failure the file stays as it was. Returns the byte count to record.
     */
    private suspend fun indexForSeeking(id: String, part: File, bytes: Long, onExt: (String) -> Unit): Long {
        if (!DownloadSettings.tsRemux || !part.isFile) return bytes
        val kind = SeekIndex.probe(part)
        val tsToo = kind == SeekIndex.Kind.MPEG_TS && OnlineDownloads.get(id)?.isHls != true
        if (kind != SeekIndex.Kind.FRAGMENTED && !tsToo) return bytes
        OnlineDownloads.stage(id, "convert")
        val job = kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]
        val result = try {
            SeekIndex.ensure(part, OnlineDownloads.freeBytes(applicationContext), tsToo) { job?.isActive != false }
        } finally { OnlineDownloads.stage(id, null) }
        if (result == null) return bytes
        OnlineDownloads.removeSideFiles(part)
        onExt(result)
        return part.length()
    }

    /**
     * R15 forced download (see [ForceGrab]): DASH, split video + audio, torrents through
     * TorrServer, HLS, and direct files over several connections with header escalation.
     */
    private suspend fun forced(client: OkHttpClient, item: OnlineDownloads.Item, part: File, progress: (Long, Long) -> Unit, onContainer: (String) -> Unit): Long {
        val lowEnd = dev.asfakul.yumeiro.DeviceClass.lowEnd
        val space: (Long) -> Unit = { need ->
            val free = OnlineDownloads.freeBytes(applicationContext)
            if (free in 0 until need + DiskFull.MARGIN) throw DiskFull(need, free)
        }
        fun direct(url: String, headers: Map<String, String>, f: File, check: (Long) -> Unit = space, p: (Long, Long) -> Unit) =
            Segmented(client, ForceGrab.connections(lowEnd), check).let { s -> suspend { s.download(url, headers, f, p).also { SizeCheck.verify(f) } } } // item 85 D13
        return when {
            item.isDash -> DashGrab(client, item.headers).download(item.url, part, item.heightWanted(), lowEnd, progress).also { if (it.webm) onContainer("webm") }.bytes
            item.audioUrl != null -> {
                val v = File(part.parentFile, part.name + ".v"); val a = File(part.parentFile, part.name + ".a")
                // r37 item 22: the other audio tracks (dub / original) are saved too and joined in after the first.
                val extra = item.moreAudio.take(MediaMux.MAX_AUDIO - 1).mapIndexed { i, u -> u to File(part.parentFile, part.name + ".a${i + 1}") }
                var vb = 0L; var ab = 0L
                // G8-7: each track checked only its own size, so two tracks that fit one by one were both
                // downloaded and the join (about their size again) then hit a full disk. The latest need of
                // each track is kept; both tracks plus the joined file must fit. HLS video has no size up
                // front and is not counted.
                val needs = LongArray(2)
                fun trackSpace(i: Int): (Long) -> Unit = { need ->
                    val sum = synchronized(needs) { needs[i] = need; needs.sum() }
                    val free = OnlineDownloads.freeBytes(applicationContext)
                    if (free in 0 until 2 * sum + DiskFull.MARGIN) throw DiskFull(2 * sum, free)
                }
                kotlinx.coroutines.coroutineScope {
                    val vj = this.async { if (item.isHls) HlsDownloader(client, item.headers, item.heightWanted(), item.audioWantOf()).download(item.url, v) { d, _ -> vb = d; progress(vb + ab, -1) } else direct(item.url, item.headers, v, trackSpace(0)) { d, _ -> vb = d; progress(vb + ab, -1) }() }
                    val aj = this.async { direct(item.audioUrl, item.headers, a, trackSpace(1)) { d, _ -> ab = d; progress(vb + ab, -1) }() }
                    vj.await(); aj.await()
                }
                // An extra track that fails is left out; the video keeps the first audio.
                val kept = extra.filter { (u, f) ->
                    runCatching { direct(u, item.headers, f, trackSpace(1)) { d, _ -> progress(vb + ab + d, -1) }() }
                        .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; f.delete() }.isSuccess
                }.map { MediaMux.Audio(it.second) }
                MediaMux.mergeAll(v, listOf(MediaMux.Audio(a)) + kept, part, webm = item.fileName.endsWith(".webm", true))
                v.delete(); a.delete(); extra.forEach { it.second.delete() }
                part.length()
            }
            // G8-2: a variant with a separate audio rendition is saved as two tracks and joined here.
            item.isHls -> {
                var container: String? = null
                val n = HlsDownloader(client, item.headers, item.heightWanted(), item.audioWantOf())
                    .download(item.url, part, join = { v, a, o -> MediaMux.mergeAll(v, a, o, webm = false) }, onContainer = { container = it }, progress = progress)
                // NF-2b-4: fMP4 and joined streams are MP4 already; a TS stream is remuxed to MP4 here, or kept as TS.
                val c = container ?: run {
                    OnlineDownloads.stage(item.id, "convert")
                    val job = kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]
                    val result = try {
                        MediaMux.tsToMp4(part, DownloadSettings.tsRemux, OnlineDownloads.freeBytes(applicationContext)) { job?.isActive != false }
                    } finally { OnlineDownloads.stage(item.id, null) }
                    // The segment record describes the TS bytes; once the part is MP4 it must not be resumed from.
                    if (result == "mp4") OnlineDownloads.removeSideFiles(part)
                    result
                }
                onContainer(c)
                if (container == null && c == "mp4") part.length() else n
            }
            dev.asfakul.yumeiro.stream.LinkHosts.isTorrent(item.url) -> {
                dev.asfakul.yumeiro.stream.TorrentSettings.init(applicationContext)
                val server = dev.asfakul.yumeiro.stream.TorrentSettings.server.value
                if (server.isBlank()) throw NoLink(tr(R.string.this_is_a_torrent_add_your, "This is a torrent. Add your TorrServer address in Settings › Video quality & playback › Torrent streaming to download it"))
                direct(dev.asfakul.yumeiro.stream.LinkHosts.torrServerUrl(server, item.url, item.title, m3u = false, index = dev.asfakul.yumeiro.stream.torrent.TorrentPlan.torrServerIndex(item.url) ?: 1), emptyMap(), part, p = progress)()
            }
            else -> direct(item.url, item.headers, part, p = progress)()
        }
    }

    private fun channel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && notifications.getNotificationChannel(CHANNEL) == null) {
            notifications.createNotificationChannel(NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW))
        }
    }

    private fun notification(title: String, progress: Int, max: Int, indeterminate: Boolean): NotificationCompat.Builder {
        channel()
        return NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title.ifBlank { "Downloading" })
            .setContentText(if (indeterminate) "Downloading…" else "$progress%")
            .setOnlyAlertOnce(true).setOngoing(true)
            .setProgress(max, progress, indeterminate)
            .setContentIntent(openDownloads())
    }

    private fun openDownloads(): android.app.PendingIntent = android.app.PendingIntent.getActivity(
        applicationContext, 0x5fff,
        android.content.Intent(applicationContext, dev.asfakul.yumeiro.MainActivity::class.java).setAction(ACTION_OPEN_DOWNLOADS)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP or android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP),
        android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun foreground(id: Int, title: String, p: Int, max: Int, indeterminate: Boolean): ForegroundInfo {
        val n = notification(title, p, max, indeterminate).build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ForegroundInfo(id, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else ForegroundInfo(id, n)
    }

    private fun done(downloadId: String, id: Int, title: String, text: String) {
        channel()
        // r34 item 32: a download deleted while it ended leaves no "Saved" / "Failed" notice behind.
        if (OnlineDownloads.get(downloadId) == null) return
        runCatching {
            DownloadNotices.post(applicationContext, downloadId, id + DownloadNotices.END_OFFSET, NotificationCompat.Builder(applicationContext, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(title.ifBlank { "Download" }).setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text)).setContentIntent(openDownloads()).setAutoCancel(true).build())
        }
    }
}

internal class HttpStatus(val code: Int) : IOException("HTTP $code")
/** r39 item 34: answers that mean the link itself went stale. */
internal val REFRESH_CODES = setOf(401, 403, 404, 410)
internal class NoLink(message: String) : IOException(message)

/** Daily auto-delete pass for finished downloads. */
class DownloadCleanupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        runCatching { OnlineDownloads.cleanup(applicationContext) }
        // r46 Q2: Permanent downloads still only in the app (pinned before r46) get their phone copy.
        if (dev.asfakul.yumeiro.storage.StorageRoot.rootUri(applicationContext) != null) {
            runCatching { dev.asfakul.yumeiro.storage.DownloadFolderRepair.run(applicationContext) }
        } else {
            runCatching { PhoneCopy.sweep(applicationContext) }
        }
        Result.success()
    }
}

/** The storage can't hold the rest of a download (checked up front, or ENOSPC while writing). */
internal class DiskFull(needed: Long, free: Long) : java.io.IOException(
    "Storage full — needs about ${needed / (1024 * 1024)} MB more, ${free / (1024 * 1024)} MB free. Free up space, then tap retry",
) {
    companion object {
        /** Keeps room for the OS and other apps. */
        const val MARGIN = 64L * 1024 * 1024
        fun isDiskFull(e: Throwable): Boolean {
            var t: Throwable? = e
            while (t != null) {
                val m = t.message.orEmpty()
                if ("ENOSPC" in m || "No space left" in m) return true
                t = t.cause
            }
            return false
        }
    }
}

/** R16 (G8): what to do with the answer to a `Range: bytes=have-` request. */
internal object RangeResume {
    enum class Action { APPEND, RESTART, COMPLETE }

    /** [knownTotal]: the size the saved part was started for (r48 item 16), null when not recorded. */
    private val partial = Regex("""bytes ([0-9]+)-([0-9]+)/([0-9]+)""", RegexOption.IGNORE_CASE)
    fun endOfRange(header: String?, from: Long, total: Long?, length: Long = -1): Long? {
        val match = partial.matchEntire(header?.trim() ?: return null) ?: return null
        val start = match.groupValues[1].toLongOrNull() ?: return null
        val end = match.groupValues[2].toLongOrNull() ?: return null
        val size = match.groupValues[3].toLongOrNull() ?: return null
        if (start != from || end < start || end >= size || (total != null && total > 0 && total != size)) return null
        return end.takeIf { length < 0 || length == end - start + 1 }
    }

    fun decide(have: Long, code: Int, contentRange: String?, knownTotal: Long? = null): Action {
        val cr = contentRange?.trim()?.lowercase()?.removePrefix("bytes")?.trim()
        val crTotal = cr?.substringAfter('/', "")?.trim()?.toLongOrNull()
        // r48 item 16: a link to a file of another size (another file) never gets appended to the part.
        if (knownTotal != null && knownTotal > 0 && crTotal != null && crTotal != knownTotal) return Action.RESTART
        return when (code) {
            // "bytes */12345": the server's full size; equal to what we have means the file is complete.
            416 -> if (have > 0 && contentRange?.trim()?.equals("bytes */$have", true) == true) Action.COMPLETE else Action.RESTART
            206 -> if (endOfRange(contentRange, have, knownTotal) != null) Action.APPEND else Action.RESTART
            else -> Action.APPEND
        }
    }
}

/**
 * G8/BUG-3: engines report every 64 KiB read on every connection (100+ calls a second at 10 MB/s).
 * Each report copied the whole download list and woke every collector (Downloads screen, badges).
 * The gate lets one report through per [intervalMs], and always the last one (done == total).
 * Thread-safe: several connections report at once. `ProgressGateTest`.
 */
internal class ProgressGate(private val intervalMs: Long) {
    private val last = java.util.concurrent.atomic.AtomicLong(Long.MIN_VALUE / 2)
    fun pass(now: Long, done: Long, total: Long): Boolean {
        if (total > 0 && done >= total) { last.set(now); return true }
        val prev = last.get()
        return now - prev >= intervalMs && last.compareAndSet(prev, now)
    }
}

/** r85 D13: sizes for the mismatch message; exact bytes when both round to the same text ("48 MB of 48 MB"). */
internal fun mismatchSizes(got: Long, expected: Long): Pair<String, String> {
    val a = dev.asfakul.yumeiro.ui.screens.downloads.DownloadPrompt.sizeText(got)
    val b = dev.asfakul.yumeiro.ui.screens.downloads.DownloadPrompt.sizeText(expected)
    return if (a != b) a to b else "%,d B".format(got) to "%,d B".format(expected)
}
