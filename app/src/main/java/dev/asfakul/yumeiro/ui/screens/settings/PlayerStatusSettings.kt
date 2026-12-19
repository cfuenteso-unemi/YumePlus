/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.player.PlayerSettings
import androidx.compose.material3.Text
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary

/** r52 Q14/Q15: Settings › Player: clock and battery in the player, and how much of a stream loads ahead. */
@Composable
internal fun PlayerStatusSettings() {
    val context = LocalContext.current
    val clock by PlayerSettings.showClock.collectAsState()
    val battery by PlayerSettings.showBattery.collectAsState()
    val readAhead by PlayerSettings.readAheadMb.collectAsState()
    SettingsToggleRow(tr(R.string.show_clock_in_player, "Show the time in the player"), tr(R.string.show_clock_in_player_desc, "The time shows under the title with the player controls"), clock,
        { PlayerSettings.setShowClock(context, it) }, "toggle_player_clock")
    SettingsDivider()
    SettingsToggleRow(tr(R.string.show_battery_in_player, "Show the battery in the player"), tr(R.string.show_battery_in_player_desc, "The battery level shows under the title with the player controls"), battery,
        { PlayerSettings.setShowBattery(context, it) }, "toggle_player_battery")
    SettingsDivider()
    Text(tr(R.string.stream_read_ahead, "Stream read-ahead"), color = TextPrimary, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 6.dp))
    Text(tr(R.string.stream_read_ahead_desc, "How much of an online video loads ahead into memory. Auto sizes it from this device; at most half the app's memory is used"),
        color = TextSecondary, style = MaterialTheme.typography.bodySmall)
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 6.dp).testTag("player_read_ahead"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PlayerSettings.READ_AHEAD_CHOICES.forEach { mb ->
            FilterChip(
                selected = readAhead == mb, onClick = { PlayerSettings.setReadAheadMb(context, mb) },
                label = { Text(if (mb == 0) tr(R.string.auto, "Auto") else tr(R.string.megabytes_n, "%1\$d MB", mb)) },
                modifier = Modifier.testTag("player_read_ahead_$mb"),
            )
        }
    }
    SettingsDivider()
}
