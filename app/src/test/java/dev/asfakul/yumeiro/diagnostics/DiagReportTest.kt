/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Q10 (r52): a saved or shared diagnostics log is a report with a header, not bare lines. */
class DiagReportTest {
    private val meta = DiagLog.ReportMeta(
        app = "Yumeiro 2.6.4", build = "264 · release", device = "Acme TV1", android = "Android 9 (API 28)",
        abi = "armeabi-v7a", lowRam = true, at = 1_765_000_000_000L, zone = "Asia/Dhaka",
    )

    @Test fun headerSaysWhoAndWhatIsShown() {
        val list = listOf(
            DiagLog.Event(1_765_000_000_000L, DiagLog.Cat.NETWORK, "host.example", "HTTP 500 · /api"),
            DiagLog.Event(1_764_999_000_000L, DiagLog.Cat.NETWORK, "host.example", "failed: timeout"),
            DiagLog.Event(1_764_998_000_000L, DiagLog.Cat.ERROR, "player", "Source error"),
        )
        val r = DiagLog.report(meta, list, null)
        val lines = r.lines()
        assertEquals("Yumeiro diagnostics report", lines[0])
        assertTrue(r, "App:      Yumeiro 2.6.4 (264 · release)" in r)
        assertTrue(r, "Device:   Acme TV1" in r)
        assertTrue(r, "Android:  Android 9 (API 28) · armeabi-v7a · low-RAM device" in r)
        assertTrue(r, "Asia/Dhaka" in r)
        assertTrue(r, "Showing:  All categories · 3 events" in r)
        assertTrue(r, "Counts:   Error 1 · Network 2" in r)
        assertTrue(r, "HTTP 500 · /api" in r && "Source error" in r)
        assertTrue("the events come after the header", r.indexOf("Events (newest first)") < r.indexOf("HTTP 500"))
    }

    @Test fun filterAndEmptyAreNamed() {
        val r = DiagLog.report(meta.copy(lowRam = false), emptyList(), DiagLog.Cat.NETWORK)
        assertTrue(r, "Showing:  Network · 0 events" in r)
        assertTrue(r, "Nothing recorded." in r)
        assertTrue(r, "low-RAM" !in r && "Counts:" !in r)
    }
}
