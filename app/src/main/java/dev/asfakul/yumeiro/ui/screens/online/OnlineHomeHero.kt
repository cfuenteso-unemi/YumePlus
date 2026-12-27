/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.online

import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.Tune
import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.material.icons.outlined.Description
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.online.OnlineHistory
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import kotlinx.coroutines.delay
import dev.asfakul.yumeiro.ui.theme.yuRound

// Precompiled once (never during composition, scrolling or per call): see docs/STABILITY-R15.md.
private val RX_ONLINEHOMEHERO_1 = Regex("(?i)\\bE(?:p(?:isode)?)?\\.?\\s*(\\d+)")

/** "S1 · E5" / "Episode 5" → "E5"; anything else stays as it is (kept short for the button). */
internal fun shortEpisode(label: String): String {
    RX_ONLINEHOMEHERO_1.find(label)?.let { return "E" + it.groupValues[1] }
    return label.take(14)
}
/** "Top 10" row: big outlined rank numbers next to posters. */
@Composable
internal fun TopTenRow(title: String, items: List<OnlineItem>, onClick: (OnlineItem) -> Unit) {
    if (items.isEmpty()) return
    Column(Modifier.testTag("online_top10")) {
        SectionHeader(title)
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            itemsIndexed(items.take(10), key = { i, it -> "${i}_${it.key}" }) { i, item ->
                // F-09-FEED: long press / Menu key: Watch later / Favorite.
                val actions = feedPosterActionsOn()
                var sheet by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
                if (actions && sheet) PosterActionsSheet(item) { sheet = false }
                val marks by dev.asfakul.yumeiro.online.OnlineBookmarks.marks.collectAsState()
                val mark = if (actions) marks[posterMarkKey(item)] else null
                Row(Modifier.posterPress({ onClick(item) }, if (actions) ({ sheet = true }) else null).testTag("online_poster"), verticalAlignment = Alignment.Bottom) {
                    Box(Modifier.width(if (i == 9) 62.dp else 44.dp).height(150.dp), contentAlignment = Alignment.BottomEnd) {
                        Text(
                            "${i + 1}", fontSize = 92.sp, fontWeight = FontWeight.Black, lineHeight = 92.sp,
                            color = SpotifyGreen.copy(alpha = 0.9f),
                            style = TextStyle(drawStyle = Stroke(width = 5f)),
                            modifier = Modifier.offset(x = 10.dp, y = 14.dp),
                        )
                    }
                    Box(Modifier.width(104.dp).aspectRatio(2f / 3f).clip(yuRound(12))) {
                        PosterImage(item.posterUrl, item.posterHeaders, Modifier.fillMaxSize())
                        PosterMark(mark, Modifier.align(Alignment.BottomEnd))
                    }
                }
            }
        }
    }
}

/** Landscape "Continue watching" cards with the episode and a progress bar. */
@Composable
internal fun ContinueRow(entries: List<OnlineHistory.Entry>, onClick: (OnlineItem) -> Unit, onSeeAll: () -> Unit, edgePadding: androidx.compose.ui.unit.Dp = 16.dp) {
    if (entries.isEmpty()) return
    Column(Modifier.testTag("online_continue")) {
        SectionHeader(tr(R.string.widget_name, "Continue watching")) { SeeAllButton(onSeeAll) }
        LazyRow(contentPadding = PaddingValues(horizontal = edgePadding), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            itemsIndexed(entries.take(15), key = { i, it -> "${i}_${it.key}" }) { _, e ->
                // F-09-FEED: long press / Menu key: Watch later / Favorite for the title being watched.
                val actions = feedPosterActionsOn()
                var sheet by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
                val asItem = remember(e) { e.toItem() }
                if (actions && sheet) PosterActionsSheet(asItem) { sheet = false }
                val ctxResume = androidx.compose.ui.platform.LocalContext.current
                // r48 item 38: plays straight away at the saved spot; the title page only when it can't.
                Column(Modifier.width(200.dp).clip(yuRound(14)).posterPress({ dev.asfakul.yumeiro.online.OnlineSession.resume(ctxResume, e) { onClick(it) } }, if (actions) ({ sheet = true }) else null)
                    .testTag("online_continue_card").padding(bottom = 10.dp)) {
                    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(yuRound(14))) {
                        PosterImage(e.posterUrl, e.posterHeaders, Modifier.fillMaxSize())
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)))))
                        Box(Modifier.align(Alignment.Center).size(40.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.PlayArrow, null, tint = Color.White, modifier = Modifier.size(26.dp))
                        }
                        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.25f))) {
                            Box(Modifier.fillMaxWidth(e.fraction).height(3.dp).background(SpotifyGreen))
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(e.name, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull(e.episodeLabel, e.api).joinToString(" · "), color = TextTertiary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** A titled horizontal row of posters with "See all" (the classic streaming-app shelf). */
@Composable
internal fun PosterShelf(title: String, subtitle: String?, items: List<OnlineItem>, horizontal: Boolean, onClick: (OnlineItem) -> Unit, onSeeAll: (() -> Unit)?, onNearEnd: (() -> Unit)? = null) {
    if (items.isEmpty()) return
    Column(Modifier.testTag("online_row")) {
        SectionHeader(title, subtitle = subtitle) {
            RowTasteButton(title, items.first().interestKind())
            if (onSeeAll != null) SeeAllButton(onSeeAll)
        }
        dev.asfakul.yumeiro.ui.feed.FeedSlot("shelf:$title|${subtitle.orEmpty()}") {
            // r44 N4: a shelf with more pages asks for the next one when its last few cards come into view.
            val rowState = androidx.compose.foundation.lazy.rememberLazyListState()
            if (onNearEnd != null) {
                val near by remember(rowState) { androidx.compose.runtime.derivedStateOf { val l = rowState.layoutInfo; l.totalItemsCount > 0 && (l.visibleItemsInfo.lastOrNull()?.index ?: 0) >= l.totalItemsCount - 4 } }
                val cb by androidx.compose.runtime.rememberUpdatedState(onNearEnd)
                androidx.compose.runtime.LaunchedEffect(near, items.size) { if (near) cb() }
            }
            LazyRow(state = rowState, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                itemsIndexed(items, key = { i, it -> "${i}_${it.key}" }) { _, it -> PosterCard(it, onClick = { onClick(it) }, horizontal = horizontal, width = 112.dp) }
            }
        }
    }
}

/** Picks the banner titles: the first few of each source's first row, interleaved. */
internal fun heroPicks(rows: List<List<OnlineItem>>, max: Int = 8): List<OnlineItem> {
    val lists = rows.map { r -> r.filter { !it.posterUrl.isNullOrBlank() }.take(4) }.filter { it.isNotEmpty() }
    val out = LinkedHashMap<String, OnlineItem>()
    var i = 0
    while (out.size < max && lists.any { i < it.size }) {
        lists.forEach { l -> l.getOrNull(i)?.let { if (out.size < max) out.putIfAbsent(it.key, it) } }
        i++
    }
    return out.values.toList()
}

/**
 * 22-Dec item 59-B: Show more / Show less of a genre or tag row ("Horror", "Isekai"). The row moves up or down on
 * Home for this profile; listed in Settings > Privacy > Manage my feedback. Rows named after an extension's own
 * page ("Latest", "Popular") get it too: it is the user's weight, not a genre list.
 */
@Composable
internal fun RowTasteButton(title: String, kind: dev.asfakul.yumeiro.intel.Interest.Kind) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val snap by dev.asfakul.yumeiro.intel.Interest.state.collectAsState()
    val lean = snap.lean(kind, title)
    var open by remember { androidx.compose.runtime.mutableStateOf(false) }
    val label = tr(R.string.fb_row_taste, "Show more or less of %1\$s", title)
    androidx.compose.material3.IconButton(onClick = { open = true }, modifier = Modifier.size(36.dp).testTag("row_taste").semantics { contentDescription = label }) {
        Icon(
            when (lean) { 1 -> androidx.compose.material.icons.Icons.Default.ThumbUp; -1 -> androidx.compose.material.icons.Icons.Default.ThumbDown; else -> androidx.compose.material.icons.Icons.Default.Tune },
            null, tint = if (lean == 1) dev.asfakul.yumeiro.ui.theme.SpotifyGreen else dev.asfakul.yumeiro.ui.theme.TextTertiary, modifier = Modifier.size(18.dp),
        )
    }
    val undo = tr(R.string.hx_undo, "Undo")
    val more = dev.asfakul.yumeiro.intel.Interest.Lean.MORE
    val less = dev.asfakul.yumeiro.intel.Interest.Lean.LESS
    val set: (dev.asfakul.yumeiro.intel.Interest.Lean?, String) -> Unit = { l, msg ->
        open = false
        val before = dev.asfakul.yumeiro.intel.Interest.setWeight(context, kind, title, l)
        dev.asfakul.yumeiro.ui.components.AppMessages.undo(context, msg, undo) { dev.asfakul.yumeiro.intel.Interest.restore(context, before) }
    }
    val moreMsg = tr(R.string.fb_more_noted, "You'll see more like this")
    val lessMsg = tr(R.string.fb_less_noted, "You'll see less like this")
    val removed = tr(R.string.fb_preference_removed, "Preference removed")
    dev.asfakul.yumeiro.ui.components.YuMenu(open, onDismissRequest = { open = false }) {
        dev.asfakul.yumeiro.ui.components.YuMenuItem(text = { Text(tr(R.string.fb_show_more_of, "Show more %1\$s", title)) }, onClick = { set(more, moreMsg) }, modifier = Modifier.testTag("row_show_more"))
        dev.asfakul.yumeiro.ui.components.YuMenuItem(text = { Text(tr(R.string.fb_show_less_of, "Show less %1\$s", title)) }, onClick = { set(less, lessMsg) }, modifier = Modifier.testTag("row_show_less"))
        if (lean != 0) dev.asfakul.yumeiro.ui.components.YuMenuItem(text = { Text(tr(R.string.fb_remove_preference, "Remove preference")) }, onClick = { set(null, removed) }, modifier = Modifier.testTag("row_taste_remove"))
    }
}
