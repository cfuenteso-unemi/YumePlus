/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.settings

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.music.QueueSwipe
import dev.asfakul.yumeiro.ui.components.YuMenu
import dev.asfakul.yumeiro.ui.components.YuMenuItem

internal fun queueSwipeLabel(a: QueueSwipe.Action): String = when (a) {
    QueueSwipe.Action.REMOVE -> tr(R.string.fb_remove_from_queue, "Remove from queue")
    QueueSwipe.Action.PLAY_NEXT -> tr(R.string.play_next, "Play next")
    QueueSwipe.Action.MOVE_TO_END -> tr(R.string.fb_move_to_end, "Move to end")
    QueueSwipe.Action.NONE -> tr(R.string.none, "None")
}

/** 22-Dec item 60-A: Settings > Music & sound > Queue: what swiping a queued song left or right does. */
@Composable
internal fun QueueSwipeCard() {
    val context = LocalContext.current
    LaunchedEffect(Unit) { QueueSwipe.load(context) }
    val left by QueueSwipe.left.collectAsState()
    val right by QueueSwipe.right.collectAsState()
    var picking by remember { mutableStateOf<Boolean?>(null) } // true = left side
    SettingsCard {
        SettingsActionRow(tr(R.string.fb_swipe_left, "Swipe left on a queued song"), queueSwipeLabel(left), "queue_swipe_left") { picking = true }
        SettingsDivider()
        SettingsActionRow(tr(R.string.fb_swipe_right, "Swipe right on a queued song"), queueSwipeLabel(right), "queue_swipe_right") { picking = false }
    }
    val side = picking
    YuMenu(expanded = side != null, onDismissRequest = { picking = null }, title = if (side == true) tr(R.string.fb_swipe_left, "Swipe left on a queued song") else tr(R.string.fb_swipe_right, "Swipe right on a queued song")) {
        QueueSwipe.Action.entries.forEach { a ->
            YuMenuItem(
                text = { Text(queueSwipeLabel(a)) },
                onClick = {
                    side?.let { QueueSwipe.set(context, it, a) }
                    picking = null
                },
                modifier = Modifier.testTag("queue_swipe_pick_${a.code}"),
            )
        }
    }
}
