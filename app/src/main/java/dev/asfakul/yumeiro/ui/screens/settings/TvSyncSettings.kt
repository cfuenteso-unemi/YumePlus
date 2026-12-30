/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.settings

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import dev.asfakul.yumeiro.Edition
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.telegram.td.TgQr
import dev.asfakul.yumeiro.sync.TvSyncLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/** r73 item 57: Settings › Sync — the TV shows a code; the phone reads it and keeps the TV's extensions like its own. */
@Composable
internal fun TvSyncSettings() {
    if (Edition.isTv) TvSide() else PhoneSide()
}

/** Reads a Yumeiro code from a picture (a photo of the TV screen or a saved screenshot). */
internal fun readQr(bmp: Bitmap): String? {
    fun once(b: Bitmap): String? = runCatching {
        val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        QRCodeReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(b.width, b.height, px))), mapOf(DecodeHintType.TRY_HARDER to true)).text
    }.getOrNull()
    once(bmp)?.let { return it }
    // Big photos: try a smaller copy as well (faster, and steadier on moiré from a TV screen).
    val m = maxOf(bmp.width, bmp.height)
    if (m > 1200) { val f = 1200f / m; return once(Bitmap.createScaledBitmap(bmp, (bmp.width * f).toInt(), (bmp.height * f).toInt(), true)) }
    return null
}

@Composable
private fun TvSide() {
    val context = LocalContext.current
    var code by remember { mutableStateOf<String?>(null) }
    var looked by remember { mutableStateOf(false) }
    var round by remember { mutableStateOf(0) }
    LaunchedEffect(round) { code = withContext(Dispatchers.IO) { TvSyncLink.Tv.code(context) }; looked = true }
    val status by TvSyncLink.Tv.status.collectAsState()
    val qr = remember(code) { code?.let { TgQr.syncBitmap(it, 600) } }
    SettingsCard {
        Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(tr(R.string.sync_tv_help, "On your phone open YumePlus › Settings › Sync and take a photo of this code. The phone's extensions and their settings then come to this TV, and stay the same when you add or remove them on the phone. Both need the same Wi-Fi."),
                style = MaterialTheme.typography.bodyMedium)
            if (qr != null) {
                Image(qr.asImageBitmap(), contentDescription = tr(R.string.sync_tv_qr, "Pairing code"),
                    modifier = Modifier.size(260.dp).background(Color.White).padding(8.dp).testTag("sync_tv_qr"))
                Text(code.orEmpty(), style = MaterialTheme.typography.labelSmall, modifier = Modifier.testTag("sync_tv_code"))
            } else if (looked) {
                Text(tr(R.string.sync_tv_no_network, "Connect this TV to Wi-Fi or Ethernet to show the code"), modifier = Modifier.testTag("sync_tv_code_missing"))
            }
            val last = status.lastFrom
            val line = when {
                status.working -> tr(R.string.sync_tv_working, "Getting the phone's extensions…")
                last != null -> tr(R.string.sync_tv_last, "Last from %1\$s, %2\$s: %3\$d added, %4\$d removed", last,
                    DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(status.lastAt)), status.lastInstalled, status.lastRemoved) +
                    (if (status.lastFailed.isNotEmpty()) " · " + tr(R.string.sync_tv_failed, "could not add: %1\$s", status.lastFailed.joinToString()) else "")
                else -> tr(R.string.sync_tv_waiting, "Waiting for a phone")
            }
            Text(line, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("sync_tv_status"))
        }
    }
    SettingsCard {
        SettingsActionRow(tr(R.string.sync_tv_reset, "New pairing code"), tr(R.string.sync_tv_reset_sub, "Paired phones stop sending until they read the new code"), "sync_tv_reset") {
            TvSyncLink.Tv.newKey(context); round++
        }
    }
}

@Composable
private fun PhoneSide() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { TvSyncLink.Phone.load(context) }
    val tvs by TvSyncLink.Phone.tvs.collectAsState()
    var message by remember { mutableStateOf<String?>(null) }
    var typed by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    fun pair(text: String?) {
        if (text.isNullOrBlank()) { message = tr(R.string.sync_no_code_found, "No YumePlus code found in that picture. Try again closer, or paste the code"); return }
        busy = true
        scope.launch {
            val err = TvSyncLink.Phone.pair(context, text.trim())
            busy = false
            message = err ?: tr(R.string.sync_paired, "Paired. The TV is getting your extensions")
            if (err == null) typed = ""
        }
    }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        if (bmp != null) scope.launch { pair(withContext(Dispatchers.Default) { readQr(bmp) }) }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            pair(withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } }.getOrNull()?.let { readQr(it) }
            })
        }
    }
    SettingsCard {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(tr(R.string.sync_phone_help, "Keep a TV's extensions the same as this phone's. On the TV open YumePlus › Settings › Sync, then read the code it shows. Both need the same Wi-Fi; nothing goes through the internet."),
                style = MaterialTheme.typography.bodyMedium)
            message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.testTag("sync_message")) }
        }
    }
    SettingsCard {
        SettingsActionRow(tr(R.string.sync_scan_photo, "Take a photo of the TV's code"), tr(R.string.sync_scan_photo_sub, "Point the camera at the code on the TV"), "sync_scan_photo") {
            runCatching { photo.launch(null) }.onFailure { message = tr(R.string.sync_no_camera, "No camera app found. Choose a picture or paste the code") }
        }
        SettingsActionRow(tr(R.string.sync_scan_pick, "Choose a picture of the code"), tr(R.string.sync_scan_pick_sub, "A photo or screenshot you already have"), "sync_scan_pick") {
            runCatching { pick.launch("image/*") }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            OutlinedTextField(typed, { typed = it }, label = { Text(tr(R.string.sync_paste_code, "Or paste the code")) }, singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("sync_code_field"))
            TextButton(onClick = { pair(typed) }, enabled = typed.isNotBlank() && !busy, modifier = Modifier.testTag("sync_pair_go")) {
                Text(tr(R.string.sync_pair, "Pair"))
            }
        }
    }
    if (tvs.isNotEmpty()) {
        GroupLabel(tr(R.string.sync_paired_tvs, "Paired TVs"))
        SettingsCard {
            tvs.forEachIndexed { i, tv ->
                val state = tv.lastError ?: if (tv.lastOk > 0) tr(R.string.sync_sent_at, "Up to date · %1\$s", DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(tv.lastOk)))
                    else tr(R.string.sync_not_sent, "Not sent yet")
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).testTag("sync_tv_row_$i")) {
                    Text(tv.name, style = MaterialTheme.typography.titleSmall)
                    Text(state, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("sync_tv_state_$i"))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { scope.launch { message = TvSyncLink.Phone.send(context, tv) ?: tr(R.string.sync_sent, "Sent") } }, modifier = Modifier.testTag("sync_now_$i")) {
                            Text(tr(R.string.sync_now, "Sync now"))
                        }
                        TextButton(onClick = { TvSyncLink.Phone.remove(context, tv.host, tv.port) }, modifier = Modifier.testTag("sync_remove_$i")) {
                            Text(tr(R.string.remove_2, "Remove"))
                        }
                    }
                }
            }
        }
    }
}
