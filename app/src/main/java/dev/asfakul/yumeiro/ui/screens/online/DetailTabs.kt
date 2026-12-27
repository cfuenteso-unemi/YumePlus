/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.online

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.animateColor
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.meta.TitleRelations
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.yuRound

/** r31 §9 (group G): the tabs under a title's short details, in the owner's order. */
internal enum class DetailTab(val id: String) {
    EPISODES("episodes"), OVERVIEW("overview"), DETAILS("details"), CHARACTERS("characters"), RELATIONS("relations"), SIMILAR("similar"),
    CAST("cast"), STAFF("staff"), PRODUCTION("production"), TRAILER("trailer");

    companion object {
        /** The tabs that have something to show, in order (a tab with nothing is not drawn). */
        fun available(
            episodes: Boolean, details: Boolean, relations: Boolean, cast: Boolean, production: Boolean, trailer: Boolean,
            // r41 item 63: the rich details (AniList / TMDB through MediaDetailService).
            overview: Boolean = false, characters: Boolean = false, similar: Boolean = false, staff: Boolean = false,
        ): List<DetailTab> =
            listOfNotNull(EPISODES.takeIf { episodes }, OVERVIEW.takeIf { overview }, DETAILS.takeIf { details }, CHARACTERS.takeIf { characters },
                RELATIONS.takeIf { relations }, SIMILAR.takeIf { similar }, CAST.takeIf { cast }, STAFF.takeIf { staff },
                PRODUCTION.takeIf { production }, TRAILER.takeIf { trailer })

        /** 22-Dec item 31: without the tabs turned off in Settings → Title pages & ratings. */
        fun shownBy(page: dev.asfakul.yumeiro.online.meta.TitlePagePrefs.State, tabs: List<DetailTab>): List<DetailTab> = tabs.filter {
            when (it) {
                CAST, CHARACTERS, STAFF -> page.people
                RELATIONS -> page.related
                SIMILAR -> page.similar
                else -> true
            }
        }

        /** The picked tab when it is still there, else the first one. */
        fun pick(picked: String?, available: List<DetailTab>): DetailTab? = available.firstOrNull { it.id == picked } ?: available.firstOrNull()
    }
}

/** r31 §9: five episodes first, then "Show more (total)" adds ten at a time. */
/** r36 B2 (#62-2): episode order on a title page, oldest first (watch order) or newest first. */
internal object EpisodeOrder {
    private const val PREFS = "yumix_episodes"
    private val _newestFirst = kotlinx.coroutines.flow.MutableStateFlow<Boolean?>(null)
    /** The saved choice (one for every title, like a browser's sort). */
    fun newestFirst(context: android.content.Context): kotlinx.coroutines.flow.StateFlow<Boolean?> {
        if (_newestFirst.value == null) _newestFirst.value = context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getBoolean("newest_first", false)
        return _newestFirst
    }
    fun setNewestFirst(context: android.content.Context, on: Boolean) {
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit().putBoolean("newest_first", on).apply()
        _newestFirst.value = on
    }
    fun <T> arrange(episodes: List<IndexedValue<T>>, newestFirst: Boolean): List<IndexedValue<T>> = if (newestFirst) episodes.asReversed() else episodes
    /** Place of the resume episode (index [resumeIndex] in watch order) in the shown order, or -1. */
    fun <T> placeOf(arranged: List<IndexedValue<T>>, resumeIndex: Int?): Int = arranged.indexOfFirst { it.index == resumeIndex }
    /** Up to here: every episode from the first in watch order to [index] (for "mark up to here"). */
    fun <T> upTo(episodes: List<IndexedValue<T>>, index: Int): List<IndexedValue<T>> = episodes.filter { it.index <= index }.sortedBy { it.index }
}

internal object EpisodeWindow {
    const val FIRST = 5
    const val STEP = 10
    fun shown(limit: Int, total: Int): Int = limit.coerceAtMost(total)
    fun more(limit: Int, total: Int): Int = (limit + STEP).coerceAtMost(total)
    fun hasMore(limit: Int, total: Int): Boolean = limit < total
}

@Composable
internal fun DetailTabLabel(t: DetailTab, trailers: Int): String = when (t) {
    DetailTab.EPISODES -> tr(R.string.ds_tab_audio_season, "Audio and Season")
    DetailTab.OVERVIEW -> tr(R.string.md_overview, "Overview")
    DetailTab.CHARACTERS -> tr(R.string.md_characters, "Characters")
    DetailTab.SIMILAR -> tr(R.string.md_more_like_this, "More like this")
    DetailTab.STAFF -> tr(R.string.md_staff, "Staff")
    DetailTab.DETAILS -> tr(R.string.details, "Details")
    DetailTab.RELATIONS -> tr(R.string.ds_relations, "Relations")
    DetailTab.CAST -> tr(R.string.cast, "Cast")
    DetailTab.PRODUCTION -> tr(R.string.dt_production, "Production")
    DetailTab.TRAILER -> if (trailers > 1) tr(R.string.trailers, "Trailers") else tr(R.string.trailer, "Trailer")
}

/** The tab strip: pills that scroll sideways on a narrow phone; the picked one is filled (TalkBack: "selected"). */
@Composable
internal fun DetailTabRow(tabs: List<DetailTab>, selected: DetailTab?, trailers: Int, onSelect: (DetailTab) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp).testTag("online_detail_tabs"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        tabs.forEach { t -> PillTab(DetailTabLabel(t, trailers), t == selected, "online_tab_${t.id}") { onSelect(t) } }
    }
}

/**
 * One pill tab (title page and watch page share it). r31c Q (item 7): with an [icon] it is a round icon-only tab
 * (the watch page's Like), 48 dp like the text pills and the three-dot More, so the row keeps one even gap.
 */
@Composable
internal fun PillTab(label: String, on: Boolean, tag: String, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, onClick: () -> Unit) {
    val p = LocalMtPalette.current
    val reduced = dev.asfakul.yumeiro.ui.components.reducedMotion()
    val bg by animateColorAsState(if (on) p.accent else p.glass, tween(if (reduced) 0 else 180), label = "pill_tab")
    val shape = if (icon != null) androidx.compose.foundation.shape.CircleShape else yuRound(18)
    Box(
        (if (icon != null) Modifier.size(PILL_TAB_HEIGHT) else Modifier.heightIn(min = PILL_TAB_HEIGHT)).clip(shape).background(bg)
            .border(1.dp, if (on) Color.Transparent else p.accent.copy(alpha = 0.22f), shape)
            .clickable(role = Role.Tab, onClickLabel = label, onClick = onClick).semantics { this.selected = on }
            .then(if (icon != null) Modifier else Modifier.padding(horizontal = 18.dp, vertical = 12.dp)).testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) Icon(icon, label, tint = if (on) p.onAccent else p.textPrimary, modifier = Modifier.size(20.dp))
        else Text(label, color = if (on) p.onAccent else p.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** r31c Q: every control in a tab row (text pill, icon tab, three-dot More) is this tall (also the tap size), one even 8 dp gap apart. */
internal val PILL_TAB_HEIGHT = 48.dp
internal val PILL_TAB_GAP = 8.dp

/** r31 §10: the tabs under the player. Details is the default; the three-dot More sits after them. */
internal enum class WatchTab(val id: String) {
    DETAILS("details"), SUBTITLES("subtitles"), RATE("rate");
    companion object {
        /** Rate only when the title can be rated (not live, not adult). */
        fun available(canRate: Boolean): List<WatchTab> = entries.filter { it != RATE || canRate }
        fun pick(saved: String?, canRate: Boolean): WatchTab = available(canRate).firstOrNull { it.id == saved } ?: DETAILS
    }
}

/** r31 §10: the watch page lists 12 episodes, then "Load more" adds 12; the playing one is always in view. */
internal object WatchEpisodeWindow {
    const val STEP = 12
    fun first(playing: Int): Int = ((playing / STEP) + 1) * STEP
    fun shown(limit: Int, total: Int): Int = limit.coerceAtMost(total)
    fun more(limit: Int, total: Int): Int = (limit + STEP).coerceAtMost(total)
    fun hasMore(limit: Int, total: Int): Boolean = limit < total
}

/**
 * A dropdown button (Season or Audio). r31c Q (item 8): a leading icon, the label over the current pick, a chevron
 * that turns while the menu is open and an accent ring; the menu marks the current pick with a tick.
 */
@Composable
internal fun DetailDropdown(
    label: String, current: String, options: List<String>, selectedIndex: Int, tag: String, modifier: Modifier = Modifier,
    optionTag: (Int) -> String = { "${tag}_option" }, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, onPick: (Int) -> Unit,
) {
    val p = LocalMtPalette.current
    var open by remember { mutableStateOf(false) }
    val reduced = dev.asfakul.yumeiro.ui.components.reducedMotion()
    // The chevron and the ring follow one state, so they move together.
    val t = androidx.compose.animation.core.updateTransition(open, label = "detail_dropdown")
    val turn by t.animateFloat({ tween(if (reduced) 0 else 200) }, label = "chevron") { if (it) 180f else 0f }
    val ring by t.animateColor({ tween(if (reduced) 0 else 200) }, label = "ring") { if (it) p.accent else p.accent.copy(alpha = 0.22f) }
    val shape = yuRound(16)
    Box(modifier) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = DROPDOWN_HEIGHT).clip(shape).background(p.glass).border(1.dp, ring, shape)
                .clickable(role = Role.DropdownList, onClickLabel = label) { open = true }
                .padding(start = 12.dp, end = 10.dp).testTag(tag),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Box(Modifier.size(30.dp).clip(androidx.compose.foundation.shape.CircleShape).background(p.accent.copy(alpha = 0.16f)).testTag("${tag}_icon"), contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = p.accent, modifier = Modifier.size(17.dp))
                }
                Spacer(Modifier.width(10.dp))
            }
            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                Text(label, color = p.textTertiary, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                Text(current, color = p.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(
                dev.asfakul.yumeiro.ui.icons.HugeIcons.ArrowDown01, null, tint = p.textSecondary,
                modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = turn },
            )
        }
        dev.asfakul.yumeiro.ui.components.YuMenu(open, onDismissRequest = { open = false }) {
            options.forEachIndexed { i, o ->
                val on = i == selectedIndex
                dev.asfakul.yumeiro.ui.components.YuMenuItem(
                    text = { Text(o, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, color = if (on) p.accent else p.textPrimary) },
                    trailingIcon = if (on) ({ Icon(dev.asfakul.yumeiro.ui.icons.HugeIcons.Tick02, null, tint = p.accent, modifier = Modifier.size(18.dp).testTag("${tag}_tick")) }) else null,
                    onClick = { open = false; onPick(i) },
                    modifier = Modifier.testTag(optionTag(i)).semantics { this.selected = on },
                )
            }
        }
    }
}

/** r31c Q: the Season / Audio buttons' height (one line of label over one of value, room to tap). */
internal val DROPDOWN_HEIGHT = 52.dp

/** What a relation is, in words ("Sequel", "Adaptation" …). */
@Composable
internal fun relationLabel(kind: String): String = when (kind) {
    "SEQUEL" -> tr(R.string.rel_sequel, "Sequel")
    "PREQUEL" -> tr(R.string.rel_prequel, "Prequel")
    "SIDE_STORY" -> tr(R.string.rel_side_story, "Side story")
    "SPIN_OFF" -> tr(R.string.rel_spin_off, "Spin-off")
    "ADAPTATION" -> tr(R.string.rel_adaptation, "Adaptation")
    "SOURCE" -> tr(R.string.rel_source, "Source")
    "ALTERNATIVE" -> tr(R.string.rel_alternative, "Alternative")
    "SUMMARY" -> tr(R.string.rel_summary, "Summary")
    "PARENT" -> tr(R.string.rel_parent, "Main story")
    else -> tr(R.string.rel_other, "Related")
}

/** The Relations tab: covers with what each one is to this title; a tap opens it in the installed sources. */
@Composable
internal fun RelationsRow(list: List<TitleRelations.Relation>, onOpen: ((dev.asfakul.yumeiro.intel.Discovery.Rec) -> Unit)?) {
    val p = LocalMtPalette.current
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("online_detail_relations"),
    ) {
        items(list, key = { it.rec.key }) { r ->
            Column(
                Modifier.width(112.dp).clip(yuRound(14)).clickable(enabled = onOpen != null) { onOpen?.invoke(r.rec) }
                    .semantics(mergeDescendants = true) {}.testTag("online_relation"),
            ) {
                Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(yuRound(14)).background(p.glass)) {
                    dev.asfakul.yumeiro.ui.components.LogoGlyph(dev.asfakul.yumeiro.ui.icons.HugeIcons.Image01, p.textTertiary, 112.dp, Modifier.align(Alignment.Center), fraction = 0.32f)
                    r.rec.cover?.let { coil.compose.AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                    Text(
                        relationLabel(r.kind), color = p.onAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                        modifier = Modifier.align(Alignment.TopStart).padding(6.dp).clip(yuRound(8)).background(p.accent).padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                Spacer(Modifier.size(6.dp))
                Text(r.rec.title, color = p.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 15.sp)
                val sub = listOfNotNull(r.format?.lowercase()?.replace('_', ' ')?.replaceFirstChar { it.uppercase() }, r.rec.year?.toString()).joinToString(" · ")
                if (sub.isNotEmpty()) Text(sub, color = p.textTertiary, fontSize = 11.sp, maxLines = 1)
            }
        }
    }
}
