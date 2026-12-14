/*
 * Yumeiro — Copyright (C) 2026 siamform
 * forkbycarl changes (2026-12-13): move a manga to another source keeping what was read (like Aniyomi / Mihon "Migrate").
 * Licensed under the GNU General Public License v3.0 or later.
 */
package dev.asfakul.yumeiro.fork

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.asfakul.yumeiro.ui.components.FilterPill
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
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
        val fresh = UpdateGuard.limit(60_000) { target.chapters(picked.url) }.orEmpty()
        if (fresh.isEmpty()) error("La fuente nueva no devolvió capítulos")
        val oldList = SourceHub.manga(old.providerId)
            ?.let { p -> UpdateGuard.limit(30_000) { runCatching { p.chapters(old.url) }.getOrNull() } }.orEmpty()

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
            LibraryCategories.Store.update(ctx, LibraryCategories.Domain.MANGA) { d -> d.assign(newCat, d.of(newCat) + d.of(oldCat)).assign(oldCat, emptySet()) }
            MangaLibrary.remove(ctx, old.key)
        }
        return Result(readUrls.distinct().size, approximate)
    }
}

/** What one source answered: [items], or [error]. */
private data class SourceSearch(val items: List<MangaItem> = emptyList(), val error: String? = null)

private suspend fun searchSource(source: MangaProvider, query: String): SourceSearch = try {
    val items = UpdateGuard.limit(20_000) { source.search(query, 1).items }
    if (items == null) SourceSearch(error = "La fuente no respondió a tiempo") else SourceSearch(items.distinctBy { it.url })
} catch (e: Throwable) {
    // Our own cancel (new query, screen closed) goes on; anything from inside the extension is this source's error.
    if (!currentCoroutineContext().isActive) throw e
    SourceSearch(error = e.message ?: e.javaClass.simpleName)
}

/**
 * Like Aniyomi / Chimahon: every source has its own row, which fills in as soon as that source answers. Titles already
 * saved from that source are marked "En biblioteca". [onDone] runs once the title has moved.
 */
@Composable
fun SourceMigrationSheet(entry: MangaLibrary.Entry, onDismiss: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val palette = LocalMtPalette.current
    val scope = rememberCoroutineScope()
    val hub by SourceHub.state.collectAsState()
    val adult by OnlineSettings.adult.collectAsState()
    val library by MangaLibrary.entries.collectAsState()
    var query by remember { mutableStateOf(entry.title) }
    var onlyWithResults by remember { mutableStateOf(false) }
    /** The source opened with its arrow (all its results), null = all sources. */
    var opened by remember { mutableStateOf<String?>(null) }
    var picked by remember { mutableStateOf<Pair<MangaProvider, MangaItem>?>(null) }
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    val results = remember { mutableStateMapOf<String, SourceSearch>() }

    val sources = remember(hub.generation, adult) {
        SourceHub.mangaProviders()
            .filter { it.id != entry.providerId && (adult || !it.nsfw) }
            .sortedBy { it.name.lowercase() }
    }
    val savedKeys = remember(library) { library.filter { it.saved }.mapTo(HashSet()) { it.providerId + "|" + it.url } }
    fun key(source: MangaProvider) = query.trim() + "|" + source.id

    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { MangaLibrary.load(context) } }
    LaunchedEffect(query, sources, retry) {
        val q = query.trim()
        if (q.isEmpty()) return@LaunchedEffect
        delay(600)
        val gate = Semaphore(5)
        coroutineScope {
            sources.filter { results[q + "|" + it.id] == null }.forEach { source ->
                launch { gate.withPermit { results[q + "|" + source.id] = searchSource(source, q) } }
            }
        }
    }

    val done = sources.count { results[key(it)] != null }
    // Sources with results first, then the ones still searching, then the empty and failed ones.
    val rows = sources.filter { s ->
        val r = results[key(s)]
        (opened == null || s.id == opened) && (!onlyWithResults || r?.items?.isNotEmpty() == true)
    }.sortedBy { s ->
        val r = results[key(s)]
        when {
            r == null -> 1
            r.items.isNotEmpty() -> 0
            else -> 2
        }
    }
    val back: () -> Unit = { if (!working) { if (opened != null) opened = null else onDismiss() } }

    Dialog(onDismissRequest = back, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = palette.surface) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás", tint = TextPrimary) }
                    Column(Modifier.weight(1f)) {
                        Text("Migrar de fuente", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text(entry.title, color = TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                YuSearchField(query, { query = it }, "Buscar el título", "fork_migrate_title_search", Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilterPill("Con resultados", onlyWithResults, { onlyWithResults = !onlyWithResults })
                    Spacer(Modifier.weight(1f))
                    Text("$done de ${sources.size} fuentes", color = TextTertiary, fontSize = 12.sp)
                }
                if (done < sources.size && query.isNotBlank()) {
                    LinearProgressIndicator(progress = { done.toFloat() / sources.size }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp), color = SpotifyGreen)
                }
                error?.let { Text(it, color = DangerTone, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }
                if (working) Text("Migrando…", color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(16.dp))
                if (sources.isEmpty()) Text("No hay otras fuentes de manga instaladas.", color = TextTertiary, fontSize = 13.sp, modifier = Modifier.padding(16.dp))
                LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                    items(rows, key = { it.id }) { source ->
                        val r = results[key(source)]
                        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(source.name, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                Text(source.lang + " · " + source.ecosystem, color = TextTertiary, fontSize = 11.sp)
                            }
                            IconButton(onClick = { opened = if (opened == null) source.id else null }) {
                                Icon(
                                    if (opened == null) Icons.AutoMirrored.Filled.ArrowForward else Icons.AutoMirrored.Filled.ArrowBack,
                                    if (opened == null) "Ver todos los resultados" else "Ver todas las fuentes", tint = TextPrimary,
                                )
                            }
                        }
                        when {
                            r == null -> CircularProgressIndicator(Modifier.padding(16.dp).size(22.dp), color = SpotifyGreen, strokeWidth = 2.dp)
                            r.error != null -> TextButton(onClick = { results.remove(key(source)); retry++ }, modifier = Modifier.padding(horizontal = 4.dp)) {
                                Text(r.error + " · Reintentar", color = DangerTone, fontSize = 12.sp)
                            }
                            r.items.isEmpty() -> Text("No se han encontrado resultados", color = TextTertiary, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                            else -> LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(r.items, key = { it.url }) { item ->
                                    val inLibrary = source.id + "|" + item.url in savedKeys
                                    Column(Modifier.width(104.dp).clip(yuRound(8)).clickable(enabled = !working) { picked = source to item }) {
                                        Box {
                                            MangaCoverImage(source.id, item.cover, Modifier.size(104.dp, 150.dp).clip(yuRound(8)).alpha(if (inLibrary) 0.4f else 1f))
                                            if (inLibrary) Text(
                                                "En biblioteca", color = palette.surface, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(4.dp).clip(yuRound(6)).background(SpotifyGreen).padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                        Text(item.title, color = TextPrimary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    picked?.let { (source, item) ->
        val inLibrary = source.id + "|" + item.url in savedKeys
        AlertDialog(
            onDismissRequest = { picked = null },
            title = { Text("¿Migrar a ${source.name}?") },
            text = {
                Text(item.title + if (inLibrary) "\n\nYa está en tu biblioteca con esta fuente: se unirá lo leído y se quitará la entrada anterior." else "")
            },
            confirmButton = {
                TextButton(onClick = {
                    picked = null
                    working = true
                    error = null
                    scope.launch {
                        try {
                            val r = SourceMigration.migrate(context, entry, source, item)
                            val note = if (r.approximate) " (aproximado: la fuente anterior no respondió)" else ""
                            Toast.makeText(context, "Migrado a ${source.name}: ${r.read} capítulos leídos conservados$note", Toast.LENGTH_LONG).show()
                            onDone()
                            onDismiss()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            error = e.message ?: "No se pudo migrar"
                            working = false
                        }
                    }
                }) { Text("Migrar") }
            },
            dismissButton = { TextButton(onClick = { picked = null }) { Text("Cancelar") } },
        )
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
        // On the main thread: only the searches run apart. Writing [matches] from several threads lost rows.
        coroutineScope {
            entries.mapIndexed { index, entry ->
                async {
                    gate.withPermit {
                        val candidates = allSources.filter { it.id != entry.providerId }
                        var best: Pair<MangaProvider, MangaItem>? = null
                        for (src in candidates) {
                            val found = searchSource(src, entry.title).items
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
