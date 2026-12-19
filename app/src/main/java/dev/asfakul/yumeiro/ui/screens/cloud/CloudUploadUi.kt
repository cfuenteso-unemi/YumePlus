/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.cloud

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.cloud.CloudDeviceFile
import dev.asfakul.yumeiro.cloud.CloudJobs
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.download.OnlineDownloads
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.components.Icon
import dev.asfakul.yumeiro.ui.components.TsukiDialog
import dev.asfakul.yumeiro.ui.screens.downloads.CloudPick
import dev.asfakul.yumeiro.ui.screens.downloads.CloudTargetFields
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * r62 new 11 (owner): YTG Cloud's own Upload. The person picks any files on the device (system picker, several at
 * once); the same YTG Cloud choices as the download popup (folder, Saved Messages or the channel, name for one file,
 * encryption) are asked once; each file then goes through the download queue like a cloud download (progress,
 * pause, retry, resume part by part after a restart, Telegram's wait times), read part by part from the device.
 */
@Composable
internal fun CloudUploadButton(onPicked: (List<CloudDeviceFile.Info>) -> Unit) {
    val context = LocalContext.current
    val p = LocalMtPalette.current
    val scope = rememberCoroutineScope()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        // The provider is asked on a worker thread (each answer is a binder call, slow for cloud providers).
        scope.launch {
            val infos = withContext(Dispatchers.IO) { uris.map { CloudDeviceFile.info(context.applicationContext, it) } }
            onPicked(infos)
        }
    }
    TextButton(
        onClick = { if (runCatching { pick.launch(arrayOf("*/*")) }.isFailure) AppMessages.error(context, tr(R.string.cloud_upload_no_picker, "This device has no file picker.")) },
        modifier = Modifier.testTag("cloud_upload"),
    ) {
        Icon(Icons.Default.CloudUpload, null, tint = p.accentBright, modifier = Modifier.size(18.dp))
        Text(tr(R.string.cloud_upload, "Upload"), color = p.textPrimary, modifier = Modifier.padding(start = 6.dp))
    }
}

/** The choices for the picked [files], then the queue. */
@Composable
internal fun CloudUploadDialog(files: List<CloudDeviceFile.Info>, folder: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val p = LocalMtPalette.current
    remember(files) { CloudPick.reset(context); CloudPick.update { copy(on = true, folder = folder.ifEmpty { this.folder }, name = if (files.size == 1) files[0].name else "") }; 0 }
    TsukiDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.cloud_upload_title, "Upload to YTG Cloud")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).testTag("cloud_upload_dialog")) {
                Text(
                    if (files.size == 1) files[0].name else tr(R.string.cloud_upload_files, "%1\$s files from this device", files.size),
                    color = p.textPrimary, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                Text(CloudUploads.sizeLabel(files.sumOf { it.size.coerceAtLeast(0) }), color = p.textSecondary, fontSize = 12.sp)
                if (files.size > 1) Text(tr(R.string.cloud_upload_many_names, "Each file keeps its own name."), color = p.textSecondary, fontSize = 12.sp)
                if (files.any { it.size > dev.asfakul.yumeiro.cloud.CloudSplit.MAX_OBJECT }) {
                    Text(tr(R.string.cloud_upload_parts, "Files over 2 GB (4 GB with Telegram Premium) are sent in parts and joined again when played."), color = p.textSecondary, fontSize = 12.sp)
                }
                CloudTargetFields()
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val why = CloudPick.problem(context)
                if (why != null) { AppMessages.error(context, why); return@TextButton }
                CloudUploads.queue(context, files)
                onDismiss()
            }, modifier = Modifier.testTag("cloud_upload_confirm")) { Text(tr(R.string.cloud_upload, "Upload")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.cancel, "Cancel")) } },
    )
}

/** Uploads in the queue (and the ones that stopped), with progress, Retry and Cancel. */
@Composable
internal fun CloudUploadsStrip() {
    val context = LocalContext.current
    val p = LocalMtPalette.current
    val all by OnlineDownloads.items.collectAsState()
    val going = remember(all) { CloudUploads.shown(all) }
    if (going.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).testTag("cloud_uploads")) {
        Text(tr(R.string.cloud_uploading, "Uploading"), color = p.textPrimary, fontSize = 13.sp)
        going.forEach { d ->
            Row(Modifier.fillMaxWidth().testTag("cloud_upload_${d.id}"), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(d.title, color = p.textPrimary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (d.status == OnlineDownloads.Status.FAILED) {
                        Text(tr(R.string.cloud_upload_failed, "Failed: %1\$s", d.error.orEmpty()), color = p.danger, fontSize = 11.sp, maxLines = 2)
                    } else if (d.bytes > 0 && d.total > 0) {
                        LinearProgressIndicator(progress = { d.fraction }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
                    } else Text(tr(R.string.cloud_upload_waiting, "Waiting"), color = p.textSecondary, fontSize = 11.sp)
                }
                if (d.status == OnlineDownloads.Status.FAILED || d.status == OnlineDownloads.Status.PAUSED) {
                    TextButton(onClick = { OnlineDownloads.start(context, d.id) }, modifier = Modifier.testTag("cloud_upload_retry_${d.id}")) { Text(tr(R.string.retry, "Retry")) }
                }
                IconButton(onClick = { OnlineDownloads.delete(context, d.id) }, modifier = Modifier.testTag("cloud_upload_cancel_${d.id}")) {
                    Icon(Icons.Default.Close, tr(R.string.cancel, "Cancel"), tint = p.textSecondary, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

/** What the upload UI does (kept out of the composables; the pure parts are unit-tested). */
internal object CloudUploads {
    /** Cloud saves still in the queue or stopped (downloads to YTG Cloud and device uploads alike). Pure. */
    fun shown(items: List<OnlineDownloads.Item>): List<OnlineDownloads.Item> =
        items.filter { it.cloud != null && it.status != OnlineDownloads.Status.DONE && !it.hidden }

    fun sizeLabel(bytes: Long): String = dev.asfakul.yumeiro.online.telegram.td.TgCache.Rules.label(bytes)

    /** Queues [files] with the dialog's choices; a passphrase asked for them is sealed before they start. */
    fun queue(context: Context, files: List<CloudDeviceFile.Info>) {
        val target = CloudPick.target() ?: return
        val pass = CloudPick.passphraseFor()
        val ids = OnlineDownloads.enqueueDeviceFiles(context, files, target) { ids -> if (pass != null) ids.forEach { CloudJobs.putPassphrase(it, pass) } }
        if (ids.isEmpty()) AppMessages.info(context, tr(R.string.cloud_upload_none, "Nothing to upload: the files are empty or already uploading."))
        else AppMessages.success(context, tr(R.string.cloud_upload_queued, "Uploading %1\$s to YTG Cloud", if (files.size == 1) files[0].name else files.size.toString()))
    }
}
