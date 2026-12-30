/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.cloud

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.cloud.CloudEntry
import dev.asfakul.yumeiro.cloud.CloudIndex
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.download.DownloadSize
import dev.asfakul.yumeiro.ui.screens.settings.GlassGroup
import dev.asfakul.yumeiro.ui.screens.settings.GroupLabel
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette

/** r53 item 27 (8): storage used, largest files, duplicates and recent uploads, all from the local index. */
@Composable
internal fun CloudInsightsTab() {
    val p = LocalMtPalette.current
    val data by CloudIndex.data.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    val ins = remember(data) { CloudIndex.Rules.insights(data) }
    val going = remember(data) {
        val prefs = context.getSharedPreferences("mt_player_video_prefs", android.content.Context.MODE_PRIVATE)
        data.entries.filter { prefs.getLong("pos_" + CloudActions.positionId(it), 0L) > 0L }.sortedByDescending { it.addedAt }.take(5)
    }
    if (ins.count == 0) { CloudEmpty(tr(R.string.cloud_empty, "Nothing in YTG Cloud yet. Pick YTG Cloud in any download popup.")); return }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 96.dp).testTag("cloud_insights"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GlassGroup {
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Stat(tr(R.string.cloud_used, "Used"), DownloadSize.sizeText(ins.used))
                Stat(tr(R.string.cloud_files, "Files"), ins.count.toString())
                Stat(tr(R.string.cloud_duplicates, "Duplicates"), ins.duplicates.size.toString())
            }
        }
        if (going.isNotEmpty()) Section(tr(R.string.continue_watching, "Continue watching"), going)
        Section(tr(R.string.cloud_largest, "Largest"), ins.largest)
        if (ins.duplicates.isNotEmpty()) Section(tr(R.string.cloud_duplicates, "Duplicates"), ins.duplicates.flatten())
        Section(tr(R.string.cloud_recent, "Recent"), ins.recent)
        Text(tr(R.string.cloud_insights_note, "Counted from the files YumePlus saved; Telegram itself has no storage limit."), color = p.textTertiary, fontSize = 12.sp)
    }
}

@Composable
private fun Stat(label: String, value: String) {
    val p = LocalMtPalette.current
    Column {
        Text(value, color = p.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(label, color = p.textTertiary, fontSize = 12.sp)
    }
}

@Composable
private fun Section(title: String, items: List<CloudEntry>) {
    val p = LocalMtPalette.current
    GroupLabel(title)
    GlassGroup {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
            items.forEach { e ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Text(e.name, color = p.textPrimary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(DownloadSize.sizeText(e.size), color = p.textTertiary, fontSize = 12.sp, modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
    }
}
