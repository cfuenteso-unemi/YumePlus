/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.stream

import androidx.compose.material.icons.filled.Check
import androidx.compose.ui.semantics.selected
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Refresh
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil.compose.AsyncImage
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.sports.SportsPicks
import dev.asfakul.yumeiro.sports.SportsScores
import dev.asfakul.yumeiro.sports.SportsScores.Sport
import dev.asfakul.yumeiro.sports.SportsScores.State
import dev.asfakul.yumeiro.ui.components.LocalReducedMotion
import dev.asfakul.yumeiro.ui.components.SkeletonBlock
import dev.asfakul.yumeiro.ui.components.StateMessage
import dev.asfakul.yumeiro.ui.components.SubPageHeader
import dev.asfakul.yumeiro.ui.theme.DarkSurfaceContainer
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.yuRound
import dev.asfakul.yumeiro.ui.tv.LocalTvMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The sports in tab order with their labels. */
@Composable
internal fun sportLabel(s: Sport): String = stringResource(
    when (s) {
        Sport.FOOTBALL -> R.string.sport_football
        Sport.CRICKET -> R.string.sport_cricket
        Sport.BASKETBALL -> R.string.sport_basketball
        Sport.VOLLEYBALL -> R.string.sport_volleyball
        Sport.AMERICAN_FOOTBALL -> R.string.sport_american_football
        Sport.HOCKEY -> R.string.sport_hockey
        Sport.BASEBALL -> R.string.sport_baseball
        Sport.TENNIS -> R.string.sport_tennis
        Sport.RUGBY -> R.string.sport_rugby
        Sport.HANDBALL -> R.string.sport_handball
    }
)

/** Live text / offline banner: the theme's readable red (the pulsing dot uses LiveTone). */
private val LiveRed: Color @androidx.compose.runtime.Composable @androidx.compose.runtime.ReadOnlyComposable get() = dev.asfakul.yumeiro.ui.theme.DangerTone

/**
 * B15: Live TV → Tools → Sports. Pick a sport and a day; matches come grouped by league, live ones first.
 * Today's board updates itself every 30 s while a game is live and the page is on screen; nothing polls otherwise.
 */
@Composable
fun SportsScreen(onBack: () -> Unit, modifier: Modifier = Modifier, onWatch: (() -> Unit)? = null, onWatchOn: ((String?) -> Unit)? = null) {
    val context = LocalContext.current
    val tv = LocalTvMode.current
    val zone = remember { ZoneId.systemDefault() }
    val today = remember { LocalDate.now(zone) }
    // r34 item 24: several sports and several days at once, picked from two icon menus.
    var sportsSaved by rememberSaveable { mutableStateOf(Sport.FOOTBALL.id) }
    var daysSaved by rememberSaveable { mutableStateOf("0") }
    val sports = SportsPicks.sportsOf(sportsSaved)
    val days = SportsPicks.daysOf(daysSaved)
    val pairs = remember(sportsSaved, daysSaved) { SportsPicks.pairs(sports, days) }
    var boards by remember { mutableStateOf<List<SportsScores.Board>>(emptyList()) }
    var failed by remember { mutableStateOf<SportsScores.Reason?>(null) }
    var loading by remember { mutableStateOf(true) }
    var ask by remember { mutableIntStateOf(0) }
    var sportMenu by remember { mutableStateOf(false) }
    var dayMenu by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    var open by remember { mutableStateOf<Pair<SportsScores.Match, String>?>(null) }

    /**
     * [quiet]: keep what is on screen while asking (refresh button, live updates). The service reuses a fresh
     * answer, spaces requests out and, when the feeds can't be reached, hands back its last answer marked stale
     * (the banner says how old it is). With nothing to show, the error says why; numbers are never made up.
     * Boards show as each one arrives, in pick order.
     */
    suspend fun load(quiet: Boolean) {
        if (!quiet) { loading = true; boards = emptyList(); failed = null }
        val got = ArrayList<SportsScores.Board>()
        var why: SportsScores.Reason? = null
        for ((sp, o) in pairs) {
            val d = today.plusDays(o.toLong())
            SportsScores.load(context, sp, d, force = quiet, today = today)
                .onSuccess { got += it }
                .onFailure { e ->
                    why = (e as? SportsScores.Failed)?.reason ?: SportsScores.Reason.SOURCE_DOWN
                    boards.firstOrNull { it.sport == sp && it.day == d }?.let { got += it.copy(stale = true) }
                }
            if (!quiet) boards = got.toList()
        }
        boards = got.toList()
        failed = if (got.isEmpty()) why ?: SportsScores.Reason.SOURCE_DOWN else null
        loading = false
    }

    LaunchedEffect(pairs, ask) { delay(250); load(quiet = false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val every = SportsPicks.refreshEveryMs(boards, today)
    LaunchedEffect(every, pairs) {
        if (every == null) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) { delay(every); load(quiet = true) }
        }
    }

    val timeFmt = remember { android.text.format.DateFormat.getTimeFormat(context) }
    fun clock(i: Instant) = timeFmt.format(java.util.Date.from(i))
    val dayFmt = remember { DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()) }

    val yesterday = stringResource(R.string.sports_yesterday)
    val todayName = stringResource(R.string.sports_today)
    val tomorrow = stringResource(R.string.sports_tomorrow)
    val dayNames: Map<Int, String> = SportsPicks.DAYS.associateWith { o ->
        when (o) { -1 -> yesterday; 0 -> todayName; 1 -> tomorrow; else -> today.plusDays(o.toLong()).format(dayFmt) }
    }
    val sportNames = HashMap<Sport, String>().apply { Sport.entries.forEach { put(it, sportLabel(it)) } }
    val pickedSports = Sport.entries.filter { it in sports }
    val pickedDays = days.sorted()

    Column(modifier.fillMaxSize().testTag("sports_page")) {
        SubPageHeader(
            title = stringResource(R.string.sports_title),
            onBack = onBack,
            subtitle = (pickedSports.map { sportNames.getValue(it) } + pickedDays.map { dayNames.getValue(it) }).joinToString(" · "),
            actions = {
                PickButton(dev.asfakul.yumeiro.ui.icons.HugeIcons.Football, stringResource(R.string.sports_pick_sport), pickedSports.size, "sports_pick_sport") { sportMenu = true }
                PickButton(dev.asfakul.yumeiro.ui.icons.HugeIcons.Calendar03, stringResource(R.string.sports_pick_day), pickedDays.size, "sports_pick_day") { dayMenu = true }
                if (onWatch != null) IconButton(onClick = onWatch, modifier = Modifier.testTag("sports_watch")) {
                    Icon(Icons.Default.LiveTv, stringResource(R.string.sports_watch), tint = TextPrimary)
                }
                IconButton(onClick = { scope.launch { load(quiet = boards.isNotEmpty()) } }, enabled = !loading, modifier = Modifier.testTag("sports_refresh")) {
                    Icon(Icons.Default.Refresh, stringResource(R.string.sports_refresh), tint = TextPrimary)
                }
            },
        )
        // Where the numbers come from and how fresh they are, always on screen (and one calm status for TalkBack).
        val st = SportsPicks.status(boards)
        if (st != null) {
            val names = st.sources.joinToString(" + ") { it.label }
            val at = clock(Instant.ofEpochMilli(st.fetchedAt))
            val src = if (st.fallback) stringResource(R.string.sports_source_fallback, names, at) else stringResource(R.string.sports_source, names, at)
            val liveLine = if (st.liveCount > 0 && !st.stale) stringResource(R.string.sports_live_count, st.liveCount) + " · " + stringResource(R.string.sports_auto) else null
            if (st.stale) Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(yuRound(12)).background(LiveRed.copy(alpha = 0.12f))
                    .padding(horizontal = 12.dp, vertical = 8.dp).testTag("sports_stale")
                    .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.CloudOff, null, tint = LiveRed, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.sports_stale, at), color = TextPrimary, style = MaterialTheme.typography.labelMedium)
            }
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp).testTag("sports_source")
                    .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            ) {
                Text(src, color = TextTertiary, style = MaterialTheme.typography.labelMedium, maxLines = 2)
                if (liveLine != null) Text(liveLine, color = TextSecondary, style = MaterialTheme.typography.labelMedium, modifier = Modifier.testTag("sports_live_line"))
            }
        }
        val sections = SportsPicks.sections(boards, pickedSports.size > 1, pickedDays.size > 1, { sportNames.getValue(it) }, { d -> dayNames[java.time.temporal.ChronoUnit.DAYS.between(today, d).toInt()] ?: d.format(dayFmt) })
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                loading && boards.isEmpty() -> SportsSkeleton()
                failed != null -> {
                    val (icon, title, msg) = when (failed) {
                        SportsScores.Reason.OFFLINE -> Triple(Icons.Default.CloudOff, R.string.sports_err_offline_title, R.string.sports_err_offline)
                        SportsScores.Reason.BAD_ANSWER -> Triple(Icons.Default.ErrorOutline, R.string.sports_err_down_title, R.string.sports_err_bad)
                        SportsScores.Reason.BUSY -> Triple(Icons.Default.ErrorOutline, R.string.sports_err_down_title, R.string.sports_err_busy)
                        else -> Triple(Icons.Default.ErrorOutline, R.string.sports_err_down_title, R.string.sports_err_down)
                    }
                    StateMessage(icon, stringResource(title), stringResource(msg), primary = stringResource(R.string.sports_retry) to { ask++ },
                        testTag = "sports_error", suggestions = false)
                }
                !loading && sections.isEmpty() -> StateMessage(
                    Icons.Default.EventBusy, stringResource(R.string.sports_empty_title),
                    stringResource(R.string.sports_empty_msg, pickedSports.joinToString(", ") { sportNames.getValue(it) }, pickedDays.joinToString(", ") { dayNames.getValue(it) }),
                    testTag = "sports_empty",
                )
                else -> LazyColumn(
                    Modifier.fillMaxSize().testTag("sports_list"),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    sections.forEachIndexed { li, sec ->
                        val k = "${sec.sport.id}:${sec.day}:$li"
                        item(key = "L$k") {
                            Text(
                                sec.title, color = TextSecondary, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 4.dp, top = if (li == 0) 0.dp else 10.dp).semantics { heading() }.testTag("sports_league"),
                            )
                        }
                        items(sec.matches, key = { "M$k:${it.id}" }) { m ->
                            MatchRow(m, sec.day, zone, ::clock, dayFmt, tv) { open = m to sec.title }
                        }
                    }
                    item(key = "foot") { Spacer(Modifier.navigationBarsPadding()) }
                }
            }
        }
    }
    PickMenu(sportMenu, stringResource(R.string.sports_pick_sport), Sport.entries, { it in sports }, { sportNames.getValue(it) }, { "sports_sport_${it.id}" },
        onToggle = { sportsSaved = SportsPicks.encode(SportsPicks.toggle(sports, it).map { s -> s.id }) }, onDismiss = { sportMenu = false })
    PickMenu(dayMenu, stringResource(R.string.sports_pick_day), SportsPicks.DAYS.toList(), { it in days }, { dayNames.getValue(it) }, { "sports_day_$it" },
        onToggle = { daysSaved = SportsPicks.encode(SportsPicks.toggle(days, it)) }, onDismiss = { dayMenu = false })
    open?.let { (m, league) ->
        val sp = boards.firstOrNull { b -> b.leagues.any { l -> l.matches.any { it.id == m.id } } }?.sport ?: pickedSports.first()
        SportsMatchSheet(m, sportNames.getValue(sp), ::clock, league = league, onWatchOn = onWatchOn, onDismiss = { open = null }, onOpenLink = { url ->
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        })
    }
}

/** r34 item 24: a header icon that opens a pick menu; a small count shows when more than one is picked. */
@Composable
private fun PickButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, count: Int, tag: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.testTag(tag)) {
        androidx.compose.material3.BadgedBox(badge = {
            if (count > 1) androidx.compose.material3.Badge(containerColor = dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current.accent, contentColor = dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current.onAccent) {
                Text("$count", style = MaterialTheme.typography.labelSmall)
            }
        }) { Icon(icon, label, tint = TextPrimary, modifier = Modifier.size(22.dp)) }
    }
}

/** r34 item 24: one multi-select menu (the app's one modal style); each row adds or removes its pick. */
@Composable
private fun <T> PickMenu(
    expanded: Boolean, title: String, items: List<T>, picked: (T) -> Boolean, label: (T) -> String, tag: (T) -> String,
    onToggle: (T) -> Unit, onDismiss: () -> Unit,
) {
    dev.asfakul.yumeiro.ui.components.YuMenu(expanded = expanded, onDismissRequest = onDismiss, title = title) {
        items.forEach { it ->
            val on = picked(it)
            dev.asfakul.yumeiro.ui.components.YuMenuItem(
                text = { Text(label(it), fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium) },
                onClick = { onToggle(it) },
                modifier = Modifier.testTag(tag(it)).semantics { selected = on },
                trailingIcon = {
                    androidx.compose.animation.AnimatedVisibility(on, enter = androidx.compose.animation.scaleIn() + androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.scaleOut() + androidx.compose.animation.fadeOut()) {
                        Icon(Icons.Default.Check, null, tint = dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current.accent)
                    }
                },
            )
        }
    }
}

@Composable
private fun MatchRow(
    m: SportsScores.Match, day: LocalDate, zone: ZoneId, clock: (Instant) -> String, dayFmt: DateTimeFormatter,
    tv: Boolean, open: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = yuRound(16)
    val otherDay = m.start?.atZone(zone)?.toLocalDate()?.takeIf { it != day }
    val status = when (m.state) {
        State.LIVE -> m.detail.ifEmpty { stringResource(R.string.sports_live) }
        State.UPCOMING -> m.start?.let { clock(it) } ?: m.detail
        State.FINISHED -> m.detail
        State.OFF -> m.detail.ifEmpty { m.note }
    }
    val a = m.sides[0]; val bSide = m.sides[1]
    val spoken = buildString {
        append(stringResource(R.string.sports_cd_vs, a.name + (a.score?.let { " $it" } ?: ""), bSide.name + (bSide.score?.let { " $it" } ?: "")))
        append(", ")
        append(if (m.state == State.LIVE) stringResource(R.string.sports_status_live, status) else if (m.state == State.UPCOMING) stringResource(R.string.sports_starts, status) else status)
        if (otherDay != null) append(", ").append(otherDay.format(dayFmt))
        if (m.note.isNotEmpty() && m.note != status) append(". ").append(m.note)
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).clip(shape).background(DarkSurfaceContainer, shape)
            .then(if (focused) Modifier.border(2.dp, SpotifyGreen, shape) else Modifier)
            .then(
                // Every row opens its match page (score by period, statistics, key moments, each team's last games).
                Modifier.clickable(interactionSource = interaction, indication = androidx.compose.foundation.LocalIndication.current, role = Role.Button) { open() }
            )
            .semantics(mergeDescendants = true) { contentDescription = spoken }
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("sports_match"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.width(64.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (m.state == State.LIVE) LiveDot()
            Text(
                status, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                color = when (m.state) { State.LIVE -> LiveRed; State.OFF -> TextTertiary; else -> TextSecondary },
                style = MaterialTheme.typography.labelMedium, fontWeight = if (m.state == State.LIVE) FontWeight.Bold else FontWeight.Medium,
                modifier = Modifier.testTag("sports_status"),
            )
            if (otherDay != null) Text(otherDay.format(dayFmt), color = TextTertiary, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SideLine(a, m.state)
            SideLine(bSide, m.state)
            if (m.note.isNotEmpty() && m.note != status) Text(
                m.note, color = TextTertiary, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("sports_note"),
            )
        }
    }
}

@Composable
private fun SideLine(s: SportsScores.Side, state: State) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(22.dp).clip(CircleShape).background(TextPrimary.copy(alpha = 0.06f)), contentAlignment = Alignment.Center) {
            if (s.logo != null) dev.asfakul.yumeiro.ui.components.AdaptiveLogo(s.logo, null, Modifier.size(22.dp), shape = CircleShape, inset = 2.dp)
            else dev.asfakul.yumeiro.ui.components.LogoGlyph(dev.asfakul.yumeiro.ui.icons.HugeIcons.Football, TextSecondary, 22.dp, fraction = 0.6f)
        }
        Spacer(Modifier.width(10.dp))
        Text(
            s.name, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).testTag("sports_team"),
            style = MaterialTheme.typography.bodyMedium, fontWeight = if (s.winner) FontWeight.Bold else FontWeight.Normal,
        )
        // Fixed slot so a score arriving never pushes the names around.
        Text(
            s.score ?: "", color = if (state == State.LIVE) TextPrimary else TextSecondary, textAlign = TextAlign.End, maxLines = 1,
            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"), fontWeight = if (s.winner || state == State.LIVE) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.widthIn(min = 28.dp).padding(start = 8.dp).testTag("sports_score"),
        )
    }
}

@Composable
private fun LiveDot() {
    val still = LocalReducedMotion.current
    val pulse = if (still) 1f else {
        val t = rememberInfiniteTransition(label = "sports_live")
        val v by t.animateFloat(1f, 0.35f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "sports_live_a")
        v
    }
    Box(Modifier.padding(bottom = 4.dp).size(8.dp).alpha(pulse).clip(CircleShape).background(dev.asfakul.yumeiro.ui.theme.LiveTone).testTag("sports_live_dot"))
}

@Composable
private fun SportsSkeleton() {
    Column(Modifier.fillMaxSize().padding(16.dp).testTag("sports_loading"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SkeletonBlock(width = 160.dp, height = 14.dp)
        repeat(6) {
            Row(Modifier.fillMaxWidth().height(72.dp).clip(yuRound(16)).background(DarkSurfaceContainer).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                SkeletonBlock(width = 48.dp, height = 14.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SkeletonBlock(width = null, height = 12.dp)
                    SkeletonBlock(width = null, height = 12.dp)
                }
            }
        }
    }
}
