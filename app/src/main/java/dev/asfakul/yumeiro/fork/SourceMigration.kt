/*
 * Yumeiro — Copyright (C) 2026 siamform
 * forkbycarl changes (2026-12-13): move a manga to another source keeping what was read (like Aniyomi / Mihon "Migrate").
 * Licensed under the GNU General Public License v3.0 or later.
 */
package dev.asfakul.yumeiro.fork

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.Icon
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
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.yuRound
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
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
            LibraryCategories.Store.update(ctx, LibraryCategories.Domain.MANGA) { d -> d.assign(newCat, d.of(oldCat)).assign(oldCat, emptySet()) }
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
    var globalSearch by remember { mutableStateOf(false) }
    var sourceQuery by remember { mutableStateOf("") }
    var query by remember { mutableStateOf(entry.title) }
    var results by remember { mutableStateOf<List<Pair<MangaProvider, MangaItem>>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }

    val sources = remember(hub.generation, sourceQuery, adult) {
        SourceHub.mangaProviders()
            .filter { it.id != entry.providerId && (adult || !it.nsfw) }
            .filter { sourceQuery.isBlank() || it.name.contains(sourceQuery, true) || it.lang.contains(sourceQuery, true) }
            .sortedBy { it.name.lowercase() }
    }

    LaunchedEffect(target, globalSearch, query) {
        val p = target
        if (p == null && !globalSearch) return@LaunchedEffect
        results = null
        error = null
        delay(400)
        try {
            if (p != null) {
                val found = withContext(Dispatchers.IO) { withTimeoutOrNull(30_000) { p.search(query, 1).items } }
                if (found == null) error = "La fuente no respondió a tiempo"
                results = found.orEmpty().map { p to it }
            } else {
                val allSources = SourceHub.mangaProviders().filter { it.id != entry.providerId && (adult || !it.nsfw) }
                val gate = Semaphore(4)
                val found = withContext(Dispatchers.IO) {
                    coroutineScope {
                        allSources.map { src ->
                            async {
                                gate.withPermit {
                                    runCatching { withTimeoutOrNull(15_000) { src.search(query, 1).items } }
                                        .getOrNull().orEmpty().take(3).map { src to it }
                                }
                            }
                        }.awaitAll().flatten()
                    }
                }
                results = found
            }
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
            if (p == null && !globalSearch) {
                Text("Elige la fuente nueva o busca en todas a la vez. Lo leído se conserva por número de capítulo.", color = TextTertiary, fontSize = 12.sp, modifier = Modifier.padding(bottom = 8.dp))
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(yuRound(12)).background(GlassFill)
                        .clickable { globalSearch = true }.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Public, null, tint = SpotifyGreen, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Buscar en todas las fuentes", color = SpotifyGreen, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
                YuSearchField(sourceQuery, { sourceQuery = it }, "Buscar fuente", "fork_migrate_source_search", Modifier.padding(bottom = 6.dp))
                if (sources.isEmpty()) Text("No hay otras fuentes de manga instaladas.", color = TextTertiary, fontSize = 13.sp, modifier = Modifier.padding(vertical = 12.dp))
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(sources, key = { it.id }) { s ->
                        Column(Modifier.fillMaxWidth().clip(yuRound(10)).clickable { target = s }.padding(horizontal = 4.dp, vertical = 10.dp)) {
                            Text(s.name, color = TextPrimary, fontSize = 15.sp)
                            Text(s.lang + " · " + s.ecosystem, color = TextTertiary, fontSize = 11.sp)
                        }
                    }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { if (!working) { target = null; globalSearch = false } }) { Text("‹ Fuentes", color = SpotifyGreen) }
                    Text(p?.name ?: "Todas las fuentes", color = TextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                YuSearchField(query, { query = it }, if (p != null) "Buscar el título en ${p.name}" else "Buscar en todas las fuentes", "fork_migrate_title_search", Modifier.padding(bottom = 6.dp))
                error?.let { Text(it, color = DangerTone, fontSize = 12.sp, modifier = Modifier.padding(vertical = 4.dp)) }
                val list = results
                when {
                    working -> Text("Migrando…", color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(vertical = 16.dp))
                    list == null -> Text("Buscando…", color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(vertical = 16.dp))
                    list.isEmpty() && error == null -> Text("Sin resultados. Prueba con otro nombre.", color = TextTertiary, fontSize = 13.sp, modifier = Modifier.padding(vertical = 16.dp))
                    else -> LazyColumn(Modifier.heightIn(max = 400.dp)) {
                        items(list, key = { "${it.first.id}|${it.second.url}" }) { (src, item) ->
                            Row(
                                Modifier.fillMaxWidth().clip(yuRound(10)).clickable {
                                    working = true
                                    error = null
                                    scope.launch {
                                        try {
                                            val r = SourceMigration.migrate(context, entry, src, item)
                                            val note = if (r.approximate) " (aproximado: la fuente anterior no respondió)" else ""
                                            Toast.makeText(context, "Migrado a ${src.name}: ${r.read} capítulos leídos conservados$note", Toast.LENGTH_LONG).show()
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
                                MangaCoverImage(src.id, item.cover, Modifier.size(40.dp, 56.dp).clip(yuRound(8)))
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(item.title, color = TextPrimary, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    if (globalSearch) Text("${src.name} · ${src.lang}", color = TextTertiary, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class MassMatch(
    val entry: MangaLibrary.Entry,
    val target: MangaProvider? = null,
    val match: MangaItem? = null,
    val searching: Boolean = true,
    val include: Boolean = true,
    val status: String? = null,
)

/** Migrates multiple selected manga at once to a chosen source or via global search across installed sources. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun MassMigrationSheet(entries: List<MangaLibrary.Entry>, onDismiss: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hub by SourceHub.state.collectAsState()
    val adult by OnlineSettings.adult.collectAsState()

    var target by remember { mutableStateOf<MangaProvider?>(null) }
    var globalSearch by remember { mutableStateOf(false) }
    var sourceQuery by remember { mutableStateOf("") }
    var matches by remember { mutableStateOf<List<MassMatch>>(emptyList()) }
    var working by remember { mutableStateOf(false) }
    var doneCount by remember { mutableStateOf(0) }

    val sources = remember(hub.generation, sourceQuery, adult) {
        SourceHub.mangaProviders()
            .filter { adult || !it.nsfw }
            .filter { sourceQuery.isBlank() || it.name.contains(sourceQuery, true) || it.lang.contains(sourceQuery, true) }
            .sortedBy { it.name.lowercase() }
    }

    LaunchedEffect(target, globalSearch) {
        val p = target
        if (p == null && !globalSearch) return@LaunchedEffect
        matches = entries.map { MassMatch(it) }
        val allSources = if (p != null) listOf(p) else SourceHub.mangaProviders().filter { adult || !it.nsfw }
        val gate = Semaphore(4)
        withContext(Dispatchers.IO) {
            coroutineScope {
                entries.mapIndexed { index, entry ->
                    async {
                        gate.withPermit {
                            val candidates = allSources.filter { it.id != entry.providerId }
                            var best: Pair<MangaProvider, MangaItem>? = null
                            for (src in candidates) {
                                val found = runCatching { withTimeoutOrNull(15_000) { src.search(entry.title, 1).items } }
                                    .getOrNull().orEmpty()
                                val exact = found.firstOrNull { it.title.equals(entry.title, ignoreCase = true) } ?: found.firstOrNull()
                                if (exact != null) { best = src to exact; break }
                            }
                            matches = matches.toMutableList().also { list ->
                                list[index] = list[index].copy(
                                    target = best?.first,
                                    match = best?.second,
                                    searching = false,
                                    include = best != null,
                                )
                            }
                        }
                    }
                }.awaitAll()
            }
        }
    }

    YuSheet(onDismissRequest = { if (!working) onDismiss() }) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 20.dp)) {
            Text("Migración masiva (${entries.size})", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            if (target == null && !globalSearch) {
                Text("Elige la fuente de destino o busca automáticamente en todas.", color = TextTertiary, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp))
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(yuRound(12)).background(GlassFill)
                        .clickable { globalSearch = true }.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Public, null, tint = SpotifyGreen, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Buscar automáticamente en todas las fuentes", color = SpotifyGreen, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
                YuSearchField(sourceQuery, { sourceQuery = it }, "Buscar fuente de destino", "fork_mass_migrate_source", Modifier.padding(bottom = 6.dp))
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(sources, key = { it.id }) { s ->
                        Column(Modifier.fillMaxWidth().clip(yuRound(10)).clickable { target = s }.padding(horizontal = 4.dp, vertical = 10.dp)) {
                            Text(s.name, color = TextPrimary, fontSize = 15.sp)
                            Text(s.lang + " · " + s.ecosystem, color = TextTertiary, fontSize = 11.sp)
                        }
                    }
                }
            } else {
                val ready = matches.count { it.include && it.match != null && it.target != null }
                val searching = matches.any { it.searching }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { if (!working) { target = null; globalSearch = false } }) { Text("‹ Fuentes", color = SpotifyGreen) }
                    Text(
                        when {
                            working -> "Migrando $doneCount / $ready…"
                            searching -> "Buscando coincidencias…"
                            else -> "$ready listas para migrar"
                        },
                        color = TextSecondary, fontSize = 12.sp,
                    )
                }
                LazyColumn(Modifier.heightIn(max = 340.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(matches, key = { it.entry.key }) { row ->
                        Row(
                            Modifier.fillMaxWidth().clip(yuRound(12)).background(GlassFill)
                                .clickable(enabled = !working && row.match != null) {
                                    matches = matches.map { if (it.entry.key == row.entry.key) it.copy(include = !it.include) else it }
                                }.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            MangaCoverImage(row.target?.id ?: row.entry.providerId, row.match?.cover ?: row.entry.cover, Modifier.size(36.dp, 50.dp).clip(yuRound(6)))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(row.entry.title, color = TextPrimary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val sub = when {
                                    row.status != null -> row.status
                                    row.searching -> "Buscando…"
                                    row.match != null && row.target != null -> "→ ${row.target.name}: ${row.match.title}"
                                    else -> "Sin coincidencia"
                                }
                                Text(
                                    sub,
                                    color = when {
                                        row.status?.startsWith("Error") == true -> DangerTone
                                        row.match != null && row.include -> SpotifyGreen
                                        else -> TextTertiary
                                    },
                                    fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss, enabled = !working) { Text("Cerrar", color = TextSecondary) }
                    TextButton(
                        enabled = !working && !searching && ready > 0,
                        onClick = {
                            working = true
                            doneCount = 0
                            scope.launch {
                                val toRun = matches.filter { it.include && it.match != null && it.target != null }
                                var ok = 0
                                for (item in toRun) {
                                    val src = item.target ?: continue
                                    val picked = item.match ?: continue
                                    runCatching { SourceMigration.migrate(context, item.entry, src, picked) }
                                        .onSuccess { ok++; doneCount = ok }
                                        .onFailure { e ->
                                            matches = matches.map {
                                                if (it.entry.key == item.entry.key) it.copy(status = "Error: ${e.message ?: "falló"}") else it
                                            }
                                        }
                                }
                                Toast.makeText(context, "Migradas $ok de ${toRun.size} obras", Toast.LENGTH_LONG).show()
                                working = false
                                onDone()
                                onDismiss()
                            }
                        },
                    ) {
                        Text("Migrar ($ready)", color = if (!working && !searching && ready > 0) SpotifyGreen else TextTertiary, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
