/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.sources

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lagradost.cloudstream3.MainAPI
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.SourceStatusLog
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.ui.components.Icon
import dev.asfakul.yumeiro.ui.components.SpaceCard
import dev.asfakul.yumeiro.ui.components.SpaceHero
import dev.asfakul.yumeiro.ui.components.SpaceStat
import dev.asfakul.yumeiro.ui.components.StatusDot
import dev.asfakul.yumeiro.ui.theme.OnAccent
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.yuRound

/** 22-Dec item 67: the colour of a health state. */
@Composable
internal fun healthColor(h: SourceStatusLog.Health?): Color = when (h) {
    SourceStatusLog.Health.HEALTHY -> dev.asfakul.yumeiro.ui.theme.SuccessTone
    SourceStatusLog.Health.DEGRADED -> dev.asfakul.yumeiro.ui.theme.WarningTone
    SourceStatusLog.Health.DOWN -> dev.asfakul.yumeiro.ui.theme.DangerTone
    else -> TextTertiary.copy(alpha = 0.5f)
}

internal fun healthLabel(h: SourceStatusLog.Health?): String = when (h) {
    SourceStatusLog.Health.HEALTHY -> tr(R.string.ss_healthy, "Healthy")
    SourceStatusLog.Health.DEGRADED -> tr(R.string.ss_degraded, "Degraded")
    SourceStatusLog.Health.DOWN -> tr(R.string.ss_down, "Down")
    else -> tr(R.string.ss_unknown, "Not checked yet")
}

/** The summary at the top: total, healthy, degraded, down, not checked. */
@Composable
internal fun StatusHero(t: SourceStatusLog.Totals) {
    SpaceHero(
        dev.asfakul.yumeiro.ui.components.SpaceLook(
            "健", tr(R.string.source_status, "Source status"),
            tr(R.string.ss_summary, "How every installed source has answered lately: your searches and the checks here."),
            Color(dev.asfakul.yumeiro.ui.components.ToolLooks.WAKATAKE),
        ),
        stats = listOf(
            SpaceStat("${t.healthy}", healthLabel(SourceStatusLog.Health.HEALTHY), healthColor(SourceStatusLog.Health.HEALTHY), "ss_stat_healthy"),
            SpaceStat("${t.degraded}", healthLabel(SourceStatusLog.Health.DEGRADED), healthColor(SourceStatusLog.Health.DEGRADED), "ss_stat_degraded"),
            SpaceStat("${t.down}", healthLabel(SourceStatusLog.Health.DOWN), healthColor(SourceStatusLog.Health.DOWN), "ss_stat_down"),
            SpaceStat("${t.unknown}", healthLabel(SourceStatusLog.Health.UNKNOWN), TextSecondary, "ss_stat_unknown"),
        ),
        tag = "ss_summary",
    )
}

/** Check all sources, and the public status page. */
@Composable
internal fun RunRow(running: Boolean, any: Boolean, first: Boolean, onRun: () -> Unit) {
    Column {
        Button(onClick = onRun, enabled = !running && any, shape = yuRound(20), modifier = Modifier.testTag("source_health_run"),
            colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = OnAccent)) {
            Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text(if (first) tr(R.string.check_all_sources, "Check all sources") else tr(R.string.check_again, "Check again"))
        }
        Text(stringResource(R.string.checks_run_on_your_phone_and), color = TextTertiary, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        val uri = androidx.compose.ui.platform.LocalUriHandler.current
        TextButton(onClick = { runCatching { uri.openUri("https://yumeiro.click/status") } }, contentPadding = PaddingValues(0.dp)) {
            Text(stringResource(R.string.see_the_public_status_of_every), color = SpotifyGreen, fontSize = 13.sp)
        }
    }
}

/** Pure-ish: "12 of 15 fetches succeeded in 24 h · 830 ms", or the live check's result. */
internal fun statusLine(s: SourceStatusLog.Summary?, live: Health?): String = when {
    live != null -> "${live.detail} · ${live.ms} ms"
    s == null || s.total24 == 0 -> if (s?.lastOk != null || s?.lastFail != null) tr(R.string.ss_no_recent, "No attempts in the last 24 h") else tr(R.string.not_checked, "Not checked")
    else -> s.let { tr(R.string.ss_rate, "%1\$d of %2\$d fetches succeeded in 24 h", it.ok24, it.total24) + (if (it.avgMs > 0) " · ${it.avgMs} ms" else "") }
}

/** A row's live state: its summary, the check just run and whether its detail is open. */
internal class SourceRowState(val summary: SourceStatusLog.Summary?, val live: Health?, val open: Boolean)

/**
 * One source: dot, name, ecosystem, its repository line and status line. Tapping opens the detail: the last attempts,
 * Retry now, Reset status, Turn off its extension ([onDisable] null when it has none) and Notify me.
 */
@Composable
internal fun SourceRow(
    a: MainAPI,
    st: SourceRowState,
    onToggle: () -> Unit,
    actions: SourceActions,
) {
    val s = st.summary
    val live = st.live
    val open = st.open
    SpaceCard("ss_row_${a.name}") {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onToggle).padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusDot(if (live != null && s?.health == null) (if (live.ok) dev.asfakul.yumeiro.ui.theme.SuccessTone else dev.asfakul.yumeiro.ui.theme.DangerTone) else healthColor(s?.health))
            Spacer(Modifier.width(10.dp))
            // 22-Dec item 68 B: the provider's real logo (glyph until it loads; off with Show provider logos).
            dev.asfakul.yumeiro.ui.screens.online.ExtensionLogo(a.name, 30.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(a.name, color = TextPrimary, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Spacer(Modifier.width(8.dp))
                    Text(SourceHub.ecosystemOf(a).label, color = SpotifyGreen, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
                Text(healthLabel(s?.health) + " · " + statusLine(s, live), color = TextTertiary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                dev.asfakul.yumeiro.ui.screens.sources.breakerText(dev.asfakul.yumeiro.diagnostics.Breakers.sources.snapshot(a.name))?.let {
                    Text(it, color = dev.asfakul.yumeiro.ui.theme.WarningTone, fontSize = 11.sp, maxLines = 1)
                }
            }
        }
        if (open) SourceDetail(a.name, actions)
    }
}

/** What a source row can do. */
internal class SourceActions(val onRetry: () -> Unit, val onReset: () -> Unit, val onDisable: (() -> Unit)?)

@Composable
private fun SourceDetail(name: String, actions: SourceActions) {
    val context = LocalContext.current
    val notify by SourceStatusLog.notify.collectAsState()
    val tick by SourceStatusLog.changes.collectAsState()
    val attempts = androidx.compose.runtime.remember(name, tick) { SourceStatusLog.attempts(name).asReversed().take(10) }
    Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 12.dp).testTag("ss_detail_$name"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(tr(R.string.ss_last_attempts, "Last attempts"), color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        if (attempts.isEmpty()) Text(tr(R.string.ss_no_attempts, "Nothing yet. Retry now checks it."), color = TextTertiary, fontSize = 12.sp)
        attempts.forEach { at ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(if (at.ok) dev.asfakul.yumeiro.ui.theme.SuccessTone else dev.asfakul.yumeiro.ui.theme.DangerTone)
                Spacer(Modifier.width(8.dp))
                Text(android.text.format.DateUtils.getRelativeTimeSpanString(at.at).toString() + " · ${at.ms} ms" + (at.error?.let { " · $it" } ?: ""),
                    color = TextTertiary, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TextButton(onClick = actions.onRetry, modifier = Modifier.testTag("ss_retry_$name")) {
                Icon(Icons.Default.Refresh, null, tint = SpotifyGreen); Spacer(Modifier.width(4.dp)); Text(tr(R.string.ss_retry, "Retry now"), color = SpotifyGreen)
            }
            TextButton(onClick = actions.onReset, modifier = Modifier.testTag("ss_reset_$name")) {
                Icon(Icons.Default.RestartAlt, null, tint = TextSecondary); Spacer(Modifier.width(4.dp)); Text(tr(R.string.ss_reset, "Reset status"), color = TextSecondary)
            }
            actions.onDisable?.let { off ->
                TextButton(onClick = off, modifier = Modifier.testTag("ss_disable_$name")) {
                    Icon(Icons.Default.Block, null, tint = dev.asfakul.yumeiro.ui.theme.DangerTone); Spacer(Modifier.width(4.dp))
                    Text(tr(R.string.ss_disable, "Turn off"), color = dev.asfakul.yumeiro.ui.theme.DangerTone)
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(tr(R.string.ss_notify, "Notify me when it is down"), color = TextPrimary, fontSize = 13.sp)
                Text(tr(R.string.ss_notify_hint, "One notice a day while it stays down for over 24 hours"), color = TextTertiary, fontSize = 11.sp)
            }
            Switch(checked = name in notify, onCheckedChange = { SourceStatusLog.setNotify(context, name, it) }, modifier = Modifier.testTag("ss_notify_$name"))
        }
    }
}
