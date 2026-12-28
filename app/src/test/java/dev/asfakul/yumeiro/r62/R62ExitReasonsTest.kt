/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r62

import android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED
import android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
import android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE
import android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_SERVICE
import android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE
import android.app.ApplicationExitInfo
import dev.asfakul.yumeiro.diagnostics.DiagLife
import dev.asfakul.yumeiro.diagnostics.DiagLog
import dev.asfakul.yumeiro.diagnostics.ExitReasons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

/**
 * r62 P0 "the app closes by itself": 2.7.1 wrote a report only for ANR, native crashes and foreground low-memory kills.
 * The Pixel 6a died on screen (12:50) and left nothing. Every exit reason is pinned here.
 */
class R62ExitReasonsTest {
    private val onScreen = listOf(IMPORTANCE_FOREGROUND, IMPORTANCE_FOREGROUND_SERVICE, IMPORTANCE_VISIBLE)
    private val behind = listOf(IMPORTANCE_SERVICE, IMPORTANCE_CACHED)

    /** Silent deaths 2.7.1 dropped: each is reported while the user could see or hear the app, never behind. */
    @Test fun everySilentDeathOnScreenIsReported() {
        val silent = listOf(
            ApplicationExitInfo.REASON_SIGNALED, ApplicationExitInfo.REASON_OTHER, ApplicationExitInfo.REASON_UNKNOWN,
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE, ApplicationExitInfo.REASON_FREEZER,
            ApplicationExitInfo.REASON_DEPENDENCY_DIED, ApplicationExitInfo.REASON_INITIALIZATION_FAILURE,
            ApplicationExitInfo.REASON_PERMISSION_CHANGE,
        )
        for (r in silent) {
            for (i in onScreen) assertEquals("${ExitReasons.name(r)} @ $i", "Closed unexpectedly", ExitReasons.kind(r, i, 9))
            for (i in behind) assertNull("${ExitReasons.name(r)} @ $i", ExitReasons.kind(r, i, 9))
        }
    }

    @Test fun crashesAndFreezesAreReportedAtAnyImportance() {
        for (i in onScreen + behind) {
            assertEquals("Freeze", ExitReasons.kind(ApplicationExitInfo.REASON_ANR, i))
            assertEquals("Native crash", ExitReasons.kind(ApplicationExitInfo.REASON_CRASH_NATIVE, i, 6))
            // A Kotlin crash the handler did not write (another handler swallowed it, or it died first).
            assertEquals("Crash", ExitReasons.kind(ApplicationExitInfo.REASON_CRASH, i, handlerWrote = false))
            // The handler wrote it already: not twice.
            assertNull(ExitReasons.kind(ApplicationExitInfo.REASON_CRASH, i, handlerWrote = true))
        }
    }

    // r76: the crash handler ends its own process after the recovery screen opens (SIGNALED): one report, not two.
    @Test fun selfEndAfterCrashIsNotASecondReport() {
        for (i in onScreen) {
            assertNull(ExitReasons.kind(ApplicationExitInfo.REASON_SIGNALED, i, 9, handlerWrote = true))
            assertEquals("Closed unexpectedly", ExitReasons.kind(ApplicationExitInfo.REASON_SIGNALED, i, 9, handlerWrote = false))
        }
        for (i in behind) assertNull(ExitReasons.kind(ApplicationExitInfo.REASON_SIGNALED, i, 9, handlerWrote = false))
    }

    @Test fun lowMemoryOnlyOnScreen() {
        for (i in onScreen) assertEquals("Out of memory", ExitReasons.kind(ApplicationExitInfo.REASON_LOW_MEMORY, i))
        for (i in behind) assertNull(ExitReasons.kind(ApplicationExitInfo.REASON_LOW_MEMORY, i)) // FINAL-50
    }

    @Test fun theUsersOwnExitsAreNeverReported() {
        val normal = listOf(
            ApplicationExitInfo.REASON_USER_REQUESTED, ApplicationExitInfo.REASON_USER_STOPPED,
            ApplicationExitInfo.REASON_PACKAGE_UPDATED, ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE,
        )
        for (r in normal) for (i in onScreen + behind) assertNull(ExitReasons.name(r), ExitReasons.kind(r, i))
    }

    @Test fun exitSelfIsReportedOnlyWhenNotTheAppsCleanRestart() {
        // Restart.now() after a restore: Runtime.exit(0) while on screen.
        assertNull(ExitReasons.kind(ApplicationExitInfo.REASON_EXIT_SELF, IMPORTANCE_FOREGROUND, 0))
        // An extension's System.exit(1) on screen.
        assertEquals("Closed by code", ExitReasons.kind(ApplicationExitInfo.REASON_EXIT_SELF, IMPORTANCE_FOREGROUND, 1))
        assertNull(ExitReasons.kind(ApplicationExitInfo.REASON_EXIT_SELF, IMPORTANCE_CACHED, 1))
    }

    @Test fun everyReasonHasAName() {
        for (r in 0..16) assertFalse("reason $r", ExitReasons.name(r).startsWith("REASON_"))
        assertEquals("REASON_99", ExitReasons.name(99))
    }

    @Test fun previousProcessLineNamesReasonSignalImportanceAndMemory() {
        val e = ExitReasons.Exit(ApplicationExitInfo.REASON_SIGNALED, 9, IMPORTANCE_FOREGROUND, "lmkd", 1_036_288, 997_376, 0L, "dev.asfakul.yumeiro")
        val line = ExitReasons.previousLine(e, TimeZone.getTimeZone("UTC"))
        assertEquals("ended: SIGNALED (lmkd) at 01-01 00:00:00 · signal 9 (SIGKILL) · foreground (on screen) · PSS 1012 MB · RSS 974 MB · reported", line)
        val bg = ExitReasons.previousLine(e.copy(importance = IMPORTANCE_CACHED, description = null), TimeZone.getTimeZone("UTC"))
        assertFalse(bg.endsWith("reported")); assertTrue(bg.contains("background / cached"))
    }

    @Test fun reportHeadSaysWhatAndroidSaid() {
        val e = ExitReasons.Exit(ApplicationExitInfo.REASON_CRASH_NATIVE, 6, IMPORTANCE_FOREGROUND, "crash", 1_036_288, 997_376, 0L, "dev.asfakul.yumeiro")
        val head = ExitReasons.reportHead(e, "Native crash")
        assertTrue(head, head.startsWith("Native crash: Android ended the process (CRASH_NATIVE, signal 6 (SIGABRT)) · crash\n"))
        assertTrue(head, head.contains("PSS 1012 MB"))
    }

    @Test fun handlerReportNearTheExitCounts() {
        assertTrue(ExitReasons.handlerWrote(listOf(99_000L), 100_000L))
        assertFalse(ExitReasons.handlerWrote(listOf(10_000L), 100_000L))
        assertFalse(ExitReasons.handlerWrote(emptyList(), 100_000L))
    }

    /** The doubled "app: started": the merge writes old + pre-install events once; later events only by append. */
    @Test fun diagnosticsMergeWritesEachStartOnce() {
        val old = listOf(DiagLog.Event(1, DiagLog.Cat.LIFECYCLE, "app", "started"))
        val before = listOf(DiagLog.Event(2, DiagLog.Cat.LIFECYCLE, "app", "started"))
        val merged = DiagLog.merged(old, before)
        assertEquals(2, merged.size)
        assertEquals(1, merged.count { it.at == 2L })
    }

    /** "first screen after 1746027 ms" was a background process whose screen opened 29 min later. */
    @Test fun startupMetricIgnoresTimeSpentAsABackgroundProcess() {
        val (slow, msg) = DiagLife.startupLine(processStart = 0, created = 1_745_700, resumed = 1_746_027)
        assertFalse(slow)
        assertEquals("first screen after 327 ms (process already running 1745 s for background work)", msg)
        val (coldSlow, cold) = DiagLife.startupLine(processStart = 0, created = 400, resumed = 6_100)
        assertTrue(coldSlow); assertEquals("first screen after 6100 ms", cold)
    }
}
