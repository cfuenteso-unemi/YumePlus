/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import dev.asfakul.yumeiro.ui.components.GlassOutlinedButton as OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.addons.AddonBackups
import dev.asfakul.yumeiro.addons.AddonManager
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.update.ui.formatBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * R28 item 44: Settings → Add-ons & libraries. Every plugin, add-on, filter list and engine the app uses, by kind,
 * with Update / Update all / automatic updates / Roll back / Delete / Clear data / Clear caches / Verify. The
 * actions live in [AddonManager]; this page only lists and routes. Test tags start with `addons_`.
 */
@Composable
internal fun AddonManagerPage() {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val pending by AddonManager.pending.collectAsState()
    val checking by AddonManager.checking.collectAsState()
    // Re-read after each action and whenever a manager's state changes (installs elsewhere).
    val cs by dev.asfakul.yumeiro.online.ExtensionManager.state.collectAsState()
    val ty by dev.asfakul.yumeiro.sources.tachiyomi.TachiyomiExtensions.state.collectAsState()
    val eco by dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry.state.collectAsState()
    val js by dev.asfakul.yumeiro.sources.js.JsSources.state.collectAsState()
    val nv by dev.asfakul.yumeiro.sources.novel.NovelSources.state.collectAsState()
    val st by dev.asfakul.yumeiro.sources.stremio.StremioAddons.addons.collectAsState()
    var items by remember { mutableStateOf<List<AddonManager.Item>>(emptyList()) }
    var keptBytes by remember { mutableStateOf(0L) }
    LaunchedEffect(Unit) {
        dev.asfakul.yumeiro.sources.tachiyomi.TachiyomiExtensions.ensureLoaded(context.applicationContext)
    }
    LaunchedEffect(tick, cs.installed, ty.installed, eco.installed, js.installed, nv.installed, st) {
        items = withContext(Dispatchers.IO) { AddonManager.list(context.applicationContext) }
        keptBytes = withContext(Dispatchers.IO) { AddonBackups.totalBytes(context.applicationContext) }
    }
    var autoAll by remember { mutableStateOf(AddonManager.autoAll(context)) }
    var busy by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf<AddonManager.Item?>(null) }

    // r74: one job at a time, but a tap during another job waits its turn instead of being dropped (Update tapped
    // while "Check add-ons for updates" was still finishing did nothing, device run 51747822773). A second tap on
    // something already waiting or running is a double tap and is ignored.
    val lane = remember { kotlinx.coroutines.sync.Mutex() }
    val waiting = remember { java.util.Collections.synchronizedSet(HashSet<String>()) }

    fun run(id: String, block: suspend () -> String?) {
        if (busy == id || !waiting.add(id)) { android.util.Log.i("YuAddons", "job $id ignored (busy=$busy)"); return }
        android.util.Log.i("YuAddons", "job $id queued (busy=$busy)")
        // r44: add-on downloads and updates outlive the page (leaving it showed "rememberCoroutineScope left the composition").
        dev.asfakul.yumeiro.online.ExtensionJobs.launch {
            val r = lane.withLock {
                waiting.remove(id); busy = id
                android.util.Log.i("YuAddons", "job $id started")
                runCatching { block() }.also { busy = null; tick++ }
            }
            val msg = r.getOrElse { if (dev.asfakul.yumeiro.online.ExtensionJobs.isCancel(it)) null else dev.asfakul.yumeiro.online.OnlineErrors.friendly(it) } // 22-Dec item 76 A: never a class name
            if (msg != null) AppMessages.show(context, msg)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.testTag("addons_page")) {
        GroupLabel(tr(R.string.am_updates, "Updates"))
        SettingsCard {
            SettingsToggleRow(
                tr(R.string.am_auto_all, "Update add-ons automatically"),
                tr(R.string.am_auto_all_sub, "CloudStream, Aniyomi, Mihon, script sources, Mangayomi and novel plugins update when the app opens (at most every 6 hours)"),
                autoAll, { autoAll = it; AddonManager.setAutoAll(context, it) }, "addons_auto_all",
            )
            SettingsDivider()
            SettingsActionRow(
                tr(R.string.am_check, "Check add-ons for updates"),
                if (checking) tr(R.string.am_checking, "Checking every repository…") else tr(R.string.am_pending_n, "Updates ready: %1\$d", pending.size),
                "addons_check",
            ) { run("check") {
                AddonManager.checkUpdates(context.applicationContext)
                // r44 N17: what was found installs right away for add-ons with automatic updates on (no Update tap).
                if (!AddonManager.autoAll(context)) null
                else {
                    val (ok, failed) = AddonManager.updateAll(context.applicationContext, onlyAuto = true)
                    when {
                        failed.isNotEmpty() -> tr(R.string.am_failed_list, "Not updated: %1\$s", failed.joinToString())
                        ok.isNotEmpty() -> tr(R.string.am_updated_n, "Updated %1\$d", ok.size)
                        else -> null
                    }
                }
            } }
            if (pending.isNotEmpty()) {
                SettingsDivider()
                SettingsActionRow(tr(R.string.am_update_all, "Update all add-ons"), pending.values.joinToString { it.name }.take(160), "addons_update_all") {
                    run("all") {
                        val (ok, bad) = AddonManager.updateAll(context.applicationContext)
                        buildString {
                            append(tr(R.string.am_updated_n, "Updated %1\$d", ok.size))
                            if (bad.isNotEmpty()) append(". ").append(tr(R.string.am_failed_list, "Not updated: %1\$s", bad.joinToString()))
                        }
                    }
                }
            }
            SettingsDivider()
            SettingsActionRow(tr(R.string.am_clear_cache, "Clear source caches"), tr(R.string.am_clear_cache_sub, "Saved pages, images and web data of every source. Add-ons and their settings stay"), "addons_clear_cache") {
                run("cache") { tr(R.string.am_freed, "Freed %1\$s", formatBytes(AddonManager.clearCaches(context.applicationContext))) }
            }
            SettingsDivider()
            SettingsActionRow(tr(R.string.am_free_rollback, "Free the rollback space"), tr(R.string.am_free_rollback_sub, "Earlier versions kept for Roll back: %1\$s", formatBytes(keptBytes)), "addons_free_rollback") {
                run("prev") { AddonBackups.clearAll(context.applicationContext); null }
            }
            if (busy != null) Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.width(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(tr(R.string.am_working, "Working…"), color = TextTertiary, fontSize = 12.sp)
            }
        }
        for (kind in AddonManager.Kind.entries) {
            val rows = items.filter { it.kind == kind }
            if (rows.isEmpty()) continue
            GroupLabel("${kindLabel(kind)} · ${rows.size}", Modifier.testTag("addons_kind_${kind.name.lowercase()}"))
            SettingsCard {
                rows.forEachIndexed { i, item ->
                    if (i > 0) SettingsDivider()
                    AddonRow(item, pending[item.id], busy == item.id,
                        onUpdate = { run(item.id) { AddonManager.update(context.applicationContext, item.id) ?: tr(R.string.am_updated_one, "%1\$s updated", item.name) } },
                        onRollback = { run(item.id) { AddonManager.rollback(context.applicationContext, item) ?: tr(R.string.am_rolled_back, "%1\$s is back on %2\$s. Automatic updates are off for it", item.name, item.previous.orEmpty()) } },
                        onAuto = { on -> run(item.id) { AddonManager.setAuto(context.applicationContext, item, on); null } },
                        onClearData = { run(item.id) { AddonManager.clearData(context.applicationContext, item) ?: tr(R.string.am_data_cleared, "Data of %1\$s cleared", item.name) } },
                        onRefresh = { run(item.id) { AddonManager.refresh(context.applicationContext, item) ?: tr(R.string.am_refreshed, "%1\$s refreshed", item.name) } },
                        onVerify = { run(item.id) { withContext(Dispatchers.IO) { AddonManager.verify(context.applicationContext, item.key) } } },
                        onDownload = { run(item.id) { if (AddonManager.downloadEngine(context.applicationContext, item.key)) tr(R.string.am_engine_ready, "%1\$s is ready", item.name) else tr(R.string.am_engine_failed, "%1\$s couldn't be downloaded", item.name) } },
                        onDelete = { confirmDelete = item },
                    )
                }
            }
        }
    }
    confirmDelete?.let { item ->
        dev.asfakul.yumeiro.ui.components.TsukiDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(tr(R.string.am_delete_q, "Delete %1\$s?", item.name)) },
            text = { Text(if (item.kind == AddonManager.Kind.ENGINE) tr(R.string.am_delete_engine_sub, "It downloads again the next time it's needed.") else tr(R.string.am_delete_sub, "It's removed from this profile with its kept earlier version.")) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = null; run(item.id) { AddonManager.delete(context.applicationContext, item) ?: tr(R.string.am_deleted, "%1\$s deleted", item.name) } }, modifier = Modifier.testTag("addons_delete_confirm")) {
                    Text(tr(R.string.am_delete, "Delete"))
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text(tr(R.string.am_cancel, "Cancel")) } },
        )
    }
}

private fun kindLabel(k: AddonManager.Kind): String = when (k) {
    AddonManager.Kind.CLOUDSTREAM -> "CloudStream"
    AddonManager.Kind.ANIYOMI -> "Aniyomi"
    AddonManager.Kind.MIHON -> "Mihon"
    AddonManager.Kind.SCRIPT -> tr(R.string.am_kind_script, "Script sources")
    AddonManager.Kind.MANGAYOMI -> "Mangayomi"
    AddonManager.Kind.NOVEL -> tr(R.string.am_kind_novel, "Novel plugins")
    AddonManager.Kind.STREMIO -> tr(R.string.am_kind_stremio, "Stremio add-ons")
    AddonManager.Kind.PLAYLIST -> tr(R.string.am_kind_playlist, "Stream playlists")
    AddonManager.Kind.ENGINE -> tr(R.string.am_kind_engine, "Downloaded engines")
    AddonManager.Kind.FILTER -> tr(R.string.am_kind_filter, "Ad filter lists")
    AddonManager.Kind.BUNDLED -> tr(R.string.am_kind_bundled, "Built into the app")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddonRow(
    item: AddonManager.Item, update: AddonManager.Pending?, working: Boolean,
    onUpdate: () -> Unit, onRollback: () -> Unit, onAuto: (Boolean) -> Unit, onClearData: () -> Unit,
    onRefresh: () -> Unit, onVerify: () -> Unit, onDownload: () -> Unit, onDelete: () -> Unit,
) {
    var open by remember(item.id) { mutableStateOf(false) }
    val tag = "addons_item_${item.kind.name.lowercase()}_${item.key.hashCode().toUInt().toString(16)}"
    Column(Modifier.fillMaxWidth().testTag(tag)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(enabled = item.kind != AddonManager.Kind.BUNDLED) { open = !open }.padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(item.name, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
                val line = buildList {
                    if (item.version.isNotBlank()) add(if (update != null) "${item.version} → ${update.to}" else item.version)
                    if (item.detail.isNotBlank()) add(item.detail)
                    if (item.sizeBytes > 0) add(formatBytes(item.sizeBytes))
                }.joinToString(" · ")
                if (line.isNotBlank()) Text(line, color = TextTertiary, fontSize = 12.5.sp, maxLines = 2)
                item.error?.let { Text(it, color = dev.asfakul.yumeiro.ui.theme.DangerTone, fontSize = 12.sp, maxLines = 3) }
            }
            if (working) CircularProgressIndicator(Modifier.width(18.dp), strokeWidth = 2.dp)
            else if (update != null) TextButton(onClick = onUpdate, modifier = Modifier.testTag("${tag}_update")) { Text(tr(R.string.am_update, "Update")) }
        }
        if (open) {
            if (item.auto != null) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (item.kind == AddonManager.Kind.FILTER) tr(R.string.am_use_list, "Use this list") else tr(R.string.am_auto_one, "Update automatically"),
                    color = TextSecondary, fontSize = 13.5.sp, modifier = Modifier.weight(1f),
                )
                Switch(checked = item.auto, onCheckedChange = onAuto, colors = dev.asfakul.yumeiro.ui.theme.yumeSwitchColors(), modifier = Modifier.testTag("${tag}_auto"))
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                item.previous?.let { v -> OutlinedButton(onClick = onRollback, modifier = Modifier.testTag("${tag}_rollback")) { Text(tr(R.string.am_rollback_to, "Roll back to %1\$s", v)) } }
                if (item.canRefresh) OutlinedButton(onClick = onRefresh, modifier = Modifier.testTag("${tag}_refresh")) { Text(tr(R.string.am_refresh, "Refresh")) }
                if (item.canClearData) OutlinedButton(onClick = onClearData, modifier = Modifier.testTag("${tag}_clear")) { Text(tr(R.string.am_clear_data, "Clear data")) }
                if (item.canVerify) {
                    OutlinedButton(onClick = onVerify, modifier = Modifier.testTag("${tag}_verify")) { Text(tr(R.string.am_verify, "Verify")) }
                    if (item.sizeBytes == 0L) OutlinedButton(onClick = onDownload, modifier = Modifier.testTag("${tag}_download")) { Text(tr(R.string.am_download, "Download")) }
                }
                if (item.canDelete) OutlinedButton(onClick = onDelete, modifier = Modifier.testTag("${tag}_delete")) { Text(tr(R.string.am_delete, "Delete")) }
            }
        }
    }
}
