/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.online

import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.ui.feed.feedCard
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Star
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.online.OnlineRow
import dev.asfakul.yumeiro.ui.theme.AccentSecondary
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.DisplayFace
import dev.asfakul.yumeiro.ui.theme.artGradientFor
import dev.asfakul.yumeiro.ui.theme.rememberGlassBorder
import dev.asfakul.yumeiro.ui.theme.rememberSignatureBrush
import dev.asfakul.yumeiro.ui.theme.yuRound

/** One entry of the YouTube-style "Mix" feed. */
sealed interface FeedEntry {
    val key: String
    /** A single title as a big card, tagged with its channel (extension). */
    data class Card(val item: OnlineItem, val horizontal: Boolean, override val key: String) : FeedEntry
    /** A row of an extension shown as a playlist shelf. */
    data class Shelf(val row: OnlineRow, override val key: String) : FeedEntry
}

/**
 * Builds the mixed home feed from every channel's rows — the core of the multi-extension
 * "For you" page. Pure and deterministic (unit-tested):
 *  - cards are taken round-robin across channels, then across each channel's rows, so one big
 *    extension never drowns the others (YouTube mixes channels the same way);
 *  - titles are de-duplicated across the whole feed (same title from two rows / channels);
 *  - after every [cardsPerShelf] cards a shelf (one channel row, rotating channels) is inserted;
 *  - keys are unique by construction (position + identity), so Lazy lists never crash on
 *    "Key was already used" when two extensions return the same URL.
 */
fun buildMixFeed(channels: List<Pair<String, List<OnlineRow>>>, maxCards: Int, cardsPerShelf: Int = 4, skip: Set<String> = emptySet()): List<FeedEntry> {
    val usable = channels.map { (name, rows) -> name to rows.filter { it.items.isNotEmpty() } }.filter { it.second.isNotEmpty() }
    if (usable.isEmpty() || maxCards <= 0) return emptyList()
    // Per channel: interleave its rows (row0[0], row1[0], row0[1], ...).
    val streams = usable.map { (_, rows) ->
        val out = ArrayList<Pair<OnlineItem, Boolean>>()
        val longest = rows.maxOf { it.items.size }
        for (i in 0 until longest) rows.forEach { r -> r.items.getOrNull(i)?.let { out += it to r.horizontal } }
        out
    }
    val shelves = ArrayDeque<OnlineRow>().apply {
        val longest = usable.maxOf { it.second.size }
        for (i in 0 until longest) usable.forEach { (_, rows) -> rows.getOrNull(i)?.let { add(it) } }
    }
    val seen = HashSet<String>(skip)
    val cursors = IntArray(streams.size)
    val feed = ArrayList<FeedEntry>()
    var cards = 0
    var sinceShelf = 0
    var progressed = true
    while (cards < maxCards && progressed) {
        progressed = false
        for (c in streams.indices) {
            if (cards >= maxCards) break
            val s = streams[c]
            while (cursors[c] < s.size) {
                val (item, horizontal) = s[cursors[c]++]
                if (!seen.add(item.key)) continue
                feed += FeedEntry.Card(item, horizontal, "card_${feed.size}_${item.key}")
                cards++; sinceShelf++; progressed = true
                break
            }
            if (sinceShelf >= cardsPerShelf && shelves.isNotEmpty()) {
                val row = shelves.removeFirst()
                feed += FeedEntry.Shelf(row, "shelf_${feed.size}_${row.api}_${row.title}")
                sinceShelf = 0
            }
        }
    }
    return feed
}

/** One extension's section on the Yumix mix page. */
data class MixGroup(val name: String, val rows: List<OnlineRow>, val titles: Int)

/**
 * Splits the mix page into one section per extension (its first [rowsPerGroup] non-empty rows),
 * in the extensions' order, at most [maxGroups]. Pure; unit-tested.
 */
fun mixGroups(channels: List<Pair<String, List<OnlineRow>>>, maxGroups: Int, rowsPerGroup: Int = 2): List<MixGroup> =
    channels.asSequence()
        .map { (name, rows) -> name to rows.filter { it.items.isNotEmpty() } }
        .filter { it.second.isNotEmpty() }
        .take(maxGroups.coerceAtLeast(0))
        .map { (name, rows) -> MixGroup(name, rows.take(rowsPerGroup), rows.sumOf { it.items.size }) }
        .toList()

/** Slim section header for an extension: logo, name, title count and "View" (no banner). */
@Composable
internal fun ChannelSectionHeader(name: String, titles: Int, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = dev.asfakul.yumeiro.ui.components.YuSpacing.Gutter, end = 8.dp, top = dev.asfakul.yumeiro.ui.components.YuSpacing.SectionTop - 4.dp, bottom = 0.dp)
            .clip(yuRound(14)).clickable(onClickLabel = tr(R.string.dw_open, "Open %1\$s", name), onClick = onOpen)
            .padding(vertical = 4.dp).testTag("online_group_header"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChannelAvatar(name, selected = false, size = 30.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(name, color = TextPrimary, fontFamily = dev.asfakul.yumeiro.ui.theme.Manrope, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(stringResource(R.string.titles, titles), color = TextTertiary, fontSize = 11.sp, maxLines = 1)
        }
        Text(stringResource(R.string.view), color = SpotifyGreen, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 8.dp))
    }
}

/** Circular channel avatar: the extension's logo (else a puzzle glyph) over its own gradient, with a glowing ring when selected. */
@Composable
internal fun ChannelAvatar(name: String, selected: Boolean, size: androidx.compose.ui.unit.Dp = 58.dp, mix: Boolean = false) {
    val signature = rememberSignatureBrush()
    val art = remember(name) { artGradientFor(name) }
    val ring = if (selected) signature else Brush.linearGradient(listOf(Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.04f)))
    Box(Modifier.size(size).clip(CircleShape).background(ring).padding(if (selected) 2.5.dp else 1.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier.fillMaxSize().clip(CircleShape).background(if (mix) signature else Brush.linearGradient(listOf(art.start, art.end))),
            contentAlignment = Alignment.Center,
        ) {
            if (mix) Icon(dev.asfakul.yumeiro.ui.components.YumixLogo.Icon, stringResource(R.string.yumix_mix), tint = Color.White, modifier = Modifier.size(size * 0.46f))
            else {
                // Fallback (and what shows while the logo loads): a real glyph, never the Hue's initials (R70 item 6).
                dev.asfakul.yumeiro.ui.components.LogoGlyph(dev.asfakul.yumeiro.ui.icons.HugeIcons.Puzzle, Color.White, size, fraction = 0.44f)
                HueLogo(name, Modifier.fillMaxSize())
            }
        }
    }
}

/** "Stories"-like row of channels: Mix first, then one avatar per extension. */
@Composable
internal fun ChannelStrip(channels: List<String>, loading: Set<String>, selected: String?, onSelect: (String?) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.testTag("online_channels"),
    ) {
        item("mix") { ChannelChipItem(tr(R.string.all, "All"), selected == null, mix = true, loading = false) { onSelect(null) } }
        itemsIndexed(channels, key = { i, n -> "ch_${i}_$n" }) { _, name ->
            ChannelChipItem(name, selected == name, mix = false, loading = name in loading) { onSelect(if (selected == name) null else name) }
        }
    }
}

@Composable
private fun ChannelChipItem(name: String, selected: Boolean, mix: Boolean, loading: Boolean, onClick: () -> Unit) {
    val pulse by rememberInfiniteTransition(label = "ch").animateFloat(0.45f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "p")
    Column(
        Modifier.width(66.dp).clip(yuRound(16)).clickable(onClick = onClick).testTag("online_channel"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.alpha(if (loading) pulse else 1f)) { ChannelAvatar(name, selected, mix = mix) }
        Spacer(Modifier.height(6.dp))
        Text(
            name, color = if (selected) TextPrimary else TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        )
    }
}

/** r31c group P (item 6): a title drawn on a banner's art takes one line (ellipsis); the caption under it two at most. */
internal const val BANNER_TITLE_LINES = 1
internal const val BANNER_CAPTION_LINES = 2

/**
 * Big YouTube-style feed card. Landscape art fills the 16:9 frame; portrait posters sit on a
 * blurred, tinted copy of themselves so they never look cropped.
 */
@Composable
internal fun FeedCard(item: OnlineItem, horizontal: Boolean, onClick: () -> Unit, onChannel: () -> Unit) {
    val border = rememberGlassBorder()
    // F-09-FEED: long press / Menu key opens Watch later / Favorite here too, and the saved mark shows.
    val actions = feedPosterActionsOn()
    var sheet by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    if (actions && sheet) PosterActionsSheet(item) { sheet = false }
    val marks by dev.asfakul.yumeiro.online.OnlineBookmarks.marks.collectAsState()
    val mark = if (actions) marks[posterMarkKey(item)] else null
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).testTag("online_feed_card").feedCard("yumix", item.key)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(yuRound(22))
                .border(1.dp, border, yuRound(22)).background(GlassFill)
                .posterPress(onClick, if (actions) ({ sheet = true }) else null),
        ) {
            if (horizontal) {
                PosterImage(item.posterUrl, item.posterHeaders, Modifier.fillMaxSize())
            } else {
                SoftBackdrop(item.posterUrl, item.posterHeaders, Modifier.fillMaxSize().alpha(0.75f))
                Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.15f), Color.Black.copy(alpha = 0.65f)))))
                Row(Modifier.fillMaxSize().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.fillMaxHeight().aspectRatio(2f / 3f).clip(yuRound(14))) {
                        PosterImage(item.posterUrl, item.posterHeaders, Modifier.fillMaxSize())
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        item.type?.takeIf { it.isNotBlank() }?.let { Text(it.uppercase(), color = Color.White.copy(alpha = 0.7f), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp) }
                        Text(item.name, color = Color.White, fontFamily = dev.asfakul.yumeiro.ui.theme.Manrope, fontWeight = FontWeight.Bold, fontSize = 17.sp, lineHeight = 21.sp, maxLines = BANNER_TITLE_LINES, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.6f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.55f))))
            Row(Modifier.align(Alignment.BottomEnd).padding(10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                // 22-Dec items 29 / 30: Settings → "Scores on posters" and "Quality on posters".
                val scores by dev.asfakul.yumeiro.online.meta.TitlePagePrefs.state.collectAsState()
                val qualities by dev.asfakul.yumeiro.online.StreamPrefs.posterBadges.collectAsState()
                if (scores.posterScores) item.score?.takeIf { it > 0 }?.let { s -> Badge("★ %.1f".format(java.util.Locale.US, s)) }
                if (qualities) item.quality?.takeIf { it.isNotBlank() && it != "Unknown" }?.let { Badge(it) }
            }
            PosterMark(mark, Modifier.align(Alignment.TopEnd))
            Box(
                Modifier.align(Alignment.Center).size(46.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Default.PlayArrow, null, tint = Color.White, modifier = Modifier.size(28.dp)) }
        }
        Row(Modifier.fillMaxWidth().padding(top = 10.dp, start = 2.dp), verticalAlignment = Alignment.Top) {
            Box(Modifier.clip(CircleShape).clickable(onClick = onChannel)) { ChannelAvatar(item.api, selected = false, size = 36.dp) }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(item.name, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = BANNER_CAPTION_LINES, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(item.api, item.type?.takeIf { it.isNotBlank() }).joinToString(" · "),
                    color = TextTertiary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable(onClick = onChannel),
                )
            }
        }
    }
}

@Composable
private fun Badge(text: String) {
    Surface(shape = yuRound(8), color = Color.Black.copy(alpha = 0.6f)) {
        Text(text, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp), maxLines = 1)
    }
}

/** Slim bar on a single extension page: logo, name, stats and search — no banner. */
@Composable
internal fun ChannelHeader(name: String, rows: Int, titles: Int, onChange: (() -> Unit)? = null, onClear: (() -> Unit)? = null) {
    // GROUP G (G1, G2): one header for a single-extension page. The "Showing: name" strip above it (the same name
    // twice) and its own search icon (a second magnifier under the top bar's) are gone; the filter and "show all"
    // actions live here, and the page keeps exactly one search box.
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 2.dp).testTag("online_channel_header"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChannelAvatar(name, selected = true, size = 40.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(name, color = TextPrimary, fontFamily = dev.asfakul.yumeiro.ui.theme.Manrope, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("$rows playlist${if (rows == 1) "" else "s"} · $titles titles", maxLines = 1, color = TextTertiary, fontSize = 12.sp)
        }
        if (onChange != null) androidx.compose.material3.IconButton(onClick = onChange, modifier = Modifier.testTag("online_filter_active")) {
            Icon(Icons.Default.FilterList, stringResource(R.string.change_extension), tint = dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current.accent)
        }
        if (onClear != null) androidx.compose.material3.IconButton(onClick = onClear, modifier = Modifier.testTag("online_filter_active_clear")) {
            Icon(Icons.Default.Close, stringResource(R.string.show_all_extensions), tint = TextSecondary)
        }
    }
}

/** Small section label used between feed blocks ("Mixed for you"). */
@Composable
internal fun FeedLabel(title: String, subtitle: String? = null) {
    Row(Modifier.fillMaxWidth().padding(horizontal = dev.asfakul.yumeiro.ui.components.YuSpacing.Gutter).padding(top = 14.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(width = 4.dp, height = 18.dp).clip(CircleShape).background(Brush.verticalGradient(listOf(SpotifyGreen, AccentSecondary))))
        Spacer(Modifier.width(10.dp))
        Text(title, color = TextPrimary, fontFamily = dev.asfakul.yumeiro.ui.theme.Manrope, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        if (subtitle != null) {
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Default.Star, null, tint = SpotifyGreen, modifier = Modifier.size(12.dp))
            Spacer(Modifier.width(4.dp))
            Text(subtitle, color = TextTertiary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Logo candidates for a Hue, best first (see [dev.asfakul.yumeiro.ui.components.LogoUrls.candidates]). Empty → glyph only. */
internal fun hueLogoCandidates(iconUrl: String?, mainUrl: String?): List<String> = dev.asfakul.yumeiro.ui.components.LogoUrls.candidates(iconUrl, mainUrl)

/** The extension icon / site favicon over the glyph. Tries each candidate, then gives up quietly. */
@Composable
internal fun HueLogo(name: String, modifier: Modifier = Modifier) {
    val engine by dev.asfakul.yumeiro.online.ExtensionManager.state.collectAsState()
    val candidates = remember(name, engine.generation, engine.installed.size) {
        val ext = engine.installed.firstOrNull { name in engine.info(it.key).providers }
        val main = runCatching { dev.asfakul.yumeiro.online.ExtensionManager.provider(name)?.mainUrl }.getOrNull()
        hueLogoCandidates(ext?.iconUrl, main)
    }
    var attempt by remember(candidates) { mutableIntStateOf(0) }
    var loaded by remember(candidates) { mutableStateOf(false) }
    val url = candidates.getOrNull(attempt) ?: return
    val context = androidx.compose.ui.platform.LocalContext.current
    val request = remember(url) { coil.request.ImageRequest.Builder(context).data(url).crossfade(true).build() }
    coil.compose.AsyncImage(
        model = request,
        contentDescription = "$name logo",
        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
        modifier = modifier.clip(CircleShape).then(if (loaded) Modifier.background(Color(0xFF15101F)) else Modifier),
        onSuccess = { st ->
            // Google returns a tiny generic globe for unknown sites: treat < 32px as "no logo".
            val d = st.result.drawable
            if (d.intrinsicWidth in 1..31) { loaded = false; attempt++ } else loaded = true
        },
        onError = { loaded = false; attempt++ },
    )
}
