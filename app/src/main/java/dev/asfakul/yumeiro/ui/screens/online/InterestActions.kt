/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.online

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextSecondary

/** Items 58/59: which interest list an online title belongs to (anime, live TV or movies and series). */
internal fun OnlineItem.interestKind(): dev.asfakul.yumeiro.intel.Interest.Kind = when {
    dev.asfakul.yumeiro.intel.MediaCategory.ofType(type) == dev.asfakul.yumeiro.intel.MediaCategory.ANIME -> dev.asfakul.yumeiro.intel.Interest.Kind.ANIME
    type?.contains("live", ignoreCase = true) == true -> dev.asfakul.yumeiro.intel.Interest.Kind.LIVE_TV
    else -> dev.asfakul.yumeiro.intel.Interest.Kind.VIDEO
}

/** Items 58/59: the title the interest rows act on ([taste]: its taste-engine entry, so For You learns too). */
internal data class InterestTarget(
    val kind: dev.asfakul.yumeiro.intel.Interest.Kind, val key: String, val title: String,
    val tags: List<String> = emptyList(), val taste: dev.asfakul.yumeiro.intel.TasteSignals.Ref? = null,
)

internal fun OnlineItem.interestTarget() = InterestTarget(
    interestKind(), dev.asfakul.yumeiro.intel.TasteRefs.onlineKey(api, url), name,
    taste = dev.asfakul.yumeiro.intel.TasteRefs.online(api, url, name, posterUrl, type),
)

/**
 * Items 58-B / 59-A: Interested, Not interested (or Remove preference on the one that is set), More like this and
 * Less like this, the same rows on every long-press sheet and on the title page. Each acts, closes and shows a
 * message with Undo.
 */
@Composable
internal fun InterestRows(t: InterestTarget, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val undo = tr(R.string.hx_undo, "Undo")
    val done: (dev.asfakul.yumeiro.intel.Interest.Snapshot, String, (() -> Unit)?) -> Unit = { before, msg, tasteUndo ->
        AppMessages.undo(context, msg, undo) { dev.asfakul.yumeiro.intel.Interest.restore(context, before); tasteUndo?.invoke() }
        onDismiss()
    }
    remember(t.key) { dev.asfakul.yumeiro.intel.Interest.snapshot(context) }
    InterestStateRows(t, done)
    InterestLeanRows(t, done)
}

private typealias InterestDone = (dev.asfakul.yumeiro.intel.Interest.Snapshot, String, (() -> Unit)?) -> Unit

@Composable
private fun InterestStateRows(t: InterestTarget, done: InterestDone) {
    val context = LocalContext.current
    val snap by dev.asfakul.yumeiro.intel.Interest.state.collectAsState()
    val state = snap.mark(t.kind, t.key)?.state
    val inS = dev.asfakul.yumeiro.intel.Interest.State.INTERESTED
    val outS = dev.asfakul.yumeiro.intel.Interest.State.NOT_INTERESTED
    val removed = tr(R.string.fb_preference_removed, "Preference removed")
    val remove = tr(R.string.fb_remove_preference, "Remove preference")
    val marked = tr(R.string.fb_marked_interested, "Marked Interested")
    val hidden = tr(R.string.fb_hidden, "Hidden from your feeds")
    ActionRow(Icons.Default.ThumbUp, if (state == inS) remove else tr(R.string.fb_interested, "Interested"), SpotifyGreen, if (state == inS) "fb_remove_preference" else "fb_interested", null) {
        val next = if (state == inS) null else inS
        done(dev.asfakul.yumeiro.intel.Interest.setMark(context, t.kind, t.key, t.title, next), if (next == null) removed else marked, null)
    }
    ActionRow(Icons.Default.VisibilityOff, if (state == outS) remove else tr(R.string.fb_not_interested, "Not interested"), TextSecondary, if (state == outS) "fb_remove_preference" else "fb_not_interested", null) {
        val next = if (state == outS) null else outS
        val tasteUndo = t.taste?.let { tasteNotInterested(context, it, next != null) }
        done(dev.asfakul.yumeiro.intel.Interest.setMark(context, t.kind, t.key, t.title, next), if (next == null) removed else hidden, tasteUndo)
    }
}

/** Not interested also counts in the taste engine (For You); returns its undo. */
private fun tasteNotInterested(context: android.content.Context, ref: dev.asfakul.yumeiro.intel.TasteSignals.Ref, on: Boolean): () -> Unit {
    val ts = dev.asfakul.yumeiro.intel.TasteSignals
    val was = ts.get(context, ref.key)
    if (on) ts.dismiss(context, ref) else if (was != null && was.dismissedAt > 0) ts.undoDismiss(context, ref.key, was.copy(dismissedAt = 0))
    return { ts.undoDismiss(context, ref.key, was) }
}

@Composable
private fun InterestLeanRows(t: InterestTarget, done: InterestDone) {
    val context = LocalContext.current
    val snap by dev.asfakul.yumeiro.intel.Interest.state.collectAsState()
    val lean = snap.likes[dev.asfakul.yumeiro.intel.Interest.id(t.kind, t.key)]?.lean
    val more = dev.asfakul.yumeiro.intel.Interest.Lean.MORE
    val less = dev.asfakul.yumeiro.intel.Interest.Lean.LESS
    val removed = tr(R.string.fb_preference_removed, "Preference removed")
    val remove = tr(R.string.fb_remove_preference, "Remove preference")
    val moreNoted = tr(R.string.fb_more_noted, "You'll see more like this")
    val lessNoted = tr(R.string.fb_less_noted, "You'll see less like this")
    ActionRow(Icons.Default.AddCircleOutline, if (lean == more) remove else tr(R.string.fb_more_like_this, "More like this"), TextSecondary, "fb_more_like_this", null) {
        val next = if (lean == more) null else more
        done(dev.asfakul.yumeiro.intel.Interest.setLike(context, t.kind, t.key, t.title, next, t.tags), if (next == null) removed else moreNoted, null)
    }
    ActionRow(Icons.Default.RemoveCircleOutline, if (lean == less) remove else tr(R.string.fb_less_like_this, "Less like this"), TextSecondary, "fb_less_like_this", null) {
        val next = if (lean == less) null else less
        done(dev.asfakul.yumeiro.intel.Interest.setLike(context, t.kind, t.key, t.title, next, t.tags), if (next == null) removed else lessNoted, null)
    }
}

/** Item 58-A: true when the user marked this poster's title Interested (drives the small thumb on the card). */
@Composable
internal fun OnlineItem.isInterested(): Boolean {
    val snap by dev.asfakul.yumeiro.intel.Interest.state.collectAsState()
    val k = interestKind()
    val key = remember(api, url) { dev.asfakul.yumeiro.intel.TasteRefs.onlineKey(api, url) }
    return snap.mark(k, key)?.state == dev.asfakul.yumeiro.intel.Interest.State.INTERESTED
}
