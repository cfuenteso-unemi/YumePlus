/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.diagnostics

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/**
 * r62 (Galaxy A35 native crash at PSS 1012 MB after five TRIM 15 callbacks): the process gives memory back by itself
 * when it grows past a ceiling, instead of waiting for Android (or the WebView's renderer) to end it.
 */
object MemoryCeiling {
    private const val MB = 1024L * 1024L
    private const val REPEAT_MS = 5 * 60_000L
    @Volatile private var lastHighAt = 0L

    /** A quarter of the phone's RAM, between 384 MB and 768 MB (a 6 GB Galaxy A35 died at 1012 MB). Pure. */
    internal fun ceilingMb(totalRamMb: Long): Long = (totalRamMb / 4).coerceIn(384L, 768L)

    /** "java=…M nativeP=…M graphics=…M code=…M other=…M" from the full memory info (smaps; background thread only). */
    fun breakdown(): String = runCatching {
        val mi = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }
        fun stat(k: String) = (mi.getMemoryStat(k)?.toLongOrNull() ?: -1L) / 1024
        "java=${stat("summary.java-heap")}M nativeP=${stat("summary.native-heap")}M graphics=${stat("summary.graphics")}M " +
            "code=${stat("summary.code")}M other=${stat("summary.private-other")}M"
    }.getOrDefault("")

    private fun totalRamMb(c: Context): Long = runCatching {
        val am = c.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        ActivityManager.MemoryInfo().also { am?.getMemoryInfo(it) }.totalMem / MB
    }.getOrDefault(0L)

    /** Over the ceiling (at most once per 5 min): log where the memory is, drop decoded images and hidden pages. */
    fun check(c: Context, pssMb: Long, note: (String) -> Unit) {
        val total = totalRamMb(c)
        val now = SystemClock.elapsedRealtime()
        val due = lastHighAt == 0L || now - lastHighAt >= REPEAT_MS
        if (total <= 0 || pssMb < ceilingMb(total) || !due) return
        lastHighAt = now
        val ceiling = ceilingMb(total)
        note("pressure: process ${pssMb}M over ${ceiling}M — clearing image memory, hidden pages")
        runCatching {
            DiagLog.log(
                DiagLog.Cat.PERFORMANCE, "memory",
                "process uses $pssMb MB (over $ceiling MB) · ${breakdown()} · ${WebViewQuiet.summary()} · images and hidden pages freed",
                key = "pss-ceiling",
            )
        }
        runCatching { coil.Coil.imageLoader(c).memoryCache?.clear() }
        Handler(Looper.getMainLooper()).post {
            runCatching { dev.asfakul.yumeiro.ui.screens.sites.WebsiteTab.trim(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL) }
            runCatching { dev.asfakul.yumeiro.player.PlaybackSession.releaseIfDetached() }
            runCatching { dev.asfakul.yumeiro.ui.screens.manga.trimMangaPages(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL) }
        }
    }
}
