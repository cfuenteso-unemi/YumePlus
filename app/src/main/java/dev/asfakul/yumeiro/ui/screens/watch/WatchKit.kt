/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.watch


import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.material.icons.filled.Add
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.MoreVert
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import dev.asfakul.yumeiro.ui.theme.yuRound

/**
 * Watch-page switches shared by Hues, YouTube and Stream (the moon-dial toggles):
 * Light (dim the page around the player), Auto Play (start new episodes / channels by themselves)
 * and Auto Next (next episode when one ends; next channel when a stream can't be opened).
 */
object WatchPrefs {
    private const val PREFS = "watch_prefs"
    private val _lightsOff = MutableStateFlow(false)
    val lightsOff: StateFlow<Boolean> = _lightsOff.asStateFlow()
    private val _autoPlay = MutableStateFlow(true)
    val autoPlay: StateFlow<Boolean> = _autoPlay.asStateFlow()
    private val _autoNext = MutableStateFlow(true)
    val autoNext: StateFlow<Boolean> = _autoNext.asStateFlow()
    @Volatile private var loaded = false

    fun init(context: Context) {
        dev.asfakul.yumeiro.online.AudioLanguages.init(context)
        if (loaded) return
        loaded = true
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _autoPlay.value = p.getBoolean("auto_play", true)
        _autoNext.value = p.getBoolean("auto_next", true)
    }

    /** Lights are a per-session thing, like on the web: they come back on next time. */
    fun setLightsOff(v: Boolean) { _lightsOff.value = v }
    fun setAutoPlay(context: Context, v: Boolean) { _autoPlay.value = v; put(context, "auto_play", v) }
    fun setAutoNext(context: Context, v: Boolean) { _autoNext.value = v; put(context, "auto_next", v) }

    private fun put(context: Context, key: String, v: Boolean) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(key, v).apply()
}

/** One server button in [WatchServerBox]. */
data class WatchServer(
    val label: String, val selected: Boolean, val tag: String,
    /** Round 12: quality · release · format · size · audio, shown under the name. */
    val detail: String? = null,
    /** Theatre recording (CAM / TS): the detail line is tinted as a warning. */
    val low: Boolean = false,
    /** r44 N6: the extension this source came from (null = the title's own extension, [WatchServerRow.origin]). */
    val extension: String? = null,
    /** 22-Dec item 34: every fact the source gives (badges + the "i" Source details sheet). */
    val details: dev.asfakul.yumeiro.online.SourceDetails.Details? = null,
    val onClick: () -> Unit,
)

/** Round 12: sources shown per group before "Show more" (long lists stay light on old phones). */
const val SERVER_PAGE = 10

/** Which groups start open: only the one that's playing (or the first when none is). Pure. */
fun openGroupIndex(rows: List<WatchServerRow>): Int =
    rows.indexOfFirst { r -> r.servers.any { it.selected } }.takeIf { it >= 0 } ?: 0

/** How many sources a group shows: a page, grown until the playing one is visible. Pure. */
fun visibleServerCount(total: Int, playingIndex: Int, pages: Int): Int =
    maxOf(SERVER_PAGE * pages.coerceAtLeast(1), if (playingIndex >= 0) playingIndex + 1 else 0).coerceAtMost(total)

/**
 * A group of servers (e.g. Sub / Dub for Hues, links / modes for streams).
 * Round 8: groups are collapsible. [startExpanded] null = automatic (open when it holds the
 * playing source or is short; long lists of other versions start folded).
 */
data class WatchServerRow(
    val label: String, val icon: ImageVector, val servers: List<WatchServer>, val startExpanded: Boolean? = null, val filterKey: String? = null,
    /**
     * Group actual sources by extension, with the origin first when present.
     */
    val origin: String? = null,

)

/** r44 N6: one extension's sources inside a group; [index] is the first source's place in the group. */
data class WatchExtensionSources(val name: String, val servers: List<WatchServer>, val isOrigin: Boolean)

/**
 * A group's actual sources by extension, with the origin first. Empty state is per lookup.
 */
fun extensionSources(servers: List<WatchServer>, origin: String): List<WatchExtensionSources> {
    val by = LinkedHashMap<String, MutableList<WatchServer>>()
    by[origin] = mutableListOf()
    servers.forEach { s -> by.getOrPut(s.extension?.takeIf { it.isNotBlank() } ?: origin) { mutableListOf() } += s }
    return by.filterValues { it.isNotEmpty() }.map { (n, l) -> WatchExtensionSources(n, l, n == origin) }
}

/** Round 9: one audio-language filter chip ("Original · Sub 4", "English 3"). */
data class AudioFilterOption(val key: String, val label: String, val count: Int)

/** Round 8: how many server chips a group may show before it starts folded. */
const val SERVER_GROUP_FOLD_AT = 8

/**
 * Sub / Dub split of a version's links, now per language (Round 9): "Sub", "Dub · English",
 * "Dub · Hindi"… Reading of link text lives in [dev.asfakul.yumeiro.online.AudioLanguages].
 */
object AudioSplit {
    enum class Kind(val label: String) { SUB("Sub"), DUB("Dub") }
    private val AL = dev.asfakul.yumeiro.online.AudioLanguages

    private fun Kind?.of(k: dev.asfakul.yumeiro.online.AudioLanguages.Kind?): Kind? = when (k) { null -> null; dev.asfakul.yumeiro.online.AudioLanguages.Kind.SUB -> Kind.SUB; dev.asfakul.yumeiro.online.AudioLanguages.Kind.DUB -> Kind.DUB }

    /** What [text] says explicitly, or null when it doesn't say. */
    fun explicit(text: String): Kind? = null.of(AL.classify(text).kind)
    /** Kind of one link: its own name / source first, then the version it came from. */
    fun of(linkText: String, version: String): Kind? = null.of(AL.classify(linkText, version).kind)

    /**
     * Label for a group of [kind] links inside [version]: the version itself when it already says
     * so ("Sub", "English Dub"), "Sub" / "Dub" for the generic "Sources", else "Version · Dub".
     */
    fun label(version: String, kind: Kind?): String = when {
        kind == null -> version
        explicit(version) == kind -> version
        version.isBlank() || version.equals("Sources", true) || explicit(version) != null -> kind.label
        else -> "$version · ${kind.label}"
    }

    /** One group of links (indices into the link list). [key] is the language filter key. */
    data class Group(val kind: Kind?, val language: String?, val key: String, val label: String, val indices: List<Int>)

    /**
     * Groups [texts] (one per link: name + source) of [version]. Sub first, then each dub
     * language (most sources first; [preferred] first of all), unlabelled dubs, then the rest.
     * One group only when the links don't say anything different.
     */
    fun groups(
        texts: List<String>, version: String, preferred: String? = null, onlyVersion: Boolean = true,
        unknown: Set<Int> = emptySet(), audioVersions: List<String>? = null,
    ): List<Group> {
        val audio = texts.mapIndexed { i, text ->
            AL.classify(text, audioVersions?.get(i) ?: if (i in unknown) "" else version)
        }
        val byKey = texts.indices.groupBy { AL.filterKey(audio[it]) }
        if (byKey.size <= 1) {
            val key = byKey.keys.firstOrNull().orEmpty()
            val a = audio.firstOrNull()
            val kind = null.of(a?.kind)
            val base = when {
                key == "" || key == AL.LATINO || key == AL.CASTELLANO -> AL.keyLabel(key)
                key == AL.ORIG && onlyVersion -> AL.keyLabel(key)
                kind == Kind.DUB && a?.language != null -> "${label(version, kind)} · ${AL.displayName(a.language)}"

                else -> label(version.ifBlank { tr(R.string.as_sources, "Sources") }, kind)
            }
            return listOf(Group(kind, a?.language, key, base, texts.indices.toList()))
        }
        val order = byKey.keys.sortedWith(
            compareBy<String> { k -> when (k) { AL.ORIG -> 0; preferred -> 1; "" -> 4; AL.DUB_OTHER -> 3; else -> 2 } }
                .thenByDescending { byKey[it]!!.size }.thenBy { it },
        )
        return order.map { k ->
            val idx = byKey.getValue(k)
            when (k) {
                AL.ORIG -> Group(Kind.SUB, null, k, AL.keyLabel(k), idx)
                AL.LATINO, AL.CASTELLANO -> Group(Kind.DUB, k, k, AL.keyLabel(k), idx)
                AL.DUB_OTHER -> Group(Kind.DUB, null, k, tr(R.string.dub_other, "Dub · other"), idx)
                "" -> Group(null, null, k, AL.keyLabel(k), idx)
                else -> Group(Kind.DUB, k, k, tr(R.string.dub, "Dub · %1\$s", AL.displayName(k)), idx)
            }
        }
    }
}

/**
 * r31 §10: Dim, Autoplay, Auto-advance, Skip intros and the previous / next buttons left the bar under the
 * player and live in one three-dot menu: four switches, then Previous / Next, then any [extra] items
 * (Cast, Download …). The switches keep the menu open so several can be set in one go; Dim, Previous and
 * Next close it (the page changes under it).
 */
@Composable
fun WatchMoreMenu(
    onPrevious: (() -> Unit)?,
    onNext: (() -> Unit)?,
    modifier: Modifier = Modifier,
    tag: String = "watch_more",
    menuTag: String = "watch_more_menu",
    nextLabel: String = tr(R.string.next, "Next"),
    previousLabel: String = tr(R.string.previous, "Previous"),
    autoNextLabel: String = tr(R.string.watch_auto_advance, "Auto-advance"),
    autoSkip: Boolean? = null,
    onAutoSkip: (Boolean) -> Unit = {},
    /** r32 item 20: the button that opens the menu (the action bar's More segment); null = the round 48 dp button. */
    button: (@Composable (open: () -> Unit) -> Unit)? = null,
    extra: @Composable (close: () -> Unit) -> Unit = {},
) {
    val context = LocalContext.current
    remember { WatchPrefs.init(context); true }
    val lightsOff by WatchPrefs.lightsOff.collectAsState()
    val autoPlay by WatchPrefs.autoPlay.collectAsState()
    val autoNext by WatchPrefs.autoNext.collectAsState()
    val p = LocalMtPalette.current
    var open by remember { mutableStateOf(false) }
    val close = { open = false }
    Box(modifier) {
        if (button != null) button { open = true } else Box(
            // r31c Q: as tall as the pill tabs beside it (PILL_TAB_HEIGHT), so its gap matches the gap between them.
            Modifier.size(48.dp).clip(CircleShape).background(p.glass).border(1.dp, p.accent.copy(alpha = 0.22f), CircleShape)
                .clickable(onClickLabel = tr(R.string.more, "More")) { open = true }.testTag(tag),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Default.MoreVert, tr(R.string.more, "More"), tint = p.textPrimary, modifier = Modifier.size(22.dp)) }
        dev.asfakul.yumeiro.ui.components.YuMenu(expanded = open, onDismissRequest = close, modifier = Modifier.testTag(menuTag)) {
            MenuSwitch(Icons.Default.DarkMode, tr(R.string.watch_dim, "Dim"), lightsOff, "watch_light") { open = false; WatchPrefs.setLightsOff(!lightsOff) }
            MenuSwitch(Icons.Default.PlayCircle, tr(R.string.watch_autoplay, "Autoplay"), autoPlay, "watch_autoplay") { WatchPrefs.setAutoPlay(context, !autoPlay) }
            MenuSwitch(Icons.Default.SkipNext, autoNextLabel, autoNext, "watch_autonext") { WatchPrefs.setAutoNext(context, !autoNext) }
            if (autoSkip != null) MenuSwitch(Icons.Default.FastForward, tr(R.string.skip_intros, "Skip intros"), autoSkip, "watch_autoskip") { onAutoSkip(!autoSkip) }
            androidx.compose.material3.HorizontalDivider(Modifier.padding(vertical = 4.dp), color = p.textTertiary.copy(alpha = 0.2f))
            dev.asfakul.yumeiro.ui.components.YuMenuItem(
                text = { Text(previousLabel) }, leadingIcon = { Icon(Icons.Default.SkipPrevious, null) }, enabled = onPrevious != null,
                onClick = { open = false; onPrevious?.invoke() }, modifier = Modifier.testTag("watch_prev"),
            )
            dev.asfakul.yumeiro.ui.components.YuMenuItem(
                text = { Text(nextLabel) }, leadingIcon = { Icon(Icons.Default.SkipNext, null) }, enabled = onNext != null,
                onClick = { open = false; onNext?.invoke() }, modifier = Modifier.testTag("watch_next"),
            )
            extra(close)
        }
    }
}

@Composable
private fun MenuSwitch(icon: ImageVector, label: String, on: Boolean, tag: String, onClick: () -> Unit) {
    val p = LocalMtPalette.current
    val state = if (on) tr(R.string.on, "On") else tr(R.string.off, "Off")
    dev.asfakul.yumeiro.ui.components.YuMenuItem(
        text = { Text(label) },
        leadingIcon = { Icon(icon, null, tint = if (on) p.accent else p.textSecondary) },
        trailingIcon = {
            androidx.compose.material3.Switch(
                checked = on, onCheckedChange = null, modifier = Modifier.padding(start = 12.dp),
                colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = p.accent, checkedThumbColor = p.onAccent),
            )
        },
        onClick = onClick,
        modifier = Modifier.testTag(tag).semantics { selected = on; stateDescription = state },
    )
}

/**
 * Yumeiro "source card": a moon-bar header ("✦ 再生中 · NOW PLAYING", the title and a short tip)
 * followed by one row of capsule sources per group (sub / dub, links / modes).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WatchServerBox(
    watching: String, hint: String, rows: List<WatchServerRow>, modifier: Modifier = Modifier,
    audioOptions: List<AudioFilterOption> = emptyList(), audioSelected: String? = null, onAudioSelect: (String?) -> Unit = {},
    /** Round 13: sources not shown yet (10 at a time). 0 = no "Load more" button. */
    moreSources: Int = 0, onLoadMore: () -> Unit = {},
    /** r37 item 24: other extensions' sources waiting behind "Show similar sources". 0 = no button. */
    similarSources: Int = 0, onShowSimilar: () -> Unit = {},
    sourceStatus: (@Composable () -> Unit)? = null,
) {
    val p = LocalMtPalette.current
    val brush = dev.asfakul.yumeiro.ui.theme.rememberSignatureBrush()
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .clip(yuRound(24))
            .background(Brush.linearGradient(listOf(dev.asfakul.yumeiro.ui.theme.PageInk.copy(alpha = 0.06f), p.accent2.copy(alpha = 0.06f))))
            .border(1.dp, dev.asfakul.yumeiro.ui.theme.PageInk.copy(alpha = 0.07f), yuRound(24))
            .testTag("watch_server_box"),
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 10.dp)) {
            Box(Modifier.width(3.dp).height(44.dp).clip(CircleShape).background(brush))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.now_playing), color = p.accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                Text(watching, color = dev.asfakul.yumeiro.ui.theme.PageInk, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(3.dp))
                Text(hint, color = dev.asfakul.yumeiro.ui.theme.PageInk.copy(alpha = 0.55f), fontSize = 11.sp, lineHeight = 15.sp)
            }
        }
        sourceStatus?.invoke()
        if (audioOptions.size > 1) AudioFilterRow(audioOptions, audioSelected, onAudioSelect, Modifier.padding(bottom = 6.dp))
        val active = audioSelected?.takeIf { sel -> audioOptions.any { it.key == sel } }
        val shownRows = rows.filter { it.servers.isNotEmpty() && (active == null || it.filterKey == null || it.filterKey == active) }
        val openAt = openGroupIndex(shownRows)
        shownRows.forEachIndexed { i, row ->
            ServerGroup(row, single = shownRows.size == 1, brush = brush, initiallyOpen = i == openAt)
        }
        if (moreSources > 0) LoadMoreSources(moreSources, p.accent, dev.asfakul.yumeiro.ui.theme.PageInk, onLoadMore, Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp))
        if (similarSources > 0) ShowSimilarSources(similarSources, p.accent, dev.asfakul.yumeiro.ui.theme.PageInk, onShowSimilar, Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp))
    }
}

/**
 * r37 item 24: under the sources of a title opened from one extension ("Show videos from"), once that extension has
 * answered: the same title's sources from the other installed extensions, on request.
 */
@Composable
fun ShowSimilarSources(count: Int, accent: Color, ink: Color, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp).clip(yuRound(14))
            .border(1.dp, ink.copy(alpha = 0.12f), yuRound(14))
            .clickable(onClickLabel = tr(R.string.show_similar_sources, "Show similar sources (%1\$d)", count)) { onClick() }
            .padding(horizontal = 14.dp, vertical = 10.dp).testTag("sources_show_similar"),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Default.Add, null, tint = accent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(tr(R.string.show_similar_sources, "Show similar sources (%1\$d)", count), color = accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Round 13: one "Load more" button under the source list; each tap shows 10 more. */
@Composable
fun LoadMoreSources(more: Int, accent: Color, ink: Color, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp).clip(yuRound(14))
            .border(1.dp, ink.copy(alpha = 0.12f), yuRound(14))
            .clickable(onClickLabel = "Load more sources") { onClick() }.padding(horizontal = 14.dp, vertical = 10.dp).testTag("sources_load_more"),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Default.ExpandMore, null, tint = accent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.load_more_of, minOf(more, SERVER_PAGE), more), color = accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

/**
 * Round 9: "Find by language" — a row of audio chips over the sources. Picking one filters the
 * groups and is remembered, so the next title starts on that language when it has it.
 */
@Composable
fun AudioFilterRow(options: List<AudioFilterOption>, selected: String?, onSelect: (String?) -> Unit, modifier: Modifier = Modifier, onDark: Boolean = false) {
    val p = LocalMtPalette.current
    val ink = if (onDark) Color.White else dev.asfakul.yumeiro.ui.theme.PageInk
    val active = selected?.takeIf { sel -> options.any { it.key == sel } }
    Column(modifier.fillMaxWidth().testTag("watch_audio_filter")) {
        Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Translate, null, tint = p.accent, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.audio_language), color = ink.copy(alpha = 0.72f), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
            Spacer(Modifier.weight(1f))
            if (active != null) Text(stringResource(R.string.remembered), color = p.accent, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val chip: @Composable (String?, String, Int?, ImageVector?) -> Unit = { key, label, count, icon ->
                val sel = key == active
                Row(
                    Modifier.heightIn(min = 34.dp).clip(CircleShape)
                        .background(if (sel) p.accent else ink.copy(alpha = 0.06f))
                        .border(1.dp, if (sel) p.accent else ink.copy(alpha = 0.12f), CircleShape)
                        .clickable(onClickLabel = tr(R.string.show_sources, "Show %1\$s sources", label)) { onSelect(if (sel) null else key) }
                        .semantics { this.selected = sel }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("watch_audio_" + (key ?: "all")),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (icon != null) { Icon(icon, null, tint = if (sel) p.onAccent else p.accent, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(5.dp)) }
                    Text(label, color = if (sel) p.onAccent else ink.copy(alpha = 0.88f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    if (count != null) { Spacer(Modifier.width(5.dp)); Text("$count", color = if (sel) p.onAccent.copy(alpha = 0.8f) else ink.copy(alpha = 0.5f), fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                }
            }
            chip(null, tr(R.string.all, "All"), options.sumOf { it.count }, null)
            options.forEach { o ->
                chip(o.key, o.label, o.count, when (o.key) { dev.asfakul.yumeiro.online.AudioLanguages.ORIG -> Icons.Default.ClosedCaption; "" -> null; else -> Icons.Default.Mic })
            }
        }
    }
}

/**
 * Round 8: one tap-to-expand group of sources. The header (icon, name, count, chevron) toggles
 * it; while folded it still names the playing source so nothing is hidden by surprise.
 */
@Composable
private fun ServerGroup(row: WatchServerRow, single: Boolean, brush: Brush, initiallyOpen: Boolean) {
    val p = LocalMtPalette.current
    val ink = dev.asfakul.yumeiro.ui.theme.PageInk
    val playingIndex = row.servers.indexOfFirst { it.selected }
    val playing = row.servers.getOrNull(playingIndex)
    // Round 12: only the playing group opens by itself; the rest stay folded until tapped.
    var open by androidx.compose.runtime.saveable.rememberSaveable(row.label) { mutableStateOf(row.startExpanded ?: (single || initiallyOpen)) }
    val reduced = dev.asfakul.yumeiro.ui.components.reducedMotion()
    val turn by androidx.compose.animation.core.animateFloatAsState(if (open) 180f else 0f, androidx.compose.animation.core.tween(if (reduced) 0 else 220), label = "serverChevron")
    Column(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 8.dp).testTag("watch_server_group")) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(yuRound(14))
                .clickable(onClickLabel = if (open) tr(R.string.hide_sources, "Hide %1\$s sources", row.label) else tr(R.string.show_sources, "Show %1\$s sources", row.label)) { open = !open }
                .semantics { stateDescription = if (open) tr(R.string.expanded, "Expanded") else tr(R.string.collapsed, "Collapsed") }
                .padding(horizontal = 6.dp, vertical = 6.dp)
                .testTag("watch_server_group_header"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(row.icon, null, tint = p.accent, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(row.label, color = ink.copy(alpha = 0.88f), fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val count = row.servers.size
                val meta = if (!open && playing != null) "Reproduciendo ${playing.label} · ${sourceCount(count)}"
                    else sourceCount(count)
                Text(meta, color = ink.copy(alpha = 0.5f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Default.ExpandMore, null, tint = ink.copy(alpha = 0.6f), modifier = Modifier.size(22.dp).graphicsLayer { rotationZ = turn })
        }
        AnimatedVisibility(
            visible = open,
            enter = androidx.compose.animation.expandVertically(androidx.compose.animation.core.tween(if (reduced) 0 else 260)) + fadeIn(androidx.compose.animation.core.tween(if (reduced) 0 else 200, delayMillis = if (reduced) 0 else 60)),
            exit = androidx.compose.animation.shrinkVertically(androidx.compose.animation.core.tween(if (reduced) 0 else 200)) + fadeOut(androidx.compose.animation.core.tween(if (reduced) 0 else 120)),
        ) {
            if (row.origin != null) {
                // r44 N6: Dub / Sub → the extension (its own dropdown) → its sources.
                val exts = remember(row.servers, row.origin) { extensionSources(row.servers, row.origin) }
                Column(Modifier.padding(start = 4.dp, end = 4.dp, top = 2.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val openExt = exts.indexOfFirst { e -> e.servers.any { it.selected } }.takeIf { it >= 0 } ?: 0
                    exts.forEachIndexed { i, e ->
                        androidx.compose.runtime.key(e.name) {
                            ExtensionSourceGroup(row.label, e, brush, initiallyOpen = i == openExt)
                        }
                    }
                }
            } else {
                Column(Modifier.padding(start = 4.dp, end = 4.dp, top = 2.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ServerTiles(row.servers, row.label, brush)
                }
            }
        }
    }
}

/** A page of sources with "Show more" (the playing one always in view). */
@Composable
private fun ServerTiles(servers: List<WatchServer>, key: String, brush: Brush) {
    val p = LocalMtPalette.current
    val ink = dev.asfakul.yumeiro.ui.theme.PageInk
    var pages by androidx.compose.runtime.saveable.rememberSaveable(key) { mutableIntStateOf(1) }
    val shown = visibleServerCount(servers.size, servers.indexOfFirst { it.selected }, pages)
    servers.take(shown).forEach { s -> ServerTile(s, brush) }
    val more = servers.size - shown
    if (more > 0) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(yuRound(14))
                .border(1.dp, ink.copy(alpha = 0.10f), yuRound(14))
                .clickable { pages++ }.padding(horizontal = 14.dp, vertical = 10.dp).testTag("watch_server_more"),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Default.ExpandMore, null, tint = p.accent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (more > SERVER_PAGE) tr(R.string.l_show_more_of, "Show %1\$d more of %2\$d", minOf(more, SERVER_PAGE), more) else tr(R.string.l_show_more, "Show %1\$d more", more), color = p.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

private fun sourceCount(count: Int) = if (count == 1) "1 fuente" else "$count fuentes"

/** One retry action for the whole lookup, independent of language and pagination. */
@Composable
internal fun OriginRetryCard(name: String, pending: Boolean, searching: Boolean, onSearch: () -> Unit) {
    ExtensionSourceGroup("origin", WatchExtensionSources(name, emptyList(), true),
        dev.asfakul.yumeiro.ui.theme.rememberSignatureBrush(), initiallyOpen = false,
        onSearch = onSearch, searching = searching, pending = pending)
}

@Composable
private fun ExtensionSourceGroup(group: String, e: WatchExtensionSources, brush: Brush, initiallyOpen: Boolean, onSearch: (() -> Unit)? = null, searching: Boolean = false, pending: Boolean = false) {
    val p = LocalMtPalette.current
    val ink = dev.asfakul.yumeiro.ui.theme.PageInk
    val playing = e.servers.any { it.selected }
    var open by androidx.compose.runtime.saveable.rememberSaveable(group, e.name) { mutableStateOf(initiallyOpen) }
    val reduced = dev.asfakul.yumeiro.ui.components.reducedMotion()
    val turn by androidx.compose.animation.core.animateFloatAsState(if (open) 180f else 0f, androidx.compose.animation.core.tween(if (reduced) 0 else 220), label = "extChevron")
    val shape = yuRound(14)
    val expandable = e.servers.isNotEmpty()
    val playingText = tr(R.string.playing, "Playing")
    Column(
        Modifier.fillMaxWidth().clip(shape)
            .background(if (playing) p.accent.copy(alpha = 0.10f) else ink.copy(alpha = 0.03f))
            .border(1.dp, if (playing) p.accent.copy(alpha = 0.55f) else ink.copy(alpha = 0.08f), shape)
            .testTag(if (e.isOrigin) "watch_ext_group_origin" else "watch_ext_group"),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .then(if (expandable) Modifier.clickable(onClickLabel = if (open) tr(R.string.hide_sources, "Hide %1\$s sources", e.name) else tr(R.string.show_sources, "Show %1\$s sources", e.name)) { open = !open } else Modifier)
                .semantics {
                    if (expandable) stateDescription = listOfNotNull(playingText.takeIf { playing }, if (open) tr(R.string.expanded, "Expanded") else tr(R.string.collapsed, "Collapsed")).joinToString(", ")
                    else if (playing) stateDescription = playingText
                }
                .padding(horizontal = 10.dp, vertical = 6.dp)
                .testTag("watch_ext_header"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(if (playing) Icons.Default.PlayArrow else Icons.Default.PlayCircleOutline, null, tint = if (playing) p.accent else ink.copy(alpha = 0.5f), modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(e.name, color = if (playing) p.accent else ink.copy(alpha = 0.88f), fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("watch_ext_name"))
                val n = e.servers.size
                // 22-Dec item 79: the repository the extension came from, on the same line (one line, cut short).
                val repo = androidx.compose.runtime.remember(e.name) { dev.asfakul.yumeiro.online.ExtensionLabels.repoOfName(e.name) }
                Text(
                    when {
                        n > 0 -> sourceCount(n)
                        searching -> "Reintentando"
                        pending -> "Buscando..."
                        else -> "Sin fuentes"
                    },
                    color = ink.copy(alpha = 0.5f), fontSize = 11.sp, maxLines = 1,
                )
            }
            if (expandable) Icon(Icons.Default.ExpandMore, null, tint = ink.copy(alpha = 0.6f), modifier = Modifier.size(22.dp).graphicsLayer { rotationZ = turn })
            else if (onSearch != null) {
                if (searching) {
                    androidx.compose.material3.CircularProgressIndicator(Modifier.size(18.dp), color = p.accent, strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Buscando...", color = p.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                } else {
                    Row(
                        Modifier.clip(yuRound(12)).border(1.dp, p.accent.copy(alpha = 0.5f), yuRound(12)).clickable(onClick = onSearch)
                            .padding(horizontal = 10.dp, vertical = 6.dp).testTag("watch_ext_search_again"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Default.Refresh, null, tint = p.accent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Buscar de nuevo", color = p.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        AnimatedVisibility(
            visible = open && expandable,
            enter = androidx.compose.animation.expandVertically(androidx.compose.animation.core.tween(if (reduced) 0 else 240)) + fadeIn(androidx.compose.animation.core.tween(if (reduced) 0 else 180, delayMillis = if (reduced) 0 else 50)),
            exit = androidx.compose.animation.shrinkVertically(androidx.compose.animation.core.tween(if (reduced) 0 else 180)) + fadeOut(androidx.compose.animation.core.tween(if (reduced) 0 else 110)),
        ) {
            Column(Modifier.padding(start = 6.dp, end = 6.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ServerTiles(e.servers, group + "|" + e.name, brush)
            }
        }
    }
}

/** One source: its name with quality, format, size and audio underneath. */
@Composable
private fun ServerTile(s: WatchServer, brush: Brush) {
    val p = LocalMtPalette.current
    val ink = dev.asfakul.yumeiro.ui.theme.PageInk
    val shape = yuRound(14)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(shape)
            .then(if (s.selected) Modifier.background(brush) else Modifier.background(ink.copy(alpha = 0.05f)).border(1.dp, ink.copy(alpha = 0.09f), shape))
            .clickable(enabled = !s.selected, onClick = s.onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .semantics { if (s.selected) stateDescription = tr(R.string.playing, "Playing") }
            .testTag(s.tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (s.selected) Icons.Default.PlayArrow else Icons.Default.PlayCircleOutline, null,
            tint = if (s.selected) p.onAccent else ink.copy(alpha = 0.5f), modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        ServerTileText(s, Modifier.weight(1f))
        ServerTileInfo(s)
    }
}

@Composable
private fun ServerTileText(s: WatchServer, modifier: Modifier) {
    val p = LocalMtPalette.current
    val ink = dev.asfakul.yumeiro.ui.theme.PageInk
    Column(modifier) {
        Text(s.label, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (s.selected) p.onAccent else ink.copy(alpha = 0.9f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        val ds = s.details
        if (ds != null) {
            val q by dev.asfakul.yumeiro.online.StreamPrefs.streamBadges.collectAsState()
            dev.asfakul.yumeiro.ui.screens.online.SourceBadgeRow(ds, if (s.selected) p.onAccent else ink.copy(alpha = 0.75f), if (s.selected) p.onAccent else p.accent, showQuality = q)
        }
        (if (ds != null) dev.asfakul.yumeiro.online.SourceDetails.extraLine(ds) else s.detail)?.takeIf { it.isNotBlank() }?.let { d ->
            Text(d, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 11.sp,
                color = when { s.selected -> p.onAccent.copy(alpha = 0.85f); s.low -> dev.asfakul.yumeiro.ui.theme.WarnTone; else -> ink.copy(alpha = 0.55f) },
                modifier = Modifier.testTag("${s.tag}_detail"))
        }
    }
}

@Composable
private fun ServerTileInfo(s: WatchServer) {
    val p = LocalMtPalette.current
    val ink = dev.asfakul.yumeiro.ui.theme.PageInk
    s.details?.let { ds ->
        var info by remember { mutableStateOf(false) }
        dev.asfakul.yumeiro.ui.screens.online.SourceInfoButton(if (s.selected) p.onAccent else ink.copy(alpha = 0.6f)) { info = true }
        if (info) dev.asfakul.yumeiro.ui.screens.online.SourceDetailsSheet(ds, onDismiss = { info = false }, onPlay = if (s.selected) null else s.onClick)
    }
}

/**
 * Yumeiro episode board: a kanji overline, range capsules (1–100 …), a number finder and a grid
 * of rounded tiles. The playing tile wears the signature gradient; watched ones get a small moon dot.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WatchNumberGrid(
    title: String,
    count: Int,
    current: Int,
    numberOf: (Int) -> Int,
    onPick: (Int) -> Unit,
    watched: (Int) -> Boolean = { false },
    searchHint: String = tr(R.string.jump_to, "Jump to #"),
) {
    val p = LocalMtPalette.current
    val gridBrush = dev.asfakul.yumeiro.ui.theme.rememberSignatureBrush()
    val rangeSize = 100
    val ranges = (count + rangeSize - 1) / rangeSize
    var range by remember(count, current) { mutableIntStateOf((current.coerceAtLeast(0) / rangeSize).coerceIn(0, (ranges - 1).coerceAtLeast(0))) }
    var query by remember { mutableStateOf("") }
    val hit = query.toIntOrNull()?.let { n -> (0 until count).firstOrNull { numberOf(it) == n } }
    if (hit != null && hit / rangeSize != range) range = hit / rangeSize
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).testTag("watch_number_grid")) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.episodes), color = p.accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                Text(title, color = dev.asfakul.yumeiro.ui.theme.PageInk, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
            Row(
                Modifier.widthIn(max = 150.dp).clip(yuRound(10)).background(dev.asfakul.yumeiro.ui.theme.PageInk.copy(alpha = 0.07f)).padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.Search, null, tint = dev.asfakul.yumeiro.ui.theme.PageInk.copy(alpha = 0.5f), modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(6.dp))
                Box {
                    if (query.isEmpty()) Text(searchHint, color = dev.asfakul.yumeiro.ui.theme.PageInk.copy(alpha = 0.4f), fontSize = 12.sp, maxLines = 1)
                    BasicTextField(
                        value = query, onValueChange = { v -> query = v.filter(Char::isDigit).take(5) }, singleLine = true,
                        textStyle = TextStyle(color = dev.asfakul.yumeiro.ui.theme.PageInk, fontSize = 12.sp),
                        cursorBrush = SolidColor(p.accent),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.width(96.dp).testTag("watch_grid_search"),
                    )
                }
            }
        }
        if (ranges > 1) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(ranges) { r ->
                    val from = numberOf(r * rangeSize)
                    val to = numberOf(minOf(count - 1, r * rangeSize + rangeSize - 1))
                    val sel = r == range
                    Text(
                        "$from–$to", fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                        color = if (sel) p.onAccent else dev.asfakul.yumeiro.ui.theme.PageInk.copy(alpha = 0.8f),
                        modifier = Modifier.clip(CircleShape).background(if (sel) p.accent else dev.asfakul.yumeiro.ui.theme.PageInk.copy(alpha = 0.06f)).border(1.dp, if (sel) p.accent else dev.asfakul.yumeiro.ui.theme.PageInk.copy(alpha = 0.10f), CircleShape)
                            .clickable { range = r }.padding(horizontal = 12.dp, vertical = 6.dp).testTag("watch_grid_range"),
                    )
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            val gap = 6.dp
            val cols = ((maxWidth + gap) / (56.dp + gap)).toInt().coerceAtLeast(5)
            // Half a dp of slack so float rounding never wraps the last tile of a row.
            val tile = (maxWidth - gap * (cols - 1)) / cols - 0.5.dp
            FlowRow(horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap)) {
                val start = range * rangeSize
                for (i in start until minOf(count, start + rangeSize)) {
                    val isCurrent = i == current
                    val isHit = i == hit
                    val seen = watched(i)
                    Box(
                        Modifier
                            .size(tile, 42.dp)
                            .clip(yuRound(14))
                            .then(if (isCurrent) Modifier.background(gridBrush) else Modifier.background(if (seen) dev.asfakul.yumeiro.ui.theme.PageInk.copy(alpha = 0.03f) else dev.asfakul.yumeiro.ui.theme.PageInk.copy(alpha = 0.07f)))
                            .then(if (isHit && !isCurrent) Modifier.border(1.5.dp, p.accent, yuRound(14)) else Modifier)
                            .clickable(enabled = !isCurrent) { onPick(i) }
                            .testTag("watch_grid_tile"),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isCurrent) Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.PlayArrow, stringResource(R.string.now_playing), tint = p.onAccent, modifier = Modifier.size(14.dp))
                            Text("${numberOf(i)}", color = p.onAccent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        } else {
                            Text(
                                "${numberOf(i)}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                color = if (seen) dev.asfakul.yumeiro.ui.theme.PageInk.copy(alpha = 0.4f) else dev.asfakul.yumeiro.ui.theme.PageInk.copy(alpha = 0.9f),
                            )
                            if (seen) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 5.dp).size(4.dp).clip(CircleShape).background(p.accent.copy(alpha = 0.7f)))
                        }
                    }
                }
            }
        }
    }
}

/** Search box used by the channel list (Stream watch page). */
@Composable
fun WatchSearchField(
    query: String, onQuery: (String) -> Unit, hint: String, tag: String, modifier: Modifier = Modifier, fieldModifier: Modifier = Modifier,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Default.Search,
    keyboardType: androidx.compose.ui.text.input.KeyboardType = androidx.compose.ui.text.input.KeyboardType.Text,
    onDone: (() -> Unit)? = null,
) {
    val p = LocalMtPalette.current
    Row(
        modifier.clip(yuRound(12)).background(dev.asfakul.yumeiro.ui.theme.PageInk.copy(alpha = 0.07f)).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(leadingIcon, null, tint = dev.asfakul.yumeiro.ui.theme.PageInk.copy(alpha = 0.5f), modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) Text(hint, color = dev.asfakul.yumeiro.ui.theme.PageInk.copy(alpha = 0.4f), fontSize = 13.sp, maxLines = 1)
            // FINAL-39 (run 44666813073, tv-api34): a sheet window on TV puts the first focus on its first
            // focusable, this field, and focus alone opened the full-screen TV keyboard over the sheet the
            // moment it opened (ImeTracker onShown with no key pressed); Back then only closed the keyboard.
            // On TV the keyboard opens when OK / Enter is pressed on the field (or on a tap); phones keep
            // the old field and open it on focus. KeyboardOptions.showKeyboardOnFocus is honoured only by
            // the TextFieldState BasicTextField (the value/onValueChange overload ignores it), so the TV
            // branch uses that one and mirrors its text into [query]. ADR-051.
            val textStyle = TextStyle(color = dev.asfakul.yumeiro.ui.theme.PageInk, fontSize = 13.sp)
            if (dev.asfakul.yumeiro.ui.tv.LocalTvMode.current) {
                val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
                val state = androidx.compose.foundation.text.input.rememberTextFieldState(query)
                val latest = androidx.compose.runtime.rememberUpdatedState(onQuery)
                val latestQuery = androidx.compose.runtime.rememberUpdatedState(query)
                androidx.compose.runtime.LaunchedEffect(state) {
                    androidx.compose.runtime.snapshotFlow { state.text.toString() }.collect { t -> if (t != latestQuery.value) latest.value(t) }
                }
                androidx.compose.runtime.LaunchedEffect(query) {
                    if (state.text.toString() != query) state.edit { replace(0, length, query) }
                }
                BasicTextField(
                    state = state, lineLimits = androidx.compose.foundation.text.input.TextFieldLineLimits.SingleLine,
                    textStyle = textStyle, cursorBrush = SolidColor(p.accent),
                    keyboardOptions = KeyboardOptions(showKeyboardOnFocus = false, keyboardType = keyboardType,
                        imeAction = if (onDone != null) androidx.compose.ui.text.input.ImeAction.Done else androidx.compose.ui.text.input.ImeAction.Default),
                    onKeyboardAction = if (onDone != null) ({ onDone() }) else null,
                    modifier = Modifier.fillMaxWidth().then(fieldModifier)
                        .onPreviewKeyEvent { e ->
                            val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                            if (ok && e.type == KeyEventType.KeyUp) keyboard?.show()
                            ok
                        }
                        .testTag(tag),
                )
            } else {
                BasicTextField(
                    value = query, onValueChange = onQuery, singleLine = true,
                    textStyle = textStyle, cursorBrush = SolidColor(p.accent),
                    keyboardOptions = KeyboardOptions(keyboardType = keyboardType,
                        imeAction = if (onDone != null) androidx.compose.ui.text.input.ImeAction.Done else androidx.compose.ui.text.input.ImeAction.Default),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { onDone?.invoke() }),
                    modifier = Modifier.fillMaxWidth().then(fieldModifier).testTag(tag),
                )
            }
        }
    }
}

/**
 * "Dim": a night veil over everything under the player (the player stays bright). Tap to lift it.
 */
@Composable
fun BoxScope.WatchLightsOverlay() {
    val off by WatchPrefs.lightsOff.collectAsState()
    AnimatedVisibility(off, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.matchParentSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.92f))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { WatchPrefs.setLightsOff(false) }
                .testTag("watch_lights_overlay"),
            contentAlignment = Alignment.TopCenter,
        ) {
            Row(
                Modifier.padding(top = 18.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.08f)).padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.DarkMode, null, tint = LocalMtPalette.current.accent, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.dimmed_for_focus_tap_to_brighten), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
            }
        }
    }
}

/**
 * r32 item 20: the action bar under the player. One full-width glass bar split into even segments (icon over a
 * short label), so Details, Subtitles, Download, Like and More always fill the screen's width with no hole at
 * the end. Its own look (a segmented bar), not the round pill / icon tabs of the title page.
 */
@Composable
fun WatchActionBar(modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    // r44 N5 (owner): the bar under the player is the bottom navigation bar's capsule: the same glass, sheen, gold
    // rim and full-round shape.
    val glass = dev.asfakul.yumeiro.ui.components.DockGlass.colors(LocalMtPalette.current)
    val shape = RoundedCornerShape(percent = 50)
    Row(
        modifier.fillMaxWidth().heightIn(min = WATCH_BAR_HEIGHT).clip(shape).background(glass.fill)
            .background(glass.sheen, shape).border(1.dp, glass.rim, shape)
            // r53 item 25: the lit pill sits 8 dp inside the rim on every side, as on the bottom navigation bar
            // (was 4 dp on the sides against 8 dp on top and bottom, plus 2 dp gaps between segments).
            .padding(horizontal = dev.asfakul.yumeiro.ui.components.NavCapsule.RowPad, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** The bar's height: the navigation bar's (each segment's tap area is the bar's full inner height, 48 dp). */
val WATCH_BAR_HEIGHT = dev.asfakul.yumeiro.ui.components.DockNavHeight

/**
 * One segment of [WatchActionBar], drawn like a bottom-navigation link (r44 N5). [selected]: the tab on screen, a
 * wider gold pill holding its icon and its label, grown with the navigation bar's spring and an icon pop.
 * Other segments show their icon only (the label stays the TalkBack name). [active]: a state that is on, e.g. the
 * title is liked (the filled icon, in gold). [role]: Tab for the page tabs, Button for actions (Download, More).
 */
@Composable
fun androidx.compose.foundation.layout.RowScope.WatchBarSegment(
    icon: ImageVector,
    label: String,
    tag: String,
    selected: Boolean = false,
    active: Boolean = false,
    activeIcon: ImageVector? = null,
    stateText: String? = null,
    role: androidx.compose.ui.semantics.Role = androidx.compose.ui.semantics.Role.Button,
    showNew: Boolean = false,
    onClick: () -> Unit,
) {
    val cap = dev.asfakul.yumeiro.ui.components.NavCapsule
    val glass = dev.asfakul.yumeiro.ui.components.DockGlass.colors(LocalMtPalette.current)
    val reduced = dev.asfakul.yumeiro.ui.components.reducedMotion()
    val on by androidx.compose.animation.core.animateFloatAsState(
        if (selected) 1f else 0f, if (reduced) androidx.compose.animation.core.snap() else cap.spec(), label = "watch_bar_on")
    val ink by androidx.compose.animation.animateColorAsState(
        if (selected || active) glass.active else glass.inactive,
        androidx.compose.animation.core.tween(if (reduced) 0 else 180), label = "watch_bar_ink")
    val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val pop = remember { androidx.compose.animation.core.Animatable(1f) }
    val wasSelected = remember { booleanArrayOf(selected) }
    LaunchedEffect(selected) {
        if (selected && !wasSelected[0] && !reduced) {
            pop.snapTo(cap.POP_FROM)
            pop.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.45f, stiffness = 520f))
        }
        wasSelected[0] = selected
    }
    Box(
        Modifier.weight(cap.weight(on), fill = true).heightIn(min = WATCH_BAR_HEIGHT - 8.dp).clip(CircleShape)
            .clickable(
                interactionSource = source, indication = androidx.compose.material3.ripple(bounded = true, color = glass.active),
                role = role, onClickLabel = label, onClick = onClick,
            )
            .then(if (focused) Modifier.border(2.dp, glass.active, CircleShape) else Modifier)
            .semantics(mergeDescendants = true) {
                contentDescription = label
                if (role == androidx.compose.ui.semantics.Role.Tab) this.selected = selected
                stateText?.let { stateDescription = it }
            }
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.fillMaxWidth().height(cap.Height)
                .drawBehind { drawRoundRect(glass.pill, alpha = on.coerceIn(0f, 1f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2f)) },
        )
        if (showNew) dev.asfakul.yumeiro.ui.components.NewFeatureDot(Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 7.dp))
        Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            Icon(
                if ((active || selected) && activeIcon != null) activeIcon else icon, null, tint = ink,
                modifier = Modifier.size(cap.Icon).graphicsLayer { val v = pop.value; scaleX = v; scaleY = v },
            )
            androidx.compose.animation.AnimatedVisibility(
                visible = selected,
                enter = if (reduced) androidx.compose.animation.EnterTransition.None else
                    androidx.compose.animation.expandHorizontally(cap.sizeSpec()) + androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(160, 60)),
                exit = if (reduced) androidx.compose.animation.ExitTransition.None else
                    androidx.compose.animation.shrinkHorizontally(cap.sizeSpec()) + androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(90)),
                label = "watch_bar_label",
            ) {
                Text(
                    label, color = ink, fontSize = cap.LabelSize, lineHeight = cap.LabelLine, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 6.dp).testTag("${tag}_label").clearAndSetSemantics { },
                )
            }
        }
    }
}
