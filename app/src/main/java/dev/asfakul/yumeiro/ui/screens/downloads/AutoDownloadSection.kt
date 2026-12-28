/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.downloads

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.notify.AutoDownloadRules
import dev.asfakul.yumeiro.online.NewEpisodesWorker
import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.ui.screens.settings.SettingsCard
import dev.asfakul.yumeiro.ui.screens.settings.SettingsToggleRow
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextTertiary

/**
 * r62 item 11: Downloads → settings → "Download new episodes automatically". Off by default; on, only the titles picked
 * here get their new episodes queued, as ordinary downloads (Wi-Fi only and a free-space floor by default).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AutoDownloadSection() {
    val context = LocalContext.current
    remember { AutoDownloadRules.init(context); OnlineBookmarks.ensureLoaded(context); true }
    val rules by AutoDownloadRules.rules.collectAsState()
    val all by OnlineBookmarks.items.collectAsState()
    val followed = remember(all) { NewEpisodesWorker.due(all) }
    SettingsCard {
        SettingsToggleRow(
            tr(R.string.auto_download_new_episodes, "Download new episodes automatically"),
            tr(R.string.auto_download_new_episodes_body, "New episodes of the titles you pick below are queued as normal downloads"),
            rules.enabled, { AutoDownloadRules.setEnabled(context, it) }, "auto_dl_enabled",
        )
        if (rules.enabled) {
            SettingsToggleRow(
                tr(R.string.auto_download_wifi_only, "Only on Wi-Fi"),
                tr(R.string.auto_download_wifi_only_body, "On mobile data, new episodes wait for Wi-Fi"),
                rules.wifiOnly, { AutoDownloadRules.setWifiOnly(context, it) }, "auto_dl_wifi",
            )
            Text(tr(R.string.auto_download_keep_free, "Keep this much space free"), color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            FlowRow(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AutoDownloadRules.MIN_FREE_CHOICES.forEach { mb ->
                    FilterChip(selected = mb == rules.minFreeMb, onClick = { AutoDownloadRules.setMinFreeMb(context, mb) },
                        label = { Text(if (mb >= 1024) "${mb / 1024} GB" else "$mb MB") }, modifier = Modifier.testTag("auto_dl_free_$mb"))
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
            Text(tr(R.string.auto_download_titles, "Titles"), color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            if (followed.isEmpty()) Text(tr(R.string.auto_download_no_titles, "Add a series to My List to pick it here"), color = TextTertiary, fontSize = 12.sp)
            Column {
                followed.forEach { b ->
                    SettingsToggleRow(b.name, b.status.label, b.key in rules.titles,
                        { AutoDownloadRules.setTitle(context, b.key, it) }, "auto_dl_title_${b.key.hashCode()}")
                }
            }
        }
    }
}
