/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.online

import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.launch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.online.upcoming.TvmazeSchedule
import dev.asfakul.yumeiro.online.upcoming.UpcomingFilter
import dev.asfakul.yumeiro.online.upcoming.UpcomingQuery
import dev.asfakul.yumeiro.online.upcoming.Upcoming
import dev.asfakul.yumeiro.ui.components.SubPageHeader
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import dev.asfakul.yumeiro.ui.theme.yuRound

/** What a search started from another page should type in (consumed once by [OnlineSearchScreen]). */
internal object OnlineSearchPending {
    @Volatile var query: String? = null
    fun take(): String? = query.also { query = null }
}

/**
 * F-08 Upcoming: series episodes, movie releases, web series and anime, grouped by day in the phone's time zone.
 * Cached list first, refresh in the background when older than 6 h; offline keeps the cached list. Tapping a title
 * searches the user's own sources for it (Yumeiro does not stream from the calendars).
 *
 * R28 item 48 (owner: "the entire filter system is worst… make it wider, more detailed and advanced"): four
 * filter buttons (Category, Country, Date, More) over one [UpcomingQuery.Query]: type (series, web series, movies,
 * anime), several genres, release status, place (schedule country, film industry such as Tollywood or
 * Sandalwood, original language), streaming service and channel, sub / dub and "on my sources" (from what your
 * own sources list, [UpcomingSources]), a window of up to three months and the sort. A row of chips under the
 * buttons shows every filter that is on, each one removable. Industry / language / service / genre-in-a-place
 * ask Yumeiro Cloud for exactly that list (so the filter fetches, not only hides); every filter also runs on the
 * result. The choice is saved per profile.
 */
@Composable
fun UpcomingScreen(onBack: () -> Unit, onSearch: (String) -> Unit) {
    val context = LocalContext.current
    val sections = remember { dev.asfakul.yumeiro.FeatureFlags.on(context, dev.asfakul.yumeiro.FeatureFlags.Flag.UPCOMING_SECTIONS) }
    var kindName by rememberSaveable { mutableStateOf(Upcoming.Kind.SERIES.name) }
    var kindLoaded by rememberSaveable { mutableStateOf(!sections) }
    val kind = Upcoming.Kind.valueOf(kindName)
    // F-22: the last category is kept per profile (read and written off the main thread).
    // F-22-C: Series by country (TVmaze) and a genre filter; null = all countries (Simkl) / all genres.
    val byCountry = remember { dev.asfakul.yumeiro.FeatureFlags.on(context, dev.asfakul.yumeiro.FeatureFlags.Flag.F22_COUNTRY_GENRE) }
    var country by rememberSaveable { mutableStateOf<String?>(null) }
    // R28 item 48: everything else of the filter (genres, industry, language, status, audio, service, window, sort).
    var advText by rememberSaveable { mutableStateOf("") }
    val adv = remember(advText) { UpcomingQuery.decode(advText) ?: UpcomingQuery.Query() }
    fun edit(f: (UpcomingQuery.Query) -> UpcomingQuery.Query) { advText = UpcomingQuery.encode(f(adv)) }
    LaunchedEffect(Unit) {
        if (!kindLoaded) {
            withContext(Dispatchers.IO) {
                val k = UpcomingPrefs.kind(context)
                val c = if (byCountry) UpcomingPrefs.country(context) else null
                val g = if (byCountry) UpcomingPrefs.genre(context) else null
                val q = if (byCountry) UpcomingPrefs.query(context) else null
                listOf(k, c, g, q)
            }.let { (k, c, g, q) ->
                (k as? Upcoming.Kind)?.let { kindName = it.name }; country = c as? String
                val saved = (q as? UpcomingQuery.Query) ?: UpcomingQuery.Query()
                val genres = saved.genres.ifEmpty { setOfNotNull(g as? String) }
                advText = UpcomingQuery.encode(saved.copy(genres = genres))
            }
            kindLoaded = true
        }
    }
    LaunchedEffect(kindName, country, advText, kindLoaded) {
        if (sections && kindLoaded) withContext(Dispatchers.IO) {
            UpcomingPrefs.setKind(context, kind)
            if (byCountry) {
                UpcomingPrefs.setCountry(context, country); UpcomingPrefs.setGenre(context, adv.genres.firstOrNull())
                UpcomingPrefs.setQuery(context, adv)
            }
        }
    }
    val web = adv.type == UpcomingQuery.Type.WEB && kind == Upcoming.Kind.SERIES
    val type = when {
        web -> UpcomingQuery.Type.WEB
        kind == Upcoming.Kind.MOVIES -> UpcomingQuery.Type.MOVIES
        kind == Upcoming.Kind.ANIME -> UpcomingQuery.Type.ANIME
        else -> UpcomingQuery.Type.SERIES
    }
    val full = adv.copy(type = type, country = country, text = "", day = null)
    // H-9a (owner item 9): Movies have a country too (Wikidata); "Streaming" is a series-only schedule.
    val movieCountry = kind == Upcoming.Kind.MOVIES && country != TvmazeSchedule.STREAMING
    val placeOn = byCountry && (kind == Upcoming.Kind.SERIES || movieCountry)
    val source: String? = dev.asfakul.yumeiro.online.upcoming.UpcomingHub.sourceFor(byCountry, web, placeOn, full.origin, country)
    val hubOn = remember { dev.asfakul.yumeiro.sources.hub.HubDiscover.available() }
    val hubQuery = if (byCountry && hubOn && !web && UpcomingQuery.wantsQuery(full)) UpcomingQuery.hubQuery(full) else null
    val loadKey = "${kind.name}|$source|${hubQuery?.let(UpcomingQuery::hubKey)}"
    val zone = remember { ZoneId.systemDefault() }
    val today = remember { LocalDate.now(zone) }
    // r48 item 28: your release reminders (per profile; read off the main thread) and a one-minute tick for countdowns.
    val reminders by dev.asfakul.yumeiro.online.upcoming.ReleaseReminders.all.collectAsState()
    var nowTick by remember { mutableStateOf(java.time.Instant.now()) }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { dev.asfakul.yumeiro.online.upcoming.ReleaseReminders.load(context) }
        while (true) { kotlinx.coroutines.delay(60_000); nowTick = java.time.Instant.now() }
    }
    val bellScope = androidx.compose.runtime.rememberCoroutineScope()
    fun bell(e: Upcoming.Entry) {
        bellScope.launch {
            val on = withContext(Dispatchers.IO) { dev.asfakul.yumeiro.online.upcoming.ReleaseReminders.toggle(context, e, kind) }
            if (on) {
                val allowed = dev.asfakul.yumeiro.notify.AppNotifier.systemAllowed(context)
                dev.asfakul.yumeiro.ui.components.AppMessages.show(context,
                    if (allowed) tr(R.string.rr_added, "You'll get a notification when %1\$s is out", e.title)
                    else tr(R.string.rr_notifications_off, "Reminder saved, but notifications are off for YumePlus. Turn them on in Settings → Notifications."))
            }
        }
    }
    var list by remember(loadKey) { mutableStateOf<List<Upcoming.Entry>?>(null) }
    var failed by remember(loadKey) { mutableStateOf(false) }
    var loading by remember(loadKey) { mutableStateOf(true) }
    var retry by remember { mutableStateOf(0) }
    // B14: where the shown list came from (credit line and empty-state text follow it).
    var from by remember(loadKey) { mutableStateOf<dev.asfakul.yumeiro.online.upcoming.UpcomingHub.From?>(null) }
    LaunchedEffect(loadKey, retry, kindLoaded) {
        if (!kindLoaded) return@LaunchedEffect
        loading = true; failed = false
        // R28 item 48: the whole query on Yumeiro Cloud first; the usual per-place plan stays behind it.
        if (hubQuery != null) {
            val cachedQ = withContext(Dispatchers.IO) { dev.asfakul.yumeiro.online.upcoming.UpcomingHub.cachedQuery(context, hubQuery, today) }
            if (cachedQ != null) { list = cachedQ; from = dev.asfakul.yumeiro.online.upcoming.UpcomingHub.From.HUB }
            val fresh = cachedQ != null && retry == 0 && withContext(Dispatchers.IO) { dev.asfakul.yumeiro.online.upcoming.UpcomingHub.isFreshQuery(context, hubQuery) }
            if (fresh) { loading = false; return@LaunchedEffect }
            val r = withContext(Dispatchers.IO) {
                runCatching { dev.asfakul.yumeiro.online.upcoming.UpcomingHub.refreshQuery(context, hubQuery, today) }
                    .onFailure { android.util.Log.i("YuUpcoming", "R28Q ${loadKey}: ${it.javaClass.simpleName}") }.getOrNull()
            }
            android.util.Log.i("YuUpcoming", "R28Q $loadKey -> ${r?.size ?: "failed"}")
            if (r != null && r.isNotEmpty()) { list = r; from = dev.asfakul.yumeiro.online.upcoming.UpcomingHub.From.HUB; loading = false; return@LaunchedEffect }
            if (cachedQ != null && cachedQ.isNotEmpty()) { failed = r == null; loading = false; return@LaunchedEffect }
        }
        val plan = dev.asfakul.yumeiro.online.upcoming.UpcomingHub.planFor(kind, web, source, hubOn)
        // Cached first (the first source in the plan that has a cache), then fresh when stale.
        val cached = withContext(Dispatchers.IO) { plan.firstNotNullOfOrNull { f -> upcomingCached(context, f, kind, source, today)?.takeIf { it.isNotEmpty() || f == plan.last() }?.let { f to it } } }
        if (cached != null) { list = cached.second; from = cached.first }
        val stale = cached == null || retry > 0 || !withContext(Dispatchers.IO) { upcomingFresh(context, cached.first, kind, source) }
        if (stale) {
            // B14: a source that fails or has nothing hands over to the next one; the last one's answer stands.
            var got: Pair<dev.asfakul.yumeiro.online.upcoming.UpcomingHub.From, List<Upcoming.Entry>>? = null
            for (f in plan) {
                val r = withContext(Dispatchers.IO) {
                    runCatching { upcomingRefresh(context, f, kind, source, today, zone) }
                        .onFailure { android.util.Log.i("YuUpcoming", "${kind.name} ${source ?: "all"} ${f.name}: ${it.javaClass.simpleName}") }.getOrNull()
                }
                android.util.Log.i("YuUpcoming", "B14 ${kind.name} ${source ?: "all"} ${f.name} -> ${r?.size ?: "failed"}")
                if (r != null && (r.isNotEmpty() || got == null)) got = f to r
                if (r != null && r.isNotEmpty()) break
            }
            if (got != null) { list = got.second; from = got.first } else failed = true
        }
        loading = false
    }
    // R28 item 48: what your own sources list (saved home pages only, no network): sub / dub, "on my sources" and
    // the rows extensions call "Upcoming" / "Coming soon".
    val sourcesIndex by androidx.compose.runtime.produceState<dev.asfakul.yumeiro.online.upcoming.UpcomingSources.Index?>(null) {
        value = withContext(Dispatchers.IO) { runCatching { dev.asfakul.yumeiro.online.upcoming.UpcomingSources.collect() }.getOrNull() }
    }
    val annotated = remember(list, sourcesIndex) { sourcesIndex?.let { dev.asfakul.yumeiro.online.upcoming.UpcomingSources.annotate(list.orEmpty(), it) } ?: list.orEmpty() }
    // OWN-16: search and filters built from the loaded list (genres, channel countries, days), behind a filter icon.
    var query by rememberSaveable { mutableStateOf("") }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var channel by rememberSaveable { mutableStateOf<String?>(null) }
    var dayText by rememberSaveable { mutableStateOf<String?>(null) }
    var sheet by rememberSaveable { mutableStateOf<String?>(null) }
    val options = remember(annotated) { UpcomingFilter.options(annotated) }
    val more = remember(annotated, type, from) { UpcomingQuery.options(annotated, type, hubOn = from == dev.asfakul.yumeiro.online.upcoming.UpcomingHub.From.HUB || hubQuery != null) }
    val choice = UpcomingFilter.Choice(query, null, channel, dayText?.let { runCatching { LocalDate.parse(it) }.getOrNull() })
    // A genre the list (or the server, for a hub list) can't have is not applied (and shows as off).
    val genres = adv.genres.filter { g -> more.genres.any { it.equals(g, ignoreCase = true) } }.toSet()
    val applied = full.copy(genres = genres, network = adv.network?.takeIf { n -> more.networks.any { it.equals(n, true) } },
        // The place was asked for already (schedule / hub); entries are only checked for language and industry.
        country = null)
    val shown = remember(annotated, choice, applied) { UpcomingQuery.apply(UpcomingFilter.apply(annotated, choice), applied, today) }
    // r48 item 28: titles you follow (My List, bell on) that this calendar lists get their reminder on their own.
    LaunchedEffect(list, kind) {
        val l = list ?: return@LaunchedEffect
        withContext(Dispatchers.IO) { runCatching { dev.asfakul.yumeiro.online.upcoming.ReleaseReminders.autoFromShown(context, kind, l, today) } }
    }
    val days: List<Pair<LocalDate?, List<Upcoming.Entry>>> = remember(shown, adv.sort) { if (adv.sort == UpcomingQuery.Sort.DATE) shown.groupBy { it.day }.toList() else listOf<Pair<LocalDate?, List<Upcoming.Entry>>>(null to shown).filter { it.second.isNotEmpty() } }
    val scheduleCountries = remember(options) {
        UpcomingFilter.scheduleCountries(java.util.Locale.getDefault().country, TvmazeSchedule.COUNTRIES, options.countries, TvmazeSchedule.STREAMING)
    }.let { all -> if (kind == Upcoming.Kind.MOVIES || web) all.filter { it != TvmazeSchedule.STREAMING } else all }
    val windowLabel = when (from) {
        dev.asfakul.yumeiro.online.upcoming.UpcomingHub.From.TVMAZE, dev.asfakul.yumeiro.online.upcoming.UpcomingHub.From.WIKIDATA -> tr(R.string.up_next_two_weeks, "Next two weeks")
        dev.asfakul.yumeiro.online.upcoming.UpcomingHub.From.HUB -> if (adv.window.days > 60) tr(R.string.up_next_two_months, "Next two months") else adv.window.label
        else -> adv.window.label
    }
    Column(Modifier.fillMaxSize().testTag("upcoming_screen")) {
        SubPageHeader(title = tr(R.string.upcoming, "Upcoming"), subtitle = "$windowLabel · ${type.label}", onBack = onBack) {
            // GROUP C catch-all: search is an icon; the field opens under the header only when asked for.
            dev.asfakul.yumeiro.ui.components.SearchIconButton(searchOpen || query.isNotEmpty(), {
                if (searchOpen || query.isNotEmpty()) { searchOpen = false; query = "" } else searchOpen = true
            }, "upcoming_search_open", tr(R.string.search_upcoming, "Search upcoming"))
        }
        // UP-FILTER-1 (owner list R21, item 16B) + R28 item 48: search, then four filter buttons that open their own
        // sheets. Every choice comes from what is loaded, the platform's lists (countries, languages, industries,
        // genres, services) or what your sources say; a button shows what is on.
        dev.asfakul.yumeiro.ui.components.HeaderSearchField(searchOpen || query.isNotEmpty(), query, { query = it }, tr(R.string.search_in_the_next_two_weeks, "Search %1\$s in the next two weeks", type.label.lowercase()), "upcoming_search")
        val v = UpcomingFilter.valid(choice, options)
        val ind = UpcomingQuery.industry(adv.industry)
        val placeLabel = when {
            ind != null -> ind.name
            placeOn && country != null -> UpcomingCountries.label(country!!)
            web && country != null -> UpcomingCountries.label(country!!)
            v.country != null -> UpcomingCountries.label(v.country)
            adv.lang != null -> UpcomingQuery.languageName(adv.lang)
            else -> tr(R.string.all, "All")
        }
        val moreCount = listOf(adv.status != UpcomingQuery.Status.ANY, adv.audio != UpcomingQuery.Audio.ANY, applied.network != null,
            adv.provider != null, adv.onSources, adv.window != UpcomingQuery.Window.TWO_MONTHS, adv.sort != UpcomingQuery.Sort.DATE).count { it }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            UpcomingFilterButton(
                androidx.compose.material.icons.Icons.Default.Category, tr(R.string.category, "Category"),
                (listOf(type.label) + genres.sorted()).joinToString(" · "), on = genres.isNotEmpty() || web, tag = "upcoming_category_button", modifier = Modifier.weight(1f),
            ) { sheet = "category" }
            UpcomingFilterButton(
                androidx.compose.material.icons.Icons.Default.Public, tr(R.string.country, "Country"),
                placeLabel, on = ind != null || adv.lang != null || ((placeOn || web) && country != null) || v.country != null, tag = "upcoming_country_button", modifier = Modifier.weight(1f),
            ) { sheet = "country" }
            UpcomingFilterButton(
                androidx.compose.material.icons.Icons.Default.DateRange, tr(R.string.date, "Date"),
                v.day?.let { Upcoming.dayLabel(it, today) } ?: tr(R.string.any_day, "Any day"), on = v.day != null, tag = "upcoming_date_button", modifier = Modifier.weight(1f),
            ) { sheet = "date" }
            UpcomingFilterButton(
                androidx.compose.material.icons.Icons.Default.Tune, tr(R.string.more, "More"),
                if (moreCount > 0) tr(R.string.up_n_on, "%1\$d on", moreCount) else tr(R.string.all, "All"), on = moreCount > 0, tag = "upcoming_more_button", modifier = Modifier.weight(1f),
            ) { sheet = "more" }
        }
        // R28 item 48: every filter that is on, removable one by one.
        val active = buildList<Pair<String, Pair<String, () -> Unit>>> {
            if (web) add("web" to (UpcomingQuery.Type.WEB.label to { edit { it.copy(type = UpcomingQuery.Type.SERIES) } }))
            genres.sorted().forEach { g -> add("genre_${g.lowercase()}" to (g to { edit { it.copy(genres = it.genres.filterNot { x -> x.equals(g, true) }.toSet()) } })) }
            ind?.let { add("industry" to (it.name to { edit { q -> q.copy(industry = null) } })) }
            adv.lang?.let { add("lang" to (UpcomingQuery.languageName(it) to { edit { q -> q.copy(lang = null) } })) }
            if ((placeOn || web) && country != null && ind == null) add("country" to (UpcomingCountries.label(country!!) to { country = null }))
            v.country?.let { add("channel" to (UpcomingCountries.label(it) to { channel = null })) }
            v.day?.let { add("day" to (Upcoming.dayLabel(it, today) to { dayText = null })) }
            if (adv.status != UpcomingQuery.Status.ANY) add("status" to (adv.status.label to { edit { it.copy(status = UpcomingQuery.Status.ANY) } }))
            if (adv.audio != UpcomingQuery.Audio.ANY) add("audio" to (adv.audio.label to { edit { it.copy(audio = UpcomingQuery.Audio.ANY) } }))
            if (adv.provider != null) add("provider" to ((adv.providerName ?: "Service") to { edit { it.copy(provider = null, providerName = null) } }))
            applied.network?.let { add("network" to (it to { edit { q -> q.copy(network = null) } })) }
            if (adv.onSources) add("on_sources" to (tr(R.string.up_on_my_sources, "On my sources") to { edit { it.copy(onSources = false) } }))
            if (adv.window != UpcomingQuery.Window.TWO_MONTHS) add("window" to (adv.window.label to { edit { it.copy(window = UpcomingQuery.Window.TWO_MONTHS) } }))
            if (adv.sort != UpcomingQuery.Sort.DATE) add("sort" to (adv.sort.label to { edit { it.copy(sort = UpcomingQuery.Sort.DATE) } }))
        }
        if (active.isNotEmpty()) androidx.compose.foundation.lazy.LazyRow(
            Modifier.fillMaxWidth().testTag("upcoming_active"), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(active, key = { it.first }) { (key, pair) ->
                androidx.compose.material3.InputChip(
                    selected = true, onClick = pair.second, label = { Text(pair.first, fontSize = 12.sp, maxLines = 1) },
                    trailingIcon = { dev.asfakul.yumeiro.ui.components.Icon(androidx.compose.material.icons.Icons.Default.Close, tr(R.string.up_remove_filter, "Remove %1\$s", pair.first), Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("upcoming_active_$key"),
                )
            }
            if (active.size > 1) item("clear") {
                TextButton(onClick = {
                    advText = UpcomingQuery.encode(UpcomingQuery.Query()); channel = null; dayText = null; if (byCountry) country = null
                }, modifier = Modifier.testTag("upcoming_clear_all")) { Text(tr(R.string.clear_all, "Clear all"), color = SpotifyGreen, fontSize = 12.sp) }
            }
        }
        val close = { sheet = null }
        when (sheet) {
            "category" -> dev.asfakul.yumeiro.ui.components.FilterSheet(onDismiss = close, onReset = { edit { it.copy(genres = emptySet(), status = UpcomingQuery.Status.ANY) } }, resultCount = shown.size, tag = "upcoming_category_sheet") {
                dev.asfakul.yumeiro.ui.components.FilterGroup(tr(R.string.type, "Type")) {
                    Upcoming.Kind.entries.forEach { k ->
                        OnlineChip(k.label, k == kind && !web, { kindName = k.name; if (web) edit { it.copy(type = UpcomingQuery.Type.SERIES) } }, Modifier.testTag("upcoming_kind_${k.name.lowercase()}"))
                        // Web series (Netflix, Prime Video, Hotstar, Zee5…): TVmaze's web channel schedules, by country.
                        if (k == Upcoming.Kind.SERIES && byCountry) OnlineChip(UpcomingQuery.Type.WEB.label, web, {
                            kindName = Upcoming.Kind.SERIES.name; edit { it.copy(type = UpcomingQuery.Type.WEB) }
                            if (country == TvmazeSchedule.STREAMING) country = null
                        }, Modifier.testTag("upcoming_kind_web"))
                    }
                }
                if (more.genres.isNotEmpty()) dev.asfakul.yumeiro.ui.components.FilterGroup(tr(R.string.up_genres_all_must_match, "Genres (all must match)"), tag = "upcoming_genres") {
                    OnlineChip("All genres", genres.isEmpty(), { edit { it.copy(genres = emptySet()) } }, Modifier.testTag("upcoming_genre_all"))
                    more.genres.forEach { g ->
                        val on = genres.any { it.equals(g, ignoreCase = true) }
                        OnlineChip(g, on, { edit { q -> q.copy(genres = if (on) q.genres.filterNot { it.equals(g, true) }.toSet() else q.genres + g) } }, Modifier.testTag("upcoming_genre_${g.lowercase()}"))
                    }
                } else Text(stringResource(R.string.this_calendar_has_no_genres_country), color = TextSecondary, fontSize = 13.sp, modifier = Modifier.testTag("upcoming_genre_none"))
                if (more.hasStatus) dev.asfakul.yumeiro.ui.components.FilterGroup(tr(R.string.up_release, "Release"), tag = "upcoming_status") {
                    UpcomingQuery.Status.entries.forEach { st -> OnlineChip(st.label, adv.status == st, { edit { it.copy(status = st) } }, Modifier.testTag("upcoming_status_${st.name.lowercase()}")) }
                }
            }
            "country" -> dev.asfakul.yumeiro.ui.components.FilterSheet(onDismiss = close, onReset = {
                channel = null; if (byCountry) country = null; edit { it.copy(industry = null, lang = null) }
            }, resultCount = shown.size, tag = "upcoming_country_sheet") {
                if (placeOn || web) {
                    var cq by rememberSaveable { mutableStateOf("") }
                    val found = remember(cq, scheduleCountries) { UpcomingCountries.search(cq, scheduleCountries) }
                    dev.asfakul.yumeiro.ui.components.FilterGroup(if (web) tr(R.string.up_web_series_from, "Web series from") else tr(R.string.schedule, "Schedule"), tag = "upcoming_countries") {
                        OnlineChip("All countries", country == null && ind == null, { country = null; edit { it.copy(industry = null) } }, Modifier.testTag("upcoming_country_all"))
                        (if (cq.isBlank()) scheduleCountries else found).forEach { c ->
                            OnlineChip(UpcomingCountries.label(c), c == country && ind == null, { country = c; edit { it.copy(industry = null) } }, Modifier.testTag("upcoming_country_${c.lowercase()}"))
                        }
                    }
                    dev.asfakul.yumeiro.ui.components.YuSearchField(cq, { cq = it.take(40) }, tr(R.string.another_country, "Another country"), "upcoming_country_search", Modifier.fillMaxWidth())
                    if (cq.isNotBlank() && found.isEmpty()) Text(tr(R.string.l_no_country_called, "No country called \"%1\$s\"", cq.trim()), color = TextSecondary, fontSize = 13.sp)
                }
                // Industries: a country of origin and an original language (Tollywood = Indian films in Telugu).
                if (byCountry && !web && kind != Upcoming.Kind.ANIME) {
                    var iq by rememberSaveable { mutableStateOf("") }
                    val inds = remember(iq) { UpcomingQuery.INDUSTRIES.filter { iq.isBlank() || UpcomingFilter.fold(it.name).contains(UpcomingFilter.fold(iq)) || UpcomingCountries.label(it.origin).contains(iq, true) } }
                    dev.asfakul.yumeiro.ui.components.FilterGroup(tr(R.string.up_film_industry, "Film and TV industry"), tag = "upcoming_industries") {
                        OnlineChip(tr(R.string.all, "All"), ind == null, { edit { it.copy(industry = null) } }, Modifier.testTag("upcoming_industry_all"))
                        inds.forEach { i -> OnlineChip(i.name, ind?.id == i.id, { edit { it.copy(industry = i.id, lang = null) }; country = i.origin }, Modifier.testTag("upcoming_industry_${i.id}")) }
                    }
                    dev.asfakul.yumeiro.ui.components.YuSearchField(iq, { iq = it.take(40) }, tr(R.string.up_find_industry, "Find an industry"), "upcoming_industry_search", Modifier.fillMaxWidth())
                    var lq by rememberSaveable { mutableStateOf("") }
                    val langs = remember(lq, more.languages) { UpcomingQuery.languages(more.languages, lq) }
                    dev.asfakul.yumeiro.ui.components.FilterGroup(tr(R.string.up_original_language, "Original language"), tag = "upcoming_languages") {
                        OnlineChip(tr(R.string.all, "All"), adv.lang == null, { edit { it.copy(lang = null) } }, Modifier.testTag("upcoming_lang_all"))
                        langs.forEach { l -> OnlineChip(UpcomingQuery.languageName(l), adv.language == l && ind == null, { edit { it.copy(lang = l, industry = null) } }, Modifier.testTag("upcoming_lang_$l")) }
                    }
                    dev.asfakul.yumeiro.ui.components.YuSearchField(lq, { lq = it.take(40) }, tr(R.string.up_another_language, "Another language"), "upcoming_lang_search", Modifier.fillMaxWidth())
                }
                if (options.countries.size > 1) dev.asfakul.yumeiro.ui.components.FilterGroup(tr(R.string.channel_country, "Channel country")) {
                    OnlineChip("All", v.country == null, { channel = null }, Modifier.testTag("upcoming_channel_all"))
                    options.countries.forEach { c -> OnlineChip(UpcomingCountries.label(c), c == channel, { channel = c }, Modifier.testTag("upcoming_channel_${c.lowercase()}")) }
                }
                if (!placeOn && !web && options.countries.size <= 1) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.the_calendar_is_worldwide_schedules_by, kind.label.lowercase()), color = TextSecondary, fontSize = 13.sp, modifier = Modifier.testTag("upcoming_country_none"))
                    if (byCountry) OnlineChip("Show series by country", false, { kindName = Upcoming.Kind.SERIES.name }, Modifier.testTag("upcoming_country_to_series"))
                }
            }
            "date" -> dev.asfakul.yumeiro.ui.components.FilterSheet(onDismiss = close, onReset = { dayText = null; edit { it.copy(window = UpcomingQuery.Window.TWO_MONTHS) } }, resultCount = shown.size, tag = "upcoming_date_sheet") {
                dev.asfakul.yumeiro.ui.components.FilterGroup(tr(R.string.up_time_window, "Time window"), tag = "upcoming_windows") {
                    UpcomingQuery.Window.entries.forEach { w -> OnlineChip(w.label, adv.window == w, { edit { it.copy(window = w) } }, Modifier.testTag("upcoming_window_${w.days}")) }
                }
                if (options.days.isNotEmpty()) dev.asfakul.yumeiro.ui.components.FilterGroup(tr(R.string.day, "Day")) {
                    val perDay = annotated.groupingBy { it.day }.eachCount()
                    OnlineChip("Any day", v.day == null, { dayText = null }, Modifier.testTag("upcoming_day_all"))
                    options.days.filter { it.isBefore(today.plusDays(adv.window.days.toLong())) }.forEach { d -> OnlineChip("${Upcoming.dayLabel(d, today)} · ${perDay[d] ?: 0}", d.toString() == dayText, { dayText = d.toString() }, Modifier.testTag("upcoming_day_$d")) }
                } else Text(stringResource(R.string.nothing_loaded_yet), color = TextSecondary, fontSize = 13.sp, modifier = Modifier.testTag("upcoming_filter_none"))
            }
            "more" -> dev.asfakul.yumeiro.ui.components.FilterSheet(onDismiss = close, onReset = {
                edit { it.copy(status = UpcomingQuery.Status.ANY, audio = UpcomingQuery.Audio.ANY, network = null, provider = null, providerName = null, onSources = false, sort = UpcomingQuery.Sort.DATE) }
            }, resultCount = shown.size, tag = "upcoming_more_sheet") {
                // Sub / dub: calendars never say; your sources do (their own dub marks and titles).
                dev.asfakul.yumeiro.ui.components.FilterGroup(tr(R.string.audio, "Audio"), tag = "upcoming_audio") {
                    UpcomingQuery.Audio.entries.forEach { a -> OnlineChip(a.label, adv.audio == a, { edit { it.copy(audio = a) } }, Modifier.testTag("upcoming_audio_${a.name.lowercase()}")) }
                }
                Text(
                    if (sourcesIndex == null) tr(R.string.up_reading_sources, "Reading what your sources list…")
                    else tr(R.string.up_sources_known, "%1\$d of these titles are on your sources (%2\$d titles read from %3\$d saved pages).", more.onSources, sourcesIndex?.size ?: 0, sourcesIndex?.pages ?: 0),
                    color = TextSecondary, fontSize = 12.sp, modifier = Modifier.testTag("upcoming_sources_note"),
                )
                dev.asfakul.yumeiro.ui.components.FilterGroup(tr(R.string.up_availability, "Availability"), tag = "upcoming_availability") {
                    OnlineChip(tr(R.string.up_on_my_sources, "On my sources"), adv.onSources, { edit { it.copy(onSources = !it.onSources) } }, Modifier.testTag("upcoming_on_sources"))
                }
                if (hubOn && byCountry && !web) {
                    val region = full.origin ?: country?.takeIf { it.length == 2 } ?: java.util.Locale.getDefault().country.takeIf { it.length == 2 } ?: "US"
                    val services by androidx.compose.runtime.produceState<List<dev.asfakul.yumeiro.sources.hub.HubDiscover.Provider>?>(null, region) {
                        value = withContext(Dispatchers.IO) { runCatching { dev.asfakul.yumeiro.sources.hub.HubDiscover.providersNear(region)?.second }.getOrNull() } ?: emptyList()
                    }
                    dev.asfakul.yumeiro.ui.components.FilterGroup(tr(R.string.up_streaming_service, "Streaming service (%1\$s)", UpcomingCountries.label(region)), tag = "upcoming_services") {
                        OnlineChip(tr(R.string.all, "All"), adv.provider == null, { edit { it.copy(provider = null, providerName = null) } }, Modifier.testTag("upcoming_service_all"))
                        when (val s = services) {
                            null -> dev.asfakul.yumeiro.ui.components.SkeletonBlock(120.dp, 32.dp, Modifier.testTag("upcoming_services_loading"))
                            else -> s.take(40).forEach { p -> OnlineChip(p.name, adv.provider == p.id, { edit { it.copy(provider = p.id, providerName = p.name) } }, Modifier.testTag("upcoming_service_${p.id}")) }
                        }
                    }
                }
                if (more.networks.size > 1) dev.asfakul.yumeiro.ui.components.FilterGroup(tr(R.string.up_channel, "Channel or platform"), tag = "upcoming_networks") {
                    OnlineChip(tr(R.string.all, "All"), applied.network == null, { edit { it.copy(network = null) } }, Modifier.testTag("upcoming_network_all"))
                    more.networks.take(40).forEach { n -> OnlineChip(n, n.equals(applied.network, true), { edit { it.copy(network = n) } }, Modifier.testTag("upcoming_network_${n.lowercase().replace(' ', '_')}")) }
                }
                dev.asfakul.yumeiro.ui.components.FilterGroup(tr(R.string.sort_by, "Sort by"), tag = "upcoming_sorts") {
                    UpcomingQuery.Sort.entries.forEach { so -> OnlineChip(so.label, adv.sort == so, { edit { it.copy(sort = so) } }, Modifier.testTag("upcoming_sort_${so.name.lowercase()}")) }
                }
            }
        }
        when {
            list == null && loading -> UpcomingPageSkeleton() // SKELETON-2 + R28 item 48: the page's own shape
            list == null && failed -> Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.couldnt_load_the_calendar_check_your), color = TextSecondary, fontSize = 14.sp, modifier = Modifier.testTag("upcoming_error"))
                TextButton(onClick = { retry++ }, modifier = Modifier.testTag("upcoming_retry")) { Text(stringResource(R.string.try_again), color = SpotifyGreen) }
            }
            days.isEmpty() && annotated.isNotEmpty() -> Column(Modifier.fillMaxWidth().padding(24.dp).testTag("upcoming_no_match"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (query.isNotBlank()) "Nothing matches \"${query.trim()}\"." else "Nothing matches these filters.", color = TextSecondary, fontSize = 14.sp)
                if (active.isNotEmpty()) OnlineChip(tr(R.string.clear_all, "Clear all"), false, {
                    advText = UpcomingQuery.encode(UpcomingQuery.Query()); channel = null; dayText = null; query = ""
                }, Modifier.testTag("upcoming_no_match_clear"))
            }
            // H-9b (owner item 9): India (and other countries) in Series came back empty with no word why: TVmaze
            // lists almost no Indian TV channels. The page now says so and offers what does have that country.
            days.isEmpty() && source != null -> Column(Modifier.fillMaxWidth().padding(24.dp).testTag("upcoming_empty_country"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val name = ind?.name ?: UpcomingCountries.label(country ?: source)
                val movies = kind == Upcoming.Kind.MOVIES
                Text(
                    if (from == dev.asfakul.yumeiro.online.upcoming.UpcomingHub.From.HUB) tr(R.string.no_from_are_listed_for_the, "No %1\$s from %2\$s are listed for the next two months.", if (movies) "films" else "new series", name)
                    else if (movies) tr(R.string.wikidata_lists_no_films_from_in, "Wikidata lists no films from %1\$s in the next two weeks.", name) else tr(R.string.tvmaze_lists_no_tv_episodes_for, "TVmaze lists no TV episodes for %1\$s in the next two weeks. Many of its shows are on streaming services.", name),
                    color = TextSecondary, fontSize = 14.sp,
                )
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!movies && !web) OnlineChip("Streaming series", false, { country = TvmazeSchedule.STREAMING; edit { it.copy(industry = null) } }, Modifier.testTag("upcoming_empty_streaming"))
                    if (!movies && !web && country != null) OnlineChip("${UpcomingQuery.Type.WEB.label} · $name", false, { edit { it.copy(type = UpcomingQuery.Type.WEB, industry = null) } }, Modifier.testTag("upcoming_empty_web"))
                    if (!movies) OnlineChip("Movies from $name", false, { kindName = Upcoming.Kind.MOVIES.name; edit { it.copy(type = UpcomingQuery.Type.MOVIES) } }, Modifier.testTag("upcoming_empty_movies"))
                    if (movies) OnlineChip("Series from $name", false, { kindName = Upcoming.Kind.SERIES.name }, Modifier.testTag("upcoming_empty_series"))
                    OnlineChip("All countries", false, { country = null; edit { it.copy(industry = null, lang = null) } }, Modifier.testTag("upcoming_empty_all"))
                }
            }
            days.isEmpty() -> Text(stringResource(R.string.nothing_listed_for_the_next_two), color = TextSecondary, fontSize = 14.sp, modifier = Modifier.padding(24.dp).testTag("upcoming_empty"))
            // Device 45045030577 (api33-lowram): the offline note was the list's first row, so after a scroll it sat
            // off screen. It stays above the list now.
            else -> Column(Modifier.fillMaxSize()) {
                if (failed) Text(stringResource(R.string.offline_showing_the_last_saved_calendar), color = TextTertiary, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).testTag("upcoming_stale"))
                // F10 (Group O): the most-awaited titles of what is shown, as a multi-browse carousel on top.
                val highlights = remember(shown, kind) { dev.asfakul.yumeiro.online.upcoming.UpcomingSoon.picks(mapOf(kind to shown), today, days = 400, max = 12) }
                val soon = sourcesIndex?.soon.orEmpty()
                LazyColumn(Modifier.fillMaxSize().testTag("upcoming_list"), contentPadding = PaddingValues(bottom = 24.dp)) {
                // r48 item 28: your reminders first, each with its countdown; tap looks the title up, the bell removes it.
                if (reminders.isNotEmpty()) item("reminders", contentType = "shelf") {
                    Column(Modifier.padding(top = 8.dp).testTag("upcoming_reminders")) {
                        Text(tr(R.string.rr_your_reminders, "Your reminders"), color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp).semantics { heading() })
                        androidx.compose.foundation.lazy.LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(reminders, key = { it.key }) { r ->
                                Column(Modifier.width(112.dp).clip(yuRound(10)).clickable { onSearch(r.title) }.testTag("upcoming_reminder_${r.key}")) {
                                    Box {
                                        PosterImage(r.poster, emptyMap(), Modifier.width(112.dp).height(160.dp).clip(yuRound(10)))
                                        androidx.compose.material3.IconButton(
                                            onClick = { bellScope.launch(Dispatchers.IO) { dev.asfakul.yumeiro.online.upcoming.ReleaseReminders.remove(context, r.key) } },
                                            modifier = Modifier.align(Alignment.TopEnd).size(48.dp).testTag("upcoming_reminder_off_${r.key}"),
                                        ) {
                                            dev.asfakul.yumeiro.ui.components.Icon(androidx.compose.material.icons.Icons.Default.NotificationsActive, tr(R.string.rr_reminder_on, "Reminder on"), tint = SpotifyGreen,
                                                modifier = Modifier.size(28.dp).clip(yuRound(14)).background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.55f)).padding(4.dp))
                                        }
                                    }
                                    Text(r.title, color = TextPrimary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                                    Text(listOfNotNull(r.label, dev.asfakul.yumeiro.online.upcoming.ReleaseReminders.countdown(r, nowTick, zone)).joinToString(" • "),
                                        color = TextSecondary, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("upcoming_reminder_countdown"))
                                }
                            }
                        }
                    }
                }
                if (highlights.size >= 3) item("highlights", contentType = "carousel") {
                    Column(Modifier.padding(top = 8.dp)) {
                        Text(stringResource(R.string.most_awaited), color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp).semantics { heading() })
                        UpcomingCarousel(highlights, today, tag = "upcoming_highlight") { onSearch(it.entry.title) }
                    }
                }
                // R28 item 48: what your own sources call "Upcoming" / "Coming soon" (their own lists, read from disk).
                if (soon.isNotEmpty() && active.isEmpty() && query.isBlank()) item("sources_soon", contentType = "shelf") {
                    Column(Modifier.padding(top = 12.dp).testTag("upcoming_sources_soon")) {
                        Text(tr(R.string.up_coming_to_your_sources, "Coming to your sources"), color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp).semantics { heading() })
                        androidx.compose.foundation.lazy.LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(soon, key = { it.api + it.url }) { it2 ->
                                Column(Modifier.width(96.dp).clip(yuRound(10)).clickable { onSearch(it2.name) }.testTag("upcoming_sources_soon_item")) {
                                    PosterImage(it2.posterUrl, it2.posterHeaders, Modifier.width(96.dp).height(140.dp).clip(yuRound(10)))
                                    Text(it2.name, color = TextPrimary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                                    Text(it2.api, color = TextTertiary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
                days.forEach { (day, entries) ->
                    if (day != null) item("h_$day") {
                        Text(if (sections) Upcoming.dayHeader(day, today, kind) else Upcoming.dayLabel(day, today), color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp).semantics { heading() })
                    }
                    items(entries, key = { "e_${it.simklId}_${it.day}_${it.season}" }) { e -> UpcomingRow(e, showTime = sections, showDay = day == null, today = today,
                        reminded = reminders.any { it.key == dev.asfakul.yumeiro.online.upcoming.ReleaseReminders.keyOf(e, kind) }, onBell = { bell(e) }) { onSearch(e.title) } }
                }
                item("credit") {
                    Text(when (from) {
                        dev.asfakul.yumeiro.online.upcoming.UpcomingHub.From.HUB -> tr(R.string.release_data_tmdb_themoviedb_org_through, "Release data: TMDB (themoviedb.org) through YumePlus Cloud. This product uses the TMDB API but is not endorsed or certified by TMDB. Tap a title to look for it in your sources.")
                        dev.asfakul.yumeiro.online.upcoming.UpcomingHub.From.WIKIDATA -> tr(R.string.release_data_wikidata_wikidata_org_cc0, "Release data: Wikidata (wikidata.org), CC0. Tap a title to look for it in your sources.")
                        dev.asfakul.yumeiro.online.upcoming.UpcomingHub.From.TVMAZE -> tr(R.string.schedule_data_tvmaze_tvmaze_com_cc, "Schedule data: TVmaze (tvmaze.com), CC BY-SA. Tap a title to look for it in your sources.")
                        else -> tr(R.string.calendar_data_simkl_simkl_com_tap, "Calendar data: Simkl (simkl.com). Tap a title to look for it in your sources.")
                    }, color = TextTertiary, fontSize = 11.sp, modifier = Modifier.padding(16.dp).navigationBarsPadding().testTag("upcoming_credit"))
                }
            }
            }
        }
    }
}

/** R28 item 48: the Upcoming page while it loads: the carousel's shape, a day header and rows like [UpcomingRow]. */
@Composable
private fun UpcomingPageSkeleton() {
    Column(Modifier.fillMaxSize().testTag("upcoming_loading")) {
        UpcomingCarouselSkeleton(header = false, tag = "upcoming_loading_carousel")
        dev.asfakul.yumeiro.ui.components.SkeletonBlock(120.dp, 16.dp, Modifier.padding(start = 16.dp, top = 14.dp, bottom = 6.dp))
        repeat(5) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(yuRound(14)).background(GlassFill).padding(8.dp).testTag("upcoming_loading_row"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                dev.asfakul.yumeiro.ui.components.SkeletonBlock(48.dp, 72.dp, shape = yuRound(8))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    dev.asfakul.yumeiro.ui.components.SkeletonBlock(null, 14.dp, Modifier.padding(end = 40.dp))
                    dev.asfakul.yumeiro.ui.components.SkeletonBlock(90.dp, 11.dp)
                    dev.asfakul.yumeiro.ui.components.SkeletonBlock(130.dp, 10.dp)
                }
            }
        }
    }
}

@Composable
private fun UpcomingFilterButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, value: String, on: Boolean, tag: String,
    modifier: Modifier = Modifier, onClick: () -> Unit,
) {
    val p = dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current
    Row(
        modifier.heightIn(min = 52.dp).clip(yuRound(16))
            .background(if (on) p.accent.copy(alpha = 0.16f) else GlassFill)
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = tr(R.string.change_2, "%1\$s: %2\$s. Change", title, value) }
            .padding(horizontal = 10.dp, vertical = 8.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        dev.asfakul.yumeiro.ui.components.Icon(icon, null, tint = if (on) p.accent else TextSecondary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = TextTertiary, fontSize = 11.sp, maxLines = 1)
            Text(value, color = if (on) p.accent else TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** UP-FILTER-1: country names for schedule codes and a search over every ISO country (TVmaze takes any). */
internal object UpcomingCountries {
    fun label(code: String): String {
        if (code == TvmazeSchedule.STREAMING) return tr(R.string.streaming, "Streaming")
        val name = java.util.Locale("", code).getDisplayCountry(java.util.Locale.getDefault()).takeIf { it.isNotBlank() && it != code } ?: return code
        return listOfNotNull(dev.asfakul.yumeiro.stream.LiveFind.flag(code), name).joinToString(" ")
    }

    /** Countries whose name or code matches [query]: offered ones first, then the rest by name. Max 24. */
    fun search(query: String, offered: List<String>): List<String> {
        val q = UpcomingFilter.fold(query)
        if (q.isEmpty()) return emptyList()
        val all = (offered + java.util.Locale.getISOCountries().toList()).distinct()
        return all.filter { c -> c.lowercase() == q || UpcomingFilter.fold(label(c)).contains(q) }
            .sortedWith(compareBy<String> { if (it in offered) 0 else 1 }.thenBy { label(it).substringAfter(' ') })
            .take(24)
    }
}

@Composable
private fun UpcomingRow(e: Upcoming.Entry, showTime: Boolean = false, showDay: Boolean = false, today: LocalDate = LocalDate.now(), reminded: Boolean = false, onBell: (() -> Unit)? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(yuRound(14)).background(GlassFill)
            .clickable(onClick = onClick).padding(8.dp).testTag("upcoming_entry"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PosterImage(e.posterUrl, emptyMap(), Modifier.width(48.dp).height(72.dp).clip(yuRound(8)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(e.title, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            // F-22: air time and episode on one line ("20:00 • S2 E4"); the time only when the calendar has one.
            val sub = listOfNotNull(Upcoming.dayLabel(e.day, today).takeIf { showDay }, Upcoming.timeLabel(e).takeIf { showTime }, e.episodeLabel).joinToString(" • ")
            if (sub.isNotEmpty()) Text(sub, color = TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("upcoming_entry_sub"))
            // F-22-C: country and genre badges ("JP • Anime, Fantasy") when the schedule has them.
            TvmazeSchedule.badge(e)?.let { Text(it, color = TextTertiary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("upcoming_entry_badge")) }
            // R28 item 48: channel / platform, original language, and what your sources say (sub / dub, how many).
            val extra = listOfNotNull(
                e.network,
                e.lang?.let { UpcomingQuery.languageName(it) },
                e.audio.sorted().joinToString("/").takeIf { it.isNotEmpty() },
                if (e.onSources > 0) tr(R.string.up_on_n_sources, "On %1\$d of your sources", e.onSources) else null,
            ).joinToString(" • ")
            if (extra.isNotEmpty()) Text(extra, color = TextTertiary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("upcoming_entry_more"))
        }
        // r48 item 28: the reminder bell (48 dp target).
        if (onBell != null) androidx.compose.material3.IconButton(onClick = onBell, modifier = Modifier.size(48.dp).testTag(if (reminded) "upcoming_remind_on" else "upcoming_remind")) {
            dev.asfakul.yumeiro.ui.components.Icon(
                if (reminded) androidx.compose.material.icons.Icons.Default.NotificationsActive else androidx.compose.material.icons.Icons.Default.NotificationsNone,
                if (reminded) tr(R.string.rr_reminder_on, "Reminder on") else tr(R.string.rr_remind_me, "Remind me"),
                tint = if (reminded) SpotifyGreen else TextSecondary,
            )
        }
    }
}

/** F-22: the Upcoming category of the current profile. Disk: call on Dispatchers.IO. */
internal object UpcomingPrefs {
    private fun prefs(c: android.content.Context) = c.applicationContext.getSharedPreferences(
        dev.asfakul.yumeiro.profiles.Profiles.prefsName(c, "upcoming"), android.content.Context.MODE_PRIVATE)
    fun kind(c: android.content.Context): Upcoming.Kind? =
        prefs(c).getString("kind", null)?.let { n -> Upcoming.Kind.entries.firstOrNull { it.name == n } }
    fun setKind(c: android.content.Context, k: Upcoming.Kind) { prefs(c).edit().putString("kind", k.name).apply() }
    fun country(c: android.content.Context): String? = prefs(c).getString("country", null)?.takeIf { it == TvmazeSchedule.STREAMING || (it.length == 2 && it.all { ch -> ch in 'A'..'Z' }) }
    fun setCountry(c: android.content.Context, v: String?) { prefs(c).edit().putString("country", v).apply() }
    fun genre(c: android.content.Context): String? = prefs(c).getString("genre", null)
    fun setGenre(c: android.content.Context, v: String?) { prefs(c).edit().putString("genre", v).apply() }
    /** R28 item 48: the rest of the filter (genres, industry, language, status, audio, service, window, sort). */
    fun query(c: android.content.Context): UpcomingQuery.Query? = UpcomingQuery.decode(prefs(c).getString("query", null))
    fun setQuery(c: android.content.Context, q: UpcomingQuery.Query) { prefs(c).edit().putString("query", UpcomingQuery.encode(q)).apply() }
}

// B14: one place that knows every Upcoming source (Simkl worldwide, TMDB by country through the hub, TVmaze
// schedules, Wikidata films). Disk and network: call on Dispatchers.IO.
private fun upcomingCached(c: android.content.Context, f: dev.asfakul.yumeiro.online.upcoming.UpcomingHub.From, kind: Upcoming.Kind, source: String?, today: LocalDate): List<Upcoming.Entry>? = when (f) {
    dev.asfakul.yumeiro.online.upcoming.UpcomingHub.From.SIMKL -> Upcoming.cached(c, kind, today)
    dev.asfakul.yumeiro.online.upcoming.UpcomingHub.From.HUB -> dev.asfakul.yumeiro.online.upcoming.UpcomingHub.cached(c, kind, source!!, today)
    dev.asfakul.yumeiro.online.upcoming.UpcomingHub.From.WIKIDATA -> dev.asfakul.yumeiro.online.upcoming.MovieReleases.cached(c, source!!, today)
    dev.asfakul.yumeiro.online.upcoming.UpcomingHub.From.TVMAZE -> TvmazeSchedule.cached(c, source!!, today)
}

private fun upcomingFresh(c: android.content.Context, f: dev.asfakul.yumeiro.online.upcoming.UpcomingHub.From, kind: Upcoming.Kind, source: String?): Boolean = when (f) {
    dev.asfakul.yumeiro.online.upcoming.UpcomingHub.From.SIMKL -> Upcoming.isFresh(c, kind)
    dev.asfakul.yumeiro.online.upcoming.UpcomingHub.From.HUB -> dev.asfakul.yumeiro.online.upcoming.UpcomingHub.isFresh(c, kind, source!!)
    dev.asfakul.yumeiro.online.upcoming.UpcomingHub.From.WIKIDATA -> dev.asfakul.yumeiro.online.upcoming.MovieReleases.isFresh(c, source!!)
    dev.asfakul.yumeiro.online.upcoming.UpcomingHub.From.TVMAZE -> TvmazeSchedule.isFresh(c, source!!)
}

private suspend fun upcomingRefresh(c: android.content.Context, f: dev.asfakul.yumeiro.online.upcoming.UpcomingHub.From, kind: Upcoming.Kind, source: String?, today: LocalDate, zone: ZoneId): List<Upcoming.Entry> {
    val client = dev.asfakul.yumeiro.network.NetworkClient.get(c)
    return when (f) {
        dev.asfakul.yumeiro.online.upcoming.UpcomingHub.From.SIMKL -> Upcoming.refresh(c, client, kind, today, zone)
        dev.asfakul.yumeiro.online.upcoming.UpcomingHub.From.HUB -> dev.asfakul.yumeiro.online.upcoming.UpcomingHub.refresh(c, kind, source!!, today)
        dev.asfakul.yumeiro.online.upcoming.UpcomingHub.From.WIKIDATA -> dev.asfakul.yumeiro.online.upcoming.MovieReleases.refresh(c, client, source!!, today)
        dev.asfakul.yumeiro.online.upcoming.UpcomingHub.From.TVMAZE -> TvmazeSchedule.refresh(c, client, source!!, today, zone)
    }
}
