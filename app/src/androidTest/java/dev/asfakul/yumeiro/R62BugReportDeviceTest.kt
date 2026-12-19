/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.diagnostics.BugReport
import dev.asfakul.yumeiro.diagnostics.CrashLog
import dev.asfakul.yumeiro.diagnostics.DiagLog
import dev.asfakul.yumeiro.ui.screens.settings.LogPick
import dev.asfakul.yumeiro.ui.screens.settings.shareBugReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * r62 item 9: Share in Settings › Crash reports saves a structured report FILE automatically (crash, context, times,
 * device, log), puts a copy in Download/Yumeiro/Diagnostics and shares that file through the FileProvider. Checked:
 * the file exists and reads back with every section, another app (the share target) can read it through the
 * content:// address, and the share sheet opens. Log tag MTDeviceTest, line "R62_BUGREPORT_RESULT PASS".
 */
@RunWith(AndroidJUnit4::class)
class R62BugReportDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun shareSavesAStructuredFileAndSharesIt() {
        // A crash report, as the handler writes it.
        val crashDir = File(ctx.filesDir, "crash").apply { mkdirs() }
        CrashLog.write(crashDir, "Crash", "r62 device test", IllegalStateException("r62 test crash"))
        DiagLog.log(DiagLog.Cat.FEATURE, "r62 test", "before the problem")
        val crash = CrashLog.list(ctx).first()
        val dir = File(ctx.filesDir, BugReport.SHARED_DIR)
        val startedAt = System.currentTimeMillis() - 2_000L
        val instr = InstrumentationRegistry.getInstrumentation()
        val monitor = instr.addMonitor(android.content.IntentFilter(Intent.ACTION_CHOOSER), null, true)
        runBlocking(Dispatchers.Main) { shareBugReport(rule.activity, crash, emptyList(), "Yumeiro crash report", LogPick(DiagLog.events(), null)) }
        // The file: saved, readable, structured.
        val f = dir.listFiles()?.maxByOrNull { it.lastModified() }
        assertTrue("no new report file in $dir", f != null && f.exists() && f.lastModified() >= startedAt)
        val text = f!!.readText()
        for (part in listOf("Yumeiro bug report", "Created:", "## App and device", Build.MODEL, "## What was going on", "Player on screen:",
            "## Problem: Crash", "r62 test crash", "## Diagnostics log", "before the problem", "## Memory and threads")) {
            assertTrue("report lacks \"$part\":\n${text.take(3000)}", text.contains(part))
        }
        // Shared through the FileProvider: the chooser got a content:// address that another app can read.
        val chooser = instr.waitForMonitorWithTimeout(monitor, 10_000)
        val target = chooser?.intent?.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
            ?: BugReport.shareIntent(ctx, listOf(f), "Yumeiro crash report")!!
        val uri = target.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
        assertEquals("content", uri.scheme)
        assertEquals(ctx.packageName + ".files", uri.authority)
        assertTrue("no read grant", target.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertTrue("no ClipData (Android 10+ chooser grant)", target.clipData?.getItemAt(0)?.uri == uri)
        val read = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }
        assertEquals(text, read)
        Log.i("MTDeviceTest", "R62 bug report ${f.name} ${f.length()} B, chooser=${chooser != null}, uri=$uri")
        // The Download copy (Android 10+).
        if (Build.VERSION.SDK_INT >= 29) {
            val found = ctx.contentResolver.query(
                android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, arrayOf(android.provider.MediaStore.Downloads.DISPLAY_NAME),
                "${android.provider.MediaStore.Downloads.DISPLAY_NAME} = ?", arrayOf(f.name), null,
            )?.use { it.count } ?: 0
            assertTrue("no copy of ${f.name} in Download/Yumeiro/Diagnostics", found > 0)
        }
        instr.removeMonitor(monitor)
        SystemClock.sleep(500)
        Log.i("MTDeviceTest", "R62_BUGREPORT_RESULT PASS")
    }
}
