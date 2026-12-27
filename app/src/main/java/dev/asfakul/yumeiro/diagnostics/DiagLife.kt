/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.diagnostics

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.SystemClock

/**
 * r48 item 30: the app's lifecycle for the diagnostics log: start (with how long the first screen took),
 * screens created / closed, going to the background and back. In release builds the main-thread watchdog
 * runs only while a screen is shown (a one-second tick, no work in the background).
 */
object DiagLife : Application.ActivityLifecycleCallbacks {
    @Volatile private var installed = false
    private var started = 0
    private var firstShown = false
    /** r62: uptime when the first screen was created (the startup metric is measured from here on a warm process). */
    private var firstCreated = 0L

    fun install(app: Application) {
        if (installed) return
        installed = true
        val ver = dev.asfakul.yumeiro.BuildConfig.VERSION_NAME
        DiagLog.log(DiagLog.Cat.LIFECYCLE, "app", "started · $ver · Android ${android.os.Build.VERSION.RELEASE}")
        app.registerActivityLifecycleCallbacks(this)
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
        if (firstCreated == 0L) firstCreated = SystemClock.uptimeMillis()
        DiagLog.log(DiagLog.Cat.LIFECYCLE, activity.javaClass.simpleName, if (savedInstanceState != null) "recreated" else "opened")
    }

    override fun onActivityResumed(activity: Activity) {
        if (firstShown) return
        firstShown = true
        runCatching { dev.asfakul.yumeiro.online.BackgroundLoad.onFirstScreen(activity) } // r50 item 49
        val (slow, msg) = startupLine(android.os.Process.getStartUptimeMillis(), firstCreated, SystemClock.uptimeMillis())
        DiagLog.log(if (slow) DiagLog.Cat.PERFORMANCE else DiagLog.Cat.LIFECYCLE, "startup", msg)
    }

    override fun onActivityStarted(activity: Activity) {
        started++
        if (started == 1) {
            DiagLog.log(DiagLog.Cat.LIFECYCLE, "app", "on screen")
            MemoryWatch.onForeground()
            if (!dev.asfakul.yumeiro.BuildConfig.DEBUG) runCatching { MainThreadWatchdog.start() }
            runCatching { WebViewQuiet.start() } // r62: no WebView draws under the full-screen player
        }
    }

    override fun onActivityStopped(activity: Activity) {
        started = (started - 1).coerceAtLeast(0)
        if (started == 0 && !activity.isChangingConfigurations) {
            DiagLog.log(DiagLog.Cat.LIFECYCLE, "app", "in the background")
            if (!dev.asfakul.yumeiro.BuildConfig.DEBUG) runCatching { MainThreadWatchdog.stop() }
            runCatching { WebViewQuiet.stop() }
        }
    }

    override fun onActivityDestroyed(activity: Activity) {
        if (!activity.isChangingConfigurations) DiagLog.log(DiagLog.Cat.LIFECYCLE, activity.javaClass.simpleName, "closed")
    }

    /** Background starts longer ago than this are a warm process, not a slow start. */
    private const val WARM_AFTER_MS = 10_000L

    /**
     * Pure. r62: "first screen after 1746027 ms" (Pixel 6a 12:48) was a process started at 12:12 for background work
     * whose screen opened 29 min later. When the screen was created more than [WARM_AFTER_MS] after the process
     * started, the time is measured from the screen's creation and the line says so; only that time can be slow.
     */
    internal fun startupLine(processStart: Long, created: Long, resumed: Long): Pair<Boolean, String> {
        val c = if (created <= 0L) resumed else created
        return if (c - processStart > WARM_AFTER_MS) {
            val ms = resumed - c
            (ms > 5_000) to "first screen after $ms ms (process already running ${(c - processStart) / 1000} s for background work)"
        } else {
            val ms = resumed - processStart
            (ms > 5_000) to "first screen after $ms ms"
        }
    }

    override fun onActivityPaused(activity: Activity) {}
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
}
