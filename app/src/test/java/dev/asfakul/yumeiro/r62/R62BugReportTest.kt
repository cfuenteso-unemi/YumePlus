/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r62

import dev.asfakul.yumeiro.diagnostics.BugReport
import dev.asfakul.yumeiro.diagnostics.CrashLog
import dev.asfakul.yumeiro.diagnostics.DiagLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** r62 item 9: the shared bug report is one structured file: problem, context, times, device, log, memory. */
class R62BugReportTest {
    private val meta = DiagLog.ReportMeta("Yumeiro 2.7.2", "272 · release", "samsung SM-A356E", "Android 14 (API 34)", "arm64-v8a", false, 1_797_657_737_584L, "Asia/Dhaka")
    private val crash = CrashLog.Report(File("native-1797657737584.txt"), 1_797_657_737_000L, "Native crash", "process dev.asfakul.yumeiro · CRASH_NATIVE")
    private val events = listOf(
        DiagLog.Event(1_797_657_000_000L, DiagLog.Cat.NETWORK, "drama", "site busy (HTTP 503 8x in a row): calls paused 20 s"),
        DiagLog.Event(1_797_657_700_000L, DiagLog.Cat.LIFECYCLE, "app", "on screen"),
        DiagLog.Event(1_797_657_800_000L, DiagLog.Cat.LIFECYCLE, "app", "started"), // after the crash
    )

    private fun report(c: CrashLog.Report?) = BugReport.build(
        BugReport.Input(meta, c, "Signal 6 (SIGABRT)\nbacktrace…", events, null, listOf("Player on screen: yes"), "12:00 tick pss=1012M"),
    )

    @Test fun aCrashReportHasEverySection() {
        val r = report(crash)
        for (part in listOf("Yumeiro bug report", "Created:  2026-12-19", "Asia/Dhaka", "UTC)", "## App and device", "samsung SM-A356E",
            "Android 14 (API 34)", "## What was going on", "- Player on screen: yes", "Last events before the problem:",
            "## Problem: Native crash", "Signal 6 (SIGABRT)", "## Diagnostics log", "Counts:", "## Memory and threads", "pss=1012M")) {
            assertTrue("missing \"$part\"\n$r", r.contains(part))
        }
        // The events before the crash are the ones listed as before it.
        val before = r.substringAfter("Last events before the problem:").substringBefore("## Problem")
        assertTrue(before.contains("site busy")); assertTrue(!before.contains("started"))
    }

    @Test fun theLogAloneSaysSo() {
        val r = report(null)
        assertTrue(r.contains("About:    diagnostics log (no crash selected)"))
        assertTrue(!r.contains("## Problem"))
    }

    @Test fun fileNamesSortByTime() {
        val a = BugReport.fileName(1_797_657_737_584L, crash = true)
        assertTrue(a, a.startsWith("yumeiro-crash-report-") && a.endsWith(".txt"))
        assertEquals("yumeiro-report-".length + 15 + 4, BugReport.fileName(0L, crash = false).length)
    }
}
