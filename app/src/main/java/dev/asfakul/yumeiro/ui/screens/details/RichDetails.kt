/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.details

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material3.CircularProgressIndicator
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.intel.Discovery
import dev.asfakul.yumeiro.intel.MediaCategory
import dev.asfakul.yumeiro.intel.TasteSignals
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.meta.MediaDetailService
import dev.asfakul.yumeiro.meta.MediaDetails
import dev.asfakul.yumeiro.meta.MediaDetails.Kind
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.MtPalette
import dev.asfakul.yumeiro.ui.theme.yuRound

/**
 * r41 item 63: the rich details of a title (AniList / MangaDex / MangaBaka / TMDB through [MediaDetailService]) as
 * glass cards: progress, score / popularity / favourites, rankings (tap: the list it ranks in), facts, genres, tags by
 * relevance (spoilers hidden until asked), alternative titles, and expandable Characters, Staff, Cast & Crew,
 * Relations and Recommended rows. One look for anime, manga, novels, films and series.
 */
object RichDetails {
    /** Progress the page already knows (history, read chapters), shown first. */
    enum class Measure { EPISODE, CHAPTER }
    data class Progress(val done: Int, val total: Int?, val unit: Measure)

    /** Pure: 468792 → "468.8K", 1_200_000 → "1.2M". */
    fun compact(n: Int): String = when {
        n >= 1_000_000 -> trimZero(n / 1_000_000.0) + "M"
        n >= 1_000 -> trimZero(n / 1_000.0) + "K"
        else -> n.toString()
    }

    private fun trimZero(v: Double): String = String.format(java.util.Locale.ROOT, "%.1f", v).removeSuffix(".0")

    /** Pure: the media category a related card opens as. */
    fun categoryOf(k: Kind?, fallback: Kind): MediaCategory = when (k ?: fallback) {
        Kind.ANIME -> MediaCategory.ANIME; Kind.MANGA -> MediaCategory.MANGA; Kind.NOVEL -> MediaCategory.NOVEL
        Kind.MOVIE -> MediaCategory.MOVIE; Kind.SERIES -> MediaCategory.SERIES
    }

    /** Pure: a related card → the opener's request (search the person's sources for it). */
    fun recOf(r: MediaDetails.Related, fallback: Kind): Discovery.Rec = Discovery.Rec(
        key = "md:" + (r.aniListId?.let { "al$it" } ?: r.tmdbId?.let { "tm$it" } ?: r.title.lowercase()),
        category = categoryOf(r.kind, fallback), title = r.title, cover = r.cover,
        ids = TasteSignals.Ids(anilist = r.aniListId, tmdb = r.tmdbId, tmdbKind = r.tmdbId?.let { if (r.kind == Kind.MOVIE) "movie" else "tv" }),
    )

    /** Pure: the "Season" fact: "Spring 2024", or "Original" for a work with no season (manga, novels). */
    fun seasonText(d: MediaDetails): String? = when {
        d.season != null && d.seasonYear != null -> MediaDetails.label(d.season) + " " + d.seasonYear
        d.seasonYear != null -> d.seasonYear.toString()
        d.startYear != null -> d.startYear.toString()
        else -> null
    }

    /** Pure: the status in the words of the medium (anime "Airing", manga "Publishing"). */
    fun statusText(d: MediaDetails): String? = when (d.status) {
        null -> null
        "RELEASING" -> if (d.kind == Kind.ANIME || d.kind == Kind.SERIES) "Airing" else "Publishing"
        "NOT_YET_RELEASED" -> if (d.kind == Kind.ANIME || d.kind == Kind.SERIES || d.kind == Kind.MOVIE) "Not yet aired" else "Not yet published"
        "FINISHED" -> "Finished"; "CANCELLED" -> "Cancelled"; "HIATUS" -> "On hiatus"
        else -> MediaDetails.label(d.status)
    }

    /** Pure: ranking chip text ("#61 Most popular all time", "#3 Highest rated 2023"). */
    fun rankingText(r: MediaDetails.Ranking): String {
        val what = if (r.type == "POPULAR") "Most popular" else "Highest rated"
        val whenText = when {
            r.allTime -> "all time"
            r.season != null && r.year != null -> MediaDetails.label(r.season) + " " + r.year
            r.year != null -> r.year.toString()
            else -> ""
        }
        return "#${r.rank} $what $whenText".trim()
    }
}

/** r41 item 63: the season name in the app's language. */
@Composable
internal fun seasonName(raw: String?): String? = when (raw) {
    "WINTER" -> tr(R.string.md_winter, "Winter"); "SPRING" -> tr(R.string.md_spring, "Spring")
    "SUMMER" -> tr(R.string.md_summer, "Summer"); "FALL" -> tr(R.string.md_fall, "Fall")
    else -> MediaDetails.label(raw)
}

@Composable
internal fun seasonLabel(d: MediaDetails): String? =
    if (d.season != null && d.seasonYear != null) seasonName(d.season) + " " + d.seasonYear else RichDetails.seasonText(d)

@Composable
internal fun statusLabel(d: MediaDetails): String? {
    val video = d.kind == Kind.ANIME || d.kind == Kind.SERIES || d.kind == Kind.MOVIE
    return when (d.status) {
        null -> null
        "RELEASING" -> if (video) tr(R.string.md_airing, "Airing") else tr(R.string.md_publishing, "Publishing")
        "NOT_YET_RELEASED" -> if (video) tr(R.string.md_not_yet_aired, "Not yet aired") else tr(R.string.md_not_yet_published, "Not yet published")
        "FINISHED" -> tr(R.string.md_finished, "Finished")
        "CANCELLED" -> tr(R.string.md_cancelled, "Cancelled")
        "HIATUS" -> tr(R.string.md_hiatus, "On hiatus")
        else -> RichDetails.statusText(d)
    }
}

@Composable
internal fun rankingLabel(r: MediaDetails.Ranking): String {
    val whenText = when {
        r.allTime -> tr(R.string.md_all_time, "all time")
        r.season != null && r.year != null -> seasonName(r.season) + " " + r.year
        r.year != null -> r.year.toString()
        else -> ""
    }
    return if (r.type == "POPULAR") tr(R.string.md_rank_popular, "#%1\$s Most popular %2\$s", r.rank, whenText).trim()
    else tr(R.string.md_rank_rated, "#%1\$s Highest rated %2\$s", r.rank, whenText).trim()
}

/** The page's rich details: the saved copy at once, then the fresh answer (null while nothing is known). */
@Composable
fun rememberMediaDetails(request: MediaDetailService.Request?): MediaDetails? {
    val ctx = LocalContext.current
    val state = produceState<MediaDetails?>(null, request?.key) {
        val r = request ?: return@produceState
        MediaDetailService.peek(ctx, r)?.let { value = it }
        MediaDetailService.load(ctx, r)?.let { value = it }
    }
    return state.value
}

/** One glass card (the theme's glass fill, a soft rim and 18 dp corners), the shared look of every section. */
@Composable
internal fun GlassCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalMtPalette.current
    Column(
        modifier.fillMaxWidth().clip(yuRound(18)).background(p.glass).border(1.dp, p.accent.copy(alpha = 0.14f), yuRound(18)).padding(14.dp),
        content = content,
    )
}

@Composable
private fun CardTitle(text: String, p: MtPalette, trailing: String? = null) {
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = p.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.weight(1f))
        trailing?.let { Text(it, color = p.textTertiary, fontSize = 12.sp) }
    }
}

/**
 * The Overview: progress, stats, rankings, facts, synopsis (when the page has none of its own), genres, tags and
 * alternative titles. [tag] prefixes test tags ("md").
 */
fun LazyListScope.richOverviewItems(
    d: MediaDetails, progress: RichDetails.Progress?, showSynopsis: Boolean, gutter: Boolean = true, tag: String = "md",
) {
    val pad = if (gutter) Modifier.padding(horizontal = 16.dp, vertical = 6.dp) else Modifier.padding(vertical = 6.dp)
    progress?.let { pr -> item("${tag}_progress") { ProgressCard(pr, pad.testTag("${tag}_progress")) } }
    if (d.score != null || d.popularity != null || d.favourites != null) item("${tag}_stats") { StatsCard(d, pad.testTag("${tag}_stats")) }
    if (d.rankings.isNotEmpty()) item("${tag}_rankings") { RankingsCard(d, pad.testTag("${tag}_rankings")) }
    item("${tag}_facts") { FactsCard(d, pad.testTag("${tag}_facts")) }
    if (showSynopsis && d.synopsis != null) item("${tag}_synopsis") { SynopsisCard(d.synopsis, pad.testTag("${tag}_synopsis")) }
    if (d.genres.isNotEmpty() || d.tags.isNotEmpty()) item("${tag}_tags") { TagsCard(d, pad.testTag("${tag}_tags")) }
    if (!d.titles.isEmpty) item("${tag}_titles") { TitlesCard(d.titles, pad.testTag("${tag}_titles")) }
    item("${tag}_credit") {
        val p = LocalMtPalette.current
        Text(tr(R.string.md_details_from, "Details from %1\$s", d.sources.joinToString(" · ")), color = p.textTertiary, fontSize = 11.sp,
            modifier = pad.padding(top = 2.dp, bottom = 8.dp))
    }
}

/** Characters (with voice actors), Staff, Cast & Crew, Relations and Recommended: expandable rows. */
fun LazyListScope.richPeopleItems(d: MediaDetails, onOpen: ((Discovery.Rec) -> Unit)?, gutter: Boolean = true, tag: String = "md", only: Set<String>? = null) {
    val pad = if (gutter) Modifier.padding(horizontal = 16.dp, vertical = 6.dp) else Modifier.padding(vertical = 6.dp)
    fun want(s: String) = only == null || s in only
    if (want("characters") && d.characters.isNotEmpty()) item("${tag}_characters") {
        ExpandableRow(tr(R.string.md_characters, "Characters"), d.characters, "${tag}_characters", pad) { c -> PersonCard(c.name, c.role?.let { MediaDetails.label(it) }, c.image, c.voiceActor, c.voiceImage) }
    }
    if (want("cast") && d.cast.isNotEmpty()) item("${tag}_cast") {
        ExpandableRow(tr(R.string.cast, "Cast"), d.cast, "${tag}_cast", pad) { c -> PersonCard(c.name, c.role, c.image) }
    }
    if (want("staff") && d.staff.isNotEmpty()) item("${tag}_staff") {
        ExpandableRow(tr(R.string.md_staff, "Staff"), d.staff, "${tag}_staff", pad) { c -> PersonCard(c.name, c.role, c.image) }
    }
    if (want("staff") && d.crew.isNotEmpty()) item("${tag}_crew") {
        ExpandableRow(tr(R.string.md_crew, "Crew"), d.crew, "${tag}_crew", pad) { c -> PersonCard(c.name, c.role, c.image) }
    }
    if (want("relations") && d.relations.isNotEmpty()) item("${tag}_relations") {
        ExpandableRow(tr(R.string.ds_relations, "Relations"), d.relations, "${tag}_relations", pad) { r -> PosterCard(r, MediaDetails.label(r.relation), d.kind, onOpen) }
    }
    if (want("similar") && d.recommendations.isNotEmpty()) item("${tag}_recommended") {
        val title = when (d.kind) {
            Kind.MANGA -> tr(R.string.md_recommended_manga, "Recommended manga")
            Kind.NOVEL -> tr(R.string.md_recommended_novels, "Recommended novels")
            else -> tr(R.string.md_more_like_this, "More like this")
        }
        ExpandableRow(title, d.recommendations, "${tag}_recommended", pad) { r -> PosterCard(r, r.score?.let { "$it%" }, d.kind, onOpen) }
    }
}

@Composable
private fun ProgressCard(pr: RichDetails.Progress, modifier: Modifier) {
    val p = LocalMtPalette.current
    GlassCard(modifier) {
        val label = if (pr.unit == RichDetails.Measure.EPISODE) tr(R.string.md_watching_progress, "Watching progress") else tr(R.string.md_reading_progress, "Reading progress")
        val total = pr.total?.takeIf { it > 0 }
        CardTitle(label, p, if (total != null) "${pr.done} / $total" else "${pr.done}")
        val frac = if (total != null) (pr.done.toFloat() / total).coerceIn(0f, 1f) else 0f
        val shown by animateFloatAsState(frac, tween(if (dev.asfakul.yumeiro.ui.components.reducedMotion()) 0 else 500), label = "md_progress")
        if (total != null) LinearProgressIndicator(progress = { shown }, color = p.accent, trackColor = p.accent.copy(alpha = 0.16f),
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape))
        Text(
            if (pr.unit == RichDetails.Measure.EPISODE) tr(R.string.md_episodes_watched, "%1\$s episodes watched", pr.done) else tr(R.string.md_chapters_read, "%1\$s chapters read", pr.done),
            color = p.textSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
private fun StatsCard(d: MediaDetails, modifier: Modifier) {
    val p = LocalMtPalette.current
    GlassCard(modifier) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            d.score?.let { s ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(48.dp)) {
                        CircularProgressIndicator(progress = { s / 100f }, color = p.accent, trackColor = p.accent.copy(alpha = 0.16f), strokeWidth = 4.dp, modifier = Modifier.fillMaxSize())
                        Text("$s", color = p.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                    Text(tr(R.string.md_score, "Score"), color = p.textTertiary, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                }
            }
            d.popularity?.let { Stat(Icons.AutoMirrored.Filled.TrendingUp, RichDetails.compact(it), tr(R.string.md_popularity, "Popularity"), p, Modifier.weight(1f)) }
            d.favourites?.let { Stat(Icons.Default.Favorite, RichDetails.compact(it), tr(R.string.md_favourites, "Favourites"), p, Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun Stat(icon: androidx.compose.ui.graphics.vector.ImageVector, value: String, label: String, p: MtPalette, modifier: Modifier) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier.semantics(mergeDescendants = true) {}) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(icon, null, tint = p.accent, modifier = Modifier.size(18.dp))
                Text(value, color = p.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1)
            }
        }
        Text(label, color = p.textTertiary, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RankingsCard(d: MediaDetails, modifier: Modifier) {
    val p = LocalMtPalette.current
    var open by remember { mutableStateOf<MediaDetails.Ranking?>(null) }
    GlassCard(modifier) {
        CardTitle(tr(R.string.md_rankings, "Rankings"), p)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            d.rankings.take(6).forEachIndexed { i, r ->
                Row(
                    Modifier.clip(yuRound(14)).background(p.accent.copy(alpha = 0.14f)).clickable(role = Role.Button) { open = r }
                        .padding(horizontal = 12.dp, vertical = 8.dp).testTag("md_ranking_$i"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(if (r.type == "POPULAR") Icons.Default.Favorite else Icons.Default.Star, null, tint = p.accent, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(rankingLabel(r), color = p.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
    open?.let { r -> RankingSheet(r, d.kind) { open = null } }
}

@Composable
private fun FactsCard(d: MediaDetails, modifier: Modifier) {
    val p = LocalMtPalette.current
    val seasonL = seasonLabel(d)
    val statusL = statusLabel(d)
    val rows = buildList {
        seasonL?.let { add(tr(R.string.sf_season, "Season") to it) }
        MediaDetails.label(d.format)?.let { add(tr(R.string.md_format, "Format") to it) }
        MediaDetails.label(d.origin)?.let { add(tr(R.string.md_source, "Source") to it) }
        d.episodes?.let { add(tr(R.string.episodes, "Episodes") to "$it" + (d.durationMin?.let { m -> " · ${m}m" } ?: "")) }
        if (d.episodes == null && d.durationMin != null && d.kind == Kind.MOVIE) add(tr(R.string.md_runtime, "Runtime") to "${d.durationMin}m")
        d.chapters?.let { add(tr(R.string.md_chapters, "Chapters") to "$it") }
        d.volumes?.let { add(tr(R.string.md_volumes, "Volumes") to "$it") }
        statusL?.let { add(tr(R.string.md_status, "Status") to it) }
        if (d.studios.isNotEmpty()) add((if (d.kind == Kind.ANIME) tr(R.string.md_studio, "Studio") else tr(R.string.dt_production, "Production")) to d.studios.take(3).joinToString(", "))
        d.demographic?.let { add(tr(R.string.md_demographic, "Demographic") to it) }
        d.country?.let { add(tr(R.string.md_country, "Country") to it) }
    }
    if (rows.isEmpty()) return
    GlassCard(modifier) {
        CardTitle(tr(R.string.details, "Details"), p)
        rows.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                pair.forEach { (k, v) ->
                    Column(Modifier.weight(1f).padding(end = 8.dp).semantics(mergeDescendants = true) {}) {
                        Text(k, color = p.textTertiary, fontSize = 11.sp)
                        Text(v, color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SynopsisCard(text: String, modifier: Modifier) {
    val p = LocalMtPalette.current
    var open by remember { mutableStateOf(false) }
    GlassCard(modifier.animateContentSize()) {
        CardTitle(tr(R.string.md_synopsis, "Synopsis"), p)
        Text(text, color = p.textSecondary, fontSize = 13.sp, lineHeight = 19.sp, maxLines = if (open) Int.MAX_VALUE else 5, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clickable { open = !open })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagsCard(d: MediaDetails, modifier: Modifier) {
    val p = LocalMtPalette.current
    var spoilers by remember { mutableStateOf(false) }
    var all by remember { mutableStateOf(false) }
    GlassCard(modifier.animateContentSize()) {
        if (d.genres.isNotEmpty()) {
            CardTitle(tr(R.string.md_genres, "Genres"), p)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                d.genres.forEach { g -> Text(g, color = p.onAccent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(yuRound(12)).background(p.accent).padding(horizontal = 10.dp, vertical = 5.dp)) }
            }
        }
        val visible = d.tags.filter { spoilers || !it.spoiler }
        val hidden = d.tags.count { it.spoiler }
        if (d.tags.isNotEmpty()) {
            if (d.genres.isNotEmpty()) Spacer(Modifier.height(12.dp))
            CardTitle(tr(R.string.md_tags, "Tags"), p)
            (if (all) visible else visible.take(10)).forEach { t ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(t.name, color = if (t.spoiler) Color(0xFFE57373) else p.textPrimary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (t.rank > 0) {
                        Box(Modifier.width(72.dp).height(4.dp).clip(CircleShape).background(p.accent.copy(alpha = 0.16f))) {
                            Box(Modifier.fillMaxHeight().fillMaxWidth(t.rank / 100f).clip(CircleShape).background(p.accent))
                        }
                        Text("${t.rank}%", color = p.textTertiary, fontSize = 11.sp, modifier = Modifier.width(40.dp).padding(start = 6.dp))
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(top = 6.dp)) {
                if (visible.size > 10) LinkText(if (all) tr(R.string.md_show_less, "Show less") else tr(R.string.md_show_all_n, "Show all (%1\$s)", visible.size), p, "md_tags_all") { all = !all }
                if (hidden > 0) LinkText(if (spoilers) tr(R.string.md_hide_spoilers, "Hide spoiler tags") else tr(R.string.md_show_spoilers, "Show %1\$s spoiler tags", hidden), p, "md_tags_spoilers") { spoilers = !spoilers }
            }
        }
    }
}

@Composable
private fun LinkText(text: String, p: MtPalette, tag: String, onClick: () -> Unit) {
    Text(text, color = p.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(yuRound(8)).clickable(role = Role.Button, onClick = onClick).padding(vertical = 6.dp).testTag(tag))
}

@Composable
private fun TitlesCard(t: MediaDetails.AltTitles, modifier: Modifier) {
    val p = LocalMtPalette.current
    GlassCard(modifier) {
        CardTitle(tr(R.string.md_alt_titles, "Alternative titles"), p)
        SelectionContainer {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOfNotNull(
                    t.romaji?.let { tr(R.string.md_romaji, "Romaji") to it }, t.english?.let { tr(R.string.md_english, "English") to it },
                    t.native?.let { tr(R.string.md_native, "Native") to it },
                    t.synonyms.takeIf { it.isNotEmpty() }?.let { tr(R.string.md_synonyms, "Synonyms") to it.joinToString(" · ") },
                ).forEach { (k, v) ->
                    Row { Text(k, color = p.textTertiary, fontSize = 12.sp, modifier = Modifier.width(84.dp)); Text(v, color = p.textPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** A titled glass row: a sideways preview, and "Show all" lays every card out in a grid. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> ExpandableRow(title: String, list: List<T>, tag: String, modifier: Modifier, card: @Composable (T) -> Unit) {
    val p = LocalMtPalette.current
    var open by rememberSaveable(tag) { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 180f else 0f, tween(if (dev.asfakul.yumeiro.ui.components.reducedMotion()) 0 else 220), label = "md_expand")
    GlassCard(modifier.testTag(tag)) {
        Row(
            Modifier.fillMaxWidth().clip(yuRound(10)).clickable(role = Role.Button, onClickLabel = title) { open = !open }.padding(bottom = 8.dp).testTag("${tag}_toggle"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, color = p.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.weight(1f))
            Text("${list.size}", color = p.textTertiary, fontSize = 12.sp)
            Icon(Icons.Default.ExpandMore, if (open) tr(R.string.md_show_less, "Show less") else tr(R.string.md_show_all, "Show all"), tint = p.textSecondary, modifier = Modifier.size(22.dp).rotate(turn))
        }
        AnimatedVisibility(!open, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) { items(list.take(12)) { card(it) } }
        }
        AnimatedVisibility(open, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { list.forEach { card(it) } }
        }
    }
}

@Composable
private fun PersonCard(name: String, role: String?, image: String?, voice: String? = null, voiceImage: String? = null) {
    val p = LocalMtPalette.current
    Column(Modifier.width(88.dp).semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(72.dp).clip(CircleShape).background(p.accent.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            dev.asfakul.yumeiro.ui.components.LogoGlyph(dev.asfakul.yumeiro.ui.icons.HugeIcons.UserCircle, p.textTertiary, 72.dp, fraction = 0.56f)
            image?.let { coil.compose.AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
            voiceImage?.let {
                coil.compose.AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.align(Alignment.BottomEnd).size(28.dp).clip(CircleShape).border(2.dp, p.background, CircleShape))
            }
        }
        Text(name, color = p.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 15.sp,
            modifier = Modifier.padding(top = 6.dp))
        role?.let { Text(it, color = p.textTertiary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        voice?.let { Text(it, color = p.accent, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

@Composable
private fun PosterCard(r: MediaDetails.Related, badge: String?, fallback: Kind, onOpen: ((Discovery.Rec) -> Unit)?) {
    val p = LocalMtPalette.current
    Column(Modifier.width(104.dp).clip(yuRound(14)).clickable(enabled = onOpen != null, role = Role.Button) { onOpen?.invoke(RichDetails.recOf(r, fallback)) }
        .semantics(mergeDescendants = true) {}.testTag("md_poster")) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(yuRound(14)).background(p.accent.copy(alpha = 0.12f))) {
            dev.asfakul.yumeiro.ui.components.LogoGlyph(dev.asfakul.yumeiro.ui.icons.HugeIcons.Image01, p.textTertiary, 104.dp, Modifier.align(Alignment.Center), fraction = 0.32f)
            r.cover?.let { coil.compose.AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
            badge?.let {
                Text(it, color = p.onAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp).clip(yuRound(8)).background(p.accent).padding(horizontal = 6.dp, vertical = 2.dp))
            }
        }
        Text(r.title, color = p.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 15.sp,
            modifier = Modifier.padding(top = 6.dp))
        MediaDetails.label(r.format)?.let { Text(it, color = p.textTertiary, fontSize = 11.sp, maxLines = 1) }
    }
}

/** The list a ranking belongs to (AniList, best first); a title opens through the person's sources. */
@Composable
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
private fun RankingSheet(r: MediaDetails.Ranking, kind: Kind, onDismiss: () -> Unit) {
    val p = LocalMtPalette.current
    val open = dev.asfakul.yumeiro.ui.screens.intel.LocalRecOpener.current
    val state = produceState<List<MediaDetails.Related>?>(null, r) { value = runCatching { MediaDetailService.rankingList(r, kind) }.getOrDefault(emptyList()) }
    dev.asfakul.yumeiro.ui.components.YuSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp).testTag("md_ranking_sheet")) {
            Text(rankingLabel(r).substringAfter(' '), color = p.textPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            MediaDetails.label(r.format)?.let { Text(it, color = p.textTertiary, fontSize = 12.sp) }
            Spacer(Modifier.height(10.dp))
            val list = state.value
            when {
                list == null -> dev.asfakul.yumeiro.ui.components.SkeletonList(rows = 6)
                list.isEmpty() -> Text(tr(R.string.couldnt_load, "Couldn't load"), color = p.textSecondary, fontSize = 13.sp, modifier = Modifier.padding(vertical = 24.dp))
                else -> androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().heightIn(max = 560.dp).testTag("md_ranking_list")) {
                    items(list.size) { i ->
                        val m = list[i]
                        Row(
                            Modifier.fillMaxWidth().clip(yuRound(12)).clickable(enabled = open != null) { onDismiss(); open?.invoke(RichDetails.recOf(m, kind)) }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("#${i + 1}", color = if (i + 1 == r.rank) p.accent else p.textTertiary, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.width(40.dp))
                            Box(Modifier.width(40.dp).aspectRatio(2f / 3f).clip(yuRound(8)).background(p.accent.copy(alpha = 0.12f))) {
                                m.cover?.let { coil.compose.AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                            }
                            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                Text(m.title, color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(listOfNotNull(MediaDetails.label(m.format), m.score?.let { "$it%" }).joinToString(" · "), color = p.textTertiary, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** r41 item 63: the tabs of a manga or novel page (Chapters first; a tab with nothing to show is left out). */
enum class RichTab(val id: String) {
    CHAPTERS("chapters"), OVERVIEW("overview"), CHARACTERS("characters"), STAFF("staff"), RELATIONS("relations"), SIMILAR("similar");

    companion object {
        fun available(d: MediaDetails?): List<RichTab> = if (d == null) listOf(CHAPTERS) else listOfNotNull(
            CHAPTERS, OVERVIEW, CHARACTERS.takeIf { d.characters.isNotEmpty() }, STAFF.takeIf { d.staff.isNotEmpty() },
            RELATIONS.takeIf { d.relations.isNotEmpty() }, SIMILAR.takeIf { d.recommendations.isNotEmpty() },
        )
    }
}

/** The tab strip of a manga or novel page (the title page's pill tabs). */
@Composable
fun RichTabRow(tabs: List<RichTab>, selected: RichTab, kind: Kind, onSelect: (RichTab) -> Unit) {
    if (tabs.size <= 1) return
    Row(
        Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(vertical = 8.dp).testTag("md_tabs"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        tabs.forEach { t ->
            val label = when (t) {
                RichTab.CHAPTERS -> tr(R.string.md_chapters, "Chapters")
                RichTab.OVERVIEW -> tr(R.string.md_overview, "Overview")
                RichTab.CHARACTERS -> tr(R.string.md_characters, "Characters")
                RichTab.STAFF -> tr(R.string.md_staff, "Staff")
                RichTab.RELATIONS -> tr(R.string.ds_relations, "Relations")
                RichTab.SIMILAR -> if (kind == Kind.NOVEL) tr(R.string.md_recommended_novels, "Recommended novels") else tr(R.string.md_recommended_manga, "Recommended manga")
            }
            dev.asfakul.yumeiro.ui.screens.online.PillTab(label, t == selected, "md_tab_${t.id}") { onSelect(t) }
        }
    }
}

/** The rich part of a manga or novel page for [tab] (not Chapters), without side gutters (the page has its own). */
fun LazyListScope.richTabItems(tab: RichTab, d: MediaDetails, progress: RichDetails.Progress?, showSynopsis: Boolean, onOpen: ((Discovery.Rec) -> Unit)?) {
    when (tab) {
        RichTab.CHAPTERS -> Unit
        RichTab.OVERVIEW -> richOverviewItems(d, progress, showSynopsis, gutter = false)
        RichTab.CHARACTERS -> richPeopleItems(d, onOpen, gutter = false, only = setOf("characters"))
        RichTab.STAFF -> richPeopleItems(d, onOpen, gutter = false, only = setOf("staff"))
        RichTab.RELATIONS -> richPeopleItems(d, onOpen, gutter = false, only = setOf("relations"))
        RichTab.SIMILAR -> richPeopleItems(d, onOpen, gutter = false, only = setOf("similar"))
    }
}
