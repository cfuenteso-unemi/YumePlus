/*
 * Yumeiro — Copyright (C) 2026 siamform
 * forkbycarl changes (2026-12-13): select several titles of the Reading shelf (like Aniyomi / Mihon).
 * Licensed under the GNU General Public License v3.0 or later.
 */
package dev.asfakul.yumeiro.fork

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.library.LibraryCategories
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.manga.MangaChapter
import dev.asfakul.yumeiro.sources.manga.MangaItem
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.sources.manga.MangaOffline
import dev.asfakul.yumeiro.ui.components.FilterPill
import dev.asfakul.yumeiro.ui.screens.library.CategoryPickSheet
import dev.asfakul.yumeiro.ui.screens.library.mangaCategoryKey
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/** The titles ticked on the shelf. While [active], a tap ticks instead of opening. */
class ShelfSelection {
    val keys = mutableStateListOf<String>()
    var active by mutableStateOf(false)

    fun start() { active = true }
    fun toggle(key: String) { if (key in keys) keys.remove(key) else keys.add(key) }
    fun selectAll(all: List<String>) { keys.clear(); keys.addAll(all) }
    fun clear() { keys.clear(); active = false }
}

@Composable
fun rememberShelfSelection(): ShelfSelection = remember { ShelfSelection() }

/** The tick on a cover while selecting. Goes inside the card's cover. */
@Composable
fun SelectionMark(selected: Boolean) {
    Box(
        Modifier.fillMaxSize().then(if (selected) Modifier.background(SpotifyGreen.copy(alpha = 0.30f)) else Modifier),
        contentAlignment = Alignment.TopEnd,
    ) {
        Icon(
            if (selected) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank, null,
            tint = if (selected) SpotifyGreen else Color.White,
            modifier = Modifier.padding(6.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)).padding(2.dp).size(20.dp),
        )
    }
}

private fun seenUrls(seen: Map<String, JSONObject>, key: String): List<String> {
    val a = seen[key]?.optJSONArray("urls") ?: return emptyList()
    return (0 until a.length()).map { a.getString(it) }
}

private suspend fun liveChapters(e: MangaLibrary.Entry): List<MangaChapter> {
    val p = SourceHub.manga(e.providerId) ?: return emptyList()
    return withTimeoutOrNull(30_000) { runCatching { p.chapters(e.url) }.getOrNull() }.orEmpty()
}

private fun mangaItem(e: MangaLibrary.Entry) = MangaItem(e.providerId, e.url, e.title, e.cover)

/**
 * Actions for the ticked titles: mark read / unread, download the unread ones, set categories, and migrate (one title).
 * [shown] are the titles on screen (for "Todos"), [all] every saved title.
 */
@Composable
fun ShelfSelectionBar(
    sel: ShelfSelection, shown: List<MangaLibrary.Entry>, all: List<MangaLibrary.Entry>,
    seen: Map<String, JSONObject>, categories: LibraryCategories.Data,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var pickCategories by remember { mutableStateOf(false) }
    var migrating by remember { mutableStateOf(false) }
    val chosen = all.filter { it.key in sel.keys }
    BackHandler(enabled = sel.active) { sel.clear() }

    fun launchAction(done: suspend () -> String) {
        if (busy || chosen.isEmpty()) return
        busy = true
        scope.launch {
            val message = runCatching { done() }.getOrElse { "No se pudo completar: ${it.message ?: it.javaClass.simpleName}" }
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            busy = false
            sel.clear()
        }
    }

    if (pickCategories) {
        val shared = chosen.map { categories.of(mangaCategoryKey(it)) }.reduceOrNull { a, b -> a intersect b } ?: emptySet()
        CategoryPickSheet(
            LibraryCategories.Domain.MANGA, "${chosen.size} títulos · reemplaza sus categorías", shared,
            onDismiss = { pickCategories = false }, onRemove = null,
        ) { picked ->
            LibraryCategories.Store.update(context, LibraryCategories.Domain.MANGA) { d ->
                chosen.fold(d) { acc, e -> acc.assign(mangaCategoryKey(e), picked.toSet()) }
            }
            sel.clear()
        }
    }
    if (migrating && chosen.isNotEmpty()) {
        if (chosen.size == 1) {
            SourceMigrationSheet(chosen.first(), onDismiss = { migrating = false }, onDone = { sel.clear() })
        } else {
            MassMigrationSheet(chosen, onDismiss = { migrating = false }, onDone = { sel.clear() })
        }
    }

    Column(Modifier.fillMaxWidth().testTag("fork_selection_bar")) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (busy) "Trabajando…" else "${chosen.size} seleccionados", color = TextPrimary, fontSize = 14.sp,
                fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { sel.selectAll(shown.map { it.key }) }) { Text("Todos", color = SpotifyGreen) }
            IconButton(onClick = { sel.clear() }) { Icon(Icons.Filled.Close, "Salir de la selección", tint = TextPrimary) }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterPill("Marcar leído", false, {
                launchAction {
                    val work = withContext(Dispatchers.IO) { chosen.map { e -> e to seenUrls(seen, e.key).ifEmpty { liveChapters(e).map { it.url } } } }
                    work.forEach { (e, urls) -> MangaLibrary.markRead(context, mangaItem(e), urls, true) }
                    "Marcados como leídos: ${work.size} títulos"
                }
            }, icon = Icons.Filled.DoneAll)
            FilterPill("Marcar no leído", false, {
                launchAction {
                    chosen.forEach { e -> MangaLibrary.markRead(context, mangaItem(e), e.readChapters, false) }
                    "Marcados como no leídos: ${chosen.size} títulos"
                }
            })
            FilterPill("Descargar", false, {
                launchAction {
                    val queued = withContext(Dispatchers.IO) {
                        var n = 0
                        chosen.forEach { e ->
                            val provider = SourceHub.manga(e.providerId) ?: return@forEach
                            val read = e.readChapters.toSet()
                            val fresh = liveChapters(e).filter { it.url !in read }
                                .distinctBy { if (it.number < 0) it.url else it.number.toString() }
                                .sortedBy { it.number }.take(UpdateOptions.MAX_AUTO)
                            fresh.forEach { MangaOffline.enqueue(context, provider, mangaItem(e), it); n++ }
                        }
                        n
                    }
                    "Descargando $queued capítulos"
                }
            }, icon = Icons.Filled.Download)
            FilterPill("Categoría", false, { if (chosen.isNotEmpty()) pickCategories = true }, icon = Icons.Filled.Folder)
            if (chosen.isNotEmpty()) FilterPill(if (chosen.size > 1) "Migrar (${chosen.size})" else "Migrar fuente", false, { migrating = true })
        }
    }
}
