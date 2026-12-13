/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.asfakul.yumeiro.diagnostics.DiagLog
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Q10 (r52, owner: "crash report is only copy; add save as .txt / a proper report format"). Settings → Crash reports →
 * Diagnostics log → Save .txt writes a real file (Download/Yumeiro/Diagnostics on Android 10+, the app's own folder on
 * older TV boxes) whose first lines say which app build and device it came from, then the scrubbed events.
 * Log tag YuQ10; Q10_RESULT PASS.
 */
@RunWith(AndroidJUnit4::class)
class Q10DiagSaveDeviceTest {
    @get:Rule val hang = HangDumpRule()
    // r52: a blank test activity. On MainActivity the app's own first frame (set after a short delay on low-RAM
    // phones) replaced this content, so the page under test never appeared (runs 49019293347 / 49019295855).
    @get:Rule val rule = createComposeRule()
    private fun log(s: String) = Log.i("YuQ10", s)
    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)

    /** The newest saved report, or null. Only the app's own entries are visible to it, which is what we want. */
    private fun newestReport(since: Long): String? {
        val ctx = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        if (Build.VERSION.SDK_INT >= 29) {
            val cr = ctx.contentResolver
            cr.query(MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.DISPLAY_NAME, MediaStore.Downloads.DATE_ADDED),
                "${MediaStore.Downloads.DISPLAY_NAME} LIKE ? AND ${MediaStore.Downloads.DATE_ADDED} >= ?",
                arrayOf("yumeiro-diagnostics-%", (since / 1000 - 2).toString()),
                "${MediaStore.Downloads.DATE_ADDED} DESC")?.use { c ->
                if (!c.moveToFirst()) return null
                val uri = android.content.ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, c.getLong(0))
                log("saved ${c.getString(1)}")
                return cr.openInputStream(uri)?.use { it.bufferedReader().readText() }
            }
            return null
        }
        val dir = File(ctx.getExternalFilesDir(null) ?: return null, "Diagnostics")
        val f = dir.listFiles { x -> x.name.startsWith("yumeiro-diagnostics-") && x.lastModified() >= since - 2_000 }
            ?.maxByOrNull { it.lastModified() } ?: return null
        log("saved ${f.absolutePath}")
        return f.readText()
    }

    @Test fun diagnosticsLogSavesAsAReportFile() {
        val secret = "zzQ10SecretTokenValue"
        DiagLog.log(DiagLog.Cat.NETWORK, "q10.example", "HTTP 503 · /feed?token=$secret")
        DiagLog.log(DiagLog.Cat.ERROR, "q10-player", "Source error Q10MARK")
        val since = System.currentTimeMillis()
        run {
            rule.setContent { dev.asfakul.yumeiro.ui.theme.MTPlayerTheme { dev.asfakul.yumeiro.ui.screens.settings.CrashReportsCard() } }
        }
        rule.waitUntil(15_000) { has("diag_log_open") }
        rule.onAllNodesWithTag("diag_log_open", true)[0].performClick()
        rule.waitUntil(10_000) { has("diag_text") }
        FirstRun.shot("q10_diag_dialog")
        assertTrue("the log has a Save .txt button", has("diag_save"))
        // r52 TV: Save must be on screen inside the dialog (a remote can't reach a button pushed out of it).
        val save = rule.onAllNodesWithTag("diag_save", true)[0]
        val b = save.fetchSemanticsNode().boundsInWindow
        log("diag_save bounds=$b")
        save.assertIsDisplayed()
        assertTrue("Save .txt is inside the dialog: $b", b.height >= 24f)
        save.performClick()
        var body: String? = null
        val found = runCatching { rule.waitUntil(15_000) { body = newestReport(since); body != null } }.isSuccess
        if (!found) {
            val ctx = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
            val ext = ctx.getExternalFilesDir(null)
            log("no report: since=$since ext=$ext state=${android.os.Environment.getExternalStorageState()} " +
                "files=${File(ext, "Diagnostics").listFiles()?.joinToString { "${it.name}@${it.lastModified()}" }}")
            FirstRun.shot("q10_no_report")
        }
        assertTrue("a report file was saved", found)
        val r = body.orEmpty()
        log("report head: ${r.take(500).replace('\n', '|')}")
        FirstRun.shot("q10_diag_saved")
        assertTrue("a report header: ${r.take(200)}", r.startsWith("Yumeiro diagnostics report"))
        assertTrue("the app build is named", "App:      Yumeiro ${BuildConfig.VERSION_NAME}" in r)
        assertTrue("the device and Android are named", "Device:   " in r && "Android:  Android ${Build.VERSION.RELEASE}" in r)
        assertTrue("counts per category", "Counts:   " in r && "Network" in r)
        assertTrue("the events are in it", "Q10MARK" in r && "q10.example" in r)
        assertFalse("no token value in the saved file", secret in r)
        log("Q10_RESULT PASS")
    }
}
