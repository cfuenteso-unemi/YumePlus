/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.settings

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.ui.components.YuMenu
import dev.asfakul.yumeiro.ui.components.YuMenuItem
import dev.asfakul.yumeiro.ui.seasonal.SeasonMode
import dev.asfakul.yumeiro.ui.seasonal.SeasonalSettings

internal fun seasonModeLabel(m: SeasonMode): String = when (m) {
    SeasonMode.AUTO -> tr(R.string.seasonal_auto, "Auto (1 December – 6 January)")
    SeasonMode.ON -> tr(R.string.seasonal_on, "On")
    SeasonMode.OFF -> tr(R.string.seasonal_off, "Off")
}

/** 22-Dec item 83 E: Settings > Look & feel > Seasonal: theme Auto / On / Off, Snowfall, Seasonal message. */
@Composable
internal fun SeasonalCard() {
    val context = LocalContext.current
    LaunchedEffect(Unit) { SeasonalSettings.load(context) }
    val mode by SeasonalSettings.mode.collectAsState()
    val snow by SeasonalSettings.snow.collectAsState()
    val message by SeasonalSettings.message.collectAsState()
    var picking by remember { mutableStateOf(false) }
    SettingsCard {
        SettingsActionRow(tr(R.string.seasonal_theme, "Seasonal theme"), seasonModeLabel(mode), "seasonal_mode") { picking = true }
        SettingsDivider()
        SettingsToggleRow(
            tr(R.string.seasonal_snow, "Snowfall"),
            tr(R.string.seasonal_snow_sub, "Light snow on Home and the opening screen. Never on the player or while reading; stops with Battery saver."),
            snow, { SeasonalSettings.setSnow(context, it) }, "seasonal_snow",
        )
        SettingsDivider()
        SettingsToggleRow(
            tr(R.string.seasonal_message, "Seasonal message"),
            tr(R.string.seasonal_message_sub, "A small greeting on Home, at most once a day"),
            message, { SeasonalSettings.setMessage(context, it) }, "seasonal_message",
        )
    }
    YuMenu(expanded = picking, onDismissRequest = { picking = false }, title = tr(R.string.seasonal_theme, "Seasonal theme")) {
        SeasonMode.entries.forEach { m ->
            YuMenuItem(
                text = { Text(seasonModeLabel(m)) },
                onClick = { SeasonalSettings.setMode(context, m); picking = false },
                modifier = Modifier.testTag("seasonal_mode_${m.code}"),
            )
        }
    }
}
