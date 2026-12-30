/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.diagnostics.FeatureContainment
import dev.asfakul.yumeiro.diagnostics.FeatureContainment.Feature
import dev.asfakul.yumeiro.diagnostics.FeatureContainment.Health
import dev.asfakul.yumeiro.diagnostics.StartupGuard
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.ui.theme.TextTertiary

/**
 * 22-Dec item 72 B-D (Settings > Diagnostics): Safe Mode with its off switch, each feature's health (tap a feature with
 * errors to reset it), and "Disable feature" for the ones that can be switched off without touching the rest.
 */
@Composable
internal fun FeatureHealthCard() {
    val context = LocalContext.current
    val tick by FeatureContainment.tick.collectAsState()
    val off by FeatureContainment.off.collectAsState()
    val safe by StartupGuard.safe.collectAsState()
    remember { FeatureContainment.blockedFlagKeys(context); StartupGuard.safeMode(context) }
    if (safe) {
        GroupLabel(tr(R.string.safe_mode, "Safe Mode"))
        SettingsCard {
            SettingsActionRow(
                tr(R.string.safe_mode_on, "Safe Mode is on"),
                tr(R.string.safe_mode_on_sub, "YumePlus stopped while starting %1\$d times, so optional features are off. Tap to turn them back on.", StartupGuard.SAFE_AFTER),
                "diag_safe_mode_off", status = tr(R.string.turn_off, "Turn off"), ok = false,
            ) {
                StartupGuard.leaveSafeMode(context)
                dev.asfakul.yumeiro.ui.components.AppMessages.success(context, tr(R.string.safe_mode_left, "Safe Mode is off. Every feature is back"))
            }
        }
    }
    GroupLabel(tr(R.string.feature_health, "Feature health"))
    SettingsCard {
        Feature.entries.forEach { f ->
            val h = remember(tick, f) { FeatureContainment.health(f) }
            val n = remember(tick, f) { FeatureContainment.recentErrors(f) }
            val word = when (h) {
                Health.HEALTHY -> tr(R.string.health_healthy, "Healthy")
                Health.DEGRADED -> tr(R.string.health_degraded, "Degraded")
                Health.FAILING -> tr(R.string.health_failing, "Failing")
            }
            val sub = if (n == 0) tr(R.string.health_no_errors, "No errors in the last 10 minutes")
            else tr(R.string.health_errors_reset, "%1\$d errors in the last 10 minutes. Tap to reset", n)
            SettingsActionRow(f.label, sub, "diag_health_${f.name.lowercase()}", status = word, ok = h == Health.HEALTHY) {
                if (n > 0) FeatureContainment.reset(f)
            }
        }
    }
    GroupLabel(tr(R.string.disable_feature, "Disable feature"))
    SettingsCard {
        Feature.entries.filter { it.switchable }.forEach { f ->
            val disabled = f in off
            SettingsToggleRow(
                f.label,
                if (safe) tr(R.string.off_in_safe_mode, "Off while Safe Mode is on")
                else if (disabled) tr(R.string.feature_off_sub, "Off. The rest of YumePlus works as usual") else tr(R.string.feature_on_sub, "On"),
                checked = !disabled && !safe,
                onCheckedChange = { on -> FeatureContainment.setOff(context, f, !on) },
                testTag = "diag_switch_${f.name.lowercase()}",
                enabled = !safe,
            )
        }
        Text(
            tr(R.string.disable_feature_note, "Turning a feature off hides it everywhere until you turn it on again. Your data stays."),
            color = TextTertiary, fontSize = 11.5.sp, modifier = Modifier.padding(top = 6.dp, bottom = 4.dp).testTag("diag_switch_note"),
        )
    }
}
