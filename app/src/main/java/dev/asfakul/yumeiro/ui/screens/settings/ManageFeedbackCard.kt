/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.intel.Interest
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary

/**
 * 22-Dec item 63 (Settings > Privacy & security > Manage my feedback): everything this profile told the app, one
 * group per kind (Anime, Movies & series, Manga, Novels, Music, Live TV...): Interested, Not interested, More / Less
 * like this, tags and creators, songs not to play again or snoozed. Each line has Remove; each kind has Clear all
 * (with Undo). Also item 64's Auto-detect switch and item 58-F's quick-hide "x" on cards, both off by default.
 */
@Composable
internal fun ManageFeedbackCard() {
    val context = LocalContext.current
    val s by Interest.state.collectAsState()
    remember { Interest.snapshot(context) }
    val undo = tr(R.string.hx_undo, "Undo")
    SettingsCard {
        Column(Modifier.fillMaxWidth().testTag("feedback_card")) {
            SettingsToggleRow(
                tr(R.string.fb_auto_detect, "Auto-detect what I skip"),
                tr(R.string.fb_auto_detect_sub, "A title shown %1\$d times without a tap is marked \"low signal\" and shown less. Never your Library, Downloads or History", Interest.AUTO_IMPRESSIONS),
                s.autoDetect, { Interest.setAutoDetect(context, it) }, "feedback_auto_detect",
            )
            SettingsToggleRow(
                tr(R.string.fb_quick_hide, "Quick hide on cards"),
                tr(R.string.fb_quick_hide_sub, "A small x on Home cards marks a title Not interested in one tap"),
                s.quickHide, { Interest.setQuickHide(context, it) }, "feedback_quick_hide",
            )
            val byKind = Interest.Kind.entries.associateWith { k -> rowsOf(s, k) }
            val kinds = Interest.Kind.entries.filter { k -> byKind[k].orEmpty().isNotEmpty() }
            if (kinds.isEmpty()) Text(
                tr(R.string.fb_nothing_yet, "Nothing yet. Long-press a poster for Interested, Not interested, More or Less like this"),
                color = TextTertiary, fontSize = 13.sp, modifier = Modifier.padding(vertical = 10.dp).testTag("feedback_empty"),
            )
            kinds.forEach { k ->
                val label = kindLabel(k)
                KindGroup(k, byKind[k].orEmpty(), onClear = {
                    val before = Interest.clearAll(context, k)
                    AppMessages.undo(context, tr(R.string.fb_cleared, "Cleared %1\$s feedback", label), undo) { Interest.restore(context, before) }
                })
            }
            if (kinds.size > 1) TextButton(onClick = {
                val before = Interest.clearAll(context, null)
                AppMessages.undo(context, tr(R.string.fb_cleared_all, "All feedback cleared"), undo) { Interest.restore(context, before) }
            }, modifier = Modifier.padding(top = 8.dp).testTag("feedback_clear_everything")) { Text(tr(R.string.fb_clear_everything, "Clear all feedback"), color = SpotifyGreen, fontSize = 13.sp) }
        }
    }
}

/** One line of the list: its label, what was said, and how to remove it. */
internal data class FeedbackRow(val id: String, val title: String, val what: String, val remove: (android.content.Context) -> Interest.Snapshot)

@Composable
private fun KindGroup(k: Interest.Kind, rows: List<FeedbackRow>, onClear: () -> Unit) {
    val context = LocalContext.current
    var all by rememberSaveable(k) { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(kindLabel(k) + " · " + rows.size, color = TextPrimary, fontSize = 14.sp, modifier = Modifier.weight(1f))
        TextButton(onClick = onClear, modifier = Modifier.testTag("feedback_clear_${k.code}")) { Text(tr(R.string.fb_clear_all, "Clear all"), color = SpotifyGreen, fontSize = 13.sp) }
    }
    (if (all) rows else rows.take(8)).forEach { r ->
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("feedback_row"), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(r.title.ifBlank { "—" }, color = TextPrimary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(r.what, color = TextSecondary, fontSize = 12.sp, maxLines = 1)
            }
            androidx.compose.foundation.layout.Spacer(Modifier.width(8.dp))
            TextButton(onClick = {
                val before = r.remove(context)
                AppMessages.undo(context, tr(R.string.fb_preference_removed, "Preference removed"), tr(R.string.hx_undo, "Undo")) { Interest.restore(context, before) }
            }, modifier = Modifier.testTag("feedback_remove")) { Text(tr(R.string.remove_2, "Remove"), color = SpotifyGreen, fontSize = 13.sp) }
        }
    }
    if (rows.size > 8 && !all) Text(
        tr(R.string.fb_show_all, "Show all %1\$d", rows.size), color = SpotifyGreen, fontSize = 13.sp,
        modifier = Modifier.clickable { all = true }.padding(vertical = 8.dp).testTag("feedback_show_all_${k.code}"),
    )
}

@Composable
private fun kindLabel(k: Interest.Kind): String = when (k) {
    Interest.Kind.ANIME -> tr(R.string.dw_kind_anime, "Anime")
    Interest.Kind.VIDEO -> tr(R.string.movies_shows, "Movies & shows")
    Interest.Kind.MANGA -> tr(R.string.fb_kind_manga, "Manga")
    Interest.Kind.NOVEL -> tr(R.string.fb_kind_novels, "Novels")
    Interest.Kind.MUSIC -> tr(R.string.music, "Music")
    Interest.Kind.LIVE_TV -> tr(R.string.fb_kind_live_tv, "Live TV")
    Interest.Kind.SPORTS -> tr(R.string.fb_kind_sports, "Sports")
    Interest.Kind.TELEGRAM -> "Telegram"
    Interest.Kind.REDDIT -> "Reddit"
}

/** Every line of one kind, newest first. */
@Composable
private fun rowsOf(s: Interest.Snapshot, k: Interest.Kind): List<FeedbackRow> {
    val inW = tr(R.string.fb_interested, "Interested"); val outW = tr(R.string.fb_not_interested, "Not interested")
    val lowW = tr(R.string.fb_low_signal, "Not interested · low signal (auto)")
    val moreW = tr(R.string.fb_more_like_this, "More like this"); val lessW = tr(R.string.fb_less_like_this, "Less like this")
    val showMore = tr(R.string.fb_show_more_tag, "Show more"); val showLess = tr(R.string.fb_show_less_tag, "Show less")
    val recMore = tr(R.string.fb_recommend_more, "Recommend more"); val recNot = tr(R.string.fb_dont_recommend, "Don't recommend")
    val noPlay = tr(R.string.fb_dont_play_again, "Don't play again"); val snoozed = tr(R.string.fb_snoozed, "Snoozed for 30 days")
    return remember(s, k) {
        buildList {
            s.marks.values.filter { it.kind == k }.forEach { m ->
                add(m.at to FeedbackRow("m" + m.key, m.title, if (m.state == Interest.State.INTERESTED) inW else if (m.auto) lowW else outW) { c -> undoTasteDismiss(c, m.key); Interest.setMark(c, k, m.key, m.title, null) })
            }
            s.likes.values.filter { it.kind == k }.forEach { l ->
                add(l.at to FeedbackRow("l" + l.key, l.title, if (l.lean == Interest.Lean.MORE) moreW else lessW) { c -> Interest.setLike(c, k, l.key, l.title, null, emptyList()) })
            }
            s.weights.values.filter { it.kind == k }.forEach { w ->
                val what = if (w.creator) (if (w.lean == Interest.Lean.MORE) recMore else recNot) else (if (w.lean == Interest.Lean.MORE) showMore else showLess)
                add(w.at to FeedbackRow("w" + w.name, w.name, what) { c -> Interest.setWeight(c, k, w.name, null, w.creator) })
            }
            if (k == Interest.Kind.MUSIC) s.songs.values.forEach { g ->
                add(g.at to FeedbackRow("s" + g.key + g.artist, if (g.artistWide) g.artist else "${g.title} · ${g.artist}", if (g.until == 0L) noPlay else snoozed) { c ->
                    Interest.setSong(c, g.key, g.title, g.artist, null, g.artistWide)
                })
            }
        }.sortedByDescending { it.first }.map { it.second }
    }
}

/** Removing Not interested here also lets For You show the title again (its taste-engine dismissal is cleared). */
private fun undoTasteDismiss(c: android.content.Context, key: String) {
    val ts = dev.asfakul.yumeiro.intel.TasteSignals
    ts.get(c, key)?.takeIf { it.dismissedAt > 0 }?.let { ts.undoDismiss(c, key, it.copy(dismissedAt = 0)) }
}
