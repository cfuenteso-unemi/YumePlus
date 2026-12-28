package dev.asfakul.yumeiro.ui.screens.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.network.NetworkClient
import dev.asfakul.yumeiro.tracking.RefractLists
import dev.asfakul.yumeiro.tracking.TrackerLists
import dev.asfakul.yumeiro.tracking.TrackerLists.Status
import dev.asfakul.yumeiro.ui.components.StateMessage
import dev.asfakul.yumeiro.ui.components.SubPageHeader
import dev.asfakul.yumeiro.ui.components.YumeIconButton
import dev.asfakul.yumeiro.ui.screens.settings.SelectChip
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.yuRound
import dev.asfakul.yumeiro.l10n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * r33 item 23: Library › Tracking. The lists of every signed-in tracker (AniList, MyAnimeList, Simkl, Trakt,
 * Kitsu) — one tab per account, Anime/Manga where the tracker keeps both, status chips with counts and a poster
 * grid with progress. A tap searches the title (Yumix for anime/films, the Manga page for manga). Not signed in:
 * one message and a button to Settings › Tracking.
 * r61 (message 16): Refract shows Library (by status), Watchlist and the member's custom Lists.
 */
@Composable
fun TrackedListsScreen(onBack: () -> Unit, onOpenSettings: () -> Unit, onOpenTitle: (TrackerLists.Entry) -> Unit) {
    val context = LocalContext.current
    val services = remember { TrackerLists.signedIn() }
    var serviceIx by rememberSaveable { mutableIntStateOf(0) }
    var manga by rememberSaveable { mutableStateOf(false) }
    var status by rememberSaveable { mutableStateOf(Status.CURRENT) }
    var reload by remember { mutableIntStateOf(0) }
    val service = services.getOrNull(serviceIx)
    var entries by remember { mutableStateOf<List<TrackerLists.Entry>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var scope by remember { mutableStateOf<String?>(null) }
    var view by rememberSaveable { mutableStateOf(RefractLists.View.LIBRARY) }
    var userLists by remember { mutableStateOf<List<RefractLists.UserList>?>(null) }
    var listId by rememberSaveable { mutableStateOf<String?>(null) }
    val refractView = if (service == TrackerLists.Service.REFRACT) view else RefractLists.View.LIBRARY

    LaunchedEffect(service, manga, reload, refractView, listId) {
        if (service == null) return@LaunchedEffect
        val m = manga && service.manga
        failed = false
        scope = null
        if (reload > 0) RefractLists.forget()
        entries = if (reload == 0 && refractView == RefractLists.View.LIBRARY) TrackerLists.cached(service, m) else null
        if (entries != null) return@LaunchedEffect
        val r = withContext(Dispatchers.IO) {
            runCatching {
                val client = NetworkClient.get(context)
                when (refractView) {
                    RefractLists.View.LIBRARY -> TrackerLists.load(context, client, service, m)
                    RefractLists.View.WATCHLIST -> RefractLists.watchlist(client)
                    RefractLists.View.LISTS -> {
                        val ls = userLists ?: RefractLists.lists(client).also { userLists = it }
                        val id = listId?.takeIf { x -> ls.any { it.id == x } } ?: ls.firstOrNull { !it.smart }?.id
                        if (id != null && id != listId) listId = id
                        id?.let { RefractLists.listItems(client, it) }.orEmpty()
                    }
                }
            }
        }
        r.onSuccess { entries = it }.onFailure { failed = true; scope = (it as? RefractLists.ScopeMissing)?.scope }
    }

    Column(Modifier.fillMaxSize().testTag("tracked_lists_screen")) {
        SubPageHeader(title = tr(R.string.tracking, "Tracking"), onBack = onBack, subtitle = tr(R.string.tl_subtitle, "Your lists from your trackers")) {
            if (service != null) YumeIconButton(Icons.Default.Refresh, tr(R.string.refresh, "Refresh"), onClick = { reload++ }, modifier = Modifier.testTag("tracked_refresh"))
        }
        if (service == null) {
            StateMessage(
                Icons.Default.Sync, tr(R.string.tracking, "Tracking"),
                tr(R.string.tl_sign_in_message, "Sign in to AniList, MyAnimeList, Simkl, Trakt, Kitsu or Refract to see your lists here."),
                primary = tr(R.string.tl_open_settings, "Tracking settings") to onOpenSettings, testTag = "tracked_sign_in",
            )
            return@Column
        }
        val chipRow = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp)
        if (services.size > 1) Row(chipRow, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            services.forEachIndexed { i, s -> SelectChip(s.label, i == serviceIx, "tracked_service_${s.name.lowercase()}") { serviceIx = i } }
        }
        if (service.manga) Row(chipRow, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SelectChip(tr(R.string.dw_kind_anime, "Anime"), !manga, "tracked_kind_anime") { manga = false }
            SelectChip(tr(R.string.manga, "Manga"), manga, "tracked_kind_manga") { manga = true }
        }
        if (service == TrackerLists.Service.REFRACT) RefractChips(view, { view = it }, userLists, listId) { listId = it }
        val list = entries
        val counts = remember(list) { list?.let(TrackerLists::counts).orEmpty() }
        if (refractView == RefractLists.View.LIBRARY) Row(chipRow, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(Status.CURRENT, Status.PLANNING, Status.COMPLETED, Status.PAUSED, Status.DROPPED).forEach { s ->
                val n = counts[s]
                SelectChip(statusLabel(s, manga && service.manga) + (n?.let { "  $it" } ?: ""), s == status, "tracked_status_${s.name.lowercase()}") { status = s }
            }
        }
        when {
            failed -> StateMessage(Icons.Default.ErrorOutline, tr(R.string.tl_error, "Couldn't load this list"),
                scope?.let { tr(R.string.rf_scope_missing, "Your Refract key can't do this. Make a new key in Refract with %1\$s, then add it in Settings › Tracking.", it) } ?: service.label,
                primary = tr(R.string.retry, "Retry") to { reload++ }, testTag = "tracked_error", suggestions = false)
            list == null -> dev.asfakul.yumeiro.ui.components.CoverGridSkeleton(Modifier.padding(16.dp))
            else -> {
                val shown = remember(list, status, refractView) { if (refractView == RefractLists.View.LIBRARY) TrackerLists.filter(list, status) else list }
                if (shown.isEmpty()) StateMessage(Icons.Default.Inbox, tr(R.string.tl_empty, "Nothing in this list yet"), null, testTag = "tracked_empty")
                else LazyVerticalGrid(
                    GridCells.Adaptive(108.dp), Modifier.fillMaxSize().testTag("tracked_grid"),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(shown, key = { it.service.name + it.id }) { e -> TrackedCard(e) { onOpenTitle(e) } }
                }
            }
        }
    }
}

/** Refract's Library / Watchlist / Lists chips, then the member's lists when Lists is open. */
@Composable
private fun RefractChips(
    view: RefractLists.View, onView: (RefractLists.View) -> Unit,
    lists: List<RefractLists.UserList>?, listId: String?, onList: (String) -> Unit,
) {
    val row = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp)
    Row(row, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SelectChip(tr(R.string.rf_library, "Library"), view == RefractLists.View.LIBRARY, "tracked_refract_library") { onView(RefractLists.View.LIBRARY) }
        SelectChip(tr(R.string.rf_watchlist, "Watchlist"), view == RefractLists.View.WATCHLIST, "tracked_refract_watchlist") { onView(RefractLists.View.WATCHLIST) }
        SelectChip(tr(R.string.rf_lists, "Lists"), view == RefractLists.View.LISTS, "tracked_refract_lists") { onView(RefractLists.View.LISTS) }
    }
    if (view == RefractLists.View.LISTS && !lists.isNullOrEmpty()) Row(row, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        lists.filter { !it.smart }.forEach { l -> SelectChip("${l.name}  ${l.count}", l.id == listId, "tracked_refract_list_${l.id}") { onList(l.id) } }
    }
}

@Composable
private fun statusLabel(s: Status, reading: Boolean): String = when (s) {
    Status.CURRENT, Status.REPEATING -> if (reading) tr(R.string.reading, "Reading") else tr(R.string.watching, "Watching")
    Status.PLANNING -> tr(R.string.tl_planning, "Planning")
    Status.COMPLETED -> tr(R.string.dt_completed, "Completed")
    Status.PAUSED -> tr(R.string.tl_paused, "Paused")
    Status.DROPPED -> tr(R.string.tl_dropped, "Dropped")
}

@Composable
private fun TrackedCard(e: TrackerLists.Entry, modifier: Modifier = Modifier, tag: String = "tracked_item", onClick: () -> Unit) {
    val p = LocalMtPalette.current
    Column(modifier.clip(yuRound(14)).clickable(onClickLabel = e.title, onClick = onClick).testTag(tag)) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.68f).clip(yuRound(14)).background(p.surfaceContainerHigh)) {
            if (e.poster != null) coil.compose.AsyncImage(model = e.poster, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else dev.asfakul.yumeiro.ui.components.LogoGlyph(dev.asfakul.yumeiro.ui.icons.HugeIcons.Image01, TextSecondary, 120.dp, Modifier.align(Alignment.Center), fraction = 0.32f)
            if (e.status == Status.REPEATING) Text(tr(R.string.tl_repeating, "Again"), color = p.onAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopStart).padding(6.dp).clip(yuRound(8)).background(p.accent).padding(horizontal = 6.dp, vertical = 2.dp))
            // 22-Dec item 5: the tracker's community score on the poster, like every other poster in the app.
            dev.asfakul.yumeiro.ui.components.ScoreBadge(e.score, Modifier.align(Alignment.TopEnd))
            val total = e.total
            if (e.progress > 0 || total != null) {
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))))
                    .padding(horizontal = 8.dp, vertical = 6.dp)) {
                    Text(if (total != null) "${e.progress} / $total" else "${e.progress}", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.testTag("tracked_progress"))
                }
                if (total != null) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth((e.progress.toFloat() / total).coerceIn(0f, 1f)).height(3.dp).background(p.accent))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(e.title, color = TextPrimary, fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp))
    }
}

/**
 * 22-Dec item 13: the tracking lists on the Library itself (Video tab, first row), no trip through Tools. The signed-in
 * services as chips (when more than one), the lists (Watching, Planning…) as chips, the list's posters in a row; See all
 * opens the full Tracking page. Owner 2026-12-23: with no tracker signed in, the row says so and opens the Trackers
 * page to connect one.
 */
internal fun androidx.compose.foundation.lazy.LazyListScope.trackingSection(
    onOpen: (TrackerLists.Entry) -> Unit,
    onSeeAll: () -> Unit,
    onConnect: () -> Unit,
) {
    item(key = "lib_tracking") {
        val context = LocalContext.current
        val services = remember { TrackerLists.signedIn() }
        if (services.isEmpty()) { NoTrackerRow(onConnect); return@item }
        var serviceIx by rememberSaveable { mutableIntStateOf(0) }
        var status by rememberSaveable { mutableStateOf(Status.CURRENT) }
        val service = services.getOrNull(serviceIx) ?: services.first()
        var entries by remember(service) { mutableStateOf(TrackerLists.cached(service, false)) }
        var failed by remember(service) { mutableStateOf(false) }
        LaunchedEffect(service) {
            if (entries != null) return@LaunchedEffect
            withContext(Dispatchers.IO) { runCatching { TrackerLists.load(context, NetworkClient.get(context), service, false) } }
                .onSuccess { entries = it }.onFailure { failed = true }
        }
        val list = entries
        val counts = remember(list) { list?.let(TrackerLists::counts).orEmpty() }
        val shown = remember(list, status) { list?.let { TrackerLists.filter(it, status) }.orEmpty() }
        Column(Modifier.fillMaxWidth().testTag("lib_tracking")) {
            LibrarySectionHeader(
                tr(R.string.tracking, "Tracking"), service.label,
                action = tr(R.string.see_all, "See all"), onAction = onSeeAll, testTag = "lib_tracking_all",
            )
            val chipRow = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp)
            if (services.size > 1) Row(chipRow, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                services.forEachIndexed { i, s -> SelectChip(s.label, s == service, "lib_tracking_service_${s.name.lowercase()}") { serviceIx = i } }
            }
            Row(chipRow, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(Status.CURRENT, Status.PLANNING, Status.COMPLETED, Status.PAUSED, Status.DROPPED).forEach { s ->
                    val n = counts[s]
                    SelectChip(statusLabel(s, false) + (n?.let { "  $it" } ?: ""), s == status, "lib_tracking_status_${s.name.lowercase()}") { status = s }
                }
            }
            when {
                failed -> Text(tr(R.string.tl_error, "Couldn't load this list"), color = TextSecondary, fontSize = 12.sp,
                    modifier = Modifier.padding(vertical = 8.dp).testTag("lib_tracking_error"))
                list == null -> dev.asfakul.yumeiro.ui.components.CoverRowSkeleton(count = 4, modifier = Modifier.testTag("lib_tracking_loading"))
                shown.isEmpty() -> Text(tr(R.string.tl_empty, "Nothing in this list yet"), color = TextSecondary, fontSize = 12.sp,
                    modifier = Modifier.padding(vertical = 8.dp).testTag("lib_tracking_empty"))
                else -> androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(top = 4.dp)) {
                    items(shown.size, key = { shown[it].service.name + shown[it].id }) { i ->
                        val e = shown[i]
                        TrackedCard(e, Modifier.width(112.dp), tag = "lib_tracking_item") { onOpen(e) }
                    }
                }
            }
        }
    }
}

/** 22-Dec item 13 (owner 2026-12-23): the Library's Tracking row with no tracker signed in: a note and the way to connect. */
@Composable
private fun NoTrackerRow(onConnect: () -> Unit) {
    Column(Modifier.fillMaxWidth().testTag("lib_tracking_none")) {
        LibrarySectionHeader(
            tr(R.string.tracking, "Tracking"), action = tr(R.string.lib_tracking_connect, "Connect"), onAction = onConnect,
            testTag = "lib_tracking_connect",
        )
        Text(tr(R.string.lib_tracking_none, "No tracker connected. Connect one to see your lists here."), color = TextSecondary,
            fontSize = 13.sp, modifier = Modifier.fillMaxWidth().clickable(onClick = onConnect).padding(vertical = 8.dp).testTag("lib_tracking_none_text"))
    }
}
