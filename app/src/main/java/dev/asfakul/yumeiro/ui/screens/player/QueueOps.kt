/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.player

import androidx.compose.material.icons.filled.MoreVert
import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.data.model.AudioTrack
import dev.asfakul.yumeiro.intel.Interest
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.music.QueueSwipe
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.components.YuMenu
import dev.asfakul.yumeiro.ui.components.YuMenuItem
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import kotlinx.coroutines.launch
import kotlin.math.abs

/** What a queue row can do to the queue (22-Dec item 60-A). move(from, -1) = Move to end. */
class QueueOps(val remove: (Int) -> Unit, val move: (Int, Int) -> Unit)

/** The app provides the real queue actions around Now Playing (kept out of NowPlayingScreen's parameters). */
val LocalQueueOps = androidx.compose.runtime.staticCompositionLocalOf { QueueOps({}, { _, _ -> }) }

/** Runs a swipe or menu action on the queued song at [index] while [current] plays. */
internal fun runSwipe(c: Context, a: QueueSwipe.Action, index: Int, current: Int, ops: QueueOps) {
    when (a) {
        QueueSwipe.Action.REMOVE -> { ops.remove(index); AppMessages.show(c, tr(R.string.fb_removed_from_queue, "Removed from the queue")) }
        QueueSwipe.Action.PLAY_NEXT -> { ops.move(index, QueueSwipe.playNextTarget(index, current)); AppMessages.show(c, tr(R.string.fb_moved_next, "Plays next")) }
        QueueSwipe.Action.MOVE_TO_END -> { ops.move(index, -1); AppMessages.show(c, tr(R.string.fb_moved_end, "Moved to the end")) }
        QueueSwipe.Action.NONE -> Unit
    }
}

/**
 * 22-Dec item 60-A: a queued song slides left or right; past a third of the row it runs the action set in
 * Settings > Music & sound > Queue (default left = Remove, right = Play next). The playing song does not slide.
 */
@Composable
internal fun QueueSwipeRow(index: Int, current: Int, ops: QueueOps, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val left by QueueSwipe.left.collectAsState()
    val right by QueueSwipe.right.collectAsState()
    val offset = remember(index, current) { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var width by remember { mutableFloatStateOf(1f) }
    val drag = if (index == current) Modifier else Modifier.pointerInput(index, current, left, right) {
        detectHorizontalDragGestures(
            onDragEnd = {
                val v = offset.value
                scope.launch { offset.animateTo(0f) }
                if (abs(v) > width / 3f) runSwipe(context, if (v < 0) left else right, index, current, ops)
            },
            onDragCancel = { scope.launch { offset.animateTo(0f) } },
        ) { change, amount ->
            val next = offset.value + amount
            val allowed = (next < 0 && left != QueueSwipe.Action.NONE) || (next > 0 && right != QueueSwipe.Action.NONE)
            if (allowed) { change.consume(); scope.launch { offset.snapTo(next) } }
        }
    }
    Box(
        Modifier.fillMaxWidth().onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
            .background(if (offset.value != 0f) GlassFill else androidx.compose.ui.graphics.Color.Transparent)
            .testTag("queue_swipe_$index"),
    ) {
        Box(Modifier.fillMaxWidth().graphicsLayer { translationX = offset.value }.then(drag)) { content() }
    }
}

/** 22-Dec item 59-C: Recommend more from / Don't recommend this artist (music weights, artist-wide). */
@Composable
private fun ArtistRows(artist: String, close: () -> Unit) {
    val context = LocalContext.current
    val undo = tr(R.string.hx_undo, "Undo")
    val more = tr(R.string.fb_more_noted, "You'll see more like this")
    val less = tr(R.string.fb_less_noted, "You'll see less like this")
    val set: (Interest.Lean, String) -> Unit = { lean, msg ->
        close()
        val before = Interest.setWeight(context, Interest.Kind.MUSIC, artist, lean, creator = true)
        AppMessages.undo(context, msg, undo) { Interest.restore(context, before) }
    }
    YuMenuItem(
        text = { Text(tr(R.string.fb_artist_more, "Recommend more from %1\$s", artist)) },
        onClick = { set(Interest.Lean.MORE, more) }, modifier = Modifier.testTag("queue_artist_more"),
    )
    YuMenuItem(
        text = { Text(tr(R.string.fb_artist_less, "Don't recommend %1\$s", artist)) },
        onClick = { set(Interest.Lean.LESS, less) }, modifier = Modifier.testTag("queue_artist_less"),
    )
}

/**
 * 22-Dec item 60 A-C: a queued song's menu: Remove from queue, Don't play again (this song, kept out of every queue,
 * shuffle and mix until removed in Settings > Privacy > Manage my feedback), Snooze this song or its artist for 30
 * days. Each shows Undo. Picking a song by hand still plays it.
 */
@Composable
internal fun QueueSongMenu(item: AudioTrack, index: Int, current: Int, ops: QueueOps) {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    val more = tr(R.string.more_options, "More options")
    androidx.compose.material3.IconButton(onClick = { open = true }, modifier = Modifier.testTag("queue_menu_$index").semantics { contentDescription = more }) {
        Icon(androidx.compose.material.icons.Icons.Default.MoreVert, null, tint = TextSecondary)
    }
    val undo = tr(R.string.hx_undo, "Undo")
    val act: (String, () -> dev.asfakul.yumeiro.intel.Interest.Snapshot?) -> Unit = { msg, f ->
        open = false
        val before = f()
        ops.remove(index)
        if (before == null) dev.asfakul.yumeiro.ui.components.AppMessages.show(context, msg)
        else dev.asfakul.yumeiro.ui.components.AppMessages.undo(context, msg, undo) { dev.asfakul.yumeiro.intel.Interest.restore(context, before) }
    }
    val snooze = System.currentTimeMillis() + dev.asfakul.yumeiro.intel.Interest.SNOOZE_MS
    val i = dev.asfakul.yumeiro.intel.Interest
    YuMenu(open, onDismissRequest = { open = false }) {
        YuMenuItem(
            text = { Text(tr(R.string.fb_remove_from_queue, "Remove from queue")) },
            onClick = { act(tr(R.string.fb_removed_from_queue, "Removed from the queue")) { null } }, modifier = Modifier.testTag("queue_remove"),
        )
        YuMenuItem(
            text = { Text(tr(R.string.play_next, "Play next")) },
            onClick = { open = false; runSwipe(context, QueueSwipe.Action.PLAY_NEXT, index, current, ops) }, modifier = Modifier.testTag("queue_play_next"),
        )
        YuMenuItem(
            text = { Text(tr(R.string.fb_move_to_end, "Move to end")) },
            onClick = { open = false; runSwipe(context, QueueSwipe.Action.MOVE_TO_END, index, current, ops) }, modifier = Modifier.testTag("queue_move_end"),
        )
        YuMenuItem(
            text = { Text(tr(R.string.fb_dont_play_again, "Don't play again")) },
            onClick = { act(tr(R.string.fb_wont_play, "%1\$s won't play again", item.title)) { i.setSong(context, item.id, item.title, item.artist, 0L) } },
            modifier = Modifier.testTag("queue_dont_play"),
        )
        YuMenuItem(
            text = { Text(tr(R.string.fb_snooze_song, "Snooze this song for 30 days")) },
            onClick = { act(tr(R.string.fb_snoozed, "Snoozed for 30 days")) { i.setSong(context, item.id, item.title, item.artist, snooze) } },
            modifier = Modifier.testTag("queue_snooze_song"),
        )
        if (item.artist.isNotBlank()) YuMenuItem(
            text = { Text(tr(R.string.fb_snooze_artist, "Snooze %1\$s for 30 days", item.artist)) },
            onClick = { act(tr(R.string.fb_snoozed, "Snoozed for 30 days")) { i.setSong(context, item.id, item.title, item.artist, snooze, artistWide = true) } },
            modifier = Modifier.testTag("queue_snooze_artist"),
        )
        if (item.artist.isNotBlank()) ArtistRows(item.artist) { open = false }
    }
}
