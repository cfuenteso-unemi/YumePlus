/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.cloud

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.cloud.CloudEntry
import dev.asfakul.yumeiro.cloud.CloudIndex
import dev.asfakul.yumeiro.cloud.CloudPlay
import dev.asfakul.yumeiro.cloud.CloudSettings
import dev.asfakul.yumeiro.cloud.CloudThumbs
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.l10n.trPlural
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.components.Icon
import dev.asfakul.yumeiro.ui.components.YuMenu
import dev.asfakul.yumeiro.ui.components.YuMenuItem
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.yuRound
import kotlinx.coroutines.launch

@Composable
internal fun CloudFilesTab() {
    val context = LocalContext.current
    val p = LocalMtPalette.current
    val scope = rememberCoroutineScope()
    val data by CloudIndex.data.collectAsState()
    var folder by rememberSaveable { mutableStateOf("") }
    var dialog by remember { mutableStateOf<CloudDialog?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var picked by remember { mutableStateOf<List<dev.asfakul.yumeiro.cloud.CloudDeviceFile.Info>?>(null) }
    var only by remember { mutableStateOf(dev.asfakul.yumeiro.cloud.CloudNav.titleFilter.also { dev.asfakul.yumeiro.cloud.CloudNav.titleFilter = null }) }
    val (folders, files) = remember(data, folder, only) { listingFor(data, folder, only?.first) }

    fun use(e: CloudEntry, how: CloudUse, pass: CharArray? = null) {
        if (e.encrypted && pass == null && CloudSettings.savedPassphrase() == null) { dialog = CloudDialog.Passphrase(e, how); return }
        busy = e.id
        scope.launch {
            runCatching { CloudPlay.streamUrl(context, e, pass, window = if (how == CloudUse.PLAY) dev.asfakul.yumeiro.online.telegram.td.TdFileSource.PLAY_WINDOW else 0L) }
                .onSuccess { url -> if (how == CloudUse.PLAY) CloudActions.play(context, e, url) else CloudActions.download(context, e, url) }
                .onFailure { t ->
                    if (t is CloudPlay.WrongPassphrase) dialog = CloudDialog.Passphrase(e, how, wrong = true)
                    else AppMessages.error(context, CloudActions.failText(t))
                }
            busy = null
        }
    }

    Column(Modifier.fillMaxSize()) {
        FilesHeader(only?.second, folder, onShowAll = { only = null }, onOpen = { folder = it }, tools = { CloudFolderTools(onNewFolder = { dialog = CloudDialog.NewFolder(folder) }, onPicked = { picked = it }) })
        CloudUploadsStrip()
        if (folders.isEmpty() && files.isEmpty()) {
            FilesEmpty(none = data.entries.isEmpty())
        } else LazyColumn(Modifier.fillMaxSize().testTag("cloud_files"), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 96.dp)) {
            items(folders, key = { "d:$it" }) { f ->
                FolderRow(f, count = data.entries.count { it.folder == f || it.folder.startsWith("$f/") }, onOpen = { folder = f }, onDialog = { dialog = it })
            }
            items(files, key = { "f:" + it.id }) { e -> FileRow(e, loading = busy == e.id, use = { how -> use(e, how) }, onDialog = { dialog = it }) }
        }
    }
    dialog?.let { d -> CloudDialogs(d, folders = data.folders, onDismiss = { dialog = null }, onPassphrase = { e, how, pass -> dialog = null; use(e, how, pass) }) }
    picked?.let { f -> CloudUploadDialog(f, folder, onDismiss = { picked = null }) }
}

/** Empty folder, or an empty YTG Cloud with "Find my files in Telegram" when signed in. */
@Composable
private fun FilesEmpty(none: Boolean) {
    val context = LocalContext.current
    // r56 GAP-A: after a reinstall or on another device the list starts empty; the files are still in Telegram.
    CloudEmpty(if (none) tr(R.string.cloud_empty, "Nothing in YTG Cloud yet. Pick YTG Cloud in any download popup.") else tr(R.string.cloud_folder_empty, "This folder is empty")) {
        if (none && dev.asfakul.yumeiro.online.telegram.td.TgAccounts.signedInHint(context)) CloudRestoreButton()
    }
}

/** The title filter chip (opened from a title's cloud badge), or the folder path with New folder. */
@Composable
private fun FilesHeader(onlyName: String?, folder: String, onShowAll: () -> Unit, onOpen: (String) -> Unit, tools: @Composable () -> Unit) {
    val context = LocalContext.current
    val p = LocalMtPalette.current
    if (onlyName != null) {
        androidx.compose.material3.InputChip(
            selected = true, onClick = onShowAll, label = { Text(onlyName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            trailingIcon = { Icon(Icons.Default.Close, tr(R.string.cloud_show_all, "Show all files"), modifier = Modifier.size(16.dp)) },
            modifier = Modifier.padding(horizontal = 16.dp).testTag("cloud_title_filter"),
        )
    } else CloudCrumbs(folder, onOpen = onOpen, tools = tools)
    if (!dev.asfakul.yumeiro.network.Connectivity.isOnline(context)) Text(
        tr(R.string.cloud_needs_internet, "Needs internet"), color = p.danger, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 18.dp).testTag("cloud_offline"),
    )
}

@Composable
private fun FolderRow(f: String, count: Int, onOpen: () -> Unit, onDialog: (CloudDialog) -> Unit) {
    val p = LocalMtPalette.current
    val name = f.substringAfterLast('/')
    CloudRow(
        lead = { Icon(Icons.Default.Folder, null, tint = p.accent, modifier = Modifier.size(30.dp)) },
        info = RowInfo(name, trPlural(R.plurals.cloud_items, count, "%1\$d item", "%1\$d items", count)), tag = "cloud_folder_$name", onClick = onOpen,
        menu = listOf(
            tr(R.string.rename, "Rename") to { onDialog(CloudDialog.RenameFolder(f)) },
            tr(R.string.delete, "Delete") to { onDialog(CloudDialog.DeleteFolder(f)) },
        ),
    )
}

@Composable
private fun FileRow(e: CloudEntry, loading: Boolean, use: (CloudUse) -> Unit, onDialog: (CloudDialog) -> Unit) {
    val playable = e.isVideo || e.mime.startsWith("audio/")
    CloudRow(
        lead = { CloudThumb(e) }, info = RowInfo(e.name, detailOf(e), locked = e.encrypted, loading = loading),
        tag = "cloud_file_" + e.id, onClick = { use(if (playable) CloudUse.PLAY else CloudUse.SAVE) },
        menu = listOfNotNull(
            (tr(R.string.play, "Play") to { use(CloudUse.PLAY) }).takeIf { playable },
            tr(R.string.cloud_save_to_phone, "Save to this phone") to { use(CloudUse.SAVE) },
            tr(R.string.rename, "Rename") to { onDialog(CloudDialog.Rename(e)) },
            tr(R.string.cloud_move, "Move") to { onDialog(CloudDialog.Move(e, copy = false)) },
            tr(R.string.cloud_copy, "Copy") to { onDialog(CloudDialog.Move(e, copy = true)) },
            tr(R.string.delete, "Delete") to { onDialog(CloudDialog.Delete(e)) },
        ),
    )
}

@Composable
private fun CloudCrumbs(folder: String, onOpen: (String) -> Unit, tools: @Composable () -> Unit) {
    val p = LocalMtPalette.current
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { onOpen("") }, modifier = Modifier.testTag("cloud_crumb_root")) { Text(tr(R.string.cloud_root, "Main"), color = if (folder.isEmpty()) p.textPrimary else p.textSecondary) }
            val segs = if (folder.isEmpty()) emptyList() else folder.split('/')
            segs.forEachIndexed { i, s ->
                Icon(Icons.Default.ChevronRight, null, tint = p.textTertiary, modifier = Modifier.size(16.dp))
                val path = segs.take(i + 1).joinToString("/")
                TextButton(onClick = { onOpen(path) }) { Text(s, color = if (i == segs.lastIndex) p.textPrimary else p.textSecondary, maxLines = 1) }
            }
        }
        tools()
    }
}

/** r62 new 11: Upload (files from the device go up into this folder) next to New folder. */
@Composable
private fun CloudFolderTools(onNewFolder: () -> Unit, onPicked: (List<dev.asfakul.yumeiro.cloud.CloudDeviceFile.Info>) -> Unit) {
    val p = LocalMtPalette.current
    CloudUploadButton(onPicked)
    IconButton(onClick = onNewFolder, modifier = Modifier.testTag("cloud_new_folder")) { Icon(Icons.Default.CreateNewFolder, tr(R.string.cloud_new_folder, "New folder"), tint = p.textSecondary) }
}

@Composable
private fun CloudThumb(e: CloudEntry) {
    val context = LocalContext.current
    val p = LocalMtPalette.current
    val file = remember(e.id) { CloudThumbs.file(context, e.id).takeIf { it.isFile } }
    Box(Modifier.size(width = 72.dp, height = 44.dp).clip(yuRound(10)).background(p.surfaceContainerHigh), contentAlignment = Alignment.Center) {
        if (file != null) AsyncImage(model = file, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else Icon(if (e.isVideo) Icons.Default.PlayArrow else Icons.AutoMirrored.Filled.InsertDriveFile, null, tint = p.textTertiary)
    }
}

/** What a row says: [title], [detail] (or "Opening…" while [loading]), a lock when [locked]. */
private data class RowInfo(val title: String, val detail: String, val locked: Boolean = false, val loading: Boolean = false)

@Composable
private fun CloudRow(lead: @Composable () -> Unit, info: RowInfo, tag: String, onClick: () -> Unit, menu: List<Pair<String, () -> Unit>>) {
    val p = LocalMtPalette.current
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clip(yuRound(14)).clickable(enabled = !info.loading, onClick = onClick).padding(horizontal = 6.dp, vertical = 8.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        lead()
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(info.title, color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (info.locked) Icon(Icons.Default.Lock, tr(R.string.cloud_encrypted, "Encrypted"), tint = p.textTertiary, modifier = Modifier.size(12.dp))
                Text(if (info.loading) tr(R.string.cloud_opening, "Opening…") else info.detail, color = p.textTertiary, fontSize = 12.sp, maxLines = 1)
            }
        }
        Box {
            IconButton(onClick = { open = true }, modifier = Modifier.testTag(tag + "_menu")) { Icon(Icons.Default.MoreVert, tr(R.string.more, "More"), tint = p.textSecondary) }
            YuMenu(expanded = open, onDismissRequest = { open = false }, title = info.title) {
                menu.forEach { (label, act) -> YuMenuItem(text = { Text(label) }, onClick = { open = false; act() }) }
            }
        }
    }
}

@Composable
internal fun CloudEmpty(text: String, action: @Composable () -> Unit = {}) {
    val p = LocalMtPalette.current
    Column(Modifier.fillMaxSize().padding(32.dp).testTag("cloud_empty"), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(Icons.Default.CloudQueue, null, tint = p.textTertiary, modifier = Modifier.size(56.dp))
        Spacer(Modifier.size(12.dp))
        Text(text, color = p.textSecondary, fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        action()
    }
}
