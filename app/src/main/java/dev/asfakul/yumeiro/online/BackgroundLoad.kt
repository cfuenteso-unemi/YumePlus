/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

import android.app.ActivityManager
import android.content.Context
import java.io.File
import java.util.zip.ZipFile

// Precompiled once (see docs/STABILITY-R15.md).

/**
 * r48 item 34: which extensions may load while the process runs only background work.
 *
 * Owner freeze log freeze-1796958075974 (v2.6.1): a WorkManager job started the process without a screen, the engine
 * loaded every enabled CloudStream plugin, and StreamPlay's load posted `new WebView()` to the main thread
 * (com.phisher98.EnmaDecryptor.startInit). Chromium's first start in a background-priority process is slow; the main
 * thread stayed busy past JobScheduler's stop deadline and Android reported an ANR ("No response to onStopJob").
 *
 * Yumeiro can't change the plugin, so a plugin whose code constructs a WebView waits until the app has a screen (or a
 * foreground service, where a short main-thread start is fine). Everything else loads as before.
 */
object BackgroundLoad {
    private const val WEBVIEW_INIT = "Landroid/webkit/WebView;-><init>"
    private const val PREFS = "yu_ext_bgload"

    /** Keys of enabled extensions held back in this process; [ExtensionManager.loadWaiting] loads them later. */
    val waiting: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    /** Device tests: force the background answer. */
    @Volatile var testBackground: Boolean? = null

    /**
     * True when the process has no visible activity and no foreground service (importance worse than
     * IMPORTANCE_FOREGROUND_SERVICE), i.e. only background jobs run.
     */
    fun mustWait(context: Context): Boolean {
        testBackground?.let { return it }
        if (dev.asfakul.yumeiro.update.AppVisibility.isForeground) return false
        if (com.lagradost.cloudstream3.CommonActivity.activity != null) return false
        val info = ActivityManager.RunningAppProcessInfo()
        runCatching { ActivityManager.getMyMemoryState(info) }.onFailure { return false }
        return importanceIsBackground(info.importance)
    }

    /**
     * r50 item 49 (v2.6.2 diagnostics, TECNO KC2 · Android 9: "first screen after 13435 ms", then the main thread
     * not responding for 6748 ms and 2518 ms · extension · framework only). A plugin that builds a WebView posts
     * `new WebView()` to the main thread from its load; Chromium's cold start there takes seconds on a low-end phone
     * and landed on the app's start. Those plugins now also wait until the first screen is up, the main thread
     * is idle and a short settle time ([settleDelayMs]) has passed; [ExtensionManager.loadWaiting] then loads them.
     */
    @Volatile var settled: Boolean = false
        private set
    /** Uptime (ms) of the first screen and of the settle; 0 until then. Device tests read them. */
    @Volatile var firstScreenAt: Long = 0L
        private set
    @Volatile var settledAt: Long = 0L
        private set
    /** Device tests: force the settle answer. */
    @Volatile var testSettled: Boolean? = null

    /**
     * r53 item 15: a library update check made itself a foreground service (its "Checking for new episodes" notice)
     * while no screen is open. Plugins held back in this process may load then: there is no screen to keep smooth and
     * the main thread is free. Before this, a background check skipped every followed title of those plugins.
     */
    @Volatile var checkInForeground: Boolean = false

    /** Pure → unit tested: the settle answer, with a screenless foreground check counting as settled. */
    internal fun settledFor(settled: Boolean, checkInForeground: Boolean, noScreen: Boolean): Boolean =
        settled || (checkInForeground && noScreen)

    fun isSettled(): Boolean = testSettled ?: settledFor(
        settled, checkInForeground,
        checkInForeground && !dev.asfakul.yumeiro.update.AppVisibility.isForeground && com.lagradost.cloudstream3.CommonActivity.activity == null,
    )

    /** Pure → unit tested: low-end phones get longer, their first seconds are the busiest. */
    internal fun settleDelayMs(lowEnd: Boolean): Long = if (lowEnd) 6_000L else 2_000L

    /** Pure → unit tested: whether a plugin is held back now. */
    internal fun holdBack(background: Boolean, settled: Boolean, buildsWebViews: () -> Boolean): Boolean =
        (background || !settled) && buildsWebViews()

    /** Whether [file]'s plugin waits now (the file is read only when the answer depends on it). */
    fun holdsBack(context: Context, file: File): Boolean =
        holdBack(mustWait(context), isSettled()) { buildsWebViews(context, file) }

    /** Called once, when the first screen is resumed (DiagLife). Settles after the delay at the next idle main thread. */
    fun onFirstScreen(context: Context) {
        if (firstScreenAt != 0L) return
        firstScreenAt = android.os.SystemClock.uptimeMillis()
        val app = context.applicationContext
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        val settle = Runnable {
            if (settled) return@Runnable
            settledAt = android.os.SystemClock.uptimeMillis()
            settled = true
            runCatching { ExtensionManager.loadWaiting(app) }
        }
        main.postDelayed({
            android.os.Looper.myQueue().addIdleHandler { settle.run(); false }
            main.postDelayed(settle, 4_000L) // never idle (an endless animation): settle anyway
        }, settleDelayMs(dev.asfakul.yumeiro.DeviceClass.lowEnd))
    }

    /** Pure → unit tested. */
    internal fun importanceIsBackground(importance: Int): Boolean =
        importance > ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE

    /** Whether the plugin file's code constructs a WebView. Cached per file (name, size, time); read once per build. */
    fun buildsWebViews(context: Context, file: File): Boolean {
        val id = "${file.name}|${file.length()}|${file.lastModified()}"
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.contains(id)) return prefs.getBoolean(id, false)
        val answer = runCatching { referencesWebViewInit(file) }.getOrDefault(true) // unreadable → treat as risky
        prefs.edit().apply { prefs.all.keys.filter { it.startsWith(file.name + "|") }.forEach { remove(it) } }.putBoolean(id, answer).apply()
        return answer
    }

    internal fun referencesWebViewInit(file: File): Boolean = ZipFile(file).use { zip ->
        zip.entries().asSequence().filter { isDexEntry(it.name) }.any { e ->
            val bytes = zip.getInputStream(e).use { it.readBytes() }
            WEBVIEW_INIT in ExtensionScanner.parseDex(bytes).methods
        }
    }
}

/** "classes.dex", "classes2.dex" …: the plugin's code (no Regex: this file's statics would compile it on main). */
internal fun isDexEntry(name: String): Boolean =
    name.startsWith("classes") && name.endsWith(".dex") && name.removePrefix("classes").removeSuffix(".dex").all(Char::isDigit)
