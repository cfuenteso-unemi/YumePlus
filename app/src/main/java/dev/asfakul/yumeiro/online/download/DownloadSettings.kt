/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.download

import dev.asfakul.yumeiro.library.LibraryCategories

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Offline / download preferences (Settings → Downloads). */
object DownloadSettings {
    /** Auto-delete choices in days; 0 = keep until deleted. */
    val AUTO_DELETE_CHOICES = listOf(0, 1, 3, 7, 14, 30)
    /** Episode quality choices (max height); 0 = best available. */
    val QUALITY_CHOICES = listOf(0, 1080, 720, 480, 360)

    private var prefs: SharedPreferences? = null

    private val _autoDeleteDays = MutableStateFlow(0)
    /** Days after a download finishes before it is removed (pinned "Keep forever" items stay). */
    val autoDeleteDays: StateFlow<Int> = _autoDeleteDays.asStateFlow()

    private val _quality = MutableStateFlow(0)
    /** Highest episode quality to download (0 = best). Smaller saves space and data. */
    val quality: StateFlow<Int> = _quality.asStateFlow()

    private val _perExtension = MutableStateFlow(1)
    /** forkbycarl: downloads at once from one extension, 1..[MAX_PARALLEL]; 0 = no limit per extension. */
    val perExtension: StateFlow<Int> = _perExtension.asStateFlow()

    private val _parallel = MutableStateFlow(2)
    /** Item 85: downloads at the same time, 1..[MAX_PARALLEL], honoured as set (no per-extension lock). */
    val parallel: StateFlow<Int> = _parallel.asStateFlow()

    private val _keepByDefault = MutableStateFlow(false)
    /** New episode downloads start as "Keep forever" (not auto-deleted). */
    val keepByDefault: StateFlow<Boolean> = _keepByDefault.asStateFlow()

    private val _saveYouTubeToPhone = MutableStateFlow(true)
    /** YouTube videos / music also go to the phone's Movies / Music folder (Android 10+). */
    val saveYouTubeToPhone: StateFlow<Boolean> = _saveYouTubeToPhone.asStateFlow()

    private val _askFirst = MutableStateFlow(true)
    /** Show the "where and how" confirmation before a download starts. */
    val askFirst: StateFlow<Boolean> = _askFirst.asStateFlow()

    private val _showTips = MutableStateFlow(true)
    /** The "how downloads work" card on the Downloads page. */
    val showTips: StateFlow<Boolean> = _showTips.asStateFlow()

    private val _downloader = MutableStateFlow(ExternalDownloader.IN_APP)
    /** Who saves "Download this video": "" = Yumeiro, a package name (1DM, ADM…), or "chooser". */
    val downloader: StateFlow<String> = _downloader.asStateFlow()

    /** r73 item 52: the folder picked for saved files (a document tree Uri), "" = the phone's Movies/Yumeiro. */
    private val _folderUri = MutableStateFlow("")
    val folderUri: StateFlow<String> = _folderUri.asStateFlow()
    fun setFolderUri(context: Context, uri: String) { init(context); _folderUri.value = uri; prefs?.edit()?.putString("folder_uri", uri)?.apply() }

    /**
     * NF-2b kill switches (local prefs, no UI): `dl_ts_remux` off keeps TS HLS as .ts; `dl_hls_parallel`
     * off fetches HLS segments one at a time.
     */
    @Volatile var tsRemux: Boolean = true
        private set
    @Volatile var hlsParallel: Boolean = true
        private set

    @Synchronized
    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences("download_settings", Context.MODE_PRIVATE).also { prefs = it }
        _autoDeleteDays.value = p.getInt("auto_delete_days", 0).takeIf { it in AUTO_DELETE_CHOICES } ?: 0
        _quality.value = p.getInt("quality", 0).takeIf { it in QUALITY_CHOICES } ?: 0
        DownloadPolicy.sourceLimit.value = DownloadPolicy.sources(context)
        _parallel.value = p.getInt("parallel", 2).coerceIn(1, MAX_PARALLEL)
        _perExtension.value = p.getInt("per_extension", 1).coerceIn(0, MAX_PARALLEL)
        _keepByDefault.value = p.getBoolean("keep_default", false)
        _saveYouTubeToPhone.value = p.getBoolean("yt_to_phone", true)
        _askFirst.value = p.getBoolean("ask_first", true)
        _showTips.value = p.getBoolean("show_tips", true)
        _downloader.value = p.getString("downloader", null).orEmpty()
        _folderUri.value = p.getString("folder_uri", null).orEmpty()
        tsRemux = p.getBoolean("dl_ts_remux", true)
        hlsParallel = p.getBoolean("dl_hls_parallel", true)
        _connections.value = p.getInt("connections", 0).takeIf { it in CONNECTION_CHOICES } ?: 0
    }

    private val _connections = MutableStateFlow(0)
    /**
     * r52 Q17 / item 85: connections per download (direct files: byte ranges, HLS: segments at once). 0 = Auto
     * (8, 4 on low-end devices); presets 4 / 8 / 16 / 32 like ADM / 1DM. A saved 2 or 6 (old presets) reads as Auto.
     */
    val connections: StateFlow<Int> = _connections.asStateFlow()
    val CONNECTION_CHOICES = listOf(0, 4, 8, 16, 32)
    /** Item 85: Settings > Downloads at once offers 1..this. */
    const val MAX_PARALLEL = 5
    fun setConnections(context: Context, n: Int) {
        init(context); _connections.value = n.takeIf { it in CONNECTION_CHOICES } ?: 0
        prefs?.edit()?.putInt("connections", _connections.value)?.apply()
    }

    /** The connections a download uses: the setting, or Auto. Pure apart from the setting. */
    fun connectionsFor(lowEnd: Boolean, chosen: Int = connections.value): Int = if (chosen > 0) chosen else if (lowEnd) 4 else 8

    fun setAutoDeleteDays(context: Context, days: Int) { init(context); _autoDeleteDays.value = days; prefs?.edit()?.putInt("auto_delete_days", days)?.apply() }
    fun setQuality(context: Context, height: Int) { init(context); _quality.value = height; prefs?.edit()?.putInt("quality", height)?.apply() }
    fun setPerExtension(context: Context, n: Int) { init(context); _perExtension.value = n.coerceIn(0, MAX_PARALLEL); prefs?.edit()?.putInt("per_extension", _perExtension.value)?.apply() }
    fun setParallel(context: Context, n: Int) { init(context); _parallel.value = n.coerceIn(1, MAX_PARALLEL); prefs?.edit()?.putInt("parallel", _parallel.value)?.apply() }
    fun setKeepByDefault(context: Context, on: Boolean) { init(context); _keepByDefault.value = on; prefs?.edit()?.putBoolean("keep_default", on)?.apply() }
    fun setSaveYouTubeToPhone(context: Context, on: Boolean) { init(context); _saveYouTubeToPhone.value = on; prefs?.edit()?.putBoolean("yt_to_phone", on)?.apply() }

    fun setAskFirst(context: Context, on: Boolean) { init(context); _askFirst.value = on; prefs?.edit()?.putBoolean("ask_first", on)?.apply() }
    fun setShowTips(context: Context, on: Boolean) { init(context); _showTips.value = on; prefs?.edit()?.putBoolean("show_tips", on)?.apply() }

    fun setDownloader(context: Context, pkg: String) { init(context); _downloader.value = pkg; prefs?.edit()?.putString("downloader", pkg)?.apply() }

    fun autoDeleteLabel(days: Int) = when (days) { 0 -> "Never"; 1 -> "1 day"; else -> "$days days" }
    /** NF-2b: the height a download uses: the one picked for it, else the Settings value. */
    fun heightFor(picked: Int, setting: Int = quality.value): Int = if (picked in QUALITY_CHOICES) picked else setting

    /**
     * OL-5: height for one download picked in the popup: any real height a stream offers (144..4320,
     * e.g. 540 or 1440), 0 = best, anything else the Settings value. [heightFor] stays the Settings-choice check.
     */
    fun heightForPick(picked: Int, setting: Int = quality.value): Int = if (picked == 0 || picked in 144..4320) picked else setting

    fun qualityLabel(h: Int) = if (h == 0) "Best" else "${h}p"
}

internal object DownloadPolicy {
    val sourceLimit = MutableStateFlow(2)
    fun prefs(c: Context) = c.getSharedPreferences("download_options", Context.MODE_PRIVATE)
    fun enabled(c: Context, key: String) = prefs(c).getBoolean(key, key == "cbz" || key == "preview")
    fun sources(c: Context) = prefs(c).getInt("sources", 2).coerceIn(1, 5)
    fun wifiAllowed(c: Context): Boolean {
        if (!enabled(c, "wifi")) return true
        val cm = c.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        return cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) == true
    }

    fun removable(c: Context, domain: LibraryCategories.Domain, key: String): Boolean {
        LibraryCategories.Store.ensureLoaded(c, domain)
        val categories = LibraryCategories.Store.state(domain).value.of(key).toMutableSet()
        if (domain == LibraryCategories.Domain.VIDEO) {
            val bookmarks = dev.asfakul.yumeiro.online.OnlineBookmarks
            bookmarks.ensureLoaded(c)
            bookmarks.items.value.firstOrNull { it.key == key }?.let {
                if (it.favorite) categories.add("fav")
                LibraryCategories.Builtin.ofStatus(it.status)?.let { status -> categories.add(status.id) }
            }
        }
        return ("fav" !in categories || enabled(c, "favorites")) &&
            categories.none { enabled(c, "exclude:$domain:$it") }
    }
}
