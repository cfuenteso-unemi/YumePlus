/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package dev.asfakul.yumeiro.ui.screens.watch

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Group
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.components.GlassOutlinedButton as OutlinedButton
import dev.asfakul.yumeiro.ui.components.Icon
import dev.asfakul.yumeiro.ui.components.TsukiDialog
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.yuRound
import dev.asfakul.yumeiro.watch.WatchTogether

/** r48 item 41: the name others see in the room. */
internal fun myRoomName(): String = android.os.Build.MODEL.orEmpty().take(32).ifBlank { "Yumeiro" }

/** r48 item 41: start an internet room or join one with its code (any network, no account). */
@Composable
fun OnlineRoomStart(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val p = LocalMtPalette.current
    var joining by remember { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(tr(R.string.internet_room_hint, "Over the internet: start a room and share its code. Anyone in it can play, pause, seek or change the episode for everyone (up to 8 people)."),
            color = TextSecondary, fontSize = 13.sp, lineHeight = 18.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { WatchTogether.startOnline(context, myRoomName()) }, shape = yuRound(20),
                colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent), modifier = Modifier.testTag("wt_online_start")) {
                Text(tr(R.string.start_a_room, "Start a room"))
            }
            OutlinedButton(onClick = { joining = true }, shape = yuRound(20), modifier = Modifier.testTag("wt_online_join")) { Text(tr(R.string.join_with_a_code, "Join with a code")) }
        }
    }
    if (joining) {
        var code by remember { mutableStateOf("") }
        val ok = code.length == WatchTogether.ROOM_CODE_LENGTH
        TsukiDialog(onDismissRequest = { joining = false }, title = { Text(tr(R.string.join_with_a_code, "Join with a code")) },
            text = {
                OutlinedTextField(code, { code = WatchTogether.normalizeCode(it).take(WatchTogether.ROOM_CODE_LENGTH) }, singleLine = true,
                    label = { Text(tr(R.string.room_code_6, "Room code (6 characters)")) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters), modifier = Modifier.testTag("wt_online_code_field"))
            },
            confirmButton = { TextButton(enabled = ok, onClick = { joining = false; WatchTogether.joinOnline(context, code, myRoomName()) }, modifier = Modifier.testTag("wt_online_join_go")) { Text(tr(R.string.join, "Join")) } },
            dismissButton = { TextButton(onClick = { joining = false }) { Text(tr(R.string.cancel, "Cancel")) } })
    }
}

/** r48 item 41: an internet room this phone is in: its code (to share), who is in it, Leave. */
@Composable
fun OnlineRoomCard(status: WatchTogether.Status, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val p = LocalMtPalette.current
    Column(modifier.fillMaxWidth().clip(yuRound(18)).background(GlassFill).padding(16.dp).testTag("wt_online_card"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(if (status.connected) tr(R.string.in_a_room, "In a room") else status.message ?: tr(R.string.connecting, "Connecting…"), color = TextPrimary, fontWeight = FontWeight.Bold)
        if (status.code.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(status.code, color = TextPrimary, fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp, modifier = Modifier.testTag("wt_online_code"))
            IconButton(onClick = {
                val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                cm?.setPrimaryClip(android.content.ClipData.newPlainText("YumePlus room", status.code))
                AppMessages.success(context, tr(R.string.code_copied, "Code copied"))
            }, modifier = Modifier.testTag("wt_copy_code")) { Icon(Icons.Default.ContentCopy, tr(R.string.copy_code, "Copy code"), tint = TextSecondary) }
        }
        Text(tr(R.string.share_code_hint, "Share this code. Everyone needs the same source installed; each phone streams on its own."), color = TextTertiary, fontSize = 12.sp)
        if (status.people.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp).testTag("wt_people")) {
            Icon(Icons.Default.Group, null, tint = p.accent)
            Text("  " + status.people.joinToString(", "), color = TextSecondary, fontSize = 13.sp)
        }
        Text(status.state.title.ifBlank { tr(R.string.play_something_room, "Play something from Videos → Online; the room follows.") }, color = TextSecondary, fontSize = 13.sp)
        if (status.connected) status.message?.let { Text(it, color = TextTertiary, fontSize = 12.sp) }
        OutlinedButton(onClick = { WatchTogether.leave(context) }, shape = yuRound(20), modifier = Modifier.padding(top = 4.dp).testTag("wt_leave")) { Text(tr(R.string.leave, "Leave")) }
    }
}

/** r48 item 41: "Watch together" from the player's menu. */
@Composable
fun WatchTogetherSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val status by WatchTogether.status.collectAsState()
    dev.asfakul.yumeiro.ui.components.YuSheet(onDismissRequest = onDismiss, modifier = Modifier.testTag("watch_together_sheet")) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(tr(R.string.watch_together, "Watch together"), style = dev.asfakul.yumeiro.ui.theme.SectionTitleStyle, color = TextPrimary)
            when (status.role) {
                WatchTogether.Role.ONLINE -> OnlineRoomCard(status)
                WatchTogether.Role.HOST, WatchTogether.Role.GUEST -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(if (status.role == WatchTogether.Role.HOST) tr(R.string.l_you_are_hosting, "You're hosting \"%1\$s\"", status.roomName)
                        else tr(R.string.in_named_room, "In \"%1\$s\"", status.roomName), color = TextPrimary, fontWeight = FontWeight.Bold)
                    if (status.role == WatchTogether.Role.HOST) Text(tr(R.string.room_code, "Room code") + ": " + status.code, color = TextSecondary, fontSize = 13.sp)
                    OutlinedButton(onClick = { WatchTogether.leave(context) }, shape = yuRound(20), modifier = Modifier.testTag("wt_leave")) { Text(tr(R.string.leave, "Leave")) }
                }
                WatchTogether.Role.NONE -> {
                    OnlineRoomStart()
                    Text(tr(R.string.same_wifi_rooms_hint, "Same Wi-Fi, no internet needed: Library → Watch together."), color = TextTertiary, fontSize = 12.sp)
                }
            }
        }
    }
}
