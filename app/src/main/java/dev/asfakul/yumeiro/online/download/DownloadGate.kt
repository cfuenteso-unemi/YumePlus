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
 * Item 85 (owner report: "waiting for a free slot", "1 → 3 at once does nothing"): the one limit for running
 * downloads. Before, a download also waited while ANY other download of the same extension ran, so the setting
 * did nothing for several episodes of one source, and the gate polled every 700 ms.
 *
 * Now: one shared count for the whole queue, sized by [limit] (Settings > Downloads at once), read every time a
 * place is asked for, so a change applies at once (no restart). A waiter wakes on every release or limit change
 * (no polling). The place is given back in the worker's `finally`, on success, failure, stop and cancel; a
 * cancelled waiter takes nothing. First come, first served: waiters are served in arrival order.
 */
class DownloadSlots(private val limit: StateFlow<Int>) {
    private val running = LinkedHashSet<String>()
    private val waiting = ArrayList<String>()
    private val version = MutableStateFlow(0L)
    private val _active = MutableStateFlow(0)
    /** Downloads holding a place now. */
    val active: StateFlow<Int> = _active.asStateFlow()

    /** Waits for a place for [id] (re-entrant: an id that already holds one returns at once). */
    suspend fun acquire(id: String) {
        val held = synchronized(this) { (id in running).also { if (!it) waiting += id } }
        if (held) return
        try {
            combine(version, limit) { _, n -> n }.first { n -> tryTake(id, n) }
        } finally {
            // A waiter that leaves (cancelled, or served) moves the others up: let them look again.
            synchronized(this) { waiting.remove(id) }
            version.update { it + 1 }
        }
    }

    private fun tryTake(id: String, n: Int): Boolean = synchronized(this) {
        if (id in running) return true
        val free = n.coerceAtLeast(1) - running.size
        // Only the first [free] waiters may take a place, so a late arrival never jumps the queue.
        if (free <= 0 || waiting.indexOf(id) !in 0 until free) return false
        running += id; waiting.remove(id); _active.value = running.size; true
    }

    /** Gives [id]'s place back (safe to call twice, or for an id that never got one). */
    fun release(id: String) {
        synchronized(this) { running.remove(id); waiting.remove(id); _active.value = running.size }
        version.update { it + 1 }
    }

    /** Ids waiting for a place, in order (diagnostics, tests). */
    fun waitingNow(): List<String> = synchronized(this) { waiting.toList() }
    fun runningNow(): Set<String> = synchronized(this) { running.toSet() }
}

/** The app's download gate: [DownloadSlots] sized by [DownloadSettings.parallel]. */
internal object DownloadGate {
    val slots = DownloadSlots(DownloadSettings.parallel)
    suspend fun acquire(id: String) = slots.acquire(id)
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
