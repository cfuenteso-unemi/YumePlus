/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.settings

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.network.ModernTls
import dev.asfakul.yumeiro.network.WgConfig
import dev.asfakul.yumeiro.network.YuWireGuard
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Product name and the config's shape (not translated). */
private const val WIREGUARD = "WireGuard"
private const val CONF_SAMPLE = "[Interface]\nPrivateKey = …\nAddress = …\n\n[Peer]\nPublicKey = …\nEndpoint = …\nAllowedIPs = 0.0.0.0/0"

/** r58 item 33: Settings → Network → Modern TLS (Conscrypt). Existing toggle row; applies from the next start. */
@Composable
fun ModernTlsCard() {
    val context = LocalContext.current
    var on by remember { mutableStateOf(ModernTls.installed) }
    var restart by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        on = withContext(Dispatchers.IO) { ModernTls.enabled(context) }
        restart = on != ModernTls.installed
    }
    SettingsCard {
        SettingsToggleRow(
            title = tr(R.string.modern_tls_engine, "Modern TLS engine"),
            subtitle = tr(R.string.modern_tls_engine_sub, "Uses Conscrypt, so sites that need TLS 1.3 open on older Android. On by default on Android 9 and older. Web pages are not affected"),
            checked = on,
            onCheckedChange = { v ->
                on = v
                restart = v != ModernTls.installed
                ModernTls.setEnabled(context, v)
            },
            testTag = "toggle_modern_tls",
        )
        Text(
            when {
                restart -> tr(R.string.applies_after_you_restart_yumeiro, "Applies after you restart YumePlus.")
                ModernTls.installed -> tr(R.string.in_use_conscrypt, "In use: Conscrypt.")
                else -> tr(R.string.in_use_androids_own_tls, "In use: Android's own TLS.")
            },
            color = TextTertiary, fontSize = 11.sp, modifier = Modifier.testTag("modern_tls_state"),
        )
    }
}

/** The card's screen state (one place, so the parts below stay small). */
private class WgUi {
    var loaded by mutableStateOf(false)
    var summary by mutableStateOf<YuWireGuard.Summary?>(null)
    var wantOn by mutableStateOf(false)
    var editing by mutableStateOf(false)
    var text by mutableStateOf("")
    var result by mutableStateOf<String?>(null)
    var resultIsError by mutableStateOf(false)
    var busy by mutableStateOf(false)
    var handshake by mutableStateOf<Long?>(null)

    fun say(msg: String?, error: Boolean = false) { result = msg; resultIsError = error && msg != null }
}

/**
 * r58 item 33: Settings → Network → WireGuard. The user's own WireGuard config, for Yumeiro's traffic only.
 * Existing settings styles (card, text field, toggle row, text buttons); Yumeiro ships no servers.
 */
@Composable
fun WireGuardSettingsCard() {
    val context = LocalContext.current
    val status by YuWireGuard.status.collectAsState()
    val scope = rememberCoroutineScope()
    val ui = remember { WgUi() }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { ui.summary = WgConfig.savedSummary(context); ui.wantOn = YuWireGuard.isOn(context) }
        ui.loaded = true
    }
    LaunchedEffect(status.phase) {
        while (status.phase == YuWireGuard.Phase.ON) { ui.handshake = YuWireGuard.lastHandshakeAgoMs(); delay(2_000) }
        ui.handshake = null
    }
    val connectNow: () -> Unit = {
        ui.busy = true; ui.say(null)
        scope.launch {
            val err = withContext(Dispatchers.IO) { YuWireGuard.connect(context) }
            if (err != null) { ui.wantOn = false; ui.say(tr(R.string.failed, "Failed · %1\$s", err), error = true) }
            ui.busy = false
        }
    }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            connectNow()
        } else {
            ui.wantOn = false
            ui.say(tr(R.string.android_didnt_allow_the_vpn, "Android didn't allow the VPN, so it stays off."), error = true)
        }
    }
    val turnOn: () -> Unit = {
        ui.wantOn = true
        val ask = YuWireGuard.consentIntent(context)
        if (ask == null) {
            connectNow()
        } else {
            runCatching { consent.launch(ask) }.onFailure {
                ui.wantOn = false
                ui.say(tr(R.string.this_device_cant_show_vpn_permission, "This device can't show Android's VPN permission screen, so WireGuard can't start here."), error = true)
            }
        }
    }

    SettingsCard {
        WgHeader()
        val s = ui.summary
        if (s == null || ui.editing) WgEditor(ui, hasSaved = s != null) else WgSaved(ui, s, status, turnOn)
        SettingsDivider()
        WgStatusLine(ui, status)
        Text(
            tr(R.string.wireguard_footnote, "Android allows one VPN at a time: this turns off another VPN app. Your WireGuard server sees which sites YumePlus opens."),
            color = TextTertiary, fontSize = 11.sp,
        )
    }
}

@Composable
private fun WgHeader() {
    Text(WIREGUARD, color = TextPrimary, style = MaterialTheme.typography.titleMedium)
    Text(
        tr(R.string.wireguard_card_sub, "Send only YumePlus's traffic through your own WireGuard server or a VPN you chose. Paste or import its .conf file. YumePlus ships no servers."),
        color = TextSecondary, style = MaterialTheme.typography.bodySmall,
    )
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun WgButton(label: String, tag: String, enabled: Boolean = true, onClick: () -> Unit) {
    TextButton(enabled = enabled, onClick = onClick, modifier = Modifier.testTag(tag)) {
        Text(label, color = SpotifyGreen, fontWeight = FontWeight.SemiBold)
    }
}

/** Paste or import a config, then save it (checked and sealed). */
@Composable
private fun WgEditor(ui: WgUi, hasSaved: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                ui.text = withContext(Dispatchers.IO) {
                    runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes().take(64 * 1024).toByteArray().decodeToString() } }.getOrNull().orEmpty()
                }
                ui.editing = true; ui.say(null)
            }
        }
    }
    OutlinedTextField(
        ui.text, { ui.text = it; ui.say(null) }, minLines = 4, maxLines = 8,
        label = { Text(tr(R.string.wireguard_config, "WireGuard config")) },
        placeholder = { Text(CONF_SAMPLE, color = TextTertiary, fontSize = 12.sp) },
        modifier = Modifier.fillMaxWidth().testTag("wg_config"),
    )
    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
        WgButton(tr(R.string.wg_import_file, "Import file"), "wg_import") { runCatching { picker.launch(arrayOf("*/*")) } }
        if (hasSaved) WgButton(tr(R.string.cancel, "Cancel"), "wg_cancel") { ui.editing = false; ui.text = ""; ui.say(null) }
        WgButton(tr(R.string.save, "Save"), "wg_save", enabled = ui.loaded && !ui.busy && ui.text.isNotBlank()) {
            val t = ui.text
            scope.launch {
                val err = withContext(Dispatchers.IO) { YuWireGuard.save(context, t) }
                if (err != null) {
                    ui.say(tr(R.string.failed, "Failed · %1\$s", err), error = true)
                } else {
                    ui.summary = withContext(Dispatchers.IO) { WgConfig.savedSummary(context) }
                    ui.editing = false; ui.text = ""; ui.say(tr(R.string.wg_config_saved, "Config saved."))
                }
            }
        }
    }
}

/** A saved config: what it points at (never a key), the switch, replace and remove. */
@Composable
private fun WgSaved(ui: WgUi, s: YuWireGuard.Summary, status: YuWireGuard.Status, turnOn: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Text(
        tr(R.string.wireguard_server_summary, "Server %1\$s · address %2\$s", s.endpoint, s.addresses),
        color = TextSecondary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("wg_summary"),
    )
    SettingsDivider()
    SettingsToggleRow(
        title = tr(R.string.use_wireguard, "Use WireGuard"),
        subtitle = if (s.fullRoute) {
            tr(R.string.wireguard_full_route_sub, "All of YumePlus's traffic uses the tunnel; home network devices (casting, servers) may be out of reach")
        } else {
            tr(R.string.wireguard_split_route_sub, "Only the config's AllowedIPs use the tunnel")
        },
        checked = ui.wantOn || status.phase == YuWireGuard.Phase.ON,
        enabled = !ui.busy,
        onCheckedChange = { v ->
            ui.say(null)
            if (v) {
                turnOn()
            } else {
                ui.wantOn = false
                scope.launch { withContext(Dispatchers.IO) { YuWireGuard.disconnect(context) } }
            }
        },
        testTag = "toggle_wireguard",
    )
    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
        WgButton(tr(R.string.wg_replace, "Replace"), "wg_replace", enabled = !ui.busy) { ui.editing = true; ui.say(null) }
        WgButton(tr(R.string.wg_remove, "Remove"), "wg_remove", enabled = !ui.busy) {
            scope.launch {
                withContext(Dispatchers.IO) { YuWireGuard.remove(context) }
                ui.summary = null; ui.wantOn = false; ui.say(tr(R.string.wg_config_removed, "Config removed."))
            }
        }
    }
}

@Composable
private fun wgPhaseText(status: YuWireGuard.Status, handshake: Long?): String = when (status.phase) {
    YuWireGuard.Phase.ON -> if (handshake != null) {
        tr(R.string.wireguard_on_handshake, "On · last handshake %1\$s s ago", (handshake / 1000).toString())
    } else {
        tr(R.string.wireguard_on_no_handshake, "On · no handshake yet. Check the server address and keys.")
    }
    YuWireGuard.Phase.CONNECTING -> tr(R.string.connecting, "Connecting…")
    YuWireGuard.Phase.FAILED -> tr(R.string.failed, "Failed · %1\$s", status.detail)
    YuWireGuard.Phase.OFF -> tr(R.string.not_in_use, "Not in use.")
}

/** One line: the last action's result, otherwise the live tunnel state. Errors use the theme's error colour. */
@Composable
private fun WgStatusLine(ui: WgUi, status: YuWireGuard.Status) {
    val isError = if (ui.result != null) ui.resultIsError else status.phase == YuWireGuard.Phase.FAILED
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        if (ui.busy || status.phase == YuWireGuard.Phase.CONNECTING) {
            CircularProgressIndicator(color = SpotifyGreen, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
            Spacer(Modifier.size(8.dp))
        }
        Text(
            ui.result ?: wgPhaseText(status, ui.handshake),
            color = if (isError) MaterialTheme.colorScheme.error else TextSecondary,
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f).testTag("wg_status"),
        )
    }
}
