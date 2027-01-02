/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.download

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update

/**
 * The global [limit] applies to all downloads. A positive [perKey] also caps each extension.
 * Waiters wake on release or settings changes, in arrival order among eligible downloads.
 * The worker releases its place in finally, and cancelled waiters leave the queue immediately.
 */
class DownloadSlots(private val limit: StateFlow<Int>, private val perKey: StateFlow<Int> = MutableStateFlow(0),
    private val sources: StateFlow<Int> = MutableStateFlow(Int.MAX_VALUE),
) {
    private val running = LinkedHashSet<String>()
    private val waiting = ArrayList<String>()
    /** forkbycarl: the extension each download belongs to (null = none, e.g. YouTube). */
    private val keys = HashMap<String, String?>()
    private val version = MutableStateFlow(0L)
    private val _active = MutableStateFlow(0)
    /** Downloads holding a place now. */
    val active: StateFlow<Int> = _active.asStateFlow()

    /**
     * Waits for a place for [id] (re-entrant: an id that already holds one returns at once). [key] is its extension:
     * when [perKey] is above 0, no more than that many downloads of one extension run together, and the next
     * download of another extension goes first instead of waiting behind them.
     */
    suspend fun acquire(id: String, key: String? = null) {
        val held = synchronized(this) { (id in running).also { if (!it) { waiting += id; keys[id] = key } } }
        if (held) return
        try {
            combine(version, limit, perKey, sources) { _, n, k, s -> Triple(n, k, s) }
                .first { (n, k, s) -> tryTake(id, n, k, s) }
        } finally {
            // A waiter that leaves (cancelled, or served) moves the others up: let them look again.
            synchronized(this) {
                waiting.remove(id)
                if (id !in running) keys.remove(id)
            }
            version.update { it + 1 }
        }
    }

    private fun tryTake(id: String, n: Int, perExtension: Int, maxSources: Int): Boolean = synchronized(this) {
        if (id in running) return@synchronized true
        var free = n.coerceAtLeast(1) - running.size
        val used = HashMap<String, Int>()
        for (r in running) keys[r]?.let { used[it] = (used[it] ?: 0) + 1 }
        // The first [free] waiters may take a place, so a late arrival never jumps the queue. One whose extension is
        // full is skipped (it takes no place), so it cannot hold back the other extensions.
        for (w in ArrayList(waiting)) {
            if (free <= 0) return@synchronized false
            val k = keys[w]
            if (k != null && k !in used && used.size >= maxSources) continue
            if (perExtension > 0 && k != null && (used[k] ?: 0) >= perExtension) continue
            if (w == id) { running += id; waiting.remove(id); _active.value = running.size; return@synchronized true }
            free--
            if (k != null) used[k] = (used[k] ?: 0) + 1
        }
        false
    }

    /** Gives [id]'s place back (safe to call twice, or for an id that never got one). */
    fun release(id: String) {
        synchronized(this) { running.remove(id); waiting.remove(id); keys.remove(id); _active.value = running.size }
        version.update { it + 1 }
    }

    /** Ids waiting for a place, in order (diagnostics, tests). */
    fun waitingNow(): List<String> = synchronized(this) { waiting.toList() }
    fun runningNow(): Set<String> = synchronized(this) { running.toSet() }
}

/** The app's download gate: [DownloadSlots] sized by [DownloadSettings.parallel] and [DownloadSettings.perExtension]. */
internal object DownloadGate {
    val slots = DownloadSlots(DownloadSettings.parallel, DownloadSettings.perExtension, DownloadPolicy.sourceLimit)
    suspend fun acquire(id: String, key: String? = null) = slots.acquire(id, key)
    fun release(id: String) = slots.release(id)
}

/**
 * Item 85 C4: a high-performance Wi-Fi lock while a download runs, so the radio does not drop to power save with
 * the screen off (WorkManager already holds a partial wake lock for a running worker). Reference-counted by
 * Android; each download takes its own and gives it back in the worker's `finally`.
 */
internal object DownloadLocks {
    @Suppress("DEPRECATION") // WIFI_MODE_FULL_HIGH_PERF: the replacement (LOW_LATENCY) only works with the screen on
    fun wifi(c: android.content.Context): android.net.wifi.WifiManager.WifiLock? = runCatching {
        val wm = c.applicationContext.getSystemService(android.content.Context.WIFI_SERVICE) as android.net.wifi.WifiManager
        wm.createWifiLock(android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF, "yumeiro:download").apply { setReferenceCounted(false); acquire() }
    }.getOrNull()

    fun release(lock: android.net.wifi.WifiManager.WifiLock?) { runCatching { if (lock?.isHeld == true) lock.release() } }
}
