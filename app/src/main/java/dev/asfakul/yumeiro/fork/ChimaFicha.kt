/*
 * Yumeiro — Copyright (C) 2026 siamform
 * forkbycarl changes (2026-12-13): the anime / series title page uses the manga page's pieces (same header, same
 * action row, same menu), drawn with Yumeiro's theme.
 * Licensed under the GNU General Public License v3.0 or later.
 */
package dev.asfakul.yumeiro.fork
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.draw.drawWithContent

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.online.NewEpisodesWorker
import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.online.OnlineNextAiring
import dev.asfakul.yumeiro.online.meta.DetailFacts
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary

@Composable
internal fun TitleSynopsis(
    titleKey: String,
    text: String,
    modifier: Modifier = Modifier,
) {
    var expanded by androidx.compose.runtime.saveable.rememberSaveable(titleKey) { mutableStateOf(false) }
    Column(modifier.fillMaxWidth().animateContentSize()) {
        Text("Sinopsis", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Text(
            text, color = TextSecondary, fontSize = 14.sp, lineHeight = 21.sp,
            maxLines = if (expanded) Int.MAX_VALUE else 3,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = if (expanded) Modifier else Modifier.drawWithContent {
                drawContent()
                if (size.height > 45.dp.toPx()) drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(androidx.compose.ui.graphics.Color.Transparent, androidx.compose.ui.graphics.Color.Black.copy(alpha = .15f)),
                    startY = size.height * .7f, endY = size.height))
            },
        )
        androidx.compose.material3.TextButton(onClick = { expanded = !expanded }) {
            Text(if (expanded) "Ver menos" else "Ver más", color = SpotifyGreen, fontSize = 12.sp)
        }
    }
}

@Composable
internal fun TitleExtras(titleKey: String, label: String = "Notas y recomendaciones", content: @Composable () -> Unit) {
    var expanded by androidx.compose.runtime.saveable.rememberSaveable(titleKey) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        androidx.compose.material3.TextButton(onClick = { expanded = !expanded }) {
            Text(if (expanded) "Ocultar $label" else label, color = SpotifyGreen)
        }
        if (expanded) content()
    }
}

/** Spanish label of a My List status, as the manga page words its own. */
internal fun listStatusLabel(status: OnlineBookmarks.Status): String = when (status) {
    OnlineBookmarks.Status.WATCHING -> "Viendo"
    OnlineBookmarks.Status.PLAN -> "Ver después"
    OnlineBookmarks.Status.ON_HOLD -> "En pausa"
    OnlineBookmarks.Status.COMPLETED -> "Completado"
    OnlineBookmarks.Status.DROPPED -> "Abandonado"
    OnlineBookmarks.Status.NONE -> "En biblioteca"
}

/** Short text for the next episode, like [nextChapterText]: "Hoy", "1 día", "3 días" or "Sin datos". Pure. */
internal fun nextEpisodeShort(next: OnlineNextAiring?, now: Long = System.currentTimeMillis()): String {
    val at = next?.unixTime?.takeIf { it > 0 }?.times(1000) ?: return "Sin datos"
    if (at < now - 6 * 3_600_000L) return "Sin datos"
    val days = ((at - now).coerceAtLeast(0L) + 86_399_999L) / 86_400_000L
    return when {
        days <= 0L -> "Hoy"
        days == 1L -> "1 día"
        else -> "$days días"
    }
}

internal fun videoWebUrl(url: String, baseUrl: String?): String? =
    dev.asfakul.yumeiro.online.UrlFix.normalize(url, baseUrl)
        .takeIf { dev.asfakul.yumeiro.online.UrlFix.isHttp(it) }

/**
 * The manga page's action row for anime and series: My List (its status when listed, a tap picks another one) ·
 * next episode · tracking · website. Same pieces as [MangaActionRow], so both pages look alike.
 */
@Composable
fun VideoActionRow(d: OnlineDetail, tracking: @Composable () -> Unit) {
    val context = LocalContext.current
    val webUrl = remember(d.api, d.url) {
        val base = dev.asfakul.yumeiro.online.ExtensionManager.provider(d.api)?.mainUrl
        videoWebUrl(d.url, base)
    }
    val items by OnlineBookmarks.items.collectAsState()
    val b = items.firstOrNull { it.api == d.api && it.url == d.url }?.takeIf { it.listed }
    // 2.6.4: saving a title asks which categories it goes in.
    var ask by remember { mutableStateOf(false) }
    var newSave by remember { mutableStateOf(false) }
    var statusMenu by remember { mutableStateOf(false) }
    if (ask) dev.asfakul.yumeiro.ui.screens.library.SaveCategoryPrompt(
        dev.asfakul.yumeiro.library.LibraryCategories.Domain.VIDEO, d.name, d.api + "|" + d.url,
        newlySaved = newSave, onRemove = { OnlineBookmarks.remove(context, d.api, d.url) },
    ) { ask = false }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 6.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.weight(1f)) {
            Row(Modifier.fillMaxWidth()) {
                TitleAction(b?.let { listStatusLabel(it.status) } ?: "Añadir", "video_save", {
                    newSave = b == null
                    if (b == null) ask = OnlineBookmarks.toggle(context, OnlineItem(d.name, d.url, d.api, d.posterUrl, d.posterHeaders, d.type), NewEpisodesWorker.episodeCount(d))
                    else statusMenu = true
                }, onLong = {
                    newSave = b == null
                    if (newSave) OnlineBookmarks.save(context, OnlineItem(d.name, d.url, d.api, d.posterUrl, d.posterHeaders, d.type))
                    ask = true
                }) {
                    Icon(if (b != null) Icons.Default.Favorite else Icons.Default.FavoriteBorder, null, tint = if (b != null) SpotifyGreen else TextPrimary)
                }
            }
            DropdownMenu(expanded = statusMenu, onDismissRequest = { statusMenu = false }) {
                OnlineBookmarks.Status.picks.forEach { st ->
                    DropdownMenuItem(
                        text = { Text(listStatusLabel(st), fontWeight = if (b?.status == st) FontWeight.Bold else FontWeight.Normal) },
                        leadingIcon = { if (b?.status == st) Icon(Icons.Default.Check, null, tint = SpotifyGreen) },
                        onClick = { statusMenu = false; OnlineBookmarks.setStatus(context, d.api, d.url, st) },
                    )
                }
                DropdownMenuItem(text = { Text("Quitar de la biblioteca") }, onClick = {
                    statusMenu = false
                    OnlineBookmarks.toggle(context, OnlineItem(d.name, d.url, d.api, d.posterUrl, d.posterHeaders, d.type))
                })
            }
        }
        TitleAction(nextEpisodeShort(d.nextAiring), "video_next_episode", {
            AppMessages.success(context, DetailFacts.nextAiringText(d.nextAiring, System.currentTimeMillis()) ?: "La fuente no da la fecha del próximo episodio")
        }) { Icon(Icons.Default.HourglassEmpty, null, tint = TextPrimary) }
        Column(Modifier.weight(1f).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.height(40.dp), contentAlignment = Alignment.Center) { tracking() }
            Text("Seguimiento", color = TextSecondary, fontSize = 11.sp, maxLines = 1)
        }
        if (webUrl != null) TitleAction("Web", "video_open_browser", { WebOpen.open(context, webUrl) }) {
            Icon(Icons.Default.Public, null, tint = TextPrimary)
        }
    }
}

/** The "⋮" menu of an anime / series page, like [MangaTitleMenu]. A null action is not listed. */
@Composable
fun VideoTitleMenu(
    d: OnlineDetail,
    onMarkAll: ((Boolean) -> Unit)?,
) {
    val context = LocalContext.current
    val items by OnlineBookmarks.items.collectAsState()
    val saved = items.firstOrNull { it.api == d.api && it.url == d.url }
    val fav = saved?.favorite == true
    var open by remember { mutableStateOf(false) }
    var categories by remember { mutableStateOf(false) }
    if (categories) dev.asfakul.yumeiro.ui.screens.library.SaveCategoryPrompt(
        dev.asfakul.yumeiro.library.LibraryCategories.Domain.VIDEO, d.name, d.api + "|" + d.url,
    ) { categories = false }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.testTag("video_menu")) {
            Icon(Icons.Default.MoreVert, "Más opciones", tint = TextPrimary)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            @Composable
            fun entry(text: String, action: () -> Unit) =
                DropdownMenuItem(text = { Text(text) }, onClick = { open = false; action() })
            entry(if (fav) "Quitar de favoritos" else "Añadir a favoritos") {
                val c = OnlineBookmarks.toggleFavorite(context, OnlineItem(d.name, d.url, d.api, d.posterUrl, d.posterHeaders, d.type))
                AppMessages.show(context, if (c == OnlineBookmarks.Change.ADDED) "Añadido a favoritos" else "Quitado de favoritos")
            }
            entry("Editar categorías") {
                if (saved?.listed != true) OnlineBookmarks.toggle(context, OnlineItem(d.name, d.url, d.api, d.posterUrl, d.posterHeaders, d.type), NewEpisodesWorker.episodeCount(d))
                categories = true
            }
            entry("Compartir") { shareTitle(context, d.name, d.url.takeIf { it.startsWith("http") }) }
            onMarkAll?.let { mark ->
                entry("Marcar todo como visto") { mark(true) }
                entry("Marcar todo como no visto") { mark(false) }
            }
        }
    }
}

/** forkbycarl: the novel's own page on its site (paths from LNReader plugins are relative to the site). Pure. */
fun novelWebUrl(site: String?, path: String): String? {
    val p = path.trim()
    if (p.startsWith("http://", ignoreCase = true) || p.startsWith("https://", ignoreCase = true)) return p
    val base = site?.trim()?.takeIf { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) } ?: return null
    return if (p.isEmpty()) base else base.trimEnd('/') + "/" + p.trimStart('/')
}
