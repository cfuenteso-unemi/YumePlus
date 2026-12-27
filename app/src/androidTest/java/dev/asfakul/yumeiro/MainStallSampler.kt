/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import java.util.concurrent.atomic.AtomicLong

/**
 * r77 (test only): logs the main thread's stack while it has not answered a ping for [stallMs], so a slow first
 * frame on a device run shows WHAT held the main thread instead of only a long app_time_stats frame.
 */
class MainStallSampler(private val tag: String, private val stallMs: Long = 700L) {
    @Volatile private var running = false
    private val answered = AtomicLong(0L)
    private val main = Handler(Looper.getMainLooper())

    fun start() {
        running = true
        Thread({
            while (running) {
                val sent = SystemClock.elapsedRealtime()
                answered.set(0L)
                main.post { answered.set(SystemClock.elapsedRealtime()) }
                var last = sent
                while (running && answered.get() == 0L) {
                    runCatching { Thread.sleep(100) }
                    val now = SystemClock.elapsedRealtime()
                    if (now - sent >= stallMs && now - last >= stallMs) {
                        last = now
                        val st = Looper.getMainLooper().thread.stackTrace.take(28).joinToString(" <- ") { "${it.className}.${it.methodName}:${it.lineNumber}" }
                        Log.w(tag, "main busy ${now - sent} ms: $st")
                    }
                }
                runCatching { Thread.sleep(100) }
                val now = SystemClock.elapsedRealtime()
                if (now - lastPlayer >= stallMs) { lastPlayer = now; logPlayerThreads() }
            }
        }, "yu-stall-sampler").apply { isDaemon = true }.start()
    }

    private var lastPlayer = 0L

    /** The player's own threads (playback loop, loaders) when they are running, not parked waiting for work. */
    private fun logPlayerThreads() {
        for ((t, st) in Thread.getAllStackTraces()) {
            if (!t.name.startsWith("ExoPlayer") || st.isEmpty()) continue
            val top = st.first()
            if (top.methodName in IDLE) continue
            Log.w(tag, "${t.name} ${t.state}: " + st.take(18).joinToString(" <- ") { "${it.className}.${it.methodName}:${it.lineNumber}" })
        }
    }

    fun stop() { running = false }

    private companion object { val IDLE = setOf("park", "wait", "nativePollOnce", "sleep") }
}
