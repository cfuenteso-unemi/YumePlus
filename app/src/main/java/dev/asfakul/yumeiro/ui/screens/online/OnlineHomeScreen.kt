/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.online

import dev.asfakul.yumeiro.l10n.trPlural
import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.VideoLibrary

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import dev.asfakul.yumeiro.ui.screens.extras.tourTarget
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.OnlineErrors
import dev.asfakul.yumeiro.online.OnlineHistory
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.OnlineRow
import dev.asfakul.yumeiro.ui.components.StateMessage
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.OnAccent
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import dev.asfakul.yumeiro.ui.theme.yuRound

private sealed interface ProviderHome {
    data object Loading : ProviderHome
    data class Ready(val rows: List<OnlineRow>) : ProviderHome
    /** [fix]: B-32 diagnosis of an empty home (browser check, moved site, out-of-date extension…). */
    data class Failed(val message: String, val fix: dev.asfakul.yumeiro.online.EmptyHome.Diagnosis? = null) : ProviderHome
    /** EXT-SETUP-1 (A3): it loaded, but shows nothing until it is set up in its own settings. */
    data object NeedsSetup : ProviderHome
}

/**
 * R15: the Yumix home lives as long as the app process, not as long as the pager page. The main
 * pager disposes pages it isn't showing (beyondViewportPageCount = 0), which threw away every
 * loaded home and every "More to explore" page: coming back reloaded the feed from the copy saved
 * on the phone (up to 6 h old) and the scroll ended where those saved pages ended. Fetches also
 * run here, so leaving the tab no longer cancels them half-way (rows stuck "loading").
 */
/** One line about every extension's section state, for logs and device tests. */
internal fun yumixDebugSummary(): String = YumixMemory.homes.entries.joinToString(", ") { (k, v) ->
    k + "=" + when (v) { is ProviderHome.Ready -> "Ready(${v.rows.size} rows, ${v.rows.sumOf { it.items.size }} items)"; is ProviderHome.Failed -> "Failed"; ProviderHome.Loading -> tr(R.string.loading, "Loading"); ProviderHome.NeedsSetup -> "NeedsSetup" }
}.ifEmpty { "(no sections)" } + " · explore ${YumixMemory.exploreShown.size}"

/** H-5: the extensions the mixed feed ("All") uses right now, for device tests. */
@Volatile internal var yumixMixNow: List<String> = emptyList()

/** Names of the extensions whose section has titles now, for device tests (pick one that really loaded). */
internal fun yumixReadyNames(): Set<String> = YumixMemory.homes.entries.filter { (_, v) -> v is ProviderHome.Ready && v.rows.any { it.items.isNotEmpty() } }.map { it.key }.toSet()

/** Keys of every title Yumix holds right now (sections and "More to explore"), for device tests. */
internal fun yumixItemKeys(): Set<String> = HashSet<String>().apply {
    YumixMemory.homes.values.forEach { h -> (h as? ProviderHome.Ready)?.rows?.forEach { r -> r.items.forEach { add(it.key) } } }
    YumixMemory.exploreShown.forEach { add(it.first.key) }
}

private object YumixMemory {
    val homes = androidx.compose.runtime.mutableStateMapOf<String, ProviderHome>()
    val inflight = HashMap<String, kotlinx.coroutines.Deferred<Boolean>>()
    val explore = androidx.compose.runtime.mutableStateListOf<HueRowFeed>()
    /** What "More to explore" shows; append-only (see YumixFeed.appendNew). */
    val exploreShown = androidx.compose.runtime.mutableStateListOf<Pair<OnlineItem, Boolean>>()
    val exploreSeen = HashSet<String>()
    val seed = System.nanoTime()
    /**
     * R16 G4: bumped when pull to refresh starts the feed over. A page that was in flight then
     * belongs to the old feed and is dropped instead of landing on a row of the new one (its page
     * number would be wrong, so a page would be skipped and the next one repeated).
     */
    @Volatile var generation = 0
    val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate)
    fun resetExplore() { generation++; explore.clear(); exploreShown.clear(); exploreSeen.clear() }

    /** Adds rows that aren't in the explore feed yet; drops rows of extensions that are gone. */
    fun syncExplore(ready: List<Pair<String, List<OnlineRow>>>) {
        val have = explore.mapTo(HashSet()) { it.row.api + "|" + it.row.title + "|" + it.row.pageData }
        ready.forEach { (_, rows) ->
            rows.filter { it.items.isNotEmpty() }.forEach { r ->
                if (have.add(r.api + "|" + r.title + "|" + r.pageData)) explore += HueRowFeed(r, r.items, 1, r.hasNext && r.pageData != null)
            }
        }
        explore.removeAll { f -> ready.none { it.first == f.row.api } }
        // R16 G4: titles already shown from an extension that is now off (or an 18+ one that is
        // now hidden) used to stay in "More to explore" until pull to refresh. The user turned it
        // off, so they go now; they may come back if it is turned on again.
        val gone = YumixFeed.goneFrom(exploreShown.map { it.first }, ready.mapTo(HashSet()) { it.first })
        if (gone.isNotEmpty()) { exploreShown.removeAll { it.first.key in gone }; exploreSeen.removeAll(gone) }
    }
}

/**
 * R15: merges a background refresh into rows already on screen: existing rows keep their order
 * and items (new titles are appended), new rows go at the end. Nothing the user is looking at
 * is replaced.
 */
internal fun mergeRows(old: List<OnlineRow>, fresh: List<OnlineRow>): List<OnlineRow> {
    val byKey = fresh.associateBy { it.title + "|" + it.pageData }
    val seenRows = HashSet<String>()
    val merged = old.map { o ->
        val k = o.title + "|" + o.pageData
        seenRows += k
        val n = byKey[k] ?: return@map o
        val keys = o.items.mapTo(HashSet()) { it.key }
        o.copy(items = o.items + n.items.filter { keys.add(it.key) }, hasNext = o.hasNext || n.hasNext)
    }
    return merged + fresh.filter { seenRows.add(it.title + "|" + it.pageData) }
}

/**
 * Videos → Online: popular / latest rows from every enabled extension, a global search entry and
 * access to the Extensions manager and market.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnlineHomeScreen(
    onOpenSearch: () -> Unit,
    onOpenTitle: (OnlineItem) -> Unit,
    onOpenExtensions: () -> Unit,
    onOpenMarket: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenRow: (OnlineRow) -> Unit = {},
    onOpenHistory: () -> Unit = {},
    onOpenInfo: (OnlineItem) -> Unit = onOpenTitle,
    onOpenLibrary: () -> Unit = onOpenHistory,
    onOpenUpcoming: (() -> Unit)? = null,
    /** B20: opens a For You pick; null = no For You shelves here. */
    onOpenRec: ((dev.asfakul.yumeiro.intel.Discovery.Rec) -> Unit)? = null,
    /** r31 §3: height of the floating Yumix header the page runs under (0 = the header sits above the page). */
    topInset: androidx.compose.ui.unit.Dp = 0.dp,
    /** r31c item 2: height of the glass dock the feed runs under (0 = the dock sits below the page). */
    bottomInset: androidx.compose.ui.unit.Dp = 0.dp,
    /** r31 §3: plays a YouTube video or song from the feed's YouTube sections; null = no YouTube sections. */
    onPlayYouTube: ((dev.asfakul.yumeiro.youtube.YtItem, List<dev.asfakul.yumeiro.youtube.YtItem>) -> Unit)? = null,
    onOpenYouTube: (() -> Unit)? = null,
    onOpenYtMusic: (() -> Unit)? = null,
    onReadShelf: (dev.asfakul.yumeiro.sources.manga.MangaLibrary.Entry) -> Unit = {},
) {
    androidx.compose.runtime.SideEffect { dev.asfakul.yumeiro.diagnostics.DrawCounter.hit("yumix") } // FREEZE-4
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val engine by ExtensionManager.state.collectAsState()
    LaunchedEffect(Unit) { ExtensionManager.start(context) }

    val adultOn by dev.asfakul.yumeiro.online.OnlineSettings.adult.collectAsState()
    val adultPrivate by dev.asfakul.yumeiro.online.OnlineSettings.adultPrivate.collectAsState()
    // 18+ Hues stay out of the feed when 18+ is off or kept private (they are still searchable).
    // 22-Dec item 38: in the person's own order (saved in "Show videos from" › Reorder); a new order re-sorts at once.
    remember { dev.asfakul.yumeiro.online.ExtensionOrder.init(context); true }
    val extOrder by dev.asfakul.yumeiro.online.ExtensionOrder.order.collectAsState()
    val providers = remember(engine.generation, engine.usable, adultOn, adultPrivate, extOrder) {
        ExtensionManager.feedProviders(adultOn, adultPrivate)
    }
    // H-5 (owner item 5): "All" mixes only the default extensions when some are set.
    remember { dev.asfakul.yumeiro.online.YumixDefaults.init(context); true }
    val defaultNames by dev.asfakul.yumeiro.online.YumixDefaults.names.collectAsState()
    val mixProviders = remember(providers, defaultNames) {
        val keep = dev.asfakul.yumeiro.online.YumixDefaults.inMix(providers.map { it.name }, defaultNames).toHashSet()
        providers.filter { it.name in keep }
    }
    androidx.compose.runtime.SideEffect { yumixMixNow = mixProviders.map { it.name } }
    // B18: Yumix opens on the extension picked last time (saved per profile), on its own page with its own title.
    var selected by rememberSaveable {
        // Q2 (r52): "Yumix opens on" decides whether the last pick is used (Last used) or not (All / Ask at start).
        mutableStateOf(dev.asfakul.yumeiro.online.YumixDefaults.openOn(
            dev.asfakul.yumeiro.online.YumixStart.startPick(dev.asfakul.yumeiro.online.YumixDefaults.picked.value), providers.map { it.name }, engine.ready, defaultNames))
    }
    // B18: set when the saved extension is gone (disabled or uninstalled); the page shows All but keeps the pick,
    // and goes back to it if the extension returns (Zangetsu-style "re-apply when valid again").
    val openedOn = rememberSaveable { mutableStateOf(selected) }.value
    // r34 (device run 47414643594): opening while the saved extension is missing showed All *and* saved All, so the
    // pick was lost for good. It is now kept aside from the start and comes back when the extension does.
    var autoCleared by remember { mutableStateOf(dev.asfakul.yumeiro.online.YumixDefaults.keptAside(dev.asfakul.yumeiro.online.YumixStart.startPick(dev.asfakul.yumeiro.online.YumixDefaults.picked.value), selected)) }
    // GROUP G2: the top bar hides its magnifier while one extension is picked (the page has its own search box).
    LaunchedEffect(selected) {
        YumixPick.selected.value = selected
        if (selected == null && autoCleared != null) return@LaunchedEffect
        autoCleared = null
        dev.asfakul.yumeiro.online.YumixDefaults.setPicked(context, selected)
    }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { YumixPick.selected.value = null } }
    var showFilter by rememberSaveable { mutableStateOf(false) }
    // Q2 (r52): "Ask at start" opens the source list once per app start, as soon as the extensions are ready.
    LaunchedEffect(engine.ready, providers.size) {
        if (dev.asfakul.yumeiro.online.YumixStart.shouldAsk(engine.ready, providers.size)) {
            android.util.Log.i("YuYumix", "open mode ask: source list shown (${providers.size} sources)"); showFilter = true
        }
    }
    // One seed per visit: "More to explore" is shuffled, but stays put while you scroll.
    val shuffleSeed = YumixMemory.seed
    val homes = YumixMemory.homes
    var refreshing by remember { mutableStateOf(false) }
    var feedLimit by rememberSaveable { mutableStateOf(24) }
    // Staged loading: at most 3 extensions fetch their home at once (each one already fans out
    // over its rows). Loading every extension at full parallelism is what starved the device and
    // crashed "For you" with many extensions enabled.
    val gate = remember { Semaphore(3) }
    // FE-2: same three slots, served by priority. The picked extension moves to the front even after loading began.
    val pgate = remember { dev.asfakul.yumeiro.online.PriorityGate(3) { dev.asfakul.yumeiro.online.PlayingNow.backgroundLimit(3) } }
    // FE-P: when playback stops, waiting background fetches get their slots back.
    LaunchedEffect(pgate) { dev.asfakul.yumeiro.online.PlayingNow.active.collect { pgate.poke() } }
    val prioritized = dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.FE_PRIORITY_GATE)
    suspend fun <T> slot(name: String, block: suspend () -> T): T =
        if (prioritized) pgate.run(name, if (name == selected) dev.asfakul.yumeiro.online.PriorityGate.PICKED else dev.asfakul.yumeiro.online.PriorityGate.BACKGROUND, block)
        else gate.withPermit { block() }

    // One fetch per extension at a time. Extensions finish loading one by one at start-up, and
    // every new engine snapshot used to restart the whole feed effect: in-flight homes were
    // cancelled and fetched again, so rows popped in, vanished and came back ("abnormal" loading).
    // Fetches now run in the screen's scope and survive those restarts; a name is only fetched
    // again when forced (pull to refresh, Retry) or after it failed.
    val inflight = YumixMemory.inflight
    // FE-4b: only the working set fetches live; [waitingLive] are shown from their saved page (or not yet) until
    // the feed is scrolled to its end and the set grows (FeedWorkingSet.grow).
    val workingSetOn = dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.FE4_WORKING_SET)
    var workingLimit by rememberSaveable { mutableStateOf(dev.asfakul.yumeiro.online.FeedWorkingSet.initial(dev.asfakul.yumeiro.DeviceClass.lowEnd)) }
    val waitingLive = remember { androidx.compose.runtime.mutableStateMapOf<String, Boolean>() }
    /** R15 / FE-1: an old saved copy is on screen; fetch the live page and merge it in. */
    fun refreshStale(api: com.lagradost.cloudstream3.MainAPI) {
        val name = api.name
        YumixMemory.scope.launch {
            val live = slot(name) { runCatching { OnlineRepository.home(api, force = true) }.getOrNull() }
            val cur = homes[name] as? ProviderHome.Ready
            if (!live.isNullOrEmpty() && cur != null) homes[name] = ProviderHome.Ready(mergeRows(cur.rows, live))
        }
    }
    /** Loads one extension's home; true when it brought titles that were not on screen yet. [live] false = saved page only. */
    suspend fun loadOne(api: com.lagradost.cloudstream3.MainAPI, force: Boolean, live: Boolean = true): Boolean {
        val name = api.name
        if (!live) {
            // FE-4b: outside the working set: the saved page if there is one, no slot, no live refresh yet.
            if (homes[name] !is ProviderHome.Ready) {
                val saved = runCatching { OnlineRepository.feedHome(api) }.getOrNull()
                if (!saved.isNullOrEmpty()) homes[name] = ProviderHome.Ready(saved)
            }
            waitingLive[name] = true
            return false
        }
        waitingLive.remove(name)
        if (!force && homes[name] is ProviderHome.Ready) {
            // FE-4b: shown from its saved page while outside the working set; now inside, refresh it live.
            if (workingSetOn && OnlineRepository.takeStaleHome(name)) refreshStale(api)
            return false
        }
        inflight[name]?.takeIf { it.isActive }?.let { running -> if (!force) { return runCatching { running.await() }.getOrDefault(false) } else running.cancel() }
        val job = YumixMemory.scope.async {
            if (homes[name] !is ProviderHome.Ready) homes[name] = ProviderHome.Loading
            // SPEED-1: a saved page shows at once; only live fetches wait for one of the three slots.
            // FE-1: an old saved page too (refreshed live below via takeStaleHome).
            val cached = if (force) null else runCatching { OnlineRepository.feedHome(api) }.getOrNull()
            // FE-3: the extension shows at its first row; the slower rows fill in as they answer.
            val firstRows = dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.FE3_FIRST_ROW)
            val before = homes[name] as? ProviderHome.Ready
            val onRows: ((List<OnlineRow>) -> Unit)? = if (!firstRows) null else { soFar ->
                if (isActive) YumixFeed.homeAfterFetch(before?.rows, soFar)?.let { homes[name] = ProviderHome.Ready(it) }
            }
            val result = if (cached != null) Result.success(cached) else slot(name) {
                // FE-2c: its row calls keep the lane in the shared extension-call limit too.
                val lane = if (name == selected) dev.asfakul.yumeiro.online.PriorityGate.PICKED else dev.asfakul.yumeiro.online.PriorityGate.BACKGROUND
                runCatching { kotlinx.coroutines.withContext(dev.asfakul.yumeiro.online.PriorityGate.Lane(lane)) { OnlineRepository.home(api, force, onRows) } }
            }
            // R16 G4: a fetch cancelled by a newer one (Retry, pull to refresh) used to fall
            // through here with the CancellationException as its "error" and briefly put
            // "Couldn't load" over the newer fetch's loading state. The newer fetch owns the section.
            if (!isActive) return@async false
            // FE-3: rows shown early by onRows are part of this fetch, so compare with what was there before it.
            val prev = if (firstRows) before?.rows else (homes[name] as? ProviderHome.Ready)?.rows
            val fresh = result.getOrNull()
            // A failed or empty answer keeps what is on screen (see YumixFeed.homeAfterFetch).
            val rows = YumixFeed.homeAfterFetch(prev, fresh)
            // B-32: an empty answer with no error used to say only "Nothing came back from this
            // extension"; the site is checked once and the real reason is shown.
            val diagnosis = if (rows == null && result.exceptionOrNull() == null && runCatching { api.hasMainPage }.getOrDefault(false))
                dev.asfakul.yumeiro.online.EmptyHome.probe(api, dev.asfakul.yumeiro.network.NetworkClient.get()) else null
            if (!isActive) return@async false
            homes[name] = if (rows != null) ProviderHome.Ready(rows)
                else if (dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.EXT_NEEDS_SETUP) &&
                    dev.asfakul.yumeiro.online.ExtensionSetup.needsSetup(api, result.exceptionOrNull()) &&
                    dev.asfakul.yumeiro.online.ExtensionSetup.setupIsTheReason(diagnosis?.kind)) ProviderHome.NeedsSetup
                else ProviderHome.Failed(diagnosis?.message ?: result.exceptionOrNull()?.let { OnlineErrors.friendly(it, tr(R.string.couldnt_load, "Couldn't load")) } ?: tr(R.string.nothing_came_back_from_this_extension, "Nothing came back from this extension"), diagnosis)
            // R15: an old saved copy was shown; fetch the live page now and merge it in.
            if (!force && !fresh.isNullOrEmpty() && OnlineRepository.takeStaleHome(name)) refreshStale(api)
            YumixFeed.broughtNew(prev, fresh)
        }
        inflight[name] = job
        return runCatching { job.await() }.getOrDefault(false)
    }

    /** Returns how many extensions answered with titles that were not shown yet. */
    suspend fun loadAll(force: Boolean): Int = supervisorScope {
        // The selected channel (if any) goes first so its page fills before the rest of the mix.
        val keep = dev.asfakul.yumeiro.online.YumixDefaults.inMix(providers.map { it.name }, dev.asfakul.yumeiro.online.YumixDefaults.names.value).toHashSet()
        val withHome = providers.filter { (it.name in keep || it.name == selected) && runCatching { it.hasMainPage }.getOrDefault(false) }
        // E4: then the fastest measured on this phone; quarantined (failing) extensions wait for the rest.
        val ordered = if (dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.E4_SPEED_ORDER))
            dev.asfakul.yumeiro.online.ExtensionSpeed.order(withHome, { it.name }, selected)
            else withHome.sortedBy { if (it.name == selected) 0 else 1 }
        val liveNow = if (!workingSetOn) null else dev.asfakul.yumeiro.online.FeedWorkingSet.live(
            ordered.map { it.name }, workingLimit, selected, dev.asfakul.yumeiro.online.PinnedExtensions.pins.value)
        ordered.map { api -> async { runCatching { loadOne(api, force, live = liveNow == null || api.name in liveNow) }.getOrDefault(false) } }.awaitAll().count { it }
    }
    // FE-4b: the working set grew (feed scrolled to its end): the next extensions go live.
    LaunchedEffect(workingLimit) { if (workingSetOn && workingLimit > dev.asfakul.yumeiro.online.FeedWorkingSet.initial(dev.asfakul.yumeiro.DeviceClass.lowEnd)) loadAll(false) }
    val providerNames = remember(providers) { providers.map { it.name }.toSet() }
    LaunchedEffect(providerNames) {
        // The extension engine starts with no providers; don't wipe the kept home before it's ready.
        if (engine.ready) {
            val dropped = homes.keys.filter { it !in providerNames }
            if (dropped.isNotEmpty()) android.util.Log.i("YuYumix", "sections dropped (extension gone): $dropped")
            homes.keys.retainAll(providerNames)
        }
        inflight.keys.filter { it !in providerNames }.forEach { inflight.remove(it)?.cancel() }
        waitingLive.keys.retainAll(providerNames)
        if (engine.ready) {
            val sel = selected
            if (sel != null && sel !in providerNames) { autoCleared = sel; selected = null }
            else if (sel == null && autoCleared != null && autoCleared in providerNames) selected = autoCleared
        }
        loadAll(false)
    }
    // H-5: new defaults load the extensions that were not part of the mix before.
    LaunchedEffect(defaultNames) { if (engine.ready) loadAll(false) }
    // FE-2: picking an extension moves its waiting fetch to the front; one that failed or never started loads now.
    LaunchedEffect(selected) {
        val pick = selected ?: return@LaunchedEffect
        // r34 item 33: a row that says "Tap to load" loads when picked, with or without the priority gate.
        if (prioritized) pgate.bump(pick, dev.asfakul.yumeiro.online.PriorityGate.PICKED)
        val api = providers.firstOrNull { it.name == pick } ?: return@LaunchedEffect
        if ((homes[pick] !is ProviderHome.Ready || waitingLive.containsKey(pick)) && inflight[pick]?.isActive != true) runCatching { loadOne(api, false) }
    }

    // B4 (Group M): a site's check was passed (Yumeiro's check page, silently, or in an extension's window). Its
    // extensions that failed or came back empty reload now; before, they stayed on "Couldn't load" after the pass.
    val passProviders by androidx.compose.runtime.rememberUpdatedState(providers)
    LaunchedEffect(Unit) {
        dev.asfakul.yumeiro.online.web.VerificationCenter.passed.collect { host ->
            val again = passProviders.filter { api ->
                dev.asfakul.yumeiro.online.web.SitePass.matches(runCatching { api.mainUrl }.getOrNull(), host) &&
                    homes[api.name].let { it !is ProviderHome.Ready || it.rows.isEmpty() }
            }
            if (again.isNotEmpty()) android.util.Log.i("YuYumix", "check passed on $host: reloading ${again.map { it.name }}")
            again.forEach { api -> launch { runCatching { loadOne(api, force = true) } } }
        }
    }

    LaunchedEffect(Unit) { OnlineHistory.ensureLoaded(context) }
    val historyAll by OnlineHistory.entries.collectAsState()
    val history = remember(historyAll, adultOn, adultPrivate) { OnlineHistory.forFeed(historyAll, adultOn, adultPrivate) }
    val interest by dev.asfakul.yumeiro.intel.Interest.state.collectAsState()
    remember { dev.asfakul.yumeiro.intel.Interest.snapshot(context) }
    // Item 58-D: Continue watching leaves out titles marked Not interested (History itself keeps them).
    val continueItems = remember(history, providers, interest) {
        history.filter { h -> providers.any { it.name == h.api } }.distinctBy { it.key }
            .filterNot { h -> interest.notInterested(h.toItem().interestKind(), dev.asfakul.yumeiro.intel.TasteRefs.onlineKey(h.api, h.url)) }
    }
    LaunchedEffect(Unit) { dev.asfakul.yumeiro.online.OnlineBookmarks.ensureLoaded(context) }
    val bookmarks by dev.asfakul.yumeiro.online.OnlineBookmarks.items.collectAsState()
    val channelNames = remember(providers) { providers.map { it.name } }
    val withHome = remember(mixProviders) { mixProviders.filter { runCatching { it.hasMainPage }.getOrDefault(false) }.map { it.name } }
    // FE-4b: extensions waiting outside the working set are not "loading" (they go live when the feed reaches its end).
    val loadingNames = YumixFeed.stillLoading(withHome) { n -> waitingLive.containsKey(n) || homes[n].let { it != null && it !is ProviderHome.Loading } }
    val openItem: (OnlineItem) -> Unit = { OnlineRepository.previews[it.key] = it; onOpenTitle(it) }
    val openInfo: (OnlineItem) -> Unit = { OnlineRepository.previews[it.key] = it; onOpenInfo(it) }
    androidx.compose.runtime.DisposableEffect(openInfo) {
        OnlineRepository.globalOpenInfo = openInfo
        onDispose { OnlineRepository.globalOpenInfo = null }
    }

    // r31 §3 (C2a): the old "拡張 · N sources on" strip is gone. Market and Extensions moved to Settings
    // (Sources & accounts); the filter is the Extensions icon of the floating Yumix header.
    // r50 items 21/32: every extension on counts, the built-in Yumeiro one too. Counting only the others hid
    // "Show videos from" for anyone whose extensions all live inside Yumeiro (Yumeiro Stream, the built-in sources), so
    // the layout switch and the picker were out of reach.
    LaunchedEffect(providers) { YumixHeader.pickable.value = YumixHeader.pickableCount(providers.map { it.name }) }
    LaunchedEffect(selected) {
        YumixHeader.narrowed.value = selected != null
        YumixHeader.yumeiroSelected.value = selected == dev.asfakul.yumeiro.sources.hub.YumeiroHub.NAME
    }
    LaunchedEffect(Unit) {
        val seen = YumixHeader.pickerAsks.value
        YumixHeader.pickerAsks.collect { if (it != seen) showFilter = true }
    }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { YumixHeader.reset(); YumixHeader.pickable.value = 0; YumixHeader.narrowed.value = false; YumixHeader.yumeiroSelected.value = false } }
    androidx.compose.foundation.layout.Box(modifier.fillMaxSize().recordLaunchPoint().testTag("online_home")) { // r33 item 31
        // R15 Phase 5: favourite extensions come first in "Show videos from" (only those that are on).
        // PIN-1 (2.1.0, owner's master list): the extra row of pinned chips on the feed is gone; pins
        // order the filter sheet and the feed, the sheet is the one place to pick an extension.
        val pinsAll by dev.asfakul.yumeiro.online.PinnedExtensions.pins.collectAsState()
        val pins = remember(pinsAll, channelNames) { pinsAll.filter { it in channelNames } }
        remember { dev.asfakul.yumeiro.online.PinnedExtensions.init(context); true }
        // F-21: language chip, source count, ecosystem and repo per row; built once per provider set.
        val labels = remember(providers, showFilter) { if (showFilter && dev.asfakul.yumeiro.FeatureFlags.on(context, dev.asfakul.yumeiro.FeatureFlags.Flag.EXTENSION_LABELS)) providers.associate { it.name to dev.asfakul.yumeiro.online.ExtensionLabels.forApi(it) } else emptyMap() }
        val originOf = remember(providers, showFilter) { if (showFilter) providers.associate { it.name to runCatching { repoOrigin(dev.asfakul.yumeiro.online.ExtensionManager.extensionOf(it)?.repoUrl) }.getOrNull() } else emptyMap() }
        // r57 item 33b: added websites are one "Websites" group (localized) beside the extension providers.
        val websitesLabel = androidx.compose.ui.res.stringResource(R.string.websites)
        val sourceOf = remember(providers, showFilter, websitesLabel) { if (showFilter) providers.associate { it.name to dev.asfakul.yumeiro.sources.SourceHub.ecosystemOf(it).let { e ->
            if (e == dev.asfakul.yumeiro.sources.SourceHub.Ecosystem.WEBSITE) websitesLabel else e.label } } else emptyMap() }
        val hasHome = remember(providers, showFilter) { if (showFilter) providers.associate { it.name to runCatching { it.hasMainPage }.getOrDefault(false) } else emptyMap() }
        // r44 N2 (owner: "Show videos from shows only 30 of the extensions"): the sheet listed only extensions whose
        // code had loaded; with 100+ installed it opened while most were still loading and looked cut short. Every
        // installed (enabled) extension of this profile is a row now; one still loading says so until it is ready.
        // 22-Dec item 78: every installed extension of every ecosystem, also one that loaded with no video source
        // or a script extension (Vega, SkyStream, Nuvio…) that failed to build; matched to the feed by key, not name.
        val ecoState by dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry.state.collectAsState()
        val ecoBuilt by dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry.built.collectAsState()
        val ecoProblems by dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry.problems.collectAsState()
        val pendingEco = remember(ecoState, ecoBuilt, ecoProblems) {
            ecoState.installed.filter { it.key in ecoProblems || it.key in ecoBuilt }.associate { it.name to it.ecosystem.label }
        }
        val pendingKinds = remember(engine, adultOn, adultPrivate, channelNames, showFilter, providers, ecoState, ecoBuilt, ecoProblems) {
            if (!showFilter) emptyMap() else {
                val lookup = ExtensionManager.extensionLookup()
                val feedKeys = providers.mapNotNullTo(HashSet()) { lookup(it)?.key }
                val cs = engine.installed.filter { it.enabled }.map { e ->
                    val info = engine.runtime[e.key]
                    YumixFeed.PendingExt(e.key, e.name, loaded = info?.loaded == true, failed = info?.error != null, waiting = info?.waiting == true, types = e.tvTypes)
                }
                // Only plugins the last publish looked at (their ecosystem is on and 18+ allows them) are listed.
                val eco = ecoState.installed.filter { it.key in ecoProblems || it.key in ecoBuilt }.map { e ->
                    YumixFeed.PendingExt(e.key, e.name, loaded = e.key !in ecoProblems, failed = e.key in ecoProblems, waiting = false, types = emptyList())
                }
                val ecoInFeed = ecoBuilt.filterValues { it > 0 }.keys.filterNot { it in ecoProblems }
                YumixFeed.pendingRows(engine.ready, cs + eco, feedKeys + ecoInFeed, channelNames.toSet(), hideAdult = !adultOn || adultPrivate)
            }
        }
        val pendingNames = remember(pendingKinds) { pendingKinds.filterValues { it != YumixFeed.PendingKind.NO_VIDEOS }.mapValues { it.value == YumixFeed.PendingKind.FAILED } }
        // Item 80: each row's manifest language (the provider's own, else its extension's), for the Languages heading.
        remember { dev.asfakul.yumeiro.online.ExtensionLanguages.init(context); true }
        val langOff by dev.asfakul.yumeiro.online.ExtensionLanguages.off.collectAsState()
        val langOf = remember(providers, pendingKinds, showFilter) {
            if (!showFilter) emptyMap() else buildMap {
                pendingKinds.keys.forEach { n -> put(n, engine.installed.firstOrNull { it.name == n }?.language ?: ecoState.installed.firstOrNull { it.name == n }?.lang) }
                providers.forEach { a ->
                    put(a.name, runCatching { a.lang }.getOrNull()?.takeIf { it.isNotBlank() }
                        ?: runCatching { dev.asfakul.yumeiro.online.ExtensionManager.extensionOf(a)?.language }.getOrNull())
                }
            }
        }
        // Item 79: rows of extensions not in the feed say their ecosystem and repository too.
        val pendingLabels = remember(pendingKinds, showFilter) {
            if (!showFilter) emptyMap() else pendingKinds.keys.associateWith { n ->
                val cs = engine.installed.firstOrNull { it.name == n }
                val eco = if (cs == null) ecoState.installed.firstOrNull { it.name == n } else null
                dev.asfakul.yumeiro.online.ExtensionLabels.build(n, cs?.language ?: eco?.lang, null, eco?.ecosystem?.label ?: "CloudStream",
                    if (cs != null) dev.asfakul.yumeiro.online.ExtensionLabels.repoLabel(cs.repoName, cs.repoUrl)
                    else eco?.let { p -> dev.asfakul.yumeiro.online.ExtensionLabels.repoLabel(ecoState.repos.firstOrNull { it.url == p.repoUrl }?.name, p.repoUrl) })
            }
        }
        // Item 78: search also finds a provider by its extension's name and its repository.
        val aliasOf = remember(providers, showFilter) {
            if (!showFilter) emptyMap() else { val lookup = ExtensionManager.extensionLookup()
                providers.associate { api -> api.name to lookup(api)?.let { listOf(it.name, it.internalName, it.repoName) }.orEmpty() } }
        }
        val pendingSet = pendingKinds.keys
        if (showFilter) SourceFilterSheet(
            names = channelNames + pendingKinds.keys, selected = selected,
            pins = pins, details = { n -> labels[n] ?: pendingLabels[n] },
            aliases = { n -> aliasOf[n].orEmpty() },
            // YF-2 (owner list 10): source chips from each provider's own ecosystem (CloudStream, Vega, SkyStream…).
            group = { n -> sourceOf[n] ?: pendingEco[n] ?: if (n in pendingSet) "CloudStream" else null },
            // r37 item 26: same-name extensions fold into one entry; each copy says which repository it came from.
            origin = originOf::get,
            onTogglePin = { n ->
                if (!dev.asfakul.yumeiro.online.PinnedExtensions.toggle(context, n))
                    dev.asfakul.yumeiro.ui.components.AppMessages.show(context, tr(R.string.you_can_pin_up_to_extensions, "You can pin up to %1\$s extensions. Unpin one first", dev.asfakul.yumeiro.online.PinnedExtensions.MAX), dev.asfakul.yumeiro.ui.components.AppMessages.Kind.WARNING)
            },
            // r34 item 33: with hundreds of extensions most are not fetched yet (outside the feed's working set or the
            // mix); they showed a spinner forever. Only a fetch in progress spins; the rest say "Tap to load".
            status = { n ->
                if (pendingKinds[n] == YumixFeed.PendingKind.NO_VIDEOS) return@SourceFilterSheet SourceStatus.NoVideos
                val pend = pendingNames[n]
                if (pend != null) return@SourceFilterSheet if (pend) SourceStatus.Failed else SourceStatus.Loading
                val h = homes[n]
                yumixRowStatus((h as? ProviderHome.Ready)?.rows?.sumOf { it.items.size }, h is ProviderHome.Failed, h == ProviderHome.NeedsSetup,
                    h == ProviderHome.Loading, hasHome[n] ?: true)
            },
            onPick = { n ->
                val pend = n?.let { pendingNames[it] }
                if (n != null && pendingKinds[n] == YumixFeed.PendingKind.NO_VIDEOS) dev.asfakul.yumeiro.ui.components.AppMessages.show(context, tr(R.string.ext_adds_no_videos_here, "%1\$s adds no videos of its own. Open it in Settings > Extensions.", n))
                else if (pend == false) dev.asfakul.yumeiro.ui.components.AppMessages.show(context, tr(R.string.r44_ext_still_loading, "%1\$s is still loading. It opens here once it is ready.", n))
                else if (pend == true) dev.asfakul.yumeiro.ui.components.AppMessages.show(context, tr(R.string.r44_ext_failed, "%1\$s couldn't load. Update or reinstall it in Settings > Extensions.", n), dev.asfakul.yumeiro.ui.components.AppMessages.Kind.WARNING)
                else { selected = n; showFilter = false }
            },
            onDismiss = { showFilter = false },
            defaults = defaultNames,
            onSaveDefaults = { picked ->
                dev.asfakul.yumeiro.online.YumixDefaults.set(context, picked)
                // B18: a changed default takes effect now: one default opens on its own page, several open the mix.
                selected = picked.singleOrNull()
                android.util.Log.i("YuYumix", "default extensions: ${if (picked.isEmpty()) "every extension" else picked.sorted().joinToString()}")
                dev.asfakul.yumeiro.ui.components.AppMessages.success(context, if (picked.isEmpty()) tr(R.string.yumix_will_mix_every_extension, "Yumix will mix every extension") else tr(R.string.yumix_will_open_with_n, "Yumix will open with these extensions: %1\$d", picked.size))
            },
            order = extOrder,
            language = { n -> langOf[n] },
            languagesOff = langOff["videos"].orEmpty(),
            onLanguagesOff = { codes ->
                dev.asfakul.yumeiro.online.ExtensionLanguages.set(context, "videos", codes)
                android.util.Log.i("YuYumix", "languages off: ${if (codes.isEmpty()) "none (all languages)" else codes.sorted().joinToString()}")
            },
            onSaveOrder = { names ->
                dev.asfakul.yumeiro.online.ExtensionOrder.set(context, names)
                dev.asfakul.yumeiro.online.HomeMix.refresh()
                android.util.Log.i("YuYumix", "extension order: ${if (names.isEmpty()) "default" else names.joinToString()}")
                dev.asfakul.yumeiro.ui.components.AppMessages.success(context, if (names.isEmpty()) tr(R.string.r72_order_default_saved, "Extensions are back in their default order") else tr(R.string.r72_order_saved, "Saved. Extensions are asked in your order"))
            },
        )

        // GATE-1-VIDEOS-LOWRAM: the strip above shows in the page's first frame, the feed one frame later
        // (api33-lowram composed both in one 790 ms message, run 44939433464).
        val feedNextFrame = remember { dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.TAB_NEXT_FRAME) && !dev.asfakul.yumeiro.ui.components.NextFramePages.returning() }
        val pullState = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState()
        var hubAsk by remember { androidx.compose.runtime.mutableIntStateOf(0) }
        // The spinner comes down below what floats over the feed (header and chips).
        var pullTop by remember { mutableStateOf(topInset) }
        // r48 item 4: sections turned off from the logo's long press (Customize home).
        remember(context) { YumixLayout.load(context); 0 }
        val yumixHidden by YumixLayout.hidden.collectAsState()
        val yx: (String) -> Boolean = { key -> YumixLayout.shows(yumixHidden, key) }
        val yumixAsk by YumixLayout.asks.collectAsState()
        var yumixAskSeen by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(YumixLayout.asks.value) }
        if (yumixAsk != yumixAskSeen) YumixCustomizeSheet(onDismiss = { yumixAskSeen = yumixAsk })
        dev.asfakul.yumeiro.ui.components.NextFramePage(feedNextFrame) {
        // r31 §3: nothing in Yumix until the Yumeiro extension is on (it is on by default).
        // r48 item 33: also re-read when the switch flips elsewhere (Extensions page), and only gate the feed when
        // nothing else could fill it; with Yumeiro off, the user's other extensions still make the mix.
        val hubPublished by dev.asfakul.yumeiro.sources.hub.YumeiroHub.enabled.collectAsState()
        val yumeiroOn = remember(engine.generation, hubAsk, hubPublished) { dev.asfakul.yumeiro.sources.hub.YumeiroHub.switchedOn(context) }
        when {
            YumixHeader.needsYumeiro(yumeiroOn, YumixHeader.thirdParty(providers.map { it.name }), engine.ready || engine.installed.isEmpty()) -> androidx.compose.foundation.layout.Box(Modifier.padding(top = topInset, bottom = bottomInset)) { StateMessage(
                icon = Icons.Default.Extension,
                title = tr(R.string.yumix_needs_yumeiro, "Turn on the YumePlus extension"),
                message = tr(R.string.yumix_needs_yumeiro_message, "Yumix builds its feed from the YumePlus extension. Turn it on to see what's new."),
                primary = tr(R.string.turn_on, "Turn on") to {
                    dev.asfakul.yumeiro.sources.hub.YumeiroHub.setEnabled(context, true)
                    hubAsk++
                },
                testTag = "yumix_needs_yumeiro",
            ) }
            !engine.ready && providers.isEmpty() -> LazyColumn(Modifier.fillMaxSize().padding(top = topInset, bottom = bottomInset)) { items(3) { PosterGridSkeleton(); Spacer(Modifier.height(12.dp)) } }
            engine.installed.isEmpty() && providers.isEmpty() -> androidx.compose.foundation.layout.Box(Modifier.padding(top = topInset, bottom = bottomInset)) { GetStarted(onOpenMarket = onOpenMarket, onAddManually = onOpenExtensions) }
            providers.isEmpty() -> androidx.compose.foundation.layout.Box(Modifier.padding(top = topInset, bottom = bottomInset)) { StateMessage(
                icon = Icons.Default.Extension,
                title = tr(R.string.all_extensions_are_turned_off, "All extensions are turned off"),
                message = tr(R.string.turn_an_extension_on_to_see, "Turn an extension on to see its videos here."),
                primary = tr(R.string.manage_extensions, "Manage extensions") to onOpenExtensions,
                secondary = tr(R.string.open_market, "Open market") to onOpenMarket,
                testTag = "online_empty",
            ) }
            else -> PullToRefreshBox(
                state = pullState,
                // r31 §3: the spinner comes down below the floating header, not behind its icons.
                indicator = {
                    androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.Indicator(
                        state = pullState, isRefreshing = refreshing,
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = pullTop),
                    )
                },
                isRefreshing = refreshing,
                onRefresh = { scope.launch {
                    refreshing = true
                    // X9-8: logged so a device run can tell "pull never fired" from "refresh slow".
                    val t0 = android.os.SystemClock.uptimeMillis()
                    android.util.Log.i("YuYumix", "pull to refresh: start (${providers.size} extensions)")
                    val answered = loadAll(true); refreshing = false
                    android.util.Log.i("YuYumix", "pull to refresh: done in ${android.os.SystemClock.uptimeMillis() - t0} ms, $answered answered")
                    // Pull to refresh is the one place the feed starts over (the user asked for it).
                    // R16 G4: only when something actually came back. Offline, the refresh used to
                    // empty every section and "More to explore" and leave nothing to scroll.
                    val readyNow = { mixProviders.mapNotNull { p -> (homes[p.name] as? ProviderHome.Ready)?.let { p.name to it.rows } } }
                    when (YumixFeed.afterRefresh(answered, dev.asfakul.yumeiro.network.Connectivity.isOnline(context))) {
                        YumixFeed.AfterRefresh.START_OVER -> { YumixMemory.resetExplore(); YumixMemory.syncExplore(readyNow()) }
                        YumixFeed.AfterRefresh.NOTHING_NEW -> dev.asfakul.yumeiro.ui.components.AppMessages.show(
                            context, tr(R.string.nothing_new_yet_showing_what_was, "Nothing new yet. Showing what was already loaded."), dev.asfakul.yumeiro.ui.components.AppMessages.Kind.INFO)
                        YumixFeed.AfterRefresh.OFFLINE -> {
                            // X9-8: a first fill from a saved copy is added, never a start-over.
                            if (answered > 0) YumixMemory.syncExplore(readyNow())
                            dev.asfakul.yumeiro.ui.components.AppMessages.show(
                                context, tr(R.string.couldnt_refresh_youre_offline_showing_what, "Couldn't refresh: you're offline. Showing what was already loaded."), dev.asfakul.yumeiro.ui.components.AppMessages.Kind.INFO)
                        }
                    }
                } },
                modifier = Modifier.fillMaxSize(),
            ) {
                // FE-4: the mix is rebuilt per frame (first update at once, then at most every 300 ms), not per row answer.
                val framed = remember { dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.FE4_FEED_FRAMES) }
                val readyNow0 = { mixProviders.mapNotNull { p -> (homes[p.name] as? ProviderHome.Ready)?.let { p.name to it.rows } } }
                val ready = if (!framed) readyNow0() else {
                    val r by androidx.compose.runtime.produceState(readyNow0(), mixProviders) {
                        with(dev.asfakul.yumeiro.online.FeedFrames) {
                            androidx.compose.runtime.snapshotFlow { readyNow0() }.atMostEvery().collect { value = it }
                        }
                    }
                    r
                }
                // Round 8: "All" ⇄ extension page used to be a bare if/else (one-frame cut). It now
                // slides in the direction of the tapped channel and Back returns to "All".
                // B18: Back undoes this visit's change only. Yumix that opened on the saved extension leaves on Back
                // (it used to drop the pick, so the default never stayed).
                androidx.activity.compose.BackHandler(enabled = selected != openedOn && (openedOn == null || openedOn in providerNames)) { selected = openedOn }
                androidx.compose.runtime.CompositionLocalProvider(LocalQuickHide provides interest.quickHide, LocalHomeImpressions provides interest.autoDetect) {
                dev.asfakul.yumeiro.ui.components.TabSwap(selected, { n -> if (n == null) -1 else channelNames.indexOf(n) }, Modifier.fillMaxSize(), label = "yumix_channel") { sel ->
                val listState = dev.asfakul.yumeiro.ui.components.ScrollMemory.list("online_home:" + (sel ?: ""))
                // R35 item 5: an extension's own page hides the header on scroll too, like "All".
                if (topInset > 0.dp) YumixHeaderFollows(listState)
                YumixScrollTop(listState)
                if (sel == null) {
                    // DEDUP-1 (owner list 14): one card per title across extensions on "All"; an extension's own page is unfiltered.
                    // PERF-A1: de-duplication (4 regex passes per new card) and its evidence log ran in composition, on the
                    // main thread, again every time one more extension answered. Now on a background thread; the last answer
                    // is reused at once when the same feed comes back (tab return), so there is no empty frame.
                    val feedDeduped by androidx.compose.runtime.produceState(dev.asfakul.yumeiro.online.TitleDedupe.Cache.peek(ready) ?: ready, ready) {
                        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { dev.asfakul.yumeiro.online.TitleDedupe.Cache.get(ready) }
                    }
                    // Items 58/59: titles marked Not interested leave every discovery row; Interested / More like this move up.
                    val feedReady = remember(feedDeduped, interest) {
                        if (interest.marks.isEmpty() && interest.likes.isEmpty() && interest.weights.isEmpty()) feedDeduped
                        else feedDeduped.map { (n, rows) -> n to interestRows(interest, rows) }
                    }
                    val discoverOnNow = providers.any { it.name == dev.asfakul.yumeiro.sources.hub.YumeiroHub.NAME } && dev.asfakul.yumeiro.sources.hub.YumeiroHub.catalogOn() && dev.asfakul.yumeiro.sources.hub.HubDiscover.available()
                    val hero = remember(feedReady) { heroPicks(feedReady.mapNotNull { (_, rows) -> rows.firstOrNull { it.items.isNotEmpty() }?.items }) }
                    // Round 10 order: Resume → banners (spotlight + new episodes) → Continue → Fresh
                    // from your sources → Latest episodes (categories are the chip bar on top) → per-extension → endless mix.
                    val latestAll = remember(feedReady) { YumixFeed.latest(feedReady, 30) }
                    // r31 §3: five titles in the cover-flow; the rest stay in the shelves below. When the user's sources
                    // have fewer than five, the Yumeiro extension's hot titles fill the rest.
                    val hotFill by androidx.compose.runtime.produceState(remember(discoverOnNow) { if (discoverOnNow) Discover.hotTodayNow().orEmpty() else emptyList() }, discoverOnNow) {
                        if (discoverOnNow) value = runCatching { Discover.hotToday() }.getOrDefault(emptyList())
                    }
                    val banner = remember(hero, latestAll, hotFill) { YumixFeed.bannerSlides(YumixFeed.bannerFill(hero, hotFill, COVER_FLOW_CARDS), latestAll, max = COVER_FLOW_CARDS) }
                    val bannerKeys = remember(banner) { banner.first.map { it.key }.toSet() }
                    val latest = remember(latestAll, bannerKeys) { latestAll.filter { it.key !in bannerKeys } }
                    // "Fresh from your sources": one mixed row across every extension (round-robin, de-duplicated).
                    val picks = remember(feedReady, bannerKeys) {
                        buildMixFeed(feedReady, 24, cardsPerShelf = Int.MAX_VALUE, skip = bannerKeys)
                            .filterIsInstance<FeedEntry.Card>().map { it.item }
                    }
                    val upcomingOn = remember { dev.asfakul.yumeiro.FeatureFlags.on(context, dev.asfakul.yumeiro.FeatureFlags.Flag.UPCOMING) }
                    val tagSections = remember { dev.asfakul.yumeiro.FeatureFlags.on(context, dev.asfakul.yumeiro.FeatureFlags.Flag.YUMIX_TAG_SECTIONS) }
                    // r74 (GroupV api33-lowram: 744 ms on the main thread at 10 extensions): the chips are worked out off the main
                    // thread; the last chips stay on screen until the new ones are ready.
                    val cats by androidx.compose.runtime.produceState(emptyList<Pair<YumixFeed.Category, List<OnlineItem>>>(), feedReady, tagSections) {
                        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { YumixFeed.categories(feedReady, byTags = tagSections) }
                    }
                    var cat by rememberSaveable { mutableStateOf<String?>(null) }
                    androidx.activity.compose.BackHandler(enabled = cat != null) { cat = null }
                    // Then one tidy section per extension: its first rows as shelves. More sections
                    // appear as you scroll, so many extensions never load a wall of rows at once.
                    var groupLimit by rememberSaveable { mutableStateOf(4) }
                    val groups = remember(feedReady, groupLimit) { mixGroups(feedReady, groupLimit) }
                    // Endless "More to explore": every row of every extension, round-robin, then the
                    // next pages of those rows as you scroll (like a streaming app's bottomless home).
                    val explore = YumixMemory.explore
                    LaunchedEffect(ready) { YumixMemory.syncExplore(ready) }
                    val shownAbove = remember(banner, picks, groups) {
                        HashSet<String>().apply { banner.first.forEach { add(it.key) }; picks.forEach { add(it.key) }; groups.forEach { g -> g.rows.forEach { r -> r.items.forEach { add(it.key) } } } }
                    }
                    // DEDUP-1: the titles of every card above, so "More to explore" doesn't bring another extension's copy.
                    val shownAboveTitles = remember(feedReady) { feedReady.flatMap { (_, rows) -> rows.flatMap { it.items } } }
                    // R15: append-only. The old derived list re-merged and re-shuffled everything on each
                    // page, so cards already on screen moved, and cards vanished when a section above grew.
                    val exploreItems = YumixMemory.exploreShown
                    val latestShownAbove = androidx.compose.runtime.rememberUpdatedState(shownAbove)
                    val latestTitlesAbove = androidx.compose.runtime.rememberUpdatedState(shownAboveTitles)
                    LaunchedEffect(Unit) {
                        androidx.compose.runtime.snapshotFlow { explore.toList() }.collect { snap ->
                            val skip = latestShownAbove.value
                            val above = latestTitlesAbove.value
                            val shownNow = exploreItems.toList()
                            val tail = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                                val candidates = dev.asfakul.yumeiro.online.TitleDedupe.exploreCandidates(hueFeed(snap, null), above, shownNow.map { it.first }) { it.first }
                                YumixFeed.appendNew(candidates, YumixMemory.exploreSeen, skip, shuffleSeed) { it.first.key }
                            }
                            if (tail.isNotEmpty()) exploreItems.addAll(tail)
                        }
                    }
                    var exploreLimit by rememberSaveable { mutableStateOf(30) }
                    val exploreBusy by remember { derivedStateOf { explore.any { it.loading } } }
                    val exploreMore by remember { derivedStateOf { explore.any { it.hasNext } } }
                    // Round 8: the endless grid used to wait until *every* extension had answered
                    // (loadingNames.isEmpty()). One slow or hung extension therefore stopped "All" at
                    // a loading skeleton forever. Explore now starts as soon as the sections for the
                    // extensions that did answer are shown; late extensions join the grid when ready.
                    val groupsDone = YumixFeed.sectionsDone(groups.size, feedReady)
                    fun pageExplore() {
                        val targets = explore.indices.filter { explore[it].hasNext && !explore[it].loading }.sortedBy { explore[it].items.size }.take(3)
                        if (targets.isEmpty()) return
                        targets.forEach { explore[it] = explore[it].copy(loading = true) }
                        val gen = YumixMemory.generation
                        targets.forEach { i ->
                            YumixMemory.scope.launch {
                                val f = explore.getOrNull(i) ?: return@launch
                                val api = providers.firstOrNull { it.name == f.row.api }
                                val res = if (api == null) null else runCatching { OnlineRepository.page(api, f.row.pageName.orEmpty(), f.row.pageData.orEmpty(), f.page + 1) }.getOrNull()
                                if (res == null) kotlinx.coroutines.delay(HueRowFeed.retryDelayMs(f.fails + 1))
                                // A refresh started the feed over while this page loaded: drop it.
                                if (gen != YumixMemory.generation) return@launch
                                // Index can move when rows are added/removed: find the row again.
                                val j = explore.indexOfFirst { it.row == f.row }.takeIf { it >= 0 } ?: return@launch
                                explore[j] = explore[j].afterPage(res)
                            }
                        }
                    }
                    val stagedOn = remember { dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.FEED_STAGED_REVEAL) }
                    val staged = dev.asfakul.yumeiro.ui.components.rememberStagedCount(stagedOn, listState)
                    val lateOn = remember { dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.FEED_STAGED_LATE) }
                    val late = dev.asfakul.yumeiro.ui.components.rememberStagedLate(lateOn, listState)
                    val nearEnd by remember { derivedStateOf { val info = listState.layoutInfo; val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0; info.totalItemsCount > 0 && last >= info.totalItemsCount - 6 && staged.intValue == dev.asfakul.yumeiro.ui.components.StagedReveal.ALL } }
                    LaunchedEffect(nearEnd, groups.size, ready.size, exploreItems.size, exploreBusy) {
                        if (!nearEnd) return@LaunchedEffect
                        when {
                            !groupsDone && groupLimit < feedReady.size -> groupLimit += 3
                            // FE-4b: every section shown; extensions outside the working set go live next.
                            workingSetOn && waitingLive.isNotEmpty() -> workingLimit = dev.asfakul.yumeiro.online.FeedWorkingSet.grow(workingLimit, waitingLive.size)
                            exploreLimit < exploreItems.size -> exploreLimit += 30
                            !exploreBusy && exploreMore -> pageExplore()
                        }
                    }
                    // Read the append-only list once, as an immutable copy (SnapshotStateList.toList()
                    // returns the record's persistent list). Iterating the live list inside the lazy
                    // content crashed with ConcurrentModificationException when prefetch ran the
                    // content in another snapshot while a page was being appended (run 43664241241).
                    val exploreSnap = exploreItems.toList().filterNot { (x, _) -> interest.notInterested(x.interestKind(), dev.asfakul.yumeiro.intel.TasteRefs.onlineKey(x.api, x.url)) }
                    // Group O: Discover needs the catalog part (its cards open as catalog titles).
                    val hubPublished = providers.any { it.name == dev.asfakul.yumeiro.sources.hub.YumeiroHub.NAME }
                    val discoverOn = discoverOnNow
                    val discoverSeeds = remember(continueItems) { continueItems.map { it.toItem() } }
                    val exploreRows = remember(exploreSnap, exploreLimit) { hueGridRows(exploreSnap.take(exploreLimit)) }
                    val catItems = remember(cats, cat) { cats.firstOrNull { it.first.name == cat }?.second }
                    // GATE-1-RENDER-2: sections join one per frame on open (StagedReveal), flag FEED_STAGED_REVEAL.
                    // B2: the category bar stays at the top and slides away on scroll down, back on scroll up
                    // (it used to be the list's first row, gone for good once scrolled past).
                    // r31 §3: with the floating header the chips float with it and the banner runs under both.
                    val ytVideos = if (onPlayYouTube != null) rememberYumixYouTube(music = false) else emptyList()
                    val ytSongs = if (onPlayYouTube != null) rememberYumixYouTube(music = true) else emptyList()
                    // r33 item 37: the playing-card hand under the banner; every card wears pictures from where it leads.
                    val deckUpcoming by androidx.compose.runtime.produceState(emptyList<String>(), upcomingOn) {
                        if (!upcomingOn) return@produceState
                        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            val today = java.time.LocalDate.now()
                            dev.asfakul.yumeiro.online.upcoming.Upcoming.Kind.entries.flatMap { k -> runCatching { dev.asfakul.yumeiro.online.upcoming.Upcoming.cached(context, k, today) }.getOrNull().orEmpty() }
                                .sortedBy { it.day }.mapNotNull { it.posterUrl }
                        }
                    }
                    val recState by dev.asfakul.yumeiro.intel.Discovery.state.collectAsState()
                    val deckRec = remember(recState) { recState.values.flatMap { it.recs }.filter { !it.cover.isNullOrBlank() }.shuffled(kotlin.random.Random(YumixMemory.generation.toLong() + shuffleSeed)).firstOrNull() }
                    remember(context) { YumixDeckPrefs.init(context); 0 }
                    val deckHidden by YumixDeckPrefs.hidden.collectAsState()
                    val deckFaces = remember(discoverOn, upcomingOn, continueItems, hotFill, deckUpcoming, deckRec, onOpenRec, onOpenUpcoming, deckHidden) {
                        val order = YumixDeck.cards(discover = discoverOn, upcoming = upcomingOn && onOpenUpcoming != null, lastWatched = continueItems.isNotEmpty(), forYou = onOpenRec != null && deckRec != null, hidden = deckHidden)
                        val hot = hotFill.map { it.posterUrl }
                        YumixDeck.faces(order, mapOf(
                            YumixDeck.Card.GENRES to (Discover.genreArt.values.toList() + hot.drop(6)),
                            YumixDeck.Card.COMING_UP to deckUpcoming,
                            YumixDeck.Card.LAST_WATCHED to continueItems.map { it.posterUrl },
                            YumixDeck.Card.SERVICES to hot.drop(3),
                            YumixDeck.Card.IF_YOU_LIKE to Discover.seeds(discoverSeeds, hotFill).map { it.posterUrl },
                            YumixDeck.Card.DISCOVER to hot,
                            YumixDeck.Card.RANDOM_FOR_YOU to listOf(deckRec?.cover),
                        ))
                    }
                    val onDeck: (YumixDeck.Card) -> Unit = { card ->
                        when (card) {
                            YumixDeck.Card.COMING_UP -> onOpenUpcoming?.invoke()
                            YumixDeck.Card.LAST_WATCHED -> continueItems.firstOrNull()?.let { e -> onOpenTitle(e.toItem()) }
                            YumixDeck.Card.RANDOM_FOR_YOU -> deckRec?.let { r -> onOpenRec?.invoke(r) }
                            else -> YumixDeck.page(card)?.let(YumixDeck::open)
                                ?: YumixDeck.targetKey(card)?.let { key -> Discover.section = Discover.Section.DISCOVER; scope.launch { YumixDeck.scrollToKey(listState, key) } }
                        }
                    }
                    val bannerOn = catItems == null && (banner.first.isNotEmpty() || loadingNames.isNotEmpty())
                    YumixFeedFrame(floating = topInset > 0.dp, topInset = topInset, showKey = cat, chips = {
                        if (cats.isNotEmpty()) CategoryBar(cats, cat, onPick = { cat = it })
                    }) { overlayTop ->
                    if (pullTop != overlayTop) androidx.compose.runtime.SideEffect { pullTop = overlayTop }
                    LazyColumn(Modifier.fillMaxSize().testTag("online_home_list"), state = listState, contentPadding = PaddingValues(top = if (bannerOn) 0.dp else overlayTop, bottom = maxOf(160.dp, bottomInset + 24.dp))) {
                        val st = dev.asfakul.yumeiro.ui.components.StagedList(this, staged.intValue, late)
                        if (catItems != null) {
                            st.items(categoryGridRows(catItems), key = { r -> "cat_" + cat + "_" + r.first().key }) { r -> CategoryGridRow(r, openInfo) }
                        } else {
                        if (banner.first.isNotEmpty()) st.item("hero") {
                            YumixCoverFlow(banner.first, onDetails = openInfo, topPad = overlayTop, newKeys = banner.second)
                        } else if (loadingNames.isNotEmpty()) st.item("hero_skel") {
                            androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().padding(top = overlayTop + 12.dp), contentAlignment = Alignment.Center) {
                                dev.asfakul.yumeiro.ui.components.SkeletonBlock(196.dp, 294.dp, shape = yuRound(20))
                            }
                        }
                        if (deckFaces.isNotEmpty() && yx("deck")) st.item("yumix_deck") { YumixDeckRow(deckFaces, onDeck) }
                        if (yx("continue")) st.item("continue") {
                            if (context.getSharedPreferences("plus_media", 0).getBoolean("shelf", true))
                                dev.asfakul.yumeiro.ui.screens.library.UnifiedShelf(continueItems, onReadShelf, onOpenTitle)
                            else if (continueItems.isNotEmpty())
                                ContinueRow(continueItems, onClick = { onOpenTitle(it) }, onSeeAll = onOpenHistory)
                        }
                        // r31 §3 order: resume, latest, coming up, picks, genres and services, source rows, YouTube, YT Music.
                        if (latest.isNotEmpty() && yx("latest")) st.item("latest") {
                            PosterShelf(tr(R.string.latest_episodes, "Latest episodes"), "New from ${ready.count { (_, rows) -> rows.any { YumixFeed.isLatestRow(it.title) } }} extension(s)", latest, horizontal = false, onClick = openInfo, onSeeAll = null)
                        }
                        // F-08: one compact entry to the release calendar (kill switch FeatureFlags.UPCOMING).
                        if (onOpenUpcoming != null && upcomingOn && yx("upcoming")) st.item("upcoming_entry") {
                            // UP-BANNER-1 (R21 item 16A): a rotating "Coming up" card; the plain entry when nothing is due.
                            UpcomingBanner(onOpenUpcoming, onSearch = { q -> OnlineSearchPending.query = q; onOpenSearch() })
                        }
                        // B20: this profile's own picks (anime, movies, series each from its own taste); empty until honest.
                        if (onOpenRec != null && yx("for_you")) {
                            st.item("completion_prompt") { dev.asfakul.yumeiro.ui.screens.intel.CompletionPrompt(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
                            listOf(dev.asfakul.yumeiro.intel.MediaCategory.ANIME, dev.asfakul.yumeiro.intel.MediaCategory.MOVIE, dev.asfakul.yumeiro.intel.MediaCategory.SERIES).forEach { c ->
                                st.item("for_you_${c.code}", contentType = "for_you") { dev.asfakul.yumeiro.ui.screens.intel.ForYouShelf(c, onOpen = onOpenRec, gutter = 16.dp) }
                            }
                        }
                        if (picks.isNotEmpty() && yx("picks")) st.item("feed_label") {
                            PosterShelf(tr(R.string.fresh_from_your_sources, "Fresh from your sources"), "Mixed from ${ready.size} of ${providers.size} sources", picks, horizontal = false, onClick = openInfo, onSeeAll = null)
                        }
                        // Group O (F5, F6, F9): Discover (section bar, then that section's shelves, one list item each).
                        // r65 item 16: the Discover card's switch hides the Discover block too; Genres / Streaming service /
                        // If you like hide their own shelves (Discover.shelves(section, hidden)).
                        if (discoverOn && yx("discover") && YumixDeck.Card.DISCOVER !in deckHidden) {
                            st.item("discover_bar") { DiscoverBar(Discover.section, onPick = { Discover.section = it }) }
                            Discover.shelves(Discover.section, deckHidden).forEach { sh ->
                                st.item("discover_${Discover.section.name}_${sh.key}", contentType = "discover") {
                                    DiscoverShelf(sh, discoverSeeds, onOpen = openInfo)
                                }
                            }
                        }
                        val saved = bookmarks.filter { b -> providers.any { it.name == b.api } }.distinctBy { it.api + "|" + it.url }
                        // F-09: My List holds listed titles; Favorites get their own shelf (a Favorite can be in both).
                        val mine = saved.filter { it.listed }
                        val favorites = saved.filter { it.favorite }
                        if (mine.isNotEmpty() && yx("mylist")) st.item("mylist") {
                            PosterShelf(tr(R.string.my_list, "My List"), null, mine.map { it.toItem() }, horizontal = false, onClick = { onOpenTitle(it) }, onSeeAll = onOpenLibrary)
                        }
                        if (favorites.isNotEmpty() && yx("favorites")) st.item("favorites") {
                            PosterShelf(tr(R.string.favorites, "Favorites"), null, favorites.map { it.toItem() }, horizontal = false, onClick = { onOpenTitle(it) }, onSeeAll = onOpenLibrary)
                        }
                        if (yx("shelves")) groups.forEach { g ->
                            // Round 2, order 4: no "extension name + View" header between sections; the
                            // shelf's small subtitle says which extension it is from.
                            g.rows.forEachIndexed { i, row ->
                                st.item("grp_${g.name}_${i}_${row.title}", contentType = "shelf") {
                                    PosterShelf(
                                        row.title, subtitle = g.name, items = row.items, horizontal = row.horizontal,
                                        onClick = openInfo, onSeeAll = if (row.pageData != null) ({ onOpenRow(row) }) else ({ selected = g.name }),
                                    )
                                }
                            }
                        }
                        if (onPlayYouTube != null) {
                            if (ytVideos.isNotEmpty() && yx("youtube")) st.item("yumix_youtube") { YumixYouTubeRow(ytVideos, music = false, onPlay = onPlayYouTube, onSeeAll = onOpenYouTube) }
                            if (ytSongs.isNotEmpty() && yx("ytmusic")) st.item("yumix_ytmusic") { YumixYouTubeRow(ytSongs, music = true, onPlay = onPlayYouTube, onSeeAll = onOpenYtMusic) }
                        }
                        if (groupsDone && exploreSnap.isNotEmpty() && yx("explore")) {
                            st.item("explore_h") {
                                dev.asfakul.yumeiro.ui.components.YuSection("探索", "More to explore", "From all ${ready.size} sources", modifier = Modifier.padding(horizontal = 16.dp).testTag("online_explore"))
                            }
                            st.items(exploreRows, key = { r -> "ex_" + r.first().first.key }, contentType = { r -> if (r.first().second) "wide" else "tall" }) { r ->
                                val wide = r.first().second
                                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).testTag("explore_grid_row"), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    r.forEach { (item, _) -> dev.asfakul.yumeiro.ui.feed.FeedSlot("ex_" + r.first().first.key) { PosterCard(item, onClick = { openInfo(item) }, horizontal = wide, modifier = Modifier.weight(1f)) } }
                                    repeat((if (wide) 2 else 3) - r.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                            if (exploreBusy || exploreLimit < exploreSnap.size) st.item("explore_more") { PosterGridSkeleton(1) }
                            else if (!exploreMore) st.item("explore_end") {
                                Text(stringResource(R.string.youve_reached_the_end_pull_down), color = TextTertiary, fontSize = 12.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(24.dp))
                            }
                        }
                        if (loadingNames.isNotEmpty()) st.item("feed_loading") {
                            Column { SectionHeader(trPlural(R.plurals.loading_more_extensions, loadingNames.size, "Loading %1\$d more extension…", "Loading %1\$d more extensions…", loadingNames.size)); PosterGridSkeleton() }
                        }
                        val failed = mixProviders.filter { homes[it.name] is ProviderHome.Failed }
                        if (failed.isNotEmpty()) st.item("feed_failed") {
                            ProviderProblem(
                                if (failed.size == 1) failed[0].name else "${failed.size} extensions didn't load",
                                failed.joinToString(" · ") { it.name }.take(160),
                            ) { scope.launch { supervisorScope { failed.forEach { api -> launch { loadOne(api, true) } } } } }
                        }
                        val unset = mixProviders.filter { homes[it.name] is ProviderHome.NeedsSetup }
                        if (unset.isNotEmpty()) st.item("feed_needs_setup") {
                            ProviderSetup(dev.asfakul.yumeiro.online.ExtensionSetup.message(unset.map { it.name })) {
                                val first = unset.first()
                                if (!dev.asfakul.yumeiro.online.ExtensionSetup.open(context, first)) onOpenExtensions()
                            }
                        }
                        val searchOnly = providers.filter { !runCatching { it.hasMainPage }.getOrDefault(false) }
                        if (searchOnly.isNotEmpty()) st.item("search_only") {
                            SearchOnlyCard(YumixFeed.searchOnlyLabel(searchOnly.map { it.name }), onOpenSearch)
                        }
                        }
                    }
                    }
                } else {
                    val name: String = sel
                    val api = providers.firstOrNull { it.name == name }
                    val h = homes[name]
                    // B-32 (R19): the site works but this copy finds nothing → offer another repository's copy.
                    val nothingParsed = (h as? ProviderHome.Failed)?.fix?.kind == dev.asfakul.yumeiro.online.EmptyHome.Kind.NOTHING_PARSED
                    val marketState by dev.asfakul.yumeiro.online.ExtensionMarket.state.collectAsState()
                    LaunchedEffect(nothingParsed) {
                        if (nothingParsed && dev.asfakul.yumeiro.online.ExtensionMarket.catalog == null) dev.asfakul.yumeiro.online.ExtensionMarket.load(context)
                    }
                    val otherCopy = remember(nothingParsed, api, engine.installed, marketState) {
                        if (!nothingParsed || api == null) null
                        else ExtensionManager.extensionOf(api)?.let { mine ->
                            (marketState as? dev.asfakul.yumeiro.online.ExtensionMarket.State.Ready)?.catalog?.extensions
                                ?.let { dev.asfakul.yumeiro.online.OtherCopy.pick(mine, engine.installed, it) }
                        }
                    }
                    androidx.compose.foundation.layout.Box(Modifier.padding(bottom = bottomInset)) {
                    HuePage(
                        name = name, api = api, topPad = topInset,
                        rows = (h as? ProviderHome.Ready)?.rows,
                        loading = h == null || h is ProviderHome.Loading,
                        error = (h as? ProviderHome.Failed)?.message,
                        errorFix = (h as? ProviderHome.Failed)?.fix,
                        needsSetup = h is ProviderHome.NeedsSetup,
                        listState = listState,
                        // GROUP G1/G2: the name, the filter and "show all" are one header (no "Showing: name" strip above it).
                        strip = {},
                        onChangeFilter = { showFilter = true },
                        onClearFilter = { selected = null },
                        onSearch = onOpenSearch,
                        onRetry = { if (api != null) scope.launch { loadOne(api, true) } },
                        openItem = openItem, openInfo = openInfo,
                        otherCopy = otherCopy,
                        onOpenRow = onOpenRow,
                        onTryCopy = { copy ->
                            dev.asfakul.yumeiro.online.ExtensionJobs.launch {
                                runCatching { ExtensionManager.install(context, copy) }
                                    .onSuccess { inst ->
                                        dev.asfakul.yumeiro.online.OnlineRepository.clearCaches()
                                        val err = ExtensionManager.state.value.info(inst.key).error
                                        // PIN-2 names the second copy "Name · Repo"; switch the page to it.
                                        val base = name.substringBefore(" · ")
                                        val next = ExtensionManager.providers().firstOrNull { p ->
                                            p.name != name && p.name.startsWith(base) && ExtensionManager.extensionOf(p)?.key == inst.key
                                        }
                                        when {
                                            err != null -> dev.asfakul.yumeiro.ui.components.AppMessages.error(context, "${inst.name} v${inst.version} installed but couldn't start: $err")
                                            next != null -> { selected = next.name; dev.asfakul.yumeiro.ui.components.AppMessages.success(context, tr(R.string.showing_v, "Showing %1\$s (v%2\$s)", next.name, inst.version)) }
                                            else -> dev.asfakul.yumeiro.ui.components.AppMessages.success(context, "${inst.name} v${inst.version} from ${inst.repoName} installed")
                                        }
                                    }
                                    .onFailure { if (it !is dev.asfakul.yumeiro.online.ExtensionReview.Declined && !dev.asfakul.yumeiro.online.ExtensionJobs.isCancel(it)) dev.asfakul.yumeiro.ui.components.AppMessages.error(context, dev.asfakul.yumeiro.online.OnlineErrors.friendly(it)) }
                            }
                        },
                    )
                    }
                }
                }
                }
            }
        }
        }
    }
}

@Composable
private fun ProviderProblem(name: String, message: String, onRetry: (() -> Unit)?) {
    Surface(shape = yuRound(18), color = GlassFill, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).testTag("online_provider_error")) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.CloudOff, null, tint = WarnColor, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(name, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(message, color = TextSecondary, fontSize = 12.sp)
            }
            if (onRetry != null) TextButton(onClick = onRetry) { Text(stringResource(R.string.retry), color = SpotifyGreen) }
        }
    }
}

@Composable
private fun ProviderSetup(message: String, onSetUp: () -> Unit) {
    Surface(shape = yuRound(18), color = GlassFill, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).testTag("online_provider_setup")) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Settings, null, tint = SpotifyGreen, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Text(message, color = TextSecondary, fontSize = 13.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = onSetUp) { Text(stringResource(R.string.set_up), color = SpotifyGreen) }
        }
    }
}

@Composable
private fun SearchOnlyCard(name: String, onSearch: () -> Unit) {
    Surface(shape = yuRound(18), color = GlassFill, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) { Icon(Icons.Default.Search, null, tint = SpotifyGreen) }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(name, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(stringResource(R.string.search_only_source_find_titles_with), color = TextSecondary, fontSize = 12.sp)
            }
            TextButton(onClick = onSearch) { Text(stringResource(R.string.search), color = SpotifyGreen) }
        }
    }
}

/** Where the Videos tab gets its videos from. */
enum class VideoSource(val label: String, val tag: String) {
    ONLINE(tr(R.string.yumix, "Yumix"), "online"), YOUTUBE("YouTube", "youtube"), DEVICE(tr(R.string.device, "Device"), "device"), LIVE(tr(R.string.live_tv, "Live TV"), "live");

    companion object {
        /** Yumix when a network is up, device videos when offline. */
        fun defaultFor(online: Boolean): VideoSource = if (online) ONLINE else DEVICE
    }
}

/** The Videos source menu: Yumix · YouTube · Device · Live TV, each with its live status. */
fun videoSourceOptions(extensionCount: Int, deviceCount: Int, online: Boolean): List<dev.asfakul.yumeiro.ui.components.SourceOption> =
    VideoSource.entries.map { v ->
        when (v) {
            VideoSource.ONLINE -> dev.asfakul.yumeiro.ui.components.SourceOption(
                v.tag, tr(R.string.yumix, "Yumix"), tr(R.string.anime_movies_and_shows_from_your, "Anime, movies and shows from your extensions"),
                when { extensionCount == 0 -> tr(R.string.add_sources, "Add sources"); !online -> tr(R.string.needs_internet, "Needs internet"); else -> "$extensionCount sources" },
                dev.asfakul.yumeiro.ui.components.YumixLogo.Icon, "video_source_" + v.tag, attention = extensionCount == 0 || !online,
            )
            VideoSource.YOUTUBE -> dev.asfakul.yumeiro.ui.components.SourceOption(
                v.tag, "YouTube", tr(R.string.watch_youtube_without_signing_in, "Watch YouTube without signing in"),
                if (online) tr(R.string.no_login, "No login") else tr(R.string.needs_internet, "Needs internet"), Icons.Default.SmartDisplay, "video_source_" + v.tag, attention = !online,
            )
            VideoSource.DEVICE -> dev.asfakul.yumeiro.ui.components.SourceOption(
                v.tag, tr(R.string.device, "Device"), tr(R.string.videos_and_folders_on_this_phone, "Videos and folders on this phone"),
                if (deviceCount == 1) "1 file" else "$deviceCount files", Icons.Default.VideoLibrary, "video_source_" + v.tag,
            )
            VideoSource.LIVE -> dev.asfakul.yumeiro.ui.components.SourceOption(
                v.tag, tr(R.string.live_tv, "Live TV"), tr(R.string.iptv_channels_from_m3u_playlists, "IPTV channels from M3U playlists"),
                if (online) tr(R.string.iptv_m3u, "IPTV · M3U") else tr(R.string.needs_internet, "Needs internet"), Icons.Default.LiveTv, "video_source_" + v.tag, attention = !online,
            )
        }
    }

@Composable
internal fun UpcomingEntryCard(onClick: () -> Unit) {
    androidx.compose.foundation.layout.Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(yuRound(16))
            .background(dev.asfakul.yumeiro.ui.theme.GlassFill).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag("online_upcoming_entry"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        dev.asfakul.yumeiro.ui.components.Icon(androidx.compose.material.icons.Icons.Default.DateRange, null, tint = dev.asfakul.yumeiro.ui.theme.SpotifyGreen)
        androidx.compose.foundation.layout.Spacer(Modifier.width(12.dp))
        androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.upcoming), color = dev.asfakul.yumeiro.ui.theme.TextPrimary, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, fontSize = 15.sp)
            Text(stringResource(R.string.movies_series_and_anime_in_the), color = dev.asfakul.yumeiro.ui.theme.TextSecondary, fontSize = 12.sp, maxLines = 1)
        }
        dev.asfakul.yumeiro.ui.components.Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = dev.asfakul.yumeiro.ui.theme.TextTertiary)
    }
}

/** GROUP G2: the extension picked in "Show videos from" (null = all), read by the top bar. */
object YumixPick {
    val selected = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
}

/**
 * r31 corrections item 15: Yumix tapped again while its feed is on screen goes back to the very top.
 * A far list first jumps close to the top, then glides the rest (a long glide reads as lag).
 */
@Composable
private fun YumixScrollTop(listState: androidx.compose.foundation.lazy.LazyListState) {
    LaunchedEffect(listState) {
        val seen = YumixHeader.topAsks.value
        YumixHeader.topAsks.collect { n ->
            if (n == seen) return@collect
            runCatching {
                if (listState.firstVisibleItemIndex > 6) listState.scrollToItem(3)
                listState.animateScrollToItem(0)
            }
            // Device run 46901085745: a heavy row composing mid-animation can leave the list short of the top
            // (the header then stays hidden); finish with a snap so a re-tap always lands at the very top.
            if (listState.firstVisibleItemIndex != 0 || listState.firstVisibleItemScrollOffset != 0) runCatching { listState.scrollToItem(0) }
        }
    }
}

/**
 * r31 §3 (C2a) + corrections item 1: drives [YumixHeader.hidden] from the feed list: hidden once it
 * scrolls down, back only at the very top. Reads scroll state in a snapshotFlow, so the
 * page itself never recomposes for it.
 */
@Composable
internal fun YumixHeaderFollows(listState: androidx.compose.foundation.lazy.LazyListState) {
    LaunchedEffect(listState) {
        var last = listState.firstVisibleItemIndex.toLong() shl 32 or listState.firstVisibleItemScrollOffset.toLong()
        androidx.compose.runtime.snapshotFlow {
            Triple(listState.isScrollInProgress, listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
        }.collect { (scrolling, index, offset) ->
            val pos = index.toLong() shl 32 or offset.toLong()
            val next = YumixHeader.nextHidden(scrolling, movedDown = pos > last, atTop = index == 0 && offset == 0, wasHidden = YumixHeader.hidden.value)
            last = pos
            val away = !(index == 0 && offset == 0)
            if (away != YumixHeader.scrolled.value) YumixHeader.scrolled.value = away
            if (next != YumixHeader.hidden.value) YumixHeader.hidden.value = next
        }
    }
    androidx.compose.runtime.DisposableEffect(listState) { onDispose { YumixHeader.reset() } }
}

/**
 * r31 §3: the frame of the Yumix feed. Under the floating header the category chips float with it
 * (they leave and come back together) and the list starts at the top of the screen, so the banner
 * runs under the status bar; [content] gets the height they cover. Without the floating header
 * (TV, other sources) the chips keep their bar that slides away on scroll.
 */
@Composable
private fun YumixFeedFrame(
    floating: Boolean,
    topInset: androidx.compose.ui.unit.Dp,
    showKey: Any?,
    chips: @Composable () -> Unit,
    content: @Composable (overlayTop: androidx.compose.ui.unit.Dp) -> Unit,
) {
    if (!floating) {
        dev.asfakul.yumeiro.ui.components.HideOnScrollColumn(state = YumixHeader.chipBar, showKey = showKey, header = chips) { content(0.dp) }
        return
    }
    val density = androidx.compose.ui.platform.LocalDensity.current
    var chipsPx by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val hidden by YumixHeader.hidden.collectAsState()
    val scrolled by YumixHeader.scrolled.collectAsState()
    LaunchedEffect(showKey) { YumixHeader.hidden.value = false }
    val reduced = dev.asfakul.yumeiro.ui.components.reducedMotion()
    // Same motion as the header in MTPlayerApp, so the two move as one.
    val away by androidx.compose.animation.core.animateFloatAsState(
        if (hidden) 1f else 0f,
        androidx.compose.animation.core.tween(if (reduced) 0 else if (hidden) 160 else 220, easing = dev.asfakul.yumeiro.ui.components.YuMotion.Standard),
        label = "yumix_chips")
    val solid by androidx.compose.animation.core.animateFloatAsState(
        if (scrolled) 1f else 0f,
        androidx.compose.animation.core.tween(if (reduced) 0 else 240, easing = dev.asfakul.yumeiro.ui.components.YuMotion.Standard),
        label = "yumix_chips_scrim")
    val bg = dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current.background
    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
        content(topInset + with(density) { chipsPx.toDp() })
        androidx.compose.foundation.layout.Column(
            Modifier.fillMaxWidth().padding(top = topInset)
                .onSizeChanged { if (chipsPx != it.height) chipsPx = it.height }
                .graphicsLayer { translationY = -away * (size.height + topInset.toPx()); alpha = 1f - away }
                .drawBehind {
                    drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(
                        0f to bg.copy(alpha = solid),
                        0.7f to bg.copy(alpha = 0.94f * solid),
                        1f to bg.copy(alpha = 0f)))
                }
                .testTag("hide_on_scroll_header"),
        ) {
            chips()
            Spacer(Modifier.height(10.dp))
        }
    }
}

/** Items 58/59: one discovery row without Not interested titles, Interested / More like this first (pure). */
internal fun interestFilter(s: dev.asfakul.yumeiro.intel.Interest.Snapshot, items: List<OnlineItem>): List<OnlineItem> =
    dev.asfakul.yumeiro.intel.Interest.discovery(s, { it.interestKind() }, { dev.asfakul.yumeiro.intel.TasteRefs.onlineKey(it.api, it.url) }, items)

/** Item 59-B: an extension's rows, each filtered ([interestFilter]); rows marked Show more first, Show less last. */
internal fun interestRows(s: dev.asfakul.yumeiro.intel.Interest.Snapshot, rows: List<dev.asfakul.yumeiro.online.OnlineRow>): List<dev.asfakul.yumeiro.online.OnlineRow> {
    val kept = rows.map { r -> r.copy(items = interestFilter(s, r.items)) }
    if (s.weights.isEmpty()) return kept
    return kept.withIndex().sortedWith(compareByDescending<IndexedValue<dev.asfakul.yumeiro.online.OnlineRow>> { (_, r) ->
        r.items.firstOrNull()?.let { s.lean(it.interestKind(), r.title) } ?: 0
    }.thenBy { it.index }).map { it.value }
}
