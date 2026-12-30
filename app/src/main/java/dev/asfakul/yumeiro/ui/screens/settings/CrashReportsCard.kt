/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.settings

import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import android.content.Intent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import dev.asfakul.yumeiro.diagnostics.CrashLog
import dev.asfakul.yumeiro.diagnostics.DiagLog
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import java.text.DateFormat
import java.util.Date

/** Longest part of a report shown in the dialog; the full file is what gets shared. */
internal const val CRASH_PREVIEW_CHARS = 48_000

/** Reads at most [max] characters, so a multi-megabyte report never lands in one Text. */
internal fun crashPreview(file: java.io.File, max: Int = CRASH_PREVIEW_CHARS): String = runCatching {
    file.bufferedReader().use { r ->
        val buf = CharArray(max)
        var n = 0
        while (n < max) { val k = r.read(buf, n, max - n); if (k < 0) break; n += k }
        val more = r.read() >= 0
        String(buf, 0, n) + if (more) "\n\n… (the report is longer; Share sends the whole file)" else ""
    }
}.getOrDefault(tr(R.string.this_report_cant_be_read, "This report can't be read."))

/** Round 2, order 7: the crash reports saved on this phone; read, copy, share or delete. */
@Composable
internal fun CrashReportsCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    // R15 audit: the list, the preview and the share are all built off the main thread; a large
    // report (the case Phase 5 is about) used to be read and laid out whole during composition.
    val reports by produceState(emptyList<CrashLog.Report>(), version) {
        value = withContext(Dispatchers.IO) { CrashLog.list(context) }
    }
    var open by remember { mutableStateOf<CrashLog.Report?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    var diagOpen by remember { mutableStateOf(false) }
    // r62 item 9: Share saves one structured report file first (crash, context, times, device, log) and shares it.
    fun share(crash: CrashLog.Report?, files: List<java.io.File>, subject: String) {
        scope.launch { shareBugReport(context, crash, files, subject, LogPick(DiagLog.events(), null)) }
    }
    SettingsCard {
        if (reports.isEmpty()) {
            Text(stringResource(R.string.no_crashes_recorded_if_yumeiro_ever),
                color = TextTertiary, fontSize = 13.sp, modifier = Modifier.padding(vertical = 10.dp).testTag("crash_empty"))
        } else {
            reports.forEachIndexed { i, r ->
                SettingsActionRow(r.headline.take(90), "${r.kind} · ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(r.time))}", "crash_item_$i") { open = r }
            }
            SettingsActionRow(tr(R.string.share_all, "Share all"), tr(R.string.every_report_attached_as_files, "Every report, attached as files"), "crash_share_all") {
                share(reports.firstOrNull(), reports.map { it.file }, tr(R.string.yumeiro_crash_reports, "YumePlus crash reports (%1\$s)", reports.size))
            }
            // G12 X6: this used to delete at once, and said "from this phone" while the copies in
            // Download/Yumeiro/Crash reports stay. Now it asks first and says what it removes.
            SettingsActionRow(tr(R.string.delete_all, "Delete all"), tr(R.string.remove_them_from_yumeiro_copies_in, "Remove them from YumePlus; copies in Download stay"), "crash_clear", danger = true) { confirmClear = true }
        }
        // r48 item 30: the categorized diagnostics log (what happened before a problem).
        val diagCount = remember(version) { dev.asfakul.yumeiro.diagnostics.DiagLog.events().size }
        SettingsActionRow(tr(R.string.diag_log, "Diagnostics log"),
            tr(R.string.diag_log_sub, "%1\$d recent events: errors, network, storage, freezes, app start", diagCount), "diag_log_open") { diagOpen = true }
        Text(stringResource(R.string.reports_stay_on_this_phone_until),
            color = TextTertiary, fontSize = 11.5.sp, modifier = Modifier.padding(top = 6.dp, bottom = 4.dp))
    }
    if (confirmClear) {
        val n = reports.size
        dev.asfakul.yumeiro.ui.components.TsukiDialog(
            tone = dev.asfakul.yumeiro.ui.components.DialogTone.DANGER,
            onDismissRequest = { confirmClear = false },
            title = { Text(if (n == 1) tr(R.string.delete_this_crash_report, "Delete this crash report?") else tr(R.string.delete_all_crash_reports, "Delete all %1\$s crash reports?", n)) },
            text = { Text(stringResource(R.string.they_are_removed_from_yumeiro_copies)) },
            confirmButton = {
                dev.asfakul.yumeiro.ui.components.DialogConfirmButton("Delete", modifier = Modifier.testTag("crash_clear_confirm"), onClick = {
                    confirmClear = false
                    scope.launch { withContext(Dispatchers.IO) { CrashLog.clear(context) }; version++ }
                })
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }, modifier = Modifier.testTag("crash_clear_cancel")) { Text(stringResource(R.string.keep)) } },
        )
    }
    open?.let { r ->
        val text by produceState<String?>(null, r) { value = withContext(Dispatchers.IO) { crashPreview(r.file) } }
        dev.asfakul.yumeiro.ui.components.TsukiDialog(
            onDismissRequest = { open = null },
            title = { Text(r.kind) },
            text = {
                SelectionContainer {
                    Column(Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()).testTag("crash_text")) {
                        Row(Modifier.horizontalScroll(rememberScrollState())) {
                            Text(text ?: tr(R.string.loading_2, "Loading…"), color = TextPrimary, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 14.sp)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { share(r, emptyList(), "YumePlus crash report"); open = null }, modifier = Modifier.testTag("crash_share")) { Text(stringResource(R.string.share)) } },
            dismissButton = { TextButton(onClick = { open = null }, modifier = Modifier.testTag("crash_close")) { Text(stringResource(R.string.close)) } },
        )
    }
    if (diagOpen) DiagLogDialog(onClose = { diagOpen = false; version++ })
}

/** r48 item 30: the diagnostics log by category; copy, share as text, or clear. */
@Composable
private fun DiagLogDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val all = remember { dev.asfakul.yumeiro.diagnostics.DiagLog.events().asReversed() }
    // 22-Dec item 75: time window and search narrow the log; the category counts follow the window and search.
    var window by remember { mutableStateOf(dev.asfakul.yumeiro.diagnostics.DiagLog.Window.ALL) }
    var query by remember { mutableStateOf("") }
    val scoped = remember(all, window, query) { dev.asfakul.yumeiro.diagnostics.DiagLog.filter(all, null, window, query) }
    val counts = remember(scoped) { dev.asfakul.yumeiro.diagnostics.DiagLog.counts(scoped) }
    var cat by remember { mutableStateOf<dev.asfakul.yumeiro.diagnostics.DiagLog.Cat?>(null) }
    val shown = remember(scoped, cat) { if (cat == null) scoped else scoped.filter { it.cat == cat } }
    val text = remember(shown) { dev.asfakul.yumeiro.diagnostics.DiagLog.format(shown.take(400)) }
    // Q10 (r52): what Save and Share send: a report with the app, device and filter on top, not bare lines.
    fun report(): String = dev.asfakul.yumeiro.diagnostics.DiagLog.report(diagMeta(context), shown.take(400), cat)
    // r52 Q10 TV: a fixed 380 dp log pushed Copy / Save .txt / Clear out of the dialog on a 1080p TV (about 540 dp tall),
    // so they could not be reached. The log takes at most 40 % of the screen height.
    val logMax = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.4f).coerceIn(120f, 380f).dp
    dev.asfakul.yumeiro.ui.components.TsukiDialog(
        onDismissRequest = onClose,
        title = { Text(tr(R.string.diag_log, "Diagnostics log")) },
        text = {
            Column(Modifier.fillMaxWidth()) {
                DiagWindowAndSearch(window, { window = it }, query, { query = it.take(80) })
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 8.dp).testTag("diag_filters")) {
                    dev.asfakul.yumeiro.ui.screens.online.OnlineChip(tr(R.string.diag_all, "All (%1\$d)", scoped.size), cat == null, { cat = null }, Modifier.padding(end = 6.dp).testTag("diag_cat_all"))
                    dev.asfakul.yumeiro.diagnostics.DiagLog.Cat.entries.filter { (counts[it] ?: 0) > 0 }.forEach { c ->
                        dev.asfakul.yumeiro.ui.screens.online.OnlineChip("${c.label} (${counts[c]})", cat == c, { cat = c }, Modifier.padding(end = 6.dp).testTag("diag_cat_${c.name}"))
                    }
                }
                SelectionContainer {
                    Column(Modifier.fillMaxWidth().heightIn(max = logMax).verticalScroll(rememberScrollState()).testTag("diag_text")) {
                        Row(Modifier.horizontalScroll(rememberScrollState())) {
                            Text(text.ifBlank { tr(R.string.diag_empty, "Nothing recorded yet.") }, color = TextPrimary, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 14.sp)
                        }
                    }
                }
                Row(Modifier.padding(top = 6.dp)) {
                    TextButton(onClick = {
                        val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                        cm?.setPrimaryClip(android.content.ClipData.newPlainText("YumePlus diagnostics", report()))
                        dev.asfakul.yumeiro.ui.components.AppMessages.success(context, tr(R.string.diag_copied, "Diagnostics log copied"))
                    }, modifier = Modifier.testTag("diag_copy")) { Text(tr(R.string.diag_copy, "Copy")) }
                    DiagSaveButton { bugReportText(context, null, shown.asReversed(), cat) }
                    TextButton(onClick = {
                        dev.asfakul.yumeiro.diagnostics.DiagLog.clear(context); onClose()
                    }, modifier = Modifier.testTag("diag_clear")) { Text(tr(R.string.diag_clear, "Clear")) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                scope.launch { shareBugReport(context, null, emptyList(), "YumePlus diagnostics log", LogPick(shown.asReversed(), cat)) }
            }, modifier = Modifier.testTag("diag_share")) { Text(stringResource(R.string.share)) }
        },
        dismissButton = { TextButton(onClick = onClose, modifier = Modifier.testTag("diag_close")) { Text(stringResource(R.string.close)) } },
    )
}

/** 22-Dec item 75: the log's time window chips and its search box. */
@Composable
private fun DiagWindowAndSearch(window: dev.asfakul.yumeiro.diagnostics.DiagLog.Window, onWindow: (dev.asfakul.yumeiro.diagnostics.DiagLog.Window) -> Unit, query: String, onQuery: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 6.dp).testTag("diag_windows")) {
        dev.asfakul.yumeiro.diagnostics.DiagLog.Window.entries.forEach { w ->
            val label = when (w) {
                dev.asfakul.yumeiro.diagnostics.DiagLog.Window.HOUR -> tr(R.string.diag_last_hour, "Last hour")
                dev.asfakul.yumeiro.diagnostics.DiagLog.Window.DAY -> tr(R.string.diag_last_day, "Last 24 hours")
                dev.asfakul.yumeiro.diagnostics.DiagLog.Window.WEEK -> tr(R.string.diag_last_week, "Last 7 days")
                dev.asfakul.yumeiro.diagnostics.DiagLog.Window.ALL -> tr(R.string.diag_all_time, "Everything kept")
            }
            dev.asfakul.yumeiro.ui.screens.online.OnlineChip(label, window == w, { onWindow(w) }, Modifier.padding(end = 6.dp).testTag("diag_window_${w.name}"))
        }
    }
    androidx.compose.material3.OutlinedTextField(
        value = query, onValueChange = onQuery, singleLine = true,
        placeholder = { Text(tr(R.string.diag_search, "Search the log")) },
        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp).testTag("diag_search"),
    )
}

/** Q10 (r52): Save .txt — writes [report] to Download/Yumeiro/Diagnostics and says where. No picker, so TV boxes without one work. */
@Composable
private fun DiagSaveButton(report: () -> String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    TextButton(enabled = !saving, onClick = {
        saving = true
        val name = dev.asfakul.yumeiro.diagnostics.BugReport.fileName(System.currentTimeMillis(), crash = false)
        scope.launch {
            val where = withContext(Dispatchers.IO) {
                dev.asfakul.yumeiro.diagnostics.CrashExport.saveText(context, dev.asfakul.yumeiro.diagnostics.CrashExport.DIAG_FOLDER, name, report())
            }
            saving = false
            if (where != null) dev.asfakul.yumeiro.ui.components.AppMessages.success(context, tr(R.string.diag_saved, "Saved to %1\$s", where))
            else dev.asfakul.yumeiro.ui.components.AppMessages.error(context, tr(R.string.diag_save_failed, "Couldn't save the report. Use Share or Copy instead."))
        }
    }, modifier = Modifier.testTag("diag_save")) { Text(tr(R.string.diag_save, "Save .txt")) }
}

/** Q10 (r52): the header of a diagnostics report. Only the app build and the device model; nothing about the user. */
internal fun diagMeta(context: android.content.Context): dev.asfakul.yumeiro.diagnostics.DiagLog.ReportMeta {
    val am = context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
    return dev.asfakul.yumeiro.diagnostics.DiagLog.ReportMeta(
        app = "YumePlus ${dev.asfakul.yumeiro.BuildConfig.VERSION_NAME}",
        build = "${dev.asfakul.yumeiro.BuildConfig.VERSION_CODE} · ${dev.asfakul.yumeiro.BuildConfig.BUILD_TYPE}",
        device = "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}",
        android = "Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})",
        abi = android.os.Build.SUPPORTED_ABIS.firstOrNull().orEmpty(),
        lowRam = am?.isLowRamDevice == true,
        at = System.currentTimeMillis(),
        zone = java.util.TimeZone.getDefault().id,
    )
}

/** r62 item 9: which part of the diagnostics log goes into a report (events oldest first, the category shown). */
internal class LogPick(val events: List<DiagLog.Event>, val filter: DiagLog.Cat?)

/** r62 item 9: the structured report text for [crash] (or the log alone) with [events] oldest first. Background thread. */
internal fun bugReportText(context: android.content.Context, crash: CrashLog.Report?, events: List<DiagLog.Event>, filter: DiagLog.Cat?): String =
    dev.asfakul.yumeiro.diagnostics.BugReport.build(
        dev.asfakul.yumeiro.diagnostics.BugReport.Input(
            meta = diagMeta(context), crash = crash, crashText = crash?.let { runCatching { it.file.readText() }.getOrNull() },
            events = events, filter = filter, context = dev.asfakul.yumeiro.diagnostics.BugReport.contextNow(),
            trail = dev.asfakul.yumeiro.diagnostics.MemoryWatch.currentTrail().ifBlank { null } ?: dev.asfakul.yumeiro.diagnostics.MemoryWatch.previousTrail(context),
        ),
    )

/**
 * r62 item 9: saves the structured report (files/crash/shared + a copy in Download/Yumeiro/Diagnostics), says where,
 * and opens the share sheet with that file first and [extra] files after it.
 */
internal suspend fun shareBugReport(context: android.content.Context, crash: CrashLog.Report?, extra: List<java.io.File>, subject: String, log: LogPick) {
    val saved = withContext(Dispatchers.IO) {
        runCatching {
            val text = bugReportText(context, crash, log.events, log.filter)
            dev.asfakul.yumeiro.diagnostics.BugReport.save(context, dev.asfakul.yumeiro.diagnostics.BugReport.fileName(System.currentTimeMillis(), crash != null), text)
        }.getOrNull()
    }
    if (saved == null) {
        dev.asfakul.yumeiro.ui.components.AppMessages.error(context, tr(R.string.diag_save_failed, "Couldn't save the report. Use Share or Copy instead."))
        return
    }
    saved.second?.let { dev.asfakul.yumeiro.ui.components.AppMessages.success(context, tr(R.string.diag_saved, "Saved to %1\$s", it)) }
    val send = dev.asfakul.yumeiro.diagnostics.BugReport.shareIntent(context, listOf(saved.first) + extra, subject) ?: return
    runCatching {
        context.startActivity(
            Intent.createChooser(send, tr(R.string.share_crash_report, "Share crash report"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION),
        )
    }
}
