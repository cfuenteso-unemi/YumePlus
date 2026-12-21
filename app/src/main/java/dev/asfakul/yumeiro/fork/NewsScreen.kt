/*
 * Yumeiro — Copyright (C) 2026 siamform
 * forkbycarl changes (2026-12-12): "Novedades" page.
 * Licensed under the GNU General Public License v3.0 or later.
 */
package dev.asfakul.yumeiro.fork

import android.content.Context
import android.text.format.DateUtils
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RemoveDone
import androidx.compose.material3.CircularProgressIndicator
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.NewEpisodesWorker
import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.online.OnlineHistory
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.download.OnlineDownloads
import dev.asfakul.yumeiro.online.download.PrivateDownloads
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.manga.MangaChapter
import dev.asfakul.yumeiro.sources.manga.MangaChapterOrder
import dev.asfakul.yumeiro.sources.manga.MangaItem
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.sources.manga.MangaOffline
import dev.asfakul.yumeiro.sources.novel.NovelChapter
import dev.asfakul.yumeiro.sources.novel.NovelImageHeaders
import dev.asfakul.yumeiro.sources.novel.NovelItem
import dev.asfakul.yumeiro.sources.novel.NovelLibrary
import dev.asfakul.yumeiro.sources.novel.NovelOffline
import dev.asfakul.yumeiro.sources.novel.NovelSources
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.components.FilterPill
import dev.asfakul.yumeiro.ui.components.SegmentedTabs
import dev.asfakul.yumeiro.ui.components.StateMessage
import dev.asfakul.yumeiro.ui.components.TsukiDialog
import dev.asfakul.yumeiro.ui.screens.manga.MangaCoverImage
import dev.asfakul.yumeiro.ui.screens.online.PosterImage
import dev.asfakul.yumeiro.ui.screens.online.askEpisodes
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.yuRound
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

@Composable
fun NewsPage(
    onOpenTitle: (OnlineItem) -> Unit,
    onOpenManga: (provider: String, url: String, title: String, cover: String?) -> Unit,
    onReadChapter: (provider: String, url: String, title: String, chapter: String, name: String) -> Unit,
    onReadNovel: (plugin: String, path: String, name: String, chapter: String) -> Unit,
    /** Opens the full "Errores de actualización" page; without it the errors show in a dialog. */
    onOpenErrors: (() -> Unit)? = null,
    forcedTab: Int? = null,
    sourceIdFilter: String? = null,
) {
    val context = LocalContext.current
    val palette = LocalMtPalette.current
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableIntStateOf(forcedTab ?: 0) }
    LaunchedEffect(forcedTab) {
        forcedTab?.let { tab = it.coerceIn(0, 2) }
    }
    val changes by NewsHistory.changes.collectAsState()
    val profile by Profiles.currentFlow.collectAsState()
    val state by produceState(NewsHistory.State(), changes, profile) {
        value = withContext(Dispatchers.IO) { NewsHistory.read(context) }
    }
    var sourcesReady by remember { mutableIntStateOf(0) }
    LaunchedEffect(profile) {
        withContext(Dispatchers.IO) {
            MangaLibrary.load(context); OnlineBookmarks.ensureLoaded(context)
            OnlineHistory.ensureLoaded(context); OnlineDownloads.ensureLoaded(context)
            runCatching { ExtensionManager.ensureLoaded(context) }
            NovelLibrary.ensureLoaded(context)
            runCatching { NovelSources.ensureLoaded(context) }
        }
        sourcesReady++
    }
    // Read so the unread dots follow what was just read or watched.
    val library by MangaLibrary.entries.collectAsState()
    val watched by OnlineHistory.entries.collectAsState()
    val bookmarks by OnlineBookmarks.items.collectAsState()
    val downloads by PrivateDownloads.visibleState()
    val saving by MangaOffline.progress.collectAsState()
    val savedChanges by MangaOffline.changes.collectAsState()
    val novels by NovelLibrary.entries.collectAsState()
    val novelSaving by NovelOffline.progress.collectAsState()
    val novelChanges by NovelOffline.changes.collectAsState()
    // forkbycarl 4d: sources load after start-up, so the types are read again when they change.
    val hub by SourceHub.state.collectAsState()
    val novelSources by NovelSources.state.collectAsState()
    var typeFilter by rememberSaveable(tab) { mutableStateOf<String?>(null) }
    var onlyUnread by rememberSaveable(tab) { mutableStateOf(false) }
    var onlyDownloaded by rememberSaveable(tab) { mutableStateOf(false) }
    var showFailures by remember { mutableStateOf(false) }
    val failureChanges by UpdateFailures.changes.collectAsState()
    val failures by produceState(emptyList<UpdateFailures.Failure>(), failureChanges, profile) {
        value = withContext(Dispatchers.IO) { UpdateFailures.read(context) }
    }

    val pendingEntryId by NewsHistory.pendingOpenEntry.collectAsState()
    LaunchedEffect(pendingEntryId, state.entries, profile) {
        val id = pendingEntryId ?: return@LaunchedEffect
        val entry = state.entries.firstOrNull { it.id == id } ?: return@LaunchedEffect
        NewsHistory.consumePendingOpenEntry(id)
        when {
            entry.novel && entry.chapterUrl != null -> onReadNovel(entry.sourceId, entry.url, entry.title, entry.chapterUrl)
            !entry.anime && entry.chapterUrl != null -> onReadChapter(entry.sourceId, entry.url, entry.title, entry.chapterUrl, entry.label)
            entry.anime && entry.data != null -> scope.playEpisode(context, entry) { onOpenTitle(OnlineItem(entry.title, entry.url, entry.sourceId, entry.cover)) }
            else -> onOpenTitle(OnlineItem(entry.title, entry.url, entry.sourceId, entry.cover))
        }
    }

    val anime = tab == 1
    val novel = tab == 2
    val entries = remember(state.entries, anime, novel, sourceIdFilter) {
        state.entries.filter {
            it.anime == anime && it.novel == novel && (sourceIdFilter == null || it.sourceId == sourceIdFilter)
        }
    }
    val badgeContext = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.LaunchedEffect(state) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { NewsBadge.markSeen(badgeContext) }
    }
    val checked = when { anime -> state.checkedAnime; novel -> state.checkedNovel; else -> state.checkedManga }
    val types = remember(entries, anime, novel, hub.generation, novelSources, sourcesReady) {
        entries.map { it.sourceId }.distinct().associateWith { sourceType(anime, novel, it) }
    }
    val counts = remember(entries, types) { entries.groupingBy { types[it.sourceId] }.eachCount() }
    val typeNames = remember(types) { types.values.distinct().sorted() }
    val mangaIndex = remember(library) { library.associateBy { it.providerId to it.url } }
    val animeIndex = remember(bookmarks) { bookmarks.associateBy { it.api to it.url } }
    val activeType = typeFilter?.takeIf { it in typeNames }
    fun unreadOf(e: NewsHistory.Entry): Boolean = when {
        e.novel -> novels[NovelLibrary.key(e.sourceId, e.url)]?.readChapters?.contains(e.chapterUrl) != true
        !e.anime -> mangaIndex[e.sourceId to e.url]?.readChapters?.contains(e.chapterUrl) != true
        e.data != null -> OnlineHistory.progressOf(e.sourceId, e.data)?.finished != true
        // No episode numbers: unread until the title is opened.
        else -> (animeIndex[e.sourceId to e.url]?.newEpisodes ?: 0) > 0
    }
    val unreadIds = remember(entries, library, watched, bookmarks, novels) { entries.filter { unreadOf(it) }.mapTo(HashSet()) { it.id } }
    val downloadedIds by produceState(emptySet<String>(), entries, onlyDownloaded, savedChanges, novelChanges, downloads) {
        value = if (!onlyDownloaded) emptySet() else withContext(Dispatchers.IO) {
            val novelFiles = HashMap<String, Collection<String>>()
            entries.filter { e ->
                when {
                    e.anime -> downloads.any { it.api == e.sourceId && it.titleUrl == e.url && it.data == e.data && it.status == OnlineDownloads.Status.DONE }
                    e.novel -> e.chapterUrl != null &&
                        e.chapterUrl in novelFiles.getOrPut(e.sourceId + "\u0001" + e.url) { NovelOffline.savedPaths(context, e.sourceId, e.url) }
                    else -> e.chapterUrl != null && MangaOffline.saved(context, e.sourceId, e.chapterUrl) != null
                }
            }.mapTo(HashSet()) { it.id }
        }
    }
    val kindKey = when { anime -> "anime"; novel -> "novel"; else -> "manga" }
    val tabFailures = remember(failures, kindKey) { failures.filter { it.kind == kindKey } }
    val shown = remember(entries, activeType, types, onlyUnread, unreadIds, onlyDownloaded, downloadedIds) {
        entries.filter {
            (activeType == null || types[it.sourceId] == activeType) &&
                (!onlyUnread || it.id in unreadIds) && (!onlyDownloaded || it.id in downloadedIds)
        }
    }
    val days = remember(shown, context) { shown.sortedByDescending { it.at }.groupBy { day(context, it.at) } }

    val expandedGroups = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateListOf<String>() }
    var selectedIds by remember(profile, tab, sourceIdFilter) { mutableStateOf(emptySet<String>()) }
    val selection = shown.filter { it.id in selectedIds }
    val selecting = selection.isNotEmpty()
    fun toggleSelection(rows: List<NewsHistory.Entry>) {
        val ids = rows.mapTo(HashSet()) { it.id }
        selectedIds = if (ids.all { it in selectedIds }) selectedIds - ids else selectedIds + ids
    }
    androidx.activity.compose.BackHandler(enabled = selecting) { selectedIds = emptySet() }
    Column(Modifier.fillMaxSize().testTag("fork_news")) {
        if (forcedTab == null) {
            SegmentedTabs(
                labels = listOf("Manga", "Anime", "Novelas"),
                selected = tab, onSelect = { tab = it }, tagFor = { "fork_news_tab_$it" },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }
        val intervalHours = UpdateInterval.get(context)
        val nextCheckAt = if (checked > 0L && intervalHours > 0) checked + intervalHours * 3600_000L else 0L
        val diff = nextCheckAt - System.currentTimeMillis()
        val nextUpdateText = when {
            intervalHours == 0 -> "Automático: desactivado"
            checked == 0L -> "Siguiente: pendiente"
            diff <= 0 -> "Siguiente: próximo"
            else -> {
                val totalMins = diff / 60_000L
                val h = totalMins / 60
                val m = totalMins % 60
                if (h > 0) "Siguiente en $h h $m min" else "Siguiente en $m min"
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (checked == 0L) "Todavía no se ha revisado" else "Última actualización: ${dateTime(context, checked)}",
                    color = palette.textPrimary, style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    nextUpdateText,
                    color = palette.textSecondary, style = MaterialTheme.typography.labelSmall,
                )
            }
            IconButton(onClick = {
                when {
                    anime -> NewEpisodesWorker.runNow(context)
                    novel -> NovelUpdateWorker.runNow(context)
                    else -> MangaUpdateWorker.runNow(context)
                }
                Toast.makeText(context, "Buscando novedades…", Toast.LENGTH_SHORT).show()
            }) { Icon(Icons.Default.Refresh, "Actualizar", tint = palette.textPrimary) }
        }
        var logOpen by androidx.compose.runtime.remember { mutableStateOf(false) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (tabFailures.isNotEmpty()) {
                TextButton(onClick = { if (onOpenErrors != null) onOpenErrors() else showFailures = true }, modifier = Modifier.padding(horizontal = 8.dp).testTag("fork_news_failures")) {
                    Text("Fuentes con error (${tabFailures.size})", color = palette.danger)
                }
            }
            // forkbycarl UPD-LOG: what the last updates of this tab really did.
            TextButton(onClick = { logOpen = true }, modifier = Modifier.padding(horizontal = 8.dp).testTag("fork_news_log")) {
                Text("Ver registro", color = palette.textPrimary)
            }
        }
        if (logOpen) UpdateLogDialog(if (anime) UpdateLog.ANIME else if (novel) UpdateLog.NOVEL else UpdateLog.MANGA) { logOpen = false }
        if (showFailures) {
            FailuresDialog(
                tabFailures, onClose = { showFailures = false },
                onClear = { scope.launch(Dispatchers.IO) { UpdateFailures.clearAll(context, kindKey) }; showFailures = false },
            )
        }
        if (typeNames.size > 1) {
            LazyRow(
                Modifier.fillMaxWidth().padding(bottom = 4.dp).testTag("fork_news_types"),
                horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(horizontal = 16.dp),
            ) {
                item(key = "type_all") {
                    FilterPill("Todas · ${entries.size}", activeType == null, { typeFilter = null }, testTag = "fork_news_type_all")
                }
                items(typeNames, key = { it }) { name ->
                    FilterPill(
                        "$name · ${counts[name] ?: 0}", activeType == name,
                        { typeFilter = name }, testTag = "fork_news_type_$name",
                    )
                }
            }
        }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterPill("No leídos", onlyUnread, { onlyUnread = !onlyUnread }, testTag = "fork_news_unread")
            FilterPill("Descargados", onlyDownloaded, { onlyDownloaded = !onlyDownloaded }, testTag = "fork_news_downloaded")
        }
        if (entries.isEmpty()) {
            StateMessage(
                icon = Icons.Default.Notifications,
                title = "Sin novedades todavía",
                message = when {
                    anime -> "Aquí aparecerán los episodios nuevos de tus series guardadas."
                    novel -> "Aquí aparecerán los capítulos nuevos de tus novelas guardadas."
                    else -> "Aquí aparecerán los capítulos nuevos de tu manga guardado."
                },
            )
        } else if (shown.isEmpty()) {
            StateMessage(icon = Icons.Default.Notifications, title = "Sin resultados", message = "Ninguna novedad coincide con los filtros.")
        } else {
            // forkbycarl NEWS-GROUP: like Aniyomi / Chimahon, one row per title and day; several new chapters fold under
            // it and the arrow shows them all, each with its own read / mark / download.
            @Composable
            fun EntryRow(e: NewsHistory.Entry) {
                        val bookmark = if (e.anime) animeIndex[e.sourceId to e.url] else null
                        val unread = e.id in unreadIds
                        NewsRow(
                            title = e.title, label = e.label, unread = unread,
                            selected = e.id in selectedIds,
                            onLongClick = { toggleSelection(listOf(e)) },
                            mark = {
                                if (!selecting && e.url.isNotBlank() && (e.novel || e.chapterUrl != null || (e.anime && e.data != null))) {
                                    IconButton(onClick = { scope.markEntry(context, e, read = unread) }) {
                                        Icon(
                                            if (unread) Icons.Default.DoneAll else Icons.Default.RemoveDone,
                                            if (unread) "Marcar como leído" else "Marcar como no leído", tint = palette.textPrimary,
                                        )
                                    }
                                }
                            },
                            cover = {
                                val size = Modifier.width(48.dp).height(68.dp).clip(yuRound(8))
                                if (e.anime) PosterImage(e.cover, bookmark?.posterHeaders.orEmpty(), size, Icons.Default.Movie)
                                else if (e.novel) PosterImage(e.cover, NovelImageHeaders.of(e.sourceId), size, Icons.AutoMirrored.Filled.MenuBook)
                                else MangaCoverImage(e.sourceId, e.cover, size)
                            },
                            onCoverClick = if (!selecting && !e.anime && !e.novel && e.url.isNotBlank()) {
                                { onOpenManga(e.sourceId, e.url, e.title, e.cover) }
                            } else null,
                            onClick = {
                                when {
                                    selecting -> toggleSelection(listOf(e))
                                    e.url.isBlank() -> Toast.makeText(context, "Es una entrada de prueba.", Toast.LENGTH_SHORT).show()
                                    e.novel -> onReadNovel(e.sourceId, e.url, e.title, e.chapterUrl.orEmpty())
                                    e.anime -> onOpenTitle(OnlineItem(e.title, e.url, e.sourceId, e.cover, bookmark?.posterHeaders.orEmpty(), bookmark?.type))
                                    e.chapterUrl != null -> onReadChapter(e.sourceId, e.url, e.title, e.chapterUrl, e.label)
                                    else -> onOpenManga(e.sourceId, e.url, e.title, e.cover)
                                }
                            },
                        ) {
                            if (selecting) {
                                androidx.compose.material3.Checkbox(checked = e.id in selectedIds, onCheckedChange = { toggleSelection(listOf(e)) })
                            } else if (e.anime && e.data != null) {
                                val item = downloads.firstOrNull { it.api == e.sourceId && it.titleUrl == e.url && it.data == e.data }
                                DownloadButton(
                                    done = item?.status == OnlineDownloads.Status.DONE,
                                    busy = item?.status == OnlineDownloads.Status.RUNNING || item?.status == OnlineDownloads.Status.QUEUED,
                                ) { scope.downloadEpisode(context, e) }
                            } else if (e.novel && e.url.isNotBlank() && e.chapterUrl != null) {
                                val saved by produceState(false, e.id, novelChanges) {
                                    value = withContext(Dispatchers.IO) { e.chapterUrl in NovelOffline.savedPaths(context, e.sourceId, e.url) }
                                }
                                DownloadButton(
                                    done = saved,
                                    busy = NovelOffline.chapterKey(e.sourceId, e.chapterUrl) in novelSaving,
                                ) { scope.downloadNovel(context, e) }
                            } else if (!e.anime && !e.novel && e.chapterUrl != null) {
                                val saved by produceState(false, e.id, savedChanges) {
                                    value = withContext(Dispatchers.IO) { MangaOffline.saved(context, e.sourceId, e.chapterUrl) != null }
                                }
                                DownloadButton(
                                    done = saved,
                                    busy = MangaOffline.folderName(e.sourceId, e.chapterUrl) in saving,
                                ) { downloadChapter(context, e) }
                            }
                        }
            }
            LazyColumn(Modifier.weight(1f)) {
                days.forEach { (label, list) ->
                    item(key = "day_$label") {
                        Text(
                            listOf(label, list.size).joinToString(" · "),
                            color = palette.accent, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
                        )
                    }
                    NewsGroups.group(list).forEach { g ->
                        if (g.size == 1) item(key = g[0].id) { EntryRow(g[0]) }
                        else {
                            val gk = "g_${label}_" + g[0].sourceId + "|" + g[0].url
                            item(key = gk) {
                                val open = gk in expandedGroups
                                val e = g[0]
                                val bookmark = if (e.anime) animeIndex[e.sourceId to e.url] else null
                                NewsRow(
                                    title = e.title, label = NewsGroups.label(g), unread = g.any { it.id in unreadIds },
                                    selected = g.all { it.id in selectedIds },
                                    onLongClick = { toggleSelection(g) },
                                    mark = {},
                                    cover = {
                                        val size = Modifier.width(48.dp).height(68.dp).clip(yuRound(8))
                                        if (e.anime) PosterImage(e.cover, bookmark?.posterHeaders.orEmpty(), size, Icons.Default.Movie)
                                        else if (e.novel) PosterImage(e.cover, NovelImageHeaders.of(e.sourceId), size, Icons.AutoMirrored.Filled.MenuBook)
                                        else MangaCoverImage(e.sourceId, e.cover, size)
                                    },
                                    onCoverClick = if (!selecting && !e.anime && !e.novel && e.url.isNotBlank()) {
                                        { onOpenManga(e.sourceId, e.url, e.title, e.cover) }
                                    } else null,
                                    onClick = {
                                        if (selecting) toggleSelection(g)
                                        else if (open) expandedGroups.remove(gk) else expandedGroups.add(gk)
                                    },
                                ) {
                                    IconButton(onClick = {
                                        if (selecting) toggleSelection(g)
                                        else if (open) expandedGroups.remove(gk) else expandedGroups.add(gk)
                                    }, modifier = Modifier.testTag("fork_news_expand")) {
                                        Icon(
                                            if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                            if (open) "Ocultar capítulos" else "Ver capítulos", tint = palette.textPrimary,
                                        )
                                    }
                                }
                            }
                            if (gk in expandedGroups) items(g, key = { gk + "|" + it.id }) { e ->
                                Box(Modifier.padding(start = 24.dp)) { EntryRow(e) }
                            }
                        }
                    }
                }
            }
            if (selecting) {
                androidx.compose.material3.Surface(color = palette.surfaceContainer) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { selectedIds = emptySet() }) { Text(stringResource(dev.asfakul.yumeiro.R.string.cancel)) }
                        Text(selection.size.toString(), modifier = Modifier.weight(1f), color = palette.textPrimary)
                        IconButton(onClick = { toggleSelection(shown) }) {
                            Icon(Icons.Default.DoneAll, "Seleccionar todo", tint = palette.textPrimary)
                        }
                        TextButton(onClick = {
                            selection.forEach { scope.markEntry(context, it, read = true) }
                            selectedIds = emptySet()
                        }) { Text(stringResource(dev.asfakul.yumeiro.R.string.mark_as_read)) }
                        IconButton(onClick = {
                            selection.forEach {
                                when {
                                    it.anime -> scope.downloadEpisode(context, it)
                                    it.novel -> scope.downloadNovel(context, it)
                                    else -> downloadChapter(context, it)
                                }
                            }
                            selectedIds = emptySet()
                        }) { Icon(Icons.Default.Download, stringResource(dev.asfakul.yumeiro.R.string.download), tint = palette.accent) }
                    }
                }
            }
        }
    }
}

@Composable
private fun NewsRow(
    title: String, label: String, unread: Boolean,
    cover: @Composable () -> Unit, onClick: () -> Unit, mark: @Composable () -> Unit,
    onCoverClick: (() -> Unit)? = null,
    selected: Boolean = false, onLongClick: (() -> Unit)? = null, action: @Composable () -> Unit,
) {
    val palette = LocalMtPalette.current
    Row(
        Modifier.fillMaxWidth()
            .then(if (selected) Modifier.background(palette.surfaceContainerHigh) else Modifier)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.then(
                onCoverClick?.let { Modifier.clickable(onClick = it).testTag("fork_news_cover_open_title") } ?: Modifier,
            ),
        ) { cover() }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = palette.textPrimary, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (unread) Box(Modifier.size(8.dp).background(palette.accent, CircleShape).semantics { contentDescription = "No leído" })
                Text(label, color = palette.textPrimary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        mark()
        action()
    }
}

@Composable
private fun DownloadButton(done: Boolean, busy: Boolean, onClick: () -> Unit) {
    val palette = LocalMtPalette.current
    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
        when {
            done -> Icon(Icons.Default.DownloadDone, "Descargado", tint = palette.accent)
            busy -> CircularProgressIndicator(color = palette.accent, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
            else -> IconButton(onClick = onClick) { Icon(Icons.Default.Download, "Descargar", tint = palette.textPrimary) }
        }
    }
}

private fun downloadChapter(c: Context, e: NewsHistory.Entry) {
    val chapterUrl = e.chapterUrl ?: return
    val provider = SourceHub.manga(e.sourceId)
    if (provider == null) {
        AppMessages.error(c, "La fuente todavía no cargó. Intenta de nuevo.")
        return
    }
    MangaOffline.enqueue(c, provider, MangaItem(e.sourceId, e.url, e.title, e.cover), MangaChapter(chapterUrl, e.label)) { error ->
        if (error != null) AppMessages.error(c, "No se pudo descargar: ${error.message}")
    }
}

/** Marks the chapter or episode of a row read / watched (or not) in the app's own library. */
private fun CoroutineScope.markEntry(c: Context, e: NewsHistory.Entry, read: Boolean) = launch(Dispatchers.IO) {
    val chapter = e.chapterUrl
    when {
        e.novel && chapter != null -> NovelLibrary.markRead(c, NovelItem(e.sourceId, e.title, e.url, e.cover), listOf(chapter), read)
        e.anime && e.data != null -> OnlineHistory.markWatched(c, e.sourceId, listOf(e.data), read)
        chapter != null -> MangaLibrary.markRead(c, MangaItem(e.sourceId, e.url, e.title, e.cover), listOf(chapter), read)
    }
}

@Composable
private fun FailuresDialog(list: List<UpdateFailures.Failure>, onClose: () -> Unit, onClear: () -> Unit) {
    val palette = LocalMtPalette.current
    val context = LocalContext.current
    TsukiDialog(
        onDismissRequest = onClose,
        title = { Text("Fuentes con error") },
        text = {
            LazyColumn(Modifier.heightIn(max = 380.dp).testTag("fork_news_failures_list")) {
                items(list, key = { it.kind + "|" + it.id }) { f ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Text(f.title, color = palette.textPrimary, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("${f.source}: ${f.message}", color = palette.textPrimary, style = MaterialTheme.typography.bodySmall)
                        Text(dateTime(context, f.at), color = palette.textPrimary, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Cerrar") } },
        dismissButton = { TextButton(onClick = onClear) { Text("Limpiar lista") } },
    )
}

private fun CoroutineScope.downloadNovel(c: Context, e: NewsHistory.Entry) = launch {
    val path = e.chapterUrl ?: return@launch
    Toast.makeText(c, "Preparando descarga…", Toast.LENGTH_SHORT).show()
    val details = withTimeoutOrNull(30_000) {
        runCatching { NovelSources.cachedDetails(e.sourceId, e.url) ?: NovelSources.details(c, e.sourceId, e.url) }.getOrNull()
    }
    if (details == null) {
        AppMessages.error(c, "La fuente no respondió. Intenta de nuevo.")
        return@launch
    }
    // A chapter from a later page of the list is not in the title page's answer.
    val chapter = details.chapters.firstOrNull { it.path == path } ?: NovelChapter(e.label, path, null, null)
    val full = if (chapter in details.chapters) details else details.copy(chapters = details.chapters + chapter)
    NovelOffline.enqueue(c, full, listOf(chapter)) { error ->
        if (error != null) AppMessages.error(c, "No se pudo descargar: ${error.message}")
    }
}

/** Loads the title to find the episode, then opens the app's usual download prompt. */
private fun CoroutineScope.downloadEpisode(c: Context, e: NewsHistory.Entry) = launch {
    Toast.makeText(c, "Preparando descarga…", Toast.LENGTH_SHORT).show()
    val detail = withContext(Dispatchers.IO) {
        runCatching { ExtensionManager.ensureLoaded(c) }
        val api = ExtensionManager.provider(e.sourceId) ?: return@withContext null
        withTimeoutOrNull(30_000) { runCatching { OnlineRepository.load(api, e.url) }.getOrNull() }
    }
    val version = e.version.orEmpty()
    val list = detail?.episodes?.get(version).orEmpty()
    val index = list.indexOfFirst { it.data == e.data }
    if (detail == null || index < 0) AppMessages.error(c, "No se encontró el episodio. Abre el título y descárgalo desde ahí.")
    else askEpisodes(c, detail, version, listOf(index to list[index]), list[index].label)
}

/** Loads an update-notice episode and opens its exact saved entry. */
private fun CoroutineScope.playEpisode(c: Context, e: NewsHistory.Entry, fallback: () -> Unit) = launch {
    val detail = withContext(Dispatchers.IO) {
        runCatching { ExtensionManager.ensureLoaded(c) }
        val api = ExtensionManager.provider(e.sourceId) ?: return@withContext null
        withTimeoutOrNull(30_000) { runCatching { OnlineRepository.load(api, e.url) }.getOrNull() }
    }
    val version = e.version?.takeIf { it in detail?.versions.orEmpty() }
        ?: detail?.let { dev.asfakul.yumeiro.online.OnlineSession.defaultVersion(it.versions) }
    val episodes = if (detail != null && version != null) dev.asfakul.yumeiro.online.OnlineSession.episodesOf(detail, version) else emptyList()
    val index = episodes.indexOfFirst { it.data == e.data }
    if (detail == null || version == null || index < 0) fallback()
    else dev.asfakul.yumeiro.online.OnlineSession.play(c, detail, version, index)
}

/** The kind of source a title comes from, for the filter chips: Aniyomi, CloudStream, Mihon, LNReader, Sora… */
private fun sourceType(anime: Boolean, novel: Boolean, id: String): String = runCatching {
    when {
        novel -> NovelSources.plugin(id)?.formatLabel
        anime -> ExtensionManager.provider(id)?.let { SourceHub.ecosystemOf(it).label }
        else -> SourceHub.manga(id)?.ecosystem ?: if (id.startsWith("mihon:")) "Mihon" else null
    }
}.getOrNull()?.takeIf { it.isNotBlank() } ?: "Otras"

private fun dateTime(c: Context, at: Long): String =
    DateUtils.formatDateTime(c, at, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL)

private fun day(c: Context, at: Long): String = when {
    DateUtils.isToday(at) -> "Hoy"
    DateUtils.isToday(at + DateUtils.DAY_IN_MILLIS) -> "Ayer"
    else -> DateUtils.formatDateTime(c, at, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_SHOW_YEAR)
}

/** forkbycarl NEWS-GROUP: pure rules for the grouped Novedades list (unit tested). */
internal object NewsGroups {
    private val CHAPTER_NUMBER = Regex("""(\d+(?:[.,]\d+)?)""")

    /** The entries of one day, one group per title, newest group first; inside a group, oldest chapter first. */
    fun group(day: List<NewsHistory.Entry>): List<List<NewsHistory.Entry>> =
        day.groupBy { it.sourceId + "\u0001" + it.url + "\u0001" + it.anime + it.novel }.values
            .sortedByDescending { g -> g.maxOf { it.at } }
            .map { g -> g.sortedWith(compareBy<NewsHistory.Entry> { number(it.label) ?: Double.MAX_VALUE }.thenBy { it.at }) }

    /** The chapter / episode number in a label ("Capítulo 11.5" → 11.5), to list a group in reading order. */
    fun number(label: String): Double? = CHAPTER_NUMBER.findAll(label).lastOrNull()?.value?.replace(',', '.')?.toDoubleOrNull()

    /** "Capítulo 11 y Capítulo 12" for two, "3 nuevos · Capítulo 10, Capítulo 11…" for more. */
    fun label(g: List<NewsHistory.Entry>): String = when (g.size) {
        0 -> ""
        1 -> g[0].label
        2 -> g[0].label + " y " + g[1].label
        else -> "${g.size} nuevos · " + g.joinToString(", ") { it.label }
    }
}


/** forkbycarl UPD-LOG: the update log of one kind (newest lines first), to read, share or clear. */
@Composable
private fun UpdateLogDialog(kind: String, onClose: () -> Unit) {
    val context = LocalContext.current
    var text by androidx.compose.runtime.remember { mutableStateOf<String?>(null) }
    LaunchedEffect(kind) { text = withContext(Dispatchers.IO) { UpdateLog.read(context, kind) } }
    val lines = androidx.compose.runtime.remember(text) { text.orEmpty().lines().filter { it.isNotBlank() }.asReversed().take(1500) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Registro de actualizaciones · " + when (kind) { UpdateLog.ANIME -> "anime"; UpdateLog.NOVEL -> "novelas"; else -> "manga" }) },
        text = {
            if (text == null) CircularProgressIndicator()
            else if (lines.isEmpty()) Text("Todavía no hay registro. Pulsa Actualizar y vuelve aquí.")
            else LazyColumn(Modifier.heightIn(max = 420.dp).testTag("fork_news_log_list")) {
                items(lines.size) { i -> Text(lines[i], style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 2.dp)) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val f = UpdateLog.file(context, kind)
                runCatching {
                    context.startActivity(android.content.Intent.createChooser(
                        android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(android.content.Intent.EXTRA_SUBJECT, "Yumeiro · registro de actualizaciones ($kind)")
                            .putExtra(android.content.Intent.EXTRA_TEXT, (text ?: "").takeLast(90_000).ifBlank { f.name }),
                        "Compartir registro",
                    ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }) { Text("Compartir") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { UpdateLog.clear(context, kind); text = "" }) { Text("Borrar") }
                TextButton(onClick = onClose) { Text("Cerrar") }
            }
        },
    )
}
