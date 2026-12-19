/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.cloud

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.cloud.CloudEntry
import dev.asfakul.yumeiro.cloud.CloudIndex
import dev.asfakul.yumeiro.cloud.CloudPlay
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.components.DialogConfirmButton
import dev.asfakul.yumeiro.ui.components.DialogTone
import dev.asfakul.yumeiro.ui.components.TsukiDialog
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.yuRound
import kotlinx.coroutines.launch

/** What a file row's action needs: the link to play or save, after a passphrase when the file is sealed. */
internal enum class CloudUse { PLAY, SAVE }

internal sealed interface CloudDialog {
    data class Passphrase(val e: CloudEntry, val how: CloudUse, val wrong: Boolean = false) : CloudDialog
    data class Rename(val e: CloudEntry) : CloudDialog
    data class Move(val e: CloudEntry, val copy: Boolean) : CloudDialog
    data class Delete(val e: CloudEntry) : CloudDialog
    data class NewFolder(val parent: String) : CloudDialog
    data class RenameFolder(val path: String) : CloudDialog
    data class DeleteFolder(val path: String) : CloudDialog
}

@Composable
internal fun CloudDialogs(d: CloudDialog, folders: List<String>, onDismiss: () -> Unit, onPassphrase: (CloudEntry, CloudUse, CharArray) -> Unit) {
    when (d) {
        is CloudDialog.Passphrase -> TextAsk(
            title = tr(R.string.cloud_enter_passphrase, "Passphrase for this file"), initial = "",
            secret = Secret(if (d.wrong) tr(R.string.cloud_wrong_passphrase, "Wrong passphrase") else null), onDismiss = onDismiss,
        ) { onPassphrase(d.e, d.how, it.toCharArray()) }
        is CloudDialog.Rename -> RenameAsk(d.e, onDismiss)
        is CloudDialog.Move -> MoveAsk(d, folders, onDismiss)
        is CloudDialog.Delete -> DeleteAsk(d.e, onDismiss)
        is CloudDialog.NewFolder -> TextAsk(tr(R.string.cloud_new_folder, "New folder"), "", onDismiss = onDismiss) { name ->
            CloudIndex.createFolder(if (d.parent.isEmpty()) name else d.parent + "/" + name); onDismiss()
        }
        is CloudDialog.RenameFolder -> TextAsk(tr(R.string.rename, "Rename"), d.path.substringAfterLast('/'), onDismiss = onDismiss) { name ->
            CloudIndex.renameFolder(d.path, d.path.substringBeforeLast('/', "").let { if (it.isEmpty()) name else "$it/$name" }); onDismiss()
        }
        is CloudDialog.DeleteFolder -> TsukiDialog(
            tone = DialogTone.DANGER, onDismissRequest = onDismiss,
            title = { Text(tr(R.string.cloud_delete_folder, "Delete this folder?")) },
            text = { Text(tr(R.string.cloud_delete_folder_note, "Its files move up one level; nothing is deleted from Telegram.")) },
            confirmButton = { DialogConfirmButton(tr(R.string.delete, "Delete"), { CloudIndex.deleteFolder(d.path); onDismiss() }, Modifier.testTag("cloud_confirm")) },
            dismissButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.cancel, "Cancel")) } },
        )
    }
}

/** r55 item 27: the passphrase for one "ask every time" upload (saved manga / novel archives). */
@Composable
internal fun CloudPassphraseAsk(onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var short by remember { mutableStateOf(false) }
    TextAsk(
        title = tr(R.string.cloud_passphrase, "Passphrase"), initial = "",
        secret = Secret(if (short) tr(R.string.cloud_passphrase_short, "The passphrase needs at least 8 characters.") else null), onDismiss = onDismiss,
    ) { if (it.length < dev.asfakul.yumeiro.ui.screens.downloads.CloudPick.MIN_PASS) short = true else onOk(it) }
}

/** A hidden-text field (a passphrase), with the [error] shown under it. */
private class Secret(val error: String?)

@Composable
private fun TextAsk(title: String, initial: String, secret: Secret? = null, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var v by remember { mutableStateOf(initial) }
    val error = secret?.error
    TsukiDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                v, { v = it }, singleLine = true, isError = error != null,
                supportingText = error?.let { e -> { Text(e) } },
                visualTransformation = if (secret != null) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                keyboardOptions = if (secret != null) KeyboardOptions(keyboardType = KeyboardType.Password) else KeyboardOptions.Default,
                modifier = Modifier.fillMaxWidth().testTag("cloud_text"),
            )
        },
        confirmButton = { DialogConfirmButton(tr(R.string.ok, "OK"), { onOk(v.trim()) }, Modifier.testTag("cloud_confirm"), enabled = v.isNotBlank()) },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.cancel, "Cancel")) } },
    )
}

@Composable
private fun RenameAsk(e: CloudEntry, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = CloudActions.scope
    TextAsk(tr(R.string.rename, "Rename"), e.name, onDismiss = onDismiss) { name ->
        onDismiss()
        scope.launch { runCatching { CloudPlay.rename(context, e, name) }.onFailure { AppMessages.error(context, CloudActions.failText(it)) } }
    }
}

@Composable
private fun DeleteAsk(e: CloudEntry, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = CloudActions.scope
    TsukiDialog(
        tone = DialogTone.DANGER, onDismissRequest = onDismiss,
        title = { Text(tr(R.string.cloud_delete_file, "Delete from YTG Cloud?")) },
        text = { Text(tr(R.string.cloud_delete_file_note, "%1\$s is deleted from your Telegram too.", e.name)) },
        confirmButton = {
            DialogConfirmButton(tr(R.string.delete, "Delete"), {
                onDismiss()
                scope.launch {
                    runCatching { CloudPlay.delete(context, e) }
                        .onSuccess { AppMessages.success(context, tr(R.string.cloud_deleted, "Deleted from YTG Cloud")) }
                        .onFailure { AppMessages.error(context, CloudActions.failText(it)) }
                }
            }, Modifier.testTag("cloud_confirm"))
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.cancel, "Cancel")) } },
    )
}

@Composable
private fun MoveAsk(d: CloudDialog.Move, folders: List<String>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val p = LocalMtPalette.current
    val scope = CloudActions.scope
    fun pick(f: String) {
        onDismiss()
        if (!d.copy) { CloudIndex.move(d.e.id, f); return }
        scope.launch {
            runCatching { CloudPlay.copy(context, d.e, f) }
                .onSuccess { AppMessages.success(context, tr(R.string.cloud_copied, "Copied")) }
                .onFailure { AppMessages.error(context, CloudActions.failText(it)) }
        }
    }
    TsukiDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (d.copy) tr(R.string.cloud_copy_to, "Copy to") else tr(R.string.cloud_move_to, "Move to")) },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                (listOf("") + folders).filter { d.copy || it != d.e.folder }.forEach { f ->
                    Text(
                        if (f.isEmpty()) tr(R.string.cloud_root, "Main") else f, color = p.textPrimary,
                        modifier = Modifier.fillMaxWidth().clip(yuRound(10)).clickable { pick(f) }.padding(horizontal = 8.dp, vertical = 12.dp)
                            .testTag("cloud_to_" + f.ifEmpty { "root" }),
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.cancel, "Cancel")) } },
    )
}
