/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.diagnostics

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import dev.asfakul.yumeiro.BuildConfig
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Round 2, order 7: crash reports kept on the phone.
 *
 * Every crash (Kotlin/Java exception on any thread) is written to `files/crash/` before the app
 * closes; on the next start Android's own exit records (API 30+) add native crashes and "app not
 * responding" freezes the handler can't see. Nothing leaves the phone by itself: Settings →
 * Crash reports lists them so the user can read, copy or share one with the developer, or delete
 * them. Reports hold the app version, device model, Android version, thread and stack trace;
 * no account names, tokens, URLs with keys or file contents (see [scrub]).
 */
object CrashLog {
    private const val DIR = "crash"
    private const val KEEP = 25
    private const val TAG = "YuCrashLog"
    private const val PREFS = "yumeiro_crashlog"
    @Volatile private var dir: File? = null
    @Volatile private var appContext: Context? = null
    /** R15: released first when the app runs out of Java heap, so the report itself can still be written. */
    @Volatile private var reserve: ByteArray? = null

    data class Report(val file: File, val time: Long, val kind: String, val headline: String)

    /** Call first in Application.onCreate. A crash the user saw ends on [CrashRecovery]; any other goes on to the previous handler. */
    fun install(context: Context) {
        val d = File(context.filesDir, DIR).apply { mkdirs() }
        dir = d
        appContext = context.applicationContext
        reserve = ByteArray(512 * 1024)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            reserve = null
            runCatching { DiagLog.log(DiagLog.Cat.CRASH, "thread ${thread.name}", error.javaClass.simpleName + (error.message?.let { ": $it" } ?: "")); DiagLog.flushNow() }
            val oom = generateSequence(error) { it.cause }.any { it is OutOfMemoryError }
            // 22-Dec item 72 C: a crash before the main screen was stable counts toward Safe Mode.
            appContext?.let { c -> runCatching { StartupGuard.crashed(c) } }
            runCatching {
                val f = write(d, if (oom) "Out of memory" else "Crash", "Thread: ${thread.name}", error,
                    body = tr(R.string.last_memory_thread_samples, "\n\n--- Last memory / thread samples ---\n") + runCatching { MemoryWatch.currentTrail() }.getOrDefault(""))
                // R15 (Phase 5): the report is copied to Downloads right away; the user doesn't have to open Settings.
                appContext?.let { CrashExport.export(it, f) }
            }
            // Item 70 A/B: a crash the user saw ends on Yumeiro's own recovery screen (Try again), not Android's dialog.
            val recovered = runCatching {
                val c = appContext
                // Unit tests (Robolectric) share one JVM with Gradle: ending "the process" there ends the whole test run.
                if (c != null && android.os.Build.FINGERPRINT != "robolectric" && CrashRecovery.shouldShow(CrashRecovery.onScreenNow(), dev.asfakul.yumeiro.backup.Restart.isRestartProcess(c))) {
                    CrashRecovery.showAndEnd(c, if (oom) "Out of memory" else "Crash"); true
                } else false
            }.getOrDefault(false)
            if (!recovered) previous?.uncaughtException(thread, error)
        }
        (context.applicationContext as? android.app.Application)?.let { app -> runCatching { CrashRecovery.watch(app) } }
        Thread({
            runCatching { importExitReasons(context) }
            runCatching { CrashExport.exportPending(context) }
        }, "yu-crashlog").apply { priority = Thread.MIN_PRIORITY }.start()
    }

    /** A problem that was caught (an extension crash the app survived), kept for the developer too. */
    fun nonFatal(where: String, error: Throwable) {
        runCatching { DiagLog.error(where, error, if (where.contains("extension", true) || where.contains("plugin", true)) DiagLog.Cat.FEATURE else DiagLog.Cat.ERROR) }
        val d = dir ?: return
        runCatching { write(d, "Handled", where, error) }
    }

    /**
     * Item 70 C: the main thread is frozen right now; kept as a "Freeze" report with its stack (written before an ANR
     * kill). One report per frozen place a minute, and at most [FREEZE_CAP] in [FREEZE_WINDOW_MS]: a stuck app must not
     * fill the 25 slots, and one freeze (a slow first draw) must not hide a different one right after it.
     */
    fun freeze(where: String, mainStack: Array<StackTraceElement>) {
        val d = dir ?: run { android.util.Log.w(TAG, "freeze report skipped: not installed"); return }
        val key = freezeGate.keyOf(mainStack)
        if (!freezeGate.allow(key, android.os.SystemClock.uptimeMillis())) { android.util.Log.i(TAG, "freeze report skipped (rate limit): $key"); return }
        val trace = MainThreadFrozen(where).apply { stackTrace = mainStack }
        runCatching { write(d, "Freeze", where, trace) }
            .onSuccess { android.util.Log.i(TAG, "freeze report written: ${it.name} (${it.length()} bytes)") }
            .onFailure { android.util.Log.w(TAG, "freeze report not written", it) }
    }

    /** Pure rate limit for [freeze] (unit-tested). */
    internal class FreezeGate(private val samePlaceMs: Long = 60_000L, private val cap: Int = FREEZE_CAP, private val windowMs: Long = FREEZE_WINDOW_MS) {
        private val lastByKey = HashMap<String, Long>()
        private val recent = ArrayDeque<Long>()

        /** The frozen place: the first app frame, else the top frame. */
        fun keyOf(stack: Array<StackTraceElement>): String =
            (stack.firstOrNull { it.className.startsWith("dev.asfakul.") } ?: stack.firstOrNull())?.let { "${it.className}.${it.methodName}" } ?: "?"

        @Synchronized fun allow(key: String, now: Long): Boolean {
            while (recent.isNotEmpty() && now - recent.first() >= windowMs) recent.removeFirst()
            val last = lastByKey[key]
            val ok = (last == null || now - last >= samePlaceMs) && recent.size < cap
            if (ok) { lastByKey[key] = now; recent.addLast(now) }
            return ok
        }
    }

    private const val FREEZE_CAP = 3
    private const val FREEZE_WINDOW_MS = 10 * 60_000L
    private val freezeGate = FreezeGate()

    /** Carries the frozen main thread's stack in a report; never thrown. */
    class MainThreadFrozen(message: String) : Throwable(message)

    fun list(context: Context): List<Report> =
        (File(context.filesDir, DIR).listFiles { f -> f.name.endsWith(".txt") } ?: emptyArray())
            .sortedByDescending { it.lastModified() }
            .map { f ->
                val lines = runCatching { f.useLines { it.take(12).toList() } }.getOrDefault(emptyList())
                Report(f, f.lastModified(), lines.firstOrNull { it.startsWith("Kind: ") }?.removePrefix("Kind: ") ?: "Crash",
                    lines.firstOrNull { it.startsWith("Error: ") }?.removePrefix("Error: ") ?: f.name)
            }

    fun clear(context: Context) { File(context.filesDir, DIR).listFiles()?.forEach { it.delete() } }

    internal fun write(d: File, kind: String, where: String, error: Throwable?, body: String? = null, at: Long = System.currentTimeMillis()): File {
        d.mkdirs()
        val sw = StringWriter()
        error?.printStackTrace(PrintWriter(sw))
        val text = buildString {
            append(tr(R.string.yumeiro_crash_report, "Yumeiro crash report\n"))
            append("Kind: ").append(kind).append('\n')
            append("Error: ").append(scrub(error?.let { it.javaClass.name + (it.message?.let { m -> ": $m" } ?: "") } ?: body?.lineSequence()?.firstOrNull().orEmpty()).take(300)).append('\n')
            // Item 70 B: the typed kind and severity (Network, Parse, Auth, Player, Extension, Storage, Unknown).
            error?.let { e ->
                runCatching { YuError.of(e, uncaught = kind == "Crash" || kind == "Out of memory", isExtension = dev.asfakul.yumeiro.online.ExtensionGuard::isFromExtension) }
                    .getOrNull()?.let { append("Type: ").append(it.toString()).append('\n') }
            }
            append("When: ").append(stamp(at)).append('\n')
            append("Where: ").append(where).append('\n')
            append("App: ").append(BuildConfig.VERSION_NAME).append(" (").append(BuildConfig.VERSION_CODE).append(") ").append(BuildConfig.FLAVOR).append(' ').append(BuildConfig.BUILD_TYPE).append('\n')
            append("Device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append(" · Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(")\n")
            append("ABI: ").append(Build.SUPPORTED_ABIS.joinToString()).append("\n\n")
            if (error != null) append(scrub(sw.toString()))
            if (body != null) append(scrub(body))
            // r48 item 30: what happened before (the diagnostics log, already scrubbed).
            runCatching { DiagLog.tail(60) }.getOrNull()?.takeIf { it.isNotBlank() }?.let { append("\n\n--- Recent events (diagnostics log) ---\n").append(it).append('\n') }
        }
        val f = File(d, "${kind.lowercase()}-$at.txt")
        f.writeText(text.take(256_000))
        // The report just written is never pruned, even when the wall clock went back (an emulator or a phone after a
        // time sync can stamp older files later than this one).
        (d.listFiles { x -> x.name.endsWith(".txt") && x != f } ?: emptyArray()).sortedByDescending { it.lastModified() }.drop(KEEP - 1).forEach { it.delete() }
        return f
    }

    /** Removes query strings (keys, tokens, signed links) and e-mail addresses. Pure → unit-tested. */
    internal fun scrub(s: String): String = s
        .replace(SCRUB_QUERY, "$1?…")
        .replace(SCRUB_EMAIL, "<email>")
        .replace(SCRUB_SECRET, "$1=…")
    private val SCRUB_QUERY = Regex("""(https?://[^\s?#"']+)\?[^\s"']*""")
    private val SCRUB_EMAIL = Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")
    private val SCRUB_SECRET = Regex("""(?i)(token|key|secret|password|auth)=([^\s&]+)""")

    /**
     * Pure. Which exit records are problems worth a report: see [ExitReasons.kind] (r62: every exit while the app
     * was on screen, playing or visible, not only ANR / native / low memory). FINAL-50 still holds: a low-memory kill
     * of a cached or background process is Android reclaiming memory from an app nobody was using, not a crash.
     */
    internal fun exitKind(reason: Int, importance: Int, status: Int = 0, handlerWrote: Boolean = false): String? =
        ExitReasons.kind(reason, importance, status, handlerWrote)?.let { k ->
            when (k) {
                "Native crash" -> tr(R.string.native_crash, "Native crash")
                "Out of memory" -> tr(R.string.out_of_memory, "Out of memory")
                else -> k
            }
        }

    internal fun importanceName(i: Int): String = when {
        i <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND -> "foreground (on screen)"
        i <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE -> "foreground service (playing / downloading)"
        i <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE -> "visible"
        i <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_SERVICE -> "background service"
        else -> "background / cached"
    }


    /** r61: exits whose report gets the last memory / thread samples (a native crash too: 2.7.1's came at PSS 1012 MB). */
    private val TRAIL_REASONS = setOf(
        ApplicationExitInfo.REASON_LOW_MEMORY, ApplicationExitInfo.REASON_ANR, ApplicationExitInfo.REASON_CRASH_NATIVE,
        // r62: the silent deaths too (a low-memory killer kill shows as SIGNALED on some builds).
        ApplicationExitInfo.REASON_SIGNALED, ApplicationExitInfo.REASON_OTHER, ApplicationExitInfo.REASON_UNKNOWN,
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE, ApplicationExitInfo.REASON_CRASH,
    )

    /**
     * Android's exit records since the last start, once each: a report for every problem ([exitKind]) and, r62, a
     * diagnostics line "previous process ended: …" for the newest exit of the main process, so the log itself shows
     * every death (the Pixel 6a 12:50 death left no trace in 2.7.1).
     */
    private fun importExitReasons(context: Context) {
        if (Build.VERSION.SDK_INT < 30) return
        val am = context.getSystemService(ActivityManager::class.java) ?: return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val seen = prefs.getLong("last_exit", 0L)
        var newest = seen
        val d = dir ?: return
        val trail = MemoryWatch.previousTrail(context)
        val written = (d.listFiles { f -> f.name.endsWith(".txt") } ?: emptyArray()).map { it.lastModified() }
        val fresh = am.getHistoricalProcessExitReasons(context.packageName, 0, 16).filter { it.timestamp > seen }
        fresh.filter { it.processName == context.packageName }.maxByOrNull { it.timestamp }?.let { e ->
            runCatching { DiagLog.log(DiagLog.Cat.LIFECYCLE, "previous process", ExitReasons.previousLine(ExitReasons.of(e))) }
        }
        fresh.forEach { e ->
            newest = maxOf(newest, e.timestamp)
            val x = ExitReasons.of(e)
            val kind = exitKind(e.reason, e.importance, e.status, ExitReasons.handlerWrote(written, e.timestamp)) ?: return@forEach
            val trace = runCatching { e.traceInputStream?.use { TombstoneText.traceText(it.readBytes()) } }.getOrNull()
            // R15: how big the process was and whether the user was looking at it — a background
            // kill to free memory is normal Android behaviour, a foreground one is our bug.
            val body = ExitReasons.reportHead(x, kind) + "\n" + "Android's record: " + e.toString() + "\n\n" +
                (trace ?: tr(R.string.android_kept_no_trace_for_this, "Android kept no trace for this one.")) +
                // FREEZE-4: freezes get the trail too (it holds the "draws home=…" counts before the freeze).
                (if (trail != null && e.reason in TRAIL_REASONS) tr(R.string.last_memory_thread_samples_before_the, "\n\n--- Last memory / thread samples before the kill ---\n%1\$s", trail) else "")
            write(d, kind, "process ${e.processName} · ${ExitReasons.name(e.reason)} · ${e.description.orEmpty()}", null, body, e.timestamp)
        }
        if (newest > seen) prefs.edit().putLong("last_exit", newest).apply()
    }
}

private fun stamp(t: Long) = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US).apply { timeZone = TimeZone.getDefault() }.format(Date(t))
