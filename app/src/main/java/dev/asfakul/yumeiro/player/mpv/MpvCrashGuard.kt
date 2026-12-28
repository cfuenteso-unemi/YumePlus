/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player.mpv

import android.content.Context
import java.io.File

/**
 * Item 70 (spec C): a crash inside libmpv (native code) ends the whole app with no Kotlin handler, and the next open of
 * the same video started on mpv again: a crash loop. [MpvPlayer] keeps a marker file (process id + address) while it
 * has a video loaded and removes it on stop / release. A marker left by another process means that process died with
 * mpv busy on that video; the video then plays on Media3 for the rest of this run, and the user is told once.
 *
 * On Android 11+ the death must also be a crash (native, Kotlin or a kill signal) by ApplicationExitInfo, so a normal
 * system kill in the background never moves a video off mpv. Below 11 there is no exit record: any death counts.
 */
object MpvCrashGuard {
    private const val FILE = "mpv_playing"

    /** Addresses whose last mpv run ended in a crash (this process run). */
    private val blocked = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    @Volatile private var checked = false
    @Volatile private var pendingNotice: String? = null

    /** Pure: a marker [markerPid] (null = none) left behind means a crash when it is not ours and the exit allows it. */
    fun crashedLastTime(markerPid: Int?, myPid: Int, exitWasCrash: Boolean?): Boolean =
        markerPid != null && markerPid != myPid && exitWasCrash != false

    /** Native thread, just before libmpv loads [address]. A plain file write: it must be on disk before a crash. */
    fun playing(context: Context, address: String) {
        runCatching { File(context.filesDir, FILE).writeText("${android.os.Process.myPid()}\n$address") }
    }

    /** Native thread, after libmpv stopped or closed: nothing is in flight. */
    fun stopped(context: Context) {
        runCatching { File(context.filesDir, FILE).delete() }
    }

    /** Whether [addresses] (the video's key, its address) must stay on Media3. Reads the marker once per run. */
    fun blocked(context: Context, vararg addresses: String?): Boolean {
        if (!checked) check(context)
        return addresses.any { it != null && it in blocked }
    }

    /** The message is shown once, for the first blocked video opened. */
    fun takeNotice(): String? = pendingNotice.also { pendingNotice = null }

    /** Startup (yu-startup thread): reads the marker and the exit record there, so the first video never does on main. */
    fun warm(context: Context) { if (!checked) check(context) }

    /** Locked, and [checked] is set only when done: a caller never sees "checked" while the marker is half read. */
    @Synchronized private fun check(context: Context) {
        if (checked) return
        try { readMarker(context) } finally { checked = true }
    }

    private fun readMarker(context: Context) {
        val f = File(context.filesDir, FILE)
        val lines = runCatching { if (f.exists()) f.readLines() else null }.getOrNull() ?: return
        val pid = lines.getOrNull(0)?.trim()?.toIntOrNull()
        val address = lines.getOrNull(1)?.trim().orEmpty()
        if (crashedLastTime(pid, android.os.Process.myPid(), pid?.let { exitWasCrash(context, it) }) && address.isNotEmpty()) {
            blocked += address
            pendingNotice = address
            dev.asfakul.yumeiro.diagnostics.DiagLog.log(dev.asfakul.yumeiro.diagnostics.DiagLog.Cat.CRASH, "mpv", "the last run ended inside mpv; that video plays on Media3 this run")
        }
        // Not ours: either it pointed at a crash (now remembered) or it was stale.
        if (pid != android.os.Process.myPid()) runCatching { f.delete() }
    }

    /** Android 11+: how process [pid] ended (null = no record). */
    private fun exitWasCrash(context: Context, pid: Int): Boolean? {
        if (android.os.Build.VERSION.SDK_INT < 30) return null
        val info = runCatching {
            context.getSystemService(android.app.ActivityManager::class.java)?.getHistoricalProcessExitReasons(context.packageName, pid, 1)?.firstOrNull()
        }.getOrNull()
        return info?.let { it.reason in CRASH_REASONS }
    }

    private val CRASH_REASONS = setOf(
        android.app.ApplicationExitInfo.REASON_CRASH_NATIVE, android.app.ApplicationExitInfo.REASON_CRASH,
        android.app.ApplicationExitInfo.REASON_SIGNALED, android.app.ApplicationExitInfo.REASON_ANR,
    )

    /** Device tests: forget this run's state. */
    @androidx.annotation.VisibleForTesting
    internal fun resetForTest() { blocked.clear(); checked = false; pendingNotice = null }
}
