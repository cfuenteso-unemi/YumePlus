/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.video

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import dev.asfakul.yumeiro.player.PlayerSettings

/**
 * r52 Q14: the time and the battery level as chips under the player title, when turned on in Settings › Player.
 * The clock follows the phone's 12 / 24-hour setting and ticks on the minute; the battery follows the system's
 * battery broadcast (no polling).
 */
@Composable
internal fun PlayerStatusChips() {
    val context = LocalContext.current
    remember(context) { PlayerSettings.init(context); PlayerSettings }
    val clockOn by PlayerSettings.showClock.collectAsState()
    val batteryOn by PlayerSettings.showBattery.collectAsState()
    if (clockOn) PlayerInfoChip(rememberClock(context), "player_clock")
    if (batteryOn) rememberBattery(context)?.let { PlayerInfoChip(it, "player_battery") }
}

@Composable
private fun rememberClock(context: Context): String {
    val format = remember(context) { android.text.format.DateFormat.getTimeFormat(context) }
    var now by remember { mutableStateOf(format.format(java.util.Date())) }
    LaunchedEffect(format) {
        while (true) {
            now = format.format(java.util.Date())
            kotlinx.coroutines.delay(60_000L - System.currentTimeMillis() % 60_000L)
        }
    }
    return now
}

@Composable
private fun rememberBattery(context: Context): String? {
    var label by remember { mutableStateOf<String?>(null) }
    DisposableEffect(context) {
        fun read(i: Intent?) {
            val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            label = if (level < 0 || scale <= 0) null else "${level * 100 / scale}%"
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) = read(intent)
        }
        read(androidx.core.content.ContextCompat.registerReceiver(context, receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED))
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    return label
}
