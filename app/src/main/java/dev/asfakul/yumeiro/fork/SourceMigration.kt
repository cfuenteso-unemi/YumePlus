/*
 * Yumeiro — Copyright (C) 2026 siamform
 * forkbycarl changes (2026-12-13): move a manga to another source keeping what was read (like Aniyomi / Mihon "Migrate").
 * Licensed under the GNU General Public License v3.0 or later.
 */
package dev.asfakul.yumeiro.fork

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.library.LibraryCategories
import dev.asfakul.yumeiro.online.OnlineSettings
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.manga.MangaItem
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.sources.manga.MangaProvider
import dev.asfakul.yumeiro.ui.components.YuSearchField
import dev.asfakul.yumeiro.ui.components.YuSheet
import dev.asfakul.yumeiro.ui.screens.library.mangaCategoryKey
import dev.asfakul.yumeiro.ui.screens.manga.MangaCoverImage
import dev.asfakul.yumeiro.ui.theme.DangerTone
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.yuRound
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

object SourceMigration {
    private val LABELLED = Regex("""(?i)(?:cap[ií]tulo|cap|chapter|ch|ep)\.?\s*(\d+(?:\.\d+)?)""")
    private val ANY = Regex("""(\d+(?:\.\d+)?)""")

    /** The chapter number written in a chapter's name ("Capítulo 45: ..." → 45). */
    fun numberIn(name: String?): Float? {
        if (name == null) return null
        return (LABELLED.find(name) ?: ANY.find(name))?.groupValues?.get(1)?.toFloatOrNull()
    }

    /** [read]: chapters kept as read. [approximate]: the old source did not answer, so "read" comes from the last chapter opened. */
    class Result(val read: Int, val approximate: Boolean)

    /**
     * Moves [old] to [picked] of [target]. Chapters are matched by number: what was read in the old source stays read.
     * The categories go with the title and the old entry is removed at the end. Throws when the new source has no chapters.
     */
    suspend fun migrate(ctx: Context, old: MangaLibrary.Entry, target: MangaProvider, picked: MangaItem): Result {
        val fresh = withContext(Dispatchers.IO) { withTimeoutOrNull(60_000) { target.chapters(picked.url) } }.orEmpty()
        if (fresh.isEmpty()) error("La fuente nueva no devolvió capítulos")
        val oldList = withContext(Dispatchers.IO) {
            SourceHub.manga(old.providerId)?.let { p -> withTimeoutOrNull(30_000) { runCatching { p.chapters(old.url) }.getOrNull() } }
        }.orEmpty()

        val readNumbers = oldList.filter { it.url in old.readChapters && it.number >= 0 }.map { it.number }.toSet()
        val lastNumber = oldList.firstOrNull { it.url == old.lastChapterUrl }?.number?.takeIf { it >= 0 } ?: numberIn(old.lastChapterName)
        val approximate = readNumbers.isEmpty() && old.readChapters.isNotEmpty()
        val readUrls = if (!approximate) fresh.filter { it.number >= 0 && it.number in readNumbers }.map { it.url }
        else if (lastNumber == null) emptyList()
        else fresh.filter { it.number >= 0 && it.number <= lastNumber }.map { it.url }
        val last = lastNumber?.let { n -> fresh.firstOrNull { it.number == n } }

        val entry = MangaLibrary.Entry(
            providerId = target.id, url = picked.url, title = old.title, cover = picked.cover ?: old.cover, saved = true,
            lastChapterUrl = last?.url, lastChapterName = last?.name, lastPage = 0,
            readChapters = readUrls.distinct(), updatedAt = System.currentTimeMillis(),
        )
        // The three writes go together: leaving halfway would duplicate the title or lose its categories.
        withContext(NonCancellable + Dispatchers.IO) {
            MangaLibrary.importAll(ctx, listOf(entry))
            val oldCat = mangaCategoryKey(old)
            val newCat = mangaCategoryKey(entry)
            LibraryCategories.Store.update(ctx, LibraryCategories.Domain.READING) { d -> d.assign(newCat, d.of(oldCat)).assign(oldCat, emptySet()) }
            MangaLibrary.remove(ctx, old.key)
        }
        return Result(readUrls.distinct().size, approximate)
    }
}

/** Pick the new source, then the title in it. [onDone] runs once the title has moved. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SourceMigrationSheet(entry: MangaLibrary.Entry, onDismiss: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hub by SourceHub.state.collectAsState()
    val adult by OnlineSettings.adult.collectAsState()
    var target by remember { mutableStateOf<MangaProvider?>(null) }
    var sourceQuery by remember { mutableStateOf("") }
    var query by remember { mutableStateOf(entry.title) }
    var results by remember { mutableStateOf<List<MangaItem>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }

    val sources = remember(hub.generation, sourceQuery, adult) {
        SourceHub.mangaProviders()
            .filter { it.id != entry.providerId && (adult || !it.nsfw) }
            .filter { sourceQuery.isBlank() || it.name.contains(sourceQuery, true) || it.lang.contains(sourceQuery, true) }
            .sortedBy { it.name.lowercase() }
    }

    LaunchedEffect(target, query) {
        val p = target ?: return@LaunchedEffect
        results = null
        error = null
        delay(400)
        try {
            val found = withContext(Dispatchers.IO) { withTimeoutOrNull(30_000) { p.search(query, 1).items } }
            if (found == null) error = "La fuente no respondió a tiempo"
            results = found.orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "No se pudo buscar en esta fuente"
            results = emptyList()
        }
    }

    YuSheet(onDismissRequest = { if (!working) onDismiss() }) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 20.dp)) {
            Text("Migrar de fuente", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(
                entry.title, color = TextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
            )
            val p = target
            if (p == null) {
                Text("Elige la fuente nueva. Lo leído se conserva por número de capítulo.", color = TextTertiary, fontSize = 12.sp, modifier = Modifier.padding(bottom = 8.dp))
                YuSearchField(sourceQuery, { sourceQuery = it }, "Buscar fuente", "fork_migrate_source_search", Modifier.padding(bottom = 6.dp))
                if (sources.isEmpty()) Text("No hay otras fuentes de manga instaladas.", color = TextTertiary, fontSize = 13.sp, modifier = Modifier.padding(vertical = 12.dp))
                LazyColumn(Modifier.heightIn(max = 400.dp)) {
                    items(sources, key = { it.id }) { s ->
                        Column(Modifier.fillMaxWidth().clip(yuRound(10)).clickable { target = s }.padding(horizontal = 4.dp, vertical = 10.dp)) {
                            Text(s.name, color = TextPrimary, fontSize = 15.sp)
                            Text(s.lang + " · " + s.ecosystem, color = TextTertiary, fontSize = 11.sp)
                        }
                    }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { if (!working) target = null }) { Text("‹ Fuentes", color = SpotifyGreen) }
                    Text(p.name, color = TextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                YuSearchField(query, { query = it }, "Buscar el título en ${p.name}", "fork_migrate_title_search", Modifier.padding(bottom = 6.dp))
                error?.let { Text(it, color = DangerTone, fontSize = 12.sp, modifier = Modifier.padding(vertical = 4.dp)) }
                val list = results
                when {
                    working -> Text("Migrando…", color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(vertical = 16.dp))
                    list == null -> Text("Buscando…", color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(vertical = 16.dp))
                    list.isEmpty() && error == null -> Text("Sin resultados. Prueba con otro nombre.", color = TextTertiary, fontSize = 13.sp, modifier = Modifier.padding(vertical = 16.dp))
                    else -> LazyColumn(Modifier.heightIn(max = 400.dp)) {
                        items(list, key = { it.url }) { item ->
                            Row(
                                Modifier.fillMaxWidth().clip(yuRound(10)).clickable {
                                    working = true
                                    error = null
                                    scope.launch {
                                        try {
                                            val r = SourceMigration.migrate(context, entry, p, item)
                                            val note = if (r.approximate) " (aproximado: la fuente anterior no respondió)" else ""
                                            Toast.makeText(context, "Migrado a ${p.name}: ${r.read} capítulos leídos conservados$note", Toast.LENGTH_LONG).show()
                                            onDone()
                                            onDismiss()
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (e: Exception) {
                                            error = e.message ?: "No se pudo migrar"
                                            working = false
                                        }
                                    }
                                }.padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                MangaCoverImage(p.id, item.cover, Modifier.size(40.dp, 56.dp).clip(yuRound(8)))
                                Spacer(Modifier.width(10.dp))
                                Text(item.title, color = TextPrimary, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}
