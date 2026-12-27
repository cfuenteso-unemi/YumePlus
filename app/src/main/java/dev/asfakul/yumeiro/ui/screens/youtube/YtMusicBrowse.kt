/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.youtube

import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.ui.components.a11yLabel
import dev.asfakul.yumeiro.ui.feed.feedCard
import androidx.compose.ui.zIndex
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Shuffle
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.ui.components.SkeletonBlock
import dev.asfakul.yumeiro.ui.screens.online.PosterImage
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.Manrope
import dev.asfakul.yumeiro.ui.theme.OnAccent
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.rememberSignatureBrush
import dev.asfakul.yumeiro.youtube.YouTube
import dev.asfakul.yumeiro.youtube.YtHistory
import dev.asfakul.yumeiro.youtube.YtItem
import dev.asfakul.yumeiro.youtube.formatYtDuration
import dev.asfakul.yumeiro.youtube.music.YmBrowse
import dev.asfakul.yumeiro.youtube.music.YmChip
import dev.asfakul.yumeiro.youtube.music.YmItem
import dev.asfakul.yumeiro.youtube.music.YmPage
import dev.asfakul.yumeiro.youtube.music.YmShelf
import dev.asfakul.yumeiro.youtube.music.YtMusicApi
import dev.asfakul.yumeiro.youtube.music.toYt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import dev.asfakul.yumeiro.ui.theme.yuRound

/** One loaded YouTube Music page with the shelves/rows appended by "load more". */
internal data class YmState(val page: YmPage? = null, val loading: Boolean = true, val error: String? = null, val more: Boolean = false, val fails: Int = 0) {
    val canLoadMore get() = page?.continuation != null && !more && !loading && fails < MAX_MORE_FAILS
}

internal const val MAX_MORE_FAILS = 3

/**
 * G6-PG1: an album / playlist / artist page after a failed "load more". Same rule as Home and search
 * (R15): the continuation stays and the next scroll retries; after [MAX_MORE_FAILS] it stops asking.
 * It used to clear the continuation, so one network blip ended a long playlist for good.
 */
internal fun YmState.afterDetailMoreFailed(): YmState = copy(more = false, fails = fails + 1)

/**
 * R15 Phase 3 (ADR-008, see ui/feed/LiveFeed.kt): YouTube Music's home, search results and open
 * pages live for the process. They were `remember {}` state: leaving the Music tab reloaded the
 * home (spinner, then the cached copy at the old scroll spot), a late "load more" for an old chip
 * overwrote the new chip's page, and one failed "load more" cleared the continuation so the feed
 * stopped for good.
 */
private object YmStore {
    val home = mutableStateOf(YmState())
    /** Which chip [home] belongs to. */
    var homeFor: String? = null
    /** G13 M2-1: the YouTube account state [home] was loaded under (see [ymAccountKey]). */
    var homeAccount: String? = null
    var homeGen = 0
    val chips = mutableStateOf<List<YmChip>>(emptyList())
    val results = mutableStateOf(YmState(loading = false))
    var resultsGen = 0
    val stack = mutableStateListOf<YmBrowse>()
    val endlessUsed = mutableStateOf(emptySet<String>())
    val endlessMisses = mutableStateOf(0)
}

/** G13 M2-1: which account a Home page belongs to: signed in or not, and the account mode. */
internal fun ymAccountKey(s: dev.asfakul.yumeiro.youtube.YtAccount.State): String = "${s.signedIn}:${s.mode.name}"

/** G13 M2-1: a Home loaded under another account state must be reloaded, never shown again. */
/** r37 item 18: a saved song as a YouTube Music item (plays its saved copy through the music player). */
internal fun ymSavedSong(i: dev.asfakul.yumeiro.online.download.OnlineDownloads.Item): YtItem = YtItem(
    id = i.ytId.orEmpty(), url = "https://music.youtube.com/watch?v=${i.ytId}", title = i.title,
    channel = i.episodeLabel.orEmpty(), thumbnail = i.posterUrl, music = true,
)

/** r48 item 15: cached songs (newest played first) that are not downloads; history gives their names and covers. Pure. */
internal fun ymCachedSongs(history: List<YtItem>, cached: Set<String>, downloaded: Set<String>, max: Int = 200): List<YtItem> =
    history.asSequence().filter { it.music && it.id in cached && it.id !in downloaded }.distinctBy { it.id }.take(max).toList()

internal fun ymHomeStale(loadedUnder: String?, now: String): Boolean = loadedUnder != null && loadedUnder != now

private const val CHIP_HOME = "home"
private const val CHIP_EXPLORE = "explore"
/** r54 item 19: the signed-in account's liked songs and playlists. */
private const val CHIP_LIBRARY = "library"

/**
 * Music → YouTube Music, the way music.youtube.com looks: mood chips across the top, Quick picks
 * in swipeable columns, endless shelves of albums, mixes and videos, Explore (new releases,
 * charts, moods and genres), full album, playlist and artist pages, and search by type.
 *
 * Signed-out it is YouTube Music's public home; signed-in (Settings → YouTube account, "Always")
 * it is the account's own. Pages open inside this tab with a back arrow, never in a new screen.
 * If YouTube Music can't be reached the tab offers the simpler discovery feeds instead.
 */
@Composable
internal fun YtMusicBrowse(onPlay: (YtItem, List<YtItem>) -> Unit, onBasic: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val app = context.applicationContext
    val io = dev.asfakul.yumeiro.ui.feed.FeedScope.main
    val focus = LocalFocusManager.current
    val stack = YmStore.stack
    var chip by rememberSaveable { mutableStateOf(CHIP_HOME) }
    var chips by YmStore.chips
    var home by YmStore.home

    var query by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf<String?>(null) }
    var filter by rememberSaveable { mutableStateOf(YtMusicApi.Filter.ALL) }
    var results by YmStore.results
    var suggestions by remember { mutableStateOf<List<dev.asfakul.yumeiro.ui.components.Suggestion>>(emptyList()) }

    LaunchedEffect(Unit) { YtHistory.load(context) }
    val history by YtHistory.items.collectAsState()
    val listened = remember(history) { history.filter { it.music }.take(20) }
    // r37 item 18: saved songs (YouTube Music offline), newest first.
    val dlAll by dev.asfakul.yumeiro.online.download.OnlineDownloads.items.collectAsState()
    LaunchedEffect(Unit) { dev.asfakul.yumeiro.online.download.OnlineDownloads.ensureLoaded(context) }
    val savedSongs = remember(dlAll) { dev.asfakul.yumeiro.online.download.OnlineDownloads.savedSongs(dlAll).take(40).map { ymSavedSong(it) } }
    val netOnline by dev.asfakul.yumeiro.network.Connectivity.online.collectAsState()
    // r44 music (offline): which songs have a saved copy, so they play with no connection.
    val dlPlaylistList by dev.asfakul.yumeiro.youtube.music.DownloadedPlaylists.all.collectAsState()
    androidx.compose.runtime.LaunchedEffect(Unit) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { dev.asfakul.yumeiro.youtube.music.DownloadedPlaylists.load(context) } }
    // r48 item 25: downloaded playlists with at least one song on the device, in the playlist's order.
    val dlPlaylists = remember(dlAll, dlPlaylistList) {
        val byId = dev.asfakul.yumeiro.online.download.OnlineDownloads.savedSongs(dlAll).mapNotNull { d -> d.ytId?.let { it to ymSavedSong(d) } }.toMap()
        dlPlaylistList.map { e -> e to dev.asfakul.yumeiro.youtube.music.DownloadedPlaylists.onDevice(e, byId) }.filter { it.second.isNotEmpty() }
    }
    val downloadedIds = remember(dlAll) { dev.asfakul.yumeiro.online.download.OnlineDownloads.savedSongs(dlAll).mapNotNull { it.ytId }.toSet() }
    // r48 item 15: songs streamed once and cached in full also play offline, and show under "Cached".
    val cacheTick by dev.asfakul.yumeiro.youtube.music.SongCache.changed.collectAsState()
    val cachedIds by androidx.compose.runtime.produceState(emptySet<String>(), cacheTick) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { if (dev.asfakul.yumeiro.youtube.music.SongCache.isEnabled(app)) dev.asfakul.yumeiro.youtube.music.SongCache.cachedIds(app) else emptySet() }.getOrDefault(emptySet()) }
    }
    val savedIds = remember(downloadedIds, cachedIds) { downloadedIds + cachedIds }
    val cachedSongs = remember(history, cachedIds, downloadedIds) { ymCachedSongs(history, cachedIds, downloadedIds) }
    LaunchedEffect(Unit) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { dev.asfakul.yumeiro.youtube.music.SpeedDial.load(app) } }
    val pins by dev.asfakul.yumeiro.youtube.music.SpeedDial.pinned.collectAsState()

    /**
     * r44 music (offline): with no connection only saved songs can play. Tapping another one says so at once
     * (it used to try, wait and fail), and the queue keeps only the saved songs so the next song plays too.
     */
    fun playSafe(first: YtItem, list: List<YtItem>) {
        if (netOnline) { onPlay(first, list); return }
        if (first.id !in savedIds) {
            dev.asfakul.yumeiro.ui.components.AppMessages.info(context, tr(R.string.ym_offline_song, "You're offline. Only downloaded songs play now"))
            return
        }
        onPlay(first, list.filter { it.id in savedIds }.ifEmpty { listOf(first) })
    }

    fun play(song: YmItem.Song, all: List<YmItem>, art: String? = null) {
        val list = all.filterIsInstance<YmItem.Song>().map { (if (it.thumbnail == null && art != null) it.copy(thumbnail = art) else it).toYt() }
        val first = (if (song.thumbnail == null && art != null) song.copy(thumbnail = art) else song).toYt()
        playSafe(first, list.ifEmpty { listOf(first) })
    }

    /** r44 music: long-press on a song opens the shared song menu (queue, pin, download, edit, ringtone). */
    fun menu(item: YtItem) = dev.asfakul.yumeiro.music.MusicActions.open(dev.asfakul.yumeiro.youtube.YouTubePlayback.toTrack(item.copy(music = true)))

    var endlessUsed by YmStore.endlessUsed
    var endlessMisses by YmStore.endlessMisses
    // r37 item 28: pull down on Home or a chip page loads it fresh (there was no way to refresh).
    var pulling by remember { mutableStateOf(false) }
    fun loadHome(force: Boolean = false, onDone: () -> Unit = {}) {
        val g = ++YmStore.homeGen
        val forChip = chip
        YmStore.homeFor = forChip
        YmStore.homeAccount = ymAccountKey(dev.asfakul.yumeiro.youtube.YtAccount.state.value)
        endlessUsed = emptySet(); endlessMisses = 0
        // Stale-while-revalidate on a forced refresh: the page on screen stays until the new one is in.
        home = if (force && home.page != null) home.copy(more = false, error = null) else YmState(loading = true)
        io.launch {
            val target = when (forChip) {
                CHIP_HOME -> YmBrowse(YtMusicApi.HOME)
                CHIP_EXPLORE -> YmBrowse(YtMusicApi.EXPLORE)
                CHIP_LIBRARY -> YmBrowse(YtMusicApi.LIBRARY)
                else -> chips.firstOrNull { it.browse.params == forChip }?.browse ?: YmBrowse(YtMusicApi.HOME)
            }
            // FE-7b: the page saved on the phone shows at once (no skeleton) while the live one loads.
            if (!force && home.page == null) YtMusicApi.savedBrowse(target)?.let { saved ->
                if (g == YmStore.homeGen && home.page == null) {
                    if (target.browseId == YtMusicApi.HOME && saved.chips.isNotEmpty() && forChip == CHIP_HOME) chips = saved.chips
                    home = YmState(saved, loading = false)
                }
            }
            val r = runCatching { YtMusicApi.browse(app, target, force) }
            if (g != YmStore.homeGen) { onDone(); return@launch }
            if (force && r.isFailure && home.page != null) dev.asfakul.yumeiro.ui.components.AppMessages.error(context, tr(R.string.yt_refresh_failed, "Couldn't refresh. Check your connection"))
            onDone()
            home = r.fold(
                { p ->
                    if (target.browseId == YtMusicApi.HOME && p.chips.isNotEmpty() && forChip == CHIP_HOME) chips = p.chips
                    YmState(p, loading = false)
                },
                { e -> if (home.page != null) home.copy(loading = false) else YmState(loading = false, error = friendly(e)) },
            )
        }
    }
    // Round 13: endless Home (ArchiveTune style). When YouTube Music's own pages run out (or keep
    // failing), keep adding "Similar to …" shelves from the listening history and the songs shown.
    val endlessOpen = chip == CHIP_HOME && home.page != null && (home.page?.continuation == null || home.fails >= MAX_MORE_FAILS) &&
        !home.more && !home.loading && endlessMisses < 6 &&
        dev.asfakul.yumeiro.youtube.music.YmEndless.seedsUsed(endlessUsed) < dev.asfakul.yumeiro.youtube.music.YmEndless.MAX_SHELVES
    fun moreEndless() {
        val cur = home
        val page = cur.page ?: return
        val seed = dev.asfakul.yumeiro.youtube.music.YmEndless.nextSeed(listened, page.shelves, endlessUsed) ?: run { endlessMisses = 99; return }
        val usedBefore = endlessUsed
        endlessUsed = dev.asfakul.yumeiro.youtube.music.YmEndless.use(endlessUsed, seed)
        val usedAfter = endlessUsed
        val g = YmStore.homeGen
        home = cur.copy(more = true)
        io.launch {
            val related = runCatching { dev.asfakul.yumeiro.youtube.YouTube.related(app, seed.id, music = true) }.getOrDefault(emptyList())
            val shelf = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                dev.asfakul.yumeiro.youtube.music.YmEndless.shelfFor(seed, related, dev.asfakul.yumeiro.youtube.music.YmEndless.shownIds(page.shelves))
            }
            if (g != YmStore.homeGen) return@launch
            // G6-PG2: nothing back while offline gives the seed back and is not a miss.
            val offline = shelf == null && !dev.asfakul.yumeiro.network.Connectivity.online.value
            val (used, misses) = dev.asfakul.yumeiro.youtube.music.YmEndless.afterCall(usedBefore, usedAfter, endlessMisses, shelf, offline)
            if (endlessUsed == usedAfter) endlessUsed = used
            endlessMisses = misses
            // Offline calls fail at once: wait before the next try so a scroll at the end can't loop.
            if (offline) { kotlinx.coroutines.delay(3_000); if (g != YmStore.homeGen) return@launch }
            // R15: applied to the page as it is *now* (append only), never to the copy from before the call.
            val now = home
            val p = now.page ?: return@launch
            home = now.copy(page = if (shelf == null) p else p.copy(shelves = p.shelves + shelf), more = false)
        }
    }
    fun moreHome() {
        val cur = home
        if (endlessOpen) { moreEndless(); return }
        val token = cur.page?.continuation ?: return
        if (!cur.canLoadMore) return
        val g = YmStore.homeGen
        home = cur.copy(more = true)
        io.launch {
            val r = runCatching { YtMusicApi.more(app, "browse", token) }
            if (g != YmStore.homeGen) return@launch
            r.onSuccess { p ->
                val now = home
                val pg = now.page ?: return@launch
                home = now.copy(page = pg.copy(shelves = pg.shelves + p.shelves, continuation = p.continuation), more = false, fails = 0)
            }.onFailure {
                // R15: a failed page keeps the continuation and is retried with backoff (it used to end the feed).
                val fails = home.fails + 1
                kotlinx.coroutines.delay((1_500L shl (fails - 1).coerceIn(0, 3)).coerceAtMost(12_000L))
                if (g == YmStore.homeGen) home = home.copy(more = false, fails = fails)
            }
        }
    }
    // Back on the tab: the same page, no reload. A new chip loads its own page.
    LaunchedEffect(chip) { if (YmStore.homeFor != chip || (home.page == null && !home.loading)) loadHome() }
    LaunchedEffect(netOnline) { if (netOnline && home.error != null) loadHome() }
    // G13 M2-1: signing in or out (or changing the account mode) never leaves the old account's Home on screen.
    val account by dev.asfakul.yumeiro.youtube.YtAccount.state.collectAsState()
    val accountKey = ymAccountKey(account)
    LaunchedEffect(accountKey) { if (ymHomeStale(YmStore.homeAccount, accountKey)) { stack.clear(); loadHome() } }

    fun search(q: String, f: YtMusicApi.Filter = filter) {
        val text = q.trim().takeIf { it.isNotEmpty() } ?: return
        query = text; submitted = text; filter = f; suggestions = emptyList(); focus.clearFocus()
        dev.asfakul.yumeiro.ui.components.RecentSearches.add(context, "ytmusic", text)
        val g = ++YmStore.resultsGen
        results = YmState(loading = true)
        io.launch {
            val r = runCatching { YtMusicApi.search(app, text, f) }
            if (g != YmStore.resultsGen) return@launch
            results = r.fold({ YmState(it, loading = false) }, { YmState(loading = false, error = friendly(it)) })
        }
    }
    fun moreResults() {
        val cur = results
        val token = cur.page?.continuation ?: return
        if (!cur.canLoadMore) return
        val g = YmStore.resultsGen
        results = cur.copy(more = true)
        io.launch {
            val r = runCatching { YtMusicApi.more(app, "search", token) }
            if (g != YmStore.resultsGen) return@launch
            r.onSuccess { p ->
                val now = results
                val pg = now.page ?: return@launch
                results = now.copy(page = pg.copy(shelves = mergeRows(pg.shelves, p.shelves), continuation = p.continuation), more = false, fails = 0)
            }.onFailure {
                val fails = results.fails + 1
                kotlinx.coroutines.delay((1_500L shl (fails - 1).coerceIn(0, 3)).coerceAtMost(12_000L))
                if (g == YmStore.resultsGen) results = results.copy(more = false, fails = fails)
            }
        }
    }
    LaunchedEffect(query) {
        if (query.isBlank() || query == submitted) { suggestions = emptyList(); return@LaunchedEffect }
        // FE-S2: folding (regex) and the saved recent searches stay off the main thread.
        val local = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            dev.asfakul.yumeiro.ui.components.SearchSuggest.rank(
            query, dev.asfakul.yumeiro.ui.components.RecentSearches.asSuggestions(context, "ytmusic"), limit = 3,
        ) }
        suggestions = local
        delay(200)
        val remote = runCatching { YouTube.suggestions(context, query) }.getOrDefault(emptyList())
            .map { dev.asfakul.yumeiro.ui.components.Suggestion(it, dev.asfakul.yumeiro.ui.components.Suggestion.Kind.QUERY) }
        suggestions = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { (local + remote).distinctBy { dev.asfakul.yumeiro.ui.components.SearchSuggest.fold(it.text) }.take(8) }
    }

    val open: (YmBrowse) -> Unit = { stack.add(it) }
    BackHandler(enabled = stack.isNotEmpty()) { stack.removeAt(stack.lastIndex) }
    BackHandler(enabled = stack.isEmpty() && submitted != null) { submitted = null; query = ""; YmStore.resultsGen++; results = YmState(loading = false) }

    AnimatedContent(
        targetState = stack.lastOrNull(),
        transitionSpec = { fadeIn(dev.asfakul.yumeiro.ui.components.YuMotion.enter(false, 220)) togetherWith fadeOut(dev.asfakul.yumeiro.ui.components.YuMotion.exit(false, 160)) },
        label = "ym_page",
        modifier = modifier.fillMaxSize(),
    ) { top ->
        if (top != null) {
            YmDetail(top, onBack = { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }, onOpen = open, onPlay = ::play)
            return@AnimatedContent
        }
        Box(Modifier.fillMaxSize()) {

            val asked by dev.asfakul.yumeiro.ui.components.TabSearch.open.collectAsState()
            val key = dev.asfakul.yumeiro.ui.components.TabSearch.YT_MUSIC
            val barOpen = asked == key || query.isNotEmpty() || submitted != null
            Column(Modifier.fillMaxSize().padding(top = if (submitted != null) YT_SEARCH_BAR_H else 0.dp)) {
            val sub = submitted
            // B2: the filter / category chips slide away on scroll down and come back on scroll up.
            if (sub != null) dev.asfakul.yumeiro.ui.components.HideOnScrollColumn(showKey = sub to filter, header = {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("ytmusic_search_filters")) {
                    itemsIndexed(YtMusicApi.Filter.entries, key = { _, f -> f.name }) { _, f -> YtChip(f.label, f == filter) { if (f != filter) search(sub, f) } }
                }
            }) {
                val state = dev.asfakul.yumeiro.ui.components.ScrollMemory.list("ytm_results:" + sub + ":" + filter.name)
                YtEndlessTrigger(state, results.canLoadMore) { moreResults() }
                LazyColumn(Modifier.fillMaxSize().testTag("ytmusic_results"), state = state, contentPadding = dev.asfakul.yumeiro.ui.components.dockPadding(PaddingValues(bottom = 160.dp))) {
                    pageBody(results, home = false, onOpen = open, onPlay = ::play, onRetry = { search(sub) })
                    val p = results.page
                    if (p != null && p.shelves.isEmpty() && !results.loading) item("none") { YtProblem(tr(R.string.no_results_for_2, "No results for “%1\$s”.", sub), null) }
                }
            } else dev.asfakul.yumeiro.ui.components.HideOnScrollColumn(showKey = chip, header = {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("ytmusic_chips")) {
                item("c_home") { YtChip("Home", chip == CHIP_HOME, modifier = Modifier.testTag("ytmusic_chip_home")) { chip = CHIP_HOME } }
                item("c_explore") { YtChip("Explore", chip == CHIP_EXPLORE, modifier = Modifier.testTag("ytmusic_chip_explore")) { chip = CHIP_EXPLORE } }
                if (account.signedIn || chip == CHIP_LIBRARY) item("c_library") {
                    YtChip(stringResource(R.string.library), chip == CHIP_LIBRARY, modifier = Modifier.testTag("ytmusic_chip_library")) { chip = CHIP_LIBRARY }
                }
                itemsIndexed(chips, key = { i, c -> "c$i${c.title}" }) { _, c ->
                    YtChip(c.title, chip == c.browse.params) { chip = c.browse.params ?: CHIP_HOME }
                }
            }
            }) {
            val state = dev.asfakul.yumeiro.ui.components.ScrollMemory.list("ytm_home:" + chip)
            YtEndlessTrigger(state, home.canLoadMore || endlessOpen) { moreHome() }
            YtPullRefresh(pulling, { pulling = true; loadHome(true) { pulling = false } }, "ytmusic_refresh") {
            LazyColumn(Modifier.fillMaxSize().testTag("youtube_music_list"), state = state, contentPadding = dev.asfakul.yumeiro.ui.components.dockPadding(PaddingValues(bottom = 160.dp))) {
                if (chip == CHIP_EXPLORE) item("explore_tiles") { ExploreTiles(open) }
                // r44 music (Echo-style Home): the speed dial, then the hero carousel, then the shelves.
                if (chip == CHIP_HOME) item("ym_speed_dial") {
                    // FEEDPOS-MUSIC-1 (weekly 49089869690, api33-lowram): keyed on the page's first shelf, not the page.
                    // Endless loading appends shelves to the same page; when the first song list arrived in a later
                    // page, the dial above grew from 5 to 9 tiles and pushed the hero 338 px down under the reader.
                    // A refresh builds new shelves, so the dial still follows a new Home.
                    val picks = remember(home.page?.shelves?.firstOrNull()) {
                        home.page?.shelves?.firstOrNull { it.style == YmShelf.Style.LIST }?.items?.filterIsInstance<YmItem.Song>()?.map { it.toYt() }.orEmpty()
                    }
                    val tiles = remember(pins, listened, picks) { dev.asfakul.yumeiro.youtube.music.SpeedDial.tiles(pins, listened, picks) }
                    val pinIds = remember(pins) { pins.map { it.id }.toSet() }
                    YmSpeedDial(
                        tiles, pinIds, playable = { netOnline || it in savedIds },
                        onPlay = { playSafe(it, tiles) }, onMenu = ::menu,
                    )
                }
                val heroAt = if (chip == CHIP_HOME) home.page?.shelves?.let { ymHeroShelf(it) } ?: -1 else -1
                if (heroAt >= 0) item("ym_hero") {
                    val shelf = home.page?.shelves?.getOrNull(heroAt)
                    if (shelf != null) YmHero(shelf, open, onSong = { s -> play(s, shelf.items) }, onMenu = { s -> menu(s.toYt()) })
                }
                // r37 item 18: downloaded songs (playlist downloads too) are YouTube Music's offline shelf.
                if (chip == CHIP_HOME && savedSongs.isNotEmpty()) item("ym_downloaded") {
                    Column(Modifier.testTag("ytmusic_downloaded")) {
                        YmShelfHeader(tr(R.string.ym_downloaded, "Downloaded"), tr(R.string.ym_plays_offline, "Plays offline"), Icons.Default.DownloadDone, null)
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            itemsIndexed(savedSongs, key = { _, it -> "dl${it.id}" }) { _, it ->
                                YmCover(it.title, it.channel.removeSuffix(" - Topic"), it.thumbnail, 132.dp, round = false, onLong = { menu(it) }) { onPlay(it, savedSongs) }
                            }
                        }
                    }
                }
                if (chip == CHIP_HOME && dlPlaylists.isNotEmpty()) item("ym_downloaded_playlists") {
                    Column(Modifier.testTag("ytmusic_downloaded_playlists")) {
                        YmShelfHeader(tr(R.string.ym_downloaded_playlists, "Downloaded playlists"), tr(R.string.ym_plays_offline, "Plays offline"), Icons.Default.DownloadDone, null)
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            itemsIndexed(dlPlaylists, key = { _, it -> "dp" + it.first.browseId }) { _, (e, songs) ->
                                Box(Modifier.testTag("ytmusic_dl_playlist_" + e.browseId)) {
                                    YmCover(e.title, tr(R.string.ym_saved_of, "%1\$d of %2\$d saved", songs.size, e.ids.size), e.thumbnail, 132.dp, round = false,
                                        onLong = { open(YmBrowse(e.browseId)) }) { songs.firstOrNull()?.let { onPlay(it, songs) } }
                                }
                            }
                        }
                    }
                }
                if (chip == CHIP_HOME && cachedSongs.isNotEmpty()) item("ym_cached") {
                    Column(Modifier.testTag("ytmusic_cached")) {
                        YmShelfHeader(tr(R.string.ym_cached, "Cached"), tr(R.string.ym_cached_hint, "Played before, plays with no connection"), Icons.Default.OfflinePin, null)
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            itemsIndexed(cachedSongs, key = { _, it -> "c${it.id}" }) { _, it ->
                                YmCover(it.title, it.channel.removeSuffix(" - Topic"), it.thumbnail, 132.dp, round = false, onLong = { menu(it) }) { onPlay(it, cachedSongs) }
                            }
                        }
                    }
                }
                if (chip == CHIP_HOME && listened.isNotEmpty()) item("listen_again") {
                    YmShelfHeader(tr(R.string.listen_again, "Listen again"), tr(R.string.from_your_history, "From your history"), Icons.Default.History, null)
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        itemsIndexed(listened, key = { i, it -> "la$i${it.id}" }) { _, it ->
                            YmCover(it.title, it.channel.removeSuffix(" - Topic"), it.thumbnail, 132.dp, round = false, warmId = it.id, onLong = { menu(it) }) { playSafe(it, listened) }
                        }
                    }
                }
                pageBody(home, home = true, onOpen = open, onPlay = ::play, onRetry = { loadHome(true) }, skip = heroAt)
                val libPage = home.page?.takeIf { chip == CHIP_LIBRARY && it.shelves.isEmpty() }
                if (libPage != null && !home.loading) item("ym_library_none") {
                    Box(Modifier.testTag("ytmusic_library_empty")) {
                        YtProblem(
                            if (libPage.signInWall || !account.signedIn) tr(R.string.tt_sign_in_again, "%1\$s sign-in expired. Sign in again", "YouTube")
                            else tr(R.string.nothing_here_right_now, "Nothing here right now."),
                            null,
                        )
                    }
                }
                if (home.error != null) item("basic") {
                    TextButton(onClick = onBasic, modifier = Modifier.padding(horizontal = 12.dp).testTag("ytmusic_basic")) {
                        Text(stringResource(R.string.use_simple_discovery_instead), color = SpotifyGreen)
                    }
                }
            }
            }
            }
                    }
            Column(Modifier.align(Alignment.TopCenter).fillMaxWidth().zIndex(2f)) {
            androidx.compose.animation.AnimatedVisibility(
                barOpen,
                enter = androidx.compose.animation.slideInVertically(dev.asfakul.yumeiro.ui.components.YuMotion.enter(dev.asfakul.yumeiro.ui.components.reducedMotion(), 240)) { -it / 2 } + androidx.compose.animation.fadeIn(),
                exit = androidx.compose.animation.slideOutVertically(dev.asfakul.yumeiro.ui.components.YuMotion.exit(dev.asfakul.yumeiro.ui.components.reducedMotion(), 180)) { -it / 2 } + androidx.compose.animation.fadeOut(),
            ) {
                YtSearchBar(
                    query, tr(R.string.songs_albums_artists_podcasts, "Songs, albums, artists, podcasts"), music = true, autoFocus = asked == key, floating = true,
                    onChange = { query = it; if (it.isBlank()) { submitted = null; YmStore.resultsGen++; results = YmState(loading = false) } },
                    onSearch = { search(query) },
                    onClear = { query = ""; submitted = null; YmStore.resultsGen++; results = YmState(loading = false); dev.asfakul.yumeiro.ui.components.TabSearch.close(key) },
                )
            }
            dev.asfakul.yumeiro.ui.components.SuggestionList(
                query = query, suggestions = suggestions, onPick = { search(it.text) }, onFill = { query = it.text }, tag = "ytmusic_suggestions",
            )
            }
        }
    }
}

/** Continuation rows (search, playlists) arrive as an untitled list: add them to the last list. */
private fun mergeRows(old: List<YmShelf>, add: List<YmShelf>): List<YmShelf> {
    val last = old.lastOrNull()
    val first = add.firstOrNull()
    if (last != null && first != null && first.title.isEmpty() && last.style == YmShelf.Style.LIST) {
        return old.dropLast(1) + last.copy(items = (last.items + first.items).distinctBy { it.key }) + add.drop(1)
    }
    return old + add
}

private fun LazyListScope.pageBody(
    state: YmState, home: Boolean, onOpen: (YmBrowse) -> Unit, onPlay: (YmItem.Song, List<YmItem>, String?) -> Unit, onRetry: () -> Unit,
    art: String? = null,
    /** r44 music: the shelf already shown as the hero carousel (not listed twice). */
    skip: Int = -1,
) {
    val page = state.page
    if (page == null && state.loading) {
        item("sk_head") { SkeletonBlock(null, 22.dp, Modifier.padding(start = 18.dp, end = 120.dp, top = 18.dp, bottom = 10.dp)) }
        itemsIndexed(List(5) { it }, key = { i, _ -> "sk$i" }) { _, _ -> SongRowSkeleton() }
        item("sk_row") { Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) { repeat(3) { SkeletonBlock(140.dp, 140.dp, shape = yuRound(14)) } } }
        return
    }
    state.error?.let { msg -> item("err") { YtProblem(msg, onRetry) }; return }
    page ?: return
    page.shelves.forEachIndexed { i, shelf ->
        if (i == skip) return@forEachIndexed
        val all = shelf.items
        when {
            shelf.style == YmShelf.Style.GRID -> item("g$i") { MoodGrid(shelf, home, onOpen) }
            shelf.style == YmShelf.Style.LIST && home -> item("q$i") { QuickPicks(shelf, onOpen) { s -> onPlay(s, all, art) } }
            shelf.style == YmShelf.Style.LIST -> {
                if (shelf.title.isNotBlank()) item("h$i") { YmShelfHeader(shelf.title, shelf.strapline, null, shelf.more?.let { m -> { onOpen(m) } }) }
                itemsIndexed(all, key = { j, it -> "r$i-$j-${it.key}" }) { j, it ->
                    YmRow(it, index = if (art != null) j + 1 else null, art = art, onOpen = onOpen) { s -> onPlay(s, all, art) }
                }
            }
            else -> item("c$i") { Carousel(shelf, onOpen) { s -> onPlay(s, all, art) } }
        }
    }
    if (state.more) item("more") { YtLoadingMore() }
}

@Composable
private fun YmShelfHeader(title: String, strapline: String?, icon: androidx.compose.ui.graphics.vector.ImageVector?, onMore: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Icon(icon, null, tint = SpotifyGreen, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)) }
        Column(Modifier.weight(1f)) {
            if (!strapline.isNullOrBlank()) Text(strapline.uppercase(), color = TextTertiary, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(title, color = TextPrimary, fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (onMore != null) Row(
            Modifier.clip(CircleShape).background(GlassFill).clickable(onClick = onMore).padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) { Text(stringResource(R.string.more), color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
    }
}

/** Quick picks: columns of four song rows that snap one column at a time, like YouTube Music. */
@Composable
private fun QuickPicks(shelf: YmShelf, onOpen: (YmBrowse) -> Unit, onSong: (YmItem.Song) -> Unit) {
    Column(Modifier.testTag("ytmusic_quick_picks")) {
        YmShelfHeader(shelf.title.ifBlank { tr(R.string.quick_picks, "Quick picks") }, shelf.strapline, null, shelf.more?.let { m -> { onOpen(m) } })
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val colW = maxWidth * 0.86f
            val st = rememberLazyListState()
            LazyRow(state = st, flingBehavior = rememberSnapFlingBehavior(st), contentPadding = PaddingValues(end = 16.dp)) {
                itemsIndexed(shelf.items.chunked(4), key = { i, _ -> "qc$i" }) { _, col ->
                    Column(Modifier.width(colW)) { col.forEach { YmRow(it, compact = true, onOpen = onOpen, onSong = onSong) } }
                }
            }
        }
    }
}

@Composable
private fun Carousel(shelf: YmShelf, onOpen: (YmBrowse) -> Unit, onSong: (YmItem.Song) -> Unit) {
    Column {
        YmShelfHeader(shelf.title, shelf.strapline, null, shelf.more?.let { m -> { onOpen(m) } })
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(shelf.items, key = { i, it -> "$i${it.key}" }) { _, it ->
                when (it) {
                    is YmItem.Song -> if (it.video) YmVideoCover(it) { onSong(it) }
                    else YmCover(it.title, it.artistLine, it.thumbnail, 144.dp, round = false, warmId = it.videoId, onLong = { ymMenu(it) }) { onSong(it) }
                    is YmItem.Collection -> YmCover(
                        it.title, it.subtitle, it.thumbnail, if (it.kind == YmItem.Collection.Kind.ARTIST) 128.dp else 144.dp,
                        round = it.kind == YmItem.Collection.Kind.ARTIST,
                    ) { onOpen(it.browse) }
                    is YmItem.Mood -> MoodButton(it, Modifier.width(160.dp)) { onOpen(it.browse) }
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun YmCover(title: String, subtitle: String, art: String?, size: Dp, round: Boolean, warmId: String? = null, onLong: (() -> Unit)? = null, onClick: () -> Unit) {
    // G12 X8: the label sits on the clickable node, so TalkBack names a card even when its title
    // is scrolled off screen (the accessibility check found such cards unlabeled).
    Column(Modifier.width(size).clip(yuRound(12)).then(if (warmId != null) Modifier.ymWarm(warmId) else Modifier)
        .combinedClickable(onLongClick = onLong, onClick = onClick).a11yLabel(title, subtitle).testTag("ytmusic_cover").feedCard("ytmusic", art ?: title), horizontalAlignment = if (round) Alignment.CenterHorizontally else Alignment.Start) {
        Box(Modifier.size(size).clip(if (round) CircleShape else yuRound(12))) {
            PosterImage(art, emptyMap(), Modifier.fillMaxSize(), if (round) Icons.Default.Person else Icons.Default.Album)
        }
        Spacer(Modifier.height(8.dp))
        Text(title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (subtitle.isNotBlank()) Text(subtitle, color = TextTertiary, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun YmVideoCover(song: YmItem.Song, onClick: () -> Unit) {
    Column(Modifier.width(236.dp).clip(yuRound(12)).ymWarm(song.videoId).combinedClickable(onLongClick = { ymMenu(song) }, onClick = onClick).a11yLabel(song.title, song.artistLine).testTag("ytmusic_video").feedCard("ytmusic", song.videoId)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(yuRound(12))) {
            PosterImage(song.thumbnail, emptyMap(), Modifier.fillMaxSize(), Icons.Default.MusicNote)
        }
        Spacer(Modifier.height(8.dp))
        Text(song.title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(listOfNotNull(song.artistLine.takeIf { it.isNotBlank() }, song.note).joinToString(" · "), color = TextTertiary, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** One row: a song (tap plays) or a collection (tap opens). */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun YmRow(item: YmItem, compact: Boolean = false, index: Int? = null, art: String? = null, onOpen: (YmBrowse) -> Unit, onSong: (YmItem.Song) -> Unit) {
    val pad = if (compact) 5.dp else 7.dp
    when (item) {
        is YmItem.Song -> if (compact) QuickPickRow(item, art, pad, onSong) else Row(
            // No download icon on song rows (it cluttered search results): long-press downloads.
            Modifier.fillMaxWidth().ymWarm(item.videoId).combinedClickable(
                onClickLabel = tr(R.string.play, "Play"), onLongClickLabel = tr(R.string.sd_menu, "Song menu"),
                onLongClick = { ymMenu(if (item.thumbnail == null && art != null) item.copy(thumbnail = art) else item) },
                onClick = { onSong(item) },
            ).padding(horizontal = 16.dp, vertical = pad).testTag("youtube_song"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val thumb = item.thumbnail ?: art
            if (index != null && item.thumbnail == null) {
                Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { Text("$index", color = TextTertiary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
            } else Box(Modifier.size(if (compact) 50.dp else 52.dp).clip(yuRound(8))) {
                PosterImage(thumb, emptyMap(), Modifier.fillMaxSize(), Icons.Default.MusicNote)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(item.title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val line = listOfNotNull(
                    if (item.video) tr(R.string.video, "Video") else null,
                    item.artistLine.takeIf { it.isNotBlank() },
                    item.album?.name?.takeIf { !compact && it.isNotBlank() },
                    item.note?.takeIf { compact.not() && item.durationSec <= 0 },
                ).joinToString(" • ")
                if (line.isNotBlank()) Text(line, color = TextTertiary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (item.durationSec > 0 && !compact) Text(formatYtDuration(item.durationSec), color = TextTertiary, fontSize = 12.sp, modifier = Modifier.padding(start = 8.dp))
        }
        is YmItem.Collection -> Row(
            Modifier.fillMaxWidth().clickable { onOpen(item.browse) }.padding(horizontal = 16.dp, vertical = pad).testTag("ytmusic_collection_row"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val round = item.kind == YmItem.Collection.Kind.ARTIST
            Box(Modifier.size(52.dp).clip(if (round) CircleShape else yuRound(8))) {
                PosterImage(item.thumbnail, emptyMap(), Modifier.fillMaxSize(), if (round) Icons.Default.Person else Icons.Default.Album)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(item.title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (item.subtitle.isNotBlank()) Text(item.subtitle, color = TextTertiary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = TextTertiary)
        }
        is YmItem.Mood -> MoodButton(item, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) { onOpen(item.browse) }
    }
}

/**
 * Round 10: a Quick picks row has no trailing button any more (a column of download arrows read
 * as a download list, not "tap to play"). The whole row plays; the song that's on gets a lit
 * cover with moving bars and an accent title; long-press still offers Download. Duration (when
 * YouTube Music sends it) sits quietly on the right instead.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun QuickPickRow(item: YmItem.Song, art: String?, pad: Dp, onSong: (YmItem.Song) -> Unit) {
    val currentId = dev.asfakul.yumeiro.ui.components.LocalCurrentTrackId.current
    val playing = dev.asfakul.yumeiro.ui.components.LocalIsPlaying.current
    val isCurrent = currentId == "yt:${item.videoId}"
    val accent = dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current.accent
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val menu = { ymMenu(if (item.thumbnail == null && art != null) item.copy(thumbnail = art) else item) }
    Row(
        Modifier.fillMaxWidth().feedCard("ytmusic", item.videoId).clip(yuRound(12))
            .background(if (isCurrent) accent.copy(alpha = 0.10f) else Color.Transparent)
            .ymWarm(item.videoId)
            .combinedClickable(
                onClickLabel = tr(R.string.play, "Play"), onLongClickLabel = tr(R.string.sd_menu, "Song menu"),
                onLongClick = { haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); menu() },
                onClick = { onSong(item) },
            )
            .a11yLabel(item.title, item.artistLine)
            .padding(horizontal = 16.dp, vertical = pad).testTag("youtube_song"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(50.dp).clip(yuRound(10)), contentAlignment = Alignment.Center) {
            PosterImage(item.thumbnail ?: art, emptyMap(), Modifier.fillMaxSize(), Icons.Default.MusicNote)
            if (isCurrent) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)))
                dev.asfakul.yumeiro.ui.components.EqualizerBars(Color.White, Modifier.size(20.dp).testTag("quick_pick_now_playing"), playing = playing)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, color = if (isCurrent) accent else TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val line = listOfNotNull(if (item.video) tr(R.string.video, "Video") else null, item.artistLine.takeIf { it.isNotBlank() }).joinToString(" • ")
            if (line.isNotBlank()) Text(line, color = TextTertiary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (item.durationSec > 0) Text(formatYtDuration(item.durationSec), color = TextTertiary, fontSize = 11.5.sp, modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun MoodButton(mood: YmItem.Mood, modifier: Modifier, onClick: () -> Unit) {
    val stripe = mood.color?.let { Color(it.toInt()) } ?: SpotifyGreen
    Row(
        modifier.height(52.dp).clip(yuRound(10)).background(GlassFill).clickable(onClick = onClick).testTag("ytmusic_mood"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(6.dp).fillMaxSize().background(stripe))
        Text(mood.title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 12.dp))
    }
}

/** Moods & genres: two rows that scroll sideways on Home/Explore, a full grid on its own page. */
@Composable
private fun MoodGrid(shelf: YmShelf, sideways: Boolean, onOpen: (YmBrowse) -> Unit) {
    val moods = shelf.items.filterIsInstance<YmItem.Mood>()
    Column {
        if (shelf.title.isNotBlank()) YmShelfHeader(shelf.title, null, null, null)
        if (sideways) LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            itemsIndexed(moods.chunked(2), key = { i, _ -> "mc$i" }) { _, pair ->
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { pair.forEach { MoodButton(it, Modifier.width(168.dp)) { onOpen(it.browse) } } }
            }
        } else Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            moods.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { MoodButton(it, Modifier.weight(1f)) { onOpen(it.browse) } }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ExploreTiles(onOpen: (YmBrowse) -> Unit) {
    val tiles = listOf(
        Triple(tr(R.string.new_releases, "New releases"), Icons.Default.Album, YtMusicApi.NEW_RELEASES),
        Triple(tr(R.string.charts, "Charts"), Icons.AutoMirrored.Filled.QueueMusic, YtMusicApi.CHARTS),
        Triple(tr(R.string.moods_genres, "Moods & genres"), Icons.Default.MusicNote, YtMusicApi.MOODS),
    )
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.forEach { (label, icon, id) ->
            Row(
                Modifier.fillMaxWidth().height(52.dp).clip(yuRound(12)).background(GlassFill).clickable { onOpen(YmBrowse(id)) }
                    .padding(horizontal = 14.dp).testTag("ytmusic_explore_$id"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, null, tint = SpotifyGreen, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(12.dp))
                Text(label, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = TextTertiary)
            }
        }
    }
}

/** An album, playlist, artist, chart, mood or "More" page, inside the tab with a back arrow. */
@Composable
private fun YmDetail(target: YmBrowse, onBack: () -> Unit, onOpen: (YmBrowse) -> Unit, onPlay: (YmItem.Song, List<YmItem>, String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember(target) { mutableStateOf(YmState()) }
    fun load(force: Boolean = false) {
        state = YmState()
        scope.launch {
            state = runCatching { YtMusicApi.browse(context, target, force) }.fold({ YmState(it, loading = false) }, { YmState(loading = false, error = friendly(it)) })
        }
    }
    fun more() {
        val cur = state
        val token = cur.page?.continuation ?: return
        if (!cur.canLoadMore) return
        state = cur.copy(more = true)
        scope.launch {
            runCatching { YtMusicApi.more(context, "browse", token) }.onSuccess { p ->
                state = cur.copy(page = cur.page.copy(shelves = mergeRows(cur.page.shelves, p.shelves), continuation = p.continuation), more = false, fails = 0)
            }.onFailure {
                // Backoff as on Home (1.5, 3, 6 s), then the next scroll near the end retries.
                kotlinx.coroutines.delay((1_500L shl cur.fails.coerceIn(0, 3)).coerceAtMost(12_000L))
                state = cur.afterDetailMoreFailed()
            }
        }
    }
    LaunchedEffect(target) { load() }
    val header = state.page?.header
    val songs = state.page?.shelves?.flatMap { it.items }?.filterIsInstance<YmItem.Song>().orEmpty()
    val art = header?.thumbnail?.takeIf { header.artist.not() }
    val listState = dev.asfakul.yumeiro.ui.components.ScrollMemory.list("ytm_detail:" + target.browseId + ":" + target.params)
    YtEndlessTrigger(listState, state.canLoadMore) { more() }
    // OL-12: "Download playlist": every song (all pages, not just the loaded ones) as one batch.
    val dlOn = dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.PLAYLIST_DOWNLOAD)
    var fetching by remember(target) { mutableStateOf(false) }
    var batch by remember(target) { mutableStateOf<List<String>>(emptyList()) }
    val dlItems by dev.asfakul.yumeiro.online.download.OnlineDownloads.items.collectAsState()
    val progress = remember(batch, songs, dlItems) {
        dev.asfakul.yumeiro.online.download.PlaylistDownload.progress(batch.ifEmpty { songs.map { it.videoId } }, dlItems)
    }
    fun downloadAll() {
        if (fetching || songs.isEmpty()) return
        fetching = true
        val first = state.page
        scope.launch {
            val all = songs.toMutableList()
            var token = first?.continuation
            var pages = 0
            while (pages < 50) {
                val t = token ?: break
                val p = runCatching { YtMusicApi.more(context, "browse", t) }.getOrNull() ?: break
                all += p.shelves.flatMap { it.items }.filterIsInstance<YmItem.Song>()
                token = p.continuation; pages++
            }
            fetching = false
            val tracks = all.map { s -> dev.asfakul.yumeiro.online.download.PlaylistDownload.Track(s.videoId, s.title, s.artists.joinToString(", ") { it.name }.ifBlank { null }, s.thumbnail) }.distinctBy { it.id }
            batch = tracks.map { it.id }
            dev.asfakul.yumeiro.online.download.OnlineDownloads.ensureLoaded(context)
            val left = dev.asfakul.yumeiro.online.download.PlaylistDownload.toQueue(tracks, dev.asfakul.yumeiro.online.download.OnlineDownloads.items.value)
            if (left.isEmpty()) { dev.asfakul.yumeiro.ui.components.AppMessages.showQuiet(context, tr(R.string.all_songs_are_already_downloaded_or, "All %1\$s songs are already downloaded or downloading", tracks.size)); return@launch }
            dev.asfakul.yumeiro.ui.screens.downloads.DownloadPrompt.ask(context, dev.asfakul.yumeiro.ui.screens.downloads.DownloadPrompt.Request(
                type = dev.asfakul.yumeiro.ui.screens.downloads.DownloadPrompt.Type.YT_AUDIO,
                title = header?.title ?: tr(R.string.playlist, "Playlist"),
                what = if (left.size == 1) "1 song" else "${left.size} songs" + if (left.size < tracks.size) " (${tracks.size - left.size} already saved)" else "",
                count = left.size, folder = dev.asfakul.yumeiro.online.download.OnlineDownloads.youTubeFolder(true, true),
                quality = tr(R.string.best_audio_m4a_when_offered, "Best audio (M4A when offered)"), defaultKeep = true,
                // OWN-18: songs x their length at 128 kbps (YouTube Music's usual best audio).
                sizeFor = { _ -> dev.asfakul.yumeiro.online.download.DownloadSize.songsEstimate(all.filter { s -> left.any { it.id == s.videoId } }.map { it.durationSec }) },
                facts = listOf("YouTube Music", tr(R.string.audio_only, "Audio only")),
            ) { keep ->
                // r48 item 25: keep the playlist itself, so it can be found and played again as a playlist.
                dev.asfakul.yumeiro.youtube.music.DownloadedPlaylists.remember(context, target.browseId, header?.title ?: tr(R.string.playlist, "Playlist"), header?.thumbnail ?: tracks.firstOrNull()?.thumbnail, tracks.map { it.id })
                if (dev.asfakul.yumeiro.online.download.OnlineDownloads.enqueueYouTubeBatch(context, left, keep) == 0) tr(R.string.already_downloaded_or_queued, "Already downloaded or queued") else null })
        }
    }
    LazyColumn(Modifier.fillMaxSize().testTag("ytmusic_detail"), state = listState, contentPadding = dev.asfakul.yumeiro.ui.components.dockPadding(PaddingValues(bottom = 160.dp))) {
        item("bar") {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("ytmusic_back")) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), tint = TextPrimary) }
                if (header == null) Text(state.page?.shelves?.firstOrNull()?.title.orEmpty(), color = TextPrimary, fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (header != null) item("header") {
            DetailHeader(header, canPlay = songs.isNotEmpty(),
                onPlay = { songs.firstOrNull()?.let { onPlay(it, songs, art) } },
                onShuffle = { val s = songs.shuffled(); s.firstOrNull()?.let { onPlay(it, s, art) } },
                download = if (dlOn && !header.artist) ({ PlaylistDownloadButton(progress, fetching) { downloadAll() } }) else null,
                downloadStatus = if (dlOn && !header.artist) playlistDownloadStatus(progress, fetching) else "")
        }
        pageBody(state, home = false, onOpen = onOpen, onPlay = onPlay, onRetry = { load(true) }, art = art)
    }
}

/**
 * OL-12: round "Download playlist" button next to Play / Shuffle (like YouTube Music's arrow),
 * with a ring for the whole batch and a status line under the row ("Downloading · 3 of 20 done").
 */
@Composable
internal fun PlaylistDownloadButton(p: dev.asfakul.yumeiro.online.download.PlaylistDownload.Progress, fetching: Boolean, onClick: () -> Unit) {
    val status = playlistDownloadStatus(p, fetching)
    Box(
        // OL-12-TOUCH: 44 dp circle, 48 dp touch area (TouchTargetTest).
        Modifier.minimumInteractiveComponentSize().size(44.dp).clip(CircleShape).background(GlassFill)
            .clickable(enabled = !fetching && !p.allDone, onClickLabel = tr(R.string.download_playlist, "Download playlist"), onClick = onClick)
            .semantics { contentDescription = tr(R.string.download_playlist, "Download playlist") + if (status.isNotBlank()) ". $status" else "" }
            .testTag("ytmusic_download_all"),
        contentAlignment = Alignment.Center,
    ) {
        when {
            fetching -> dev.asfakul.yumeiro.ui.components.YuLoader(size = 36.dp)
            p.allDone -> Icon(Icons.Default.DownloadDone, null, tint = SpotifyGreen)
            p.active > 0 -> {
                androidx.compose.material3.CircularProgressIndicator(progress = { p.fraction }, modifier = Modifier.size(34.dp).testTag("ytmusic_download_progress"), strokeWidth = 3.dp, color = SpotifyGreen)
                Icon(Icons.Default.Download, null, tint = TextPrimary, modifier = Modifier.size(16.dp))
            }
            else -> Icon(Icons.Default.Download, null, tint = TextPrimary)
        }
    }
}

/** OL-12: the batch status line under Play / Shuffle / Download. */
internal fun playlistDownloadStatus(p: dev.asfakul.yumeiro.online.download.PlaylistDownload.Progress, fetching: Boolean): String =
    if (fetching) tr(R.string.getting_every_song, "Getting every song…") else dev.asfakul.yumeiro.online.download.PlaylistDownload.label(p)

@Composable
private fun DetailHeader(h: dev.asfakul.yumeiro.youtube.music.YmHeader, canPlay: Boolean, onPlay: () -> Unit, onShuffle: () -> Unit, download: (@Composable () -> Unit)? = null, downloadStatus: String = "") {
    val palette = LocalMtPalette.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (h.artist) {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 10f).clip(yuRound(20))) {
                PosterImage(h.thumbnail, emptyMap(), Modifier.fillMaxSize(), Icons.Default.Person)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f)))))
                Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                    Text(h.title, color = Color.White, fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, fontSize = 26.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    h.subscribers?.let { Text(it, color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp) }
                }
            }
        } else {
            Box(Modifier.size(208.dp).clip(yuRound(16))) { PosterImage(h.thumbnail, emptyMap(), Modifier.fillMaxSize(), Icons.Default.Album) }
            Spacer(Modifier.height(14.dp))
            Text(h.title, color = TextPrimary, fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            if (h.subtitle.isNotBlank()) Text(h.subtitle, color = TextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (h.secondSubtitle.isNotBlank()) Text(h.secondSubtitle, color = TextTertiary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (canPlay) {
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val brush = rememberSignatureBrush()
                Row(
                    Modifier.height(44.dp).clip(CircleShape).background(brush).clickable(onClick = onPlay).padding(horizontal = 22.dp).testTag("ytmusic_play_all"),
                    verticalAlignment = Alignment.CenterVertically,
                ) { Icon(Icons.Default.PlayArrow, null, tint = OnAccent); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.play), color = OnAccent, fontWeight = FontWeight.Bold) }
                Row(
                    Modifier.height(44.dp).clip(CircleShape).background(GlassFill).clickable(onClick = onShuffle).padding(horizontal = 20.dp).testTag("ytmusic_shuffle_all"),
                    verticalAlignment = Alignment.CenterVertically,
                ) { Icon(Icons.Default.Shuffle, null, tint = palette.textPrimary); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.shuffle), color = TextPrimary, fontWeight = FontWeight.SemiBold) }
                download?.invoke()
            }
            if (downloadStatus.isNotBlank()) Text(downloadStatus, color = TextTertiary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp).testTag("ytmusic_download_status"))
        }
        if (h.description.isNotBlank()) {
            var open by remember { mutableStateOf(false) }
            Text(
                h.description, color = TextSecondary, fontSize = 12.5.sp, maxLines = if (open) 40 else 3, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 14.dp).clickable { open = !open },
            )
        }
    }
}


/** r44 music: long-press on a YouTube Music song opens the shared song menu (it has Download too). */
internal fun ymMenu(song: YmItem.Song) =
    dev.asfakul.yumeiro.music.MusicActions.open(dev.asfakul.yumeiro.youtube.YouTubePlayback.toTrack(song.toYt()))
