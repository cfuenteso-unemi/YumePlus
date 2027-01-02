/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.settings

import androidx.compose.foundation.verticalScroll

import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.ui.components.FeatureNovelty
import dev.asfakul.yumeiro.ui.components.FeatureNovelties
import dev.asfakul.yumeiro.ui.components.NewFeatureDot
import dev.asfakul.yumeiro.R
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Psychology
import dev.asfakul.yumeiro.ui.theme.legibleOnTheme
import dev.asfakul.yumeiro.ui.theme.pageBackground
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.ViewWeek
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SyncAlt
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.StarRate
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.asfakul.yumeiro.BuildConfig
import dev.asfakul.yumeiro.network.NetworkSettings
import dev.asfakul.yumeiro.online.anime.AniList
import dev.asfakul.yumeiro.online.anime.MyAnimeList
import dev.asfakul.yumeiro.security.Privacy
import dev.asfakul.yumeiro.tracking.Kitsu
import dev.asfakul.yumeiro.tracking.Trakt
import dev.asfakul.yumeiro.ui.components.SubPageHeader
import dev.asfakul.yumeiro.ui.components.YumeiroMark
import dev.asfakul.yumeiro.ui.screens.extras.PermissionCenter
import dev.asfakul.yumeiro.ui.screens.settings.SettingsCatalog.Category
import dev.asfakul.yumeiro.ui.theme.BrandAmber
import dev.asfakul.yumeiro.ui.theme.BrandCoral
import dev.asfakul.yumeiro.ui.theme.BrandGold
import dev.asfakul.yumeiro.ui.theme.DarkSurfaceVariant
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.OnAccent
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.update.ui.UpdateSettingsCard
import dev.asfakul.yumeiro.youtube.YtAccount
import dev.asfakul.yumeiro.ui.theme.yuRound

/**
 * Settings home: header search and grouped categories with row statuses. Each category
 * opens its own focused page (inside this screen) or an existing full screen via [onOpenPage].
 */
@Composable
fun SettingsScreen(
    onBackClick: () -> Unit,
    onRescanClick: () -> Unit,
    onNavigateToEqualizer: () -> Unit = {},
    modifier: Modifier = Modifier,
    onClearWatchHistory: () -> Unit = {},
    onClearListeningHistory: () -> Unit = {},
    onOpenPage: (String) -> Unit = {},
    /** R28 item 28: straight back to Home (TV has no dock on sub-pages, so the header carries it). */
    onHome: (() -> Unit)? = null,
) {
    // A category requested from elsewhere (setup guide → Network / Notifications) opens directly.
    var openName by rememberSaveable { mutableStateOf<String?>(SettingsLaunch.take()) }
    val launchRequest by SettingsLaunch.pending.collectAsState()
    LaunchedEffect(launchRequest) { launchRequest?.let { openName = it; SettingsLaunch.consume(it) } }
    var showGuide by rememberSaveable { mutableStateOf(false) }
    val open = SettingsCatalog.fromName(openName)
    // R28 item 17: the setting a search result named; its page scrolls to that row and lights it up.
    var focusName by rememberSaveable { mutableStateOf<String?>(null) }

    fun go(c: Category) {
        when (val r = c.route) {
            null -> openName = c.name
            "guide" -> showGuide = true
            "setup" -> dev.asfakul.yumeiro.ui.screens.extras.SetupGuide.show()
            else -> onOpenPage(r)
        }
    }

    // r31 §4: a category or the guide is a sub-page, so the bar hides while it is open.
    val inner = open != null || showGuide
    androidx.compose.runtime.DisposableEffect(inner) {
        dev.asfakul.yumeiro.ui.navigation.InnerPage.set(inner)
        onDispose { dev.asfakul.yumeiro.ui.navigation.InnerPage.set(false) }
    }
    val reducedSettingsMotion = dev.asfakul.yumeiro.ui.components.reducedMotion()
    Box(modifier.fillMaxSize().testTag("settings_screen_root")) {
        AnimatedContent(
            targetState = open,
            // OWN-14: a category opens and closes like every other page (the NavHost push and its mirror).
            transitionSpec = { dev.asfakul.yumeiro.ui.components.PageMotion.pushOrPop(this, forward = targetState != null, reduced = reducedSettingsMotion).using(null) },
            label = "settings_page",
        ) { page ->
            // NAV-2 (owner report): both pages were see-through, so while a category slid in the Settings home
            // (only dimmed to 55 %, not hidden) showed under it. Each page now draws its own opaque background,
            // like every NavHost destination (OpaquePage).
            Box(Modifier.fillMaxSize().pageBackground().testTag(if (page == null) "settings_layer_home" else "settings_layer_page")) {
                if (page == null) SettingsHome(onBack = onBackClick, onOpen = { focusName = null; go(it) }, onHome = onHome,
                    onOpenSetting = { c, name -> focusName = name; go(c) })
                else CategoryPage(
                    page, onBack = { openName = null; focusName = null }, focus = focusName,
                    onRescanClick = onRescanClick, onNavigateToEqualizer = onNavigateToEqualizer,
                    onClearWatchHistory = onClearWatchHistory, onClearListeningHistory = onClearListeningHistory,
                    onOpenPage = onOpenPage, onOpenCategory = ::go,
                )
            }
        }
        if (showGuide) UserGuideScreen(onBack = { showGuide = false })
    }
}

// region look of each category

internal data class CategoryLook(val icon: ImageVector, val tint: Color)

private val Rose = Color(0xFFFF8FA3)
private val Violet = Color(0xFFB59CFF)
private val Sky = Color(0xFF8EC5FF)
private val Teal = Color(0xFF6FD6C2)
private val Mint = Color(0xFF9BE59B)
private val YtRed = Color(0xFFFF4E45)

internal fun Category.look(): CategoryLook = when (this) {
    Category.APPEARANCE -> CategoryLook(Icons.Default.Palette, Rose)
    Category.LANGUAGE -> CategoryLook(Icons.Default.Translate, Sky)
    Category.NAVIGATION -> CategoryLook(Icons.Default.ViewWeek, Sky)
    Category.PROFILES -> CategoryLook(Icons.Default.Groups, Violet)
    Category.WHOS_WATCHING -> CategoryLook(Icons.Default.AccountCircle, Violet)
    Category.STATS -> CategoryLook(Icons.Default.Insights, Teal)
    Category.MANGA_READER -> CategoryLook(Icons.AutoMirrored.Filled.MenuBook, Mint)
    Category.PLAYER -> CategoryLook(Icons.Default.PlayCircle, BrandGold)
    Category.VIDEO_QUALITY -> CategoryLook(Icons.Default.Videocam, BrandCoral)
    Category.TITLE_PAGES -> CategoryLook(Icons.Default.StarRate, BrandAmber)
    Category.SUBTITLES -> CategoryLook(Icons.Default.ClosedCaption, Sky)
    Category.SHORTS -> CategoryLook(dev.asfakul.yumeiro.ui.icons.HugeIcons.Video01, Sky)
    Category.MUSIC -> CategoryLook(Icons.Default.GraphicEq, BrandAmber)
    Category.DOWNLOADS -> CategoryLook(Icons.Default.Download, Teal)
    Category.LIBRARY -> CategoryLook(Icons.Default.Folder, Mint)
    Category.EXTENSIONS -> CategoryLook(dev.asfakul.yumeiro.ui.icons.HugeIcons.Puzzle, Violet)
    Category.EXTENSION_MARKET -> CategoryLook(Icons.Default.Storefront, BrandCoral)
    Category.SOURCES -> CategoryLook(Icons.Default.Extension, Violet)
    Category.ADDONS -> CategoryLook(Icons.Default.Widgets, Sky)
    Category.SOURCE_STATUS -> CategoryLook(Icons.Default.MonitorHeart, Mint)
    Category.TRACKING -> CategoryLook(Icons.Default.SyncAlt, Sky)
    Category.AI -> CategoryLook(Icons.Default.Psychology, Violet)
    Category.TELEGRAM -> CategoryLook(Icons.AutoMirrored.Filled.Send, Sky)
    Category.YTG_CLOUD -> CategoryLook(Icons.Default.Cloud, Sky)
    Category.WEBSITES -> CategoryLook(Icons.Default.Public, Teal)
    Category.YOUTUBE -> CategoryLook(Icons.Default.AccountCircle, YtRed)
    Category.TOGETHER -> CategoryLook(Icons.Default.Groups, Rose)
    Category.SYNC -> CategoryLook(Icons.Default.Sync, Teal)
    Category.NOTIFICATIONS -> CategoryLook(Icons.Default.Notifications, BrandGold)
    Category.BACKGROUND -> CategoryLook(Icons.Default.BatteryChargingFull, Mint)
    Category.FORK_STORAGE -> CategoryLook(Icons.Default.Storage, Teal)
    Category.FORK_HOME -> CategoryLook(Icons.Default.Dashboard, Mint)
    Category.FORK_METADATA -> CategoryLook(Icons.Default.Info, Teal)
    Category.FORK_UPDATES -> CategoryLook(Icons.Default.Notifications, Mint)
    Category.FORK_LOGS -> CategoryLook(Icons.Default.Notifications, Sky)
    Category.FORK_BACKUP -> CategoryLook(Icons.Default.Restore, Teal)
    Category.NETWORK -> CategoryLook(Icons.Default.Dns, Sky)
    Category.PRIVACY -> CategoryLook(Icons.Default.Shield, Violet)

    Category.UPDATES -> CategoryLook(Icons.Default.SystemUpdate, BrandAmber)
    Category.SETUP -> CategoryLook(Icons.Filled.Explore, BrandGold)
    Category.GUIDE -> CategoryLook(Icons.AutoMirrored.Filled.MenuBook, BrandGold)
    Category.CRASHES -> CategoryLook(Icons.Default.BugReport, BrandCoral)
    Category.ABOUT -> CategoryLook(androidx.compose.material.icons.Icons.Outlined.AutoAwesome, BrandCoral)
}

/** The page's Japanese name, shown as a watermark on its banner. */
internal fun Category.kana(): String = when (this) {
    Category.APPEARANCE -> "彩"; Category.LANGUAGE -> "言葉"; Category.NAVIGATION -> "道"; Category.PROFILES -> "人"; Category.WHOS_WATCHING -> "誰"; Category.STATS -> "数"; Category.TELEGRAM -> "電報"; Category.WEBSITES -> "網"; Category.MANGA_READER -> "読"; Category.PLAYER -> "映"; Category.VIDEO_QUALITY -> "画"; Category.SUBTITLES -> "字幕"; Category.MUSIC -> "音"
    Category.DOWNLOADS -> "保存"; Category.LIBRARY -> "蔵"; Category.YTG_CLOUD -> "雲"; Category.SOURCES -> "源"; Category.ADDONS -> "拡張"; Category.EXTENSIONS -> "拡張機能"; Category.EXTENSION_MARKET -> "市場"
    Category.SOURCE_STATUS -> "診"; Category.TRACKING -> "記録"; Category.AI -> "知"; Category.YOUTUBE -> "動画"; Category.TOGETHER -> "共"
    Category.FORK_STORAGE -> "容"
    Category.FORK_HOME -> "家"
    Category.FORK_METADATA -> "齢"
    Category.FORK_LOGS -> "記"
    Category.NOTIFICATIONS -> "通知"; Category.BACKGROUND -> "電池"; Category.FORK_UPDATES -> "更新"; Category.FORK_BACKUP -> "控"; Category.NETWORK -> "接続"; Category.PRIVACY -> "鍵"
    Category.UPDATES -> "新"; Category.SETUP -> "始"; Category.GUIDE -> "案内"; Category.CRASHES -> "記録"; Category.SYNC -> "同"; Category.ABOUT -> "夢色"
    Category.TITLE_PAGES -> "設"; Category.SHORTS -> "設"
}

/** Live status shown as a chip on a category row (null = no chip). */
private data class Status(val text: String, val ok: Boolean?)

@Composable
private fun rememberStatuses(): Map<Category, Status> {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { tick++; onPauseOrDispose { } }
    remember(context) { NetworkSettings.init(context); YtAccount.init(context); 0 }
    val dns by NetworkSettings.dns.collectAsState()
    val yt by YtAccount.state.collectAsState()
    val lock by Privacy.lockEnabled.collectAsState()
    val incognito by Privacy.incognito.collectAsState()
    return remember(tick, dns, yt, lock, incognito) {
        val notif = PermissionCenter.notificationsAllowed(context)
        val battery = PermissionCenter.batteryUnrestricted(context)
        val linked = listOf(AniList.signedIn, MyAnimeList.signedIn, Kitsu.signedIn, Trakt.signedIn, dev.asfakul.yumeiro.tracking.Refract.signedIn, dev.asfakul.yumeiro.tracking.MangaBaka.signedIn).count { it }
        buildMap {
            put(Category.NOTIFICATIONS, if (notif) Status("On", true) else Status(tr(R.string.off, "Off"), false))
            put(Category.BACKGROUND, if (battery) Status("Unrestricted", true) else Status(tr(R.string.optimised, "Optimised"), false))
            put(Category.NETWORK, Status(if (dns.usesAlternative) dns.provider.label else if (dns.auto) "Auto" else tr(R.string.system, "System"), if (dns.auto || dns.usesAlternative) true else null))
            if (linked > 0) put(Category.TRACKING, Status("$linked linked", true))
            dev.asfakul.yumeiro.intel.ai.AiSettings.get(context).takeIf { it.ready }?.preset?.let { put(Category.AI, Status(it.label.substringBefore(" ("), true)) }
            if (yt.signedIn) put(Category.YOUTUBE, Status(tr(R.string.signed_in, "Signed in"), true))
            listOfNotNull(if (lock) tr(R.string.locked, "Locked") else null, if (incognito) tr(R.string.incognito, "Incognito") else null).takeIf { it.isNotEmpty() }
                ?.let { put(Category.PRIVACY, Status(it.joinToString(" · "), true)) }
        }
    }
}

// endregion

// region home

@Composable
private fun SettingsHome(
    onBack: () -> Unit, onOpen: (Category) -> Unit, onHome: (() -> Unit)? = null,
    onOpenSetting: (Category, String) -> Unit = { c, _ -> onOpen(c) },
) {
    BackHandler(onBack = onBack)
    var query by rememberSaveable { mutableStateOf("") }
    // GROUP C catch-all: search is a header icon; the field slides in under the header only when asked for.
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    val statuses = rememberStatuses()
    val results = remember(query) { SettingsCatalog.searchSettings(query) }
    val listState = dev.asfakul.yumeiro.ui.components.ScrollMemory.list("settings_home")
    val nav by dev.asfakul.yumeiro.ui.navigation.NavPrefs.config.collectAsState()
    val sections = remember(nav) {
        val pinned = nav.routes.mapNotNull { route -> route.removePrefix(dev.asfakul.yumeiro.ui.navigation.NavPrefs.SHORTCUT_PREFIX).takeIf { it != route } }.toSet()
        SettingsCatalog.byGroup().map { (group, categories) ->
            group to categories.filterNot { category ->
                when (category) {
                    Category.STATS -> "stats" in pinned || "more" in pinned
                    Category.TOGETHER -> "watch_together" in pinned
                    Category.EXTENSIONS, Category.EXTENSION_MARKET, Category.SOURCES,
                    Category.TRACKING, Category.SOURCE_STATUS, Category.TELEGRAM,
                    Category.WEBSITES -> category.route.orEmpty() in pinned
                    else -> false
                }
            }
        }.filter { it.second.isNotEmpty() }
    }
    val groups = remember(sections) { sections.map { it.first } }

    Column(Modifier.fillMaxSize()) {
        SubPageHeader(title = stringResource(R.string.settings), onBack = onBack, subtitle = "YumePlus ${BuildConfig.VERSION_NAME}", handleBack = false, modifier = Modifier.testTag("settings_back_button")) {
            dev.asfakul.yumeiro.ui.components.SearchIconButton(searchOpen || query.isNotEmpty(), {
                if (searchOpen || query.isNotEmpty()) { searchOpen = false; query = "" } else searchOpen = true
            }, "settings_search_open", tr(R.string.search_settings, "Search settings"))
            if (onHome != null && dev.asfakul.yumeiro.ui.tv.LocalTvMode.current) IconButton(onClick = onHome, modifier = Modifier.testTag("settings_home_button")) {
                Icon(Icons.Default.Home, stringResource(R.string.home), tint = TextPrimary)
            }

        }
        dev.asfakul.yumeiro.ui.components.HeaderSearchField(searchOpen || query.isNotEmpty(), query, { query = it }, tr(R.string.search_settings, "Search settings"), "settings_search")
        // R28 item 17: a group bar under the header jumps straight to a group and shows which one you are in.
        if (query.isBlank()) SettingsGroupBar(groups, listState)
        LazyColumn(
            Modifier.fillMaxSize().testTag("settings_home"), state = listState,
            contentPadding = dev.asfakul.yumeiro.ui.components.dockPadding(PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 110.dp)),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item("hero") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SettingsHero()
                }
            }

            if (query.isNotBlank()) {
                item("results") {
                    if (results.isEmpty()) Text(stringResource(R.string.no_settings_match_try_a_shorter, query), color = TextTertiary, fontSize = 13.sp, modifier = Modifier.padding(8.dp).testTag("settings_no_results"))
                    else GlassGroup(Modifier.testTag("settings_results")) {
                        // A picked result opens its page without the search keyboard on top of it.
                        val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
                        val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
                        ResultList(results, statuses,
                            { c -> keyboard?.hide(); focusManager.clearFocus(); onOpen(c) },
                            { c, setting -> keyboard?.hide(); focusManager.clearFocus(); onOpenSetting(c, setting) })
                    }
                }
                return@LazyColumn
            }

            sections.forEach { (group, cats) ->
                item("g_${group.name}") {
                    Column {
                        GroupLabel(group.label)
                        GlassGroup(Modifier.testTag("settings_group_${group.name.lowercase()}")) { CategoryList(cats, statuses, onOpen) }
                    }
                }

            }
            item("made_in") { MadeInBangladesh(Modifier.fillMaxWidth().padding(top = 8.dp)) }
        }
    }
}

/**
 * Top of Settings: the 設定 overline, a short promise and the search field, always visible (a
 * hidden search toggle was easy to miss).
 */
@Composable
private fun SettingsHero() {
    val p = dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current
    val shape = dev.asfakul.yumeiro.ui.theme.Yume.shapeLg
    Column(
        Modifier.fillMaxWidth().clip(shape)
            .background(Brush.linearGradient(listOf(p.accent.copy(alpha = if (p.isDark) 0.16f else 0.12f), BrandGold.copy(alpha = 0.06f), Color.Transparent)))
            .border(1.dp, dev.asfakul.yumeiro.ui.components.rememberMoonHairline(), shape)
            .padding(16.dp).testTag("settings_hero_home"),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            YumeiroMark()
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(dev.asfakul.yumeiro.ui.components.kanaOverline("設定", tr(R.string.settings, "Settings")), style = dev.asfakul.yumeiro.ui.theme.OverlineStyle, maxLines = 1)
                Text(stringResource(R.string.make_yumeiro_yours), color = TextPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/**
 * R28 item 17: search results. A setting hit reads as the setting ("Subtitle style") with its page under it
 * ("Subtitles & intros · Video") and opens that page at the row; a page hit opens the page.
 */
@Composable
private fun ResultList(hits: List<SettingsCatalog.Hit>, statuses: Map<Category, Status>, onOpen: (Category) -> Unit, onOpenSetting: (Category, String) -> Unit) {
    hits.forEachIndexed { i, h ->
        if (i > 0) RowDivider()
        val c = h.category
        val look = c.look()
        if (h.setting == null) {
            val st = statuses[c]
            CategoryRow(look.icon, look.tint.legibleOnTheme(), c.title, c.summary, "settings_cat_${c.name.lowercase()}", st?.text, st?.ok) { onOpen(c) }
        } else CategoryRow(
            look.icon, look.tint.legibleOnTheme(), h.setting, "${c.title} · ${c.group.label}",
            "settings_hit_${c.name.lowercase()}_$i",
        ) { if (c.route == null) onOpenSetting(c, h.setting) else onOpen(c) }
    }
}

/**
 * R28 item 17: one chip per group. Tapping scrolls the home list to that group; the chip of the group at the top
 * of the list is filled (active state), so the bar doubles as "where am I". D-pad reachable on TV (each chip is a
 * focusable button with a 48 dp target).
 */
@Composable
private fun SettingsGroupBar(groups: List<SettingsCatalog.Group>, listState: androidx.compose.foundation.lazy.LazyListState) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val reduced = dev.asfakul.yumeiro.ui.components.reducedMotion()
    val active by remember(listState, groups) {
        androidx.compose.runtime.derivedStateOf {
            val info = listState.layoutInfo
            val firstKey = info.visibleItemsInfo.firstOrNull { it.offset + it.size / 3 >= 0 }?.key as? String
            val atEnd = info.visibleItemsInfo.lastOrNull()?.index == info.totalItemsCount - 1 && listState.firstVisibleItemIndex > 0
            when {
                atEnd -> groups.lastOrNull()
                firstKey?.startsWith("g_") == true -> groups.firstOrNull { "g_${it.name}" == firstKey }

                else -> groups.firstOrNull { g -> info.visibleItemsInfo.any { it.key == "g_${g.name}" } }
            }
        }
    }
    val p = dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current
    // R28 item 17: the chip of the group in view stays in sight; on a phone the later chips start off-screen.
    val rowState = androidx.compose.foundation.lazy.rememberLazyListState()
    androidx.compose.runtime.LaunchedEffect(active) {
        val i = groups.indexOf(active ?: return@LaunchedEffect)
        val seen = rowState.layoutInfo.visibleItemsInfo
        val fully = seen.any { it.index == i && it.offset >= 0 && it.offset + it.size <= rowState.layoutInfo.viewportEndOffset }
        if (i >= 0 && !fully) { if (reduced) rowState.scrollToItem(i) else rowState.animateScrollToItem(i) }
    }
    androidx.compose.foundation.lazy.LazyRow(
        Modifier.fillMaxWidth().testTag("settings_group_bar"),
        state = rowState,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(groups.size, key = { groups[it].name }) { i ->
            val g = groups[i]
            val on = g == active
            val bg by androidx.compose.animation.animateColorAsState(if (on) p.accent else GlassFill, androidx.compose.animation.core.tween(if (reduced) 0 else 180), label = "groupChip")
            Box(
                Modifier.heightIn(min = 48.dp).padding(vertical = 6.dp).clip(yuRound(18))
                    .drawBehind { drawRect(bg) }
                    .border(1.dp, if (on) Color.Transparent else BrandGold.copy(alpha = 0.22f), yuRound(18))
                    .clickable(role = androidx.compose.ui.semantics.Role.Tab) {
                        scope.launch {
                        val idx = i + 1
                            if (reduced) listState.scrollToItem(idx) else listState.animateScrollToItem(idx)
                        }
                    }
                    .semantics { selected = on }
                    .padding(horizontal = 14.dp, vertical = 8.dp).testTag("settings_jump_${g.name.lowercase()}"),
                contentAlignment = Alignment.Center,
            ) { Text(g.label, color = if (on) OnAccent else TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
        }
    }
}

/** Hero precedes the category groups. */
internal fun groupIndex(g: SettingsCatalog.Group): Int =
    SettingsCatalog.byGroup().indexOfFirst { it.first == g } + 1

@Composable
private fun CategoryList(cats: List<Category>, statuses: Map<Category, Status>, onOpen: (Category) -> Unit) {
    cats.forEachIndexed { i, c ->
        if (i > 0) RowDivider()
        val look = c.look()
        val s = statuses[c]
        val features = when (c) {
            Category.NAVIGATION -> listOf(FeatureNovelty.NAVIGATION)
            Category.FORK_UPDATES -> listOf(FeatureNovelty.FOLDER_REPAIR, FeatureNovelty.REPAIR_LOG)
            Category.APPEARANCE -> listOf(FeatureNovelty.POSTER_THEME)
            else -> emptyList()
        }
        val summary = if (c == Category.FORK_STORAGE) storageSummary() else c.summary
        CategoryRow(look.icon, look.tint.legibleOnTheme(), c.title, summary, "settings_cat_${c.name.lowercase()}",
            s?.text, s?.ok, showNew = FeatureNovelties.hasUnseen(features)) { onOpen(c) }
    }
}

/** Three tiles that answer "is anything wrong?" at a glance: notifications, battery, network. */
// endregion

// region category pages

@Composable
private fun CategoryPage(
    c: Category, onBack: () -> Unit,
    onRescanClick: () -> Unit, onNavigateToEqualizer: () -> Unit,
    onClearWatchHistory: () -> Unit, onClearListeningHistory: () -> Unit,
    onOpenPage: (String) -> Unit, onOpenCategory: (Category) -> Unit,
    focus: String? = null,
) {
    if (c == Category.FORK_LOGS) {
        Column(Modifier.fillMaxSize().testTag("settings_page_fork_logs")) {
            SubPageHeader(title = c.title, onBack = onBack, subtitle = c.group.label)
            LogCenter()
        }
        return
    }
    val look = c.look()
    val context = LocalContext.current
    val pageList = dev.asfakul.yumeiro.ui.components.ScrollMemory.list("settings_" + c.name)
    val settingFocus = remember(c, focus) { focus?.let { SettingFocus(it) } }
    // R28 item 17: a search hit names a row that may sit below the fold (not composed yet). Start at the top and
    // step down a screen at a time until the row reports itself; it then brings itself fully into view.
    if (settingFocus != null) LaunchedEffect(settingFocus) {
        pageList.scrollToItem(0)
        repeat(16) {
            kotlinx.coroutines.delay(140)
            if (settingFocus.found.value || !pageList.canScrollForward) return@LaunchedEffect
            pageList.animateScrollBy(pageList.layoutInfo.viewportSize.height * 0.7f)
        }
        // Drawn by a custom control we can't mark: land on the top of the page rather than its end.
        if (!settingFocus.found.value) pageList.scrollToItem(0)
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalSettingFocus provides settingFocus) {
    Column(Modifier.fillMaxSize().testTag("settings_page_${c.name.lowercase()}")) {
        SubPageHeader(title = c.title, onBack = onBack, subtitle = c.group.label)
        LazyColumn(
            Modifier.fillMaxSize(), state = pageList,
            contentPadding = dev.asfakul.yumeiro.ui.components.dockPadding(PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 110.dp)),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item("hero") { CategoryHero(look.icon, look.tint.legibleOnTheme(), c.title, c.summary, c.kana()) }
            when (c) {
                Category.APPEARANCE -> {
                    item("c") { AppearanceSettingsCard() }
                    // 22-Dec item 68 D: provider logos on/off, clear their cache, a manual logo per provider.
                    item("logos") { GroupLabel(tr(R.string.logo_group, "Provider logos")); ProviderLogosCard() }
                    // 22-Dec item 83 E: the winter theme, snow and greeting.
                    item("seasonal") { GroupLabel(tr(R.string.seasonal_group, "Seasonal")); SeasonalCard() }
                }
                Category.LANGUAGE -> item("c") { SettingsCard { LanguageRow() } }
                Category.PRIVACY -> {
                    item("lock") { PrivacyLockSections() }
                    item("perm") { GroupLabel(tr(R.string.permissions, "Permissions")); PermissionsCard(onMediaGranted = onRescanClick) }
                    item("data") { GroupLabel(tr(R.string.clear_data, "Clear data")); PrivacyDataCard(onClearWatchHistory = onClearWatchHistory, onClearListeningHistory = onClearListeningHistory) }
                }
                Category.PROFILES -> {
                    item("p") {
                        GroupLabel(tr(R.string.whos_watching_2, "Who's watching"))
                        SettingsCard { dev.asfakul.yumeiro.ui.screens.profiles.ProfilesSettings(context as? android.app.Activity) }
                    }
                    item("adult") { GroupLabel(tr(R.string.t_18_content_this_profile, "18+ content (this profile)")); OnlineSettingsCard(OnlinePart.ADULT) }
                }
                Category.SYNC -> item("sync") { TvSyncSettings() }
                Category.WHOS_WATCHING -> item("ww") { SettingsCard { dev.asfakul.yumeiro.ui.screens.profiles.WhosWatchingSettings(context as? android.app.Activity) } }
                Category.NETWORK -> {
                    item("c") { NetworkSettingsCard() }
                    if (dev.asfakul.yumeiro.FeatureFlags.on(context, dev.asfakul.yumeiro.FeatureFlags.Flag.APP_PROXY)) item("proxy") { GroupLabel(tr(R.string.proxy, "Proxy")); ProxySettingsCard() }
                    // r58 item 33 (network parity): the user's own WireGuard config and the modern TLS engine.
                    item("wireguard") { GroupLabel("WireGuard"); WireGuardSettingsCard() }
                    item("tls") { GroupLabel(tr(R.string.secure_connections, "Secure connections")); ModernTlsCard() }
                }
                Category.ADDONS -> item("c") { AddonManagerPage() }
                Category.NOTIFICATIONS -> {
                    item("c") { NotificationSettingsCard() }
                    item("push") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.weight(1f)) { GroupLabel(tr(R.string.on_time_alerts, "On-time alerts")) }
                                GuideHelpButton(SetupGuides.unifiedPush)
                            }
                            PushAlertsCard()
                        }
                    }
                }
                Category.BACKGROUND -> item("c") { BackgroundActivityCard(onOpenPage) }
                Category.CRASHES -> item("c") { CrashReportsCard() }
                Category.FORK_STORAGE -> item("storage") { SettingsCard { MediaStorage() } }
                Category.FORK_HOME -> item("shelf") { SettingsCard {
                    MediaOption("shelf", "Seguir viendo y leyendo", "Reúne vídeos y lecturas, con las novedades de hoy primero", Icons.Default.Dashboard)
                } }
                Category.MANGA_READER -> item("reader") {
                    SettingsCard {
                        MediaOption("autoMode", "Modo automático por formato", "Tira vertical para manhwa, manhua y webtoon. Respeta tu elección por obra.", Icons.AutoMirrored.Filled.MenuBook)
                        MediaOption("continuous", "Transición continua en webtoon", "Precarga el capítulo siguiente y sigue leyendo sin salir de la tira.", Icons.AutoMirrored.Filled.MenuBook)
                    }
                    SettingsCard { dev.asfakul.yumeiro.ui.screens.manga.MangaReaderDefaults() }
                }
                Category.PLAYER -> {
                    item("next") { SettingsCard { NextOptions() } }
                    item("c") { VideoPlayerSettingsCard() }
                item("seek_preview") { SettingsCard { DownloadSwitch("Vista previa al arrastrar", "preview") } }
                    // PC-1 (owner list 11): the player's buttons are set where the player is (was under Video quality).
                    item("controls") { GroupLabel(tr(R.string.player_controls, "Player controls")); SettingsCard { PlayerControlsCard() } }
                    item("info") { GroupLabel(tr(R.string.player_info_overlay, "Player info overlay")); PlayerInfoOverlayCard() }
                }
                Category.VIDEO_QUALITY -> {
                    item("q") { QualityAndAudioCard() }
                    item("stream") { StreamingCard() }
                    item("torrent") { GroupLabel(tr(R.string.torrent_streaming, "Torrent streaming")); TorrServerCard(); Spacer(Modifier.height(10.dp)); DebridSettingsCard() }
                }
                Category.TITLE_PAGES -> item("tp") { TitlePageSettings() }
                Category.SUBTITLES -> {
                    item("cc") { GroupLabel(tr(R.string.captions, "Captions")); SubtitleDisplayCard() }
                    item("search") { GroupLabel(tr(R.string.subtitle_search, "Subtitle search")); OnlineSettingsCard(OnlinePart.SUBTITLES) }
                    item("skip") { GroupLabel(tr(R.string.intros_and_outros, "Intros and outros")); OnlineSettingsCard(OnlinePart.SKIP) }
                }
                Category.SHORTS -> item("shorts") { SettingsCard { dev.asfakul.yumeiro.ui.screens.shorts.ShortsSettingsPage() } }
                Category.MUSIC -> {
                    item("q") { GroupLabel(tr(R.string.quality, "Quality")); AudioQualityCard() }
                    item("c") {
                        GroupLabel(tr(R.string.sound, "Sound"))
                        SettingsCard {
                        SettingsActionRow(tr(R.string.equalizer_sound_effects, "Equalizer & sound effects"), "5 bands, presets, bass boost and 3D virtualizer", "setting_equalizer_selector") { onNavigateToEqualizer() }
                        Text(stringResource(R.string.songs_already_play_back_to_back),
                            color = TextTertiary, fontSize = 12.sp, modifier = Modifier.padding(vertical = 6.dp))
                        }
                    }
                    item("ym_cache") { GroupLabel(tr(R.string.ym_cache_group, "Offline cache")); SongCacheCard() }
                    item("queue_swipe") { GroupLabel(tr(R.string.fb_queue_group, "Queue")); QueueSwipeCard() }
                    item("lyrics") {
                        GroupLabel(tr(R.string.lyrics_and_scrobbling, "Lyrics and scrobbling"))
                        SettingsCard {
                            LyricsOnlineRow()
                            SettingsDivider()
                            SettingsActionRow(tr(R.string.last_fm_scrobbling, "Last.fm scrobbling"), tr(R.string.sign_in_to_last_fm_in, "Sign in to Last.fm in Tracking"), "music_open_lastfm") { onOpenPage("tracking") }
                        }
                    }
                }
                Category.DOWNLOADS -> {
                    item("storage_link") { SettingsCard {
                        SettingsActionRow("Almacenamiento", "Ver desglose y limpiar en YumePlus", "download_storage") {
                            onOpenCategory(Category.FORK_STORAGE)
                        }
                    } }
                    item("c") { DownloadSettingsCard() }
                    // r62 item 11: the same auto-download card as Downloads -> settings, so settings search finds it.
                    item("a") { dev.asfakul.yumeiro.ui.screens.downloads.AutoDownloadSection() }
                    item("v") { GroupLabel(tr(R.string.private_downloads, "Private downloads")); SettingsCard { PrivateDownloadsRows() } }
                }
                Category.LIBRARY -> {
                    item("c") {
                        GroupLabel(tr(R.string.hub_device, "On this device"))
                        SettingsCard {
                            SettingsActionRow(tr(R.string.rescan_this_device, "Rescan this device"), tr(R.string.look_for_new_music_and_videos, "Look for new music and videos right now"), "setting_manual_rescan") { onRescanClick() }
                            Text(stringResource(R.string.yumeiro_reads_androids_media_index_every),
                                color = TextTertiary, fontSize = 12.sp, modifier = Modifier.padding(vertical = 6.dp))
                        }
                    }
                    item("hub") { SettingsHub("library", libraryGroups(), onOpenCategory) } // 22-Dec item 66 C
                }
                Category.NETWORK -> {
                    item("c") { NetworkSettingsCard() }
                    if (dev.asfakul.yumeiro.FeatureFlags.on(context, dev.asfakul.yumeiro.FeatureFlags.Flag.APP_PROXY)) item("proxy") { GroupLabel(tr(R.string.proxy, "Proxy")); ProxySettingsCard() }
                    // r58 item 33 (network parity): the user's own WireGuard config and the modern TLS engine.
                    item("wireguard") { GroupLabel("WireGuard"); WireGuardSettingsCard() }
                    item("tls") { GroupLabel(tr(R.string.secure_connections, "Secure connections")); ModernTlsCard() }
                }
                Category.PRIVACY -> {
                    item("lock") { PrivacyLockSections() }
                    item("perm") { GroupLabel(tr(R.string.permissions, "Permissions")); PermissionsCard(onMediaGranted = onRescanClick) }
                    item("feedback") { GroupLabel(tr(R.string.fb_manage, "Manage my feedback")); ManageFeedbackCard() } // 22-Dec item 63
                    item("data") { GroupLabel(tr(R.string.clear_data, "Clear data")); PrivacyDataCard(onClearWatchHistory = onClearWatchHistory, onClearListeningHistory = onClearListeningHistory) }
                }
                Category.UPDATES -> item("c") { UpdateSettingsCard() }
                Category.ADDONS -> {
                    item("hub") { SettingsHub("addons", addonGroups(), onOpenCategory) } // 22-Dec item 66 B
                    item("c") { GroupLabel(tr(R.string.hub_manage_addons, "Manage add-ons")); AddonManagerPage() }
                }
                Category.CRASHES -> {
                    item("c") { CrashReportsCard() }
                    item("health") { FeatureHealthCard() } // 22-Dec item 72
                }
                Category.ABOUT -> {
                    item("dev") { DeveloperCard() }
                    item("social") { GroupLabel(tr(R.string.community, "Community")); SocialMediaCard() }
                    item("support") { GroupLabel(tr(R.string.support_yumeiro, "Support YumePlus")); dev.asfakul.yumeiro.ui.screens.extras.SupportYumeiroCard(full = true) }

                    item("credits") { GroupLabel(tr(R.string.data_credits, "Data credits")); DataCreditsCard() }
                }
                Category.UPDATES -> item("c") { UpdateSettingsCard() }
                Category.NAVIGATION -> item("c") { NavigationBarSettingsCard() }
                Category.FORK_METADATA -> item("metadata") { SettingsCard { PlusMetadataSettings() } }
                Category.FORK_UPDATES -> {
                    item("c") { ForkUpdatesCard(onOpenPage) }
                    item("download_folder_repair") { DownloadFolderRepairSettings() }
                }
                // Categories with their own screens never open here; offer the jump just in case.
                else -> item("c") {
                    SettingsCard { SettingsActionRow(tr(R.string.dw_open, "Open %1\$s", c.title), c.summary, "settings_open_${c.name.lowercase()}") { onOpenCategory(c) } }
                }
            }
        }
    }
    }
}

// endregion

/** Required third-party notices (Trakt API Use Policy, TMDB terms), shown in Settings > About. */
@Composable
internal fun DataCreditsCard() {
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    SettingsCard {
        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            Text(tr(R.string.yumeiro_uses_trakt_but_is_not, "YumePlus uses Trakt but is not endorsed or certified by Trakt."),
                color = TextSecondary, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.testTag("about_trakt_notice"))
            androidx.compose.material3.TextButton(onClick = { runCatching { uri.openUri("https://trakt.tv") } },
                modifier = Modifier.testTag("about_trakt_link")) { Text("trakt.tv", color = SpotifyGreen, fontSize = 13.sp) }
            Text(tr(R.string.data_tmdb_this_product_uses_the, "Data: TMDB. This product uses the TMDB API but is not endorsed or certified by TMDB."),
                color = TextSecondary, fontSize = 13.sp, lineHeight = 18.sp)
        }
    }
}

// region shared rows (used by every settings card)

@Composable
fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
    enabled: Boolean = true,
    showNew: Boolean = false,
) {
    Row(
        modifier = Modifier.fillMaxWidth().settingFocus(title).heightIn(min = 56.dp).clip(yuRound(12))
            .clickable(enabled = enabled) { onCheckedChange(!checked) }.padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = title, color = if (enabled) TextPrimary else TextSecondary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp)
                if (showNew) NewFeatureDot(Modifier.padding(start = 6.dp))
            }
            Spacer(modifier = Modifier.height(2.dp))
            if (subtitle.isNotEmpty()) Text(text = subtitle, color = TextTertiary, fontSize = 12.5.sp, lineHeight = 17.sp)
        }
        Spacer(modifier = Modifier.width(14.dp))
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            colors = dev.asfakul.yumeiro.ui.theme.yumeSwitchColors(),
            modifier = Modifier.testTag(testTag),
        )
    }
}

@Composable
fun SettingsDivider() {
    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(0.5.dp).background(TextTertiary.copy(alpha = 0.16f)))
}

// endregion

/** One-shot request to open Settings on a given [SettingsCatalog.Category] (by enum name). */
object SettingsLaunch {
    // Round 8: a StateFlow instead of a one-shot field. Settings is reused from the back stack
    // (SubNav pops back to it), so a request made while it already existed was never read and
    // shortcuts like Home → Theme / DNS landed on the Settings list instead of the category.
    private val _pending = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    val pending: kotlinx.coroutines.flow.StateFlow<String?> = _pending
    fun request(category: SettingsCatalog.Category) { _pending.value = category.name }
    fun take(): String? = _pending.value.also { _pending.value = null }
    fun consume(name: String) { _pending.compareAndSet(name, null) }
}

private const val REPAIR_FOLDER_LABEL = "Reparar carpeta seleccionada"
private const val REPAIR_LOG_LABEL = "Registro de reparadores"


@Composable
private fun DownloadFolderRepairSettings() {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf<String?>(null) }
    var logOpen by remember { mutableStateOf(false) }
    val scroll = androidx.compose.foundation.rememberScrollState()

    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        androidx.compose.material3.TextButton(enabled = !busy, onClick = {
            FeatureNovelties.markSeen(context, FeatureNovelty.FOLDER_REPAIR)
            busy = true
            scope.launch {
                try {
                    report = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        dev.asfakul.yumeiro.storage.DownloadFolderRepair.run(context) + "\n\nEl detalle está en «Registro de reparadores»."
                    }
                } finally {
                    busy = false
                }
            }
        }) {
            Text(REPAIR_FOLDER_LABEL)
            if (FeatureNovelties.hasUnseen(listOf(FeatureNovelty.FOLDER_REPAIR))) NewFeatureDot(Modifier.padding(start = 6.dp))
        }
        androidx.compose.material3.TextButton(onClick = {
            FeatureNovelties.markSeen(context, FeatureNovelty.REPAIR_LOG)
            logOpen = true
        }) {
            Text(REPAIR_LOG_LABEL)
            if (FeatureNovelties.hasUnseen(listOf(FeatureNovelty.REPAIR_LOG))) NewFeatureDot(Modifier.padding(start = 6.dp))
        }
    }
    if (logOpen) RepairLogDialog { logOpen = false }
    report?.let { detail ->
        dev.asfakul.yumeiro.ui.components.TsukiDialog(
            onDismissRequest = { report = null },
            title = { Text(REPAIR_LOG_LABEL) },
            text = { Text(detail, modifier = Modifier.heightIn(max = 320.dp).verticalScroll(scroll)) },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { report = null }) { Text(stringResource(R.string.done)) } },
        )
    }
}

@Composable
private fun PlusMetadataSettings() {
    val settings = dev.asfakul.yumeiro.cache.DataCache.Settings
    val context = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.LaunchedEffect(context) { settings.init(context) }
    Column(Modifier.fillMaxWidth().padding(12.dp)) {
        val enricher = dev.asfakul.yumeiro.online.meta.EpisodeMetadataEnricher
        val prefs = remember(context) { enricher.preferences(context) }
        var enabled by remember(prefs) { mutableStateOf(prefs.getBoolean(enricher.ENABLED, true)) }
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Info, null)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text("Enriquecer episodios automáticamente")
                Text("Completa títulos, miniaturas, sinopsis y fechas que falten.", fontSize = 12.sp)
            }
            Switch(checked = enabled, onCheckedChange = {
                enabled = it
                prefs.edit().putBoolean(enricher.ENABLED, it).apply()
            })
        }
        dev.asfakul.yumeiro.cache.DataCache.Settings.Notice.entries.forEach { notice ->
            val label = if (notice == dev.asfakul.yumeiro.cache.DataCache.Settings.Notice.ANIME)
                R.string.plus_anime_notice else R.string.plus_manga_notice
            PlusChoices(label, settings.duration(notice), listOf(3, 4, 5, 8, 10), "s") { settings.duration(notice, it) }
        }
        val policy = dev.asfakul.yumeiro.online.meta.MetadataPolicy
        PlusChoices(R.string.plus_metadata_interval, policy.days(context), policy.intervals, "días") {
            prefs.edit().putInt("days", it).apply()
        }
        for ((key, label) in listOf("remember_category" to "Recordar última categoría", "source_badge" to "Mostrar insignia de fuente")) {
            var selected by remember(key) { mutableStateOf(prefs.getBoolean(key, key == "source_badge")) }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f))
                Switch(checked = selected, onCheckedChange = {
                    selected = it
                    prefs.edit().putBoolean(key, it).apply()
                })
            }
        }
        var confirm by remember { mutableStateOf(false) }
        var usage by remember { mutableStateOf("Calculando…") }
        androidx.compose.runtime.LaunchedEffect(Unit) {
            usage = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val sizes = dev.asfakul.yumeiro.cache.DataCache.namespaceSizes().orEmpty()
                val bytes = policy.namespaces.sumOf { sizes[it] ?: 0L }
                "Metadatos y episodios · ${bytes / 1024} KiB"
            }
        }
        Text(usage)
        androidx.compose.material3.TextButton(onClick = { confirm = true }) { Text("Limpiar caché de metadatos") }
        if (confirm) androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("¿Limpiar los metadatos locales?") },
            text = { Text("Se conservan las descargas y las copias exportadas a la carpeta seleccionada.") },
            confirmButton = { androidx.compose.material3.TextButton(onClick = {
                confirm = false
                policy.clear()
                usage = "Caché local limpiada"
            }) { Text("Limpiar") } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { confirm = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun PlusChoices(label: Int, initial: Int, values: List<Int>, unit: String, save: (Int) -> Unit) {
    val selected = remember(label) { androidx.compose.runtime.mutableIntStateOf(initial) }
    Text(androidx.compose.ui.res.stringResource(label), color = TextPrimary)
    androidx.compose.foundation.lazy.LazyRow {
        items(values.size, key = { values[it] }) { i ->
            val value = values[i]
            androidx.compose.material3.FilterChip(
                selected = selected.intValue == value,
                onClick = { save(value); selected.intValue = value },
                label = { Text(if (value == 0) "Solo manual" else "$value $unit") }, modifier = Modifier.padding(end = 6.dp),
            )
        }
    }
}

@Composable
private fun MediaOption(key: String, title: String, hint: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("plus_media", 0) }
    var enabled by remember(key) { mutableStateOf(prefs.getBoolean(key, true)) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = TextSecondary, modifier = Modifier.padding(end = 12.dp))
        SettingsToggleRow(title, hint, enabled, {
            enabled = it
            prefs.edit().putBoolean(key, it).apply()
        }, "plus_$key")
    }
}

@Composable
private fun NextOptions() {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("plus_media", 0) }
    val auto by dev.asfakul.yumeiro.ui.screens.watch.WatchPrefs.autoNext.collectAsState()
    var seconds by remember { mutableStateOf(prefs.getInt("seconds", 10)) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.PlayCircle, null, tint = TextSecondary, modifier = Modifier.padding(end = 12.dp))
        SettingsToggleRow("Reproducción automática", "Continúa con el siguiente vídeo de la cola", auto,
            { dev.asfakul.yumeiro.ui.screens.watch.WatchPrefs.setAutoNext(context, it) }, "plus_auto")
    }
    MediaOption("next", "Siguiente episodio", "Anticipa la reproducción automática durante el ending o al final del episodio", Icons.Default.PlayCircle)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.PlayCircle, null, tint = TextSecondary, modifier = Modifier.padding(end = 12.dp))
        SettingsActionRow("Cuenta regresiva · $seconds s", "Toca para alternar entre 5, 10, 15, 20, 30 y 60 segundos", "plus_seconds") {
            seconds = listOf(5, 10, 15, 20, 30, 60).firstOrNull { it > seconds } ?: 5
            prefs.edit().putInt("seconds", seconds).apply()
        }
    }
}
