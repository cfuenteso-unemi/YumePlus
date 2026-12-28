/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.notify

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * r62 item 11: download new episodes of chosen titles by themselves. Off unless the person turns it on, and then only
 * for the titles they pick (per title, from the title's bell menu / Downloads settings). Never writes a file itself:
 * an allowed episode is queued as an ordinary download (OnlineDownloads.enqueueEpisodes), which the Downloads page
 * shows, pauses and deletes like any other.
 *
 * Rules, checked when the new episode is found (and again on later checks for a week while held):
 *  - Wi-Fi only (default on): on a metered network the episode waits for the next check on Wi-Fi.
 *  - Free storage: at least [minFreeMb] left after the download's usual size, else it waits.
 */
object AutoDownloadRules {
    private const val PREFS = "auto_download"
    const val DEFAULT_MIN_FREE_MB = 1024
    val MIN_FREE_CHOICES = listOf(512, 1024, 2048, 4096)

    data class Rules(val enabled: Boolean = false, val wifiOnly: Boolean = true, val minFreeMb: Int = DEFAULT_MIN_FREE_MB, val titles: Set<String> = emptySet())

    enum class Decision { DOWNLOAD, OFF, NOT_THIS_TITLE, WAIT_WIFI, WAIT_STORAGE }

    private val _rules = MutableStateFlow(Rules())
    val rules: StateFlow<Rules> = _rules.asStateFlow()
    private var loadedFor: String? = null

    /** Pure: may a new episode of [titleKey] be queued now? [freeBytes] < 0: unknown (allowed). */
    fun decide(r: Rules, titleKey: String, unmetered: Boolean, freeBytes: Long): Decision = when {
        !r.enabled -> Decision.OFF
        titleKey !in r.titles -> Decision.NOT_THIS_TITLE
        r.wifiOnly && !unmetered -> Decision.WAIT_WIFI
        freeBytes in 0 until r.minFreeMb.toLong() * 1024 * 1024 -> Decision.WAIT_STORAGE
        else -> Decision.DOWNLOAD
    }

    private fun prefs(c: Context) =
        c.applicationContext.getSharedPreferences(dev.asfakul.yumeiro.profiles.Profiles.prefsName(c.applicationContext, PREFS), Context.MODE_PRIVATE)

    /** Reads the open profile's rules (cheap once read). */
    @Synchronized
    fun init(c: Context): Rules {
        val id = runCatching { dev.asfakul.yumeiro.profiles.Profiles.currentId(c) }.getOrDefault("")
        if (loadedFor == id) return _rules.value
        val p = prefs(c)
        _rules.value = Rules(
            p.getBoolean("enabled", false), p.getBoolean("wifi_only", true),
            p.getInt("min_free_mb", DEFAULT_MIN_FREE_MB), p.getStringSet("titles", emptySet()).orEmpty().toSet(),
        )
        loadedFor = id
        return _rules.value
    }

    @Synchronized
    private fun set(c: Context, change: (Rules) -> Rules) {
        val r = change(init(c))
        _rules.value = r
        prefs(c).edit().putBoolean("enabled", r.enabled).putBoolean("wifi_only", r.wifiOnly)
            .putInt("min_free_mb", r.minFreeMb).putStringSet("titles", HashSet(r.titles)).apply()
    }

    fun setEnabled(c: Context, on: Boolean) = set(c) { it.copy(enabled = on) }
    fun setWifiOnly(c: Context, on: Boolean) = set(c) { it.copy(wifiOnly = on) }
    fun setMinFreeMb(c: Context, mb: Int) = set(c) { it.copy(minFreeMb = mb.coerceIn(128, 65_536)) }
    fun setTitle(c: Context, titleKey: String, on: Boolean) = set(c) { it.copy(titles = if (on) it.titles + titleKey else it.titles - titleKey) }

    /** The network now is not metered (Wi-Fi / Ethernet). */
    fun unmetered(c: Context): Boolean = runCatching {
        val cm = c.getSystemService(android.net.ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }.getOrDefault(false)

    @Synchronized
    internal fun resetForTests() { loadedFor = null; _rules.value = Rules() }
}
