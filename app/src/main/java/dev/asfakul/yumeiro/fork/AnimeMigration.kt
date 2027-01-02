/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.fork

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lagradost.cloudstream3.MainAPI
import dev.asfakul.yumeiro.library.LibraryCategories
import dev.asfakul.yumeiro.online.AdultContent
import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.online.OnlineEpisode
import dev.asfakul.yumeiro.online.OnlineHistory
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.OnlineSettings
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.local.LocalAnimeProvider
import dev.asfakul.yumeiro.sources.tachiyomi.AniyomiProvider
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.components.FilterPill
import dev.asfakul.yumeiro.ui.components.YuSearchField
import dev.asfakul.yumeiro.ui.components.YuSheet
import dev.asfakul.yumeiro.ui.screens.online.PosterImage
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal object AnimeMigration {
    /** A missing season can match only when the episode number identifies one episode. */
    internal fun matchEpisode(from: OnlineEpisode, candidates: List<OnlineEpisode>): OnlineEpisode? {
        val number = from.episode ?: return null
        val matching = candidates.filter { it.episode == number }.distinctBy { it.data }
        return matching.singleOrNull { from.season != null && it.season == from.season }
            ?: matching.singleOrNull()?.takeIf { from.season == null || it.season == null }
    }

    suspend fun copy(context: Context, original: OnlineItem, destination: OnlineItem, sources: List<MainAPI>, options: MigrationOptions): Int {
        require(options.transfersData && original.key != destination.key)
        val profile = Profiles.currentId(context)
        val target = sources.firstOrNull { it.name == destination.api } ?: error("La fuente de destino ya no está disponible")
        val bookmark = OnlineBookmarks.get(original.api, original.url)
        val history = OnlineHistory.entry(original.api, original.url)
        val detail = if (options.progress || options.history) {
            withTimeoutOrNull(25_000) { OnlineRepository.load(target, destination.url) }
                ?: error("La fuente de destino no respondió a tiempo")
        } else null
        val originalProvider = sources.firstOrNull { it.name == original.api }
        val originalDetail = if (options.progress && originalProvider != null) {
            withTimeoutOrNull(15_000) {
                try {
                    OnlineRepository.load(originalProvider, original.url)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
            }
        } else null
        val chapters = detail?.episodes.orEmpty()
        fun episodes(version: String): List<OnlineEpisode> =
            chapters[version] ?: chapters.values.singleOrNull().orEmpty()

        val marks = linkedMapOf<String, OnlineHistory.Progress>()
        for ((version, list) in originalDetail?.episodes.orEmpty()) {
            for (episode in list) {
                val mark = OnlineHistory.progressOf(original.api, episode.data) ?: continue
                val mapped = matchEpisode(episode, episodes(version)) ?: continue
                val key = OnlineHistory.progressKey(destination.api, mapped.data)
                val existing = marks[key] ?: OnlineHistory.progressOf(destination.api, mapped.data)
                // Existing completed episodes and newer progress take precedence.
                if (existing == null || (!existing.finished && mark.at > existing.at)) marks[key] = mark
            }
        }
        val resume = history?.takeIf { options.history }?.let { entry ->
            val oldEpisode = originalDetail?.episodes?.values?.flatten()?.firstOrNull { it.data == entry.episodeData }
                ?: OnlineEpisode("", entry.episodeLabel, entry.season, entry.number, null, null, null)
            val mapped = matchEpisode(oldEpisode, episodes(entry.version)) ?: return@let null
            entry.copy(
                api = destination.api, url = destination.url, name = destination.name,
                posterUrl = destination.posterUrl, posterHeaders = destination.posterHeaders, type = destination.type,
                version = entry.version.takeIf { it in chapters } ?: chapters.keys.singleOrNull().orEmpty(),
                episodeData = mapped.data, episodeLabel = mapped.label, season = mapped.season, number = mapped.episode,
            )
        }
        val domain = LibraryCategories.Domain.VIDEO
        LibraryCategories.Store.ensureLoaded(context, domain)
        val cats = if (options.categories) LibraryCategories.Store.state(domain).value.of(original.key) else emptySet()
        val copyBookmark = options.library && bookmark != null
        check(copyBookmark || cats.isNotEmpty() || marks.isNotEmpty() || resume != null) {
            "No hubo datos seleccionados que se pudieran vincular al destino"
        }
        withContext(NonCancellable + Dispatchers.IO) {
            check(Profiles.currentId(context) == profile) { "El perfil activo cambió" }
            if (copyBookmark || cats.isNotEmpty()) {
                val existing = OnlineBookmarks.get(destination.api, destination.url)
                if (existing == null) {
                    OnlineBookmarks.save(context, destination,
                        if (copyBookmark) requireNotNull(bookmark).status else OnlineBookmarks.Status.PLAN)
                } else if (copyBookmark && existing.status == OnlineBookmarks.Status.NONE && bookmark.listed) {
                    OnlineBookmarks.setStatus(context, destination.api, destination.url, bookmark.status)
                }
                if (copyBookmark && bookmark?.favorite == true &&
                    OnlineBookmarks.get(destination.api, destination.url)?.favorite != true
                ) {
                    OnlineBookmarks.setFavorite(context, destination.api, destination.url, true)
                }
            }
            if (cats.isNotEmpty()) LibraryCategories.Store.update(context, domain) { data ->
                data.assign(destination.key, data.of(destination.key) + cats)
            }
            if (resume != null || marks.isNotEmpty()) {
                OnlineHistory.restore(context, OnlineHistory.Removed(listOfNotNull(resume), marks))
            }
        }
        bookmark?.let { UpdateFailures.clear(context, "anime", it.key) }
        return marks.size
    }
}

@Composable
internal fun MigrationBrowser(onBack: () -> Unit) {
    var anime by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterPill("Manga", !anime, { anime = false })
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterPill("Anime", anime, { anime = true })
                if (dev.asfakul.yumeiro.ui.components.FeatureNovelties.hasUnseen(listOf(dev.asfakul.yumeiro.ui.components.FeatureNovelty.MIGRATION))) {
                    dev.asfakul.yumeiro.ui.components.NewFeatureDot()
                }
            }
        }
        Box(Modifier.weight(1f)) {
            if (anime) AnimeMigrationBrowser(onBack) else MangaMigrationBrowser(onBack)
        }
    }
}

@Composable
private fun AnimeMigrationBrowser(onBack: () -> Unit) {
    dev.asfakul.yumeiro.ui.components.MarkFeatureSeen(dev.asfakul.yumeiro.ui.components.FeatureNovelty.MIGRATION)
    val context = LocalContext.current
    val palette = LocalMtPalette.current
    val bookmarks by OnlineBookmarks.items.collectAsState()
    val history by OnlineHistory.entries.collectAsState()
    val hub by SourceHub.state.collectAsState()
    val adult by OnlineSettings.adult.collectAsState()
    var origin by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var selection by remember { mutableStateOf<List<OnlineItem>>(emptyList()) }
    var countOrder by rememberSaveable { mutableStateOf(false) }
    var descending by rememberSaveable { mutableStateOf(false) }
    var onlyMissing by rememberSaveable { mutableStateOf(false) }
    val availableOrigins = remember(hub.generation) {
        SourceHub.providers().filter { it is AniyomiProvider || it is LocalAnimeProvider }
    }
    val sources = remember(availableOrigins, adult) {
        availableOrigins.filterIsInstance<AniyomiProvider>().filter { adult || !AdultContent.isAdultApi(it.name) }
    }
    val known = remember(availableOrigins) { availableOrigins.mapTo(HashSet()) { it.name } }
    val grouped = remember(bookmarks, history, known, adult) {
        (bookmarks.map { it.toItem() } + history.map { it.toItem() })
            .distinctBy { it.key }
            .filter { (it.api in known || it.type?.startsWith("Anime", true) == true) && (adult || !AdultContent.isAdult(it.api, it.type)) }
            .groupBy { it.api }
    }

    LaunchedEffect(context) {
        withContext(Dispatchers.IO) {
            OnlineBookmarks.ensureLoaded(context)
            OnlineHistory.ensureLoaded(context)
        }
    }
    val back: () -> Unit = { if (origin == null) onBack() else { origin = null; query = "" } }
    BackHandler(enabled = origin != null && selection.isEmpty(), onBack = back)
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = back) { Text("Atrás") }
            Text(origin ?: "Selecciona una fuente de anime", Modifier.weight(1f),
                color = palette.textPrimary, fontWeight = FontWeight.SemiBold)
            if (origin != null) TextButton(onClick = { selection = grouped[origin].orEmpty() }, enabled = grouped[origin].orEmpty().isNotEmpty()) {
                Text("Migrar todas")
            }
        }
        YuSearchField(query, { query = it }, if (origin == null) "Buscar fuentes" else "Buscar títulos", "anime_migration_search", Modifier.padding(vertical = 6.dp))
        if (origin == null) {
            androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { FilterPill("Sin fuente", onlyMissing, { onlyMissing = !onlyMissing }) }
                item { FilterPill(if (countOrder) "Por cantidad" else "Por nombre", countOrder, { countOrder = !countOrder }) }
                item { FilterPill(if (descending) "Descendente" else "Ascendente", descending, { descending = !descending }) }
            }
            val rows = remember(grouped, query, known, onlyMissing, countOrder, descending) {
                val byName = compareBy<Map.Entry<String, List<OnlineItem>>> { it.key.lowercase() }
                val order = if (countOrder) compareBy<Map.Entry<String, List<OnlineItem>>> { it.value.size }.then(byName) else byName
                grouped.entries.filter { (name, _) -> name.contains(query.trim(), true) && (!onlyMissing || name !in known) }
                    .sortedWith(if (descending) order.reversed() else order)
            }
            if (rows.isEmpty()) Text("No hay anime guardado o visto para este filtro.", color = palette.textSecondary)
            LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                items(rows, key = { it.key }) { (name, titles) ->
                    Row(Modifier.fillMaxWidth().clickable { origin = name; query = "" }.padding(vertical = 12.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(name, color = palette.textPrimary)
                            if (name !in known) {
                                Text("No instalada", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        androidx.compose.material3.Surface(color = palette.accent.copy(alpha = 0.18f), shape = MaterialTheme.shapes.small) {
                            Text(titles.size.toString(), Modifier.padding(horizontal = 9.dp, vertical = 4.dp), color = palette.accent)
                        }
                    }
                }
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                items(grouped[origin].orEmpty().filter { it.name.contains(query.trim(), true) }.sortedBy { it.name.lowercase() },
                    key = { it.key }) { item ->
                    AnimeMigrationRow(item, "Elegir destino") { selection = listOf(item) }
                }
            }
        }
    }
    if (selection.isNotEmpty()) AnimeMigrationSheet(selection, sources) { selection = emptyList() }
}

@Composable
private fun AnimeMigrationRow(item: OnlineItem, subtitle: String, onClick: () -> Unit) {
    val palette = LocalMtPalette.current
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        PosterImage(item.posterUrl, item.posterHeaders, Modifier.size(34.dp, 48.dp))
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(item.name, color = palette.textPrimary, maxLines = 2)
            Text(subtitle, color = palette.textSecondary)
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun AnimeMigrationSheet(originals: List<OnlineItem>, sources: List<MainAPI>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalMtPalette.current
    val single = originals.singleOrNull()
    var query by remember { mutableStateOf(single?.name.orEmpty()) }
    var target by remember { mutableStateOf<String?>(null) }
    var options by remember { mutableStateOf(MigrationOptions()) }
    var candidates by remember { mutableStateOf<Map<String, List<OnlineItem>>>(emptyMap()) }
    var selected by remember { mutableStateOf<Map<String, OnlineItem>>(emptyMap()) }
    var searching by remember { mutableStateOf(false) }
    var started by remember { mutableStateOf(single != null) }
    var working by remember { mutableStateOf(false) }
    var confirmation by remember { mutableStateOf(false) }
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val destinations = sources.filter { provider -> originals.none { it.api == provider.name } }

    LaunchedEffect(query, target, options.deepSearch, started) {
        candidates = emptyMap()
        selected = emptyMap()
        if (!started || (single != null && query.trim().length < 2)) return@LaunchedEffect
        val providers = destinations.filter { target == null || it.name == target }
        searching = true
        try {
            delay(350)
            for (original in originals) {
                val title = single?.let { query.trim() } ?: original.name
                val candidatesForTitle = coroutineScope {
                    providers.chunked(4).flatMap { batch ->
                        batch.map { provider ->
                            async {
                                withTimeoutOrNull(12_000) {
                                    try {
                                        val first = OnlineRepository.searchPage(provider, title, 1)
                                        val alternate = title.substringBefore(':').trim()
                                        first + if (options.deepSearch) {
                                            if (alternate != title && alternate.length >= 3) OnlineRepository.searchPage(provider, alternate, 1)
                                            else OnlineRepository.searchPage(provider, title, 2)
                                        } else emptyList()
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (_: Exception) {
                                        emptyList()
                                    }
                                }.orEmpty()
                            }
                        }.awaitAll().flatten()
                    }
                }.filter { it.type?.startsWith("Anime", true) != false }
                    .distinctBy { it.key }
                val exact = candidatesForTitle.filter { migrationTitle(it.name) == migrationTitle(title) }
                val shown = if (single == null) exact else (exact + candidatesForTitle).distinctBy { it.key }
                candidates = candidates + (original.key to shown.take(12))
                if (single == null && exact.size == 1) selected = selected + (original.key to exact.single())
            }
        } finally {
            searching = false
        }
    }
    YuSheet(onDismissRequest = { if (!working) onDismiss() }) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 20.dp)) {
            Text(single?.name ?: "Migrar ${originals.size} títulos de anime", color = palette.textPrimary, fontWeight = FontWeight.Bold)
            if (!working) {
                MigrationOptionsRow(options, { options = it })
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item { FilterPill("Todas las fuentes", target == null, { target = null }) }
                    items(destinations, key = { it.name }) { provider ->
                        FilterPill(provider.name, target == provider.name, { target = provider.name })
                    }
                }
                if (single != null) YuSearchField(query, { query = it }, "Buscar título", "anime_migration_title", Modifier.padding(vertical = 6.dp))
                if (!started) TextButton(onClick = { started = true }, enabled = destinations.isNotEmpty()) { Text("Buscar coincidencias") }
            }
            if (destinations.isEmpty()) Text("No hay otras fuentes de anime disponibles.", color = palette.textSecondary)
            if (searching) Text("Buscando coincidencias…", color = palette.textSecondary)
            if (working) Text("Transfiriendo datos…", color = palette.textSecondary)
            LazyColumn(Modifier.heightIn(max = 340.dp)) {
                items(originals, key = { it.key }) { original ->
                    if (single == null) Text(original.name, color = palette.textPrimary, fontWeight = FontWeight.SemiBold)
                    errors[original.key]?.let { Text(it, color = palette.textSecondary) }
                    val matches = candidates[original.key]
                    if (matches?.isEmpty() == true) Text("Sin coincidencias", color = palette.textSecondary)
                    matches.orEmpty().forEach { item ->
                        val picked = selected[original.key]?.key == item.key
                        AnimeMigrationRow(item, if (picked) "${item.api} · seleccionado" else item.api) {
                            if (!working) selected = if (picked) selected - original.key else selected + (original.key to item)
                        }
                    }
                }
            }
            TextButton(onClick = { confirmation = true }, enabled = !working && !searching && selected.isNotEmpty() && options.transfersData) {
                Text("Migrar (${selected.size})")
            }
        }
    }
    if (confirmation) AlertDialog(
        onDismissRequest = { confirmation = false },
        title = { Text("Confirmar migración") },
        text = { Text("Se copiarán los datos seleccionados de ${selected.size} títulos. La fuente original conservará sus datos.") },
        dismissButton = { TextButton(onClick = { confirmation = false }) { Text("Cancelar") } },
        confirmButton = {
            TextButton(onClick = {
                confirmation = false
                working = true
                val plan = selected
                val flags = options
                scope.launch {
                    var completed = 0
                    var episodes = 0
                    try {
                        errors = emptyMap()
                        for (original in originals) {
                            val destination = plan[original.key] ?: continue
                            try {
                                episodes += AnimeMigration.copy(context, original, destination, sources, flags)
                                completed++
                                selected = selected - original.key
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                errors = errors + (original.key to (error.message ?: "Falló la migración"))
                            }
                        }
                        AppMessages.info(context, "Migrados $completed de ${plan.size} títulos · $episodes episodios con progreso")
                        if (errors.isEmpty()) onDismiss()
                    } finally {
                        working = false
                    }
                }
            }) { Text("Migrar") }
        },
    )
}
