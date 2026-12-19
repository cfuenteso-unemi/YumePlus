/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.diagnostics

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * r62 item 9: Share in Settings › Crash reports / Diagnostics log always saves ONE structured, readable report file
 * first (what happened, what was going on, when, which device, the log and the memory trail), copies it to
 * Download/Yumeiro/Diagnostics and shares that file through the app's FileProvider. Before, the diagnostics Share
 * sent up to 200 000 characters of plain text, which messengers cut or refused, and a crash Share sent the bare
 * crash file without the device or the log around it.
 */
object BugReport {
    /** Inside files/crash/ (the FileProvider "crash" path), a folder of its own so it is not listed as a crash. */
    const val SHARED_DIR = "crash/shared"
    private const val KEEP_FILES = 5
    private const val MAX_CRASH_CHARS = 64_000
    private const val MAX_EVENTS = 400

    /** What the report is about: one crash, or the log alone (crash = null). */
    data class Input(
        val meta: DiagLog.ReportMeta,
        val crash: CrashLog.Report?,
        val crashText: String?,
        val events: List<DiagLog.Event>,
        val filter: DiagLog.Cat?,
        val context: List<String>,
        val trail: String?,
    )

    /** The report text. Pure (tests build it from fixed input). */
    fun build(i: Input): String = buildString {
        val local = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone(i.meta.zone) }
        head(i, local)
        context(i)
        i.crash?.let { problem(it, i.crashText, local, i.meta.zone) }
        log(i)
        section("Memory and threads (last samples)")
        appendLine(i.trail?.lines()?.takeLast(40)?.joinToString("\n")?.ifBlank { null } ?: "No samples.")
        appendLine()
        appendLine("End of report. Lines are scrubbed like the diagnostics log (no account, token or full address).")
    }

    private fun StringBuilder.section(title: String) { appendLine(); appendLine("## $title"); appendLine("-".repeat(title.length + 3)) }

    private fun StringBuilder.head(i: Input, local: SimpleDateFormat) {
        val utc = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        appendLine("Yumeiro bug report")
        appendLine("==================")
        appendLine("Created:  ${local.format(Date(i.meta.at))} ${i.meta.zone} (${utc.format(Date(i.meta.at))} UTC)")
        appendLine("About:    " + (i.crash?.let { "${it.kind} at ${local.format(Date(it.time))} — ${it.headline.take(160)}" } ?: "diagnostics log (no crash selected)"))
        section("App and device")
        appendLine("App:      ${i.meta.app} (${i.meta.build})")
        appendLine("Device:   ${i.meta.device}")
        appendLine("Android:  ${i.meta.android} · ${i.meta.abi}${if (i.meta.lowRam) " · low-RAM device" else ""}")
    }

    private fun StringBuilder.context(i: Input) {
        section("What was going on")
        if (i.context.isEmpty()) appendLine("Nothing recorded.") else i.context.forEach { appendLine("- $it") }
        val before = i.crash?.let { c -> i.events.filter { it.at <= c.time + 2_000L }.takeLast(15) }.orEmpty()
        if (before.isEmpty()) return
        appendLine()
        appendLine("Last events before the problem:")
        appendLine(DiagLog.format(before))
    }

    private fun StringBuilder.problem(c: CrashLog.Report, text: String?, local: SimpleDateFormat, zone: String) {
        section("Problem: ${c.kind}")
        appendLine("When:     ${local.format(Date(c.time))} $zone")
        appendLine("Where:    ${c.headline.take(300)}")
        appendLine()
        val t = text.orEmpty()
        appendLine(if (t.length > MAX_CRASH_CHARS) t.take(MAX_CRASH_CHARS) + "\n… (cut at $MAX_CRASH_CHARS characters)" else t.ifBlank { "The report file can't be read." })
    }

    private fun StringBuilder.log(i: Input) {
        section("Diagnostics log (${i.filter?.label ?: "all categories"}, newest first)")
        val list = i.events.asReversed().take(MAX_EVENTS)
        val counts = DiagLog.counts(list)
        if (counts.isNotEmpty()) appendLine("Counts:   " + DiagLog.Cat.entries.filter { (counts[it] ?: 0) > 0 }.joinToString(" · ") { "${it.label} ${counts[it]}" })
        appendLine(if (list.isEmpty()) "Nothing recorded." else DiagLog.format(list))
    }

    /** File name for [at]: yumeiro-report-20261219-143000.txt (or -crash- when about one crash). */
    fun fileName(at: Long, crash: Boolean): String =
        "yumeiro-" + (if (crash) "crash-report-" else "report-") + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(at)) + ".txt"

    /** Facts about the moment the report is made (the player, WebViews, memory). Main or background thread. */
    fun contextNow(): List<String> = buildList {
        add("Player on screen: " + if (dev.asfakul.yumeiro.online.PlayingNow.covered) "yes" else "no")
        add("Something playing: " + if (dev.asfakul.yumeiro.online.PlayingNow.active.value) "yes" else "no")
        add("Pages: " + WebViewQuiet.summary())
        val rt = Runtime.getRuntime()
        add("Memory: java heap ${(rt.totalMemory() - rt.freeMemory()) shr 20}/${rt.maxMemory() shr 20} MB · native ${android.os.Debug.getNativeHeapAllocatedSize() shr 20} MB")
        DiagLog.events().lastOrNull { it.where == "previous process" }?.let { add("Previous process " + it.msg) }
    }

    /**
     * Writes [text] to files/crash/shared/[name] (the shared copy; older ones beyond [KEEP_FILES] are removed) and a
     * copy to Download/Yumeiro/Diagnostics. Returns the file and where the Download copy went (null if refused).
     * Background thread.
     */
    fun save(context: Context, name: String, text: String): Pair<File, String?> {
        val dir = File(context.filesDir, SHARED_DIR).apply { mkdirs() }
        val f = File(dir, name).apply { writeText(text) }
        dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(KEEP_FILES)?.forEach { it.delete() }
        val copy = CrashExport.saveText(context, CrashExport.DIAG_FOLDER, name, text)
        DiagLog.log(DiagLog.Cat.LIFECYCLE, "report", "saved ${f.length() / 1024} KB" + (copy?.let { " · copy in $it" } ?: ""))
        return f to copy
    }

    /** The share intent for [files] (first = the structured report), with read access granted. */
    fun shareIntent(context: Context, files: List<File>, subject: String): Intent? {
        val uris = files.mapNotNull { f -> runCatching { FileProvider.getUriForFile(context, context.packageName + ".files", f) }.getOrNull() }
        if (uris.isEmpty()) return null
        val send = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        // ClipData too: on Android 10+ the chooser only passes the read grant on through the clip.
        val clip = ClipData.newRawUri(subject, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        return send.setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, subject).putExtra(Intent.EXTRA_TITLE, subject)
            .also { it.clipData = clip }
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}
