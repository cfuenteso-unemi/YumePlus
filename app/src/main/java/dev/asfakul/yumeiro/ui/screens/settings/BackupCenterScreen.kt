/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.settings

import dev.asfakul.yumeiro.network.readAtMost
import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import android.Manifest
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import dev.asfakul.yumeiro.ui.components.GlassOutlinedButton as OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.backup.Backup
import dev.asfakul.yumeiro.backup.BackupMeta
import dev.asfakul.yumeiro.backup.BackupStore
import dev.asfakul.yumeiro.backup.AutoBackupWorker
import dev.asfakul.yumeiro.backup.ResetCenter
import dev.asfakul.yumeiro.backup.Restart
import dev.asfakul.yumeiro.cache.DataCache
import dev.asfakul.yumeiro.online.OnlineErrors
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.components.DialogTone
import dev.asfakul.yumeiro.ui.components.SubPageHeader
import dev.asfakul.yumeiro.ui.components.TsukiDialog
import dev.asfakul.yumeiro.ui.components.formatFileSize
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.OnAccent
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import kotlinx.coroutines.launch
import java.io.InputStream
import dev.asfakul.yumeiro.ui.theme.yuRound

/**
 * Backup, storage & reset (Round 12, rebuilt). Backups are saved in the phone's own storage
 * (Download/Yumeiro/Backups) and listed here, so restoring is one tap, even after a reinstall.
 * Every restore and reset makes a safety backup first and is applied at the next launch.
 */
@Composable
fun BackupScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf<String?>(null) }
    var items by remember { mutableStateOf<List<BackupStore.Item>>(emptyList()) }
    var refresh by remember { mutableIntStateOf(0) }
    var sections by remember { mutableStateOf(Backup.Section.entries.toSet() - Backup.Section.EXTENSION_FILES) }
    var preview by remember { mutableStateOf<Triple<Backup.Info, () -> InputStream?, CharArray?>?>(null) }
    // B20 S7: password lock for new backups, and the password a locked backup asks for.
    var lock by remember { mutableStateOf(false) }
    var pw by remember { mutableStateOf("") }
    var pw2 by remember { mutableStateOf("") }
    var askPassword by remember { mutableStateOf<(() -> InputStream?)?>(null) }
    var deleting by remember { mutableStateOf<BackupStore.Item?>(null) }
    var resetting by remember { mutableStateOf<ResetCenter.Scope?>(null) }
    var erase by remember { mutableStateOf(false) }
    var cacheBytes by remember { mutableLongStateOf(0L) }
    var location by remember { mutableStateOf(BackupStore.locationLabel(context)) }
    val repair by dev.asfakul.yumeiro.online.ExtensionManager.repair.collectAsState()

    LaunchedEffect(refresh) {
        items = runCatching { BackupStore.list(context) }.getOrDefault(emptyList())
        cacheBytes = runCatching { ResetCenter.cacheBytes(context) }.getOrDefault(0L)
        location = BackupStore.locationLabel(context)
    }

    fun work(label: String, block: suspend () -> Unit) {
        if (busy != null) return
        scope.launch {
            busy = label
            runCatching { block() }.onFailure { AppMessages.error(context, OnlineErrors.friendly(it)) }
            busy = null
            refresh++
        }
    }

    fun openPreview(open: () -> InputStream?) = work(tr(R.string.reading_backup, "Reading backup")) {
        if (kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { dev.asfakul.yumeiro.backup.BackupCrypt.isLocked(open) }) { askPassword = open; return@work }
        val info = Backup.inspect(open)
        preview = Triple(info, open, null)
    }

    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) { BackupStore.rememberFolder(context, uri); AppMessages.success(context, tr(R.string.backups_will_be_saved_there, "Backups will be saved there")); refresh++ }
    }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) openPreview { BackupStore.open(context, uri) }
    }
    val storage = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }
    val tachibkCreate = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) work(tr(R.string.backing_up, "Backing up")) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val output = context.contentResolver.openOutputStream(uri, "wt")
                    ?: error(tr(R.string.fx_failed, "Couldn't write that file"))
                output.use { dev.asfakul.yumeiro.backup.TachiyomiBackupExport.export(context, it) }
            }
            AppMessages.success(context, "Respaldo .tachibk guardado correctamente")
        }
    }
    // r48 item 19: a library from Mihon / Aniyomi / CloudStream.
    var foreign by remember { mutableStateOf<dev.asfakul.yumeiro.backup.ForeignImport.Parsed?>(null) }
    var foreignDone by remember { mutableStateOf<dev.asfakul.yumeiro.backup.ForeignImport.Result?>(null) }
    val foreignFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) work(tr(R.string.reading_backup, "Reading backup")) {
            val parsed = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                BackupStore.open(context, uri)?.use { input -> input.readAtMost(64 * 1024 * 1024 + 1).takeIf { it.size <= 64 * 1024 * 1024 } }
                    ?.let { dev.asfakul.yumeiro.backup.ForeignImport.parse(it) }
            }
            if (parsed == null) AppMessages.error(context, tr(R.string.fi_unknown, "That isn't a Mihon, Aniyomi or CloudStream backup"))
            else if (parsed.manga.isEmpty() && parsed.video.isEmpty()) AppMessages.info(context, tr(R.string.fi_empty, "That backup has no saved titles"))
            else foreign = parsed
        }
    }
    // r53 item 3: the library as a .tachibk for Mihon / Aniyomi.
    val tachiFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri: Uri? ->
        if (uri != null) work(tr(R.string.fx_title, "Export for Mihon / Aniyomi")) {
            val r = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                context.contentResolver.openOutputStream(uri, "wt")?.use { dev.asfakul.yumeiro.backup.TachiExport.export(context, it) }
            }
            when {
                r == null -> AppMessages.error(context, tr(R.string.fx_failed, "Couldn't write that file"))
                r.manga + r.anime == 0 -> AppMessages.info(context, tr(R.string.fx_none, "No saved title comes from a Mihon or Aniyomi extension"))
                else -> AppMessages.success(context, tr(R.string.fx_done, "%1\$d manga and %2\$d anime exported", r.manga, r.anime))
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        SubPageHeader(title = tr(R.string.backup_storage_reset, "Backup, storage & reset"), onBack = onBack)
        if (busy != null) {
            LinearProgressIndicator(color = SpotifyGreen, trackColor = GlassFill, modifier = Modifier.fillMaxWidth().testTag("backup_busy"))
        }
        Column(
            Modifier.verticalScroll(dev.asfakul.yumeiro.ui.components.ScrollMemory.scroll("backup"))
                .padding(horizontal = 16.dp).padding(bottom = 48.dp),
        ) {
            busy?.let { Text("$it…", color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp)) }
            repair?.let { (done, total) ->
                Text(stringResource(R.string.downloading_your_extensions_again_of, done, total), color = TextSecondary, fontSize = 13.sp,
                    modifier = Modifier.padding(top = 8.dp).testTag("backup_repair_progress"))
            }

            // Round 13: Restore gets its own block at the top, so it's never hidden behind the list.
            // After a reinstall Android may hide the old backups from the app; "Choose a backup file"
            // always works because the user picks the file in the system file picker.
            Block(tr(R.string.restore, "Restore"), tr(R.string.bring_back_your_settings_lists_sources, "Bring back your settings, lists, sources and extensions from a backup")) {
                val latest = items.firstOrNull()
                if (latest != null) {
                    Button(
                        onClick = { openPreview { BackupStore.open(context, latest) } },
                        enabled = busy == null, shape = yuRound(20),
                        colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = OnAccent),
                        modifier = Modifier.fillMaxWidth().testTag("restore_latest"),
                    ) { Text(stringResource(R.string.restore_latest_backup, whenText(latest.modified)), maxLines = 1) }
                    Spacer(Modifier.height(8.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { file.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
                        enabled = busy == null, shape = yuRound(20), modifier = Modifier.weight(1f).testTag("restore_pick_file"),
                    ) { Text(stringResource(R.string.choose_a_backup_file), maxLines = 1) }
                    OutlinedButton(
                        onClick = { runCatching { folder.launch(BackupStore.pickerStart()) } },
                        enabled = busy == null, shape = yuRound(20), modifier = Modifier.weight(1f).testTag("restore_find_folder"),
                    ) { Text(stringResource(R.string.find_my_backups), maxLines = 1) }
                }
                Text(
                    stringResource(R.string.you_see_whats_inside_and_pick),
                    color = TextTertiary, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp),
                )
            }

            Block(tr(R.string.fi_title, "Import from another app"), tr(R.string.fi_sub, "Saved titles and reading progress from Mihon, Aniyomi or CloudStream")) {
                OutlinedButton(
                    onClick = { foreignFile.launch(arrayOf("application/gzip", "application/x-gzip", "application/json", "application/octet-stream", "*/*")) },
                    enabled = busy == null, shape = yuRound(20), modifier = Modifier.fillMaxWidth().testTag("import_foreign"),
                ) { Text(tr(R.string.fi_choose, "Choose a backup from another app"), maxLines = 1) }
                Text(
                    tr(R.string.fi_hint, "Adds to what's here and never removes anything. Titles open once their extension or plugin is installed."),
                    color = TextTertiary, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp),
                )
            }

            Block(tr(R.string.fx_title, "Export for Mihon / Aniyomi"), tr(R.string.fx_hint, "Saved manga and anime from Mihon and Aniyomi extensions, with read chapters, as a .tachibk file. Titles from other sources stay out.")) {
                OutlinedButton(
                    onClick = { tachiFile.launch(dev.asfakul.yumeiro.backup.TachiExport.suggestedName().replaceFirst("yumeiro-", "yumeplus-")) },
                    enabled = busy == null, shape = yuRound(20), modifier = Modifier.fillMaxWidth().testTag("export_tachibk"),
                ) { Text(tr(R.string.fx_save, "Save a .tachibk file"), maxLines = 1) }

                SettingsDivider()
                Text(
                    "Incluye también títulos de Streaming para migrarlos manualmente desde Chimahon.",
                    color = TextTertiary, fontSize = 12.sp, modifier = Modifier.padding(vertical = 6.dp),
                )
                OutlinedButton(
                    onClick = { tachibkCreate.launch("yumeplus-migrable.tachibk") },
                    enabled = busy == null, shape = yuRound(20), modifier = Modifier.fillMaxWidth().testTag("backup_export_tachibk"),
                ) { Text("Exportar con títulos migrables") }
            }

            // Make a backup
            Block(tr(R.string.back_up, "Back up"), tr(R.string.saved_to, "Saved to: %1\$s", location)) {
                Backup.Section.entries.filter { it != Backup.Section.SECRETS || lock }.forEach { s ->
                    CheckRow(s.label, s.hint, s in sections, "backup_section_${s.name.lowercase()}") { on ->
                        sections = if (on) sections + s else sections - s
                    }
                }
                SettingsDivider()
                CheckRow(tr(R.string.lock_with_a_password, "Lock with a password"), tr(R.string.encrypts_the_whole_backup_needed_to, "Encrypts the whole backup. Needed to include keys and sign-ins"), lock, "backup_lock") { on ->
                    lock = on; if (!on) { pw = ""; pw2 = "" }
                }
                val pwProblem = if (lock) dev.asfakul.yumeiro.backup.BackupCrypt.passwordProblem(pw.toCharArray(), pw2.toCharArray()) else null
                if (lock) {
                    PasswordField(pw, tr(R.string.password, "Password"), "backup_password") { pw = it }
                    PasswordField(pw2, tr(R.string.password_again, "Password again"), "backup_password_again") { pw2 = it }
                    Text(
                        if (pw.isNotEmpty() && pwProblem != null) pwProblem
                        else tr(R.string.yumeiro_never_saves_this_password_without, "Yumeiro never saves this password. Without it, nobody (not even you) can open this backup."),
                        color = if (pw.isNotEmpty() && pwProblem != null) dev.asfakul.yumeiro.ui.theme.DangerTone else TextTertiary,
                        fontSize = 12.sp, modifier = Modifier.padding(vertical = 4.dp).testTag("backup_password_hint"),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = {
                            val password = if (lock) pw.toCharArray() else null
                            work(if (lock) tr(R.string.locking_and_backing_up, "Locking and backing up") else tr(R.string.backing_up, "Backing up")) {
                                try {
                                    val saved = BackupStore.save(context, "manual", sections, password)
                                    AppMessages.success(context, (if (password != null) tr(R.string.locked_backup_saved, "Locked backup saved · ") else tr(R.string.backup_saved, "Backup saved · ")) + formatFileSize(saved.size))
                                } finally { password?.fill(' ') }
                            }
                        },
                        enabled = busy == null && sections.any { it != Backup.Section.SECRETS || lock } && pwProblem == null,
                        shape = yuRound(20),
                        colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = OnAccent),
                        modifier = Modifier.testTag("backup_now"),
                    ) { Text(stringResource(R.string.back_up_now)) }
                    OutlinedButton(onClick = { runCatching { folder.launch(BackupStore.pickerStart()) } }, shape = yuRound(20),
                        modifier = Modifier.testTag("backup_choose_folder")) { Text(stringResource(R.string.choose_folder)) }
                }
                if (BackupStore.folderUri(context) != null) {
                    TextButton(onClick = { BackupStore.forgetFolder(context); refresh++ }, modifier = Modifier.testTag("backup_forget_folder")) {
                        Text(stringResource(R.string.use_download_yumeiro_backups_again))
                    }
                }
                if (BackupStore.legacyNeedsPermission(context)) {
                    TextButton(onClick = { storage.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE) }, modifier = Modifier.testTag("backup_allow_storage")) {
                        Text(stringResource(R.string.allow_storage_access_so_backups_survive))
                    }
                }
            }

            // Backups on this phone
            Block(tr(R.string.backups_on_this_phone, "Backups on this phone"), if (items.isEmpty()) null else tr(R.string.tap_one_to_see_whats_inside, "Tap one to see what's inside and restore it")) {
                if (items.isEmpty()) {
                    Text(stringResource(R.string.no_backups_found_yet_after_reinstalling),
                        color = TextTertiary, fontSize = 13.sp, modifier = Modifier.padding(vertical = 10.dp).testTag("backup_list_empty"))
                }
                items.forEachIndexed { i, item ->
                    BackupRow(item, i, onRestore = { openPreview { BackupStore.open(context, item) } }, onDelete = { deleting = item })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                    OutlinedButton(onClick = { runCatching { folder.launch(BackupStore.pickerStart()) } }, shape = yuRound(20),
                        modifier = Modifier.testTag("backup_find")) { Text(stringResource(R.string.find_my_backups)) }
                    OutlinedButton(onClick = { file.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) }, shape = yuRound(20),
                        modifier = Modifier.testTag("backup_pick_file")) { Text(stringResource(R.string.open_a_file)) }
                }
            }

            // Automatic backups
            var autoOn by remember { mutableStateOf(BackupMeta.autoEnabled(context)) }
            var autoDays by remember { mutableIntStateOf(BackupMeta.autoEveryDays(context)) }
            var autoKeep by remember { mutableIntStateOf(BackupMeta.autoKeep(context)) }
            Block(tr(R.string.automatic_backups, "Automatic backups"), BackupMeta.lastAutoAt(context).takeIf { it > 0 }?.let { tr(R.string.last_one, "Last one: ") + whenText(it) }) {
                SettingsToggleRow(tr(R.string.back_up_automatically, "Back up automatically"), tr(R.string.only_when_something_changed_while_the, "Only when something changed, while the phone is idle"), autoOn, {
                    autoOn = it; BackupMeta.setAutoEnabled(context, it); AutoBackupWorker.schedule(context, replace = true)
                }, "backup_auto")
                ChoiceRow(tr(R.string.how_often, "How often"), listOf(1 to tr(R.string.daily, "Daily"), 3 to tr(R.string.every_3_days, "Every 3 days"), 7 to tr(R.string.weekly, "Weekly")), autoDays, "backup_auto_days", autoOn) {
                    autoDays = it; BackupMeta.setAutoEveryDays(context, it); AutoBackupWorker.schedule(context, replace = true)
                }
                ChoiceRow(tr(R.string.keep, "Keep"), listOf(3 to "3", 5 to "5", 10 to "10"), autoKeep, "backup_auto_keep", autoOn) {
                    autoKeep = it; BackupMeta.setAutoKeep(context, it)
                }
                // r44 N16: what the automatic and safety backups take, and a way to clean them now.
                val autos = items.filter { it.kind == "auto" }; val safeties = items.filter { it.kind == "safety" }
                Text(stringResource(R.string.r44_bk_tracked, autos.size, safeties.size,
                    android.text.format.Formatter.formatShortFileSize(context, (autos + safeties).sumOf { it.size })),
                    color = TextTertiary, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp).testTag("backup_auto_summary"))
                OutlinedButton(onClick = { scope.launch {
                    val n = runCatching { BackupStore.cleanOld(context) }.getOrDefault(0)
                    AppMessages.success(context, cleanedText(context, n)); refresh++
                } }, enabled = autos.size > autoKeep || safeties.size > BackupStore.SAFETY_KEEP, shape = yuRound(20),
                    modifier = Modifier.padding(vertical = 6.dp).testTag("backup_auto_clean")) { Text(stringResource(R.string.r44_bk_clean)) }
            }

            // Storage and cache
            var cacheOn by remember { mutableStateOf(DataCache.Settings.enabled) }
            var fresh by remember { mutableIntStateOf(DataCache.Settings.freshHours) }
            var keep by remember { mutableIntStateOf(DataCache.Settings.keepDays) }
            var maxMb by remember { mutableIntStateOf((DataCache.Settings.maxBytes / (1024 * 1024)).toInt()) }
            var cookieDays by remember { mutableIntStateOf(DataCache.Settings.cookieDays) }
            Block(tr(R.string.saved_pages_and_cache, "Saved pages and cache"), "Using ${if (cacheBytes <= 0) "0 MB" else formatFileSize(cacheBytes)}. Home rows, details and searches open instantly instead of loading every time") {
                SettingsToggleRow(tr(R.string.save_loaded_pages_on_the_phone, "Save loaded pages on the phone"), tr(R.string.opens_yumix_pages_instantly_refreshes_them, "Opens Yumix pages instantly, refreshes them when they're old"), cacheOn, {
                    cacheOn = it; DataCache.Settings.set(enabled = it)
                }, "cache_enabled")
                ChoiceRow(tr(R.string.refresh_after, "Refresh after"), listOf(1 to "1 h", 6 to "6 h", 12 to "12 h", 24 to "1 day"), fresh, "cache_fresh", cacheOn) {
                    fresh = it; DataCache.Settings.set(freshHours = it)
                }
                ChoiceRow(tr(R.string.delete_after, "Delete after"), listOf(3 to "3 days", 7 to "7 days", 14 to "14 days", 30 to "30 days"), keep, "cache_keep", cacheOn) {
                    keep = it; DataCache.Settings.set(keepDays = it)
                }
                ChoiceRow(tr(R.string.up_to, "Up to"), listOf(64 to "64 MB", 128 to "128 MB", 256 to "256 MB", 512 to "512 MB"), maxMb, "cache_max", cacheOn) {
                    maxMb = it; DataCache.Settings.set(maxMb = it)
                }
                ChoiceRow(tr(R.string.clear_website_cookies_every, "Clear website cookies every"), listOf(7 to "7 days", 30 to "30 days", 90 to "90 days", 0 to tr(R.string.never, "Never")), cookieDays, "cookie_days", true) {
                    cookieDays = it; DataCache.Settings.set(cookieDays = it)
                }
                SettingsDivider()
                SettingsActionRow(ResetCenter.Scope.CACHE.label, ResetCenter.Scope.CACHE.hint, "reset_cache") {
                    work(tr(R.string.clearing_cache, "Clearing cache")) {
                        val freed = ResetCenter.clearCache(context)
                        dev.asfakul.yumeiro.online.OnlineRepository.clearCaches()
                        AppMessages.success(context, "Cache cleared · ${if (freed <= 0) "0 MB" else formatFileSize(freed)} freed")
                    }
                }
                SettingsActionRow(ResetCenter.Scope.COOKIES.label, ResetCenter.Scope.COOKIES.hint, "reset_cookies") {
                    ResetCenter.clearCookies(); AppMessages.success(context, tr(R.string.cookies_cleared, "Cookies cleared"))
                }
            }

            // Reset
            Block(tr(R.string.reset, "Reset"), tr(R.string.a_backup_is_saved_first_then, "A backup is saved first, then Yumeiro restarts")) {
                ResetCenter.Scope.entries.filter { it.needsRestart }.forEach { s ->
                    SettingsActionRow(s.label, s.hint, "reset_${s.id}", danger = true) { resetting = s }
                }
                SettingsDivider()
                SettingsActionRow(tr(R.string.erase_everything_2, "Erase everything"), tr(R.string.like_a_fresh_install_backups_in, "Like a fresh install. Backups in Download › Yumeiro stay"), "reset_erase", danger = true) { erase = true }
            }

            Text(
                tr(R.string.never_in_a_backup_downloaded_videos_2, "Never in a backup: downloaded videos and the app lock. Keys and sign-ins only go into a backup locked with a password. ") +
                    tr(R.string.extensions_are_saved_as_a_list, "Extensions are saved as a list and download again from their own repositories after a restore."),
                color = TextTertiary, fontSize = 12.sp, modifier = Modifier.padding(top = 14.dp),
            )
        }
    }

    askPassword?.let { open ->
        UnlockDialog(onDismiss = { askPassword = null }) { typed ->
            askPassword = null
            work(tr(R.string.unlocking_backup, "Unlocking backup")) {
                try {
                    val info = Backup.inspect(open, typed)
                    preview = Triple(info, open, typed)
                } catch (e: dev.asfakul.yumeiro.backup.BackupCrypt.WrongPassword) {
                    typed.fill(' '); AppMessages.error(context, e.message?.takeUnless { dev.asfakul.yumeiro.online.OnlineErrors.looksTechnical(it) } ?: tr(R.string.wrong_password, "Wrong password")); askPassword = open
                } catch (t: Throwable) { typed.fill(' '); throw t }
            }
        }
    }
    preview?.let { (info, open, password) ->
        RestoreDialog(info, onDismiss = { password?.fill(' '); preview = null }) { chosen ->
            preview = null
            work(tr(R.string.restoring, "Restoring")) {
                try {
                    // Safety first: what's on the phone now goes into a backup before it's replaced.
                    runCatching { BackupStore.save(context, "safety", Backup.Section.entries.toSet() - Backup.Section.EXTENSION_FILES) }
                    Backup.stage(context, open, chosen, password)
                } finally { password?.fill(' ') }
                Restart.now(context)
            }
        }
    }
    foreign?.let { p ->
        TsukiDialog(
            onDismissRequest = { foreign = null },
            title = { Text(tr(R.string.fi_confirm_title, "Import from %1\$s?", p.format.label)) },
            text = { Text(tr(R.string.fi_confirm_text, "%1\$d manga and %2\$d shows or movies will be added to this profile.", p.manga.size, p.video.size), modifier = Modifier.testTag("import_foreign_summary")) },
            confirmButton = { TextButton(onClick = {
                foreign = null
                work(tr(R.string.fi_importing, "Importing")) {
                    foreignDone = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { dev.asfakul.yumeiro.backup.ForeignImport.apply(context, p) }
                }
            }, modifier = Modifier.testTag("import_foreign_confirm")) { Text(tr(R.string.fi_import, "Import")) } },
            dismissButton = { TextButton(onClick = { foreign = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    foreignDone?.let { r ->
        TsukiDialog(
            tone = DialogTone.SUCCESS,
            onDismissRequest = { foreignDone = null },
            title = { Text(tr(R.string.fi_done_title, "Import finished")) },
            text = {
                Column {
                    Text(tr(R.string.fi_done_text, "%1\$d manga and %2\$d shows or movies added or updated.", r.manga, r.video), modifier = Modifier.testTag("import_foreign_done"))
                    if (r.missing.isNotEmpty()) Text(
                        tr(R.string.fi_missing, "Install these to open their titles: %1\$s", r.missing.take(12).joinToString(", ") + if (r.missing.size > 12) "…" else ""),
                        color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp).testTag("import_foreign_missing"),
                    )
                }
            },
            confirmButton = { TextButton(onClick = { foreignDone = null }, modifier = Modifier.testTag("import_foreign_ok")) { Text(tr(R.string.ok, "OK")) } },
        )
    }
    deleting?.let { item ->
        TsukiDialog(
            tone = DialogTone.DANGER,
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.delete_this_backup)) },
            text = { Text(stringResource(R.string.is_removed_from_the_phone_this, item.name)) },
            confirmButton = { TextButton(onClick = {
                deleting = null
                if (BackupStore.delete(context, item)) AppMessages.success(context, "Backup deleted") else AppMessages.error(context, "Couldn't delete that file")
                refresh++
            }, modifier = Modifier.testTag("backup_delete_confirm")) { Text(stringResource(R.string.delete)) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    resetting?.let { s ->
        TsukiDialog(
            tone = DialogTone.WARNING,
            onDismissRequest = { resetting = null },
            title = { Text("${s.label}?") },
            text = { Text(stringResource(R.string.a_backup_is_saved_first_so, s.hint)) },
            confirmButton = { TextButton(onClick = {
                resetting = null
                work(tr(R.string.saving_a_backup_first, "Saving a backup first")) {
                    BackupStore.save(context, "safety", Backup.Section.entries.toSet() - Backup.Section.EXTENSION_FILES)
                    ResetCenter.stage(context, setOf(s))
                    Restart.now(context)
                }
            }, modifier = Modifier.testTag("reset_confirm")) { Text(stringResource(R.string.back_up_and_reset)) } },
            dismissButton = { TextButton(onClick = { resetting = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (erase) {
        TsukiDialog(
            tone = DialogTone.CRITICAL,
            onDismissRequest = { erase = false },
            title = { Text(stringResource(R.string.erase_everything)) },
            text = { Text(stringResource(R.string.every_setting_list_source_and_extension)) },
            confirmButton = { TextButton(onClick = {
                erase = false
                work(tr(R.string.saving_a_backup_first, "Saving a backup first")) {
                    BackupStore.save(context, "safety", Backup.Section.entries.toSet() - Backup.Section.EXTENSION_FILES)
                    ResetCenter.eraseEverything(context)
                }
            }, modifier = Modifier.testTag("reset_erase_confirm")) { Text(stringResource(R.string.back_up_and_erase)) } },
            dismissButton = { TextButton(onClick = { erase = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun RestoreDialog(info: Backup.Info, onDismiss: () -> Unit, onRestore: (Set<Backup.Section>) -> Unit) {
    val available = info.sections
    var chosen by remember(info) { mutableStateOf(available - Backup.Section.EXTENSION_FILES) }
    var useFiles by remember(info) { mutableStateOf(false) }
    TsukiDialog(
        tone = DialogTone.WARNING,
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.restore_this_backup)) },
        text = {
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                Text(buildString {
                    append(tr(R.string.made, "Made ")).append(whenText(info.createdAt))
                    if (info.version.isNotBlank()) append(" with Yumeiro ").append(info.version)
                    if (info.device.isNotBlank()) append(" on ").append(info.device)
                    append('.')
                }, fontSize = 13.sp, color = TextSecondary)
                val facts = listOfNotNull(
                    info.counts.optInt("history").takeIf { it > 0 }?.let { "$it in history" },
                    info.counts.optInt("myList").takeIf { it > 0 }?.let { "$it in My List" },
                    info.extensions.takeIf { it > 0 }?.let { "$it extensions" },
                    info.counts.optInt("repositories").takeIf { it > 0 }?.let { "$it repositories" },
                )
                if (facts.isNotEmpty()) Text(facts.joinToString(" · "), fontSize = 13.sp, color = TextPrimary, modifier = Modifier.padding(top = 6.dp).testTag("restore_counts"))
                Spacer(Modifier.height(8.dp))
                Backup.Section.entries.filter { it in available && it != Backup.Section.EXTENSION_FILES }.forEach { s ->
                    CheckRow(s.label, s.hint, s in chosen, "restore_section_${s.name.lowercase()}") { on -> chosen = if (on) chosen + s else chosen - s }
                }
                if (Backup.Section.SOURCES in chosen && info.extensions > 0) {
                    Text(stringResource(R.string.extensions), fontWeight = FontWeight.SemiBold, color = TextPrimary, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
                    RadioRow(tr(R.string.download_them_again_recommended, "Download them again (recommended)"), tr(R.string.fresh_copies_from_their_own_repositories, "Fresh copies from their own repositories, checked like an update"), !useFiles, "restore_ext_redownload") { useFiles = false }
                    if (info.hasCode) {
                        RadioRow(tr(R.string.use_the_copies_in_this_backup, "Use the copies in this backup"), tr(R.string.works_offline_only_for_a_backup, "Works offline. Only for a backup you made yourself"), useFiles, "restore_ext_files") { useFiles = true }
                    }
                }
                if (Backup.Section.SECRETS in chosen) {
                    Text(stringResource(R.string.restore_secrets_note),
                        fontSize = 12.sp, color = TextSecondary, modifier = Modifier.padding(top = 8.dp).testTag("restore_secrets_note"))
                }
                Text(stringResource(R.string.whats_on_this_phone_now_is), fontSize = 12.sp, color = TextTertiary, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onRestore(if (useFiles && info.hasCode) chosen + Backup.Section.EXTENSION_FILES else chosen) },
                enabled = chosen.isNotEmpty(),
                modifier = Modifier.testTag("restore_confirm"),
            ) { Text(stringResource(R.string.restore)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** B20 S7: a password field (hidden text, no suggestions, no autofill of other apps' passwords). */
@Composable
private fun PasswordField(value: String, label: String, tag: String, onChange: (String) -> Unit) {
    androidx.compose.material3.OutlinedTextField(
        value = value, onValueChange = { onChange(it.take(256)) }, label = { Text(label) }, singleLine = true,
        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password, autoCorrectEnabled = false),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag(tag),
    )
}

/** B20 S7: asks for a locked backup's password. */
@Composable
private fun UnlockDialog(onDismiss: () -> Unit, onUnlock: (CharArray) -> Unit) {
    var typed by remember { mutableStateOf("") }
    TsukiDialog(
        tone = DialogTone.WARNING,
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.restore_locked_title)) },
        text = {
            Column {
                Text(stringResource(R.string.restore_locked_hint), fontSize = 13.sp, color = TextSecondary)
                PasswordField(typed, tr(R.string.password, "Password"), "restore_password") { typed = it }
            }
        },
        confirmButton = {
            TextButton(onClick = { onUnlock(typed.toCharArray()); typed = "" }, enabled = typed.isNotEmpty(), modifier = Modifier.testTag("restore_unlock")) { Text(stringResource(R.string.unlock)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun Block(title: String, hint: String?, content: @Composable () -> Unit) {
    Text(title, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(top = 18.dp))
    if (hint != null) Text(hint, color = TextTertiary, fontSize = 12.sp, lineHeight = 16.sp)
    Spacer(Modifier.height(8.dp))
    Card(Modifier.fillMaxWidth(), shape = yuRound(14), colors = CardDefaults.cardColors(containerColor = GlassFill)) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) { content() }
    }
}

@Composable
private fun CheckRow(title: String, hint: String, checked: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { onChange(!checked) }.padding(vertical = 4.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = onChange, colors = CheckboxDefaults.colors(checkedColor = SpotifyGreen, checkmarkColor = OnAccent))
        Column(Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(hint, color = TextTertiary, fontSize = 12.sp, lineHeight = 16.sp)
        }
    }
}

@Composable
private fun RadioRow(title: String, hint: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onClick).padding(vertical = 4.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick, colors = RadioButtonDefaults.colors(selectedColor = SpotifyGreen))
        Column(Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontSize = 14.sp)
            Text(hint, color = TextTertiary, fontSize = 12.sp, lineHeight = 16.sp)
        }
    }
}

/** A label with a few chips (the chosen one filled), for small fixed choices. */
@Composable
private fun ChoiceRow(title: String, options: List<Pair<Int, String>>, value: Int, tag: String, enabled: Boolean, onPick: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag(tag)) {
        Text(title, color = if (enabled) TextPrimary else TextTertiary, fontSize = 14.sp)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (v, label) ->
                val on = v == value
                if (on) {
                    Button(onClick = { onPick(v) }, enabled = enabled, shape = yuRound(16),
                        colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = OnAccent),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.heightIn(min = 36.dp).testTag("${tag}_$v")) { Text(label, fontSize = 12.sp, maxLines = 1) }
                } else {
                    OutlinedButton(onClick = { onPick(v) }, enabled = enabled, shape = yuRound(16),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.heightIn(min = 36.dp).testTag("${tag}_$v")) { Text(label, fontSize = 12.sp, maxLines = 1) }
                }
            }
        }
    }
}

@Composable
private fun BackupRow(item: BackupStore.Item, index: Int, onRestore: () -> Unit, onDelete: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onRestore).padding(vertical = 6.dp).testTag("backup_item_$index"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Restore, contentDescription = null, tint = SpotifyGreen, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                when (item.kind) { "auto" -> tr(R.string.automatic_backup, "Automatic backup"); "safety" -> tr(R.string.saved_before_a_restore_or_reset, "Saved before a restore or reset"); else -> tr(R.string.backup, "Backup") },
                color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            )
            Text(
                listOf(whenText(item.modified), item.size.takeIf { it > 0 }?.let { formatFileSize(it) }).filterNotNull().joinToString(" · "),
                color = TextTertiary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onDelete, modifier = Modifier.testTag("backup_item_${index}_delete")) {
            Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.delete_backup), tint = TextTertiary)
        }
    }
}

private fun whenText(at: Long): String =
    if (at <= 0) "at an unknown time"
    else android.text.format.DateUtils.getRelativeTimeSpanString(at, System.currentTimeMillis(), android.text.format.DateUtils.MINUTE_IN_MILLIS).toString()

/** r44 N16: the toast after Clean old backups (read outside composition, so it follows the current locale). */
private fun cleanedText(c: android.content.Context, n: Int): String = c.getString(R.string.r44_bk_cleaned, n)
