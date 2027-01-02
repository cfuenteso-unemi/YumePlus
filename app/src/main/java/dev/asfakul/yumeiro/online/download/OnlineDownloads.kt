/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.download

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import android.content.Context
import android.os.Environment
import android.util.Log
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.storage.StorageRoot
import androidx.work.workDataOf
import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineEpisode
import dev.asfakul.yumeiro.online.OnlineLink
import dev.asfakul.yumeiro.online.OnlineSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Offline copies of online videos. Direct files (MP4/MKV/WebM) are fetched with resume support;
 * HLS streams are saved segment by segment into one file (clear AES-128 HLS is decrypted like a
 * player would; DRM streams are never offered). Files stay in the app's own Movies folder, so
 * no storage permission is needed, and play from the Library offline.
 *
 * Kinds: [Kind.LINK] (what's playing now), [Kind.EPISODE] (queued from a title page; the link is
 * resolved when the download starts, so it never expires in the queue), [Kind.YT_VIDEO] and
 * [Kind.YT_AUDIO] (YouTube / YouTube Music, any quality). Episodes of one series share a folder
 * `Title-(Extension-(Sub))` ([DownloadNaming]). Finished items are removed after the auto-delete
 * timer unless pinned with "Keep forever" ([cleanup]).
 */
object OnlineDownloads {
    private const val TAG = "OnlineDownloads"

    enum class Status { QUEUED, RUNNING, PAUSED, DONE, FAILED }
    enum class Kind { LINK, EPISODE, YT_VIDEO, YT_AUDIO }

    data class Item(
        val id: String,
        val title: String,
        val api: String,
        val titleUrl: String,
        val episodeLabel: String?,
        val posterUrl: String?,
        val posterHeaders: Map<String, String>,
        val url: String,
        val isHls: Boolean,
        val headers: Map<String, String>,
        val fileName: String,
        val status: Status = Status.QUEUED,
        val bytes: Long = 0,
        val total: Long = -1,
        val error: String? = null,
        val createdAt: Long = System.currentTimeMillis(),
        val kind: Kind = Kind.LINK,
        /** Sub-folder inside Downloads ("" = top level). */
        val folder: String = "",
        val version: String? = null,
        /** Episode data for the extension's loadLinks (EPISODE). */
        val data: String? = null,
        /** Episode order inside its folder. */
        val order: Int = 0,
        val ytId: String? = null,
        val videoItag: Int = -1,
        val audioItag: Int = -1,
        /** Output container for YouTube downloads (mp4, webm, m4a). */
        val container: String? = null,
        /** Pinned: never auto-deleted. */
        val keep: Boolean = false,
        val finishedAt: Long = 0,
        val quality: String? = null,
        /** Copy in the phone's Movies / Music folder (YouTube downloads), when saved there. */
        val publicUri: String? = null,
        /** File name without extension for EPISODE items (extension known once the link is found). */
        val baseName: String? = null,
        /** R15 forced download: a DASH manifest (saved by [DashGrab]). */
        val isDash: Boolean = false,
        /** R15 forced download: separate audio file joined with the video after both are saved. */
        val audioUrl: String? = null,
        /** NF-2b-4: "convert" while a TS download is rewritten as MP4. Not saved. */
        val stage: String? = null,
        /** DL-H: kept in the private vault (app-only storage), out of every normal list. */
        val hidden: Boolean = false,
        /** DL-H / PR-1: the profile that hid it (only that profile sees and unhides it). */
        val profile: String = "0",
        /** NF-2b: highest height picked for this download in the prompt (-1 = Settings → Downloads → Quality). */
        val maxHeight: Int = -1,
        /** OL-5: audio track picked in the popup (label or language); null = the stream's default. */
        val audioPref: String? = null,
        /** OL-5: subtitles to save next to the file: [DownloadTracks.SUBS_NONE], [DownloadTracks.SUBS_ALL] or a label / language. */
        val subsPref: String = DownloadTracks.SUBS_ALL,
        /** OL-5: subtitle files the source offered (label to URL), saved after the video when [subsPref] asks. */
        val subs: List<Pair<String, String>> = emptyList(),
        /** r37 item 18: a playlist song: also saved to the phone's Music folder (device music), whatever the setting. */
        val toMusic: Boolean = false,
        /** r37 item 22: the source's other separate audio tracks (dub / original…), joined in after [audioUrl]. */
        val moreAudio: List<String> = emptyList(),
        /** r37 item 22: what to look up intro / outro times with (an [OfflineSkips.Query] as JSON), saved next to the file. */
        val skipQuery: String? = null,
        /** r53 item 27: saved to YTG Cloud instead of the phone ([dev.asfakul.yumeiro.cloud.CloudTarget.encode]). */
        val cloud: String? = null,
        /** r73 item 52: the title's type (Anime, TV series, Movie…), which picks its folder ([DownloadFolders.categoryOf]). */
        val category: String? = null,
    ) {
        val fraction: Float get() = if (total > 0) (bytes.toFloat() / total).coerceIn(0f, 1f) else 0f
        internal val progressLabel: String? get() = when (status) {
            Status.RUNNING -> if (total > 0) "${(fraction * 100).toInt()}%" else "…"
            Status.QUEUED -> "Cola"
            Status.PAUSED -> "Pausa"
            Status.FAILED -> "Error"
            Status.DONE -> null
        }
        val active: Boolean get() = status == Status.QUEUED || status == Status.RUNNING
    }

    /** Every profile's downloads (workers and the list file use this one). */
    private val _all = MutableStateFlow<List<Item>>(emptyList())
    private val _items = MutableStateFlow<List<Item>>(emptyList())
    /**
     * B19 (GH-47): the open profile's downloads. Every list, count and "already downloaded" check reads this, so
     * one profile never sees another's. Switching profile restarts the app, so [owner] is fixed for the process.
     */
    val items: StateFlow<List<Item>> = _items.asStateFlow()
    @Volatile private var owner: String = Profiles.DEFAULT
    private fun publish() { _items.value = _all.value.filter { it.profile == owner } }
    /** B19: ids of another profile's downloads carry "@p<id>", so the same episode in two profiles is two downloads. */
    private fun own(id: String) = if (owner == Profiles.DEFAULT) id else "$id@p$owner"
    @Volatile private var loaded = false
    private var file: File? = null

    fun dir(context: Context): File =
        StorageRoot.folderFile(context, "downloads")
            ?: File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir, "Downloads").apply { mkdirs() }

    fun folderDir(context: Context, folder: String): File = if (folder.isBlank()) dir(context) else File(dir(context), folder)

    /** B19: a non-default profile's downloads live under `Downloads/.profiles/<id>/` (the default profile's stay where they were). */
    internal fun profileRoot(context: Context, profile: String): File = File(dir(context), ".profiles/$profile")
    private fun ownerDir(context: Context, item: Item): File =
        if (item.profile == Profiles.DEFAULT) folderDir(context, item.folder)
        else profileRoot(context, item.profile).let { if (item.folder.isBlank()) it else File(it, item.folder) }

    /** Free space where downloads are saved (bytes, -1 when unknown). */
    fun freeBytes(context: Context): Long = runCatching { android.os.StatFs(dir(context).path).availableBytes }.getOrDefault(-1L)

    /** Human-readable place on the phone for [folder] (app storage). */
    fun storagePath(context: Context, folder: String): String {
        val selected = StorageRoot.displayPath(context)?.let { "$it/downloads" }
        val fullPath = selected ?: dir(context).absolutePath
        val base = fullPath.substringAfter("/emulated/0/", fullPath)
            .let { if (it.startsWith("/")) it else tr(R.string.internal_storage, "Internal storage/%1\$s", it) }
        return if (folder.isBlank()) base else "$base/$folder"
    }

    /** Folder a YouTube download goes into ([enqueueYouTube]). */
    fun youTubeFolder(audioOnly: Boolean, music: Boolean) = if (audioOnly || music) "YouTube Music" else "YouTube"

    fun fileOf(context: Context, item: Item): File =
        if (item.hidden) File(PrivateDownloads.vaultDir(context, item.profile).apply { mkdirs() }, item.fileName)
        else File(ownerDir(context, item).apply { mkdirs() }, item.fileName)

    /** DL-H: replaces one item and saves the list. */
    internal fun replace(id: String, change: (Item) -> Item) = set(id, true, change)

    /** Something playable is saved for [item] (in the app folder or the phone's media folders). */
    fun isSaved(context: Context, item: Item): Boolean =
        item.status == Status.DONE && (item.publicUri != null || (item.fileName.isNotBlank() && fileOf(context, item).exists()))

    /** r37 item 18: the finished song download of YouTube video [ytId] (pure; newest first; never a hidden one). */
    internal fun savedSongOf(items: List<Item>, ytId: String): Item? =
        items.filter { it.ytId == ytId && it.kind == Kind.YT_AUDIO && it.status == Status.DONE && !it.hidden }.maxByOrNull { it.finishedAt }

    /**
     * r37 item 18: where the saved copy of song [ytId] plays from (the phone's Music copy or the app file), so
     * YouTube Music plays downloaded songs offline. Null = not saved (it streams).
     */
    fun savedSongUri(context: Context, ytId: String): android.net.Uri? {
        ensureLoaded(context)
        val item = savedSongOf(_items.value, ytId) ?: return null
        item.publicUri?.let { return android.net.Uri.parse(it) }
        val f = fileOf(context, item)
        return if (item.fileName.isNotBlank() && f.exists()) android.net.Uri.fromFile(f) else null
    }

    /** r37 item 18: finished songs (YouTube Music offline shelf), newest first. Pure. */
    internal fun savedSongs(items: List<Item>): List<Item> =
        items.filter { it.kind == Kind.YT_AUDIO && it.status == Status.DONE && !it.hidden && it.ytId != null }
            .sortedByDescending { it.finishedAt }.distinctBy { it.ytId }

    fun episodeId(api: String, titleUrl: String, version: String?, data: String) =
        own(("ep|" + api + "|" + titleUrl + "|" + (version ?: "") + "|" + data).hashCode().toUInt().toString(16))

    @Synchronized
    /**
     * Issue #79: the finished download of this episode in the open profile (not the private vault), or null. In
     * memory only; the caller checks the file (off the main thread).
     */
    fun savedEpisode(api: String, titleUrl: String, data: String?, version: String? = null, label: String? = null): Item? =
        savedEpisodeOf(items.value, api, titleUrl, data, EpisodeAlt(version, label))

    /**
     * The saved file of one episode: the exact episode data first. r53 item 28a: many extensions put a token or a
     * timestamp in the episode data, so after the next load of the title the exact match failed and a downloaded
     * episode streamed from the network again (slow to open, nothing offline). Then the same title (host-free
     * address) + the same Sub / Dub version + the same episode label ("E3 · Name") is the match. Pure.
     */
    internal fun savedEpisodeOf(list: List<Item>, api: String, titleUrl: String, data: String?, alt: EpisodeAlt? = null): Item? {
        val done = list.filter { !it.hidden && it.status == Status.DONE && it.api == api }
        return done.firstOrNull { it.titleUrl == titleUrl && it.data == data }
            ?: alt?.takeIf { !it.label.isNullOrBlank() && titleUrl.isNotBlank() }?.let { a ->
                val t = dev.asfakul.yumeiro.online.OnlineHistory.hostFree(titleUrl)
                done.firstOrNull {
                    it.kind == Kind.EPISODE && it.episodeLabel == a.label && (it.version ?: "") == (a.version ?: "") &&
                        dev.asfakul.yumeiro.online.OnlineHistory.hostFree(it.titleUrl) == t
                }
            }
    }

    /** The Sub / Dub version and episode label used by [savedEpisodeOf] when the exact data no longer matches. */
    data class EpisodeAlt(val version: String?, val label: String?)

    fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        owner = Profiles.currentId(context)
        val f = File(context.applicationContext.filesDir, "online_downloads.json").also { file = it }
        // R16 (G5): an unreadable file is kept as .bad and a leftover .tmp is used (SafeJsonFile).
        val a = dev.asfakul.yumeiro.data.SafeJsonFile.read(f) { JSONObject(it).getJSONArray("items") }.value ?: return
        _all.value = (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let(::from) }
            // A download that was running when the app died continues as queued.
            .map { if (it.status == Status.RUNNING) it.copy(status = Status.QUEUED) else it }
        publish()
    }

    /** Tests / previews only: replaces the in-memory list without touching disk. */
    @androidx.annotation.VisibleForTesting
    internal fun setItemsForTest(context: Context, list: List<Item>) {
        ensureLoaded(context)
        // Each Robolectric test has its own files dir; the list was loaded once for the first one.
        synchronized(this) { file = File(context.applicationContext.filesDir, "online_downloads.json"); _all.value = list; publish() }
    }

    fun get(id: String): Item? = _all.value.firstOrNull { it.id == id }

    /** Downloads what's playing now (current source of the online session). */
    fun downloadCurrent(context: Context, keep: Boolean? = null): String? {
        val s = OnlineSession.state.value ?: return tr(R.string.nothing_is_playing, "Nothing is playing")
        val link = s.link ?: return tr(R.string.no_source_yet, "No source yet")
        val folder = if (s.episode != null) DownloadNaming.seriesFolder(s.detail.name, s.api, s.version) else ""
        offMain { OfflineMeta.save(context, s.detail) }   // #62
        return enqueue(context, s.title, s.api, s.detail.url, s.episode?.label, s.detail.posterUrl, s.detail.posterHeaders, link, folder, s.version, keep,
            skipQuery = OfflineSkips.queryOf(s.detail, s.episode, s.index)?.json(), category = s.detail.type)
    }

    /**
     * Sends what's playing to the external download app chosen in Settings → Downloads.
     * Returns null when handed off, or the reason it can't be (the caller then uses the built-in downloader).
     */
    fun sendCurrentToExternal(context: Context): String? {
        DownloadSettings.init(context)
        val choice = DownloadSettings.downloader.value
        val s = OnlineSession.state.value ?: return tr(R.string.nothing_is_playing, "Nothing is playing")
        val link = s.link ?: return tr(R.string.no_source_yet, "No source yet")
        if (link.drm != null) return tr(R.string.protected_video_cant_be_saved_you, "Protected video, can't be saved. You can still play it.")
        ExternalDownloader.unsupportedReason(choice, link.isHls, link.isDash, splitAudio = link.audioTracks.isNotEmpty())?.let { return it }
        if (choice != ExternalDownloader.CHOOSER && ExternalDownloader.installed(context).none { it.pkg == choice }) return "${ExternalDownloader.label(choice)} isn't installed"
        return ExternalDownloader.send(context, choice, link.url, headersFor(link), ExternalDownloader.fileName(s.title, s.episode?.label, link.isHls))
    }

    /** Queues [link]; returns an error text, or null when queued. */
    fun enqueue(
        context: Context, title: String, api: String, titleUrl: String, episodeLabel: String?,
        posterUrl: String?, posterHeaders: Map<String, String>, link: OnlineLink,
        folder: String = "", version: String? = null, keep: Boolean? = null,
        pick: DownloadTracks.Pick? = null, subs: List<Pair<String, String>> = emptyList(),
        skipQuery: String? = null,
        category: String? = null,
    ): String? {
        ensureLoaded(context)
        // Q1 (r52): DRM links play but are never saved (same rule as Live TV's licensed channels).
        if (link.drm != null) return tr(R.string.protected_video_cant_be_saved_you, "Protected video, can't be saved. You can still play it.")
        // An inline (data:) playlist has no server to save from.
        if (!dev.asfakul.yumeiro.online.UrlFix.isHttp(link.url)) return tr(R.string.unsupported_link, "Unsupported link")
        // R15 forced download: DASH and split video/audio sources are saved too (ForceGrab).
        val id = own((api + "|" + titleUrl + "|" + (episodeLabel ?: "")).hashCode().toUInt().toString(16))
        get(id)?.let { old -> if (isSaved(context, old)) return tr(R.string.already_downloaded, "Already downloaded"); if (old.active) return tr(R.string.already_downloading, "Already downloading") }
        val ext = DownloadNaming.extensionFor(link)
        val name = safeName(listOfNotNull(title.takeIf { it.isNotBlank() }, link.qualityLabel.takeIf { it.isNotBlank() }).joinToString(" ")) + "-" + id + "." + ext
        val item = Item(id, title, api, titleUrl, episodeLabel, posterUrl, posterHeaders, link.url, link.isHls, headersFor(link), name,
            folder = folder, version = version, keep = keep ?: DownloadSettings.keepByDefault.value, quality = link.qualityLabel.ifBlank { null },
            isDash = link.isDash, audioUrl = link.audioTracks.firstOrNull()?.first, moreAudio = link.audioTracks.drop(1).map { it.first },
            maxHeight = pick?.maxHeight ?: -1, audioPref = pick?.audio, subsPref = pick?.subtitles ?: DownloadTracks.SUBS_ALL, subs = subs, profile = owner,
            skipQuery = skipQuery, category = category)
        update { list -> listOf(item) + list.filterNot { it.id == id } }
        start(context, id)
        return null
    }

    /**
     * r62 new 11: queues files picked on the device ([files]) for YTG Cloud with [target] (folder, encryption,
     * destination; its name is used for a single file). They run in the same queue as cloud downloads (one at a time,
     * retried, resumed part by part, paused and deleted the same way). [beforeStart] gets the ids before any of them
     * starts. Returns the ids queued (a file already
     * uploading is skipped).
     */
    fun enqueueDeviceFiles(context: Context, files: List<dev.asfakul.yumeiro.cloud.CloudDeviceFile.Info>, target: dev.asfakul.yumeiro.cloud.CloudTarget, beforeStart: (List<String>) -> Unit = {}): List<String> {
        ensureLoaded(context)
        val items = files.filter { it.size > 0 }.map { f ->
            val id = own(("device|" + f.uri + "|" + f.size).hashCode().toUInt().toString(16))
            val name = if (files.size == 1 && target.name.isNotBlank()) dev.asfakul.yumeiro.cloud.CloudDeviceFile.withOwnExt(target.name.trim(), f.name) else f.name
            Item(id, name, CloudSave.DEVICE_API, f.uri.toString(), null, null, emptyMap(), f.uri.toString(), false, emptyMap(), "",
                total = f.size, keep = false, profile = owner, cloud = target.copy(name = name).encode())
        }.filter { n -> get(n.id)?.active != true }
        if (items.isEmpty()) return emptyList()
        items.forEach { dev.asfakul.yumeiro.cloud.CloudDeviceFile.keep(context, android.net.Uri.parse(it.url)) }
        val newIds = items.map { it.id }.toSet()
        update { list -> items + list.filterNot { it.id in newIds } }
        // A passphrase asked for these uploads is stored before their workers can look for it.
        beforeStart(items.map { it.id })
        items.forEach { start(context, it.id) }
        return items.map { it.id }
    }

    internal fun headersFor(link: OnlineLink): Map<String, String> = buildMap {
        putAll(link.headers)
        link.referer?.let { if (keys.none { k -> k.equals("Referer", true) }) put("Referer", it) }
        if (keys.none { k -> k.equals("User-Agent", true) }) put("User-Agent", com.lagradost.cloudstream3.USER_AGENT)
    }

    /**
     * Queues whole episodes of [detail] ([episodes]: index in watch order → episode). Links are
     * found when each download starts. Returns how many were added (already saved/queued skipped).
     */
    fun enqueueEpisodes(context: Context, detail: OnlineDetail, version: String, episodes: List<Pair<Int, OnlineEpisode>>, keep: Boolean? = null, maxHeight: Int = -1, subsPref: String = DownloadTracks.SUBS_ALL): Int {
        ensureLoaded(context); DownloadSettings.init(context)
        // #62: the title page's details and images, for the offline page.
        offMain { OfflineMeta.save(context, detail) }
        val folder = DownloadNaming.seriesFolder(detail.name, detail.api, version)
        val now = System.currentTimeMillis()
        val added = episodes.mapNotNull { (index, ep) ->
            val id = episodeId(detail.api, detail.url, version, ep.data)
            val old = get(id)
            if (old != null && (old.active || isSaved(context, old))) return@mapNotNull null
            // r53 item 28a: already saved under the episode's older data (a token that changed): not twice.
            if (old == null && savedEpisodeOf(items.value, detail.api, detail.url, ep.data, EpisodeAlt(version.ifBlank { null }, ep.label))?.let { isSaved(context, it) } == true) return@mapNotNull null
            Item(
                id = id, title = detail.name, api = detail.api, titleUrl = detail.url,
                episodeLabel = ep.label,
                posterUrl = ep.posterUrl ?: detail.posterUrl, posterHeaders = detail.posterHeaders,
                url = "", isHls = false, headers = emptyMap(), fileName = "",
                createdAt = now + index, kind = Kind.EPISODE, folder = folder, version = version.ifBlank { null },
                data = ep.data, order = index, keep = keep ?: DownloadSettings.keepByDefault.value,
                baseName = DownloadNaming.episodeBase(ep.season, ep.episode, ep.name, index),
                maxHeight = maxHeight, subsPref = subsPref, profile = owner,
                skipQuery = OfflineSkips.queryOf(detail, ep, index)?.json(),
                category = detail.type,
            )
        }
        if (added.isEmpty()) return 0
        val ids = added.map { it.id }.toSet()
        update { list -> added + list.filterNot { it.id in ids } }
        added.forEach { start(context, it.id) }
        return added.size
    }

    /** Queues a YouTube video or song in [choice] quality. Returns an error text, or null when queued. */
    fun enqueueYouTube(context: Context, ytId: String, title: String, channel: String?, thumbnail: String?, music: Boolean, choice: YtDownloadOptions.Choice, keep: Boolean = true): String? {
        ensureLoaded(context); DownloadSettings.init(context)
        val id = own(("yt|" + ytId + "|" + choice.videoItag + "|" + choice.audioItag).hashCode().toUInt().toString(16))
        get(id)?.let { old -> if (isSaved(context, old)) return tr(R.string.already_downloaded, "Already downloaded"); if (old.active) return tr(R.string.already_downloading, "Already downloading") }
        val item = ytItem(ytId, title, channel, thumbnail, music, choice, keep)
        update { list -> listOf(item) + list.filterNot { it.id == id } }
        start(context, id)
        return null
    }

    /**
     * OL-12: queues every song of a playlist as best audio in one go (one list write), skipping
     * songs already saved or downloading. Returns how many were queued.
     */
    fun enqueueYouTubeBatch(context: Context, tracks: List<PlaylistDownload.Track>, keep: Boolean): Int {
        ensureLoaded(context); DownloadSettings.init(context)
        val now = System.currentTimeMillis()
        val added = PlaylistDownload.toQueue(tracks, _items.value).mapIndexed { i, t ->
            ytItem(t.id, t.title, t.channel, t.thumbnail, true, YtDownloadOptions.autoAudioChoice(dev.asfakul.yumeiro.youtube.YtPrefs.downloadPref().audioFormat), keep).copy(createdAt = now + i, toMusic = true)
        }
        if (added.isEmpty()) return 0
        val ids = added.map { it.id }.toSet()
        update { list -> added + list.filterNot { it.id in ids } }
        added.forEach { start(context, it.id) }
        return added.size
    }

    private fun ytItem(ytId: String, title: String, channel: String?, thumbnail: String?, music: Boolean, choice: YtDownloadOptions.Choice, keep: Boolean): Item {
        val id = own(("yt|" + ytId + "|" + choice.videoItag + "|" + choice.audioItag).hashCode().toUInt().toString(16))
        val base = DownloadNaming.clean(title.ifBlank { ytId }, 90)
        val suffix = if (choice.audioOnly) "" else " (" + choice.label + ")"
        return Item(
            id = id, title = title.ifBlank { ytId }, api = "YouTube", titleUrl = "https://www.youtube.com/watch?v=$ytId",
            episodeLabel = channel?.takeIf { it.isNotBlank() }, posterUrl = thumbnail, posterHeaders = emptyMap(),
            url = "", isHls = false, headers = emptyMap(), fileName = base + suffix + "-" + id + "." + choice.container,
            kind = if (choice.audioOnly) Kind.YT_AUDIO else Kind.YT_VIDEO,
            folder = youTubeFolder(choice.audioOnly, music),
            ytId = ytId, videoItag = choice.videoItag, audioItag = choice.audioItag, container = choice.container,
            quality = choice.label, keep = keep, profile = owner,
        )
    }

    fun setKeep(context: Context, id: String, keep: Boolean) {
        ensureLoaded(context); set(id) { it.copy(keep = keep) }
        // r46 Q2: Permanent = in the phone's gallery and file manager (PhoneCopy).
        if (keep) phoneCopies(context, listOf(id))
    }

    fun setKeepFolder(context: Context, folder: String, keep: Boolean) {
        ensureLoaded(context)
        update { list -> list.map { if (it.folder == folder) it.copy(keep = keep) else it } }
        if (keep) phoneCopies(context, _items.value.filter { it.folder == folder }.map { it.id })
    }

    /** Every item of this app, all profiles (PhoneCopy's sweep). */
    internal fun allItems(): List<Item> = _all.value

    /** r46 Q2: one background thread copies finished Permanent downloads to the phone (a whole file each, never on main). */
    private val phoneCopyIo = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "yu-phone-copy").apply { isDaemon = true } }

    /** r46 Q2: phone copies for [ids] that are finished, or for every finished Permanent download when null. */
    fun phoneCopies(context: Context, ids: List<String>? = null) {
        val app = context.applicationContext
        phoneCopyIo.execute {
            runCatching {
                if (ids == null) PhoneCopy.sweep(app)
                else ids.mapNotNull { get(it) }.filter { it.status == Status.DONE }.forEach { PhoneCopy.ensure(app, it) }
            }.onFailure { Log.w(TAG, "phone copy", it) }
        }
    }

    /** Removes finished, unpinned downloads older than the auto-delete timer. Returns how many. */
    private fun removable(c: Context, item: Item) = !item.hidden && !item.keep &&
        DownloadPolicy.removable(c, dev.asfakul.yumeiro.library.LibraryCategories.Domain.VIDEO, "${item.api}|${item.titleUrl}")

    internal fun removeWatched(c: Context, api: String, data: Set<String>, option: String, title: String? = null) {
        if (!DownloadPolicy.enabled(c, option)) return
        val profile = dev.asfakul.yumeiro.profiles.Profiles.currentId(c)
        offMain {
            ensureLoaded(c)
            items.value.filter { it.api == api && it.status == Status.DONE && it.data != null && it.data in data &&
                (title == null || it.titleUrl == title) && removable(c, it) }.forEach {
                if (profile == dev.asfakul.yumeiro.profiles.Profiles.currentId(c)) delete(c, it.id)
            }
        }
    }

    fun cleanup(context: Context, now: Long = System.currentTimeMillis()): Int {
        ensureLoaded(context); DownloadSettings.init(context)
        val days = DownloadSettings.autoDeleteDays.value
        val old = _all.value.filter { it.status == Status.DONE && !it.hidden && DownloadNaming.expired(it.finishedAt, it.keep, days, now) && removable(context, it) }
        old.forEach { delete(context, it.id) }
        // Empty series folders go too.
        runCatching { dir(context).listFiles()?.filter { it.isDirectory && it.list().isNullOrEmpty() }?.forEach { it.delete() } }
        return old.size
    }

    /** Daily auto-delete pass (cheap; no network). */
    fun scheduleCleanup(context: Context) {
        val request = PeriodicWorkRequestBuilder<DownloadCleanupWorker>(1, TimeUnit.DAYS).build()
        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork("dl_cleanup", ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun start(context: Context, id: String) {
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(workDataOf(DownloadWorker.KEY_ID to id))
            // Round 10: waits for a connection (and resumes from the .part file) instead of burning
            // its retries while offline; failures still retry with backoff.
            .setConstraints(androidx.work.Constraints.Builder().setRequiredNetworkType(androidx.work.NetworkType.CONNECTED).build())
            // Item 85: a lost connection tries again after 10 s, 20 s, 40 s … (WorkManager's default starts at 30 s).
            .setBackoffCriteria(androidx.work.BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
            .addTag(DownloadWorker.TAG)
            .build()
        val app = context.applicationContext
        val op = WorkManager.getInstance(app).enqueueUniqueWork("dl_$id", ExistingWorkPolicy.KEEP, request)
        set(id) { if (it.status != Status.DONE) it.copy(status = Status.QUEUED, error = null) else it }
        // G8-8: DownloadWorker marks the item FAILED (and posts its notification) before it returns
        // Result.failure(), so for that moment dl_<id> is still RUNNING and KEEP drops a Retry tapped then:
        // the item said "Queued" with no worker until the next launch. Once the old run has finished,
        // enqueue again if ours was dropped and the item is still waiting.
        retryWatch.launch {
            if (runCatching { op.result.get() }.isFailure) return@launch // not enqueued at all: nothing to watch
            val ours = request.id
            val infos = WorkManager.getInstance(app).getWorkInfosForUniqueWorkFlow("dl_$id")
                .first { list -> list.any { it.id == ours } || list.all { it.state.isFinished } }
            if (infos.none { it.id == ours } && get(id)?.status == Status.QUEUED) start(app, id)
        }
    }

    /** G8-8: waits for a still-finishing run of a download before its Retry is enqueued again. */
    private val retryWatch = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)

    fun pause(context: Context, id: String) {
        // R16 (G8): state first, so the cancelled worker sees PAUSED and leaves it.
        set(id) { if (it.active) it.copy(status = Status.PAUSED) else it }
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork("dl_$id")
        // r34 item 32: its progress notification went on showing after the stop.
        DownloadNotices.close(context, id)
    }

    fun delete(context: Context, id: String) {
        ensureLoaded(context)
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork("dl_$id")
        // r34 item 32: the progress and the "Saved" / "Failed" notice of a deleted download stayed.
        DownloadNotices.close(context, id)
        val item = get(id)
        update { list -> list.filterNot { it.id == id } }
        // r53 item 27: a cancelled cloud save leaves nothing: its uploaded parts and temp parts go too.
        if (item?.cloud != null) offMain { kotlinx.coroutines.runBlocking { dev.asfakul.yumeiro.cloud.CloudUpload.discard(context, id) } }
        // r62 new 11: a deleted device upload gives its read grant back.
        if (item != null && CloudSave.deviceFile(item)) dev.asfakul.yumeiro.cloud.CloudDeviceFile.release(context, android.net.Uri.parse(item.url))
        // G8 D8 (R17): the files and the MediaStore row (a binder call) were removed on the main
        // thread when Delete was tapped; a folder of 24 episodes did it 24 times.
        if (item != null) offMain {
            if (item.fileName.isNotBlank()) runCatching { removeFiles(fileOf(context, item)) }
            item.publicUri?.let { u -> DownloadFolders.delete(context, android.net.Uri.parse(u)) }
            // #62: the title's saved details go with its last download.
            if (OfflineMeta.orphaned(_all.value, item.api, item.titleUrl)) OfflineMeta.forget(context, item.api, item.titleUrl)
        }
    }

    /**
     * G8 (R17): deletes [f] and every work file of it. The side files are named after the `.part`
     * file (`x.mp4.part.v`, `.part.a`, `.part.chunks`, `.part.idx`, `.part.len`, `.part.v.chunks` ...),
     * but delete used to remove only `x.mp4`, `x.mp4.part`, `x.mp4.v` and `x.mp4.a`, so deleting a
     * split video/audio or segmented download left its half-done tracks on the phone. Every file
     * name carries the download's id, so the `x.mp4.` prefix belongs to this download only.
     */
    internal fun removeFiles(f: File): Int {
        val prefix = f.name + "."
        var n = 0
        if (f.delete()) n++
        val files = f.parentFile?.listFiles().orEmpty()
        files.forEach { if (it.isFile && it.name.startsWith(prefix) && it.delete()) n++ }
        // OL-5: subtitle files saved next to it ("x.English.vtt").
        val subs = DownloadTracks.sidecarsOf(f.name, files.map { it.name }).map { it.first }.toSet()
        files.forEach { if (it.name in subs && it.delete()) n++ }
        return n
    }

    /**
     * G8-3: removes the resume records of a finished download (`x.mp4.part.chunks`, `.part.idx`,
     * `.part.v.chunks` ...) once `x.mp4.part` was renamed. They stay until then so a rerun of a split
     * job skips a track that is already complete.
     */
    internal fun removeSideFiles(part: File): Int {
        val prefix = part.name + "."
        var n = 0
        part.parentFile?.listFiles()?.forEach { if (it.isFile && it.name.startsWith(prefix) && it.delete()) n++ }
        return n
    }

    /** Resumes queued downloads after a restart. */
    fun resumeQueued(context: Context) {
        ensureLoaded(context)
        _all.value.filter { it.status == Status.QUEUED }.forEach { start(context, it.id) }
    }

    // R16 (G8): a progress tick that lands after the user paused keeps PAUSED (device run 43741091128:
    // the last segment's tick turned PAUSED back into RUNNING, so the stop then showed it as queued).
    internal fun progress(id: String, bytes: Long, total: Long) = set(id, persist = false) {
        if (it.active) it.copy(status = Status.RUNNING, bytes = bytes, total = total) else it
    }
    internal fun finished(id: String, bytes: Long) = set(id) { it.copy(status = Status.DONE, bytes = bytes, total = bytes, error = null, finishedAt = System.currentTimeMillis(), stage = null) }
    internal fun stage(id: String, stage: String?) = set(id, persist = false) { it.copy(stage = stage) }
    /** r53 item 27: a cloud save finished: it leaves the Downloads list (its parts stay in YTG Cloud). */
    internal fun cloudDone(id: String) = update { list -> list.filterNot { it.id == id } }
    internal fun resolved(id: String, change: (Item) -> Item) = set(id, change = change)
    internal fun failed(id: String, message: String) = set(id) { it.copy(status = Status.FAILED, error = message) }
    internal fun paused(id: String) = set(id) { if (it.status != Status.DONE) it.copy(status = Status.PAUSED) else it }
    /** Worker stopped without a user pause (system stop): it will run again, so show it as waiting. */
    internal fun stopped(id: String) = set(id) { if (it.status == Status.RUNNING) it.copy(status = Status.QUEUED) else it }

    private fun set(id: String, persist: Boolean = true, change: (Item) -> Item) {
        synchronized(this) { _all.value = _all.value.map { if (it.id == id) change(it) else it }; publish() }
        if (persist) write()
    }

    private fun update(change: (List<Item>) -> List<Item>) {
        synchronized(this) { _all.value = cloudTagged(_all.value, change(_all.value)); publish() }
        write()
    }

    /** r53 item 27: downloads queued while the popup's YTG Cloud target runs carry it. */
    private fun cloudTagged(before: List<Item>, after: List<Item>): List<Item> {
        val target = dev.asfakul.yumeiro.cloud.CloudTarget.pending
        if (target == null || !onMain()) return after
        // New items are new objects (a re-queued failed download keeps its id but is a new Item).
        val old = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Item, Boolean>()).apply { addAll(before) }
        return after.map { if (it !in old) it.copy(cloud = target.encode(), keep = false) else it }
    }

    private var lastWrite = 0L
    private val writeLock = Any()
    /**
     * G8 (R17): writers are serialized and each takes the list inside the lock. Workers on several
     * threads used to save at once: one could take its copy, lose the race, and rename an older copy
     * over a newer one (a finished download read back as running after a restart), and both used
     * the same `.tmp` file.
     */
    /**
     * G8 D8 (R17): every tap on the Downloads screen (keep, pause, resume, delete) saved the whole
     * list with an fsync on the main thread, once per item for a folder. From the main thread the
     * save now goes to one background thread; saves queued while one waits are folded into it
     * (each save takes the newest list inside [writeLock], so nothing newer is ever overwritten).
     * Workers and other background callers still save before they return.
     */
    private val io = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "yu-downloads-io").apply { isDaemon = true } }
    private val writeQueued = java.util.concurrent.atomic.AtomicBoolean(false)
    private fun onMain() = android.os.Looper.myLooper() == android.os.Looper.getMainLooper()
    private fun offMain(block: () -> Unit) { if (onMain()) io.execute { runCatching(block).onFailure { Log.w(TAG, "io", it) } } else block() }

    /** Tests: waits until the saves and file removals queued from the main thread are done. */
    @androidx.annotation.VisibleForTesting
    internal fun flushForTests() { io.submit {}.get(10, TimeUnit.SECONDS) }

    private fun write() {
        if (onMain()) {
            if (writeQueued.compareAndSet(false, true)) io.execute { writeQueued.set(false); writeNow() }
            return
        }
        writeNow()
    }

    /** Keep the old file until its replacement URI is durable. Called by PhoneCopy on IO. */
    internal fun recordPublicCopy(item: Item, uri: String): Boolean {
        set(item.id, persist = false) {
            if (it.publicUri == item.publicUri && it.fileName == item.fileName) it.copy(publicUri = uri) else it
        }
        if (get(item.id)?.publicUri != uri) return false
        if (writeNow()) return get(item.id)?.publicUri == uri
        set(item.id, persist = false) { if (it.publicUri == uri) it.copy(publicUri = item.publicUri) else it }
        return false
    }

    private fun writeNow(): Boolean {
        val f = file ?: return false
        return synchronized(writeLock) {
            lastWrite = System.currentTimeMillis()
            val o = JSONObject().put("version", 2).put("items", JSONArray().apply { _all.value.forEach { put(json(it)) } })
            runCatching { dev.asfakul.yumeiro.data.SafeJsonFile.write(f, o.toString()) }.onFailure { Log.w(TAG, "save", it) }.isSuccess
        }
    }

    private val RX_BAD_NAME = Regex("""[\\/:*?"<>|\u0000-\u001f]""")
    private val RX_SPACES = Regex("\\s+")
    internal fun safeName(s: String): String =
        s.replace(RX_BAD_NAME, " ").replace(RX_SPACES, " ").trim().take(80).ifBlank { "video" }

    internal fun json(i: Item) = JSONObject()
        .put("id", i.id).put("title", i.title).put("api", i.api).put("titleUrl", i.titleUrl).put("episode", i.episodeLabel)
        .put("poster", i.posterUrl).put("posterHeaders", JSONObject(i.posterHeaders)).put("url", i.url).put("hls", i.isHls)
        .put("headers", JSONObject(i.headers)).put("file", i.fileName).put("status", i.status.name)
        .put("bytes", i.bytes).put("total", i.total).put("error", i.error).put("at", i.createdAt)
        .put("kind", i.kind.name).put("folder", i.folder).put("ver", i.version).put("data", i.data).put("order", i.order)
        .put("ytId", i.ytId).put("vItag", i.videoItag).put("aItag", i.audioItag).put("container", i.container)
        .put("keep", i.keep).put("finishedAt", i.finishedAt).put("quality", i.quality).put("publicUri", i.publicUri)
        .put("base", i.baseName).put("dash", i.isDash).put("audio", i.audioUrl)
        .put("hidden", i.hidden).put("profile", i.profile).put("maxH", i.maxHeight)
        .put("aPref", i.audioPref).put("sPref", i.subsPref).put("tm", i.toMusic).put("skq", i.skipQuery).put("cloud", i.cloud).put("cat", i.category)
        .put("aus", JSONArray().apply { i.moreAudio.forEach { put(it) } })
        .put("subs", JSONArray().apply { i.subs.forEach { (l, u) -> put(JSONArray().put(l).put(u)) } })

    internal fun from(o: JSONObject): Item? {
        fun map(k: String) = o.optJSONObject(k)?.let { h -> h.keys().asSequence().associateWith { h.optString(it) } }.orEmpty()
        fun str(k: String) = if (o.isNull(k)) null else o.optString(k).ifBlank { null }
        val kind = runCatching { Kind.valueOf(o.optString("kind")) }.getOrDefault(Kind.LINK)
        return Item(
            id = o.optString("id").ifBlank { return null }, title = o.optString("title"), api = o.optString("api"),
            titleUrl = o.optString("titleUrl"), episodeLabel = str("episode"),
            posterUrl = str("poster"), posterHeaders = map("posterHeaders"),
            url = o.optString("url").also { if (it.isBlank() && kind == Kind.LINK) return null }, isHls = o.optBoolean("hls"), headers = map("headers"),
            fileName = o.optString("file").also { if (it.isBlank() && kind != Kind.EPISODE) return null },
            status = runCatching { Status.valueOf(o.optString("status")) }.getOrDefault(Status.FAILED),
            bytes = o.optLong("bytes"), total = o.optLong("total", -1), error = str("error"), createdAt = o.optLong("at"),
            kind = kind, folder = o.optString("folder"), version = str("ver"), data = str("data"), order = o.optInt("order"),
            ytId = str("ytId"), videoItag = o.optInt("vItag", -1), audioItag = o.optInt("aItag", -1), container = str("container"),
            keep = o.optBoolean("keep"), finishedAt = o.optLong("finishedAt"), quality = str("quality"), publicUri = str("publicUri"), baseName = str("base"),
            isDash = o.optBoolean("dash"), audioUrl = str("audio"),
            hidden = o.optBoolean("hidden"), profile = o.optString("profile").ifBlank { "0" },
            maxHeight = o.optInt("maxH", -1),
            audioPref = str("aPref"), subsPref = o.optString("sPref", DownloadTracks.SUBS_ALL), toMusic = o.optBoolean("tm"),
            skipQuery = str("skq"), cloud = str("cloud"), category = str("cat"), moreAudio = o.optJSONArray("aus")?.let { a -> (0 until a.length()).mapNotNull { k -> a.optString(k).ifBlank { null } } }.orEmpty(),
            subs = o.optJSONArray("subs")?.let { a -> (0 until a.length()).mapNotNull { k -> a.optJSONArray(k)?.let { p -> p.optString(0) to p.optString(1) }?.takeIf { it.second.isNotBlank() } } }.orEmpty(),
        )
    }

    /** For tests: forget the loaded state, so the next call reads the file again. */
    @Synchronized internal fun unloadForTests() { _all.value = emptyList(); _items.value = emptyList(); loaded = false; file = null }

    /** B19: deletes every download of profile [profile] (list entries and files), when that profile is removed. */
    fun removeProfile(context: Context, profile: String) {
        ensureLoaded(context)
        // r62 (profiles lane): the default profile's reset removes its own items too; only its folder stays (the
        // other profiles' folders live under it).
        val gone = _all.value.filter { it.profile == profile }
        gone.forEach { item ->
            if (item.fileName.isNotBlank()) runCatching { removeFiles(fileOf(context, item)) }
            item.publicUri?.let { u -> DownloadFolders.delete(context, android.net.Uri.parse(u)) }
            runCatching { WorkManager.getInstance(context.applicationContext).cancelUniqueWork("dl_${item.id}") }
            DownloadNotices.close(context, item.id)
        }
        gone.filter { it.api == CloudSave.DEVICE_API }.forEach { dev.asfakul.yumeiro.cloud.CloudDeviceFile.release(context, android.net.Uri.parse(it.url)) }
        if (gone.isNotEmpty()) update { list -> list.filterNot { it.profile == profile } }
        if (profile != Profiles.DEFAULT) runCatching { profileRoot(context, profile).deleteRecursively() }
    }
}
