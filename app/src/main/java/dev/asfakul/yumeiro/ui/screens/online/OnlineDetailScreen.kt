/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.online

import dev.asfakul.yumeiro.ui.screens.details.richOverviewItems
import dev.asfakul.yumeiro.ui.components.tabItems
import dev.asfakul.yumeiro.ui.screens.details.richPeopleItems
import dev.asfakul.yumeiro.ui.components.tabSwipe
import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.ThumbUpOffAlt
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.automirrored.filled.ViewList
import dev.asfakul.yumeiro.online.OnlineHistory
import dev.asfakul.yumeiro.online.OnlineSession
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.flowOn
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.isActive
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineEpisode
import dev.asfakul.yumeiro.online.OnlineErrors
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.online.OnlineKind
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.ui.components.SkeletonBlock
import dev.asfakul.yumeiro.ui.components.StateMessage
import dev.asfakul.yumeiro.ui.components.SubPageHeader
import dev.asfakul.yumeiro.ui.components.shimmer
import dev.asfakul.yumeiro.ui.theme.DarkBackground
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.OnAccent
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import kotlinx.coroutines.launch
import dev.asfakul.yumeiro.ui.theme.yuRound

private sealed interface DetailState {
    data object Loading : DetailState
    data class Ready(val detail: OnlineDetail) : DetailState
    data class MissingSource(val api: String) : DetailState
    data class Failed(val message: String) : DetailState
}


@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OnlineDetailScreen(api: String, url: String, onBack: () -> Unit, onOpenTitle: (OnlineItem) -> Unit, onOpenExtensions: () -> Unit, onPlayVideo: ((dev.asfakul.yumeiro.data.model.VideoItem) -> Unit)? = null, onOpenSearch: (() -> Unit)? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Resolve this source off the UI thread, including partial CloudStream and bridged APK registrations.
    val resolved by remember(api) {
        kotlinx.coroutines.flow.combine(ExtensionManager.state, dev.asfakul.yumeiro.sources.SourceHub.state) { engine, _ ->
            val source = ExtensionManager.provider(api)
            source to (source == null && engine.ready)
        }.flowOn(kotlinx.coroutines.Dispatchers.Default)
    }.collectAsState(initial = null)
    val provider = resolved?.first
    LaunchedEffect(Unit) { ExtensionManager.start(context) }
    val preview = remember(api, url) { OnlineRepository.previews["$api|$url"] }

    var state by remember(api, url) {
        val playing = dev.asfakul.yumeiro.online.OnlineSession.state.value?.detail
            ?.takeIf { it.api == api && it.url == url }
        mutableStateOf<DetailState>(playing?.let { DetailState.Ready(it) } ?: DetailState.Loading)
    }
    var attempt by remember(api, url) { mutableIntStateOf(0) }
    val revision = attempt
    var refreshing by remember(api, url) { mutableStateOf(false) }
    // B4 (Group M): the title page failed on the site's check; once the check is passed it loads again by itself.
    LaunchedEffect(api) {
        dev.asfakul.yumeiro.online.web.VerificationCenter.passed.collect { host ->
            val site = runCatching { ExtensionManager.provider(api)?.mainUrl }.getOrNull()
            if (state is DetailState.Failed && dev.asfakul.yumeiro.online.web.SitePass.matches(site ?: url, host)) attempt++
        }
    }
    // Unrelated extension registrations must not restart an in-flight request or a manual refresh.
    LaunchedEffect(api, url, resolved, attempt) {
        if (provider == null) {
            if (resolved?.second != true) return@LaunchedEffect
            refreshing = false
            // r39 item 38: the extension was removed, but the title has downloads: its kept page still opens in full.
            val kept = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { dev.asfakul.yumeiro.online.download.OfflineMeta.snapshot(api, url) }
            state = if (kept != null) DetailState.Ready(kept) else (state as? DetailState.Ready) ?: DetailState.MissingSource(api)
            return@LaunchedEffect
        }
        if (state !is DetailState.Ready) state = DetailState.Loading
        val result = runCatching { OnlineRepository.load(provider, url, force = attempt > 0) }
        if (!isActive) return@LaunchedEffect
        if (result.isSuccess && attempt > 0) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            dev.asfakul.yumeiro.fork.UpdateFailures.clear(context, "anime", "$api|$url")
        }
        val shown = state as? DetailState.Ready
        state = result.fold(
            { DetailState.Ready(it) },
            { e ->
                if (shown != null) { dev.asfakul.yumeiro.ui.components.AppMessages.show(context, OnlineErrors.friendly(e, tr(R.string.couldnt_refresh, "Couldn't refresh")), dev.asfakul.yumeiro.ui.components.AppMessages.Kind.INFO); shown }
                else DetailState.Failed(extensionDiagnostic(e))
            },
        )
        (state as? DetailState.Ready)?.let { r ->
            dev.asfakul.yumeiro.online.OnlineBookmarks.ensureLoaded(context)
            dev.asfakul.yumeiro.online.OnlineBookmarks.seen(context, api, url, dev.asfakul.yumeiro.online.NewEpisodesWorker.episodeCount(r.detail))
            // B20: opening a title page is a weak interest signal of this profile (once per 6 hours).
            dev.asfakul.yumeiro.intel.TasteRefs.online(r.detail)?.let { ref ->
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { dev.asfakul.yumeiro.intel.TasteSignals.opened(context, ref) } }
            }
        }
        refreshing = false
        // forkbycarl CACHE-ALL: the saved page stays until the person pulls down (Chimahon-like); no quiet reload.
    }

    Box(Modifier.fillMaxSize().testTag("online_detail_screen")) {
        when (val s = state) {
            DetailState.Loading -> DetailSkeleton(preview, onBack)
            is DetailState.MissingSource -> Column {
                SubPageHeader(preview?.name ?: tr(R.string.title, "Title"), onBack)
                StateMessage(Icons.Default.Extension, tr(R.string.source_not_available, "Source not available"), tr(R.string.the_extension_that_provides_isnt_installed, "The extension that provides “%1\$s” isn't installed or is turned off.", api),
                    primary = tr(R.string.manage_extensions, "Manage extensions") to onOpenExtensions, secondary = tr(R.string.go_back, "Go back") to onBack, testTag = "online_detail_missing")
            }
            is DetailState.Failed -> Column {
                SubPageHeader(preview?.name ?: tr(R.string.title, "Title"), onBack)
                val site = remember(url, provider) {
                    val base = runCatching { provider?.mainUrl }.getOrNull()
                    listOfNotNull(dev.asfakul.yumeiro.fork.videoWebUrl(url, base), base).firstOrNull {
                        val uri = android.net.Uri.parse(it)
                        uri.scheme in setOf("http", "https") && !uri.host.isNullOrBlank() && uri.userInfo == null
                    }
                }
                var expanded by remember(s) { mutableStateOf(false) }
                Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())
                    .padding(20.dp).testTag("online_detail_error")) {
                    Text(tr(R.string.couldnt_open_this_title, "Couldn't open this title"), fontWeight = FontWeight.Bold)
                    val summary = remember(s.message) {
                        s.message.lineSequence().firstOrNull { line ->
                            line.startsWith("DNS") || line.startsWith("TLS") || line.startsWith("Tiempo") ||
                                line.contains("HTTP", true) || line.contains("403")
                        } ?: s.message.lineSequence().last()
                    }
                    Text(summary, modifier = Modifier.padding(vertical = 12.dp))
                    androidx.compose.material3.TextButton(onClick = { expanded = !expanded }) {
                        Text(if (expanded) "Ocultar detalles técnicos" else "Detalles técnicos")
                    }
                    if (expanded) {
                        Text(s.message, fontSize = 13.sp)
                        androidx.compose.material3.TextButton(onClick = {
                            context.getSystemService(android.content.ClipboardManager::class.java)
                                ?.setPrimaryClip(android.content.ClipData.newPlainText("Error", s.message))
                        }) { Text("Copiar error") }
                    }
                    androidx.compose.material3.Button(onClick = { attempt++ }) { Text("Reintentar") }
                    if (site != null) androidx.compose.material3.OutlinedButton(onClick = {
                        dev.asfakul.yumeiro.online.web.BrowserCheck.openSite(site) { ok ->
                            if (ok && state == s) attempt++
                        }
                    }) { Text("Abrir en WebView") }
                    androidx.compose.material3.TextButton(onClick = onBack) { Text("Volver") }
                }
            }
            is DetailState.Ready -> PullToRefreshBox(isRefreshing = refreshing, onRefresh = { refreshing = true; attempt++ }) {
                dev.asfakul.yumeiro.ui.theme.PosterTheme.Report(s.detail.posterUrl)
                // r72 item 43 A: with "Show raw title names as given" on, the page keeps the card's own name.
                val titlePrefs by dev.asfakul.yumeiro.online.meta.TitlePagePrefs.state.collectAsState()
                val rawName = remember(api, url) {
                    preview?.name ?: dev.asfakul.yumeiro.online.meta.RawTitles.get(context, "$api|$url")
                }
                // Saved off the main thread (it reads and trims the kept names).
                LaunchedEffect(api, url) {
                    preview?.name?.let { n -> kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { dev.asfakul.yumeiro.online.meta.RawTitles.remember(context, "$api|$url", n) } }
                }
                DetailContent(
                    revision = revision, refreshingSource = refreshing, refresh = { refreshing = true; attempt++ },
                    d = s.detail, shownName = dev.asfakul.yumeiro.online.meta.RawTitles.shown(titlePrefs.rawTitles, rawName, s.detail.name),
                    sourceApi = provider, onBack = onBack, onOpenTitle = onOpenTitle,
                    onPlay = { detail, version, index -> playOrSaved(context, scope, detail, version, index, onPlayVideo) },
                    onOpenSearch = onOpenSearch,
                )
            }
        }
    }
}

/**
 * r39 item 39: with no connection a downloaded episode plays from the phone and any other says to connect; online
 * everything plays as before (the source's links, tracking, next episode). The page itself always shows in full.
 */
internal fun playOrSaved(
    context: android.content.Context, scope: kotlinx.coroutines.CoroutineScope, d: OnlineDetail, version: String, index: Int,
    onPlayVideo: ((dev.asfakul.yumeiro.data.model.VideoItem) -> Unit)?,
) {
    if (dev.asfakul.yumeiro.network.Connectivity.isOnline(context)) { OnlineSession.play(context, d, version, index); return }
    val saved = savedCopy(d, version, index, dev.asfakul.yumeiro.online.download.OnlineDownloads.items.value)
    if (saved != null && onPlayVideo != null) scope.launch { dev.asfakul.yumeiro.ui.screens.downloads.playDownload(context, saved, onPlayVideo) }
    else dev.asfakul.yumeiro.ui.components.AppMessages.error(context, tr(R.string.offline_cant_load, "Can't load — connect to the internet"))
}

/** r39 item 39 / 22-Dec item 76 B: the finished download of this episode (or of the film), if there is one. */
internal fun savedCopy(
    d: OnlineDetail, version: String, index: Int, items: List<dev.asfakul.yumeiro.online.download.OnlineDownloads.Item>,
): dev.asfakul.yumeiro.online.download.OnlineDownloads.Item? {
    val eps = OnlineSession.episodesOf(d, version)
    val data = if (index in eps.indices) eps[index].data else d.playData
    return dev.asfakul.yumeiro.online.download.PrivateDownloads.visible(items).firstOrNull {
        it.api == d.api && it.titleUrl == d.url && it.status == dev.asfakul.yumeiro.online.download.OnlineDownloads.Status.DONE &&
            (it.data == data || (data == null && it.data == null))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailContent(revision: Int, refreshingSource: Boolean, refresh: () -> Unit, d: OnlineDetail, sourceApi: com.lagradost.cloudstream3.MainAPI?, shownName: String, onBack: () -> Unit, onOpenTitle: (OnlineItem) -> Unit, onPlay: (OnlineDetail, String, Int) -> Unit, onOpenSearch: (() -> Unit)? = null) {
    val versions = remember(d) { d.versions }
    val sourceMetadata = dev.asfakul.yumeiro.fork.titleSourceMetadata(
        sourceApi?.let { dev.asfakul.yumeiro.sources.SourceHub.ecosystemOf(it).label },
        sourceApi?.lang,
    )
    // F-01: a Dub / Sub chip tapped on the poster picks that version first.
    var version by rememberSaveable(d.url) {
        // r48 item 40: a title being watched opens on the version being watched, so Continue finds its episode.
        mutableStateOf(dev.asfakul.yumeiro.online.VersionHint.pick(versions, dev.asfakul.yumeiro.online.VersionHint.take(d.url),
            OnlineHistory.entry(d.api, d.url)?.version?.takeIf { it in versions } ?: dev.asfakul.yumeiro.online.OnlineSession.defaultVersion(versions)))
    }
    if (version !in versions && versions.isNotEmpty()) version = versions.first()
    val seasons = remember(d, version) { d.seasons(version) }
    // r31 §9: the picked season is kept by its number, so switching Sub / Dub stays on the same season when it has one.
    var pickedSeason by rememberSaveable(d.url) { mutableIntStateOf(NO_SEASON) }
    // NBUG-5: a list that mixes language runs keeps each run together and labels its tiles.
    val labelled = remember(d, version) { OnlineSession.labelledEpisodes(d, version) }
    val ordered = remember(labelled) { labelled.map { it.first } }
    val historyVersion by OnlineHistory.version.collectAsState()
    // r50 items 46 / 47: the whole watch history of this title (this source in any version, other sources too).
    val allHistory by OnlineHistory.entries.collectAsState()
    val titleSeries = d.playData == null || d.episodes.values.any { it.isNotEmpty() }
    val titleHistory = remember(allHistory, d.api, d.url, d.name, titleSeries) { dev.asfakul.yumeiro.online.DetailProgress.sameTitle(allHistory, d.api, d.url, d.name, titleSeries) }
    val watchedIndex = remember(titleHistory) { dev.asfakul.yumeiro.online.DetailProgress.WatchedIndex(titleHistory) }
    val newestHistory = remember(titleHistory) { titleHistory.maxByOrNull { it.updatedAt } }
    // Episode to continue: the one in history (by its data; else watched in the other version / on another source:
    // the same season and number), else none.
    val resumeIndex = remember(newestHistory, ordered) { dev.asfakul.yumeiro.online.DetailProgress.resumeIndex(newestHistory, ordered) }
    // r50 item 46: nothing picked yet → the page opens on the season being watched, not always the first one.
    val seasonIndex = if (pickedSeason == NO_SEASON) {
        val rs = resumeIndex?.let { ordered.getOrNull(it) }?.season
        seasons.indexOfFirst { rs != null && it.number == rs }.coerceAtLeast(0)
    } else seasons.indexOfFirst { (it.number ?: UNNUMBERED) == pickedSeason }.coerceAtLeast(0)
    val season = seasons.getOrNull(seasonIndex) ?: seasons.firstOrNull()
    // r36 R1 (#33 "one card per episode, change the source inside"): when one list holds several language / source
    // runs, the page shows one run (one card per episode) and a picker switches runs. Play indexes stay the full ones.
    val runs = remember(labelled) { labelled.mapNotNull { it.second }.distinct() }
    var pickedRun by rememberSaveable(d.url, version) { mutableStateOf<String?>(null) }
    val resumeRun = remember(labelled, version, historyVersion) {
        if (runs.size > 1) resumeRunOf(labelled, d, version) else null
    }
    val run = OnlineSession.runToShow(runs, pickedRun, resumeRun)
    val episodes = remember(ordered, season, run) {
        ordered.withIndex().filter { (season == null || it.value.season == season.number) && (run == null || labelled[it.index].second == run) }
    }
    // NF-1: what was the newest episode last time? Read once per title + version off the main thread, then remember
    // what this visit shows (the stored value only grows). Episodes newer than the old value are "Fresh".
    val ctxNf1 = androidx.compose.ui.platform.LocalContext.current
    val episodeStatusOn = remember { dev.asfakul.yumeiro.FeatureFlags.on(ctxNf1, dev.asfakul.yumeiro.FeatureFlags.Flag.EPISODE_STATUS) }
    val seenBefore by androidx.compose.runtime.produceState<Int?>(null, d.api, d.url, version) {
        value = if (!episodeStatusOn) null else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val old = dev.asfakul.yumeiro.online.EpisodeStatus.Seen.get(ctxNf1, d.api, d.url, version)
            dev.asfakul.yumeiro.online.EpisodeStatus.highest(ordered)?.let { dev.asfakul.yumeiro.online.EpisodeStatus.Seen.put(ctxNf1, d.api, d.url, version, it) }
            old
        }
    }
    fun statusOf(e: OnlineEpisode, p: OnlineHistory.Progress?): dev.asfakul.yumeiro.online.EpisodeStatus? = if (!episodeStatusOn) null else
        dev.asfakul.yumeiro.online.EpisodeStatus.of(p, (dev.asfakul.yumeiro.online.EpisodeStatus.ordinal(e) ?: 0) - 1, seenBefore)
    // Round 13: thumbnails for episodes the extension sends without one.
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val enricher = dev.asfakul.yumeiro.online.meta.EpisodeMetadataEnricher
    val enrich = enricher.preferences(ctx).getBoolean(enricher.ENABLED, true)
    LaunchedEffect(d.api, d.url, enrich) {
        if (enrich && d.kind != OnlineKind.ANIME) dev.asfakul.yumeiro.online.EpisodeStills.ensure(ctx, d)
    }
    // forkbycarl NEWS-NOW: like Chimahon, a listed title whose page brings more episodes sends them to Novedades now
    // (the update's count moves on, so the next update doesn't list them again).
    LaunchedEffect(d) {
        val b = dev.asfakul.yumeiro.online.OnlineBookmarks.items.value.firstOrNull { it.api == d.api && it.url == d.url && it.listed } ?: return@LaunchedEffect
        val count = dev.asfakul.yumeiro.online.NewEpisodesWorker.episodeCount(d)
        if (count <= 0) return@LaunchedEffect
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val added = dev.asfakul.yumeiro.online.OnlineBookmarks.checked(ctx, d.api, d.url, count)
                if (added > 0) dev.asfakul.yumeiro.fork.NewsHistory.addEpisodes(ctx, b, d, added)
            }
        }
    }
    // r53 item 18: progress on the user's trackers marks the episodes up to it watched here (only adds).
    LaunchedEffect(d.api, d.url, ordered.size) {
        if (ordered.isEmpty()) return@LaunchedEffect
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val remote = dev.asfakul.yumeiro.tracking.TrackPull.remoteProgress(ctx, dev.asfakul.yumeiro.tracking.mal.MalTrack.videoKey(d.api, d.url), d.name, false, d.year)
            val mark = dev.asfakul.yumeiro.tracking.TrackPull.episodesToMark(ordered, remote) { OnlineHistory.progressOf(d.api, it.data)?.finished == true }
            if (mark.isNotEmpty()) OnlineHistory.markWatched(ctx, d.api, mark, true)
        }
    }
    val stillsMap by dev.asfakul.yumeiro.online.EpisodeStills.stills.collectAsState()
    val stills = stillsMap[dev.asfakul.yumeiro.online.EpisodeStills.keyOf(d)]
    // Q3 (r52): a movie watched to the end stays in History but plays from the start here, as before.
    val resume = remember(historyVersion, d.url) { OnlineHistory.entry(d.api, d.url)?.takeIf { !it.finished } }
    var gridMode by rememberSaveable(d.url) { mutableStateOf(true) }
    val tileCols = (gridColumns() + 2).coerceAtLeast(5)
    val downloads = dev.asfakul.yumeiro.online.download.PrivateDownloads.visibleState()
    val hasDownloads by remember(downloads, d.url, d.api) {
        androidx.compose.runtime.derivedStateOf { downloads.value.any { it.api == d.api && it.titleUrl == d.url } }
    }
    LaunchedEffect(d.api, d.url, hasDownloads) {
        if (hasDownloads) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { dev.asfakul.yumeiro.online.download.OfflineMeta.save(ctx, d) }
    }

    // META-1 (owner list 13): release date, IMDb rating and votes, country, language, director, writers, companies,
    // cast and trailers; the extension's own answer at once, the free sources (TitleFacts) when they arrive.
    var facts by remember(d.api, d.url) { mutableStateOf(dev.asfakul.yumeiro.online.meta.TitleFacts.peek(d)) }
    var updatingMetadata by remember(d.api, d.url, revision) { mutableStateOf(true) }
    val requestedAt = remember(d.api, d.url, revision) { System.currentTimeMillis() }
    val events = remember(d.api, d.url, revision) { kotlinx.coroutines.flow.MutableStateFlow<List<dev.asfakul.yumeiro.online.meta.MetadataEvent>>(emptyList()) }
    val logRows by events.collectAsState()
    var showLog by remember(d.api, d.url) { mutableStateOf(false) }
    val active = remember(d.api, d.url, revision) { java.util.concurrent.atomic.AtomicBoolean(true) }
    androidx.compose.runtime.DisposableEffect(active) { onDispose { active.set(false) } }
    fun record(row: dev.asfakul.yumeiro.online.meta.MetadataEvent) {
        if (active.get()) synchronized(events) {
            events.value = events.value.filterNot { it.provider == row.provider } + row
        }
    }
    val updatedMessage = androidx.compose.ui.res.stringResource(R.string.metadata_loaded)
    LaunchedEffect(d) {
        facts = dev.asfakul.yumeiro.online.meta.TitleFacts.peek(d).or(facts)
    }
    LaunchedEffect(d.api, d.url, revision) {
        val previous = facts
        updatingMetadata = true
        try {
            val loaded = dev.asfakul.yumeiro.online.meta.TitleFacts.refresh(ctx, d, revision > 0, ::record) { partial ->
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) { if (active.get()) facts = partial.or(facts) }
            }
            val local = dev.asfakul.yumeiro.online.meta.TitleFacts.fromDetail(d).copy(released = d.year?.toString())
            if (revision > 0 && loaded != previous && loaded != local && !loaded.isEmpty) dev.asfakul.yumeiro.ui.components.AppMessages.success(ctx, updatedMessage)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            android.util.Log.w("OnlineDetail", "metadata", failure)
            record(dev.asfakul.yumeiro.online.meta.MetadataEvent("Ficha", "EXCEPTION", 0, failure.javaClass.simpleName))
        } finally {
            if (active.get()) updatingMetadata = false
        }
    }
    var enriched by remember(d, version, enrich) {
        mutableStateOf<Map<OnlineEpisode, OnlineEpisode>>(emptyMap())
    }
    LaunchedEffect(d, ordered, revision, enrich, facts.tmdbId, facts.aniListId, facts.malId, facts.kitsuId) {
        if (enrich && ordered.isNotEmpty()) {
            try {
            enricher.enrich(d, ordered, facts, revision > 0, ctx, version, dev.asfakul.yumeiro.online.meta.MetadataPolicy.days(ctx), requestedAt, ::record) { rows ->
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
                    if (active.get()) {
                        enriched = enriched + rows
                    }
                }
            }
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                record(dev.asfakul.yumeiro.online.meta.MetadataEvent("Episodios", "EXCEPTION", 0, failure.javaClass.simpleName))
            }
        }
    }
    val playbackDetail = remember(d, facts.certification, facts.descriptors) {
        d.copy(contentRating = facts.certification ?: d.contentRating, playbackDescriptors = facts.descriptors.ifEmpty { d.playbackDescriptors })
    }
    // 22-Dec item 5: a saved title keeps its first community score for its Library poster.
    LaunchedEffect(facts, d.score) {
        val src = if (dev.asfakul.yumeiro.sources.hub.YumeiroCatalog.refOf(d.url) != null) "TMDB" else d.api
        val first = dev.asfakul.yumeiro.online.meta.TitleFacts.ratingChips(d.score, src, facts)
            .firstOrNull { it.source != dev.asfakul.yumeiro.online.meta.TrackerRatings.REFRACT_OWN }
        first?.let { r -> dev.asfakul.yumeiro.online.OnlineBookmarks.setScore(ctx, d.api, d.url, r.value * 10 / r.max) }
    }
    val year = d.year ?: facts.released?.take(4)?.toIntOrNull()
    val runtime = d.durationMin ?: facts.runtimeMin

    // r31 §9 (group G): Relations (AniList) for anime; the tab appears when they arrive.
    val relations by androidx.compose.runtime.produceState(emptyList<dev.asfakul.yumeiro.online.meta.TitleRelations.Relation>(), d.api, d.url) {
        value = dev.asfakul.yumeiro.online.meta.TitleRelations.load(ctx, d)
    }
    val openRec = dev.asfakul.yumeiro.ui.screens.intel.LocalRecOpener.current
    val about = remember(d, facts) { aboutRows(d, facts) }
    val production = remember(facts) { dev.asfakul.yumeiro.online.meta.TitleFacts.production(facts) }
    // r41 item 63: the rich details (AniList for anime; TMDB Cast & Crew for films and series), saved for offline.
    // 22-Dec items 29 / 31: Settings → Title pages & ratings (this profile's), applied at once.
    val profileId by dev.asfakul.yumeiro.profiles.Profiles.currentFlow.collectAsState()
    androidx.compose.runtime.LaunchedEffect(profileId) { dev.asfakul.yumeiro.online.meta.TitlePagePrefs.init(ctx) }
    val page by dev.asfakul.yumeiro.online.meta.TitlePagePrefs.state.collectAsState()
    val richRequest = remember(d.api, d.url) { richRequestOf(d) }
    val rich = dev.asfakul.yumeiro.ui.screens.details.rememberMediaDetails(richRequest)
    // r50 items 46 / 47: the overview counts the season on screen (when there are several) against the whole watch
    // history of the title: finished here, or watched past on any source / version (DetailProgress).
    val overviewEps = remember(ordered, seasons.size, season) { dev.asfakul.yumeiro.online.DetailProgress.overviewEpisodes(ordered, seasons.size, season?.number) }
    val watched = remember(historyVersion, overviewEps, watchedIndex, page.progress, d.api) {
        if (!page.progress) 0 else overviewEps.count { e ->
            watchedIndex.contains(e) || OnlineHistory.progressOf(d.api, e.data)?.finished == true
        }
    }
    val richProgress = remember(watched, rich, ordered.size, overviewEps.size, seasons.size, d.kind, page.progress) {
        val film = d.kind == OnlineKind.MOVIE || (ordered.size <= 1 && rich?.kind == dev.asfakul.yumeiro.meta.MediaDetails.Kind.MOVIE)
        if (!page.progress || film) null
        else dev.asfakul.yumeiro.ui.screens.details.RichDetails.Progress(watched,
            if (seasons.size > 1) overviewEps.size.takeIf { it > 0 } else (rich?.episodes ?: ordered.size.takeIf { it > 0 }),
            dev.asfakul.yumeiro.ui.screens.details.RichDetails.Measure.EPISODE)
    }
    val richRelations = relations.isEmpty() && rich?.relations?.isNotEmpty() == true
    val tabs = DetailTab.shownBy(page, DetailTab.available(
        episodes = episodes.isNotEmpty(), details = about.isNotEmpty(), relations = relations.isNotEmpty() || richRelations,
        cast = facts.cast.isNotEmpty() || rich?.cast?.isNotEmpty() == true, production = production.isNotEmpty(), trailer = facts.trailers.isNotEmpty(),
        overview = rich != null, characters = rich?.characters?.isNotEmpty() == true, similar = d.recommendations.isNotEmpty() || rich?.recommendations?.isNotEmpty() == true,
        staff = rich?.staff?.isNotEmpty() == true || rich?.crew?.isNotEmpty() == true,
    ))
    var pickedTab by rememberSaveable(d.url) { mutableStateOf<String?>(null) }
    val tab = DetailTab.pick(pickedTab, tabs)
    // r70 item 7: the new tab's rows glide in like every other in-page tab (TabItems.kt).
    val tabSwitch = dev.asfakul.yumeiro.ui.components.rememberTabSwitch(tabs.indexOf(tab))
    // r31 §9: five episodes, then "Show more (total)" adds ten; the episode to continue is always in view.
    // r36 B2 (#62-2): oldest first (watch order) or newest first; play indexes stay the watch-order ones.
    val newestFirst by EpisodeOrder.newestFirst(ctx).collectAsState()
    val arranged = remember(episodes, newestFirst) { EpisodeOrder.arrange(episodes, newestFirst == true) }
    val resumePos = remember(arranged, resumeIndex) { EpisodeOrder.placeOf(arranged, resumeIndex) }
    var epLimit by rememberSaveable(d.url, version, seasonIndex, newestFirst) { mutableIntStateOf(maxOf(EpisodeWindow.FIRST, resumePos + 1)) }
    val shownEpisodes = remember(arranged, epLimit) { arranged.take(EpisodeWindow.shown(epLimit, arranged.size)) }
    val tileRows = remember(shownEpisodes, tileCols, gridMode) {
        if (gridMode) shownEpisodes.chunked(tileCols) else emptyList()
    }
    // r36 B1 (#62-1): the episode whose long-press sheet is open.
    var markFor by remember { mutableStateOf<IndexedValue<OnlineEpisode>?>(null) }
    val markDone = historyVersion.let { markFor?.let { m -> OnlineHistory.progressOf(d.api, m.value.data)?.finished == true } ?: false }
    dev.asfakul.yumeiro.ui.components.MarkProgressSheet(
        title = markFor?.value?.label, done = markDone, reading = false,
        canMarkEarlier = markFor?.let { m -> episodes.any { it.index < m.index } } == true,
        onMark = { on -> markFor?.let { m -> OnlineHistory.markWatched(ctx, d.api, listOf(m.value.data), on) } },
        onMarkUpToHere = { markFor?.let { m -> OnlineHistory.markWatched(ctx, d.api, EpisodeOrder.upTo(episodes, m.index).map { it.value.data }, true) } },
        onDismiss = { markFor = null },
    )
    val showAudio = versions.size > 1 || versions.firstOrNull()?.isNotEmpty() == true && versions.size == 1 && d.kind == OnlineKind.ANIME

    // r31c Q (item 8): "More like this" opens the new title single-top, so its back-stack entry keeps the old one's id
    // and the page's saved state comes back under the same position key: the inputs alone still restored the last
    // title's scroll. The list's saved state is keyed by the title, so a new title opens at its top and Back to an
    // earlier title still finds that title's own place.
    val listState = androidx.compose.runtime.saveable.rememberSaveable(d.api, d.url, saver = androidx.compose.foundation.lazy.LazyListState.Saver, key = "online_detail_list|${d.api}|${d.url}") {
        androidx.compose.foundation.lazy.LazyListState()
    }
    val artKey = dev.asfakul.yumeiro.library.TitleArt.videoKey(d.api, d.url)
    val myPoster = dev.asfakul.yumeiro.ui.components.rememberTitleArt(artKey, banner = false, fallback = d.posterUrl)
    val myBanner = dev.asfakul.yumeiro.ui.components.rememberTitleArt(artKey, banner = true, fallback = d.backgroundUrl)
    var artSheet by remember { mutableStateOf(false) }
    var posterPreview by remember(d.api, d.url) { mutableStateOf(false) }
    dev.asfakul.yumeiro.ui.components.TitleArtSheet(artKey, artSheet) { artSheet = false }
    ArtworkPreviewDialog(posterPreview, onDismiss = { posterPreview = false }, onEdit = { artSheet = true }) { modifier ->
        PosterImage(myPoster, d.posterHeaders, modifier, contentScale = androidx.compose.ui.layout.ContentScale.Fit)
    }
    // forkbycarl: what Play starts, worked out once for the floating button (the manga page's "Empezar a leer").
    // r50 item 46: a picked season that history is not in plays its own first episode.
    val target = dev.asfakul.yumeiro.online.DetailProgress.playTarget(resumeIndex, ordered.size, pickedSeason != NO_SEASON && seasons.size > 1, episodes.map { it.index })
    val targetEp = target?.let { ordered.getOrNull(it) }
    val canPlay = (d.playData != null || targetEp != null) && d.unsupportedReason == null
    // R28-12: sources for the Play button's episode are found while the page is read, so Play is instant.
    if (canPlay && targetEp != null) LaunchedEffect(d.api, d.url, version, targetEp.data) {
        if (!dev.asfakul.yumeiro.online.OnlineSession.hasSource(ctx, d, targetEp.data, version)) {
            dev.asfakul.yumeiro.online.anticipation.Anticipator.warmForDetail(ctx, d, version, targetEp)
        }
    }
    val canDownload = d.unsupportedReason == null && (d.playData != null || ordered.isNotEmpty()) && d.kind != OnlineKind.LIVE
    val playNow: () -> Unit = {
        // r50 item 46/47: continued from the other version or another source: same episode, same spot.
        val at = dev.asfakul.yumeiro.online.DetailProgress.crossResumeMs(newestHistory, targetEp, target == resumeIndex)
        if (targetEp != null && at != null && dev.asfakul.yumeiro.network.Connectivity.isOnline(ctx)) OnlineSession.play(ctx, playbackDetail, version, target!!, resumeMs = at)
        else if (targetEp != null) onPlay(playbackDetail, version, target!!) else onPlay(playbackDetail, version, -1)
    }
    val epLabel = targetEp?.let { e -> listOfNotNull(e.season?.let { "S$it" }, e.episode?.let { "E$it" }).joinToString("").ifBlank { "episodio ${target + 1}" } }
    val playLabel = when {
        d.playData != null && d.kind == OnlineKind.LIVE -> tr(R.string.watch_live, "Watch live")
        newestHistory != null && targetEp != null && resumeIndex != null && target == resumeIndex -> "Continuar $epLabel"
        resume != null && targetEp == null && resume.positionMs > 15_000 -> "Continuar"
        targetEp != null -> "Reproducir $epLabel"
        else -> "Reproducir"
    }
    Column(Modifier.fillMaxSize()) {
        // forkbycarl: the manga page's top bar: artwork · download · menu (tracking and My List moved to the row below).
        SubPageHeader(title = d.name, onBack = onBack, subtitle = if (updatingMetadata || refreshingSource) androidx.compose.ui.res.stringResource(R.string.metadata_updating) else d.api) {
            IconButton(onClick = refresh) { Icon(Icons.Default.Refresh, "Actualizar") }
            dev.asfakul.yumeiro.ui.components.TitleArtButton { artSheet = true }
            dev.asfakul.yumeiro.fork.VideoTitleMenu(
                d,
                onMarkAll = ordered.takeIf { it.isNotEmpty() }?.let { all -> { on: Boolean -> OnlineHistory.markWatched(ctx, d.api, all.map { it.data }, on) } },
            )
        }
        val summary = dev.asfakul.yumeiro.online.meta.metadataSummary(logRows, updatingMetadata)
        if (summary.isNotEmpty()) Text(summary, color = TextSecondary, fontSize = 12.sp,
            modifier = Modifier.fillMaxWidth().clickable { showLog = true }.padding(horizontal = 16.dp, vertical = 6.dp))
        if (showLog) androidx.compose.material3.AlertDialog(
            onDismissRequest = { showLog = false },
            title = { Text("Metadatos") },
            text = { Text(logRows.joinToString("\n") + "\nDatos disponibles: " +
                dev.asfakul.yumeiro.online.meta.TitleFacts.ratingChips(d.score, d.api, facts).joinToString { it.source }) },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { showLog = false }) { Text("Cerrar") } },
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
    LazyColumn(Modifier.fillMaxSize().testTag("online_detail_list")
        // r33 item 28: swipe left / right on the page moves to the next / previous detail tab.
        .tabSwipe(tabs.indexOf(tab).coerceAtLeast(0), tabs.size, { pickedTab = tabs[it].id }), state = listState, contentPadding = PaddingValues(bottom = 48.dp)) {
        item(key = "hero", contentType = "hero") {
            var trailerVisible by remember(d.api, d.url) { mutableStateOf(false) }
            val trailerAsk = remember(d, facts.languages, revision) {
                val language = facts.languages.firstOrNull()
                val original = dev.asfakul.yumeiro.player.AudioPriority.OFFERED.firstOrNull {
                    dev.asfakul.yumeiro.online.meta.TrailerLanguage.englishName(it).equals(language, true)
                }
                HeroTrailers.Ask(dev.asfakul.yumeiro.online.meta.TitleFacts.cleanTitle(d.name), d.year, original,
            dev.asfakul.yumeiro.online.meta.MangaFacts.searchNames(d.name, d.plot.orEmpty(), d.url).drop(1), revision)
            }
            // forkbycarl: the manga page's header: "Status • Source" under the name, then the same small chips.
            DetailHero(
                name = shownName, api = d.api, poster = myPoster, headers = d.posterHeaders,
                logo = d.logoUrl?.takeIf { it.isNotBlank() } ?: facts.logoUrl, revision = revision, titleKey = artKey, onPosterClick = { posterPreview = true },
                status = dev.asfakul.yumeiro.online.meta.DetailFacts.statusLabel(d),
                backdrop = {
                    myBanner?.let { PosterImage(it, d.posterHeaders, Modifier.fillMaxSize(),
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop) }
                    androidx.compose.runtime.key(d.api, d.url) {
                        HeroTrailer(facts.trailers, trailerAsk, Modifier.fillMaxSize()) { trailerVisible = it }
                    }
                },
                trailerVisible = trailerVisible || myBanner != null,
                pills = {
                    Pill(dev.asfakul.yumeiro.online.OnlineRepository.typeLabel(d.type))
                    year?.let { Pill(it.toString()) }
                    runtime?.let { Pill(if (it >= 60) "${it / 60}h ${it % 60}m" else "${it}m") }
                },
            ) {
                if (page.ageRating) {
                    val age = dev.asfakul.yumeiro.online.meta.AgeRating.from(playbackDetail.contentRating)
                    if (age != null) dev.asfakul.yumeiro.ui.screens.video.ViewerAdvisory(
                        age, playbackDetail.playbackDescriptors, Modifier.testTag("online_detail_age"),
                    )
                }
                val episodeCount = ordered.size.takeIf { it > 1 }?.let { "$it episodios" }
                dev.asfakul.yumeiro.fork.TitleMetadataChips(
                    sourceMetadata + listOfNotNull(episodeCount),
                )
                // F8 (Group O): every real score, each named by who gives it.
                val ownSource = if (dev.asfakul.yumeiro.sources.hub.YumeiroCatalog.refOf(d.url) != null) "TMDB" else d.api
                    val ratings = remember(d.score, ownSource, facts, page) {
                        dev.asfakul.yumeiro.online.meta.TitleFacts.ratingChips(d.score, ownSource, facts)
                            .filter { dev.asfakul.yumeiro.online.meta.TitlePagePrefs.serviceOf(it.source) !in page.off }.sortedBy { dev.asfakul.yumeiro.online.meta.TitleFacts.providerOrder(it.source) }
                }
                if (ratings.isNotEmpty()) RatingChips(ratings)
                val now = remember { System.currentTimeMillis() }
                dev.asfakul.yumeiro.online.meta.DetailFacts.nextAiringText(d.nextAiring, now)?.let {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(it, color = SpotifyGreen, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, modifier = Modifier.weight(1f, fill = false).padding(top = 4.dp).testTag("online_detail_next_airing"))
                        NextEpisodeBell(d)
                    }
                }
            }
        }

        item("quick_actions") {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (canPlay) androidx.compose.material3.FilledIconButton(onClick = playNow, modifier = Modifier.testTag("online_detail_play")) {
                    Icon(Icons.Default.PlayArrow, playLabel)
                }
                if (canDownload) TitleDownloadButton(d, version, ordered, episodes, season?.title?.takeIf { seasons.size > 1 },
                    current = target, onVersion = { version = it }, toolbar = true)
                FavoriteButton(d)
                InterestButton(d)
                if (onOpenSearch != null) SearchAllSourcesButton(shownName, onOpenSearch)
            }
        }
        item("chima_actions") { // forkbycarl: same row as the manga page
            dev.asfakul.yumeiro.fork.VideoActionRow(d) {
                dev.asfakul.yumeiro.ui.screens.tracking.TrackButton(
                    dev.asfakul.yumeiro.tracking.mal.MalTrack.videoKey(d.api, d.url), d.name, manga = false, year = d.year,
                )
            }
        }
        item("actions") {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                d.unsupportedReason?.let {
                    StateMessage(Icons.Default.ErrorOutline, tr(R.string.cant_play_this_title, "Can't play this title"), it, tint = WarnColor, testTag = "online_detail_unsupported")
                }
                // r48 item 40: the last activity on this title, from this source or any other one (another extension
                // or an old address), with a way to carry on from there on this page's source.
                if (canPlay) LastActivity(d, version, resume, historyVersion)
                // r31 §10: Rate moved to the Rate tab under the player.
                (facts.synopsis ?: d.plot)?.takeIf { it.isNotBlank() }?.let {
                    dev.asfakul.yumeiro.fork.TitleSynopsis("${d.api}|${d.url}", it, Modifier.padding(top = 10.dp).testTag("online_detail_plot"))
                }
                val cleanTags = dev.asfakul.yumeiro.ui.components.rememberCleanGenres(d.tags)
                if (cleanTags.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    dev.asfakul.yumeiro.fork.MangaGenreChips(cleanTags, onOpenSearch?.let { open ->
                        { genre -> OnlineSearchPending.query = genre; open() }
                    })
                }
                // r39 item 42: the person's note on this title (on the phone only; shows offline too).
                Spacer(Modifier.height(12.dp))
                dev.asfakul.yumeiro.fork.TitleExtras("${d.api}|${d.url}", label = "Notas") {
                    dev.asfakul.yumeiro.ui.components.TitleNoteCard(dev.asfakul.yumeiro.library.TitleArt.videoKey(d.api, d.url))
                }
            }
        }

        // r73 item 54 (StreamLah #44): moments bookmarked in the player, "S01E05 - 12:34 - 24 Dec 2026"; a tap plays there.
        item("moments") { MomentBookmarksSection(d, version) }

        if (tabs.isNotEmpty()) item("tabs") { DetailTabRow(tabs, tab, facts.trailers.size) { pickedTab = it.id } }
        tabItems(tabSwitch) { when (tab) {
            DetailTab.EPISODES -> {
                item("ep_pickers") {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (seasons.size > 1) DetailDropdown(
                            tr(R.string.sf_season, "Season"), season?.title.orEmpty(), seasons.map { it.title }, seasonIndex, "online_seasons", Modifier.weight(1f), icon = dev.asfakul.yumeiro.ui.icons.HugeIcons.Calendar03,
                        ) { pickedSeason = seasons.getOrNull(it)?.let { s -> s.number ?: UNNUMBERED } ?: NO_SEASON }
                        if (showAudio) DetailDropdown(
                            stringResource(R.string.audio), version.ifBlank { "Default" }, versions.map { it.ifBlank { "Default" } }, versions.indexOf(version), "online_audio",
                            Modifier.weight(1f), optionTag = { "online_version_" + versions[it] }, icon = Icons.Default.Mic,
                        ) { version = versions[it] }
                        if (runs.size > 1) DetailDropdown(
                            tr(R.string.ep_run_source, "Source"), OnlineSession.runLabel(run.orEmpty()), runs.map { OnlineSession.runLabel(it) }, runs.indexOf(run).coerceAtLeast(0), "online_episode_run",
                            Modifier.weight(1f), optionTag = { "online_episode_run_$it" }, icon = Icons.Default.Mic,
                        ) { pickedRun = runs[it] }
                        if (seasons.size <= 1 && !showAudio && runs.size <= 1) Spacer(Modifier.weight(1f))
                    }
                }
                if (episodes.isNotEmpty()) {
                    item("ep_header") {
                        Row(Modifier.fillMaxWidth().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) { SectionHeader(if (seasons.size > 1) season?.title ?: tr(R.string.episodes, "Episodes") else tr(R.string.episodes, "Episodes"), episodeCountText(episodes.map { it.value }, episodes.mapNotNull { labelled[it.index].second }.distinct().size)) }
                            if (episodes.size > 1) IconButton(onClick = { EpisodeOrder.setNewestFirst(ctx, newestFirst != true) }, modifier = Modifier.testTag("online_episode_order")) {
                                Icon(Icons.Default.SwapVert,
                                    if (newestFirst == true) tr(R.string.newest_first, "Newest first") else tr(R.string.oldest_first, "Oldest first"), tint = if (newestFirst == true) SpotifyGreen else TextSecondary)
                            }
                            IconButton(onClick = { gridMode = !gridMode }, modifier = Modifier.testTag("online_episode_layout")) {
                                Icon(if (gridMode) Icons.AutoMirrored.Filled.ViewList else Icons.Default.GridView, if (gridMode) tr(R.string.show_as_list, "Show as list") else tr(R.string.show_as_grid, "Show as grid"), tint = TextSecondary)
                            }
                        }
                    }
                    if (gridMode) {
                        // Numbered tiles: fastest way through long anime seasons.
                        items(tileRows, key = { "epg_" + it.first().index }, contentType = { "episode_tiles" }) { line ->
                            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                line.forEach { (i, e) ->
                                    val p = remember(historyVersion, e.data) { OnlineHistory.progressOf(d.api, e.data) }
                                    EpisodeTile(enriched[e] ?: e, tag = if (runs.size > 1) null else labelled[i].second, current = i == resumeIndex, progress = if (page.progress) p?.fraction ?: 0f else 0f, watched = p?.finished == true || watchedIndex.contains(e), downloads = downloads, detail = d, version = version, modifier = Modifier.weight(1f), fresh = statusOf(e, p) == dev.asfakul.yumeiro.online.EpisodeStatus.Fresh, onLongClick = { markFor = IndexedValue(i, e) }) { onPlay(playbackDetail, version, i) }
                                }
                                repeat(tileCols - line.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    } else {
                        items(shownEpisodes, key = { "ep_" + it.index + it.value.data }, contentType = { "episode" }) { (i, e) ->
                            val p = remember(historyVersion, e.data) { OnlineHistory.progressOf(d.api, e.data) }
                            EpisodeRow(enriched[e] ?: e, d, stills.takeIf { enrich }, progress = if (page.progress) p?.fraction ?: 0f else 0f, watched = p?.finished == true || watchedIndex.contains(e), status = statusOf(e, p), trailing = { EpisodeDownloadIcon(d, version, i, e, downloads) }, onLongClick = { markFor = IndexedValue(i, e) }) { onPlay(playbackDetail, version, i) }
                        }
                    }
                    if (EpisodeWindow.hasMore(epLimit, episodes.size)) item("ep_more") {
                        dev.asfakul.yumeiro.ui.components.GlassOutlinedButton(
                            onClick = { epLimit = EpisodeWindow.more(epLimit, episodes.size) }, shape = yuRound(22),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).heightIn(min = 46.dp).testTag("online_episodes_more"),
                        ) {
                            Text(tr(R.string.show_more, "Show more (%1\$s)", episodes.size), color = TextPrimary, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            DetailTab.DETAILS -> aboutItems(d, facts, tagPrefix = "online_detail")
            DetailTab.OVERVIEW -> rich?.let { richOverviewItems(it, richProgress, showSynopsis = d.plot.isNullOrBlank()) }
            DetailTab.CHARACTERS -> rich?.let { richPeopleItems(it, openRec, only = setOf("characters")) }
            DetailTab.STAFF -> rich?.let { richPeopleItems(it, openRec, only = setOf("staff")) }
            DetailTab.SIMILAR -> rich?.let { richPeopleItems(it, openRec, only = setOf("similar")) }
            DetailTab.RELATIONS -> if (relations.isNotEmpty()) item("relations") { RelationsRow(relations, openRec) }
                else rich?.let { richPeopleItems(it, openRec, only = setOf("relations")) }
            DetailTab.CAST -> if (facts.cast.isNotEmpty()) castItems(facts, tagPrefix = "online_detail") { title, trailing -> SectionHeader(title, trailing) }
                else rich?.let { richPeopleItems(it, openRec, only = setOf("cast")) }
            DetailTab.PRODUCTION -> productionItems(facts, tagPrefix = "online_detail", loading = false) { title, trailing -> SectionHeader(title, trailing) }
            DetailTab.TRAILER -> trailerItems(ctx, d, facts, tagPrefix = "online_detail") { title, trailing -> SectionHeader(title, trailing) }
            null -> Unit
        } }
        // B20: anime alike in characters and story (AniList tags), beside the source's own "More like this".
        val similarRef = dev.asfakul.yumeiro.intel.TasteRefs.online(d)?.takeIf { it.category == dev.asfakul.yumeiro.intel.MediaCategory.ANIME }
        if (page.similar && similarRef != null) item("similar_story") { dev.asfakul.yumeiro.ui.screens.intel.SimilarByStory(similarRef, gutter = 16.dp) }
        if (page.similar && tab == DetailTab.SIMILAR && d.recommendations.isNotEmpty()) {
            item("recs") {
                Column {
                    SectionHeader(tr(R.string.more_like_this, "More like this"))
                    PosterGrid(d.recommendations, onClick = { OnlineRepository.previews[it.key] = it; onOpenTitle(it) })
                }
            }
        }
    }
    }
    }
}

@Composable
internal fun EpisodeRow(e: OnlineEpisode, d: OnlineDetail, stills: Map<String, String>?, progress: Float = 0f, watched: Boolean = false, playing: Boolean = false, status: dev.asfakul.yumeiro.online.EpisodeStatus? = null, trailing: @Composable () -> Unit = {}, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    Surface(shape = yuRound(16), color = if (playing) SpotifyGreen.copy(alpha = 0.13f) else GlassFill, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(yuRound(16)).combinedClickable(onLongClick = onLongClick, onClick = onClick).semantics { if (watched) stateDescription = "Watched" }.testTag("online_episode")) {
        Column {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(112.dp).aspectRatio(16f / 9f).clip(yuRound(10))) {
                if (dev.asfakul.yumeiro.online.EpisodeStills.imageFor(d, e, stills) != null) {
                    EpisodeThumb(d, e, stills, Modifier.fillMaxSize())
                } else Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
                    Text(e.episode?.let { "E$it" } ?: "▶", color = TextSecondary)
                }
                if (progress > 0.01f) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.2f))) {
                    Box(Modifier.fillMaxWidth(progress).height(3.dp).background(SpotifyGreen))
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(e.label, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                // R28-47: the air date and the episode's own score next to the length, when the source sends them.
                val runtime = listOfNotNull(
                    if (playing) "Reproduciendo" else if (watched && status == null) "Visto" else null,
                    e.runtimeMin?.takeIf { it > 0 }?.let { "$it min" },
                    e.date?.let { java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(it)) },
                    e.score?.let { "★ " + String.format(java.util.Locale.ROOT, "%.1f", it) },
                ).joinToString("  ·  ").ifBlank { null }
                if (status != null) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(status.label, color = if (status is dev.asfakul.yumeiro.online.EpisodeStatus.InProgress) TextSecondary else SpotifyGreen, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.testTag("online_episode_status"))
                    if (runtime != null) Text("  ·  $runtime", color = TextTertiary, fontSize = 11.sp)
                } else runtime?.let { Text(it, color = TextTertiary, fontSize = 11.sp) }
            }
            trailing()
        }
            e.description?.takeIf { it.isNotBlank() }?.let { description ->
                var expanded by remember(e.data) { mutableStateOf(false) }
                Text(description, color = TextSecondary, fontSize = 12.sp, lineHeight = 17.sp,
                    maxLines = if (expanded) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(10.dp))
            }
        }
    }
}

/**
 * R28-47 (owner: "the page and the stream details aren't in sync"): the hero is laid out exactly as on the loaded
 * page, from the card that was tapped (poster, backdrop, name, type, year, score), so nothing moves when the
 * details arrive; only the parts the card can't know (buttons, plot, episodes) wait as placeholders.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DetailSkeleton(preview: OnlineItem?, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().testTag("online_detail_loading")) {
        SubPageHeader(
            title = preview?.name ?: tr(R.string.title, "Title"),
            onBack = onBack,
            subtitle = preview?.api,
        )
        DetailHero(
            name = preview?.name.orEmpty(), api = preview?.api.orEmpty(), poster = preview?.posterUrl,
            headers = preview?.posterHeaders.orEmpty(), logo = null,
            pills = {
                preview?.type?.let { Pill(dev.asfakul.yumeiro.online.OnlineRepository.typeLabel(it)) }
                preview?.year?.let { Pill("$it", TextSecondary) }
                preview?.quality?.let { Pill(it, TextSecondary) }
                preview?.score?.takeIf { it > 0 }?.let { Pill("★ " + String.format(java.util.Locale.ROOT, "%.1f", it), TextSecondary) }
            },
        ) {}
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SkeletonBlock(null, 50.dp, shape = yuRound(24))
            SkeletonBlock(null, 12.dp); SkeletonBlock(null, 12.dp); SkeletonBlock(220.dp, 12.dp)
            Spacer(Modifier.height(8.dp))
            SkeletonBlock(null, 96.dp, shape = yuRound(16))
            repeat(3) { SkeletonBlock(null, 64.dp, shape = yuRound(16)) }
        }
    }
}

/**
 * 22-Dec item 11: the age rating as its own clear badge (white outline, bold), the way streaming apps show
 * "16+" or "PG-13", instead of a grey pill like the year. TalkBack reads "Age rating PG-13".
 */
@Composable
internal fun AgeBadge(rating: String) {
    val said = tr(R.string.r70_age_rating, "Age rating %1\$s", rating)
    Text(
        rating.take(12), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1,
        modifier = Modifier.clip(yuRound(4)).border(1.dp, Color.White.copy(alpha = 0.85f), yuRound(4))
            .background(Color.Black.copy(alpha = 0.35f)).padding(horizontal = 6.dp, vertical = 1.dp)
            .semantics { contentDescription = said }.testTag("online_detail_age"),
    )
}

private const val RAW_NAME_LINES = 6

/** The top of a title page — backdrop, poster, name and pills — shared by the loading and the loaded page. */
@OptIn(ExperimentalLayoutApi::class)
@Suppress("LongParameterList") // Compose slots (pills, topEnd, extra) and the hero's art.
@Composable
private fun DetailHero(
    name: String, api: String, poster: String?, headers: Map<String, String>, logo: String?, revision: Int = 0, titleKey: String? = null,
    pills: @Composable () -> Unit, onPosterClick: (() -> Unit)? = null, status: String? = null,
    backdrop: (@Composable () -> Unit)? = null, trailerVisible: Boolean = false,
    extra: @Composable () -> Unit,
) {
    dev.asfakul.yumeiro.fork.TitleHeader(
        headers = headers,
        cover = poster,
        title = name,
        author = null,
        status = status,
        source = api,
        modifier = Modifier.testTag("online_detail_hero"),
        backdrop = backdrop,
        bannerOverlay = {
            if (logo != null) OfficialTitleLogo(logo, revision, titleKey)
        },
        backdropHeight = if (trailerVisible || logo != null) 132.dp else 0.dp,
        onCoverClick = onPosterClick,
        titleTag = "online_detail_title",
        poster = {
            Box(Modifier.fillMaxSize().testTag("online_detail_poster")) {
                if (poster != null) PosterImage(poster, headers, Modifier.fillMaxSize(), titleKey = titleKey)
                else Box(Modifier.fillMaxSize().shimmer(yuRound(14)))
            }
        },
        details = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { pills() }
            extra()
        },
    )
}

@Composable
private fun EpisodeTile(e: OnlineEpisode, tag: String? = null, current: Boolean, progress: Float, watched: Boolean, modifier: Modifier, downloads: androidx.compose.runtime.State<List<dev.asfakul.yumeiro.online.download.OnlineDownloads.Item>>, detail: OnlineDetail, version: String, fresh: Boolean = false, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    val download = episodeDownload(downloads, detail, version, e)
    val downloaded = download?.status == dev.asfakul.yumeiro.online.download.OnlineDownloads.Status.DONE
    val bg = when { current -> SpotifyGreen.copy(alpha = 0.24f); watched -> TextPrimary.copy(alpha = 0.04f); else -> GlassFill }
    Box(modifier.aspectRatio(1.25f).clip(yuRound(12)).background(bg).combinedClickable(onLongClick = onLongClick, onClick = onClick)
        // r50 item 47: the watched state is read out (TalkBack), the same one the overview counts.
        .semantics { if (watched) stateDescription = "Watched" }.testTag("online_episode"), contentAlignment = Alignment.Center) {
        Text(e.episode?.toString() ?: "•", color = if (watched) TextTertiary else TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        if (tag != null) Text(tag, color = TextSecondary, fontSize = 9.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.TopStart).padding(start = 5.dp, top = 3.dp, end = 14.dp).testTag("online_episode_tag"))
        // NF-1: a small green dot for an episode added since the last visit (TalkBack reads "Fresh").
        if (fresh && !downloaded) Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(7.dp).clip(CircleShape).background(SpotifyGreen).semantics { contentDescription = "Fresh" }.testTag("online_episode_fresh"))
        if (downloaded) Icon(Icons.Default.CheckCircle, stringResource(R.string.downloaded_2), tint = SpotifyGreen, modifier = Modifier.align(Alignment.TopEnd).padding(3.dp).size(12.dp))
        download?.progressLabel?.let {
            Text(it, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp),
                color = TextSecondary, fontSize = 10.sp, lineHeight = 11.sp, maxLines = 1)
        }
        if (progress > 0.01f) {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(dev.asfakul.yumeiro.ui.theme.TextPrimary.copy(alpha = 0.14f))) {
                Box(Modifier.fillMaxWidth(progress).height(3.dp).background(SpotifyGreen))
            }
        }
    }
}

/**
 * Header count. NBUG-5: when one list holds several language runs ([runs] > 1) the count is of different
 * episodes, not of entries — Blue Lock's Dub list said "59 episodes" for 24.
 */
/** r36 R1: the run that holds the episode the user is watching (so the page opens on it). */
private fun resumeRunOf(labelled: List<Pair<OnlineEpisode, String?>>, d: OnlineDetail, version: String): String? {
    val e = OnlineHistory.entry(d.api, d.url)?.takeIf { it.version == version }?.episodeData ?: return null
    return labelled.firstOrNull { it.first.data == e }?.second
}

internal fun episodeCountText(list: List<OnlineEpisode>, runs: Int): String {
    val n = if (runs > 1) OnlineSession.distinctEpisodeCount(list) else list.size
    return "$n episode${if (n == 1) "" else "s"}" + if (runs > 1) " · $runs versions" else ""
}

internal fun formatClock(ms: Long): String {
    val t = (ms / 1000).coerceAtLeast(0)
    val h = t / 3600; val m = (t % 3600) / 60; val sec = t % 60
    return if (h > 0) String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, sec) else String.format(java.util.Locale.US, "%d:%02d", m, sec)
}

/**
 * r31 §9: My List in the banner's top-right corner. Not in the list: a tap adds it. In the list: a tap opens the
 * list status (Watching, Completed …) and Remove from My List.
 */
@Composable
private fun MyListCorner(d: OnlineDetail) {
    val context = LocalContext.current
    val saved by dev.asfakul.yumeiro.online.OnlineBookmarks.items.collectAsState()
    // F-09: a Favorite-only title is saved but not in My List.
    val b = saved.firstOrNull { it.api == d.api && it.url == d.url }?.takeIf { it.listed }
    var menu by remember { mutableStateOf(false) }
    // Q4 (r52): a title just added asks for its categories (closing keeps it in Planning).
    var askCategories by remember { mutableStateOf(false) }
    fun toggle() {
        val item = OnlineItem(d.name, d.url, d.api, d.posterUrl, d.posterHeaders, d.type)
        val now = dev.asfakul.yumeiro.online.OnlineBookmarks.toggle(context, item, dev.asfakul.yumeiro.online.NewEpisodesWorker.episodeCount(d))
        dev.asfakul.yumeiro.ui.components.AppMessages.show(context, if (now) tr(R.string.added_to_my_list, "Added to My List") else tr(R.string.removed_from_my_list, "Removed from My List"))
        askCategories = now
    }
    if (askCategories) dev.asfakul.yumeiro.ui.screens.library.SaveCategoryPrompt(
        dev.asfakul.yumeiro.library.LibraryCategories.Domain.VIDEO, d.name, d.api + "|" + d.url,
    ) { askCategories = false }
    val label = if (b != null) tr(R.string.in_my_list, "In My List") else tr(R.string.my_list, "My List")
    Box {
        Row(
            Modifier.heightIn(min = 44.dp).clip(yuRound(22)).background(Color.Black.copy(alpha = 0.40f))
                .clickable(onClickLabel = label) { if (b == null) toggle() else menu = true }
                .padding(start = 10.dp, end = 12.dp).testTag("online_detail_mylist")
                .semantics(mergeDescendants = true) { contentDescription = label },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(if (b != null) Icons.Default.Check else Icons.Default.Add, null, tint = if (b != null) SpotifyGreen else Color.White, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(4.dp))
            Text(if (b != null) b.status.label else tr(R.string.my_list, "My List"), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
        dev.asfakul.yumeiro.ui.components.YuMenu(menu, onDismissRequest = { menu = false }) {
            dev.asfakul.yumeiro.online.OnlineBookmarks.Status.picks.forEach { st ->
                dev.asfakul.yumeiro.ui.components.YuMenuItem(
                    text = { Text(st.label, fontWeight = if (b?.status == st) FontWeight.Bold else FontWeight.Normal) },
                    onClick = { dev.asfakul.yumeiro.online.OnlineBookmarks.setStatus(context, d.api, d.url, st); menu = false },
                    modifier = Modifier.testTag("online_mylist_status"),
                )
            }
            dev.asfakul.yumeiro.ui.components.YuMenuItem(
                text = { Text(tr(R.string.remove_from_my_list, "Remove from My List")) },
                onClick = { menu = false; toggle() }, modifier = Modifier.testTag("online_mylist_remove"),
            )
        }
    }
}

/** F-09: Favorite, independent of My List (r31 §9: in the row under the banner, beside Play and Download). */
@Composable
private fun FavoriteButton(d: OnlineDetail) {
    val context = LocalContext.current
    val saved by dev.asfakul.yumeiro.online.OnlineBookmarks.items.collectAsState()
    val fav = saved.firstOrNull { it.api == d.api && it.url == d.url }?.favorite == true
    var pick by remember(d.url) { mutableStateOf(false) }
    var adding by remember(d.url) { mutableStateOf(false) }
    if (pick) dev.asfakul.yumeiro.ui.screens.library.SaveCategoryPrompt(
        dev.asfakul.yumeiro.library.LibraryCategories.Domain.VIDEO, d.name, d.api + "|" + d.url,
        newlySaved = adding, onRemove = { dev.asfakul.yumeiro.online.OnlineBookmarks.remove(context, d.api, d.url) },
    ) { pick = false }
    Box(Modifier.size(50.dp).clip(yuRound(24)).border(1.dp, TextSecondary, yuRound(24))
        .testTag("online_detail_favorite").combinedClickable(
            onLongClick = {
                adding = saved.none { it.api == d.api && it.url == d.url && it.listed }
                if (adding) dev.asfakul.yumeiro.online.OnlineBookmarks.save(context,
                    OnlineItem(d.name, d.url, d.api, d.posterUrl, d.posterHeaders, d.type))
                pick = true
            },
        onClick = {
            val item = OnlineItem(d.name, d.url, d.api, d.posterUrl, d.posterHeaders, d.type)
            val c = dev.asfakul.yumeiro.online.OnlineBookmarks.toggleFavorite(context, item)
            dev.asfakul.yumeiro.ui.components.AppMessages.show(context, if (c == dev.asfakul.yumeiro.online.OnlineBookmarks.Change.ADDED) tr(R.string.added_to_favorites, "Added to Favorites") else tr(R.string.removed_from_favorites, "Removed from Favorites"))
        },
        ).semantics { contentDescription = if (fav) "Remove from Favorites" else "Add to Favorites" },
        contentAlignment = Alignment.Center) {
        Icon(if (fav) Icons.Default.Favorite else Icons.Default.FavoriteBorder, null, tint = if (fav) dev.asfakul.yumeiro.ui.theme.FavoriteTone else TextPrimary)
    }
}

/**
 * Items 58-B / 59-A on the title page: a thumbs icon (filled when Interested, crossed eye when Not interested) that
 * opens the same Interested / Not interested / More / Less like this rows as a poster's long press, with this
 * title's genres so similar titles move too.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InterestButton(d: OnlineDetail) {
    val context = LocalContext.current
    val snap by dev.asfakul.yumeiro.intel.Interest.state.collectAsState()
    remember(d.url) { dev.asfakul.yumeiro.intel.Interest.snapshot(context) }
    val item = remember(d.url, d.api) { OnlineItem(d.name, d.url, d.api, d.posterUrl, d.posterHeaders, d.type) }
    val kind = item.interestKind()
    val key = dev.asfakul.yumeiro.intel.TasteRefs.onlineKey(d.api, d.url)
    val state = snap.mark(kind, key)?.state
    var open by remember { mutableStateOf(false) }
    val label = when (state) {
        dev.asfakul.yumeiro.intel.Interest.State.INTERESTED -> tr(R.string.fb_interested, "Interested")
        dev.asfakul.yumeiro.intel.Interest.State.NOT_INTERESTED -> tr(R.string.fb_not_interested, "Not interested")
        null -> tr(R.string.fb_interested, "Interested") + " / " + tr(R.string.fb_not_interested, "Not interested")
    }
    dev.asfakul.yumeiro.ui.components.GlassOutlinedButton(
        onClick = { open = true }, shape = yuRound(24), contentPadding = PaddingValues(horizontal = 14.dp),
        modifier = Modifier.height(50.dp).testTag("online_detail_interest").semantics { contentDescription = label },
    ) {
        Icon(
            when (state) { dev.asfakul.yumeiro.intel.Interest.State.NOT_INTERESTED -> Icons.Default.VisibilityOff; dev.asfakul.yumeiro.intel.Interest.State.INTERESTED -> Icons.Default.ThumbUp; null -> Icons.Default.ThumbUpOffAlt },
            null, tint = if (state == dev.asfakul.yumeiro.intel.Interest.State.INTERESTED) SpotifyGreen else TextPrimary,
        )
    }
    if (open) dev.asfakul.yumeiro.ui.components.YuSheet(onDismissRequest = { open = false }) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp).testTag("online_interest_sheet")) {
            Text(d.name.replace('\n', ' '), color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(8.dp))
            InterestRows(InterestTarget(kind, key, d.name, d.tags, dev.asfakul.yumeiro.intel.TasteRefs.online(d))) { open = false }
        }
    }
}

/** F8: one chip per provider score ("IMDb 8.7 · 2.1M votes", "TMDB 8.2", "MyAnimeList 8.9"). */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun RatingChips(list: List<dev.asfakul.yumeiro.online.meta.TitleFacts.Rating>) {
    Column(Modifier.padding(top = 6.dp).testTag("online_detail_ratings"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        list.forEach { r ->
            val imdb = r.source == "IMDb"
            Row(
                Modifier.clip(yuRound(8)).background(dev.asfakul.yumeiro.ui.theme.TextPrimary.copy(alpha = 0.08f)).padding(horizontal = 6.dp, vertical = 3.dp)
                    .testTag(if (imdb) "online_detail_imdb" else "online_detail_rating"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 22-Dec item 12: the source's real mark (IMDb, TMDB, MyAnimeList, AniList, Trakt, Simkl, Refract) or,
                // for an extension's own score, that extension's logo; never letters in a box.
                val key = dev.asfakul.yumeiro.ui.components.BrandMarks.ratingKey(r.source)
                if (key != null) dev.asfakul.yumeiro.ui.components.BrandMark(key, "", dev.asfakul.yumeiro.ui.components.BrandMarks.ratingTint(key),
                    size = if (imdb) 26.dp else 16.dp, modifier = Modifier.semantics { contentDescription = r.source })
                else ExtensionLogo(r.source, size = 16.dp, modifier = Modifier.clip(yuRound(4)))
                if (!imdb) {
                    val name = if (r.source == dev.asfakul.yumeiro.online.meta.TrackerRatings.REFRACT_OWN) tr(R.string.rating_refract_own, "Your Refract") else r.source.take(24)
                    Text(" $name", color = TextSecondary, fontSize = 11.sp, maxLines = 1)
                }
                Text(String.format(java.util.Locale.US, " %.1f", r.value) + if (r.max == 10) "" else "/${r.max}", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                r.votes?.let { Text(" · " + dev.asfakul.yumeiro.online.meta.TitleFacts.voteCountText(it) + " " + androidx.compose.ui.res.stringResource(R.string.detail_vote_label), color = TextTertiary, fontSize = 11.sp) }
            }
        }
    }
}

/** Season picker state: nothing picked yet, and the season without a number ("Episodes"). */
private const val NO_SEASON = Int.MIN_VALUE
private const val UNNUMBERED = Int.MIN_VALUE + 1

/**
 * r41 item 63: what [dev.asfakul.yumeiro.meta.MediaDetailService] needs for a video title: anime through AniList
 * (its ids when the extension gives them), films and series through TMDB (Yumeiro catalog id, TMDB id or IMDb id).
 * Live channels and other videos have no rich page.
 */
internal fun richRequestOf(d: OnlineDetail): dev.asfakul.yumeiro.meta.MediaDetailService.Request? {
    val ref = dev.asfakul.yumeiro.sources.hub.YumeiroCatalog.refOf(d.url)
    val kind = when {
        ref != null -> if (ref.kind == "movie") dev.asfakul.yumeiro.meta.MediaDetails.Kind.MOVIE else dev.asfakul.yumeiro.meta.MediaDetails.Kind.SERIES
        dev.asfakul.yumeiro.online.anime.AnimeIds.isAnime(d) -> dev.asfakul.yumeiro.meta.MediaDetails.Kind.ANIME
        d.kind == OnlineKind.MOVIE -> dev.asfakul.yumeiro.meta.MediaDetails.Kind.MOVIE
        d.kind == OnlineKind.SERIES -> dev.asfakul.yumeiro.meta.MediaDetails.Kind.SERIES
        else -> return null
    }
    return dev.asfakul.yumeiro.meta.MediaDetailService.Request(
        kind = kind, title = d.name, year = d.year, altTitles = d.altTitles.take(4),
        aniListId = d.aniListId, malId = d.malId, tmdbId = ref?.id?.toInt() ?: d.tmdbId, imdbId = d.imdbId,
    )
}

/**
 * r48 item 40: "Last watched" under the Play row: episode, spot, when and where. Watched on another source, it offers
 * "Resume E3 here", which plays the same episode (by season and number) on this page's source from the same spot.
 */
@Composable
private fun LastActivity(d: OnlineDetail, version: String, own: OnlineHistory.Entry?, historyVersion: Int) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val all by OnlineHistory.entries.collectAsState()
    val series = d.playData == null || d.episodes.values.any { it.isNotEmpty() }
    val other = remember(all, historyVersion, d.api, d.url) { if (own != null) null else OnlineHistory.elsewhere(all, d.api, d.url, d.name, series) }
    val e = own ?: other ?: return
    // r50 items 40/46: a watch on another source resumes in the version it was watched in (Dub stays Dub).
    val playVersion = remember(other, d.versions, version) { other?.let { OnlineHistory.resumeVersion(it.version, d.versions, version) } ?: version }
    val eps = remember(d, playVersion) { OnlineSession.episodesOf(d, playVersion) }
    val idx = remember(e, eps) { if (other != null) OnlineHistory.episodeIndexFor(other, eps) else null }
    val spot = if (e.durationMs > 0 && e.positionMs > 0) formatClock(e.positionMs) + " / " + formatClock(e.durationMs) else null
    val line = listOfNotNull(e.episodeLabel?.substringBefore(" · "), spot, dev.asfakul.yumeiro.ui.screens.stream.relativeTime(e.updatedAt), e.api.takeIf { other != null }).joinToString(" · ")
    Surface(shape = yuRound(14), color = GlassFill, modifier = Modifier.fillMaxWidth().padding(top = 10.dp).testTag("online_detail_last_activity")) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(tr(R.string.deck_last_watched, "Last watched"), color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Text(line, color = TextPrimary, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("online_detail_last_activity_text"))
                if (e.fraction > 0f) Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(3.dp).clip(yuRound(2)).background(Color.White.copy(alpha = 0.18f))) {
                    Box(Modifier.fillMaxWidth(e.fraction).height(3.dp).background(SpotifyGreen))
                }
            }
            if (other != null && idx != null) {
                val label = e.episodeLabel?.substringBefore(" · ")?.takeIf { idx >= 0 }
                TextButton(onClick = { OnlineSession.play(ctx, d, playVersion, idx, resumeMs = other.positionMs.takeIf { it > 15_000 }) },
                    modifier = Modifier.testTag("online_detail_resume_here")) {
                    Text(if (label != null) tr(R.string.la_resume_here, "Resume %1\$s here", label) else tr(R.string.widget_resume, "Resume"), color = SpotifyGreen, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/**
 * Q12 (r52): a reminder for the next episode this title's source lists (any extension). One reminder with the
 * Upcoming page's bell for the same title; the notification follows Settings → Notifications → New episodes.
 */
@Composable
private fun NextEpisodeBell(d: OnlineDetail) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val zone = remember { java.time.ZoneId.systemDefault() }
    val r = remember(d.name, d.kind, d.nextAiring) {
        dev.asfakul.yumeiro.online.upcoming.ReleaseReminders.fromSource(d.name, d.kind == OnlineKind.ANIME, d.posterUrl, d.nextAiring, zone)
    } ?: return
    val all by dev.asfakul.yumeiro.online.upcoming.ReleaseReminders.all.collectAsState()
    LaunchedEffect(r) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { dev.asfakul.yumeiro.online.upcoming.ReleaseReminders.noteSource(context, r) } }
    }
    val on = all.any { it.key == r.key }
    val label = if (on) tr(R.string.rr_reminder_on, "Reminder on") else tr(R.string.rr_remind_me, "Remind me")
    androidx.compose.material3.IconButton(
        onClick = {
            scope.launch {
                val now = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { dev.asfakul.yumeiro.online.upcoming.ReleaseReminders.toggle(context, r) }
                if (now) {
                    val allowed = dev.asfakul.yumeiro.notify.AppNotifier.systemAllowed(context)
                    dev.asfakul.yumeiro.ui.components.AppMessages.show(context,
                        if (allowed) tr(R.string.rr_added, "You'll get a notification when %1\$s is out", d.name)
                        else tr(R.string.rr_notifications_off, "Reminder saved, but notifications are off for YumePlus. Turn them on in Settings → Notifications."))
                }
            }
        },
        modifier = Modifier.testTag("online_detail_remind").semantics { stateDescription = label },
    ) {
        Icon(
            if (on) Icons.Default.NotificationsActive else Icons.Default.NotificationsNone, label,
            tint = if (on) SpotifyGreen else TextSecondary, modifier = Modifier.size(20.dp),
        )
    }
}

/** r73 item 54: the title's bookmarked moments (nothing is drawn while there are none). */
@Composable
private fun MomentBookmarksSection(d: OnlineDetail, version: String) {
    val ctx = LocalContext.current
    remember(ctx) { dev.asfakul.yumeiro.online.MomentBookmarks.ensureLoaded(ctx); true }
    val all by dev.asfakul.yumeiro.online.MomentBookmarks.items.collectAsState()
    val mine = remember(all, d.api, d.url) { all.filter { it.api == d.api && it.titleUrl == d.url } }
    if (mine.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).testTag("online_detail_moments")) {
        Text(tr(R.string.bookmarks_moments, "Bookmarks"), color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
        mine.forEachIndexed { i, m ->
            Row(
                Modifier.fillMaxWidth().clip(yuRound(10)).clickable {
                    val v = m.version.takeIf { it in d.versions } ?: version
                    val idx = dev.asfakul.yumeiro.online.MomentBookmarks.indexIn(m, OnlineSession.episodesOf(d, v))
                    OnlineSession.play(ctx, d, v, idx, resumeMs = m.positionMs)
                }.padding(vertical = 6.dp).testTag("moment_row_$i"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(androidx.compose.material.icons.Icons.Default.Bookmark, null, tint = SpotifyGreen, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(dev.asfakul.yumeiro.online.MomentBookmarks.line(m), color = TextPrimary, fontSize = 14.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).testTag("moment_line_$i"))
                IconButton(onClick = { dev.asfakul.yumeiro.online.MomentBookmarks.remove(ctx, m.id) }, modifier = Modifier.testTag("moment_delete_$i")) {
                    Icon(androidx.compose.material.icons.Icons.Default.Close, tr(R.string.remove_bookmark_moment, "Remove bookmark"), tint = TextTertiary)
                }
            }
        }
    }
}

/** r73 item 56: the text to search for (spaces tidied), or null when there is none. */
internal fun searchAllQuery(text: String): String? = dev.asfakul.yumeiro.online.meta.RawTitles.tidy(text)

/**
 * r73 item 56: true when a change should be ignored because it only wipes the starting title before the user
 * typed anything. The Android TV 7 keyboard (API 24 emulator, run 51617640163) empties the box when it opens;
 * only right after opening, before any key, so a person's own clearing later still works.
 */
internal fun keepSeedOnWipe(seed: String, current: String, next: String, touched: Boolean, sinceOpenMs: Long): Boolean =
    !touched && sinceOpenMs in 0..SEED_GUARD_MS && seed.isNotEmpty() && current == seed && next.isEmpty()

/** How long after the box opens a keyboard wipe is undone; later a "select all, delete" is the person's own choice. */
internal const val SEED_GUARD_MS = 3_000L

/** r73 item 56: asks for the search text (the title, editable), then searches every installed source for it. */
@Composable
private fun SearchAllSourcesButton(title: String, onOpenSearch: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    dev.asfakul.yumeiro.ui.components.GlassOutlinedButton(
        onClick = { open = true },
        shape = yuRound(24), contentPadding = PaddingValues(horizontal = 14.dp),
        modifier = Modifier.height(50.dp).testTag("online_detail_search_all").semantics { contentDescription = tr(R.string.search_all_sources, "Search all sources") },
    ) {
        Icon(Icons.Default.Search, null, tint = TextPrimary)
    }
    if (open) {
        var text by remember(title) { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(title, androidx.compose.ui.text.TextRange(title.length))) }
        var touched by remember(title) { mutableStateOf(false) }
        val openedAt = remember(title) { android.os.SystemClock.uptimeMillis() }
        val go = {
            val q = searchAllQuery(text.text)
            if (q != null) { open = false; OnlineSearchPending.query = q; onOpenSearch() }
        }
        // The app's own dialog (R31 sheet rule), like every other popup.
        dev.asfakul.yumeiro.ui.components.TsukiDialog(
            onDismissRequest = { open = false },
            title = { Text(tr(R.string.search_all_sources, "Search all sources")) },
            text = {
                Column {
                    Text(tr(R.string.search_all_sources_hint, "Every installed source is searched. Change the text if a source names the title differently"),
                        color = TextSecondary, fontSize = 13.sp)
                    Spacer(Modifier.height(10.dp))
                    androidx.compose.material3.OutlinedTextField(
                        value = text, singleLine = true,
                        onValueChange = { v ->
                            if (keepSeedOnWipe(title, text.text, v.text, touched, android.os.SystemClock.uptimeMillis() - openedAt)) {
                                android.util.Log.i("YuSearchAll", "the keyboard emptied the box as it opened; the title is kept")
                            } else {
                                if (v.text != text.text) touched = true
                                text = v
                            }
                        },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { go() }),
                        modifier = Modifier.fillMaxWidth().testTag("online_detail_search_all_field"),
                    )
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { go() }, enabled = text.text.isNotBlank(), modifier = Modifier.testTag("online_detail_search_all_go")) {
                    Text(tr(R.string.search, "Search"))
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { open = false }) { Text(tr(R.string.cancel, "Cancel")) }
            },
        )
    }
}

internal fun extensionDiagnostic(error: Throwable): String =
    generateSequence(error) { it.cause }.take(4).joinToString("\n") { cause ->
        val kind = when (cause) {
            is java.net.UnknownHostException -> "DNS"
            is javax.net.ssl.SSLException -> "TLS"
            is java.net.SocketTimeoutException, is kotlinx.coroutines.TimeoutCancellationException -> "Tiempo de espera agotado"
            else -> cause.javaClass.simpleName
        }
        val message = cause.message.orEmpty().take(512).lineSequence().firstOrNull().orEmpty()
            .replace(Regex("""(?i)https?://\S+"""), "[URL]")
            .replace(Regex("""(?i)(authorization|cookie|password|token|api[_-]?key|bearer)\b.*"""), "[privado]")
            .take(180)
        if (message.isBlank()) kind else "$kind · $message"
    }
