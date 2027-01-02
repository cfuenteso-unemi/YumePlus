/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens

import androidx.compose.ui.draw.drawBehind
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.ui.screens.watch.StreamPlayerOverlay
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import dev.asfakul.yumeiro.ui.components.Suggestion.Kind as SuggestionKind
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import dev.asfakul.yumeiro.ui.screens.video.notPlacedWhen
import androidx.compose.ui.graphics.graphicsLayer
import dev.asfakul.yumeiro.ui.theme.pageBackground
import dev.asfakul.yumeiro.ui.components.greetingForNow
import androidx.compose.ui.graphics.Color
import android.Manifest
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.EnterTransition
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import dev.asfakul.yumeiro.data.model.AudioTrack
import dev.asfakul.yumeiro.ui.components.AddToPlaylistDialog
import dev.asfakul.yumeiro.ui.components.MTBottomBar
import dev.asfakul.yumeiro.ui.components.MTTopBar
import dev.asfakul.yumeiro.ui.components.ManageHiddenFoldersDialog
import dev.asfakul.yumeiro.ui.components.MiniPlayerBar
import dev.asfakul.yumeiro.ui.components.SongActionBottomSheet
import dev.asfakul.yumeiro.ui.components.SongDetailsDialog
import dev.asfakul.yumeiro.ui.components.VideoDetailsDialog
import dev.asfakul.yumeiro.ui.navigation.Screen
import dev.asfakul.yumeiro.ui.navigation.bottomNavItems
import dev.asfakul.yumeiro.ui.screens.stream.StreamScreen
import dev.asfakul.yumeiro.ui.screens.stream.PlaylistDetailScreen
import dev.asfakul.yumeiro.ui.screens.stream.PlaylistMarketScreen
import dev.asfakul.yumeiro.ui.components.AppMessageHost
import androidx.navigation.NavType
import androidx.navigation.navArgument
import dev.asfakul.yumeiro.stream.IncomingMedia
import dev.asfakul.yumeiro.stream.toVideoItem
import dev.asfakul.yumeiro.ui.theme.ForceDarkTheme
import dev.asfakul.yumeiro.ui.screens.equalizer.EqualizerScreen
import dev.asfakul.yumeiro.ui.screens.home.HomeScreen
import dev.asfakul.yumeiro.ui.screens.library.LibraryScreen
import dev.asfakul.yumeiro.ui.screens.music.MusicScreen
import dev.asfakul.yumeiro.ui.screens.music.musicSourceTitle
import dev.asfakul.yumeiro.ui.screens.player.NowPlayingScreen
import dev.asfakul.yumeiro.ui.screens.settings.SettingsScreen
import dev.asfakul.yumeiro.ui.screens.splash.SplashScreen
import dev.asfakul.yumeiro.ui.screens.video.VideoPlayerModal
import dev.asfakul.yumeiro.ui.screens.video.VideoScreen
import dev.asfakul.yumeiro.ui.screens.online.ExtensionMarketScreen
import dev.asfakul.yumeiro.ui.screens.online.ExtensionsScreen
import dev.asfakul.yumeiro.ui.screens.online.OnlineDetailScreen
import dev.asfakul.yumeiro.ui.screens.online.OnlineHomeScreen
import dev.asfakul.yumeiro.ui.screens.online.OnlineSearchScreen
import dev.asfakul.yumeiro.ui.screens.online.OnlinePlayerOverlay
import dev.asfakul.yumeiro.ui.screens.online.OfflineSkipOverlay
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.ui.theme.DarkBackground
import dev.asfakul.yumeiro.ui.viewmodel.MainViewModel
import dev.asfakul.yumeiro.update.ui.UpdateHost

@Composable
fun MTPlayerApp(
    viewModel: MainViewModel,
    navController: NavHostController = rememberNavController()
) {
    val mangaAdvisoryHandoff = remember { mutableStateOf<Pair<String, dev.asfakul.yumeiro.online.meta.MangaFacts.Info>?>(null) }
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val navRoute = navBackStackEntry?.destination?.route ?: Screen.Home.route
    // Bottom-bar tabs are pages of one pager on the Home destination (finger-following swipe).
    // Settings → Navigation bar decides which tabs the bar shows; tabs hidden from the bar stay
    // as pages after the shown ones, so Home's shortcuts into them keep working.
    val navContext = LocalContext.current
    remember(navContext) { dev.asfakul.yumeiro.ui.navigation.NavPrefs.init(navContext); 0 }
    val navConfig by dev.asfakul.yumeiro.ui.navigation.NavPrefs.config.collectAsState()
    val pageItems = remember(navConfig) {
        dev.asfakul.yumeiro.ui.navigation.NavPrefs.tabItems(navConfig) + bottomNavItems.filter { it.route !in navConfig.tabs }
    }
    val barItems = remember(navConfig) { dev.asfakul.yumeiro.ui.navigation.NavPrefs.barItems(navConfig) }
    val pageItemsNow by androidx.compose.runtime.rememberUpdatedState(pageItems)
    val tabPager = rememberPagerState { bottomNavItems.size }
    // r53 item 2: a tab switched off in Settings stays a page (Home shortcuts open it) but is not part of the bar's
    // swipe: the pager may rest on it only when a shortcut asked for it ([askedTop]).
    val navTabsNow by androidx.compose.runtime.rememberUpdatedState(navConfig.tabs)
    val askedTop = remember { arrayOfNulls<String>(1) }
    LaunchedEffect(tabPager) {
        androidx.compose.runtime.snapshotFlow { tabPager.settledPage }.collect {
            TabPagerProbe.page = it; android.util.Log.i("YuGateTab", "settled page $it")
            val route = pageItemsNow.getOrNull(it)?.route ?: return@collect
            val back = dev.asfakul.yumeiro.ui.navigation.NavPrefs.hiddenPageBack(pageItemsNow.map { i -> i.route }, navTabsNow, it, askedTop[0])
            if (route in navTabsNow) askedTop[0] = null
            else if (back != null) { android.util.Log.i("YuGateTab", "page $route is off the bar: back to $back"); runCatching { tabPager.animateScrollToPage(back) } }
        }
    }
    // r53 item 2: the tab on screen was just switched off (Settings, profile change): show the first tab of the bar.
    LaunchedEffect(navConfig.tabs) {
        askedTop[0] = null
        androidx.compose.runtime.withFrameNanos { }
        androidx.compose.runtime.withFrameNanos { }
        val route = pageItemsNow.getOrNull(tabPager.currentPage)?.route
        if (route != null && route !in navConfig.tabs && navConfig.tabs.isNotEmpty()) {
            android.util.Log.i("YuGateTab", "tab $route switched off: first tab")
            tabPager.requestScrollToPage(0)
        }
    }
    val tabScope = rememberCoroutineScope()
    // R15 (run 43650046635): the tab pager must never rest between two pages. With nothing
    // dragging or animating it, an offset left over (a fling cut short by a focus move) is settled
    // to the nearest page, so the next focus move cannot start a tug-of-war with it.
    LaunchedEffect(tabPager) {
        androidx.compose.runtime.snapshotFlow {
            tabPager.isScrollInProgress to (kotlin.math.abs(tabPager.currentPageOffsetFraction) > 0.001f)
        }.collect { (moving, between) ->
            if (!moving && between) {
                kotlinx.coroutines.delay(200)
                if (!tabPager.isScrollInProgress && kotlin.math.abs(tabPager.currentPageOffsetFraction) > 0.001f) {
                    runCatching { tabPager.animateScrollToPage(tabPager.currentPage) }
                }
            }
        }
    }
    // Fade-through state for far tab jumps (see navigateTop).
    val tabFade = remember { androidx.compose.animation.core.Animatable(1f) }
    val tabShift = remember { androidx.compose.animation.core.Animatable(0f) }
    val reducedMotionNow = remember { dev.asfakul.yumeiro.ui.components.isReducedMotion(navContext) }
    /** The visible top-level page: the pager's tab on the root, otherwise the navigation route. */
    val currentRoute = if (navRoute == Screen.Home.route) pageItems.getOrNull(tabPager.currentPage)?.route ?: Screen.Home.route else navRoute
    val context = LocalContext.current

    // Splash is an overlay instead of a navigation destination, so the back stack always
    // starts at Home and can never be left in a broken state after navigation.
    // OWN-15: no second logo right after "Who's watching?" (ProfileSession.showLogo).
    var showSplash by rememberSaveable { mutableStateOf(dev.asfakul.yumeiro.ui.screens.splash.SplashGate.shouldShow(dev.asfakul.yumeiro.ui.screens.profiles.ProfileSession.showLogo())) }
    // ST-18: on a cold start the opaque splash covers Home for at least 900 ms. Home's content then
    // joins one frame later, so the first frame is the splash and the app shell instead of the whole
    // Home page (traces 44185180596: frame 1 4.2–4.5 s, most of it the RenderThread's first flush of
    // everything drawn under the splash). Fixed per composition: a recreate (splash already gone)
    // composes Home at once, so restored scroll state and focus are unchanged.
    val homeUnderColdSplash = remember { showSplash }

    // One navigation entry point for every top-level destination (bottom bar and the quick
    // access cards). Home is always the root of the back stack: going "home" pops back to it
    // instead of restoring a saved state, which previously re-opened the last tab and made the
    // Home tab look dead.
    // The running tab jump (slide or fade-through), so Back can cancel it instead of racing it.
    val tabJump = remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    // TV-FP-1: user drags on the tab pager (a retry never fights the user's own swipe).
    val tabJumpHold = remember { dev.asfakul.yumeiro.FeatureFlags.on(navContext, dev.asfakul.yumeiro.FeatureFlags.Flag.TAB_JUMP_HOLD) }
    val tabDrags = remember { androidx.compose.runtime.mutableIntStateOf(0) }
    LaunchedEffect(tabPager) {
        tabPager.interactionSource.interactions.collect { if (it is androidx.compose.foundation.interaction.DragInteraction.Start) tabDrags.intValue++ }
    }
    val navigateTop: (String) -> Unit = remember(navController, tabPager, tabFade, tabShift, tabJumpHold) {
        { asked ->
            // r31 §3: Home is now Yumix, the first page (old "home" requests land there).
            val route = if (asked == Screen.Home.route) Screen.Videos.route else asked
            // r28 item 9: coming back to Home from a page, Home itself slides in; the pager is set to the tab while it
            // is still off screen instead of also sliding / fading (two motions at once read as a stutter).
            val fromPage = navController.currentDestination?.route != Screen.Home.route
            runCatching {
                if (navController.currentDestination?.route != Screen.Home.route &&
                    !navController.popBackStack(Screen.Home.route, inclusive = false)
                ) {
                    navController.navigate(Screen.Home.route) { launchSingleTop = true }
                }
            }
            val page = pageItemsNow.indexOfFirst { it.route == route }
            askedTop[0] = route
            android.util.Log.i("YuGateTab", "navigateTop $route → page $page (now ${tabPager.currentPage})")
            if (page >= 0 && page != tabPager.currentPage) tabJump.value?.cancel()
            if (fromPage && page >= 0 && page != tabPager.currentPage) {
                tabFade.let { f -> tabScope.launch { f.snapTo(1f); tabShift.snapTo(0f) } }
                tabJump.value = null
                tabPager.requestScrollToPage(page)
            } else if (page >= 0 && page != tabPager.currentPage) tabJump.value = tabScope.launch {
                // Neighbouring tab: the pager slides. Far tab (Home → Videos / Library, Spaces and
                // dock shortcuts): this used to be scrollToPage, an instant cut with no motion at all,
                // which is why Yumix, YouTube, Live TV and Library felt like "click and load" when
                // opened from Home. Now it fades through: the current page leaves fast, the pager
                // jumps while invisible (no page in between is composed), and the target fades in
                // with a short glide from the side it lives on.
                val dir = if (page > tabPager.currentPage) 1f else -1f
                if (reducedMotionNow && tabJumpHold) {
                    // r56: with animations off (accessibility, and every CI emulator) a far jump used the plain
                    // animateScrollToPage below at Default priority; on TV the focused Home card's bring-into-view
                    // interrupted it on the page in between (TV34 50070921647, TV24 50070938970: Library never opened).
                    // No motion is wanted here anyway, so it snaps with the priority a bring-into-view cannot interrupt.
                    tabPager.scroll(androidx.compose.foundation.MutatePriority.PreventUserInput) { with(tabPager) { updateCurrentPage(page) } }
                } else if (kotlin.math.abs(page - tabPager.currentPage) == 1 || reducedMotionNow) {
                    tabPager.animateScrollToPage(page, animationSpec = androidx.compose.animation.core.tween(360, easing = dev.asfakul.yumeiro.ui.components.YuMotion.Emphasized))
                } else {
                    tabFade.animateTo(0f, androidx.compose.animation.core.tween(110, easing = dev.asfakul.yumeiro.ui.components.YuMotion.EmphasizedAccelerate))
                    if (tabJumpHold) {
                        // TV-FP-1: a focus bring-into-view (Default priority) cannot interrupt this snap.
                        tabPager.scroll(androidx.compose.foundation.MutatePriority.PreventUserInput) { with(tabPager) { updateCurrentPage(page) } }
                    } else {
                        tabPager.scrollToPage(page)
                    }
                    tabShift.snapTo(dir)
                    launch { tabShift.animateTo(0f, androidx.compose.animation.core.tween(320, easing = dev.asfakul.yumeiro.ui.components.YuMotion.Emphasized)) }
                    tabFade.animateTo(1f, androidx.compose.animation.core.tween(240, easing = dev.asfakul.yumeiro.ui.components.YuMotion.Standard))
                }
            }.also { j -> j.invokeOnCompletion { c -> android.util.Log.i("YuGateTab", "jump to $page ended (${c?.javaClass?.simpleName ?: "done"}), page ${tabPager.currentPage}") } }
            if (tabJumpHold && page >= 0 && page != tabPager.currentPage) {
                // TV-FP-1: after the jump, check the page; a jump pulled off its target (not by the user) snaps again.
                val dragsAtStart = tabDrags.intValue
                val jump = tabJump.value
                tabScope.launch {
                    jump?.join()
                    // A far jump cut off mid-fade must not leave the page invisible or shifted.
                    if (tabJump.value === jump && jump?.isCancelled == true) { tabFade.snapTo(1f); tabShift.snapTo(0f) }
                    var retries = 0
                    while (true) {
                        kotlinx.coroutines.delay(300)
                        if (tabJump.value !== jump) { android.util.Log.i("YuGateTab", "jump to $page: a newer jump took over"); break }
                        val dragged = tabDrags.intValue != dragsAtStart
                        if (!dev.asfakul.yumeiro.ui.navigation.TabJump.needsRetry(page, tabPager.currentPage, dragged, retries)) {
                            // r56: why a jump was left where it is (TV34 run 50070921647 stayed on Home with no retry).
                            android.util.Log.i("YuGateTab", "jump to $page check: page ${tabPager.currentPage} dragged=$dragged retries=$retries")
                            break
                        }
                        retries++
                        android.util.Log.i("YuGateTab", "jump to $page landed on ${tabPager.currentPage}: snap again ($retries)")
                        runCatching { tabPager.scroll(androidx.compose.foundation.MutatePriority.PreventUserInput) { with(tabPager) { updateCurrentPage(page) } } }
                    }
                }
            }
        }
    }
    // A page that is already open further down the stack is brought back instead of stacked again:
    // Extensions → Market → "Manage" used to push a second Extensions page (and so on), so Back
    // kept re-opening Extensions as if it had been tapped again.
    val navGuard = remember(navController) { dev.asfakul.yumeiro.ui.navigation.NavGuard() }
    val navGuardOn = remember { dev.asfakul.yumeiro.FeatureFlags.on(context, dev.asfakul.yumeiro.FeatureFlags.Flag.NAV_GUARD) }
    val navigateSub: (String) -> Unit = remember(navController) {
        fun go(route: String) {
            // OWN-1: a second tap on the same route within the guard window is dropped.
            if (!navGuardOn || navGuard.allowPush(route, android.os.SystemClock.uptimeMillis(), navController.currentBackStackEntry?.id)) runCatching {
                if (!(dev.asfakul.yumeiro.ui.navigation.SubNav.reusable(route) && navController.popBackStack(route, inclusive = false))) {
                    navController.navigate(route) { launchSingleTop = true }
                }
                navGuard.pushed(navController.currentBackStackEntry?.id)
            }.onFailure { android.util.Log.w("YuNav", "navigate $route failed on ${Thread.currentThread().name}", it) }
        }
        // r65: a lookup that finishes off the main thread (title page after a catalog search) navigated from a worker
        // thread, which left a half-made back stack entry and crashed when the screen closed. Always the main thread.
        val main = android.os.Handler(android.os.Looper.getMainLooper());
        { route -> if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) go(route) else main.post { go(route) } }
    }
    val popSub: () -> Unit = remember(navController) {
        {
            if (navController.previousBackStackEntry != null) {
                if (!navGuardOn || navGuard.allowPop(android.os.SystemClock.uptimeMillis())) navController.popBackStack()
            }
        }
    }
    // B3 (Beta chapter): while a page slides in, its cards appear with it instead of each running its
    // own entrance animation on top of the page motion (Entrance.quiet).
    androidx.compose.runtime.DisposableEffect(navController) {
        val l = androidx.navigation.NavController.OnDestinationChangedListener { _, _, _ -> dev.asfakul.yumeiro.ui.components.Entrance.quiet() }
        navController.addOnDestinationChangedListener(l)
        onDispose { navController.removeOnDestinationChangedListener(l) }
    }
    LaunchedEffect(tabPager) {
        androidx.compose.runtime.snapshotFlow { tabPager.targetPage }.collect { dev.asfakul.yumeiro.ui.components.Entrance.quiet() }
    }
    // Group W (B13): pages asked for from deep inside a shelf (genres, services, Discover "See all").
    LaunchedEffect(navController) { dev.asfakul.yumeiro.ui.navigation.NavRequests.requests.collect { navigateSub(it) } }
    // Tap on an online title: movies play straight away; series open their episode list.
    val openOnline: (dev.asfakul.yumeiro.online.OnlineItem) -> Unit = remember(navigateSub) {
        { item ->
            // r33 item 31: from Yumix the page opens out of the tapped card; any other way in is the normal push.
            val DL = dev.asfakul.yumeiro.ui.screens.online.DetailLaunch
            if (navController.currentDestination?.route == Screen.Home.route) DL.arm(android.os.SystemClock.uptimeMillis()) else DL.clear()
            dev.asfakul.yumeiro.online.OnlineSession.open(context, item) { navigateSub(Screen.OnlineTitle.route(it.api, it.url)) }
        }
    }

    // 22-Dec item 15: a Library poster always opens the title page first (a film no longer starts at once); Play
    // there searches the sources.
    val openOnlinePage: (dev.asfakul.yumeiro.online.OnlineItem) -> Unit = remember(navigateSub) {
        { item ->
            dev.asfakul.yumeiro.ui.screens.online.DetailLaunch.clear()
            dev.asfakul.yumeiro.online.OnlineSession.open(context, item, pageFirst = true) { navigateSub(Screen.OnlineTitle.route(it.api, it.url)) }
        }
    }

    // B20: a For You / Similar pick opens its catalog title page (films, series, anime found by name and year);
    // otherwise the installed sources are searched by its name, so availability is never claimed without a search.
    val recScope = androidx.compose.runtime.rememberCoroutineScope()
    val openRec: (dev.asfakul.yumeiro.intel.Discovery.Rec) -> Unit = remember(navigateSub) {
        { r ->
            recScope.launch {
                val item = dev.asfakul.yumeiro.intel.Discovery.resolve(r)
                when {
                    item != null -> navigateSub(Screen.OnlineTitle.route(item.api, item.url))
                    r.category == dev.asfakul.yumeiro.intel.MediaCategory.MANGA -> { dev.asfakul.yumeiro.ui.screens.intel.IntelSearchPending.manga = r.title; navigateSub(Screen.Manga.route) }
                    r.category == dev.asfakul.yumeiro.intel.MediaCategory.NOVEL -> { dev.asfakul.yumeiro.ui.screens.intel.IntelSearchPending.novel = r.title; navigateSub(Screen.Novels.route) }
                    else -> { dev.asfakul.yumeiro.ui.screens.online.OnlineSearchPending.query = r.title; navigateSub(Screen.OnlineSearch.route) }
                }
            }
        }
    }

    /** A poster of a tracker's list (Tracking page, Library's Tracking row): manga → manga search; else its page first. */
    val openTracked: (dev.asfakul.yumeiro.tracking.TrackerLists.Entry) -> Unit = remember(navigateSub) {
        { e ->
            if (e.kind == dev.asfakul.yumeiro.tracking.TrackerLists.Kind.MANGA) {
                dev.asfakul.yumeiro.ui.screens.intel.IntelSearchPending.manga = e.title; navigateSub(Screen.Manga.route)
            } else recScope.launch {
                // 22-Dec item 15: the title's page first (Play there searches the sources); a search only when the
                // catalog has no such title or can't be reached.
                val item = dev.asfakul.yumeiro.intel.Discovery.catalogFor(e)
                if (item != null) navigateSub(Screen.OnlineTitle.route(item.api, item.url))
                else { dev.asfakul.yumeiro.ui.screens.online.OnlineSearchPending.query = e.title; navigateSub(Screen.OnlineSearch.route) }
            }
        }
    }

    // B21: the assistant space, opened for a category (null = everything) from every section.
    val openAssistant: (dev.asfakul.yumeiro.intel.MediaCategory?) -> Unit = remember(navigateSub) {
        { c -> navigateSub(Screen.Assistant.route(c?.code)) }
    }
    val aiProfile by dev.asfakul.yumeiro.profiles.Profiles.currentFlow.collectAsStateWithLifecycle()
    var lastLibrary by rememberSaveable(aiProfile) { mutableStateOf("MANGA") }
    var lastVideo by rememberSaveable(aiProfile) { mutableStateOf("VIDEO") }
    LaunchedEffect(currentRoute, aiProfile) {
        when (currentRoute) {
            Screen.Anime.route -> lastVideo = "VIDEO"
            Screen.Streaming.route -> lastVideo = "STREAMING"
            Screen.Library.route -> lastLibrary = lastVideo
        }
    }
    // Re-read on a profile switch: each profile has its own provider and key.
    androidx.compose.runtime.LaunchedEffect(aiProfile) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { dev.asfakul.yumeiro.intel.ai.AiSettings.get(context) } }
    val aiConfig by dev.asfakul.yumeiro.intel.ai.AiSettings.config.collectAsStateWithLifecycle()

    // Extensions that open another title (CloudStream's loadResult) land on our title page.
    androidx.compose.runtime.DisposableEffect(navigateSub) {
        com.lagradost.cloudstream3.utils.AppContextUtils.opener = { url, api, _ -> navigateSub(Screen.OnlineTitle.route(api, url)) }
        onDispose { com.lagradost.cloudstream3.utils.AppContextUtils.opener = null }
    }
    // "Resume" on the home-screen widget.
    LaunchedEffect(openOnline) {
        dev.asfakul.yumeiro.widget.TitleNav.pending.collect { item ->
            if (item != null) { dev.asfakul.yumeiro.widget.TitleNav.consumed(); openOnline(item) }
        }
    }

    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val positionState = viewModel.playbackPositionMs.collectAsStateWithLifecycle()
    val positionProvider: () -> Long = remember(positionState) { { positionState.value } }
    val equalizerState by viewModel.equalizerState.collectAsStateWithLifecycle()
    val isNowPlayingExpanded by viewModel.isNowPlayingExpanded.collectAsStateWithLifecycle()
    val actionTrack by viewModel.actionTrack.collectAsStateWithLifecycle()
    val showAddToPlaylistDialog by viewModel.showAddToPlaylistDialog.collectAsStateWithLifecycle()
    val pendingPlaylistTrackIds by viewModel.pendingPlaylistTrackIds.collectAsStateWithLifecycle()

    val stats by viewModel.storageStats.collectAsStateWithLifecycle()
    val filteredTracks by viewModel.filteredAudioTracks.collectAsStateWithLifecycle()
    val rawTracks by viewModel.rawAudioTracks.collectAsStateWithLifecycle()
    val albums by viewModel.filteredAlbums.collectAsStateWithLifecycle()
    val artists by viewModel.filteredArtists.collectAsStateWithLifecycle()
    val folders by viewModel.filteredFolders.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val recentlyPlayed by viewModel.recentlyPlayedTracks.collectAsStateWithLifecycle()
    val mostPlayed by viewModel.mostPlayedTracks.collectAsStateWithLifecycle()

    val filteredVideos by viewModel.filteredVideoItems.collectAsStateWithLifecycle()
    // Issue #91: the local library groups device videos into titles (hidden folders too).
    val allDeviceVideos by viewModel.rawVideoItems.collectAsStateWithLifecycle()
    LaunchedEffect(allDeviceVideos) { dev.asfakul.yumeiro.library.LocalLibrary.deviceVideos.value = allDeviceVideos }
    val showDeviceVideos = dev.asfakul.yumeiro.ui.screens.library.rememberShowDeviceVideos()
    var addToTitle by remember { mutableStateOf<Pair<List<dev.asfakul.yumeiro.library.LocalLibrary.Linked>, String>?>(null) }
    val videoFolders by viewModel.videoFolders.collectAsStateWithLifecycle()
    val continueWatchingVideos by viewModel.continueWatchingVideos.collectAsStateWithLifecycle()
    val recentlyWatchedVideos by viewModel.recentlyWatchedVideos.collectAsStateWithLifecycle()
    val favoriteVideos by viewModel.favoriteVideos.collectAsStateWithLifecycle()
    val hiddenVideoFolderPaths by viewModel.hiddenVideoFolderPaths.collectAsStateWithLifecycle()
    val videoSort by viewModel.videoSort.collectAsStateWithLifecycle()
    val isVideoGridView by viewModel.isVideoGridView.collectAsStateWithLifecycle()
    val selectedVideoFolder by viewModel.selectedVideoFolder.collectAsStateWithLifecycle()
    val activePlayingVideo by viewModel.activePlayingVideo.collectAsStateWithLifecycle()
    var videoMinimized by rememberSaveable { mutableStateOf(false) }
    // "View downloads" after starting a download, the download notification, Home and Library open
    // the Downloads page. R15: a playing video moves to the floating player first (it used to stay
    // full screen on top, so Downloads opened hidden behind it).
    val latestPlaying = androidx.compose.runtime.rememberUpdatedState(activePlayingVideo)
    LaunchedEffect(navigateSub) {
        dev.asfakul.yumeiro.ui.screens.downloads.DownloadsNav.requests.collect {
            if (it != 0L) {
                if (latestPlaying.value != null) videoMinimized = true
                navigateSub(Screen.Downloads.route); dev.asfakul.yumeiro.ui.screens.downloads.DownloadsNav.consumed()
            }
        }
    }
    // r53 item 27: YTG Cloud opened from the download popup, Library or Downloads.
    LaunchedEffect(navigateSub) {
        dev.asfakul.yumeiro.cloud.CloudNav.requests.collect { if (it != null) { navigateSub(Screen.Cloud.route); dev.asfakul.yumeiro.cloud.CloudNav.consumed() } }
    }
    // Item 50: a tap on the playing notification brings that player back full screen.
    val latestTrack = androidx.compose.runtime.rememberUpdatedState(playbackState.currentTrack)
    LaunchedEffect(Unit) {
        dev.asfakul.yumeiro.ui.navigation.PlayerNav.requests.collect { k ->
            when (k) {
                null -> Unit
                dev.asfakul.yumeiro.ui.navigation.PlayerNav.Kind.VIDEO -> { if (latestPlaying.value != null) videoMinimized = false; dev.asfakul.yumeiro.ui.navigation.PlayerNav.consumed() }
                dev.asfakul.yumeiro.ui.navigation.PlayerNav.Kind.MUSIC -> { if (latestTrack.value != null) viewModel.openNowPlaying(); dev.asfakul.yumeiro.ui.navigation.PlayerNav.consumed() }
            }
        }
    }
    val videoForDetails by viewModel.videoForDetails.collectAsStateWithLifecycle()
    val showManageHiddenFoldersDialog by viewModel.showManageHiddenFoldersDialog.collectAsStateWithLifecycle()

    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val trackSort by viewModel.trackSort.collectAsStateWithLifecycle()
    val activeMusicTab by viewModel.activeMusicTab.collectAsStateWithLifecycle()
    val activeVideoTab by viewModel.activeVideoTab.collectAsStateWithLifecycle()

    val isSelectionMode by viewModel.isSelectionMode.collectAsStateWithLifecycle()
    val selectedTrackIds by viewModel.selectedTrackIds.collectAsStateWithLifecycle()

    var trackForDetailsDialog by remember { mutableStateOf<AudioTrack?>(null) }

    // Permissions launcher for Android media access & notifications
    var permissionAskedAt by remember { mutableLongStateOf(0L) }
    var startupPermissionsDone by rememberSaveable { mutableStateOf(false) }
    // G6-SP1: Music needs the audio permission itself (videos allowed is not music access). Read off
    // the main thread at start, on every resume (back from Android settings) and after each answer;
    // null until read, so the card never flashes.
    var audioAccess by remember { mutableStateOf<Boolean?>(null) }
    var audioCheck by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var musicAccessAsked by remember { mutableStateOf(false) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { audioCheck++; onPauseOrDispose { } }
    LaunchedEffect(audioCheck) {
        val now = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            dev.asfakul.yumeiro.ui.screens.extras.PermissionCenter.audioAllowed(context)
        }
        // Allowed outside the app (Android settings): scan now instead of after a restart.
        if (audioAccess == false && now) viewModel.onPermissionResult(true, false)
        audioAccess = now
    }
    val permissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        // A result that comes back almost instantly means Android didn't show its dialog (asked
        // before / blocked); then our own "Turn on notifications" card may explain. If the user
        // really saw the system dialog, don't ask again in this version.
        if (Manifest.permission.POST_NOTIFICATIONS in results && SystemClock.elapsedRealtime() - permissionAskedAt > 600) {
            dev.asfakul.yumeiro.ui.screens.extras.PermissionCenter.markNotificationsPrompted(context)
        }
        startupPermissionsDone = true
        val mediaGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            results[Manifest.permission.READ_MEDIA_AUDIO] == true ||
                results[Manifest.permission.READ_MEDIA_VIDEO] == true ||
                hasMediaPermission(context)
        } else {
            results[Manifest.permission.READ_EXTERNAL_STORAGE] == true
        }
        viewModel.onPermissionResult(mediaGranted, false)
        audioCheck++
        val audioPerm = dev.asfakul.yumeiro.ui.screens.extras.PermissionCenter.audioPermission()
        if (musicAccessAsked && audioPerm in results) {
            musicAccessAsked = false
            if (results[audioPerm] != true) dev.asfakul.yumeiro.ui.screens.extras.PermissionCenter.explainDenied(context, audioPerm, tr(R.string.music_access, "Music access"))
        }
    }

    LaunchedEffect(startupPermissionsDone) {
        if (!startupPermissionsDone || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return@LaunchedEffect
        var requested = false
        dev.asfakul.yumeiro.sources.manga.MangaOffline.notificationRequests.collect {
            if (!requested && dev.asfakul.yumeiro.ui.screens.extras.PermissionCenter.shouldPromptNotifications(context)) {
                requested = true
                permissionAskedAt = SystemClock.elapsedRealtime()
                permissionsLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
            }
        }
    }

    // Videos opens on Hues when there is a network, otherwise on device videos. It follows the
    // connection until the user picks a source themselves; from then on their choice sticks.
    var videoSourcePicked by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var videoSource by androidx.compose.runtime.saveable.rememberSaveable {
        mutableStateOf(dev.asfakul.yumeiro.ui.screens.online.VideoSource.defaultFor(dev.asfakul.yumeiro.network.Connectivity.isOnline(context)))
    }
    LaunchedEffect(Unit) {
        dev.asfakul.yumeiro.network.Connectivity.online.collect { online ->
            if (!videoSourcePicked) videoSource = dev.asfakul.yumeiro.ui.screens.online.VideoSource.defaultFor(online)
        }
    }
    // Music modes: on device · online (YouTube Music) · mix of both. Saved as a key string.
    // Round 13: Online when there is internet, On device when not, switching by itself as the
    // connection changes. Once the user picks a mode it sticks, except that losing the connection
    // always leaves Online for On device (Online cannot play anything offline).
    // G6-MO1: the mode the user picked (key), null until they pick one.
    var musicModePicked by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var musicModeKey by androidx.compose.runtime.saveable.rememberSaveable {
        mutableStateOf(dev.asfakul.yumeiro.ui.screens.music.MusicMode.defaultFor(dev.asfakul.yumeiro.network.Connectivity.isOnline(context)).key)
    }
    LaunchedEffect(Unit) {
        dev.asfakul.yumeiro.network.Connectivity.online.collect { online ->
            musicModeKey = dev.asfakul.yumeiro.ui.screens.music.MusicMode.follow(
                dev.asfakul.yumeiro.ui.screens.music.MusicMode.of(musicModeKey), online,
                musicModePicked?.let { dev.asfakul.yumeiro.ui.screens.music.MusicMode.of(it) },
            ).key
        }
    }
    val musicMode = dev.asfakul.yumeiro.ui.screens.music.MusicMode.of(musicModeKey)
    val musicOnline = musicMode == dev.asfakul.yumeiro.ui.screens.music.MusicMode.ONLINE
    // Which tab's source menu is open (Music or Videos route), null = closed.
    // r31 §5: Yumeiro Space, opened from the Yumix logo.
    var spaceOpen by rememberSaveable { mutableStateOf(false) }
    // r31 corrections item 3: the Music Online / Offline sheet.
    var musicSourceOpen by rememberSaveable { mutableStateOf(false) }
    // r31 §6: a view of the one Music page the user opens (device or online) is their pick until Back to the Mix.
    fun pickMusic(mode: dev.asfakul.yumeiro.ui.screens.music.MusicMode) {
        musicModeKey = mode.key
        musicModePicked = mode.key.takeIf { mode != dev.asfakul.yumeiro.ui.screens.music.MusicMode.ONLINE }
    }
    fun openMusic(mode: dev.asfakul.yumeiro.ui.screens.music.MusicMode) { pickMusic(mode); navigateTop(Screen.Music.route) }
    fun openVideos(source: dev.asfakul.yumeiro.ui.screens.online.VideoSource) { videoSourcePicked = true; videoSource = source; navigateTop(Screen.Videos.route) }
    // BUG-2 (E1, E4): a channel request (watch page, shared link) shows Videos → YouTube, which opens it.
    val ytChannelRequest by dev.asfakul.yumeiro.youtube.YtChannelLaunch.request.collectAsState()
    LaunchedEffect(ytChannelRequest) { if (ytChannelRequest != null) openVideos(dev.asfakul.yumeiro.ui.screens.online.VideoSource.YOUTUBE) }
    // First run: extensions stay asleep until the welcome screen / tour is finished or skipped.
    // Decided before any screen can call ExtensionManager.start.
    val firstRunAtLaunch = remember { dev.asfakul.yumeiro.ui.screens.extras.SetupGuide.shouldAutoShow(context).also { dev.asfakul.yumeiro.online.OnboardingGate.begin(it) } }
    // NBUG-16 NB16-7: extension and market-playlist update checks run each time the app comes to the
    // front (each keeps its 6 h gate), not only once per activity creation (a TV keeps it for days).
    suspend fun backgroundUpdates() {
        val o = dev.asfakul.yumeiro.online.BackgroundUpdates.run(context.applicationContext) ?: return
        if (o.extensions.installed.isNotEmpty() || o.extensions.updated.isNotEmpty() || o.addonsUpdated.isNotEmpty()) dev.asfakul.yumeiro.online.OnlineRepository.refreshAfterExtensionChange()
        // B11: successful updates are filed quietly in the inbox; only a refused or repeatedly failing update speaks up.
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { dev.asfakul.yumeiro.online.BackgroundUpdates.fileQuietly(context.applicationContext, o) }
        val lines = dev.asfakul.yumeiro.online.BackgroundUpdates.messages(o)
        if (lines.isEmpty()) return
        dev.asfakul.yumeiro.ui.components.AppMessages.info(context, lines.joinToString(". "))
    }
    var firstChecksDone by remember { mutableStateOf(false) }
    var startTick by remember { mutableIntStateOf(0) }
    androidx.lifecycle.compose.LifecycleStartEffect(Unit) { startTick++; onStopOrDispose { } }
    LaunchedEffect(startTick) { if (firstChecksDone && Build.FINGERPRINT != "robolectric") backgroundUpdates() }
    // Online extensions: load installed ones, then sync updates in the background (like stream playlists).
    LaunchedEffect(Unit) {
        // Round 12: tell the user what the last restore / reset did (applied before this screen).
        dev.asfakul.yumeiro.backup.BackupMeta.takeNote(context)?.let { dev.asfakul.yumeiro.ui.components.AppMessages.success(context, it) }
        ExtensionManager.start(context)
        if (Build.FINGERPRINT == "robolectric") return@LaunchedEffect
        dev.asfakul.yumeiro.sources.local.LocalSources.start(context)
        // SPD-4 (ADR-038): while a new user reads the welcome screen, the market list (a small JSON file,
        // nothing is installed or run) is fetched, so the starter extensions begin downloading the moment
        // the guide closes instead of waiting for the list first.
        if (firstRunAtLaunch && dev.asfakul.yumeiro.network.Connectivity.isOnline(context)) launch {
            runCatching { dev.asfakul.yumeiro.online.ExtensionMarket.load(context.applicationContext) }
        }
        // A new user first finishes (or skips) the welcome screen and tour: no installs, syncs or
        // "extension updated" messages over it.
        dev.asfakul.yumeiro.online.OnboardingGate.awaitOpen()
        // SPD-3 (ADR-038): a new user already waited for the welcome screen; returning users keep the pause
        // so the first frames stay smooth.
        kotlinx.coroutines.delay(dev.asfakul.yumeiro.online.StartupSpeed.firstChecksDelayMs(firstRunAtLaunch))
        // Owner decision 2026-11-21: no third-party "starter" extensions are installed on first run
        // (B-26: one ran a WebView on the main thread and showed a donation dialog). The Yumeiro
        // master extension (E1) will be the only built-in source; until then Get started lets the user pick.
        backgroundUpdates()
        firstChecksDone = true
    }

    LaunchedEffect(Unit) {
        val permissions = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.READ_MEDIA_AUDIO)
            permissions.add(Manifest.permission.READ_MEDIA_VIDEO)
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            permissions.add(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        val missing = permissions.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (hasMediaPermission(context)) {
            // Already granted: scan immediately instead of flashing the system dialog every launch.
            viewModel.onPermissionResult(true, false)
        }
        if (missing.isNotEmpty()) {
            permissionAskedAt = SystemClock.elapsedRealtime()
            runCatching { permissionsLauncher.launch(missing.toTypedArray()) }.onFailure { startupPermissionsDone = true }
        } else startupPermissionsDone = true
    }

    dev.asfakul.yumeiro.ui.components.MarkFeatureSeen(dev.asfakul.yumeiro.ui.components.FeatureNovelty.forDestination(currentRoute))
    val isSettings = currentRoute == Screen.Settings.route
    LaunchedEffect(Unit) { dev.asfakul.yumeiro.notify.Inbox.ensureLoaded(context) }
    val inboxUnread by dev.asfakul.yumeiro.notify.Inbox.unread.collectAsStateWithLifecycle()
    val yumixPick by dev.asfakul.yumeiro.ui.screens.online.YumixPick.selected.collectAsStateWithLifecycle()
    // r31 §3 (C2a): the floating Yumix header (hide on scroll down, back when scrolling stops; Extensions icon).
    val yumixHeaderHidden by dev.asfakul.yumeiro.ui.screens.online.YumixHeader.hidden.collectAsStateWithLifecycle()
    val yumixScrolled by dev.asfakul.yumeiro.ui.screens.online.YumixHeader.scrolled.collectAsStateWithLifecycle()
    // r32 item 18: the other bar pages hide the top nav on scroll too (same rule as Yumix).
    val chromeHidden by dev.asfakul.yumeiro.ui.components.PageChrome.hidden.collectAsStateWithLifecycle()
    // A new page (tab, Music view, Yumix source) never opens under a hidden nav.
    LaunchedEffect(currentRoute, musicMode, videoSource) { dev.asfakul.yumeiro.ui.components.PageChrome.reset() }
    val yumixPickable by dev.asfakul.yumeiro.ui.screens.online.YumixHeader.pickable.collectAsStateWithLifecycle()
    val yumixNarrowed by dev.asfakul.yumeiro.ui.screens.online.YumixHeader.narrowed.collectAsStateWithLifecycle()
    val yumixOnYumeiro by dev.asfakul.yumeiro.ui.screens.online.YumixHeader.yumeiroSelected.collectAsStateWithLifecycle()
    remember(context) { dev.asfakul.yumeiro.ui.navigation.TopNavPrefs.init(context); 0 }
    val topNavActions by dev.asfakul.yumeiro.ui.navigation.TopNavPrefs.on.collectAsStateWithLifecycle()
    // r34 item 34: pages on the top bar open like the same page from the bottom bar ([onBarNavigate], set below).
    val topNavPages by dev.asfakul.yumeiro.ui.navigation.TopNavPrefs.pages.collectAsStateWithLifecycle()
    val topPageNav = remember { arrayOfNulls<(String) -> Unit>(1) }
    val appPage by dev.asfakul.yumeiro.ui.screens.extras.AppPages.page.collectAsStateWithLifecycle()
    val isOnline by dev.asfakul.yumeiro.network.Connectivity.online.collectAsStateWithLifecycle()
    val musicServerConfig by dev.asfakul.yumeiro.music.server.MusicServer.config.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { dev.asfakul.yumeiro.music.server.MusicServer.load(context) } }
    val sourceExtCount = dev.asfakul.yumeiro.online.ExtensionManager.state.collectAsStateWithLifecycle().value.installed.count { it.enabled }
    val updateDialogOpen by remember { dev.asfakul.yumeiro.update.UpdateManager.get(context).dialogVisible }.collectAsStateWithLifecycle()
    val inPip by dev.asfakul.yumeiro.player.PipController.inPip.collectAsStateWithLifecycle()
    val isEqualizer = currentRoute == Screen.Equalizer.route
    val isSubpage = isSettings || isEqualizer || isSubRoute(currentRoute)

    val topBarTitle = when (currentRoute) {
        Screen.Home.route -> tr(R.string.app_name, "YumePlus")
        Screen.Music.route -> tr(R.string.music, "Music")
        Screen.Videos.route -> tr(R.string.yumix, "Yumix")
        Screen.Library.route -> tr(R.string.library, "Library")
        Screen.Stream.route -> tr(R.string.stream, "Stream")
        Screen.Settings.route -> tr(R.string.settings, "Settings")
        Screen.Equalizer.route -> tr(R.string.equalizer, "Equalizer")
        else -> tr(R.string.app_name, "YumePlus")
    }

    // Typeahead for the top-bar search: recent searches plus matching songs, artists, albums and videos.
    var recentTick by remember { mutableStateOf(0) }
    // R16 (G1 H10): ranked on a background thread after a short pause in typing. It folds up to
    // 600 titles (Unicode normalise + two regex passes each) and reads the recent-search prefs,
    // which ran in composition on the main thread on every keystroke (StrictMode, run 43683520404).
    val onlineSearchFlag = remember(context) { dev.asfakul.yumeiro.FeatureFlags.on(context, dev.asfakul.yumeiro.FeatureFlags.Flag.TV4_ONLINE_SEARCH) }
    val topBarSuggestions by androidx.compose.runtime.produceState(emptyList<dev.asfakul.yumeiro.ui.components.Suggestion>(), searchQuery, filteredTracks, albums, artists, filteredVideos, recentTick, showDeviceVideos) {
        if (searchQuery.isBlank()) { value = emptyList(); return@produceState }
        kotlinx.coroutines.delay(120)
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val c = buildList {
                addAll(dev.asfakul.yumeiro.ui.components.RecentSearches.asSuggestions(context, "library"))
                filteredTracks.take(200).forEach { add(dev.asfakul.yumeiro.ui.components.Suggestion(it.title, SuggestionKind.SONG, it.artist.takeIf { a -> a.isNotBlank() && !a.startsWith("<") })) }
                artists.take(100).forEach { add(dev.asfakul.yumeiro.ui.components.Suggestion(it.name, SuggestionKind.ARTIST, tr(R.string.artist, "Artist"))) }
                albums.take(100).forEach { add(dev.asfakul.yumeiro.ui.components.Suggestion(it.name, SuggestionKind.ALBUM, tr(R.string.album_2, "Album · %1\$s", it.artist))) }
                if (showDeviceVideos) filteredVideos.take(200).forEach { add(dev.asfakul.yumeiro.ui.components.Suggestion(it.title, SuggestionKind.VIDEO, it.folderName.takeIf { f -> f.isNotBlank() })) }
            }
            dev.asfakul.yumeiro.ui.components.SearchSuggest.rank(searchQuery, c, limit = 7)
        }
    }

    val offlineExits = remember {
        dev.asfakul.yumeiro.ui.components.OfflineExits(
            deviceMusic = { openMusic(dev.asfakul.yumeiro.ui.screens.music.MusicMode.DEVICE) },
            deviceVideos = { openVideos(dev.asfakul.yumeiro.ui.screens.online.VideoSource.DEVICE) },
            downloads = { navigateSub(Screen.Downloads.route) },
            library = { navigateTop(Screen.Library.route) },
        )
    }
    val reducedMotionOn = remember { dev.asfakul.yumeiro.ui.components.isReducedMotion(context) }
    val ambientColor = dev.asfakul.yumeiro.ui.theme.rememberAmbientColor(playbackState.currentTrack?.albumArtUri)
    androidx.compose.runtime.CompositionLocalProvider(
        dev.asfakul.yumeiro.ui.components.LocalIsPlaying provides playbackState.isPlaying,
        dev.asfakul.yumeiro.ui.components.LocalCurrentTrackId provides playbackState.currentTrack?.id,
        dev.asfakul.yumeiro.ui.components.LocalReducedMotion provides reducedMotionOn,
        dev.asfakul.yumeiro.ui.screens.intel.LocalAssistantOpener provides openAssistant,
        dev.asfakul.yumeiro.ui.components.LocalOfflineExits provides offlineExits,
        dev.asfakul.yumeiro.ui.theme.LocalAmbientColor provides ambientColor,
    ) {
    // The tab chrome (top bar + dock) belongs to the tab layer, not to the Scaffold: it slides out
    // together with the tab page when a sub-page opens and comes back with it on Back. Before, the
    // bars vanished the instant the route changed, so the outgoing tab (e.g. Videos → Yumix) lost
    // its header, jumped to full screen and only then gave way to Extensions. [tabRoute] freezes the
    // last tab so the leaving bars keep their title while they animate out.
    val lastTabRoute = remember { mutableStateOf(currentRoute) }
    if (!isSubpage && lastTabRoute.value != currentRoute) lastTabRoute.value = currentRoute
    val tabRoute = lastTabRoute.value
    // B13: the lit bar item follows the route AND the tab's source, plus the item tapped last
    // (NavActive), so Live TV, Network stream, YouTube... each light themselves, not "Videos".
    var barIntent by rememberSaveable { mutableStateOf<String?>(null) }
    val navState = dev.asfakul.yumeiro.ui.navigation.NavActive.State(currentRoute, videoSource.tag, musicMode.key)
    val keptIntent = dev.asfakul.yumeiro.ui.navigation.NavActive.keepIntent(barIntent, navState, onTab = !isSubpage)
    if (keptIntent != barIntent) androidx.compose.runtime.SideEffect { barIntent = keptIntent }
    val barActive = dev.asfakul.yumeiro.ui.navigation.NavActive.active(navState, keptIntent, tabRoute, barItems.map { it.route }) ?: ""
    // r31 §4: the Yumix slot shows YouTube / Gallery / Live TV while one of them is open in it.
    val slotSource = dev.asfakul.yumeiro.ui.navigation.NavActive.slotSource(videoSource.tag, barItems.map { it.route })
    val barItemsShown = remember(barItems, slotSource) {
        barItems.map { if (it.route == Screen.Videos.route) dev.asfakul.yumeiro.ui.navigation.yumixSlotItem(it, slotSource) else it }
    }
    // r31 §4: the bar shows on main destinations only (tabs, Reading, Settings, pinned links).
    val innerPageOpen by dev.asfakul.yumeiro.ui.navigation.InnerPage.open.collectAsState()
    val onMainDestination = !innerPageOpen && dev.asfakul.yumeiro.ui.navigation.NavActive.isMainDestination(navState, barItems.map { it.route })
    var tabTopH by remember { mutableStateOf(0.dp) }
    var tabBottomH by remember { mutableStateOf(0.dp) }
    // r31c item 2: backdrop blur for the glass chrome (Android 12+, not on low-RAM devices).
    val blurAllowedHere = remember { dev.asfakul.yumeiro.ui.theme.LiquidGlass.blurAllowed(navContext) }
    // r75: a LITE phone starts on the solid glass and turns the blur on once the first screens are drawn.
    val liteGlass = remember { dev.asfakul.yumeiro.ui.theme.LiquidGlass.deviceTier == dev.asfakul.yumeiro.ui.theme.LiquidGlass.Tier.LITE }
    var firstBlurWait by rememberSaveable { mutableStateOf(liteGlass) }
    val glassHaze = dev.chrisbanes.haze.rememberHazeState(blurEnabled = blurAllowedHere && !firstBlurWait)
    val blurTestOff by dev.asfakul.yumeiro.ui.theme.LiquidGlass.testBlurOff
    // r41 item 62: Settings > Appearance > Glass "Solid" turns the chrome's blur off too.
    val glassStrength by dev.asfakul.yumeiro.ui.theme.GlassStyle.strength
    LaunchedEffect(blurTestOff, glassStrength, firstBlurWait) {
        if (firstBlurWait) {
            glassHaze.blurEnabled = false
            kotlinx.coroutines.delay(dev.asfakul.yumeiro.ui.theme.LiquidGlass.LITE_FIRST_BLUR_MS)
            firstBlurWait = false
            return@LaunchedEffect
        }
        glassHaze.blurEnabled = blurAllowedHere && !blurTestOff && dev.asfakul.yumeiro.ui.theme.GlassStyle.blurs(glassStrength)
    }
    // r31 corrections item 4: a bar page that is a sub-page (Reading) wears the same top nav as the tabs, titled
    // [barTitle] (no back arrow, no tab-only actions), so changing pages from the bar does not swap the header style.
    // r36 B11: quick profile switch (the avatar in the top bar of the main pages).
    val quickProfileList by dev.asfakul.yumeiro.profiles.Profiles.profiles.collectAsStateWithLifecycle()
    val quickProfileId by dev.asfakul.yumeiro.profiles.Profiles.currentFlow.collectAsStateWithLifecycle()
    var quickProfileOpen by rememberSaveable { mutableStateOf(false) }
    val quickProfile = if (dev.asfakul.yumeiro.ui.screens.profiles.QuickProfiles.offered(context, dev.asfakul.yumeiro.profiles.Profiles.offered(quickProfileList, quickProfileId).size))
        quickProfileList.firstOrNull { it.id == quickProfileId } else null
    context.findActivityOrNull()?.let { act ->
        dev.asfakul.yumeiro.ui.screens.profiles.QuickProfileSheet(act, quickProfileOpen, onDismiss = { quickProfileOpen = false }, onManage = {
            dev.asfakul.yumeiro.ui.screens.settings.SettingsLaunch.request(dev.asfakul.yumeiro.ui.screens.settings.SettingsCatalog.Category.PROFILES)
            topPageNav[0]?.invoke(dev.asfakul.yumeiro.ui.navigation.NavPrefs.SHORTCUT_PREFIX + "settings")
        })
    }
    val pageTopBar: @Composable (String?) -> Unit = { barTitle ->
                val kanaOn = dev.asfakul.yumeiro.ui.components.kanaEnabled()
                run {
                    MTTopBar(
                        // Home keeps the signature mark; Music and Videos show their source as the title.
                        title = barTitle ?: when (tabRoute) {
                            Screen.Home.route -> greetingForNow()
                            // r31 §6: one Music page; its device and online views name themselves.
                            Screen.Music.route -> if (musicMode == dev.asfakul.yumeiro.ui.screens.music.MusicMode.ONLINE) tr(R.string.music, "Music") else musicSourceTitle(musicMode)
                            // r31 corrections item 1: the top nav reads "Yumeiro" with the official mark.
                            Screen.Videos.route -> tr(R.string.app_name, "YumePlus")
                            else -> topBarTitle
                        },
                        sourceLabel = null,
                        overline = if (barTitle != null) dev.asfakul.yumeiro.ui.components.Kana.overline(androidx.compose.runtime.remember(barTitle) { dev.asfakul.yumeiro.ui.components.Kana.forTitle(barTitle) }, null, kanaOn)
                        else when (tabRoute) {
                            Screen.Home.route -> tr(R.string.yumeiro_4, "YUMEIRO")
                            Screen.Music.route -> dev.asfakul.yumeiro.ui.components.Kana.overline("音楽", "LISTEN", kanaOn)
                            // r31 corrections item 1: no "Good morning / Good evening" line in the top nav.
                            Screen.Videos.route -> null
                            else -> dev.asfakul.yumeiro.ui.components.Kana.overline(androidx.compose.runtime.remember(topBarTitle) { dev.asfakul.yumeiro.ui.components.Kana.forTitle(topBarTitle) }, null, kanaOn)
                        },
                        // r31 §5: on Yumix the title is the logo and opens Yumeiro Space (the source menu is gone).
                        onTitleClick = if (barTitle != null) null else when (tabRoute) {
                            // r31 §6: one Music page, no online/device/mix menu on its title.
                            Screen.Videos.route -> ({ spaceOpen = true })
                            else -> null
                        },
                        titleExpanded = false,
                        titleTag = if (barTitle != null) "bar_page_title" else when (tabRoute) { Screen.Music.route -> "music_title"; Screen.Videos.route -> "yumix_logo"; else -> null },
                        titleIsLogo = barTitle == null && tabRoute == Screen.Videos.route,
                        // r48 item 4: long-press the logo for Home (Yumix) customization.
                        onTitleLongClick = if (barTitle == null && tabRoute == Screen.Videos.route) ({ dev.asfakul.yumeiro.ui.screens.online.YumixLayout.ask() }) else null,
                        searchQuery = searchQuery,
                        onSearchQueryChange = viewModel::onSearchQueryChange,
                        suggestions = topBarSuggestions,
                        onSubmit = { q -> dev.asfakul.yumeiro.ui.components.RecentSearches.add(context, "library", q); recentTick++ },
                        // r31 corrections items 3 + 4: Settings lives only in the bar (never twice); Music offers
                        // Online / Offline and Library its Tools in that slot.
                        pageAction = if (barTitle != null) null else when (tabRoute) {
                            Screen.Music.route -> dev.asfakul.yumeiro.ui.components.TopPageAction(
                                icon = when (musicMode) { dev.asfakul.yumeiro.ui.screens.music.MusicMode.ONLINE -> dev.asfakul.yumeiro.ui.icons.HugeIcons.Wifi01; dev.asfakul.yumeiro.ui.screens.music.MusicMode.DEVICE -> dev.asfakul.yumeiro.ui.icons.HugeIcons.WifiOff01; dev.asfakul.yumeiro.ui.screens.music.MusicMode.MIX -> dev.asfakul.yumeiro.ui.icons.HugeIcons.Globe02 },
                                contentDescription = tr(R.string.play_music_from, "Play music from"), tag = "music_source_action",
                                onClick = { musicSourceOpen = true },
                            )
                            Screen.Library.route -> dev.asfakul.yumeiro.ui.components.TopPageAction(
                                icon = dev.asfakul.yumeiro.ui.icons.HugeIcons.Tools,
                                contentDescription = tr(R.string.library_tools, "Library tools"), tag = "library_tools_action",
                                onClick = { dev.asfakul.yumeiro.ui.screens.library.LibraryTools.ask() },
                            )
                            else -> null
                        },
                        onExtensionsClick = if (barTitle == null && dev.asfakul.yumeiro.ui.screens.online.YumixHeader.showExtensions(
                                tabRoute == Screen.Videos.route && videoSource == dev.asfakul.yumeiro.ui.screens.online.VideoSource.ONLINE, yumixPickable, yumeiroSelected = yumixOnYumeiro))
                            ({ dev.asfakul.yumeiro.ui.screens.online.YumixHeader.askPicker() }) else null,
                        extensionsActive = yumixNarrowed,
                        // r31 corrections item 1: the right-side icons the person picked (r34 item 34: at most 4).
                        topActions = topNavActions,
                        onExtensionsPageClick = { navigateSub(Screen.Extensions.route) },
                        topPages = topNavPages,
                        onTopPageClick = { page -> topPageNav[0]?.invoke(dev.asfakul.yumeiro.ui.navigation.NavPrefs.SHORTCUT_PREFIX + page.id) },
                        // r36 B10: Settings taken off the bar stays one tap away (TV keeps the rail's own Settings).
                        onSettingsClick = if (!dev.asfakul.yumeiro.ui.tv.LocalTvMode.current && barItems.none { it.route == dev.asfakul.yumeiro.ui.navigation.NavPrefs.SHORTCUT_PREFIX + "settings" })
                            ({ topPageNav[0]?.invoke(dev.asfakul.yumeiro.ui.navigation.NavPrefs.SHORTCUT_PREFIX + "settings") }) else null,
                        profileButton = if (barTitle == null && quickProfile != null)
                            ({ dev.asfakul.yumeiro.ui.screens.profiles.ProfileTopButton(quickProfile, onClick = { quickProfileOpen = true }) }) else null,
                        onInboxClick = { dev.asfakul.yumeiro.ui.screens.extras.AppPages.open(dev.asfakul.yumeiro.ui.screens.extras.AppPages.Page.INBOX) },
                        unreadCount = inboxUnread,
                        // Videos (Hues / YouTube / device) and Stream have their own search box, so does online Music.
                        // One search entry per tab, always the magnifier up here (no fixed boxes on the page).
                        showSearch = if (barTitle != null) false else when (tabRoute) {
                            Screen.Stream.route -> false
                            // r34 item 7: a single-extension page searches from this magnifier too (its page box is gone).
                            Screen.Videos.route -> videoSource != dev.asfakul.yumeiro.ui.screens.online.VideoSource.LIVE
                            Screen.Music.route -> true
                            else -> true
                        },
                        onSearchClick = if (barTitle != null) null else when {
                            tabRoute == Screen.Videos.route && videoSource == dev.asfakul.yumeiro.ui.screens.online.VideoSource.ONLINE && yumixPick != null ->
                                ({ dev.asfakul.yumeiro.ui.components.TabSearch.toggle(dev.asfakul.yumeiro.ui.components.TabSearch.YUMIX_PICK) })
                            tabRoute == Screen.Videos.route && videoSource == dev.asfakul.yumeiro.ui.screens.online.VideoSource.ONLINE -> ({ navigateSub(Screen.OnlineSearch.route) })
                            tabRoute == Screen.Videos.route && videoSource == dev.asfakul.yumeiro.ui.screens.online.VideoSource.YOUTUBE -> ({ dev.asfakul.yumeiro.ui.components.TabSearch.toggle(dev.asfakul.yumeiro.ui.components.TabSearch.YT_VIDEO) })
                            tabRoute == Screen.Music.route && musicMode == dev.asfakul.yumeiro.ui.screens.music.MusicMode.ONLINE -> ({ dev.asfakul.yumeiro.ui.components.TabSearch.toggle(dev.asfakul.yumeiro.ui.components.TabSearch.YT_MUSIC) })
                            tabRoute == Screen.Music.route && musicMode == dev.asfakul.yumeiro.ui.screens.music.MusicMode.MIX -> ({ dev.asfakul.yumeiro.ui.components.TabSearch.toggle(dev.asfakul.yumeiro.ui.components.TabSearch.MUSIC_MIX) })
                            else -> null
                        },
                        searchDescription = when {
                            tabRoute == Screen.Videos.route && videoSource == dev.asfakul.yumeiro.ui.screens.online.VideoSource.ONLINE -> tr(R.string.search_every_extension, "Search every extension")
                            tabRoute == Screen.Videos.route && videoSource == dev.asfakul.yumeiro.ui.screens.online.VideoSource.YOUTUBE -> tr(R.string.search_youtube, "Search YouTube")
                            tabRoute == Screen.Music.route && musicMode == dev.asfakul.yumeiro.ui.screens.music.MusicMode.ONLINE -> tr(R.string.search_youtube_music, "Search YouTube Music")
                            tabRoute == Screen.Music.route && musicMode == dev.asfakul.yumeiro.ui.screens.music.MusicMode.MIX -> tr(R.string.search_your_songs_and_youtube_music, "Search your songs and YouTube Music")
                            tabRoute == Screen.Videos.route -> tr(R.string.search_videos_on_this_phone, "Search videos on this phone")
                            else -> tr(R.string.search_your_library, "Search your library")
                        },
                        offline = !isOnline,
                        // r31 corrections item 1: Yumeiro AI is a top-nav icon only when the person picks it
                        // (Settings → Navigation → Top navigation); no setup sparkle on every page.
                        onAssistantClick = if (barTitle == null && dev.asfakul.yumeiro.ui.navigation.TopNavPrefs.Action.ASSISTANT in topNavActions) ({
                            openAssistant(when {
                                tabRoute == Screen.Music.route -> dev.asfakul.yumeiro.intel.MediaCategory.MUSIC
                                tabRoute == Screen.Videos.route && videoSource == dev.asfakul.yumeiro.ui.screens.online.VideoSource.YOUTUBE -> dev.asfakul.yumeiro.intel.MediaCategory.YOUTUBE
                                else -> null
                            })
                        }) else null,
                        onSearchOnline = if (onlineSearchFlag) ({ q ->
                            dev.asfakul.yumeiro.ui.screens.online.OnlineSearchPending.query = q
                            navigateSub(Screen.OnlineSearch.route)
                        }) else null,
                    )
                }
    }
    val tvLayout = dev.asfakul.yumeiro.ui.tv.LocalTvMode.current
    // Focus target of the TV rail's selected tab (pages send D-pad Left here).
    val railFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    // X9-4: the page that holds focus (-1: none). See TvPageFocus.
    val focusedTabPage = remember { androidx.compose.runtime.mutableIntStateOf(-1) }
    if (tvLayout) LaunchedEffect(tabPager) {
        androidx.compose.runtime.snapshotFlow { Triple(tabPager.settledPage, focusedTabPage.intValue, tabPager.isScrollInProgress) }
            .collect { (settled, focused, scrolling) ->
                if (dev.asfakul.yumeiro.ui.tv.TvPageFocus.isStranded(settled, focused, scrolling)) {
                    android.util.Log.i("YuTvFocus", "focus left on page $focused after the tab changed to $settled → rail")
                    runCatching { railFocus.requestFocus() }
                }
            }
    }
    val barLayoutRtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    // r31 corrections item 15: Yumix tapped while Yumix is on screen goes back to its very top. The bar sends a tap
    // on the selected link through onReselect (device run 46916157395: it never reached onBarNavigate).
    val yumixRetap: (String) -> Unit = { route ->
        if (route == Screen.Videos.route && dev.asfakul.yumeiro.ui.navigation.TabIsolation.isRetap(
                navRoute, tabPager.currentPage.let { pageItemsNow.getOrNull(it)?.route }, videoSource.tag, isSubpage)) {
            dev.asfakul.yumeiro.ui.screens.online.YumixHeader.askTop()
        }
    }
    val onBarNavigate: (String) -> Unit = { route ->
        // r28 item 9: which side the tapped item sits on, from the item lit now (before barIntent changes).
        val barSide = dev.asfakul.yumeiro.ui.navigation.BarMotion.direction(
            barItems.map { it.route }, barActive.ifEmpty { null }, route, barLayoutRtl,
        )
        // Reduced motion changes how it moves (no slide), never where it goes (still replaces, like a tab).
        val barDir = if (reducedMotionOn) 0 else barSide
        val fromDest = navController.currentDestination?.route
        // A tab (or a shortcut that opens a tab) from a NavHost page: Home comes back sliding from the item's side.
        if (fromDest != Screen.Home.route) dev.asfakul.yumeiro.ui.navigation.BarMotion.arm(fromDest, Screen.Home.route, barDir)
        // A shortcut page from the bar replaces the bar page shown now (Home, then at most one bar page), like a
        // tab, and slides in from its side. Tapping the page already shown keeps the old behaviour (scroll-to-top etc.).
        val barSub: (String) -> Unit = { sub ->
            if (dev.asfakul.yumeiro.ui.navigation.BarMotion.key(fromDest) == dev.asfakul.yumeiro.ui.navigation.BarMotion.key(sub) || barSide == 0) navigateSub(sub)
            else {
                dev.asfakul.yumeiro.ui.navigation.BarMotion.arm(fromDest, sub, barDir)
                runCatching {
                    navController.navigate(sub) { popUpTo(Screen.Home.route) { inclusive = false }; launchSingleTop = true }
                }.onFailure { navigateSub(sub) }
            }
        }
        yumixRetap(route)
        // r31 corrections item 13: a page pinned as its own link (YouTube, Gallery, Live TV; Audio, YT Music,
        // Mix) never stays inside the fixed tab: the Yumix and Music tabs open their own page again.
        if (route == Screen.Videos.route) dev.asfakul.yumeiro.ui.navigation.TabIsolation.yumixSource(videoSource.tag, barItems.map { it.route })?.let {
            videoSource = dev.asfakul.yumeiro.ui.screens.online.VideoSource.ONLINE
        }
        if (route == Screen.Music.route) dev.asfakul.yumeiro.ui.navigation.TabIsolation.musicMode(musicMode.key, barItems.map { it.route },
                dev.asfakul.yumeiro.ui.screens.music.MusicMode.defaultFor(isOnline).key)?.let { key ->
            pickMusic(dev.asfakul.yumeiro.ui.screens.music.MusicMode.of(key))
        }
        barIntent = route
        val shortcut = dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.of(route.removePrefix(dev.asfakul.yumeiro.ui.navigation.NavPrefs.SHORTCUT_PREFIX))
        val navigateSub = barSub
        when (if (route.startsWith(dev.asfakul.yumeiro.ui.navigation.NavPrefs.SHORTCUT_PREFIX)) shortcut else null) {
            null -> navigateTop(route)
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.MANGA -> navigateSub(Screen.Manga.route)
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.NEWS -> navigateSub(Screen.News.route)
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.UPDATE_ERRORS -> navigateSub(Screen.UpdateErrors.route)
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.NOVELS -> navigateSub(Screen.Novels.route)
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.LIVE -> openVideos(dev.asfakul.yumeiro.ui.screens.online.VideoSource.LIVE)
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.EXTENSIONS -> navigateSub(Screen.Extensions.route)
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.SOURCES -> navigateSub(Screen.SourcesHub.route())
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.YOUTUBE -> openVideos(dev.asfakul.yumeiro.ui.screens.online.VideoSource.YOUTUBE)
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.SEARCH -> navigateSub(Screen.OnlineSearch.route)
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.EXPLORE -> navigateSub(Screen.Explore.route)
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.ANIME -> navigateSub(Screen.Anime.route)
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.STREAMING -> navigateSub(Screen.Streaming.route)
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.MORE -> navigateSub(Screen.More.route)
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.WEBSITES -> navigateSub(Screen.WebSites.route)
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.TELEGRAM -> navigateSub(Screen.Telegram.route)
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.REDDIT -> navigateSub(Screen.Reddit.route)
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.SPORTS -> navigateSub(Screen.Sports.route)
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.YUMIX -> openVideos(dev.asfakul.yumeiro.ui.screens.online.VideoSource.ONLINE)
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.YTMUSIC -> openMusic(dev.asfakul.yumeiro.ui.screens.music.MusicMode.ONLINE)
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.MIX -> openMusic(dev.asfakul.yumeiro.ui.screens.music.MusicMode.MIX)
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.AUDIO -> openMusic(dev.asfakul.yumeiro.ui.screens.music.MusicMode.DEVICE)
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.DEVICE_VIDEOS -> openVideos(dev.asfakul.yumeiro.ui.screens.online.VideoSource.DEVICE)
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.HISTORY -> navigateSub(Screen.OnlineHistory.route)
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.MARKET -> navigateSub(Screen.ExtensionMarket.route)
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.HEALTH -> navigateSub(Screen.SourceHealth.route)
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.EQUALIZER -> navigateSub(Screen.Equalizer.route)
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.WATCH_TOGETHER -> navigateSub(Screen.WatchTogether.route)
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.INBOX -> dev.asfakul.yumeiro.ui.screens.extras.AppPages.open(dev.asfakul.yumeiro.ui.screens.extras.AppPages.Page.INBOX)
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.SETTINGS -> navigateSub(Screen.Settings.route)
            // OL-10: the newer pages.
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.PROFILES -> {
                dev.asfakul.yumeiro.ui.screens.settings.SettingsLaunch.request(dev.asfakul.yumeiro.ui.screens.settings.SettingsCatalog.Category.PROFILES)
                navigateSub(Screen.Settings.route)
            }
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.STATS -> navigateSub(Screen.Stats.route)
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.UPCOMING -> navigateSub(Screen.OnlineUpcoming.route)
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.READING -> navigateSub(Screen.ReadingLibrary.route)
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.MANGA_LIBRARY -> navigateSub(Screen.MangaLibrary.route)
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.NOVEL_LIBRARY -> navigateSub(Screen.NovelLibrary.route)
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.TRACKING -> navigateSub(Screen.Tracking.route)
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.ASSISTANT -> openAssistant(null)
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.CLOUD -> navigateSub(Screen.Cloud.route)
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.OFFLINE -> navigateSub(Screen.Downloads.route)
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.AUDIO_STORIES -> navigateSub(Screen.AudioStories.route)
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.SHORTS -> navigateSub(Screen.Shorts.route)
            dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.NETWORK_STREAM -> {
                dev.asfakul.yumeiro.ui.screens.stream.StreamLaunch.openLink()
                openVideos(dev.asfakul.yumeiro.ui.screens.online.VideoSource.LIVE)
            }
        }
    }
    topPageNav[0] = onBarNavigate
    val tabTopBar: @Composable () -> Unit = { pageTopBar(null) }
    val tabBottomBar: @Composable (Boolean) -> Unit = { showNav ->
                run {
                    // One floating dock: the mini player joins the nav bar while music is playing.
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    Column(modifier = Modifier.fillMaxWidth().widthIn(max = dev.asfakul.yumeiro.ui.components.DockMaxWidth)) {
                        // ArchiveTune-style dock: with music playing, the mini player sits right on
                        // the nav bar (small junction corners, rounded outer corners) as one piece.
                        // On the TV layout the rail is the navigation, so the mini player floats alone.
                        val dockJoined = playbackState.currentTrack != null && !tvLayout && showNav
                        MiniPlayerBar(
                            attachedToNav = dockJoined,
                            playbackState = playbackState,
                            onTogglePlayPause = viewModel::togglePlayPause,
                            onNext = viewModel::next,
                            onPrevious = viewModel::previous,
                            onClick = viewModel::openNowPlaying,
                            onClose = viewModel::stopPlayback,
                            positionMs = positionProvider
                        )

                        if (!tvLayout && showNav) MTBottomBar(
                            currentRoute = barActive,
                            items = barItemsShown,
                            onNavigateToRoute = onBarNavigate,
                            joinedWithMiniPlayer = dockJoined,
                            // R28 item 28: Home (or the tab a sub-page came from) takes you back there.
                            // A pinned shortcut lit for this very sub-page stays a no-op.
                            onSubPage = isSubpage && !barActive.startsWith(dev.asfakul.yumeiro.ui.navigation.NavPrefs.SHORTCUT_PREFIX),
                            onReselect = yumixRetap,
                        )
                    }
                    }
                }
    }
    // derivedStateOf: the app recomposes when the keyboard opens or closes, not on each frame of its slide.
    val imeInsets = WindowInsets.ime
    val imeDensity = androidx.compose.ui.platform.LocalDensity.current
    val imeOpen by remember(imeInsets, imeDensity) { androidx.compose.runtime.derivedStateOf { imeInsets.getBottom(imeDensity) > 0 } }
    val subDockAllowed = isSubpage && !tvLayout && !dev.asfakul.yumeiro.ui.navigation.NavActive.isImmersive(currentRoute) &&
        !showSplash && !(activePlayingVideo != null && !videoMinimized) && !isNowPlayingExpanded && !imeOpen
    // r31 §4: on a main destination the whole dock; elsewhere only the music bar while a song plays.
    val subNavOn = subDockAllowed && onMainDestination
    val subBarOn = subDockAllowed && (onMainDestination || playbackState.currentTrack != null)
    val subRunsUnderDock = subNavOn && (currentRoute == Screen.ReadingLibrary.route || currentRoute == Screen.MangaLibrary.route ||
        currentRoute == Screen.NovelLibrary.route || currentRoute == Screen.Settings.route)
    Box(modifier = Modifier.fillMaxSize().pageBackground()
        // r46: a remote key pressed while focus is behind the open player brings focus into the player.
        .onPreviewKeyEvent { e ->
            val k = e.nativeKeyEvent.keyCode
            val nav = k == android.view.KeyEvent.KEYCODE_DPAD_UP || k == android.view.KeyEvent.KEYCODE_DPAD_DOWN ||
                k == android.view.KeyEvent.KEYCODE_DPAD_LEFT || k == android.view.KeyEvent.KEYCODE_DPAD_RIGHT ||
                k == android.view.KeyEvent.KEYCODE_DPAD_CENTER || k == android.view.KeyEvent.KEYCODE_ENTER
            dev.asfakul.yumeiro.ui.screens.video.PlayerFocusGuard.onKey(e.nativeKeyEvent.action == android.view.KeyEvent.ACTION_DOWN, k, nav)
        }) {
        // GATE-1-RENDER: first-use GPU programs compile in idle frames, drawn under every page.
        dev.asfakul.yumeiro.ui.components.ShaderPrewarmHost(remember { dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.SHADER_PREWARM) })
        // r62 item 28a: the page under the full-screen player is kept but not placed (not drawn) — see notPlacedWhen.
        val underPlayer = activePlayingVideo != null && !videoMinimized
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .notPlacedWhen(underPlayer)
                .testTag("app_root_scaffold"),
            containerColor = Color.Transparent,
            // r31 corrections item 4: no Scaffold bottom bar. The one dock is drawn over the NavHost (below), so a
            // bar page that is a sub-page (Reading, Settings) keeps the same dock instance instead of a new one.
        ) { innerPadding ->
            // Each layer keeps its own padding through the page transition. The bars disappear the
            // moment a sub-page opens; with one shared padding the outgoing tab (e.g. Yumix) jumped
            // to full screen for the length of the slide before Extensions / Sources appeared, and
            // the reverse on Back. Tabs keep the padding they had with bars, sub-pages theirs.
            val layoutDir = androidx.compose.ui.platform.LocalLayoutDirection.current
            val nowPad = PaddingValues(
                innerPadding.calculateStartPadding(layoutDir), innerPadding.calculateTopPadding(),
                innerPadding.calculateEndPadding(layoutDir),
                // B13: sub-pages get the dock's height as bottom padding while it stands under them.
                // r32 item 18: the bar pages Reading and Settings run under the see-through dock instead.
                if (subRunsUnderDock) 0.dp
                else if (subBarOn) maxOf(tabBottomH, innerPadding.calculateBottomPadding()) else innerPadding.calculateBottomPadding(),
            )
            val density = androidx.compose.ui.platform.LocalDensity.current
            // r31 §3: Yumix (online, phone) runs under its floating header; the page pads its own first row.
            val yumixFloats = !tvLayout && isOnline && lastTabRoute.value == Screen.Videos.route && videoSource == dev.asfakul.yumeiro.ui.screens.online.VideoSource.ONLINE
            // r32 item 18: on the phone every tab page hides the top nav on scroll and runs under the see-through dock.
            val chromeFollows = !tvLayout && !yumixFloats
            // r31 §3 + corrections item 1: the header slides up once the page scrolls down and returns at the top.
            val headerAway by androidx.compose.animation.core.animateFloatAsState(
                if ((yumixFloats && yumixHeaderHidden) || (chromeFollows && chromeHidden)) 1f else 0f,
                androidx.compose.animation.core.tween(if (reducedMotionOn) 0 else if (yumixHeaderHidden || chromeHidden) 160 else 220, easing = dev.asfakul.yumeiro.ui.components.YuMotion.Standard),
                label = "yumix_header")
            val dockInset = if (tvLayout) 0.dp else maxOf(tabBottomH, innerPadding.calculateBottomPadding())
            val tabNow = PaddingValues(
                innerPadding.calculateStartPadding(layoutDir) + (if (tvLayout) dev.asfakul.yumeiro.ui.tv.TvRailWidth else 0.dp),
                // The banner runs under the transparent status bar; the header (status bar included) is tabTopH.
                // The other pages give up the header's room as it slides away (chromeLift below).
                if (yumixFloats) 0.dp else maxOf(tabTopH, innerPadding.calculateTopPadding()),
                // r31c item 2 + r32 item 18: every phone page runs under the glass dock (no solid parent behind the bar);
                // its lists pad their last row by LocalDockInset.
                innerPadding.calculateEndPadding(layoutDir), if (!tvLayout) 0.dp else maxOf(tabBottomH, innerPadding.calculateBottomPadding()),
            )
            val tabPad = remember { mutableStateOf(tabNow) }
            val subPad = remember { mutableStateOf(nowPad) }
            if (subPad.value != nowPad) subPad.value = nowPad
            if (tabPad.value != tabNow) tabPad.value = tabNow
            Box(
                modifier = Modifier.fillMaxSize()
            ) {
                // No tab swipes under the full-screen video or Now Playing.
                // r31 §4: tabs change from the bar only (no swipe paging: Reading and Settings sit between the pager tabs).
                val tabSwipeEnabled = false
                val nextFramePages = remember { dev.asfakul.yumeiro.ui.components.NextFramePages(dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.TAB_NEXT_FRAME)) }
                val tabPage: @Composable (Int) -> Unit = { page ->
                    // r32 item 18: the page runs under the dock; its lists pad their last row by this.
                    androidx.compose.runtime.CompositionLocalProvider(dev.asfakul.yumeiro.ui.components.LocalDockInset provides dockInset) {
                    when (pageItems[page].route) {
                        // r31 §3: the old Home page is gone; Yumix (Screen.Videos) is the first tab.
                        Screen.Music.route -> {
                            // r31 corrections item 3: the other Music views go back to online audio (the default).
                            androidx.activity.compose.BackHandler(enabled = currentRoute == Screen.Music.route &&
                                dev.asfakul.yumeiro.ui.screens.music.MusicMode.backTo(musicMode, isOnline) != null) {
                                pickMusic(dev.asfakul.yumeiro.ui.screens.music.MusicMode.ONLINE)
                            }
                            OpaquePage {
                            Column(Modifier.fillMaxSize()) {
                            dev.asfakul.yumeiro.ui.components.FadeThrough(musicMode, Modifier.weight(1f), label = "music_mode") { mm ->
                            if (mm == dev.asfakul.yumeiro.ui.screens.music.MusicMode.MIX) {
                                dev.asfakul.yumeiro.ui.screens.music.MusicMixScreen(
                                    tracks = filteredTracks,
                                    mostPlayed = mostPlayed,
                                    recentlyPlayed = recentlyPlayed,
                                    currentTrackId = playbackState.currentTrack?.id,
                                    onPlayTrack = { track, queue -> viewModel.playTrack(track, queue) },
                                    onPlayOnline = { item, list ->
                                        dev.asfakul.yumeiro.youtube.YtHistory.record(context, item.copy(music = true))
                                        val queue = list.map { dev.asfakul.yumeiro.youtube.YouTubePlayback.toTrack(it) }
                                        viewModel.playTrack(dev.asfakul.yumeiro.youtube.YouTubePlayback.toTrack(item), queue)
                                    },
                                    onOpenDevice = { pickMusic(dev.asfakul.yumeiro.ui.screens.music.MusicMode.DEVICE) },
                                    onOpenOnline = { pickMusic(dev.asfakul.yumeiro.ui.screens.music.MusicMode.ONLINE) },
                                    onRemoveRecent = { ids -> viewModel.removeRecentlyPlayed(ids) },
                                    onRestoreRecent = { before -> viewModel.restoreRecentlyPlayed(before) },
                                )
                            } else if (mm == dev.asfakul.yumeiro.ui.screens.music.MusicMode.ONLINE) {
                                Column(Modifier.fillMaxSize()) {
                                if (!isOnline) dev.asfakul.yumeiro.ui.components.OfflineNotice(tr(R.string.youtube_music, "YouTube Music"), tag = "offline_notice_music")
                                dev.asfakul.yumeiro.ui.screens.youtube.YouTubeMusicScreen(onPlay = { item, list ->
                                    dev.asfakul.yumeiro.youtube.YtHistory.record(context, item.copy(music = true))
                                    val queue = list.map { dev.asfakul.yumeiro.youtube.YouTubePlayback.toTrack(it) }
                                    viewModel.playTrack(dev.asfakul.yumeiro.youtube.YouTubePlayback.toTrack(item), queue)
                                })
                                }
                            } else
                            MusicScreen(
                                tracks = filteredTracks,
                                outsideFavorites = viewModel.favoriteOutsideTracks.collectAsState().value,
                                albums = albums,
                                artists = artists,
                                folders = folders,
                                stats = stats,
                                currentPlayingTrack = playbackState.currentTrack,
                                isPlaying = playbackState.isPlaying,
                                activeTab = activeMusicTab,
                                currentSort = trackSort,
                                isSelectionMode = isSelectionMode,
                                selectedTrackIds = selectedTrackIds,
                                onTabChange = viewModel::onMusicTabChange,
                                onSortChange = viewModel::onSortChange,
                                onTrackClick = { track, queue ->
                                    viewModel.playTrack(track, queue)
                                },
                                onToggleFavorite = viewModel::onToggleFavorite,
                                onTrackOptionsClick = viewModel::openTrackOptions,
                                onToggleSelectionMode = viewModel::toggleSelectionMode,
                                onToggleTrackSelection = viewModel::toggleTrackSelection,
                                onSelectAll = viewModel::selectAllTracks,
                                onClearSelection = viewModel::clearSelection,
                                onPlaySelected = viewModel::playSelectedTracks,
                                onAddSelectedToQueue = viewModel::addSelectedToQueue,
                                onAddSelectedToFavorites = viewModel::addSelectedToFavorites,
                                onAddSelectedToPlaylist = {
                                    viewModel.openAddToPlaylist(selectedTrackIds.toList())
                                },
                                onRescanClick = viewModel::scanMedia,
                                audioAccess = audioAccess,
                                onRequestPermission = {
                                    // G6-SP1: ask for music access; the answer is explained (ER-11 flow).
                                    musicAccessAsked = true
                                    permissionsLauncher.launch(arrayOf(dev.asfakul.yumeiro.ui.screens.extras.PermissionCenter.audioPermission()))
                                }
                            )
                            }
                            }
                            }
                        }
                        Screen.Videos.route -> {
                            OpaquePage {
                            Column(Modifier.fillMaxSize()) {
                            val extState by dev.asfakul.yumeiro.online.ExtensionManager.state.collectAsState()
                            // r31 §6: offline, Yumix shows the Gallery; the online pages (YouTube, Live TV) say so.
                            val shownSource = if (!isOnline && videoSource == dev.asfakul.yumeiro.ui.screens.online.VideoSource.ONLINE) dev.asfakul.yumeiro.ui.screens.online.VideoSource.DEVICE else videoSource
                            if (!isOnline && shownSource != dev.asfakul.yumeiro.ui.screens.online.VideoSource.DEVICE) {
                                dev.asfakul.yumeiro.ui.components.OfflineNotice(
                                    when (shownSource) {
                                        dev.asfakul.yumeiro.ui.screens.online.VideoSource.LIVE -> tr(R.string.live_tv, "Live TV")
                                        dev.asfakul.yumeiro.ui.screens.online.VideoSource.YOUTUBE -> "YouTube"
                                        else -> tr(R.string.yumix, "Yumix")
                                    },
                                    tag = "offline_notice_videos",
                                )
                            }
                            // Round 8: the source switch fades through instead of cutting to the new page.
                            dev.asfakul.yumeiro.ui.components.FadeThrough(shownSource, Modifier.weight(1f), label = "video_source") { vs ->
                            if (vs == dev.asfakul.yumeiro.ui.screens.online.VideoSource.LIVE) {
                                StreamScreen(
                                    onOpenPlaylist = { id -> navigateSub(Screen.PlaylistDetail.route(id)) },
                                    onOpenMarket = { navigateSub(Screen.Market.route) },
                                    onOpenWebsites = { navigateSub(Screen.WebSites.route) },
                                    onOpenTelegram = { navigateSub(Screen.Telegram.route) },
                                    onOpenReddit = { navigateSub(Screen.Reddit.route) },
                                    onOpenSports = { navigateSub(Screen.Sports.route) },
                                )
                            } else if (vs == dev.asfakul.yumeiro.ui.screens.online.VideoSource.YOUTUBE) {
                                dev.asfakul.yumeiro.ui.screens.youtube.YouTubeVideoScreen(
                                    onPlay = { dev.asfakul.yumeiro.youtube.YouTubePlayback.playVideo(context, it) },
                                )
                            } else if (vs == dev.asfakul.yumeiro.ui.screens.online.VideoSource.ONLINE) {
                                OnlineHomeScreen(
                                onReadShelf = { e -> navigateSub(Screen.MangaReader.route(e.providerId, e.url, e.title, e.lastChapterUrl.orEmpty(), e.lastChapterName.orEmpty())) },
                                    onOpenSearch = { navigateSub(Screen.OnlineSearch.route) },
                                    onOpenTitle = openOnline,
                                    onOpenExtensions = { navigateSub(Screen.Extensions.route) },
                                    onOpenMarket = { navigateSub(Screen.ExtensionMarket.route) },
                                    topInset = if (yumixFloats) tabTopH else 0.dp,
                                    bottomInset = dockInset,
                                    onOpenRow = { row -> navigateSub(Screen.OnlineRow.route(row.api, row.title, row.pageName.orEmpty(), row.pageData.orEmpty())) },
                                    onOpenHistory = { navigateSub(Screen.OnlineHistory.route) },
                                    onOpenInfo = { dev.asfakul.yumeiro.ui.screens.online.DetailLaunch.arm(android.os.SystemClock.uptimeMillis()); navigateSub(Screen.OnlineTitle.route(it.api, it.url)) },
                                    onOpenLibrary = { navigateSub(Screen.OnlineLibrary.route) },
                                    onOpenUpcoming = { navigateSub(Screen.OnlineUpcoming.route) },
                                    onOpenRec = openRec,
                                    onPlayYouTube = { item, list ->
                                        if (item.music) {
                                            dev.asfakul.yumeiro.youtube.YtHistory.record(context, item)
                                            val queue = list.map { dev.asfakul.yumeiro.youtube.YouTubePlayback.toTrack(it) }
                                            viewModel.playTrack(dev.asfakul.yumeiro.youtube.YouTubePlayback.toTrack(item), queue)
                                        } else {
                                            dev.asfakul.yumeiro.youtube.YouTubePlayback.playVideo(context, item)
                                        }
                                    },
                                    onOpenYouTube = { onBarNavigate(dev.asfakul.yumeiro.ui.navigation.NavPrefs.SHORTCUT_PREFIX + "youtube") },
                                    onOpenYtMusic = { onBarNavigate(dev.asfakul.yumeiro.ui.navigation.NavPrefs.SHORTCUT_PREFIX + "ytmusic") },
                                )
                            } else {
                            VideoScreen(
                                videos = filteredVideos,
                                folders = videoFolders,
                                continueWatching = continueWatchingVideos,
                                recentlyWatched = recentlyWatchedVideos,
                                favorites = favoriteVideos,
                                hiddenFolderPaths = hiddenVideoFolderPaths,
                                activeTab = activeVideoTab,
                                currentSort = videoSort,
                                isGridView = isVideoGridView,
                                selectedFolder = selectedVideoFolder,
                                searchQuery = searchQuery,
                                onTabChange = viewModel::onVideoTabChange,
                                onSortChange = viewModel::onVideoSortChange,
                                onToggleLayout = viewModel::toggleVideoLayout,
                                onSearchQueryChange = viewModel::onSearchQueryChange,
                                onVideoClick = viewModel::playVideo,
                                onToggleFavorite = viewModel::toggleVideoFavorite,
                                onOptionsClick = viewModel::showVideoDetails,
                                onFolderClick = viewModel::selectVideoFolder,
                                onBackFromFolder = { viewModel.selectVideoFolder(null) },
                                onHideFolder = viewModel::hideVideoFolder,
                                onManageHiddenFoldersClick = { viewModel.setShowManageHiddenFolders(true) },
                                onRescanClick = viewModel::scanMedia,
                                allVideos = allDeviceVideos,
                                showDeviceVideos = showDeviceVideos,
                                onOpenLocalTitle = { navigateSub(Screen.LocalTitle.route(it)) },
                                onFolderToTitle = { f ->
                                    val id = dev.asfakul.yumeiro.library.LocalLibrary.create(context, f.name, folder = f.path)
                                    navigateSub(Screen.LocalTitle.route(id))
                                },
                            )
                            }
                            }
                            }
                            }
                        }
                        Screen.Library.route -> {
                            OpaquePage {
                            LibraryScreen(
                                onReadShelf = { e -> navigateSub(Screen.MangaReader.route(e.providerId, e.url, e.title, e.lastChapterUrl.orEmpty(), e.lastChapterName.orEmpty())) },
                                outsideFavorites = viewModel.favoriteOutsideTracks.collectAsState().value,
                                playlistOutside = viewModel.playlistOutsideTracks.collectAsState().value,
                                likedVideos = favoriteVideos,
                                onPlayVideo = { v, q -> viewModel.playVideo(v, q) },
                                stats = stats,
                                playlists = playlists,
                                allTracks = rawTracks,
                                recentlyPlayed = recentlyPlayed,
                                mostPlayed = mostPlayed,
                                currentPlayingTrack = playbackState.currentTrack,
                                onCreatePlaylist = { name ->
                                    viewModel.createPlaylist(name)
                                },
                                onRenamePlaylist = viewModel::renamePlaylist,
                                onDeletePlaylist = viewModel::deletePlaylist,
                                onRemoveTrackFromPlaylist = viewModel::removeTrackFromPlaylist,
                                onReorderPlaylist = viewModel::reorderPlaylist,
                                onTrackClick = { track, queue ->
                                    viewModel.playTrack(track, queue)
                                },
                                onToggleFavorite = viewModel::onToggleFavorite,
                                onNavigateToMusic = { navigateTop(Screen.Music.route) },
                                onNavigateToSettings = { navigateSub(Screen.Settings.route) },
                                onNavigateToEqualizer = { navigateSub(Screen.Equalizer.route) },
                                onTrackOptionsClick = viewModel::openTrackOptions,
                                huesCount = dev.asfakul.yumeiro.online.ExtensionManager.state.collectAsState().value.installed.count { it.enabled },
                                onRescanClick = viewModel::scanMedia,
                                // Round 10: no more Music | Videos | Reading tabs — shortcuts open them.
                                onOpenVideos = { navigateSub(Screen.OnlineLibrary.route) },
                                onOpenReading = { navigateSub(Screen.ReadingLibrary.route) },
                                onOpenHistory = { navigateSub(Screen.OnlineHistory.route) },
                                onOpenDownloads = { navigateSub(Screen.Downloads.route) },
                                onOpenDownloadedTitle = { a, u, t -> navigateSub(Screen.DownloadedTitle.route(a, u, t)) },
                                onOpenTogether = { navigateSub(Screen.WatchTogether.route) },
                                onOpenLocalTitles = { navigateSub(Screen.LocalTitles.route) },
                                onOpenLocalTitle = { navigateSub(Screen.LocalTitle.route(it)) },
                                onOpenTracking = { navigateSub(Screen.TrackedLists.route) },
                                onOpenTrackedTitle = openTracked,
                                onConnectTracker = { navigateSub(Screen.Tracking.route) },
                                onOpenStats = if (dev.asfakul.yumeiro.FeatureFlags.on(context, dev.asfakul.yumeiro.FeatureFlags.Flag.PROFILE_STATS)) ({ navigateSub(Screen.Stats.route) }) else null,
                                onOpenOnlineTitle = openOnlinePage,
                                onOpenManga = { navigateSub(Screen.MangaTitle.route(it.providerId, it.url, it.title, it.cover)) },
                                onOpenNovel = { navigateSub(Screen.NovelTitle.route(it.pluginId, it.path, it.name, it.cover)) },
                            )
                            }
                        }
                    }
                    }
                }
                NavHost(
                    navController = navController,
                    startDestination = Screen.Home.route,
                    // Pages are opaque and slide (no cross-fade of two half-transparent pages, which
                    // read as two pages mixed together): a sub-page comes in from the right over the
                    // page below, which drifts a little to the left; Back reverses it. Switching
                    // tabs happens inside the pager, so it never runs these.
                    // Round 8: shared push / pop motion (PageMotion). 360 ms emphasized push (B3) with the page
                    // underneath drifting a little (no dim layer since B3); Back is the same motion reversed (OWN-14).
                    // r28 item 9: a bar tap (BarMotion armed for exactly this from → to pair) slides like a tab instead.
                    enterTransition = {
                        val from = launchFrom(initialState.destination.route, targetState.destination.route)
                        if (from != null) return@NavHost dev.asfakul.yumeiro.ui.screens.online.DetailLaunch.open(reducedMotionOn, from)
                        val d = if (reducedMotionOn) 0 else dev.asfakul.yumeiro.ui.navigation.BarMotion.lateral(initialState.destination.route, targetState.destination.route)
                        if (d != 0) dev.asfakul.yumeiro.ui.components.PageMotion.lateralIn(d) else dev.asfakul.yumeiro.ui.components.PageMotion.push(reducedMotionOn)
                    },
                    exitTransition = {
                        if (launchFrom(initialState.destination.route, targetState.destination.route) != null) return@NavHost dev.asfakul.yumeiro.ui.screens.online.DetailLaunch.underExit(reducedMotionOn)
                        val d = if (reducedMotionOn) 0 else dev.asfakul.yumeiro.ui.navigation.BarMotion.lateral(initialState.destination.route, targetState.destination.route)
                        if (d != 0) dev.asfakul.yumeiro.ui.components.PageMotion.lateralOut(d) else dev.asfakul.yumeiro.ui.components.PageMotion.pushExit(reducedMotionOn)
                    },
                    popEnterTransition = {
                        if (launchFrom(targetState.destination.route, initialState.destination.route) != null) return@NavHost dev.asfakul.yumeiro.ui.screens.online.DetailLaunch.underEnter(reducedMotionOn)
                        val d = if (reducedMotionOn) 0 else dev.asfakul.yumeiro.ui.navigation.BarMotion.lateral(initialState.destination.route, targetState.destination.route)
                        if (d != 0) dev.asfakul.yumeiro.ui.components.PageMotion.lateralIn(d) else dev.asfakul.yumeiro.ui.components.PageMotion.popEnter(reducedMotionOn)
                    },
                    popExitTransition = {
                        val to = launchFrom(targetState.destination.route, initialState.destination.route)
                        if (to != null) return@NavHost dev.asfakul.yumeiro.ui.screens.online.DetailLaunch.close(reducedMotionOn, to)
                        val d = if (reducedMotionOn) 0 else dev.asfakul.yumeiro.ui.navigation.BarMotion.lateral(initialState.destination.route, targetState.destination.route)
                        if (d != 0) dev.asfakul.yumeiro.ui.components.PageMotion.lateralOut(d) else dev.asfakul.yumeiro.ui.components.PageMotion.popExit(reducedMotionOn)
                    },
                    // R19 NAV-1: the system Back gesture runs these, not popEnter / popExit (library default: scale-down).
                    predictivePopEnterTransition = { _ -> dev.asfakul.yumeiro.ui.components.PageMotion.predictivePopEnter(reducedMotionOn) },
                    predictivePopExitTransition = { _ -> dev.asfakul.yumeiro.ui.components.PageMotion.predictivePopExit(reducedMotionOn) },
                    sizeTransform = null
                ) {
                    // The five bottom-bar tabs live in one pager: swipe anywhere on a page (rows and
                    // carousels keep their own drags first), the page follows the finger like Facebook / Instagram.
                    composable(Screen.Home.route) {
                        // NAV-1: coming back to Home (pop) shows the tab content in the first frame, not a blank page.
                        remember { nextFramePages.restoring(); true } // once per Home entry composition (lint: remember must not return Unit)
                        // One opaque layer: page background, the tab pager and the tab chrome
                        // (top bar, dock), so the whole tab moves as one piece in page transitions.
                        Box(Modifier.fillMaxSize().pageBackground().then(dev.asfakul.yumeiro.ui.seasonal.seasonalTouches())) {
                            HorizontalPager(
                                state = tabPager,
                                userScrollEnabled = tabSwipeEnabled,
                                key = { pageItems[it].route },
                                beyondViewportPageCount = 0,
                                // R15: no page nested-scroll connection. The default one takes every
                                // UserInput pre-scroll from the page while the pager sits between pages,
                                // and a focused card's bring-into-view is UserInput: the card scrolled
                                // the pager, the pager settled back, forever (1,717 state applies in 3 s,
                                // DefaultPagerNestedScrollConnection.onPreScroll on main, run 43650046635).
                                // Rows and carousels keep their own drags; the pager still follows the
                                // finger through its own scrollable.
                                pageNestedScrollConnection = TabPagerNoNestedScroll,
                                // r31c item 2: the pages are what the glass dock and header blur.
                                modifier = Modifier.fillMaxSize().hazeSource(glassHaze)
                                    // r32 item 18: as the top nav slides away the page grows up into its room, in
                                    // layout only (the animation never recomposes the app).
                                    .then(if (chromeFollows) Modifier.layout { m, c ->
                                        // The status bar keeps its strip; only the nav's own height is given up.
                                        val give = ((tabTopH - innerPadding.calculateTopPadding()).coerceAtLeast(0.dp).roundToPx() * headerAway).toInt()
                                        val pl = m.measure(if (c.hasBoundedHeight) c.copy(minHeight = c.maxHeight + give, maxHeight = c.maxHeight + give) else c)
                                        layout(pl.width, if (c.hasBoundedHeight) c.maxHeight else pl.height) { pl.placeRelative(0, -give) }
                                    } else Modifier)
                                    .padding(tabPad.value).consumeWindowInsets(tabPad.value)
                                    .then(if (chromeFollows) Modifier.nestedScroll(dev.asfakul.yumeiro.ui.components.PageChrome.connection) else Modifier)
                                    .graphicsLayer { alpha = tabFade.value; translationX = tabShift.value * 28.dp.toPx() }
                                    .testTag("tab_pager"),
                            ) { page ->
                                // R16 (G1 H5, run 43694972929): on TV, D-pad Left at a page's edge let the
                                // pager lay out the previous page and move focus into it (the tab changed
                                // instead of the rail opening). Pages are focus groups: Left out goes to
                                // the rail's selected tab, Right out stays on the page.
                                if (tvLayout) Box(
                                    Modifier.fillMaxSize()
                                        .focusProperties {
                                            // TV 45045033098 h5: Right from the rail put focus into Home, a page the
                                            // pager still kept off screen after the jump to Music, so the pager slid back
                                            // to Home. Only the page on screen (or being moved to) can take focus.
                                            onEnter = { if (page != tabPager.settledPage && page != tabPager.targetPage) cancelFocusChange() }
                                            onExit = {
                                                when (requestedFocusDirection) {
                                                    androidx.compose.ui.focus.FocusDirection.Left -> { cancelFocusChange(); runCatching { railFocus.requestFocus() } }
                                                    androidx.compose.ui.focus.FocusDirection.Right -> cancelFocusChange()
                                                    else -> Unit
                                                }
                                            }
                                        }
                                        .focusGroup()
                                        .onFocusChanged { st ->
                                            if (st.hasFocus) focusedTabPage.intValue = page
                                            else if (focusedTabPage.intValue == page) focusedTabPage.intValue = -1
                                        },
                                    propagateMinConstraints = true,
                                ) { tabPage(page) } else {
                                    // GATE-1-VIDEOS-LOWRAM: the jump frame composes the page, its content comes a frame later.
                                    val waitFrame = remember { nextFramePages.deferNext() }
                                    dev.asfakul.yumeiro.ui.components.NextFramePage(waitFrame) { tabPage(page) }
                                }
                            }
                            // 22-Dec item 83: winter snow + greeting on the Home tabs only (never the player, a reader or a
                            // sub-page). Paused while a player or a full video covers Home.
                            run {
                                val seasonPaused = showSplash || (activePlayingVideo != null && !videoMinimized) || isNowPlayingExpanded ||
                                    pageItems.getOrNull(tabPager.currentPage)?.route == Screen.Settings.route
                                dev.asfakul.yumeiro.ui.seasonal.SeasonalSnow(seasonPaused)
                                dev.asfakul.yumeiro.ui.seasonal.SeasonalGreetingHost(if (tvLayout) 24.dp else tabBottomH, seasonPaused)
                            }
                            val railPad = if (tvLayout) dev.asfakul.yumeiro.ui.tv.TvRailWidth else 0.dp
                            val headerScrim = dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current.background
                            val headerGlass = dev.asfakul.yumeiro.ui.theme.LiquidGlass.fill(dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current,
                                dev.asfakul.yumeiro.ui.theme.LiquidGlass.Level.CHROME, glassHaze.blurEnabled)
                            // Over the feed the backing firms up so the name and icons stay readable on posters; at the top it stays light.
                            val scrimSolid by androidx.compose.animation.core.animateFloatAsState(
                                if (yumixScrolled) 1f else 0f,
                                androidx.compose.animation.core.tween(if (reducedMotionOn) 0 else 240, easing = dev.asfakul.yumeiro.ui.components.YuMotion.Standard),
                                label = "yumix_header_scrim")
                            Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(start = railPad).onSizeChanged { with(density) { it.height.toDp() }.let { h -> if (h != tabTopH) tabTopH = h } }
                                .graphicsLayer { translationY = -headerAway * size.height; alpha = 1f - headerAway }
                                .then(if (!yumixFloats) Modifier.testTag("app_top_nav") else Modifier)
                                .then(if (yumixFloats) Modifier.testTag("yumix_header")
                                    // r31c item 2: over the feed the header turns to liquid glass (the feed blurred
                                    // through it); at the top it stays a light scrim over the banner.
                                    .then(if (glassHaze.blurEnabled) Modifier.hazeEffect(glassHaze) {
                                        alpha = scrimSolid
                                        blurRadius = dev.asfakul.yumeiro.ui.theme.LiquidGlass.BlurRadius
                                        inputScale = dev.asfakul.yumeiro.ui.theme.LiquidGlass.InputScale
                                        noiseFactor = 0f
                                        tints = listOf(dev.chrisbanes.haze.HazeTint(headerGlass))
                                    } else Modifier)
                                    .drawBehind {
                                        if (!glassHaze.blurEnabled && scrimSolid > 0f) drawRect(headerGlass.copy(alpha = headerGlass.alpha * scrimSolid))
                                        drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(
                                            0f to headerScrim.copy(alpha = 0.55f * (1f - scrimSolid)),
                                            0.7f to headerScrim.copy(alpha = 0.22f * (1f - scrimSolid)),
                                            1f to Color.Transparent))
                                    } else Modifier)) { tabTopBar() }
                            if (tvLayout) dev.asfakul.yumeiro.ui.tv.TvNavRail(
                                currentRoute = tabRoute,
                                selectedFocus = railFocus,
                                items = barItemsShown,
                                onNavigate = onBarNavigate,
                                onReselect = yumixRetap,
                                activeRoute = barActive,
                                onSettings = { navigateSub(Screen.Settings.route) },
                                modifier = Modifier.align(Alignment.CenterStart),
                            )
                        }
                    }
                    // Old direct routes of the tabs (deep links, saved state) land on the pager page.
                    composable(Screen.Music.route) { LaunchedEffect(Unit) { navigateTop(Screen.Music.route) } }
                    composable(Screen.Videos.route) { LaunchedEffect(Unit) { navigateTop(Screen.Videos.route) } }
                    composable(Screen.Stream.route) { LaunchedEffect(Unit) { openVideos(dev.asfakul.yumeiro.ui.screens.online.VideoSource.LIVE) } }
                    composable(Screen.Library.route) { LaunchedEffect(Unit) { navigateTop(Screen.Library.route) } }

                    page(subPad, Screen.OnlineSearch.route) {
                        OpaquePage {
                        OnlineSearchScreen(
                            onBack = popSub,
                            onOpenTitle = openOnline,
                            onOpenExtensions = { navigateSub(Screen.Extensions.route) },
                        )
                        }
                    }
                    listOf(
                        Screen.Explore to null,
                        Screen.Anime to dev.asfakul.yumeiro.ui.screens.online.ExploreVideoCatalog.ANIME,
                        Screen.Streaming to dev.asfakul.yumeiro.ui.screens.online.ExploreVideoCatalog.STREAMING,
                    ).forEach { (destination, videoCatalog) ->
                        page(subPad, destination.route) {
                            OpaquePage {
                                dev.asfakul.yumeiro.ui.screens.online.ExploreScreen(
                                    onBack = popSub,
                                    videoCatalog = videoCatalog,
                                    initialLibrary = lastLibrary,
                                    onOpenVideo = openOnline,
                                    onOpenManga = { item -> navigateSub(Screen.MangaTitle.route(item.providerId, item.url, item.title, item.cover)) },
                                    onOpenNovel = { item -> navigateSub(Screen.NovelTitle.route(item.pluginId, item.path, item.name, item.cover)) },
                                    onOpenExtensions = { navigateSub(Screen.Extensions.route) },
                                    onOpenMangaSources = { navigateSub(Screen.SourcesHub.route(1)) },
                                    onOpenNovelSources = { navigateSub(Screen.NovelSources.route) },
                                    onOpenMigration = { navigateSub(Screen.Manga.route) },
                                    extensionsContent = { category, close ->
                                        ExtensionsScreen(
                                            onBack = close,
                                            onOpenMarket = { navigateSub(Screen.ExtensionMarket.route) },
                                            onOpenSources = { navigateSub(Screen.SourcesHub.route()) },
                                            onOpenScriptRepos = { navigateSub(Screen.SourcesHub.route(5)) },
                                            onOpenHubTab = { navigateSub(Screen.SourcesHub.route(it)) },
                                            onOpenNovels = { navigateSub(Screen.NovelSources.route) },
                                            embedded = true,
                                            mediaFilter = when (category) {
                                                "VIDEO" -> dev.asfakul.yumeiro.ui.screens.online.ExtensionShelf.Media.ANIME
                                                "STREAMING" -> dev.asfakul.yumeiro.ui.screens.online.ExtensionShelf.Media.STREAMING
                                                "MANGA" -> dev.asfakul.yumeiro.ui.screens.online.ExtensionShelf.Media.MANGA
                                                "NOVELS" -> dev.asfakul.yumeiro.ui.screens.online.ExtensionShelf.Media.NOVEL
                                                else -> dev.asfakul.yumeiro.ui.screens.online.ExtensionShelf.Media.ANIME
                                            },
                                        )
                                    },
                                    migrationContent = { close ->
                                        dev.asfakul.yumeiro.fork.MigrationBrowser(onBack = close)
                                    },
                                    // forkbycarl: a source tapped in Explore › Sources opens its own catalog.
                                    onBrowseManga = { id ->
                                        context.getSharedPreferences("manga_home", 0).edit().putString("source", id).apply()
                                        navigateSub(Screen.Manga.route)
                                    },
                                    onBrowseNovel = { id ->
                                        context.getSharedPreferences("novel_reader", 0).edit().putString("source", id).apply()
                                        navigateSub(Screen.Novels.route)
                                    },
                                    onBrowseVideo = { api, pageName, pageData -> navigateSub(Screen.OnlineRow.route(api, api, pageName, pageData)) },
                                )
                            }
                        }
                    }
                    page(subPad, Screen.More.route) {
                        OpaquePage {
                    val pinned = barItemsShown.map { it.route }.toSet()
                    fun visible(id: String) = dev.asfakul.yumeiro.ui.navigation.NavPrefs.SHORTCUT_PREFIX + id !in pinned
                    MoreScreen(
                        onBack = popSub,
                        links = buildList<Pair<String, () -> Unit>> {
                            add("Cola de descargas" to { navigateSub(Screen.Downloads.route) })
                            if (visible("news")) add("Actualizaciones" to { navigateSub(Screen.News.route) })
                            if (visible("update_errors")) add("Errores de actualización" to { navigateSub(Screen.UpdateErrors.route) })
                            if (visible("history")) add("Historial" to { navigateSub(Screen.OnlineHistory.route) })
                            if (visible("stats")) add("Estadísticas" to { navigateSub(Screen.Stats.route) })
                            if (visible("settings")) add("Ajustes" to { navigateSub(Screen.Settings.route) })
                        },
                    )
                        }
                    }
                    page(
                        subPad,
                        Screen.OnlineTitle.route,
                        arguments = listOf(
                            navArgument(Screen.OnlineTitle.ARG_API) { type = NavType.StringType; defaultValue = "" },
                            navArgument(Screen.OnlineTitle.ARG_URL) { type = NavType.StringType; defaultValue = "" },
                        ),
                    ) { entry ->
                        // r41 item 64: the title page wears its poster's colours (the preview's poster at once,
                        // the loaded page's poster when it was opened from a link).
                        val posterApi = entry.arguments?.getString(Screen.OnlineTitle.ARG_API).orEmpty()
                        val posterUrlArg = entry.arguments?.getString(Screen.OnlineTitle.ARG_URL).orEmpty()
                        dev.asfakul.yumeiro.ui.theme.PosterThemed(dev.asfakul.yumeiro.online.OnlineRepository.previews["$posterApi|$posterUrlArg"]?.posterUrl, tintSurfaces = true) {
                        OpaquePage {
                        androidx.compose.runtime.CompositionLocalProvider(dev.asfakul.yumeiro.ui.screens.intel.LocalRecOpener provides openRec) {
                        OnlineDetailScreen(
                            api = entry.arguments?.getString(Screen.OnlineTitle.ARG_API).orEmpty(),
                            url = entry.arguments?.getString(Screen.OnlineTitle.ARG_URL).orEmpty(),
                            onBack = popSub,
                            onOpenTitle = openOnline,
                            onOpenExtensions = { navigateSub(Screen.Extensions.route) },
                            onPlayVideo = viewModel::playVideo,
                            onOpenSearch = { navigateSub(Screen.OnlineSearch.route) },
                        )
                        }
                        }
                        }
                    }
                    page(
                        subPad,
                        Screen.OnlineRow.route,
                        arguments = listOf(Screen.OnlineRow.ARG_API, Screen.OnlineRow.ARG_TITLE, Screen.OnlineRow.ARG_NAME, Screen.OnlineRow.ARG_DATA)
                            .map { a -> navArgument(a) { type = NavType.StringType; defaultValue = "" } },
                    ) { entry ->
                        OpaquePage {
                        dev.asfakul.yumeiro.ui.screens.online.OnlineRowScreen(
                            api = entry.arguments?.getString(Screen.OnlineRow.ARG_API).orEmpty(),
                            title = entry.arguments?.getString(Screen.OnlineRow.ARG_TITLE).orEmpty(),
                            pageName = entry.arguments?.getString(Screen.OnlineRow.ARG_NAME).orEmpty(),
                            pageData = entry.arguments?.getString(Screen.OnlineRow.ARG_DATA).orEmpty(),
                            onBack = popSub,
                            onOpenTitle = openOnline,
                            onOpenExtensions = { navigateSub(Screen.Extensions.route) },
                        )
                        }
                    }
                    page(subPad, Screen.Stats.route) {
                        OpaquePage { dev.asfakul.yumeiro.ui.screens.stats.StatsScreen(onBack = popSub) }
                    }
                    page(subPad, Screen.OnlineUpcoming.route) {
                        OpaquePage {
                        dev.asfakul.yumeiro.ui.screens.online.UpcomingScreen(onBack = popSub, onSearch = { q ->
                            dev.asfakul.yumeiro.ui.screens.online.OnlineSearchPending.query = q
                            navigateSub(Screen.OnlineSearch.route)
                        })
                        }
                    }
                    page(
                        subPad, Screen.OnlineDiscover.route,
                        arguments = listOf(navArgument(Screen.OnlineDiscover.ARG_F) { type = NavType.StringType; defaultValue = "" }),
                    ) { entry ->
                        OpaquePage {
                        dev.asfakul.yumeiro.ui.screens.online.DiscoverScreen(
                            initial = dev.asfakul.yumeiro.sources.hub.DiscoverFilter.decode(entry.arguments?.getString(Screen.OnlineDiscover.ARG_F)),
                            onBack = popSub, onOpenTitle = openOnline,
                        )
                        }
                    }
                    page(
                        subPad, Screen.OnlineGenres.route,
                        arguments = listOf(navArgument(Screen.OnlineGenres.ARG_K) { type = NavType.StringType; defaultValue = "all" }),
                    ) { entry ->
                        OpaquePage {
                        dev.asfakul.yumeiro.ui.screens.online.GenresScreen(
                            initialKind = dev.asfakul.yumeiro.sources.hub.GenreCatalog.Kind.entries.firstOrNull { it.name.equals(entry.arguments?.getString(Screen.OnlineGenres.ARG_K), true) }
                                ?: dev.asfakul.yumeiro.sources.hub.GenreCatalog.Kind.ALL,
                            onBack = popSub,
                            onOpen = { navigateSub(Screen.OnlineDiscover.route(it)) },
                            onSearch = { q -> dev.asfakul.yumeiro.ui.screens.online.OnlineSearchPending.query = q; navigateSub(Screen.OnlineSearch.route) },
                        )
                        }
                    }
                    page(subPad, Screen.OnlineServices.route) {
                        OpaquePage {
                        dev.asfakul.yumeiro.ui.screens.online.ServicesScreen(onBack = popSub, onOpen = { navigateSub(Screen.OnlineDiscover.route(it)) })
                        }
                    }
                    page(subPad, Screen.OnlineHistory.route) {
                        OpaquePage {
                        // Q3 (r52): videos played from the phone and songs have their own tabs here.
                        dev.asfakul.yumeiro.ui.screens.online.HistoryPage(onBack = popSub, onOpenTitle = openOnline,
                            device = dev.asfakul.yumeiro.ui.screens.online.DeviceHistory(
                                if (showDeviceVideos) recentlyWatchedVideos else emptyList(), viewModel::playVideo,
                                { viewModel.toggleVideoFavorite(it.id) }, viewModel::showVideoDetails,
                            ),
                            music = dev.asfakul.yumeiro.ui.screens.online.MusicHistoryData(
                                recentlyPlayed, playbackState.currentTrack?.id, { t, q -> viewModel.playTrack(t, q) }, { viewModel.onToggleFavorite(it) },
                            ))
                        }
                    }
                    page(subPad, Screen.Extensions.route) {
                        OpaquePage {
                        ExtensionsScreen(onBack = popSub, onOpenMarket = { navigateSub(Screen.ExtensionMarket.route) }, onOpenSources = { navigateSub(Screen.SourcesHub.route()) }, onOpenScriptRepos = { navigateSub(Screen.SourcesHub.route(5)) },
                            onOpenHubTab = { navigateSub(Screen.SourcesHub.route(it)) }, onOpenNovels = { navigateSub(Screen.NovelSources.route) })
                        }
                    }
                    page(subPad, Screen.ExtensionMarket.route) {
                        OpaquePage {
                        ExtensionMarketScreen(onBack = popSub, onOpenExtensions = { navigateSub(Screen.Extensions.route) }, onOpenScriptRepos = { navigateSub(Screen.SourcesHub.route(5)) })
                        }
                    }

                    page(subPad, Screen.SourcesHub.route, arguments = listOf(navArgument(Screen.SourcesHub.ARG) { type = NavType.IntType; defaultValue = -1 })) { entry ->
                        OpaquePage {
                            androidx.compose.runtime.CompositionLocalProvider(dev.asfakul.yumeiro.ui.screens.sources.LocalOpenSourceStatus provides { navigateSub(Screen.SourceHealth.route) }) {
                                dev.asfakul.yumeiro.ui.screens.sources.SourcesHubScreen(onBack = popSub, initialTab = entry.arguments?.getInt(Screen.SourcesHub.ARG) ?: -1, onOpenCloudStream = { navigateSub(Screen.Extensions.route) }, onOpenNovels = { navigateSub(Screen.NovelSources.route) })
                            }
                        }
                    }
                    page(subPad, Screen.SourceHealth.route) {
                        OpaquePage { dev.asfakul.yumeiro.ui.screens.sources.SourceHealthScreen(onBack = popSub) }
                    }
                    page(subPad, Screen.News.route) {
                        OpaquePage {
                            val newsOnBar = barItemsShown.any { it.route == dev.asfakul.yumeiro.ui.navigation.NavPrefs.SHORTCUT_PREFIX + "news" }
                            Column(Modifier.fillMaxSize()) {
                                if (newsOnBar) pageTopBar("Novedades")
                                else dev.asfakul.yumeiro.ui.screens.library.LibraryTopBar("Novedades", onBack = popSub)
                                dev.asfakul.yumeiro.fork.NewsPage(
                                    onOpenTitle = openOnline,
                                    onOpenManga = { p, u, t, i -> navigateSub(Screen.MangaTitle.route(p, u, t, i)) },
                                    onReadChapter = { p, u, t, c, n -> navigateSub(Screen.MangaReader.route(p, u, t, c, n)) },
                                    onReadNovel = { p, u, t, c -> navigateSub(Screen.NovelReader.route(p, u, t, c)) },
                                    onOpenErrors = { navigateSub(Screen.UpdateErrors.route) },
                                )
                            }
                        }
                    }
                    page(subPad, Screen.UpdateErrors.route) {
                        OpaquePage {
                            val onBar = barItemsShown.any { it.route == dev.asfakul.yumeiro.ui.navigation.NavPrefs.SHORTCUT_PREFIX + "update_errors" }
                            Column(Modifier.fillMaxSize()) {
                                if (onBar) pageTopBar("Errores de actualización")
                                else dev.asfakul.yumeiro.ui.screens.library.LibraryTopBar("Errores de actualización", onBack = popSub)
                                dev.asfakul.yumeiro.fork.UpdateErrorsPage(
                                    onOpenTitle = openOnline,
                                    onOpenManga = { p, u, t, i -> navigateSub(Screen.MangaTitle.route(p, u, t, i)) },
                                    onOpenNovel = { p, u, t, i -> navigateSub(Screen.NovelTitle.route(p, u, t, i)) },
                                )
                            }
                        }
                    }
                    page(subPad, Screen.Manga.route) {
                        OpaquePage {
                            dev.asfakul.yumeiro.ui.screens.manga.MangaHomeScreen(
                                onBack = popSub,
                                onOpenTitle = { navigateSub(Screen.MangaTitle.route(it.providerId, it.url, it.title, it.cover)) },
                                onOpenSources = { navigateSub(Screen.SourcesHub.route(1)) },
                                // Group X (B5): Continue reading opens the chapter itself; the reader restores the exact spot.
                                onResume = { e -> navigateSub(Screen.MangaReader.route(e.providerId, e.url, e.title, e.lastChapterUrl.orEmpty(), e.lastChapterName.orEmpty())) },
                            )
                        }
                    }
                    page(subPad, Screen.Novels.route) {
                        OpaquePage {
                            dev.asfakul.yumeiro.ui.screens.novel.NovelHomeScreen(
                                onBack = popSub,
                                onOpenNovel = { navigateSub(Screen.NovelTitle.route(it.pluginId, it.path, it.name, it.cover)) },
                                onOpenSources = { navigateSub(Screen.NovelSources.route) },
                                onResume = { e -> navigateSub(Screen.NovelReader.route(e.pluginId, e.path, e.name, e.chapterPath.orEmpty())) },
                            )
                        }
                    }
                    page(subPad, Screen.NovelSources.route) {
                        OpaquePage { dev.asfakul.yumeiro.ui.screens.novel.NovelSourcesScreen(onBack = popSub) }
                    }
                    page(subPad, Screen.NovelTitle.route, arguments = listOf("p", "u", "t", "i").map { a -> navArgument(a) { type = NavType.StringType; defaultValue = "" } }) { entry ->
                        val a = entry.arguments
                        androidx.compose.runtime.CompositionLocalProvider(dev.asfakul.yumeiro.ui.screens.intel.LocalRecOpener provides openRec) {
                        dev.asfakul.yumeiro.ui.theme.PosterThemed(a?.getString("i"), tintSurfaces = true) {
                        OpaquePage {
                            dev.asfakul.yumeiro.ui.screens.novel.NovelDetailScreen(
                                pluginId = a?.getString("p").orEmpty(), path = a?.getString("u").orEmpty(), name = a?.getString("t").orEmpty(),
                                cover = a?.getString("i")?.takeIf { it.isNotBlank() }, onBack = popSub,
                                onRead = { n, ch -> navigateSub(Screen.NovelReader.route(n.pluginId, n.path, n.name, ch.path)) },
                            )
                        }
                        }
                        }
                    }
                    page(subPad, Screen.NovelReader.route, arguments = listOf("p", "u", "t", "c").map { a -> navArgument(a) { type = NavType.StringType; defaultValue = "" } }) { entry ->
                        val a = entry.arguments
                        dev.asfakul.yumeiro.ui.theme.PosterThemed(null, tintSurfaces = true) {
                            OpaquePage {
                                dev.asfakul.yumeiro.ui.screens.novel.NovelReaderScreen(
                                    pluginId = a?.getString("p").orEmpty(), path = a?.getString("u").orEmpty(), name = a?.getString("t").orEmpty(),
                                    chapterPath = a?.getString("c").orEmpty(), onBack = popSub,
                                )
                            }
                        }
                    }
                    page(subPad, Screen.WebSites.route) {
                        OpaquePage { dev.asfakul.yumeiro.ui.screens.sites.WebSitesScreen(onBack = popSub, only = dev.asfakul.yumeiro.online.web.SavedSites.Kind.WEBSITE) }
                    }
                    page(subPad, Screen.Sports.route) {
                        OpaquePage {
                            // B15 "watch sports": back on Live TV with the user's own sports channels picked.
                            dev.asfakul.yumeiro.ui.screens.stream.SportsScreen(onBack = popSub, onWatch = {
                                dev.asfakul.yumeiro.ui.screens.stream.StreamLaunch.watchSports()
                                openVideos(dev.asfakul.yumeiro.ui.screens.online.VideoSource.LIVE)
                            }, onWatchOn = { q ->
                                // r36 C1: a broadcaster from Where to watch: Live TV searches the person's channels for it.
                                if (q == null) dev.asfakul.yumeiro.ui.screens.stream.StreamLaunch.watchSports() else dev.asfakul.yumeiro.ui.screens.stream.StreamLaunch.watchOn(q)
                                openVideos(dev.asfakul.yumeiro.ui.screens.online.VideoSource.LIVE)
                            })
                        }
                    }
                    page(subPad, Screen.Telegram.route) {
                        OpaquePage { dev.asfakul.yumeiro.ui.screens.sites.WebSitesScreen(onBack = popSub, only = dev.asfakul.yumeiro.online.web.SavedSites.Kind.TELEGRAM) }
                    }
                    page(subPad, Screen.Reddit.route) {
                        OpaquePage { dev.asfakul.yumeiro.ui.screens.sites.RedditScreen(onBack = popSub) }
                    }
                    page(subPad, Screen.MangaTitle.route, arguments = listOf("p", "u", "t", "i").map { a -> navArgument(a) { type = NavType.StringType; defaultValue = "" } }) { entry ->
                        val a = entry.arguments
                        androidx.compose.runtime.CompositionLocalProvider(dev.asfakul.yumeiro.ui.screens.intel.LocalRecOpener provides openRec) {
                        dev.asfakul.yumeiro.ui.theme.PosterThemed(a?.getString("i"), tintSurfaces = true) {
                        OpaquePage {
                            dev.asfakul.yumeiro.ui.screens.manga.MangaDetailScreen(
                                providerId = a?.getString("p").orEmpty(), url = a?.getString("u").orEmpty(), title = a?.getString("t").orEmpty(),
                                cover = a?.getString("i")?.takeIf { it.isNotBlank() },
                                onBack = popSub,
                                onRead = { m, ch, advisory ->
                                    val key = dev.asfakul.yumeiro.online.meta.MangaFacts.stableKey(m.providerId, m.url, m.title)
                                    mangaAdvisoryHandoff.value = key to advisory
                                    navigateSub(Screen.MangaReader.route(m.providerId, m.url, m.title, ch.url, ch.name))
                                },
                                onOpenTitle = { m -> navigateSub(Screen.MangaTitle.route(m.providerId, m.url, m.title, m.cover)) },
                                onSearchGenre = { genre ->
                                    // The manga home reads both when it opens: this title's source, searching the genre.
                                    context.getSharedPreferences("manga_home", 0).edit()
                                        .putString("source", a?.getString("p").orEmpty()).apply()
                                    dev.asfakul.yumeiro.ui.screens.intel.IntelSearchPending.manga = genre
                                    navigateSub(Screen.Manga.route)
                                },
                            )
                        }
                        }
                        }
                    }
                    page(subPad, Screen.MangaReader.route, arguments = listOf("p", "u", "t", "c", "n").map { a -> navArgument(a) { type = NavType.StringType; defaultValue = "" } }) { entry ->
                        val a = entry.arguments
                        val delivered = remember(entry) { mangaAdvisoryHandoff.value }
                        val key = dev.asfakul.yumeiro.online.meta.MangaFacts.stableKey(
                            a?.getString("p").orEmpty(), a?.getString("u").orEmpty(), a?.getString("t").orEmpty(),
                        )
                        LaunchedEffect(entry) {
                            if (mangaAdvisoryHandoff.value === delivered) mangaAdvisoryHandoff.value = null
                        }
                        OpaquePage {
                            dev.asfakul.yumeiro.ui.screens.manga.MangaReaderScreen(
                                providerId = a?.getString("p").orEmpty(), mangaUrl = a?.getString("u").orEmpty(), mangaTitle = a?.getString("t").orEmpty(),
                                chapterUrl = a?.getString("c").orEmpty(), chapterName = a?.getString("n").orEmpty(), onBack = popSub,
                                initialAdvisory = delivered?.takeIf { it.first == key }?.second,
                                onTitle = {
                                    val id = a?.getString("p").orEmpty()
                                    val url = a?.getString("u").orEmpty()
                                    val previous = navController.previousBackStackEntry
                                    if (previous?.destination?.route == Screen.MangaTitle.route &&
                                        previous?.arguments?.getString("p") == id && previous?.arguments?.getString("u") == url) {
                                        popSub()
                                    } else {
                                        navController.navigate(Screen.MangaTitle.route(id, url, a?.getString("t").orEmpty(), null)) {
                                            popUpTo(entry.destination.id) { inclusive = true }
                                            launchSingleTop = true
                                        }
                                    }
                                },
                            )
                        }
                    }
                    page(subPad, Screen.Privacy.route) {
                        OpaquePage { dev.asfakul.yumeiro.ui.screens.settings.PrivacyScreen(onBack = popSub) }
                    }
                    page(subPad, Screen.Tracking.route) {
                        OpaquePage { dev.asfakul.yumeiro.ui.screens.settings.TrackingScreen(onBack = popSub) }
                    }
                    page(subPad, Screen.TrackedLists.route) {
                        OpaquePage {
                            dev.asfakul.yumeiro.ui.screens.library.TrackedListsScreen(
                                onBack = popSub, onOpenSettings = { navigateSub(Screen.Tracking.route) },
                                onOpenTitle = openTracked,
                            )
                        }
                    }
                    page(subPad, Screen.AiSettings.route) {
                        OpaquePage { dev.asfakul.yumeiro.ui.screens.settings.AiSettingsScreen(onBack = popSub, onPersonal = { navigateSub(Screen.AiPersonal.route) }) }
                    }
                    page(subPad, Screen.Cloud.route) {
                        OpaquePage { dev.asfakul.yumeiro.ui.screens.cloud.CloudScreen(onBack = popSub, onOpenTelegram = { navigateSub(Screen.Telegram.route) }) }
                    }
                    page(subPad, Screen.AudioStories.route) {
                        OpaquePage { dev.asfakul.yumeiro.ui.screens.audiostory.AudioStoriesScreen(onBack = popSub, onPlay = { t, q -> viewModel.playTrack(t, q) }) }
                    }
                    // r76 Q3b / item 84: Shorts from the person's Shorts providers.
                    page(subPad, Screen.Shorts.route) {
                        OpaquePage { dev.asfakul.yumeiro.ui.screens.shorts.ShortsScreen(onBack = popSub) }
                    }
                    page(subPad, Screen.AiPersonal.route) {
                        OpaquePage { dev.asfakul.yumeiro.ui.screens.settings.AiPersonalScreen(onBack = popSub) }
                    }
                    page(subPad, Screen.Assistant.route, arguments = listOf(navArgument(Screen.Assistant.ARG) { type = NavType.StringType; defaultValue = "" })) { entry ->
                        OpaquePage {
                            dev.asfakul.yumeiro.ui.screens.intel.AssistantScreen(
                                initialCategory = dev.asfakul.yumeiro.intel.MediaCategory.of(entry.arguments?.getString(Screen.Assistant.ARG)?.ifBlank { null }),
                                onBack = popSub, onOpenSettings = { navigateSub(Screen.AiSettings.route) }, onOpenRec = openRec,
                            )
                        }
                    }
                    page(subPad, Screen.YouTubeAccount.route) {
                        OpaquePage { dev.asfakul.yumeiro.ui.screens.settings.YouTubeAccountScreen(onBack = popSub) }
                    }
                    page(subPad, Screen.Backup.route) {
                        OpaquePage { dev.asfakul.yumeiro.ui.screens.settings.BackupScreen(onBack = popSub) }
                    }
                    page(subPad, Screen.LocalTitles.route) {
                        OpaquePage {
                            Column(Modifier.fillMaxSize()) {
                                dev.asfakul.yumeiro.ui.screens.library.LibraryTopBar(tr(R.string.my_titles, "My titles"), onBack = popSub)
                                dev.asfakul.yumeiro.ui.screens.library.LocalTitlesGrid(allDeviceVideos, onOpen = { navigateSub(Screen.LocalTitle.route(it)) })
                            }
                        }
                    }
                    page(subPad, Screen.LocalTitle.route, arguments = listOf(navArgument("id") { type = NavType.StringType; defaultValue = "" })) { entry ->
                        OpaquePage {
                            dev.asfakul.yumeiro.ui.screens.library.LocalTitleScreen(
                                id = entry.arguments?.getString("id").orEmpty(), videos = allDeviceVideos, onBack = popSub,
                                onPlay = { v, q -> viewModel.playVideo(v, q) },
                            )
                        }
                    }
                    page(subPad, Screen.WatchTogether.route) {
                        OpaquePage { dev.asfakul.yumeiro.ui.screens.watch.WatchTogetherScreen(onBack = popSub) }
                    }

                    page(subPad, Screen.Downloads.route) {
                        OpaquePage {
                            dev.asfakul.yumeiro.ui.screens.downloads.DownloadsScreen(
                                onBack = popSub,
                                onPlayVideo = viewModel::playVideo,
                                onBrowse = { videoSourcePicked = true; videoSource = dev.asfakul.yumeiro.ui.screens.online.VideoSource.ONLINE; navigateTop(Screen.Videos.route) },
                                // r39 item 31: a saved manga / novel opens its title page (chapters read from the phone).
                                onOpenReading = { r ->
                                    navigateSub(if (r.manga) Screen.MangaTitle.route(r.source, r.url, r.title, r.cover) else Screen.NovelTitle.route(r.source, r.url, r.title, r.cover))
                                },
                                // 22-Dec item 23: the Offline gallery — songs in the music player, the phone's own media here too.
                                gallery = remember {
                                    dev.asfakul.yumeiro.ui.screens.downloads.OfflineGalleryActions(
                                        playSong = { t -> viewModel.playTrack(t, listOf(t)) },
                                        deviceVideos = offlineExits.deviceVideos,
                                        deviceMusic = offlineExits.deviceMusic,
                                    )
                                },
                            )
                        }
                    }

                    page(subPad, Screen.DownloadedTitle.route, arguments = listOf("a", "u", "t").map { a -> navArgument(a) { type = NavType.StringType; defaultValue = "" } }) { entry ->
                        val a = entry.arguments
                        OpaquePage {
                            dev.asfakul.yumeiro.ui.screens.downloads.OfflineTitleScreen(
                                api = a?.getString("a").orEmpty(), titleUrl = a?.getString("u").orEmpty(), title = a?.getString("t").orEmpty(),
                                onBack = popSub, onPlayVideo = viewModel::playVideo, onOpenOnline = openOnlinePage,
                            )
                        }
                    }

                    page(subPad, Screen.OnlineLibrary.route) {
                        OpaquePage {
                            Column(Modifier.fillMaxSize()) {
                                dev.asfakul.yumeiro.ui.screens.library.LibraryTopBar(tr(R.string.my_videos, "My videos"), onBack = popSub)
                                dev.asfakul.yumeiro.ui.screens.library.VideoLibraryContent(
                                    deviceContinue = if (showDeviceVideos) continueWatchingVideos else emptyList(),
                                    onOpenTitle = openOnlinePage,
                                    onPlayVideo = viewModel::playVideo,
                                    onBrowseOnline = popSub,
                                    onOpenHistory = { navigateSub(Screen.OnlineHistory.route) },
                                    onOpenDownloads = { navigateSub(Screen.Downloads.route) },
                                    // The old Library "Videos" tab header (stats + History / Downloads /
                                    // Watch together / Sources) moved here with the tab.
                                    header = {
                                        val h by dev.asfakul.yumeiro.online.OnlineHistory.entries.collectAsState()
                                        val b by dev.asfakul.yumeiro.online.OnlineBookmarks.items.collectAsState()
                                        val d by dev.asfakul.yumeiro.online.download.PrivateDownloads.visibleState()
                                        dev.asfakul.yumeiro.ui.screens.library.VideoLibraryHero(
                                            historyCount = h.size, savedCount = b.count { it.listed }, downloadCount = d.size,
                                            onHistory = { navigateSub(Screen.OnlineHistory.route) },
                                            onDownloads = { navigateSub(Screen.Downloads.route) },
                                            onTogether = { navigateSub(Screen.WatchTogether.route) },
                                            onSources = { navigateSub(Screen.SourcesHub.route()) },
                                        )
                                    },
                                )
                            }
                        }
                    }

                    listOf(Screen.ReadingLibrary, Screen.MangaLibrary, Screen.NovelLibrary).forEach { shelf ->
                    page(subPad, shelf.route) {
                        OpaquePage {
                            val readingTab = when (shelf) {
                                Screen.MangaLibrary -> dev.asfakul.yumeiro.ui.screens.library.ReadingTab.MANGA
                                Screen.NovelLibrary -> dev.asfakul.yumeiro.ui.screens.library.ReadingTab.NOVELS
                                else -> null
                            }
                            val readingTitle = when (readingTab) {
                                dev.asfakul.yumeiro.ui.screens.library.ReadingTab.MANGA -> tr(R.string.manga, "Manga")
                                dev.asfakul.yumeiro.ui.screens.library.ReadingTab.NOVELS -> tr(R.string.novels, "Novels")
                                null -> tr(R.string.reading, "Reading")
                            }
                            val shortcutId = when (readingTab) {
                                dev.asfakul.yumeiro.ui.screens.library.ReadingTab.MANGA -> "manga_library"
                                dev.asfakul.yumeiro.ui.screens.library.ReadingTab.NOVELS -> "novel_library"
                                null -> "reading"
                            }
                            val readingOnBar = barItemsShown.any { it.route == dev.asfakul.yumeiro.ui.navigation.NavPrefs.SHORTCUT_PREFIX + shortcutId }
                            // r32 item 18: like the tabs, Reading's top nav slides away on scroll and returns at the top.
                            val navAway by androidx.compose.animation.core.animateFloatAsState(
                                if (readingOnBar && !tvLayout && chromeHidden) 1f else 0f,
                                androidx.compose.animation.core.tween(if (reducedMotionOn) 0 else if (chromeHidden) 160 else 220, easing = dev.asfakul.yumeiro.ui.components.YuMotion.Standard),
                                label = "reading_nav")
                            androidx.compose.runtime.CompositionLocalProvider(dev.asfakul.yumeiro.ui.components.LocalDockInset provides if (subRunsUnderDock) dockInset else 0.dp) {
                            Column(Modifier.fillMaxSize().then(if (readingOnBar && !tvLayout) Modifier.nestedScroll(dev.asfakul.yumeiro.ui.components.PageChrome.connection) else Modifier)) {
                                // r31 corrections item 4: Reading is a bar link, so it keeps the tabs' top nav (no back arrow).
                                if (readingOnBar) Box(Modifier.clipToBounds().layout { m, c ->
                                    val pl = m.measure(c)
                                    val h = (pl.height * (1f - navAway)).toInt()
                                    layout(pl.width, h) { pl.placeRelative(0, h - pl.height) }
                                }.graphicsLayer { alpha = 1f - navAway }.testTag("app_top_nav")) { pageTopBar(readingTitle) }
                                else dev.asfakul.yumeiro.ui.screens.library.LibraryTopBar(readingTitle, onBack = popSub)
                                // r31 §8 (F2): Reading = Manga + Novels tabs.
                                dev.asfakul.yumeiro.ui.screens.library.ReadingPage(
                                    onOpenManga = { navigateSub(Screen.MangaTitle.route(it.providerId, it.url, it.title, it.cover)) },
                                    onOpenMangaSources = { navigateSub(Screen.SourcesHub.route(1)) },
                                    onResumeManga = { e -> navigateSub(Screen.MangaReader.route(e.providerId, e.url, e.title, e.lastChapterUrl.orEmpty(), e.lastChapterName.orEmpty())) },
                                    onOpenNovel = { navigateSub(Screen.NovelTitle.route(it.pluginId, it.path, it.name, it.cover)) },
                                    onOpenNovelSources = { navigateSub(Screen.NovelSources.route) },
                                    onResumeNovel = { e -> navigateSub(Screen.NovelReader.route(e.pluginId, e.path, e.name, e.chapterPath.orEmpty())) },
                                    fixedTab = readingTab,
                                    onTabActive = { lastLibrary = it.name },
                                )
                            }
                            }
                        }
                    }

                    }

                    page(
                        subPad,
                        Screen.PlaylistDetail.route,
                        arguments = listOf(navArgument(Screen.PlaylistDetail.ARG) { type = NavType.StringType }),
                    ) { entry ->
                        OpaquePage {
                        PlaylistDetailScreen(
                            slug = entry.arguments?.getString(Screen.PlaylistDetail.ARG).orEmpty(),
                            onBack = popSub,
                            onOpenMarket = { navigateSub(Screen.Market.route) },
                        )
                        }
                    }

                    page(subPad, Screen.Market.route) {
                        OpaquePage {
                        PlaylistMarketScreen(
                            onBack = popSub,
                            onOpenPlaylist = { id -> navigateSub(Screen.PlaylistDetail.route(id)) },
                        )
                        }
                    }

                    page(subPad, Screen.Settings.route) {
                        OpaquePage {
                        androidx.compose.runtime.CompositionLocalProvider(dev.asfakul.yumeiro.ui.components.LocalDockInset provides if (subRunsUnderDock) dockInset else 0.dp) {
                        SettingsScreen(
                            onBackClick = popSub,
                            onHome = { navigateTop(Screen.Home.route) },
                            onRescanClick = viewModel::scanMedia,
                            onNavigateToEqualizer = { navigateSub(Screen.Equalizer.route) },
                            onClearWatchHistory = viewModel::clearWatchHistory,
                            onClearListeningHistory = viewModel::clearListeningHistory,
                            onOpenPage = { page ->
                                navigateSub(when (page) {
                                    "sources" -> Screen.SourcesHub.route()
                                    "tracking" -> Screen.Tracking.route
                                    "ai" -> Screen.AiSettings.route
                                    "backup" -> Screen.Backup.route
                                    "together" -> Screen.WatchTogether.route
                                    "health" -> Screen.SourceHealth.route
                                    "youtube" -> Screen.YouTubeAccount.route
                                    "stats" -> Screen.Stats.route
                                    "websites" -> Screen.WebSites.route
                                    "telegram" -> Screen.Telegram.route
                                    "cloud" -> { dev.asfakul.yumeiro.cloud.CloudNav.startTab = dev.asfakul.yumeiro.cloud.CloudNav.Tab.SETTINGS; Screen.Cloud.route }
                                    "extensions" -> Screen.Extensions.route
                                    "market" -> Screen.ExtensionMarket.route
                                    "updateerrors" -> Screen.UpdateErrors.route
                                    else -> Screen.Privacy.route
                                })
                            },
                        )
                        }
                        }
                    }

                    page(subPad, Screen.MusicServer.route) {
                        OpaquePage {
                            dev.asfakul.yumeiro.ui.screens.music.MusicServerScreen(onBack = popSub, onPlay = { t, q -> viewModel.playTrack(t, q) })
                        }
                    }
                    page(subPad, Screen.Equalizer.route) {
                        OpaquePage {
                        EqualizerScreen(
                            state = equalizerState,
                            onBackClick = popSub,
                            onToggleEnabled = viewModel::setEqualizerEnabled,
                            onBandLevelChange = viewModel::setEqualizerBandLevel,
                            onPresetSelect = viewModel::applyEqualizerPreset,
                            onBassBoostChange = viewModel::setBassBoostStrength,
                            onVirtualizerChange = viewModel::setVirtualizerStrength,
                            onResetToDefault = viewModel::resetEqualizerToDefault
                        )
                        }
                    }
                }
                if (spaceOpen) dev.asfakul.yumeiro.ui.space.SpaceSheet(
                    onDismiss = { spaceOpen = false },
                    onOpen = { tool -> onBarNavigate(dev.asfakul.yumeiro.ui.navigation.NavPrefs.SHORTCUT_PREFIX + tool.id) },
                    onOpenRoute = { navigateSub(it) },
                )
                // r31 corrections item 3: the Music icon opens Online / Offline (and the Mix) as the one sheet.
                if (musicSourceOpen) dev.asfakul.yumeiro.ui.components.SourceSheet(
                    heading = tr(R.string.play_music_from, "Play music from"),
                    options = dev.asfakul.yumeiro.ui.screens.music.musicSourceOptions(rawTracks.size, isOnline,
                        server = musicServerConfig?.let { it.name.ifBlank { it.url } }, withServer = true),
                    selectedKey = musicMode.key,
                    onSelect = { key ->
                        musicSourceOpen = false
                        if (key == dev.asfakul.yumeiro.ui.screens.music.MUSIC_SERVER_KEY) navigateSub(Screen.MusicServer.route)
                        else pickMusic(dev.asfakul.yumeiro.ui.screens.music.MusicMode.of(key))
                    },
                    onDismiss = { musicSourceOpen = false },
                    sheetTag = "music_source_sheet",
                )
            }
        }

        // r31 corrections item 4: ONE dock for the whole app. It used to be two (one inside the Home page, one as the
        // Scaffold bar of sub-pages), so going from Library to Reading or Settings (bar links that are sub-pages)
        // swapped in a new bar: the lit pill jumped without its slide, the row scroll reset and the page under it
        // re-measured. Now the same instance stays and only its lit item moves.
        val dockOnHome = navRoute == Screen.Home.route
        val dockShown = dockOnHome || subBarOn
        val dockDensity = androidx.compose.ui.platform.LocalDensity.current
        AnimatedVisibility(
            visible = dockShown,
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .notPlacedWhen(underPlayer)
                .padding(start = if (tvLayout) dev.asfakul.yumeiro.ui.tv.TvRailWidth else 0.dp)
                .testTag("app_dock"),
            enter = fadeIn(tween(if (reducedMotionOn) 0 else 150)),
            exit = fadeOut(tween(if (reducedMotionOn) 0 else 120)),
        ) {
            Box(Modifier.fillMaxWidth().onSizeChanged { with(dockDensity) { it.height.toDp() }.let { h -> if (h != tabBottomH) tabBottomH = h } }
                .then(if (isSubpage) Modifier.testTag("sub_dock") else Modifier)) {
                // The tab pages are the blur source; over sub-pages the dock uses its denser fill.
                androidx.compose.runtime.CompositionLocalProvider(dev.asfakul.yumeiro.ui.theme.LocalGlassHaze provides (if (dockOnHome) glassHaze else null)) {
                    tabBottomBar(dockOnHome || subNavOn)
                }
            }
        }

        // Full Now Playing Screen Overlay
        AnimatedVisibility(
            visible = isNowPlayingExpanded && playbackState.currentTrack != null,
            enter = slideInVertically(initialOffsetY = { it }, animationSpec = tween(280, easing = FastOutSlowInEasing)),
            exit = slideOutVertically(targetOffsetY = { it }, animationSpec = tween(280, easing = FastOutSlowInEasing)) // OWN-14: as long as the way in
        ) {
            // 22-Dec item 60: Remove / Play next / Move to end for queued songs.
            val queueOps = remember(viewModel) { dev.asfakul.yumeiro.ui.screens.player.QueueOps(viewModel::removeFromQueue, viewModel::moveInQueue) }
            androidx.compose.runtime.CompositionLocalProvider(dev.asfakul.yumeiro.ui.screens.player.LocalQueueOps provides queueOps) {
            NowPlayingScreen(
                playbackState = playbackState,
                positionMs = positionProvider,
                onClose = viewModel::closeNowPlaying,
                onTogglePlayPause = viewModel::togglePlayPause,
                onNext = viewModel::next,
                onPrevious = viewModel::previous,
                onSeek = viewModel::seekTo,
                onToggleShuffle = viewModel::toggleShuffle,
                onCycleRepeat = viewModel::cycleRepeatMode,
                onToggleFavorite = viewModel::onToggleFavorite,
                onPlayQueueIndex = viewModel::playQueueIndex,
                onDismissError = viewModel::clearPlaybackError,
                onOpenEqualizer = {
                    viewModel.closeNowPlaying()
                    navigateSub(Screen.Equalizer.route)
                },
                onMoreOptions = { playbackState.currentTrack?.let(viewModel::openTrackOptions) },
                sleepTimer = viewModel.sleepTimer,
            )
            }
        }

        // r44 music: a long-press on a YouTube Music song opens this same sheet.
        LaunchedEffect(Unit) {
            dev.asfakul.yumeiro.music.MusicActions.request.collect { t -> if (t != null) { viewModel.openTrackOptions(t); dev.asfakul.yumeiro.music.MusicActions.taken() } }
        }
        var editingTrack by remember { mutableStateOf<dev.asfakul.yumeiro.data.model.AudioTrack?>(null) }
        val ringScope = rememberCoroutineScope()
        // Android 9 only: copying a downloaded song into Ringtones needs storage access.
        var ringAfterStorage by remember { mutableStateOf<dev.asfakul.yumeiro.data.model.AudioTrack?>(null) }
        fun setRingtone(track: dev.asfakul.yumeiro.data.model.AudioTrack) {
            if (!dev.asfakul.yumeiro.music.Ringtones.canWrite(context)) {
                dev.asfakul.yumeiro.ui.components.AppMessages.info(context, tr(R.string.rt_allow, "Allow YumePlus to modify system settings, then tap Set as ringtone again"))
                dev.asfakul.yumeiro.music.Ringtones.askPermission(context)
                return
            }
            ringScope.launch {
                val r = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { dev.asfakul.yumeiro.music.Ringtones.set(context, track) } }
                if (r.isSuccess) dev.asfakul.yumeiro.ui.components.AppMessages.success(context, tr(R.string.rt_done, "“%1\$s” is your ringtone now", track.title))
                else dev.asfakul.yumeiro.ui.components.AppMessages.error(context, tr(R.string.rt_failed, "Couldn't set the ringtone"))
            }
        }
        val storageAsk = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok ->
            val t = ringAfterStorage; ringAfterStorage = null
            if (ok && t != null) setRingtone(t) else if (t != null) dev.asfakul.yumeiro.ui.components.AppMessages.error(context, tr(R.string.rt_failed, "Couldn't set the ringtone"))
        }

        // Song Options Bottom Sheet
        actionTrack?.let { track ->
            val yt = remember(track) { dev.asfakul.yumeiro.online.download.SongDownloads.fromTrack(track) }
            // Whether the song has a file on the phone (a disk check, so off the main thread).
            val ringable by androidx.compose.runtime.produceState(false, track) {
                value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { dev.asfakul.yumeiro.music.Ringtones.sourceOf(context, track) != null }
            }
            val pins by dev.asfakul.yumeiro.youtube.music.SpeedDial.pinned.collectAsState()
            // 22-Dec item 17: a song in the offline cache shows its size and can be removed from it.
            val cachedBytes by androidx.compose.runtime.produceState(0L, track) {
                value = yt?.let { y ->
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        runCatching { dev.asfakul.yumeiro.youtube.music.SongCache.sizeOf(context, y.id) }.getOrDefault(0L)
                    }
                } ?: 0L
            }
            SongActionBottomSheet(
                track = track,
                onDismiss = viewModel::closeTrackOptions,
                onPlayNext = { viewModel.playNext(track) },
                onAddToQueue = { viewModel.addToQueue(track) },
                onAddToPlaylist = { viewModel.openAddToPlaylistTracks(listOf(track)) },
                onToggleFavorite = { viewModel.onToggleFavorite(track) },
                onShowDetails = { trackForDetailsDialog = track },
                onDownload = if (yt != null) ({
                    dev.asfakul.yumeiro.online.download.SongDownloads.ask(track)
                }) else null,
                onPin = yt?.let { item -> {
                    val now = dev.asfakul.yumeiro.youtube.music.SpeedDial.toggle(context, item)
                    dev.asfakul.yumeiro.ui.components.AppMessages.success(context,
                        if (now) tr(R.string.sd_pinned, "Pinned to speed dial") else tr(R.string.sd_unpinned, "Removed from speed dial"))
                } },
                pinned = yt != null && pins.any { it.id == yt.id },
                onEdit = { editingTrack = track },
                onRingtone = if (ringable) ({
                    if (dev.asfakul.yumeiro.music.Ringtones.needsStorage(context, track)) {
                        ringAfterStorage = track
                        storageAsk.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    } else setRingtone(track)
                }) else null,
                removeCached = yt?.takeIf { cachedBytes > 0 }?.let { y ->
                    tr(R.string.ym_cache_remove, "Remove from offline cache (%1\$s)", dev.asfakul.yumeiro.youtube.music.SongCache.label(cachedBytes)) to {
                        ringScope.launch(kotlinx.coroutines.Dispatchers.IO) { dev.asfakul.yumeiro.youtube.music.SongCache.remove(context, y.id) }
                        Unit
                    }
                },
            )
        }
        editingTrack?.let { t ->
            dev.asfakul.yumeiro.ui.screens.music.SongEditDialog(t, onSave = { e -> viewModel.editTrack(t, e) }, onDismiss = { editingTrack = null })
        }

        // One "Download song" sheet for every Music surface (Online, Mix, Now Playing options).
        val songDownload by dev.asfakul.yumeiro.online.download.SongDownloads.request.collectAsState()
        songDownload?.let { song ->
            dev.asfakul.yumeiro.ui.screens.online.YouTubeDownloadSheet(song) { dev.asfakul.yumeiro.online.download.SongDownloads.dismiss() }
        }

        // Add to Playlist Dialog
        if (showAddToPlaylistDialog) {
            AddToPlaylistDialog(
                playlists = playlists,
                onSelectPlaylist = { playlistId ->
                    viewModel.addTracksToPlaylist(playlistId, pendingPlaylistTrackIds)
                },
                onCreateNewPlaylist = { name ->
                    viewModel.createPlaylist(name, pendingPlaylistTrackIds)
                    viewModel.closeAddToPlaylist()
                },
                onDismiss = viewModel::closeAddToPlaylist
            )
        }

        // Song Details Dialog
        trackForDetailsDialog?.let { track ->
            SongDetailsDialog(
                track = track,
                onDismiss = { trackForDetailsDialog = null }
            )
        }

        // Video Details Dialog
        videoForDetails?.let { video ->
            VideoDetailsDialog(
                video = video,
                onDismiss = viewModel::dismissVideoDetails,
                onPlay = { viewModel.playVideo(video) },
                onToggleFavorite = { viewModel.toggleVideoFavorite(video.id) },
                onHideFolder = { viewModel.hideVideoFolder(video.folderPath) },
                onAddToTitle = {
                    addToTitle = listOf(dev.asfakul.yumeiro.library.LocalLibrary.Linked(video.id, video.uri, video.title)) to video.folderName
                },
            )
        }
        addToTitle?.let { (files, name) ->
            dev.asfakul.yumeiro.ui.screens.library.AddToTitleSheet(files, name, allDeviceVideos, onDismiss = { addToTitle = null })
        }

        // Manage Hidden Folders Dialog
        if (showManageHiddenFoldersDialog) {
            ManageHiddenFoldersDialog(
                hiddenFolderPaths = hiddenVideoFolderPaths,
                folders = videoFolders,
                onDismiss = { viewModel.setShowManageHiddenFolders(false) },
                onUnhideFolder = viewModel::unhideVideoFolder,
                onUnhideAll = viewModel::unhideAllVideoFolders
            )
        }

        // R28 item 13: "How was it?" once, as a modal, after a title is finished and the player is closed.
        dev.asfakul.yumeiro.ui.screens.intel.FinishedRatingHost(playerOpen = activePlayingVideo != null)

        // Full-screen Video Player Modal
        // Media opened from the Stream tab or from other apps ("Open with" / "Share")
        val incoming by IncomingMedia.pending.collectAsStateWithLifecycle()
        // r34 item 8/9: decorative tickers behind a full-screen video stop (PlayingNow.covered).
        val playerCovers = activePlayingVideo != null && !videoMinimized
        androidx.compose.runtime.DisposableEffect(playerCovers) {
            dev.asfakul.yumeiro.online.PlayingNow.cover(playerCovers)
            onDispose { dev.asfakul.yumeiro.online.PlayingNow.cover(false) }
        }
        LaunchedEffect(activePlayingVideo == null) {
            if (activePlayingVideo == null) {
                videoMinimized = false
                // OL-1: a website tab hidden by playing one of its videos comes back when the player closes.
                dev.asfakul.yumeiro.ui.screens.sites.WebsiteTab.onPlayerClosed()
            }
        }
        LaunchedEffect(incoming) {
            incoming?.let { viewModel.playVideo(it); IncomingMedia.consume() }
        }

        activePlayingVideo?.let { video ->
            // R15: a new video from any source opens full screen, also out of the floating player
            // and out of system picture-in-picture. A failover / quality switch of the same title
            // (new link id, same title) keeps the window where it is.
            val shownKey = rememberSaveable { mutableStateOf<String?>(null) }
            val hostActivity = LocalContext.current.findActivityOrNull()
            LaunchedEffect(video.id) {
                if (dev.asfakul.yumeiro.player.PlayerSurfaceRules.isNewVideo(shownKey.value, video.id)) {
                    videoMinimized = false
                    hostActivity?.let { dev.asfakul.yumeiro.player.PlayerSurfaceRules.expandFromPip(it) }
                }
                shownKey.value = video.id
            }
            ForceDarkTheme {
                val videoQueue by viewModel.videoQueue.collectAsStateWithLifecycle()
                val nextVideo = remember(video.id, videoQueue) { viewModel.nextVideoInQueue() }
                val hasPreviousVideo = remember(video.id, videoQueue) { viewModel.previousVideoInQueue() != null }
                val onlineState by dev.asfakul.yumeiro.online.OnlineSession.state.collectAsStateWithLifecycle()
                // Online title: episodes, sources, Sub/Dub and next episode come from the session.
                val online = onlineState?.takeIf { video.id.startsWith("online:") }
                val nextEpisode = remember(online?.index, online?.episodes) { if (online != null) dev.asfakul.yumeiro.online.OnlineSession.nextItem() else null }
                val closePlayer: () -> Unit = { viewModel.closeVideoPlayer(); dev.asfakul.yumeiro.online.OnlineSession.end() }
                // YouTube videos and online titles open on a watch page (player docked on top,
                // details / episodes / related below). Device videos keep the classic full player.
                val isYt = video.id.startsWith("yt:")
                // Stream tab: previous / next channel of the open playlist, like episodes.
                // r31c item 16: a signed-in Telegram video ("tg:" id, kept for resume) plays in the same stream player.
                val isStream = video.id.startsWith("stream:") || video.id.startsWith("tg:")
                val streamPlaylist by dev.asfakul.yumeiro.stream.StreamRepository.playlist.collectAsStateWithLifecycle()
                val streamQueue by dev.asfakul.yumeiro.ui.screens.watch.StreamWatch.queue.collectAsStateWithLifecycle()
                // UP-NEXT-1: next / previous only within the list this video belongs to, never the last Live TV playlist.
                val streamChannels = remember(streamPlaylist, streamQueue, video.uri) { dev.asfakul.yumeiro.ui.screens.watch.StreamWatch.upNext(streamPlaylist, streamQueue, video.uri) }
                val streamNext = remember(video.uri, streamChannels, isStream) { if (isStream) dev.asfakul.yumeiro.ui.screens.watch.StreamWatch.neighbour(streamChannels, video.uri, 1) else null }
                val streamNextItem = remember(streamNext) { streamNext?.toVideoItem() }
                val streamPrev = remember(video.uri, streamChannels, isStream) { if (isStream) dev.asfakul.yumeiro.ui.screens.watch.StreamWatch.neighbour(streamChannels, video.uri, -1) else null }
                val closeYt: () -> Unit = { viewModel.closeVideoPlayer(); dev.asfakul.yumeiro.youtube.YtWatch.end() }
                // r34 item 26: YouTube's next video is the first "Up next" one (the player's auto-next countdown plays it).
                val ytWatch by dev.asfakul.yumeiro.youtube.YtWatch.state.collectAsStateWithLifecycle()
                val ytNext = remember(isYt, ytWatch?.item?.id, ytWatch?.related, ytWatch?.queue) { if (isYt) dev.asfakul.yumeiro.youtube.ytUpNext(ytWatch) else null }
                val ytNextItem = remember(ytNext) { ytNext?.let { n -> dev.asfakul.yumeiro.data.model.VideoItem(id = "yt:${n.id}", title = n.title, durationMs = n.durationSec.coerceAtLeast(0) * 1000L, uri = n.url, thumbnailUri = n.thumbnail, folderName = "YouTube") } }
                val watchPage: (@Composable androidx.compose.foundation.layout.ColumnScope.(dev.asfakul.yumeiro.ui.screens.video.PlayerHandle) -> Unit)? = when {
                    online != null -> { handle ->
                        dev.asfakul.yumeiro.ui.screens.online.OnlineWatchPanel(player = handle, onOpenItem = { item ->
                            videoMinimized = true
                            navigateSub(Screen.OnlineTitle.route(item.api, item.url))
                        })
                    }
                    isYt -> { _ ->
                        dev.asfakul.yumeiro.ui.screens.watch.YouTubeWatchPanel(
                            onPlay = { dev.asfakul.yumeiro.youtube.YouTubePlayback.playVideo(context, it) },
                            // BUG-2 (E1): the video keeps playing in the floating window over the channel.
                            onOpenChannel = { url, name -> videoMinimized = true; dev.asfakul.yumeiro.youtube.YtChannelLaunch.open(url, name) },
                        )
                    }
                    // Stream tab (IPTV / links): same docked watch page with the playlist's channels.
                    isStream -> { _ ->
                        dev.asfakul.yumeiro.ui.screens.watch.StreamWatchPanel(currentUrl = video.uri, title = video.title)
                    }
                    else -> null
                }
                val titleScope = androidx.compose.runtime.rememberCoroutineScope()
                var titleJob by remember(video.id) { mutableStateOf<kotlinx.coroutines.Job?>(null) }
                androidx.compose.runtime.DisposableEffect(video.id) {
                    onDispose { titleJob?.cancel() }
                }
                VideoPlayerModal(
                    video = video,
                    onOpenTitle = if (video.id.startsWith("online:") || video.id.startsWith("download:")) ({
                        if (titleJob?.isActive != true) titleJob = titleScope.launch {
                            val item = try {
                                dev.asfakul.yumeiro.online.PlayerTitle.resolve(context, video)
                            } catch (cancel: kotlinx.coroutines.CancellationException) {
                                throw cancel
                            } catch (_: Exception) {
                                null
                            }
                            if (latestPlaying.value?.id != video.id) return@launch
                            if (item == null) {
                                dev.asfakul.yumeiro.ui.components.AppMessages.show(context, "No se encontró la ficha de este título")
                                return@launch
                            }
                            dev.asfakul.yumeiro.online.OnlineRepository.previews[item.key] = item
                            val current = navController.currentBackStackEntry
                            if (current?.destination?.route != Screen.OnlineTitle.route ||
                                current.arguments?.getString(Screen.OnlineTitle.ARG_API) != item.api ||
                                current.arguments?.getString(Screen.OnlineTitle.ARG_URL) != item.url
                            ) {
                                navController.navigate(Screen.OnlineTitle.route(item.api, item.url))
                            }
                            videoMinimized = true
                        }
                    }) else null,
                    onClose = if (online != null) closePlayer else if (isYt) closeYt else viewModel::closeVideoPlayer,
                    onProgressUpdate = if (online != null) { id, pos, dur -> dev.asfakul.yumeiro.online.OnlineSession.onProgress(context, id, pos, dur) } else viewModel::updateVideoPlaybackProgress,
                    nextVideo = when { online != null -> nextEpisode; streamNextItem != null -> streamNextItem; isYt -> ytNextItem; else -> nextVideo },
                    hasPreviousVideo = online?.hasPrevious ?: (streamPrev != null || hasPreviousVideo),
                    onNextVideo = {
                        when {
                            online != null -> dev.asfakul.yumeiro.online.OnlineSession.next(context)
                            streamNext != null -> dev.asfakul.yumeiro.ui.screens.watch.StreamWatch.play(context, streamNext)
                            isYt -> ytNext?.let { dev.asfakul.yumeiro.youtube.YouTubePlayback.playVideo(context, it) }
                            else -> viewModel.playNextVideo()
                        }
                    },
                    onPreviousVideo = {
                        when {
                            online != null -> dev.asfakul.yumeiro.online.OnlineSession.previous(context)
                            streamPrev != null -> dev.asfakul.yumeiro.ui.screens.watch.StreamWatch.play(context, streamPrev)
                            else -> viewModel.playPreviousVideo()
                        }
                    },
                    // F-14: a dead link first tries the channel's other links, then Auto-zap moves to the next channel.
                    onGiveUp = if (isStream) ({
                        dev.asfakul.yumeiro.ui.screens.watch.StreamWatch.failover(context, video.uri) ||
                            (streamNext != null && dev.asfakul.yumeiro.ui.screens.watch.StreamWatch.autoSwitch(context, video.uri))
                    }) else null,
                    overlay = when {
                        online != null -> { visible, player -> OnlinePlayerOverlay(visible, player, closePlayer) }
                        // r37 item 22: a downloaded episode / movie skips its intro and outro offline.
                        video.id.startsWith("download:") -> { visible, player -> OfflineSkipOverlay(player, video.id, visible) }
                        // G8-TV7A: Download for links / website videos when no watch page is docked (TV, landscape).
                        isStream -> { visible, _ -> StreamPlayerOverlay(visible, video.uri) }
                        else -> null
                    },
                    onFatalError = if (online != null) { pos -> dev.asfakul.yumeiro.online.OnlineSession.failover(context, pos, video.id) } else null,
                    watchPage = watchPage,
                    minimized = videoMinimized,
                    onMinimize = { videoMinimized = true },
                    onExpand = { videoMinimized = false },
                    minimizedBottomInset = when {
                        isSubpage && !subBarOn -> 16.dp
                        playbackState.currentTrack != null -> 170.dp
                        else -> 100.dp
                    },
                )
            }
        }

        // ST-18: the loading layers below show nothing at start; they join from the second frame
        // (AfterFirstFrame) so the first Home frame doesn't load their code.
        // Online: "Opening…" / "Finding the best source…" before the player opens, or why nothing played.
        dev.asfakul.yumeiro.ui.components.AfterFirstFrame {
        ForceDarkTheme {
        dev.asfakul.yumeiro.ui.screens.online.OnlineResolveLayer(
            playerOpen = activePlayingVideo != null,
            onOpenTitle = { api, url -> navigateSub(Screen.OnlineTitle.route(api, url)) },
            onOpenItem = { item -> dev.asfakul.yumeiro.online.OnlineSession.end(); openOnline(item) },
        )
        }

        // YouTube: the watch page opens instantly (skeleton + details) while the stream resolves.
        ForceDarkTheme {
            dev.asfakul.yumeiro.ui.screens.watch.YouTubeWatchLayer(
                playerOpen = activePlayingVideo != null,
                onPlay = { dev.asfakul.yumeiro.youtube.YouTubePlayback.playVideo(context, it) },
                // BUG-2 (E6): no player yet, so the loading page closes and the channel opens.
                onOpenChannel = { url, name -> dev.asfakul.yumeiro.youtube.YtChannelLaunch.open(url, name) },
            )
        }
        }

        // One handler for in-app actions from the inbox and from tapped notifications (deep links).
        val titleLinkScope = rememberCoroutineScope()
        val runInboxAction: (String) -> Unit = { link ->
            when (link) {
                "update" -> dev.asfakul.yumeiro.update.UpdateManager.get(context).showDialog()
                link.takeIf { it.startsWith("news-entry:") } -> if (dev.asfakul.yumeiro.fork.NewsHistory.requestOpenEntry(link)) navigateSub(Screen.News.route)
                "extensions" -> navigateSub(Screen.Extensions.route)
                "market" -> navigateSub(Screen.ExtensionMarket.route)
                "streams" -> navigateSub(Screen.Market.route)
                "downloads" -> dev.asfakul.yumeiro.ui.screens.downloads.DownloadsNav.open()
                "inbox" -> dev.asfakul.yumeiro.ui.screens.extras.AppPages.open(dev.asfakul.yumeiro.ui.screens.extras.AppPages.Page.INBOX)
                "support" -> dev.asfakul.yumeiro.ui.screens.extras.AppPages.open(dev.asfakul.yumeiro.ui.screens.extras.AppPages.Page.SUPPORT)
                // F19: back on Settings after the restart a language change makes.
                "settings" -> navigateSub(Screen.Settings.route)
                // r53 item 23: "Tap to read" / "Tap to watch" opens that title; gone from the library → the inbox.
                else -> if (dev.asfakul.yumeiro.notify.TitleLinks.isTitleLink(link)) titleLinkScope.launch {
                    val target = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        runCatching { dev.asfakul.yumeiro.notify.TitleLinks.resolve(context, link) }.getOrNull()
                    }
                    // r56: navigate on the main thread. The continuation after the IO lookup could resume off main
                    // (seen under a Compose test clock); navigate() there left the new entry INITIALIZED (the throw is
                    // swallowed by navigateSub's runCatching), the page never showed and the app crashed when the
                    // activity was destroyed ("State must be at least 'CREATED' to be moved to 'DESTROYED'").
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
                        when (target) {
                            is dev.asfakul.yumeiro.notify.TitleLinks.Target.Route -> navigateSub(target.route)
                            is dev.asfakul.yumeiro.notify.TitleLinks.Target.Online -> openOnline(target.item)
                            null -> dev.asfakul.yumeiro.ui.screens.extras.AppPages.open(dev.asfakul.yumeiro.ui.screens.extras.AppPages.Page.INBOX)
                        }
                    }
                }
            }
        }
        val pendingAction by dev.asfakul.yumeiro.ui.screens.extras.AppPages.action.collectAsState()
        LaunchedEffect(pendingAction, showSplash) {
            if (pendingAction != null && !showSplash) dev.asfakul.yumeiro.ui.screens.extras.AppPages.consumeAction()?.let(runInboxAction)
        }

        // Notification inbox / Support page, opened from the bell, a notification, a reminder or Settings.
        AnimatedVisibility(
            visible = appPage != null,
            // OWN-14: closes the way it opened (it used to rise in and then just blink out).
            enter = dev.asfakul.yumeiro.ui.components.PageMotion.pageRiseIn(reducedMotionOn, NAV_ANIM_MS),
            exit = dev.asfakul.yumeiro.ui.components.PageMotion.pageRiseOut(reducedMotionOn, NAV_ANIM_MS),
        ) {
            val closePage = { dev.asfakul.yumeiro.ui.screens.extras.AppPages.close() }
            when (appPage) {
                dev.asfakul.yumeiro.ui.screens.extras.AppPages.Page.SUPPORT ->
                    dev.asfakul.yumeiro.ui.screens.extras.SupportScreen(onBack = closePage)
                else -> dev.asfakul.yumeiro.ui.screens.extras.InboxScreen(
                    onBack = closePage,
                    onAction = { link -> closePage(); runInboxAction(link) },
                )
            }
        }

        // Offline: a slim banner under the status bar; local music and videos keep working.
        // Hidden over full-screen views (Now Playing, pages) so it never covers their top buttons.
        AnimatedVisibility(
            // Tabs show "Offline" inside their header; the floating pill is only for sub-pages.
            visible = !isOnline && isSubpage && !showSplash && activePlayingVideo == null && appPage == null &&
                !(isNowPlayingExpanded && playbackState.currentTrack != null),
            enter = fadeIn(tween(200)), exit = fadeOut(tween(200)),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) { dev.asfakul.yumeiro.ui.components.OfflineBanner(if (subBarOn) Modifier.padding(bottom = tabBottomH) else Modifier) }

        // First-run setup guide (skippable; reopened from Home's setup card).
        val setupOpen by dev.asfakul.yumeiro.ui.screens.extras.SetupGuide.open.collectAsState()
        LaunchedEffect(showSplash) {
            if (!showSplash && dev.asfakul.yumeiro.ui.screens.extras.SetupGuide.shouldAutoShow(context)) dev.asfakul.yumeiro.ui.screens.extras.SetupGuide.show()
        }
        // Popups take turns: never during splash, video, PiP, the update dialog or an open page.
        val tourStep by dev.asfakul.yumeiro.ui.screens.extras.ExploreTour.step.collectAsState()
        // Extensions stay asleep while a first-run guide is on screen (see OnboardingGate).
        if (firstRunAtLaunch) {
            LaunchedEffect(showSplash, setupOpen, tourStep) {
                if (!dev.asfakul.yumeiro.online.OnboardingGate.isHeld) return@LaunchedEffect
                if (dev.asfakul.yumeiro.ui.screens.extras.OnboardingPlan.busy(showSplash, setupOpen, tourStep != null)) return@LaunchedEffect
                // Debounced: closing the welcome screen and starting the tour land in separate frames.
                // If the guide never appears (or the user left it), extensions are not blocked forever.
                kotlinx.coroutines.delay(dev.asfakul.yumeiro.ui.screens.extras.OnboardingPlan.RELEASE_DEBOUNCE_MS)
                dev.asfakul.yumeiro.online.OnboardingGate.release()
            }
        }
        // ADR-014: promotional windows from extensions wait while a video plays (any size, PiP too).
        val playerShowing = activePlayingVideo != null || inPip
        LaunchedEffect(playerShowing) { dev.asfakul.yumeiro.online.ExtensionPopups.playerOnScreen = playerShowing }
        val popupBlocked = showSplash || setupOpen || tourStep != null || activePlayingVideo != null || inPip || updateDialogOpen || appPage != null ||
            (isNowPlayingExpanded && playbackState.currentTrack != null)
        // ST-18: prompt hosts that only read app-wide state join from the second frame. The extension
        // review and download prompt hosts stay in the first frame (they count as attached hosts), and
        // so do messages (no host = system toast).
        dev.asfakul.yumeiro.ui.components.AfterFirstFrame {
            dev.asfakul.yumeiro.ui.screens.extras.NotificationPromptHost(blocked = popupBlocked || !startupPermissionsDone)
            dev.asfakul.yumeiro.ui.screens.extras.ReminderHost(blocked = popupBlocked || !startupPermissionsDone)
            dev.asfakul.yumeiro.ui.screens.online.BrowserCheckHost()
            dev.asfakul.yumeiro.ui.screens.sources.UniversalAddHost()
        }

        // Styled in-app messages (falls back to system toasts when no host is attached).
        dev.asfakul.yumeiro.ui.screens.online.ExtensionReviewHost()
        // R28 item 3: install the extension that just found the episode.
        dev.asfakul.yumeiro.ui.screens.online.ExtensionSuggestHost()
        dev.asfakul.yumeiro.ui.screens.downloads.DownloadPromptHost()
        // G15-3 (TV-A11Y-1): 150 dp clears the phone's nav bar + mini player. The TV layout has neither
        // (the rail is on the left), so the pill floated at 72 % of a 540 dp screen, over the Home cards
        // (tv-api34: a quick card left 44 dp uncovered under it). TV: at the bottom, above the mini player.
        val tvMessages = dev.asfakul.yumeiro.ui.tv.LocalTvMode.current
        // r42: on a phone the message sits just over the dock (nav bar, plus the mini player when music plays): the dock
        // measures itself (tabBottomH, from the screen's bottom edge), so the pill is 10 dp above it on every phone.
        // The fixed 150 dp left it floating near the middle of the page when no music was playing.
        val dockUnder = !tvMessages && dockShown && tabBottomH > 0.dp
        AppMessageHost(
            bottomPadding = when {
                dockUnder -> tabBottomH + dev.asfakul.yumeiro.ui.components.AppMessagePlace.GAP
                isSubpage && !subBarOn -> androidx.compose.ui.unit.Dp(24f)
                tvMessages -> if (playbackState.currentTrack != null) androidx.compose.ui.unit.Dp(96f) else androidx.compose.ui.unit.Dp(24f)
                else -> androidx.compose.ui.unit.Dp(24f)
            },
            fromScreenBottom = dockUnder,
        )

        dev.asfakul.yumeiro.ui.components.LibraryUpdateProgressBanner(
            Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
        )

        // In-app updater popup (GitHub Releases). Hidden during splash and fullscreen video.
        dev.asfakul.yumeiro.ui.components.AfterFirstFrame { UpdateHost(enabled = !showSplash && activePlayingVideo == null) }
        dev.asfakul.yumeiro.ui.components.AfterFirstFrame {
            dev.asfakul.yumeiro.ui.screens.settings.StorageSetupHost(
                blocked = popupBlocked || !startupPermissionsDone,
            )
        }

        AnimatedVisibility(visible = setupOpen && !showSplash, enter = fadeIn(tween(220)), exit = fadeOut(tween(200))) {
            Box(
                Modifier.fillMaxSize().clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null,
                ) {}
            ) {
                dev.asfakul.yumeiro.ui.screens.extras.SetupGuideOverlay(onAction = { step ->
                    when (step) {
                        dev.asfakul.yumeiro.ui.screens.extras.SetupStep.MEDIA -> {
                            permissionAskedAt = SystemClock.elapsedRealtime()
                            permissionsLauncher.launch(dev.asfakul.yumeiro.ui.screens.extras.PermissionCenter.mediaPermissions())
                        }
                        dev.asfakul.yumeiro.ui.screens.extras.SetupStep.EXTENSIONS -> navigateSub(Screen.ExtensionMarket.route)
                        dev.asfakul.yumeiro.ui.screens.extras.SetupStep.MANGA -> navigateSub(Screen.SourcesHub.route(1))
                        dev.asfakul.yumeiro.ui.screens.extras.SetupStep.SEARCH -> navigateSub(Screen.OnlineSearch.route)
                        dev.asfakul.yumeiro.ui.screens.extras.SetupStep.DNS -> {
                            dev.asfakul.yumeiro.ui.screens.settings.SettingsLaunch.request(dev.asfakul.yumeiro.ui.screens.settings.SettingsCatalog.Category.NETWORK)
                            navigateSub(Screen.Settings.route)
                        }
                        dev.asfakul.yumeiro.ui.screens.extras.SetupStep.NOTIFICATIONS -> {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
                            ) {
                                permissionAskedAt = SystemClock.elapsedRealtime()
                                permissionsLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                            } else {
                                dev.asfakul.yumeiro.ui.screens.settings.SettingsLaunch.request(dev.asfakul.yumeiro.ui.screens.settings.SettingsCatalog.Category.NOTIFICATIONS)
                                navigateSub(Screen.Settings.route)
                            }
                        }
                        dev.asfakul.yumeiro.ui.screens.extras.SetupStep.LIVE -> openVideos(dev.asfakul.yumeiro.ui.screens.online.VideoSource.LIVE)
                        dev.asfakul.yumeiro.ui.screens.extras.SetupStep.EQUALIZER -> navigateSub(Screen.Equalizer.route)
                    }
                })
            }
        }

        // Explore tour: spotlights the real controls; taps on the highlighted one go through.
        if (!showSplash && !setupOpen && activePlayingVideo == null && !(isNowPlayingExpanded && playbackState.currentTrack != null)) {
            dev.asfakul.yumeiro.ui.screens.extras.ExploreTourOverlay(
                currentRoute = currentRoute,
                sourceMenuOpen = spaceOpen,
                onPrepare = { place ->
                    when (place) {
                        dev.asfakul.yumeiro.ui.screens.extras.TourPlace.HOME -> navigateTop(Screen.Home.route)
                        dev.asfakul.yumeiro.ui.screens.extras.TourPlace.MUSIC -> navigateTop(Screen.Music.route)
                        dev.asfakul.yumeiro.ui.screens.extras.TourPlace.VIDEOS_YUMIX -> openVideos(dev.asfakul.yumeiro.ui.screens.online.VideoSource.ONLINE)
                        dev.asfakul.yumeiro.ui.screens.extras.TourPlace.LIBRARY -> navigateTop(Screen.Library.route)
                    }
                },
                onOpenSetup = { dev.asfakul.yumeiro.ui.screens.extras.SetupGuide.show(checklist = true) },
            )
        }

        // Splash overlay (fades out once, then never shown again for this task). B17: it drifts gently toward
        // the viewer as it dissolves into Home (a plain short fade with reduced motion), then leaves the tree.
        val splashStill = dev.asfakul.yumeiro.ui.components.reducedMotion()
        AnimatedVisibility(
            visible = showSplash,
            enter = fadeIn(tween(0)),
            exit = if (splashStill) fadeOut(tween(dev.asfakul.yumeiro.ui.screens.splash.SplashTiming.EXIT_REDUCED_MS))
            // B17 r27: the logo has already left inside the splash (its own leave); only the page colour fades.
            else fadeOut(tween(dev.asfakul.yumeiro.ui.screens.splash.SplashTiming.EXIT_MS, easing = androidx.compose.animation.core.FastOutLinearInEasing)),
            label = "splash",
        ) {
            SplashScreen(onSplashFinished = { dev.asfakul.yumeiro.ui.screens.splash.SplashGate.markPlayed(); showSplash = false })
        }

        // Double back press to exit. Only active on the Home root when no overlay (player,
        // sheet, dialog) is open; those register their own back handlers.
        val overlayOpen = showSplash || (activePlayingVideo != null && !videoMinimized) ||
            (isNowPlayingExpanded && playbackState.currentTrack != null) ||
            actionTrack != null || showAddToPlaylistDialog || trackForDetailsDialog != null ||
            videoForDetails != null || showManageHiddenFoldersDialog || appPage != null || setupOpen
        // R16 (G1 H6, predictive back): the first back on Home arms exit and shows a hint; for the
        // next two seconds our handler is off, so the second back goes to the system, which plays
        // its back-to-home animation and keeps the app warm in recents (no finish()).
        var exitArmed by remember { mutableStateOf(false) }
        LaunchedEffect(exitArmed) {
            if (exitArmed) { kotlinx.coroutines.delay(EXIT_WINDOW_MS); exitArmed = false }
        }
        // Back on another tab returns to Home first (like Instagram), then double back exits.
        // One handler, decided inside onBack: two handlers that flip as the page changes made the
        // system re-register callbacks mid-swipe and cancel a back pressed then (api36,
        // WindowOnBackDispatcher sendCancelIfRunning, run 43689402737). It turns off only while
        // exit is armed on Home, so the second back reaches the system.
        BackHandler(enabled = navRoute == Screen.Home.route && !overlayOpen && !(exitArmed && tabPager.currentPage == 0)) {
            if (tabPager.currentPage == 0 && videoSource != dev.asfakul.yumeiro.ui.screens.online.VideoSource.ONLINE && isOnline) {
                android.util.Log.i("YuBack", "slot back: ${videoSource.tag} → Yumix")
                videoSourcePicked = true
                videoSource = dev.asfakul.yumeiro.ui.screens.online.VideoSource.ONLINE
            } else if (tabPager.currentPage != 0) {
                android.util.Log.i("YuBack", "tab back: page ${tabPager.currentPage} → Home")
                tabJump.value?.cancel()
                // A far jump cancelled mid-fade must not leave Home invisible or shifted.
                tabScope.launch { tabFade.snapTo(1f); tabShift.snapTo(0f) }
                // r77 (PR #111 low-RAM runs 52026377854, 52026538982, 52035607471): Back from Library slid the
                // pager across Music with animateScrollToPage(0), composing Music on the way; at cold start that
                // took 9.2 s (back 01:19:26.66, page 0 at 01:19:35.89, 1 s frames). Back now goes the way the tab
                // bar does (navigateTop): a neighbour slides, a far tab fades through without composing the page
                // in between, and with reduced motion it snaps at a priority a focus bring-into-view can't break.
                navigateTop(pageItems.first().route)
            } else {
                exitArmed = true
                android.util.Log.i("YuBack", "home back: exit armed for ${EXIT_WINDOW_MS} ms")
                dev.asfakul.yumeiro.ui.components.AppMessages.show(context, tr(R.string.press_back_again_to_exit, "Press back again to exit"))
            }
        }
    }
    }
}

/** Current tab page for device tests (BackNavigationDeviceTest); written by the shell. */
object TabPagerProbe { @Volatile var page: Int = 0 }

private const val NAV_ANIM_MS = 340
private const val NAV_POP_MS = 280
private const val EXIT_WINDOW_MS = 2_000L

/** A sub-page destination padded by its own (frozen) insets; see the Scaffold content above. */
private fun androidx.navigation.NavGraphBuilder.page(
    pad: androidx.compose.runtime.State<PaddingValues>,
    route: String,
    arguments: List<androidx.navigation.NamedNavArgument> = emptyList(),
    content: @Composable (androidx.navigation.NavBackStackEntry) -> Unit,
) = composable(route, arguments) { entry ->
    Box(Modifier.fillMaxSize().pageBackground().padding(pad.value).consumeWindowInsets(pad.value)) { content(entry) }
}

/** Every destination draws its own opaque background so pages never show through each other. */
@Composable
private fun OpaquePage(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pageBackground()
    ) { content() }
}

private fun hasMediaPermission(context: Context): Boolean {
    val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        listOf(Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.READ_MEDIA_VIDEO)
    } else {
        listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
    return perms.any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Every page that is not one of the bottom-bar tabs is a sub-page: it brings its own header (back,
 * kanji overline, title), so the tab top bar and dock must not stack on top of it. Listing the
 * tabs (not the sub-pages) means a new page can never get two headers again.
 */
private fun isSubRoute(route: String?): Boolean =
    route != null && route !in TabRoutes

private val TabRoutes = setOf(Screen.Home.route, Screen.Music.route, Screen.Videos.route, Screen.Stream.route, Screen.Library.route)


/** The activity behind a Compose context (contexts can be wrapped). */
private fun android.content.Context.findActivityOrNull(): android.app.Activity? {
    var c: android.content.Context? = this
    while (c is android.content.ContextWrapper) { if (c is android.app.Activity) return c; c = c.baseContext }
    return null
}

/** The tab pager takes no nested scroll from its pages (see the HorizontalPager in [MTPlayerApp]). */
private val TabPagerNoNestedScroll = object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {}

/** r33 item 31: the point a Yumix → Stream Details page opens from (and folds back into); null = normal push. */
private fun launchFrom(from: String?, to: String?): androidx.compose.ui.graphics.TransformOrigin? =
    if (from == Screen.Home.route && to == Screen.OnlineTitle.route) dev.asfakul.yumeiro.ui.screens.online.DetailLaunch.origin else null
