/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.diagnostics

import android.app.ActivityManager.RunningAppProcessInfo
import android.app.ApplicationExitInfo
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * r62 (P0 "the app closes by itself"): which of Android's exit records become a crash report, and the one-line
 * "previous process ended" entry the diagnostics log gets on every start. Pure, so every reason is unit-tested.
 *
 * 2.7.1 reported only ANR, native crashes and foreground low-memory kills. A Pixel 6a died on screen at 12:50 with
 * no report at all (REASON_SIGNALED / OTHER / … were dropped). Now every exit while the user could see or hear the
 * app (on screen, playing / downloading with a foreground service, picture-in-picture) is reported, except the
 * ones that are the user's own doing (swiped away, force stop, update) and the app's own clean restart.
 */
object ExitReasons {
    /** Reasons that are the user's or the installer's own doing: never a report. */
    private val NORMAL = setOf(
        ApplicationExitInfo.REASON_USER_REQUESTED, ApplicationExitInfo.REASON_USER_STOPPED,
        ApplicationExitInfo.REASON_PACKAGE_UPDATED, ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE,
    )

    /** True while the user could see or hear the process (foreground, foreground service, visible / PiP). */
    fun userFacing(importance: Int): Boolean = importance in 1..RunningAppProcessInfo.IMPORTANCE_VISIBLE

    /**
     * The report kind for one exit record, or null when it is not a problem. [handlerWrote]: the app's own crash
     * handler already wrote a report for this death (a Kotlin crash), so REASON_CRASH is not written twice.
     */
    fun kind(reason: Int, importance: Int, status: Int = 0, handlerWrote: Boolean = false): String? = when (reason) {
        ApplicationExitInfo.REASON_ANR -> "Freeze"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "Native crash"
        ApplicationExitInfo.REASON_CRASH -> if (handlerWrote) null else "Crash"
        ApplicationExitInfo.REASON_SIGNALED -> signaled(importance, handlerWrote)
        ApplicationExitInfo.REASON_LOW_MEMORY -> if (userFacing(importance)) "Out of memory" else null
        in NORMAL -> null
        // Restart.now() (after a restore) exits with 0; an extension's System.exit(n) or a failed start is not 0.
        ApplicationExitInfo.REASON_EXIT_SELF -> if (userFacing(importance) && status != 0) "Closed by code" else null
        else -> if (userFacing(importance)) "Closed unexpectedly" else null
    }

    /**
     * r76: after writing its report the crash handler opens the recovery screen and ends its own process
     * (CrashRecovery.showAndEnd → killProcess), which Android records as SIGNALED: not a second report.
     */
    private fun signaled(importance: Int, handlerWrote: Boolean): String? =
        if (handlerWrote || !userFacing(importance)) null else "Closed unexpectedly"

    private val NAMES: Map<Int, String> = mapOf(
        ApplicationExitInfo.REASON_UNKNOWN to "UNKNOWN",
        ApplicationExitInfo.REASON_EXIT_SELF to "EXIT_SELF",
        ApplicationExitInfo.REASON_SIGNALED to "SIGNALED",
        ApplicationExitInfo.REASON_LOW_MEMORY to "LOW_MEMORY",
        ApplicationExitInfo.REASON_CRASH to "CRASH",
        ApplicationExitInfo.REASON_CRASH_NATIVE to "CRASH_NATIVE",
        ApplicationExitInfo.REASON_ANR to "ANR",
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE to "INITIALIZATION_FAILURE",
        ApplicationExitInfo.REASON_PERMISSION_CHANGE to "PERMISSION_CHANGE",
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE to "EXCESSIVE_RESOURCE_USAGE",
        ApplicationExitInfo.REASON_USER_REQUESTED to "USER_REQUESTED",
        ApplicationExitInfo.REASON_USER_STOPPED to "USER_STOPPED",
        ApplicationExitInfo.REASON_DEPENDENCY_DIED to "DEPENDENCY_DIED",
        ApplicationExitInfo.REASON_OTHER to "OTHER",
        ApplicationExitInfo.REASON_FREEZER to "FREEZER",
        ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE to "PACKAGE_STATE_CHANGE",
        ApplicationExitInfo.REASON_PACKAGE_UPDATED to "PACKAGE_UPDATED",
    )

    fun name(reason: Int): String = NAMES[reason] ?: "REASON_$reason"

    /** What the status number means for this reason (a signal number for SIGNALED / native crashes). */
    fun statusText(reason: Int, status: Int): String = when (reason) {
        ApplicationExitInfo.REASON_SIGNALED, ApplicationExitInfo.REASON_CRASH_NATIVE -> "signal $status" + (SIGNALS[status]?.let { " ($it)" } ?: "")
        else -> "status $status"
    }

    private val SIGNALS = mapOf(6 to "SIGABRT", 9 to "SIGKILL", 11 to "SIGSEGV", 7 to "SIGBUS", 5 to "SIGTRAP", 4 to "SIGILL", 15 to "SIGTERM", 3 to "SIGQUIT")

    fun importanceText(i: Int): String = when {
        i <= 0 -> "unknown"
        i <= RunningAppProcessInfo.IMPORTANCE_FOREGROUND -> "foreground (on screen)"
        i <= RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE -> "foreground service (playing / downloading)"
        i <= RunningAppProcessInfo.IMPORTANCE_VISIBLE -> "visible (picture-in-picture or behind a dialog)"
        i <= RunningAppProcessInfo.IMPORTANCE_PERCEPTIBLE -> "perceptible"
        i <= RunningAppProcessInfo.IMPORTANCE_SERVICE -> "background service"
        else -> "background / cached"
    }

    /** One exit record as the app sees it (a copy, so tests need no ApplicationExitInfo). */
    data class Exit(
        val reason: Int, val status: Int, val importance: Int, val description: String?,
        val pssKb: Long, val rssKb: Long, val at: Long, val process: String,
    )

    @androidx.annotation.RequiresApi(30)
    fun of(e: ApplicationExitInfo) = Exit(e.reason, e.status, e.importance, e.description, e.pss, e.rss, e.timestamp, e.processName)

    /** The diagnostics line written on every start about how the previous process ended. Pure. */
    fun previousLine(e: Exit, zone: java.util.TimeZone = java.util.TimeZone.getDefault()): String {
        val df = SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).apply { timeZone = zone }
        return "ended: ${name(e.reason)}" + (e.description?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "") +
            " at ${df.format(Date(e.at))} · ${statusText(e.reason, e.status)} · ${importanceText(e.importance)}" +
            " · PSS ${e.pssKb / 1024} MB · RSS ${e.rssKb / 1024} MB" + if (kind(e.reason, e.importance, e.status) != null) " · reported" else ""
    }

    /** The first lines of the report body for a reported exit. Pure. */
    fun reportHead(e: Exit, kind: String): String =
        "$kind: Android ended the process (${name(e.reason)}, ${statusText(e.reason, e.status)})" +
            (e.description?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "") + "\n" +
            "Importance at exit: ${importanceText(e.importance)} · PSS ${e.pssKb / 1024} MB · RSS ${e.rssKb / 1024} MB · " +
            "status ${e.status} · process ${e.process}"

    /** Kotlin crash reports the handler wrote shortly before [at] (so REASON_CRASH is not reported twice). Pure. */
    fun handlerWrote(reportTimes: List<Long>, at: Long): Boolean = reportTimes.any { it in (at - 20_000L)..(at + 2_000L) }
}
