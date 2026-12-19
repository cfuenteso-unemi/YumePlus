/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.downloads

import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.cloud.XChaCha
import dev.asfakul.yumeiro.cloud.CloudIndex
import dev.asfakul.yumeiro.cloud.CloudSettings
import dev.asfakul.yumeiro.cloud.CloudTarget
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.telegram.td.TgAccounts
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * r53 item 27 (1, 4, 5, 7, 9): the third target in the download popup, YTG Cloud, and its choices for this download:
 * folder, file name and encryption. Held here (not in the popup's parameters) so every popup variant shares it.
 */
object CloudPick {
    data class State(
        val on: Boolean = false,
        val folder: String = "",
        val name: String = "",
        val encrypt: Boolean = false,
        val passphrase: String = "",
        /** r55: CloudTarget.DEFAULT_DEST or CloudTarget.SAVED_DEST (this download only). */
        val dest: String = CloudTarget.DEFAULT_DEST,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /** A new popup starts on the phone targets, with the default encryption. */
    fun reset(context: Context) {
        CloudSettings.init(context); CloudIndex.init(context)
        val s = CloudSettings.state.value
        // r55: the default folder from YTG Cloud settings (Main when it was deleted since).
        val folder = s.folder.takeIf { it in CloudIndex.data.value.folders }.orEmpty()
        _state.value = State(folder = folder, encrypt = s.encrypt != CloudSettings.Encrypt.OFF && XChaCha.available())
    }

    fun update(change: State.() -> State) { _state.value = _state.value.change() }

    /** Why YTG Cloud can't take this download yet; null when it can. */
    fun problem(context: Context, s: State = _state.value): String? = when {
        !s.on -> null
        !TgAccounts.signedInHint(context) -> tr(R.string.cloud_connect_first, "Connect your Telegram account in Settings → YTG Cloud first.")
        asks(s) && s.passphrase.length < MIN_PASS ->
            tr(R.string.cloud_passphrase_short, "The passphrase needs at least 8 characters.")
        else -> null
    }

    /** The target the queued downloads carry (and, for ASK, its passphrase kept sealed until each upload is done). */
    fun target(): CloudTarget? = _state.value.takeIf { it.on }?.let { CloudTarget(it.folder, it.name.trim(), it.encrypt, it.dest) }

    fun passphraseFor(): String? = _state.value.takeIf { it.on && asks(it) }?.passphrase

    /** Encrypted without a passphrase kept on the phone (Standard): asked for this download. */
    fun asks(s: State): Boolean = s.encrypt && !(CloudSettings.state.value.encrypt == CloudSettings.Encrypt.STANDARD && CloudSettings.state.value.hasPassphrase)

    const val MIN_PASS = 8
}

/** r53 item 27: the YTG Cloud choices under the Offline / Permanent / YTG Cloud switch. */
@Composable
internal fun CloudTargetFields() {
    val context = LocalContext.current
    val p = LocalMtPalette.current
    val s by CloudPick.state.collectAsState()
    val settings by CloudSettings.state.collectAsState()
    val index by remember { CloudIndex.init(context); CloudIndex.data }.collectAsState()
    Column(Modifier.fillMaxWidth().padding(top = 6.dp).testTag("download_cloud_fields")) {
        val active = dev.asfakul.yumeiro.online.telegram.td.TgAccountSlots.active(context)
        val toChannel = CloudSettings.destinationFor(settings, active) != CloudSettings.SAVED
        // r55: the note named a channel of another account (uploads go to Saved Messages then) or the overridden one.
        val where = if (toChannel && s.dest != CloudTarget.SAVED_DEST) settings.destinationName else tr(R.string.saved_messages, "Saved Messages")
        Text(tr(R.string.cloud_note, "Uploaded to your Telegram (%1\$s), then removed from this phone.", where),
            color = p.textSecondary, fontSize = 12.sp, lineHeight = 16.sp)
        if (!TgAccounts.signedInHint(context)) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr(R.string.cloud_connect_first, "Connect your Telegram account in Settings → YTG Cloud first."), color = p.danger, fontSize = 12.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = { DownloadPrompt.dismiss(); dev.asfakul.yumeiro.cloud.CloudNav.openSettings() }, modifier = Modifier.testTag("download_cloud_connect")) { Text(tr(R.string.connect, "Connect")) }
        }
        Text(tr(R.string.cloud_folder, "Folder"), color = p.textPrimary, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (listOf("") + index.folders).forEach { f ->
                FilterChip(selected = s.folder == f, onClick = { CloudPick.update { copy(folder = f) } },
                    label = { Text(if (f.isEmpty()) tr(R.string.cloud_root, "Main") else f, fontSize = 12.sp) },
                    modifier = Modifier.testTag("download_cloud_folder_${f.ifEmpty { "root" }}"))
            }
        }
        // r55: a channel is the default: this download can still go to Saved Messages.
        if (toChannel) {
            Text(tr(R.string.cloud_save_in, "Save in"), color = p.textPrimary, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = s.dest != CloudTarget.SAVED_DEST, onClick = { CloudPick.update { copy(dest = CloudTarget.DEFAULT_DEST) } },
                    label = { Text(settings.destinationName, fontSize = 12.sp) }, modifier = Modifier.testTag("download_cloud_dest_default"))
                FilterChip(selected = s.dest == CloudTarget.SAVED_DEST, onClick = { CloudPick.update { copy(dest = CloudTarget.SAVED_DEST) } },
                    label = { Text(tr(R.string.saved_messages, "Saved Messages"), fontSize = 12.sp) }, modifier = Modifier.testTag("download_cloud_dest_saved"))
            }
        }
        OutlinedTextField(
            s.name, { v -> CloudPick.update { copy(name = v) } }, singleLine = true,
            label = { Text(tr(R.string.cloud_file_name, "File name (empty = your template)")) },
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp).testTag("download_cloud_name"),
        )
        if (XChaCha.available()) {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(tr(R.string.cloud_encrypt, "Encrypt (TDENC2)"), color = p.textSecondary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Switch(s.encrypt, { v -> CloudPick.update { copy(encrypt = v) } }, modifier = Modifier.testTag("download_cloud_encrypt"))
            }
            if (CloudPick.asks(s)) OutlinedTextField(
                s.passphrase, { v -> CloudPick.update { copy(passphrase = v) } }, singleLine = true,
                label = { Text(tr(R.string.cloud_passphrase, "Passphrase")) },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth().testTag("download_cloud_passphrase"),
            )
        }
    }
}
