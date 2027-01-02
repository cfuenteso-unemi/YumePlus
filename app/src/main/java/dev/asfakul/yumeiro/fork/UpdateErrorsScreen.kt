/*
 * Yumeiro — Copyright (C) 2026 siamform
 * forkbycarl changes (2026-12-12): "Errores de actualización" page (like Mihon / Chimahon), grouped by error.
 * Licensed under the GNU General Public License v3.0 or later.
 */
package dev.asfakul.yumeiro.fork

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Movie
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.sources.novel.NovelImageHeaders
import dev.asfakul.yumeiro.sources.novel.NovelLibrary
import dev.asfakul.yumeiro.ui.screens.manga.MangaCoverImage
import dev.asfakul.yumeiro.ui.screens.online.PosterImage
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.yuRound
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Titles the last updates could not check, grouped by the error (like Mihon's "Update errors"): cover, title and
 * source of each, tap to open the title, X to forget one. The same list feeds the red button in Novedades.
 */
@Composable
fun UpdateErrorsPage(
    onOpenTitle: (OnlineItem) -> Unit,
    onOpenManga: (provider: String, url: String, title: String, cover: String?) -> Unit,
    onOpenNovel: (plugin: String, path: String, title: String, cover: String?) -> Unit,
) {
    val context = LocalContext.current
    val palette = LocalMtPalette.current
    val scope = rememberCoroutineScope()
    val profile by Profiles.currentFlow.collectAsState()
    val changes by UpdateFailures.changes.collectAsState()
    val failures by produceState(emptyList<UpdateFailures.Failure>(), changes, profile) {
        value = withContext(Dispatchers.IO) {
            MangaLibrary.load(context)
            OnlineBookmarks.ensureLoaded(context)
            NovelLibrary.ensureLoaded(context)
            UpdateFailures.prune(context, mapOf(
                "manga" to MangaLibrary.entries.value.filter { it.saved }.map { it.key }.toSet(),
                "anime" to OnlineBookmarks.items.value.map { it.key }.toSet(),
                "novel" to NovelLibrary.entries.value.filterValues { it.saved }.keys,
            ))
        }
    }
    val manga by MangaLibrary.entries.collectAsState()
    val bookmarks by OnlineBookmarks.items.collectAsState()
    val novels by NovelLibrary.entries.collectAsState()
    val kindGroups = remember(failures) { UpdateFailures.byKind(failures) }

    Column(Modifier.fillMaxSize().testTag("fork_update_errors")) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (failures.isEmpty()) "Sin errores" else "${failures.size} títulos con error",
                color = palette.textPrimary, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f),
            )
            if (failures.isNotEmpty()) {
                TextButton(onClick = {
                    kindGroups.forEach { (kind, list) -> UpdateRepair.run(context, kind, list.mapTo(LinkedHashSet()) { it.id }) }
                    Toast.makeText(context, "Reparando fallos…", Toast.LENGTH_SHORT).show()
                }, modifier = Modifier.testTag("fork_update_errors_repair_all")) { Text("Reparar fallos") }
                TextButton(onClick = {
                    scope.launch(Dispatchers.IO) { listOf("manga", "anime", "novel").forEach { UpdateFailures.clearAll(context, it) } }
                }) { Text("Borrar todo", color = palette.danger) }
            }
        }
        if (failures.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No hay errores de actualización.", color = palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                kindGroups.forEach { (kind, kindList) ->
                    item(key = "kind|$kind") {
                        FailureKindHeader(
                            kind, kindList.size,
                            onRepair = {
                                UpdateRepair.run(context, kind, kindList.mapTo(LinkedHashSet()) { it.id })
                                Toast.makeText(context, "Reparando ${kindLabel(kind).lowercase()}…", Toast.LENGTH_SHORT).show()
                            },
                        )
                    }
                    kindList.groupBy { it.message }.map { it.key to it.value }
                        .sortedByDescending { it.second.size }
                        .forEach { (message, list) ->
                            item(key = "h|$kind|$message") { ErrorHeader(message, list.size) }
                            items(list, key = { it.kind + "|" + it.id }) { f ->
                                ErrorRow(
                                    f, manga, bookmarks, novels, scope, onOpenTitle, onOpenManga, onOpenNovel,
                                    onDelete = { scope.launch(Dispatchers.IO) { UpdateFailures.clear(context, f.kind, f.id) } },
                                )
                            }
                        }
                    }
            }
        }
    }
}

private fun kindLabel(kind: String): String = when (kind) {
    "anime" -> "Anime"
    "novel" -> "Novelas"
    else -> "Manga"
}

@Composable
private fun FailureKindHeader(kind: String, count: Int, onRepair: () -> Unit) {
    val palette = LocalMtPalette.current
    Row(
        Modifier.fillMaxWidth().background(palette.surfaceContainer)
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)
            .testTag("fork_update_errors_kind_$kind"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("${kindLabel(kind)} · $count", color = palette.textPrimary, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        TextButton(onClick = onRepair, modifier = Modifier.testTag("fork_update_errors_repair_$kind")) {
            Text("Reintentar")
        }
    }
}

@Composable
private fun ErrorHeader(message: String, count: Int) {
    val palette = LocalMtPalette.current
    Row(
        Modifier.fillMaxWidth().background(palette.surfaceContainer).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(message, color = palette.textPrimary, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Box(Modifier.background(palette.danger, CircleShape).padding(horizontal = 8.dp, vertical = 2.dp)) {
            Text(count.toString(), color = palette.surface, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun ErrorRow(
    f: UpdateFailures.Failure,
    manga: List<MangaLibrary.Entry>,
    bookmarks: List<OnlineBookmarks.Bookmark>,
    novels: Map<String, NovelLibrary.Entry>,
    scope: CoroutineScope,
    onOpenTitle: (OnlineItem) -> Unit,
    onOpenManga: (String, String, String, String?) -> Unit,
    onOpenNovel: (String, String, String, String?) -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    val palette = LocalMtPalette.current
    val size = Modifier.width(48.dp).height(68.dp).clip(yuRound(8))
    val mangaEntry = if (f.kind == "manga") manga.firstOrNull { it.key == f.id } else null
    val bookmark = if (f.kind == "anime") bookmarks.firstOrNull { it.key == f.id } else null
    val novel = if (f.kind == "novel") novels[f.id] else null
    val kindLabel = when (f.kind) { "anime" -> "Anime"; "novel" -> "Novela"; else -> "Manga" }
    Row(
        Modifier.fillMaxWidth().clickable {
            when {
                mangaEntry != null -> onOpenManga(mangaEntry.providerId, mangaEntry.url, mangaEntry.title, mangaEntry.cover)
                bookmark != null -> onOpenTitle(bookmark.toItem())
                novel != null -> onOpenNovel(novel.pluginId, novel.path, novel.name, novel.cover)
                else -> {
                    // The title left the library after the error: nothing to open, the entry is forgotten.
                    Toast.makeText(context, "Ya no está en tu biblioteca.", Toast.LENGTH_SHORT).show()
                    scope.launch(Dispatchers.IO) { UpdateFailures.clear(context, f.kind, f.id) }
                }
            }
        }.padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            mangaEntry != null -> MangaCoverImage(mangaEntry.providerId, mangaEntry.cover, size)
            bookmark != null -> PosterImage(bookmark.posterUrl, bookmark.posterHeaders, size, Icons.Default.Movie)
            novel != null -> PosterImage(novel.cover, NovelImageHeaders.of(novel.pluginId), size, Icons.AutoMirrored.Filled.MenuBook)
            else -> PosterImage(null, emptyMap(), size, if (f.kind == "anime") Icons.Default.Movie else Icons.AutoMirrored.Filled.MenuBook)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(f.title, color = palette.textPrimary, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("$kindLabel · ${f.source}", color = palette.textSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = onDelete) { Icon(Icons.Default.Close, "Quitar de la lista", tint = palette.textSecondary) }
    }
}
