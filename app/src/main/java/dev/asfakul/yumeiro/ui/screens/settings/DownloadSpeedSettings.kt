/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.online.download.DownloadSettings
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextTertiary

/** r52 Q17: "Connections per download": Auto (4, 2 on low-end phones) or 2 / 4 / 6 / 8 at once. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DownloadSpeedSection() {
    val context = LocalContext.current
    val chosen by DownloadSettings.connections.collectAsState()
    Text(stringResource(R.string.download_connections), color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    Text(stringResource(R.string.download_connections_desc_r85), color = TextTertiary, fontSize = 12.sp)
    FlowRow(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        DownloadSettings.CONNECTION_CHOICES.forEach { n ->
            FilterChip(
                selected = n == chosen,
                onClick = { DownloadSettings.setConnections(context, n) },
                label = { Text(if (n == 0) stringResource(R.string.auto) else "$n") },
                modifier = Modifier.testTag("setting_connections_$n"),
            )
        }
    }
}
