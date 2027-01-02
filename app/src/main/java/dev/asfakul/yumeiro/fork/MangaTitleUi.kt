/*
 * Yumeiro — Copyright (C) 2026 siamform
 * forkbycarl changes (2026-12-12): manga title page pieces in the style of Aniyomi / Mihon / Chimahon,
 * drawn with Yumeiro's theme.
 * Licensed under the GNU General Public License v3.0 or later.
 */
package dev.asfakul.yumeiro.fork

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import dev.asfakul.yumeiro.ui.components.GlassOutlinedButton as OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.manga.MangaChapter
import dev.asfakul.yumeiro.sources.manga.MangaItem
import dev.asfakul.yumeiro.sources.manga.MangaProvider
import dev.asfakul.yumeiro.ui.screens.manga.MangaCoverImage
import dev.asfakul.yumeiro.ui.screens.online.SoftBackdrop
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.yuRound
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Cover over its own blurred picture, with title, author, status and source. */
@Composable
fun MangaTitleHeader(
   providerId: String,
   cover: String?,
   title: String,
   author: String?,
   status: String?,
   source: String?,
   onCoverClick: () -> Unit = {},
   metadata: List<String> = emptyList(),
   banner: String? = null,
   titleKey: String? = null,
   revision: Int = 0,
   description: String = "",
   sourceUrl: String = "",
   catalogueScore: String? = null,
) {
    val hub by SourceHub.state.collectAsState()
    val headers = remember(providerId, hub.generation) { runCatching { SourceHub.manga(providerId)?.coverHeaders() }.getOrNull().orEmpty() }
    TitleHeader(
        headers, cover, title, author, status, source,
        banner = banner,
        onCoverClick = onCoverClick,
        poster = {
            Box(Modifier.fillMaxSize().testTag("manga_title_cover")) {
                MangaCoverImage(providerId, cover, Modifier.fillMaxSize(), titleKey = titleKey)
            }
        },
        details = {
            TitleMetadataChips(metadata)
            if (catalogueScore != null) TitleMetadataChips(listOf(catalogueScore))
            else ReadingCatalogueScore(title, novel = false, revision = revision, description = description, url = sourceUrl)
        },
    )
}

internal fun titleSourceMetadata(source: String?, language: String?, count: String? = null): List<String> =
    listOfNotNull(
        source?.trim()?.takeIf { it.isNotEmpty() },
        language?.trim()?.takeIf { it.isNotEmpty() && !it.equals("all", ignoreCase = true) }?.uppercase(Locale.ROOT),
        count?.trim()?.takeIf { it.isNotEmpty() },
    ).distinct()

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TitleMetadataChips(labels: List<String>) {
    val visible = labels.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    if (visible.isEmpty()) return
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp).testTag("title_source_metadata"),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        visible.forEach { label ->
            Surface(color = GlassFill, shape = yuRound(8)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                    val brand = dev.asfakul.yumeiro.ui.components.BrandMarks
                    if (label.contains("/10")) brand.ratingKey(label.substringBeforeLast(" ").let {
                        if (it == "MAL") "MyAnimeList" else it
                    })?.let { key ->
                        dev.asfakul.yumeiro.ui.components.BrandMark(key, "", brand.ratingTint(key), size = 16.dp, modifier = Modifier)
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(label, color = TextSecondary, fontSize = 11.sp)
                }
            }
        }
    }
}

/** The shared title header used by manga, anime, series, and novels. */
@Composable
fun TitleHeader(
    headers: Map<String, String>,
    cover: String?,
    title: String,
    author: String?,
    status: String?,
    source: String?,
    poster: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    onCoverClick: (() -> Unit)? = null,
    titleTag: String? = null,
    toolbar: (@Composable RowScope.() -> Unit)? = null,
    backdrop: (@Composable () -> Unit)? = null,
    banner: String? = null,
    bannerOverlay: (@Composable () -> Unit)? = null,
    backdropHeight: androidx.compose.ui.unit.Dp = when {
        banner != null -> 112.dp
        cover != null -> 64.dp
        else -> 0.dp
    },
    details: @Composable ColumnScope.() -> Unit = {},
) {
    Box(modifier.fillMaxWidth().clip(yuRound(18))) {
        if (banner == null) SoftBackdrop(cover, headers, Modifier.matchParentSize())
        else coil.compose.AsyncImage(
            model = banner, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier.matchParentSize().testTag("title_custom_banner"),
        )
        if (backdrop != null) Box(Modifier.matchParentSize()) { backdrop() }
        val scrim = MaterialTheme.colorScheme.background.copy(alpha = 0.88f)
        Box(Modifier.matchParentSize().then(
            if (backdropHeight > 0.dp) Modifier.drawWithCache {
                val fade = androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(androidx.compose.ui.graphics.Color.Transparent, scrim), endY = backdropHeight.toPx(),
                )
                onDrawBehind { drawRect(fade) }
            } else Modifier.background(scrim)
        ))
        bannerOverlay?.invoke()
        Column(Modifier.fillMaxWidth().padding(top = backdropHeight).padding(if (toolbar == null) 14.dp else 8.dp)) {
            if (toolbar != null) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).statusBarsPadding(),
                    verticalAlignment = Alignment.CenterVertically,
                    content = toolbar,
                )
                Spacer(Modifier.height(8.dp))
            }
            Row(Modifier.fillMaxWidth().padding(if (toolbar == null) 0.dp else 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.width(112.dp).aspectRatio(0.7f).clip(yuRound(12)).background(GlassFill)
                        .then(if (onCoverClick != null) Modifier.clickable(onClick = onCoverClick) else Modifier)
                        .testTag("shared_title_cover"),
                    contentAlignment = Alignment.Center,
                ) {
                    poster()
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    if (title.isNotEmpty()) Text(
                        title, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 20.sp,
                        lineHeight = 25.sp, maxLines = 4, overflow = TextOverflow.Ellipsis,
                        modifier = titleTag?.let(Modifier::testTag) ?: Modifier,
                    ) else dev.asfakul.yumeiro.ui.components.SkeletonBlock(180.dp, 22.dp)
                    author?.takeIf { it.isNotBlank() }?.let {
                        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Person, null, tint = TextSecondary, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(it, color = TextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    val icon = remember(status) { statusIconFor(status) }
                    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(icon, null, modifier = Modifier.size(16.dp),
                            tint = if (icon == Icons.Rounded.Upcoming) dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current.accentBright else TextSecondary)
                        val label = status?.replace('_', ' ')?.takeIf { it.isNotBlank() } ?: "Desconocido"
                        Text(listOfNotNull(label, source).joinToString(" • "), color = TextSecondary,
                            fontSize = 12.sp, modifier = Modifier.padding(start = 5.dp))
                    }
                    details()
                }
            }
        }
    }
}

/** Short text for the next expected chapter: "Hoy", "3 días", "Atrasado" or "Sin datos". */
fun nextChapterText(chapters: List<MangaChapter>?, now: Long = System.currentTimeMillis()): String {
    val today = ChapterCalendar.localDay(now)
    val p = ChapterCalendar.predict(chapters.orEmpty().map { it.dateUpload }, today) ?: return "Sin datos"
    val left = p.day - today
    return when {
        p.late -> "Atrasado"
        left <= 0L -> "Hoy"
        left == 1L -> "1 día"
        else -> "$left días"
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun RowScope.TitleAction(label: String, tag: String, onClick: () -> Unit, onLong: (() -> Unit)? = null, icon: @Composable () -> Unit) {
    Column(
        Modifier.weight(1f).clip(yuRound(12)).combinedClickable(onClick = onClick, onLongClick = onLong).padding(vertical = 4.dp).testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { icon() }
        Text(label, color = TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** In library · next chapter · tracking · website. */
@Composable
fun MangaActionRow(
    saved: Boolean,
    onToggleSaved: () -> Unit,
    onCategories: (() -> Unit)? = null,
    nextText: String,
    onNext: () -> Unit,
    onWeb: (() -> Unit)?,
    tracking: @Composable () -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.Top) {
        TitleAction(if (saved) "En biblioteca" else "Añadir", "manga_save", onToggleSaved, onCategories) {
            Icon(if (saved) Icons.Default.Favorite else Icons.Default.FavoriteBorder, null, tint = if (saved) SpotifyGreen else TextPrimary)
        }
        TitleAction(nextText, "manga_next_chapter", onNext) { Icon(Icons.Default.HourglassEmpty, null, tint = TextPrimary) }
        Column(Modifier.weight(1f).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.height(40.dp), contentAlignment = Alignment.Center) { tracking() }
            Text("Seguimiento", color = TextSecondary, fontSize = 11.sp, maxLines = 1)
        }
        if (onWeb != null) TitleAction("Web", "manga_open_browser", onWeb) { Icon(Icons.Default.Public, null, tint = TextPrimary) }
    }
}

/** Genres as chips; a tap searches that genre. */
@Composable
fun MangaGenreChips(genres: List<String>, onTap: ((String) -> Unit)?) {
    LazyRow(Modifier.fillMaxWidth().padding(top = 8.dp).testTag("manga_genres"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(genres, key = { it }) { g ->
            val base = Modifier.clip(yuRound(10)).background(GlassFill)
            Text(
                g, color = TextSecondary, fontSize = 12.sp,
                modifier = (if (onTap != null) base.clickable { onTap(g) } else base).padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
    }
}

/** The "⋮" menu of the title page. A null action is not listed. */
@Composable
fun MangaTitleMenu(
    onRefresh: () -> Unit,
    onCategories: () -> Unit,
    onMigrate: (() -> Unit)?,
    onShare: () -> Unit,
    onMarkAll: ((Boolean) -> Unit)?,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.testTag("manga_menu")) {
            Icon(Icons.Default.MoreVert, "Más opciones", tint = TextPrimary)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            @Composable
            fun entry(text: String, action: () -> Unit) =
                DropdownMenuItem(text = { Text(text) }, onClick = { open = false; action() })
            entry("Actualizar", onRefresh)
            entry("Editar categorías", onCategories)
            onMigrate?.let { entry("Migrar de fuente", it) }
            entry("Compartir", onShare)
            onMarkAll?.let { mark ->
                entry("Marcar todo como leído") { mark(true) }
                entry("Marcar todo como no leído") { mark(false) }
            }
        }
    }
}

private val TITLE_WORD_SEPARATOR = Regex("[^\\p{L}\\p{N}]+")

fun shareTitle(context: Context, title: String, url: String?) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, listOfNotNull(title, url).joinToString("\n"))
    runCatching { context.startActivity(Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** Titles of the same source that share a word of the name. Empty when the source finds nothing. */
suspend fun relatedTitles(provider: MangaProvider, title: String, url: String): List<MangaItem> = withContext(Dispatchers.IO) {
    val words = title.split(TITLE_WORD_SEPARATOR).filter { it.length >= 4 }.distinctBy { it.lowercase() }.take(2)
    val queries = words.ifEmpty { listOf(title) }
    val found = ArrayList<MangaItem>()
    for (q in queries) {
        try {
            withTimeoutOrNull(20_000) { provider.search(q, 1).items }?.let { found.addAll(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // One word failing keeps what the other found.
        }
    }
    found.filter { it.url != url }.distinctBy { it.url }.take(20)
}

/** The "Suggestions" row: asked for with a button, so opening a title costs the source nothing extra. */
@Composable
fun MangaRelatedRow(
    asked: Boolean,
    onAsk: () -> Unit,
    list: List<MangaItem>?,
    inLibrary: Set<String>,
    onOpen: (MangaItem) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        if (!asked) {
            OutlinedButton(onClick = onAsk, shape = yuRound(20), modifier = Modifier.fillMaxWidth().testTag("manga_related_ask")) {
                Text("Ver sugerencias de esta fuente  →", color = SpotifyGreen)
            }
            return@Column
        }
        Text("Sugerencias", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(bottom = 8.dp))
        when {
            list == null -> Text("Buscando…", color = TextSecondary, fontSize = 13.sp)
            list.isEmpty() -> Text("La fuente no encontró títulos parecidos.", color = TextTertiary, fontSize = 13.sp)
            else -> LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(list, key = { it.url }) { m ->
                    Column(Modifier.width(96.dp).clickable { onOpen(m) }) {
                        Box(Modifier.fillMaxWidth().aspectRatio(0.7f).clip(yuRound(10)).background(GlassFill)) {
                            MangaCoverImage(m.providerId, m.cover, Modifier.fillMaxSize())
                            if (m.url in inLibrary) Text(
                                "En biblioteca", color = TextPrimary, fontSize = 9.sp,
                                modifier = Modifier.padding(4.dp).clip(yuRound(6)).background(MaterialTheme.colorScheme.background.copy(alpha = 0.85f))
                                    .padding(horizontal = 5.dp, vertical = 2.dp),
                            )
                        }
                        Text(m.title, color = TextSecondary, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }
    }
}

/** "Hoy", "Ayer", "Hace 3 días", or the date for older chapters. */
fun chapterDateText(ms: Long, now: Long = System.currentTimeMillis()): String {
    val days = ChapterCalendar.localDay(now) - ChapterCalendar.localDay(ms)
    return when {
        days == 0L -> "Hoy"
        days == 1L -> "Ayer"
        days in 2L..6L -> "Hace $days días"
        else -> DateFormat.getDateInstance().format(Date(ms))
    }
}

/**
 * One chapter. With the cover view on it is a card like the anime episode list (the title's cover, the chapter's name
 * and details, the download button); otherwise flat like Mihon: an accent dot while unread. The download button goes
 * in [trailing].
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun MangaChapterLine(
    name: String,
    read: Boolean,
    meta: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    thumb: (@Composable () -> Unit)? = null,
    trailing: @Composable () -> Unit,
) {
    if (thumb != null && ChapterView.withCover(LocalContext.current)) {
        Surface(
            shape = yuRound(16), color = GlassFill,
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(yuRound(16))
                .combinedClickable(onClick = onClick, onLongClick = onLongClick).testTag("manga_chapter"),
        ) {
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(72.dp).aspectRatio(0.72f).clip(yuRound(10)).background(GlassFill)) { thumb() }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(name, color = if (read) TextTertiary else TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (meta.isNotEmpty()) Text(meta, color = TextTertiary, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                    Text(if (read) "Leído" else "Sin leer", color = if (read) TextTertiary else SpotifyGreen, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 2.dp))
                }
                trailing()
            }
        }
        return
    }
    Row(
        Modifier.fillMaxWidth().clip(yuRound(10)).combinedClickable(onClick = onClick, onLongClick = onLongClick).testTag("manga_chapter"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(start = 4.dp, end = 8.dp, top = 10.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!read) {
                    Box(Modifier.size(7.dp).clip(yuRound(4)).background(SpotifyGreen))
                    Spacer(Modifier.width(7.dp))
                }
                Text(name, color = if (read) TextTertiary else TextPrimary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (meta.isNotEmpty()) Text(meta, color = TextTertiary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
        trailing()
    }
}

@Composable
internal fun ReadingCatalogueScore(title: String, novel: Boolean, revision: Int, description: String = "", url: String = "") {
    val days = dev.asfakul.yumeiro.online.meta.MetadataPolicy.days(androidx.compose.ui.platform.LocalContext.current)
    val score by androidx.compose.runtime.produceState<String?>(null, title, novel, revision, description, url) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            dev.asfakul.yumeiro.online.meta.MangaFacts.searchNames(title, description, url).firstNotNullOfOrNull {
                dev.asfakul.yumeiro.online.meta.TitleFacts.readingScore(it, novel, revision > 0, days)
            }
        }
    }
    score?.let { TitleMetadataChips(listOf(it)) }
}

internal fun statusIconFor(status: String?): androidx.compose.ui.graphics.vector.ImageVector {
    val key = java.text.Normalizer.normalize(status.orEmpty(), java.text.Normalizer.Form.NFD)
        .lowercase().filter(Char::isLetter)
    return when (key) {
        "enemision", "enpublicacion", "airing", "currentlyairing", "publishing", "ongoing", "releasing", "encurso" -> Icons.Rounded.Schedule
        "finalizado", "finalizados", "finalizada", "completado", "completados", "completada", "finished", "completed", "finishedairing", "ended" -> Icons.Rounded.DoneAll
        "enpausa", "hiatus", "onhiatus", "pausado", "pausada", "paused" -> Icons.Rounded.PauseCircleOutline
        "cancelado", "cancelada", "cancelled", "canceled", "discontinued", "dropped" -> Icons.Rounded.Cancel
        "proximamente", "notyetreleased", "notyetaired", "upcoming", "tba", "anunciado", "comingsoon", "porestrenar" -> Icons.Rounded.Upcoming
        else -> Icons.Rounded.HelpOutline
    }
}
