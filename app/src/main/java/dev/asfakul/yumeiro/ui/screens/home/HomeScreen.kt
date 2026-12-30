/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.home

import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.ui.components.yuEntrance
import dev.asfakul.yumeiro.ui.components.yuPressScale
import androidx.compose.material3.minimumInteractiveComponentSize
import dev.asfakul.yumeiro.ui.components.a11yLabel
import dev.asfakul.yumeiro.ui.feed.feedCard
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.ExperimentalMaterial3Api
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.Brush
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.SpaceDashboard
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import dev.asfakul.yumeiro.data.PlayCounts
import dev.asfakul.yumeiro.data.model.AudioTrack
import dev.asfakul.yumeiro.data.model.StorageStats
import dev.asfakul.yumeiro.data.model.VideoItem
import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.online.OnlineRow
import dev.asfakul.yumeiro.ui.components.EmptyMediaView
import dev.asfakul.yumeiro.ui.components.GlassPill
import dev.asfakul.yumeiro.ui.components.KanjiMark
import dev.asfakul.yumeiro.ui.components.SkeletonBlock
import dev.asfakul.yumeiro.ui.components.shimmer
import dev.asfakul.yumeiro.ui.components.TrackArtwork
import dev.asfakul.yumeiro.ui.components.VideoGridCard
import dev.asfakul.yumeiro.ui.components.YuSection
import dev.asfakul.yumeiro.ui.screens.extras.SetupGuide
import dev.asfakul.yumeiro.ui.screens.extras.tourTarget
import dev.asfakul.yumeiro.ui.screens.extras.rememberSetupStatus
import dev.asfakul.yumeiro.ui.screens.online.PosterCard
import dev.asfakul.yumeiro.ui.screens.online.discoverBleed
import dev.asfakul.yumeiro.ui.screens.online.PosterImage
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.SectionTitleStyle
import dev.asfakul.yumeiro.youtube.YouTube
import dev.asfakul.yumeiro.youtube.YtHistory
import dev.asfakul.yumeiro.youtube.YtItem
import kotlinx.coroutines.launch
import dev.asfakul.yumeiro.ui.theme.yuRound

// ---- Rhythm (8dp grid) ---------------------------------------------------------------------
private val Gutter = dev.asfakul.yumeiro.ui.components.YuSpacing.Gutter
private val RowGap = dev.asfakul.yumeiro.ui.components.YuSpacing.CardGap

/** The last thing you watched (device video, Yumix title or YouTube), shown next to "last played". */
@Immutable
data class ResumeVideo(
    val title: String,
    val subtitle: String,
    /** Coil model for the thumbnail (URL, [dev.asfakul.yumeiro.ui.image.VideoThumb], …). */
    val thumbnail: Any?,
    val thumbnailHeaders: Map<String, String> = emptyMap(),
    val progress: Float = 0f,
    val onClick: () -> Unit,
)

/** COUNT-1: the Yumix tile counts feed sources (the same number the Yumix header shows); -1 falls back to extensions. */
internal fun yumixTileLabel(extensions: Int, sources: Int): String {
    val n = if (sources < 0) extensions else sources
    return if (n > 0) "$n source${if (n == 1) "" else "s"}" else tr(R.string.add_sources, "Add sources")
}

/** One tile of the Spaces grid. */
@Immutable
private data class Feature(
    val tag: String,
    val title: String,
    val status: String,
    val icon: ImageVector,
    val kanji: String,
    /** The space's own colour (a traditional Japanese hue), used for its seal. */
    val hue: Color,
    val onClick: () -> Unit,
    val badge: String? = null,
)

/** One card of "Most played": a song (play count from the media database) or a video. */
@Immutable
private sealed interface Played {
    val count: Int
    val key: String
    data class Song(val track: AudioTrack) : Played { override val count get() = track.playCount; override val key get() = "s_${track.id}" }
    data class Video(val entry: PlayCounts.Entry, val device: VideoItem? = null) : Played { override val count get() = entry.count; override val key get() = "v_${entry.key}" }
}

/** Traditional Japanese colours, one per space: each seal is recognisable at a glance. */
private object SpaceHues {
    val Kobai = Color(0xFFD9668A)      // 紅梅 plum blossom
    val Shu = Color(0xFFD9553F)        // 朱 vermilion
    val Fuji = Color(0xFF8F6CC9)       // 藤 wisteria
    val Yamabuki = Color(0xFFE0A030)   // 山吹 kerria gold
    val Wakatake = Color(0xFF4FA87A)   // 若竹 young bamboo
    val Sora = Color(0xFF4C8FD6)       // 空 sky
    val Ai = Color(0xFF5866C2)         // 藍 indigo
    val Seiji = Color(0xFF3E9E94)      // 青磁 celadon
}

/**
 * Home — one calm editorial page, top to bottom, nothing folds:
 *  context line → setup (until done) → つづき Continue (two cards) → 新着 New episodes (auto
 *  carousel from My List reminders, else the extensions' latest) → 空間 Spaces (8 tiles + Show all)
 *  → 気分 Mood of the hour (picked by time, filled from YouTube Music / YouTube / extensions) →
 *  新作 New arrivals (from extensions) → 人気 Most played (songs and videos) → YouTube for you →
 *  乱 Yumix random (endless, grouped by extension). "Customize home" switches sections off/on.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    stats: StorageStats,
    allTracks: List<AudioTrack>,
    recentlyPlayed: List<AudioTrack>,
    mostPlayed: List<AudioTrack>,
    recentVideos: List<VideoItem>,
    selectedTrack: AudioTrack?,
    onTrackClick: (AudioTrack, List<AudioTrack>) -> Unit,
    onTrackOptionsClick: (AudioTrack) -> Unit,
    onVideoClick: (VideoItem, List<VideoItem>) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onToggleVideoFavorite: (String) -> Unit = {},
    onVideoOptionsClick: (VideoItem) -> Unit = {},
    onRescanClick: () -> Unit,
    onNavigateToMusic: () -> Unit,
    onNavigateToVideos: () -> Unit,
    onNavigateToLibrary: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToEqualizer: () -> Unit = {},
    onOpenYouTubeMusic: () -> Unit = onNavigateToMusic,
    onOpenYouTube: () -> Unit = onNavigateToVideos,
    onOpenHues: () -> Unit = onNavigateToVideos,
    onOpenLive: () -> Unit = onNavigateToLibrary,
    onOpenSearch: () -> Unit = onNavigateToVideos,
    onOpenHueStore: () -> Unit = onNavigateToSettings,
    onOpenDownloads: () -> Unit = onNavigateToLibrary,
    onOpenManga: () -> Unit = onNavigateToLibrary,
    onOpenSources: () -> Unit = onOpenHueStore,
    onOpenMix: () -> Unit = onNavigateToMusic,
    /**
     * Round 8: the extra Spaces shortcuts behind "See more" (see [HomeShortcut]). The host maps
     * each one to its page or Settings category.
     */
    onOpenShortcut: (HomeShortcut) -> Unit = {},
    onOpenOnlineTitle: (OnlineItem) -> Unit = {},
    /** B20: opens a For You pick (its catalog title, or a search of the installed sources by name). */
    onOpenRec: (dev.asfakul.yumeiro.intel.Discovery.Rec) -> Unit = {},
    /** Opens one extension row on its own page (paged "See all"). */
    onOpenRow: (OnlineRow) -> Unit = {},
    /** Number of installed + enabled extension packages (the Extensions tile). */
    huesCount: Int = 0,
    /** COUNT-1: number of sources feeding Yumix (the Yumix tile); -1 = same as [huesCount]. */
    yumixSources: Int = -1,
    isPlaying: Boolean = false,
    durationMs: Long = 0L,
    positionMs: () -> Long = { 0L },
    onTogglePlayPause: () -> Unit = {},
    onOpenNowPlaying: () -> Unit = {},
    /** Last watched video of any source (null → "nothing yet" card). */
    resumeVideo: ResumeVideo? = null,
    /** Round 13: plays the last song from where it was left (Home → Continue). */
    onResumeTrack: ((AudioTrack, List<AudioTrack>, Long) -> Unit)? = null,
    /** Plays a YouTube item (music → as a song, otherwise as a video). */
    onPlayYouTube: (YtItem, List<YtItem>) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    androidx.compose.runtime.SideEffect { dev.asfakul.yumeiro.diagnostics.DrawCounter.hit("home") } // FREEZE-4
    val context = LocalContext.current
    val p = LocalMtPalette.current
    val scope = rememberCoroutineScope()
    // Round 13: the song really played last (any source) and where it was left, as in 1.5.
    val lastAudio by dev.asfakul.yumeiro.player.LastPlayed.audio.collectAsState()
    val continueTrack = selectedTrack ?: lastAudio?.track ?: recentlyPlayed.firstOrNull()
    val savedAudio = lastAudio?.takeIf { selectedTrack == null && it.track.id == continueTrack?.id }
    val resumeTrack: (AudioTrack) -> Unit = { t ->
        val at = savedAudio?.positionMs?.takeIf { p -> savedAudio.durationMs <= 0 || p < savedAudio.durationMs - 3_000 } ?: 0L
        // G6-QP (ADR-019): the queue the song was played in, saved across a process death; a
        // missing, broken or old-format file falls back to the queue built before G6-QP.
        val queue = dev.asfakul.yumeiro.player.LastPlayed.continueQueue(dev.asfakul.yumeiro.player.LastPlayed.queue.value, t) {
            recentlyPlayed.ifEmpty { allTracks }.let { q -> if (q.any { it.id == t.id }) q else listOf(t) }
        }
        if (onResumeTrack != null && at > 0) onResumeTrack(t, queue, at) else onTrackClick(t, queue)
    }

    LaunchedEffect(Unit) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { dev.asfakul.yumeiro.online.download.OnlineDownloads.ensureLoaded(context) } }
    val downloadItems by dev.asfakul.yumeiro.online.download.PrivateDownloads.visibleState()
    val activeDownloads = remember(downloadItems) { dev.asfakul.yumeiro.online.download.DownloadGroups.split(downloadItems).active.size }
    LaunchedEffect(Unit) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { OnlineBookmarks.ensureLoaded(context) } }
    val bookmarks by OnlineBookmarks.items.collectAsState()
    val hub by dev.asfakul.yumeiro.sources.SourceHub.state.collectAsState()
    val mangaCount = remember(hub.generation) { dev.asfakul.yumeiro.sources.SourceHub.mangaProviders().size }
    val setup = rememberSetupStatus()
    val setupCardHidden by SetupGuide.cardHidden.collectAsState()
    val onboarding by SetupGuide.onboarding.collectAsState()
    remember { HomeLayout.load(context); true }
    val hidden by HomeLayout.hidden.collectAsState()
    val isOnline by dev.asfakul.yumeiro.network.Connectivity.online.collectAsState()
    val adultOn by dev.asfakul.yumeiro.online.OnlineSettings.adult.collectAsState()
    val adultPrivate by dev.asfakul.yumeiro.online.OnlineSettings.adultPrivate.collectAsState()

    // ---- New episodes: My List reminders first; checked again when Home opens ----------------
    LaunchedEffect(Unit) { dev.asfakul.yumeiro.notify.Inbox.ensureLoaded(context) }
    val inbox by dev.asfakul.yumeiro.notify.Inbox.items.collectAsState()
    val episodeCards = remember(bookmarks, inbox) { episodeCards(bookmarks, inbox) }
    val freshSeries = episodeCards.count { it.fresh }
    val following = remember(bookmarks) { bookmarks.any { it.notify } }
    LaunchedEffect(following) {
        if (following) runCatching { dev.asfakul.yumeiro.online.NewEpisodesWorker.checkSoon(context) }
    }

    // ---- Online: extension home rows (shared cache with the Yumix tab) -----------------------
    val feed = rememberExtensionFeed()
    // Group W (B12): only "is the engine ready" is followed here (one change per app start), for the episodes slot.
    val engineReady by remember { dev.asfakul.yumeiro.online.ExtensionManager.state.map { it.ready }.distinctUntilChanged() }
        .collectAsState(initial = dev.asfakul.yumeiro.online.ExtensionManager.readyNow())
    val channels = feed.ready
    val arrivals = remember(channels) { newArrivals(channels) }

    // ---- Most played: songs + videos (device, Yumix, YouTube) ---------------------------------
    // R16: parsing the play-count file blocked the first Home composition (device stall, run 43671209244).
    androidx.compose.runtime.LaunchedEffect(Unit) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { PlayCounts.ensureLoaded(context) } }
    val videoPlays by PlayCounts.entries.collectAsState()
    // NBUG-11 (ADR-023): the 18+ check depends on which extensions are loaded, so Most played is
    // worked out again when they change (it ran once, before they had loaded, and let 18+ through).
    // FREEZE-1: the 18+ map is worked out off the main thread; until it is known, unknown plays stay out.
    // B20-PERF-EXT: the extension state is followed in an effect, not read while composing, so a state change
    // (one per installed or loaded extension) no longer recomposes the whole Home screen.
    var adultLoaded by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    LaunchedEffect(Unit) {
        dev.asfakul.yumeiro.online.ExtensionManager.state
            .map { it.ready to it.generation }.distinctUntilChanged()
            .collectLatest { (ready, _) ->
                if (ready) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val loaded = dev.asfakul.yumeiro.online.AdultContent.loadedAdultApis()
                    PlayCounts.learnAdult(context) { e -> dev.asfakul.yumeiro.online.AdultContent.knownAdult(e.api, e.url, loaded) }
                    adultLoaded = loaded
                }
            }
    }
    val played = remember(mostPlayed, videoPlays, recentVideos, adultOn, adultPrivate, adultLoaded) {
        val byId = recentVideos.associateBy { it.id }
        val songs = mostPlayed.take(12).map { Played.Song(it) }
        val hide = !adultOn || adultPrivate
        val loaded = adultLoaded
        val videos = videoPlays.asSequence()
            .filterNot { it.kind == PlayCounts.Kind.ONLINE && hide && dev.asfakul.yumeiro.online.AdultContent.hidePlay(it.adult, it.api, it.url, loaded) }
            .mapNotNull { e -> if (e.kind == PlayCounts.Kind.DEVICE) byId[e.id]?.let { Played.Video(e, it) } else Played.Video(e) }
            .take(12).toList()
        (songs + videos).sortedByDescending { it.count }.take(16)
    }

    // ---- YouTube "because you watched" (only if you have YouTube history) ---------------------
    val ytHistory by YtHistory.items.collectAsState()
    var ytRelated by remember { mutableStateOf<List<YtItem>>(emptyList()) }
    LaunchedEffect(ytHistory.firstOrNull { !it.music }?.id) {
        // R16 (ST-7): first load reads prefs and decodes JSON; it ran on main (stress run 43680725238).
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { YtHistory.load(context) }
        val last = YtHistory.items.value.firstOrNull { !it.music } ?: return@LaunchedEffect
        ytRelated = runCatching { YouTube.related(context, last.id, music = false).filterNot { it.live }.distinctBy { it.id } }.getOrDefault(emptyList()).take(12)
    }

    // ---- Yumix random (endless, grouped by extension) / device fallback -----------------------
    var shuffleSeed by rememberSaveable { mutableStateOf(HomeMemory.seed) }
    // R15: the same page as before when coming back to Home (HomeMemory), a new one on Shuffle.
    val random = remember(shuffleSeed) { HomeMemory.random(shuffleSeed) }
    LaunchedEffect(random, channels.size) {
        if (channels.isNotEmpty() && random.groups.size < 3) random.more(channels, feed.providers, count = 3)
    }
    var deviceShown by rememberSaveable(shuffleSeed) { mutableIntStateOf(6) }
    val devicePool = remember(recentVideos, shuffleSeed) { recentVideos.distinctBy { it.id }.shuffled(java.util.Random(shuffleSeed)) }

    var customizing by rememberSaveable { mutableStateOf(false) }

    val features = remember(stats.audioCount, stats.videoCount, huesCount, yumixSources, activeDownloads, mangaCount) {
        listOf(
            Feature("quick_card_hues", tr(R.string.yumix, "Yumix"), yumixTileLabel(huesCount, yumixSources), dev.asfakul.yumeiro.ui.components.YumixLogo.Icon, "彩", SpaceHues.Kobai, onOpenHues),
            Feature("quick_card_youtube", tr(R.string.youtube, "YouTube"), tr(R.string.videos, "Videos"), Icons.Default.SmartDisplay, "映", SpaceHues.Shu, onOpenYouTube),
            Feature("quick_card_ytmusic", tr(R.string.yt_music, "YT Music"), tr(R.string.songs_3, "Songs"), Icons.Default.Album, "歌", SpaceHues.Fuji, onOpenYouTubeMusic),
            Feature("quick_card_store", tr(R.string.extensions, "Extensions"), if (huesCount > 0) "$huesCount on" else tr(R.string.get_some, "Get some"), Icons.Default.Extension, "拡", SpaceHues.Yamabuki, onOpenHueStore),
            Feature("quick_card_manga", tr(R.string.manga, "Manga"), if (mangaCount > 0) "$mangaCount sources" else tr(R.string.add_sources, "Add sources"), Icons.AutoMirrored.Filled.MenuBook, "読", SpaceHues.Wakatake, onOpenManga),
            Feature("quick_card_live", tr(R.string.live_tv, "Live TV"), tr(R.string.iptv_links, "IPTV · links"), Icons.Default.LiveTv, "生", SpaceHues.Sora, onOpenLive),
            Feature("quick_card_sources", tr(R.string.as_sources, "Sources"), tr(R.string.nx_all_sources, "All sources"), Icons.Default.Hub, "源", SpaceHues.Ai, onOpenSources),
            Feature("quick_card_downloads", tr(R.string.downloads, "Downloads"), if (activeDownloads > 0) "$activeDownloads active" else tr(R.string.offline, "Offline"), Icons.Default.DownloadForOffline, "保", SpaceHues.Seiji, onOpenDownloads,
                badge = activeDownloads.takeIf { it > 0 }?.toString()),
        )
    }
    // Round 8: everything else worth one tap (settings people look for most, plus pages that
    // used to be three taps deep), in two labelled groups behind "See more".
    val moreGo = remember {
        // OL-9 (owner): the newer pages (Telegram, Profiles, Your statistics, Airing soon, Reading,
        // Inbox) one tap away from Home too.
        val newer = dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.HOME_SPACES_MORE)
        val stats = dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.PROFILE_STATS)
        listOfNotNull(
            // B21: the assistant space (works per profile; explains setup when there is no key).
            Feature("quick_card_assistant", tr(R.string.yumeiro_ai, "YumePlus AI"), tr(R.string.ask_whats_next, "Ask what's next"), Icons.Default.AutoAwesome, "知", SpaceHues.Fuji, onClick = { onOpenShortcut(HomeShortcut.ASSISTANT) }),
            if (newer) Feature("quick_card_telegram", tr(R.string.telegram, "Telegram"), tr(R.string.public_channels, "Public channels"), Icons.AutoMirrored.Filled.Send, "電", SpaceHues.Sora, onClick = { onOpenShortcut(HomeShortcut.TELEGRAM) }) else null,
            if (newer) Feature("quick_card_profiles", tr(R.string.profiles, "Profiles"), tr(R.string.whos_watching_2, "Who's watching"), Icons.Default.AccountCircle, "人", SpaceHues.Kobai, onClick = { onOpenShortcut(HomeShortcut.PROFILES) }) else null,
            if (newer && stats) Feature("quick_card_stats", tr(R.string.your_stats, "Your stats"), tr(R.string.streaks_totals, "Streaks · totals"), Icons.Default.Insights, "績", SpaceHues.Wakatake, onClick = { onOpenShortcut(HomeShortcut.STATS) }) else null,
            if (newer) Feature("quick_card_upcoming", tr(R.string.airing_soon, "Airing soon"), tr(R.string.new_episodes, "New episodes"), Icons.Default.CalendarMonth, "暦", SpaceHues.Shu, onClick = { onOpenShortcut(HomeShortcut.UPCOMING) }) else null,
            if (newer) Feature("quick_card_reading", tr(R.string.reading, "Reading"), tr(R.string.manga_you_read, "Manga you read"), Icons.Default.AutoStories, "頁", SpaceHues.Yamabuki, onClick = { onOpenShortcut(HomeShortcut.READING) }) else null,
            Feature("quick_card_novels", tr(R.string.novels, "Novels"), tr(R.string.web_novels, "Web novels"), Icons.Default.AutoStories, "文", SpaceHues.Fuji, onClick = { onOpenShortcut(HomeShortcut.NOVELS) }),
            if (newer) Feature("quick_card_inbox", tr(R.string.inbox, "Inbox"), tr(R.string.news_messages, "News · messages"), Icons.Default.Inbox, "便", SpaceHues.Seiji, onClick = { onOpenShortcut(HomeShortcut.INBOX) }) else null,
            Feature("quick_card_search", tr(R.string.search, "Search"), tr(R.string.nx_all_sources, "All sources"), Icons.Default.Search, "探", SpaceHues.Sora, onClick = { onOpenShortcut(HomeShortcut.SEARCH) }),
            Feature("quick_card_mylist", tr(R.string.my_list, "My List"), tr(R.string.saved_titles, "Saved titles"), Icons.Default.Bookmarks, "栞", SpaceHues.Kobai, onClick = { onOpenShortcut(HomeShortcut.MY_LIST) }),
            Feature("quick_card_history", tr(R.string.history, "History"), tr(R.string.keep_watching, "Keep watching"), Icons.Default.History, "歴", SpaceHues.Fuji, onClick = { onOpenShortcut(HomeShortcut.HISTORY) }),
            Feature("quick_card_market", tr(R.string.market, "Market"), tr(R.string.new_extensions, "New extensions"), Icons.Default.Storefront, "市", SpaceHues.Yamabuki, onClick = { onOpenShortcut(HomeShortcut.MARKET) }),
            Feature("quick_card_websites", tr(R.string.websites, "Websites"), tr(R.string.saved_sites, "Saved sites"), Icons.Default.Language, "網", SpaceHues.Ai, onClick = { onOpenShortcut(HomeShortcut.WEBSITES) }),
            Feature("quick_card_mix", tr(R.string.music_mix, "Music mix"), tr(R.string.songs_yt_music, "Songs + YT Music"), Icons.Default.Shuffle, "混", SpaceHues.Shu, onClick = { onOpenShortcut(HomeShortcut.MIX) }),
            Feature("quick_card_equalizer", tr(R.string.equalizer, "Equalizer"), tr(R.string.sound_presets, "Sound presets"), Icons.Default.Equalizer, "響", SpaceHues.Seiji, onClick = { onOpenShortcut(HomeShortcut.EQUALIZER) }),
            Feature("quick_card_health", tr(R.string.source_health, "Source health"), tr(R.string.what_works_now, "What works now"), Icons.Default.MonitorHeart, "診", SpaceHues.Wakatake, onClick = { onOpenShortcut(HomeShortcut.SOURCE_HEALTH) }),
            Feature("quick_card_together", tr(R.string.together, "Together"), tr(R.string.watch_in_sync, "Watch in sync"), Icons.Default.Groups, "共", SpaceHues.Kobai, onClick = { onOpenShortcut(HomeShortcut.TOGETHER) }),
        )
    }
    // On TV the rail already has Settings at the bottom: one Settings entry on the TV home, not two.
    val tvLayout = dev.asfakul.yumeiro.ui.tv.LocalTvMode.current
    val moreSettings = remember(tvLayout) {
        listOfNotNull(
            Feature("quick_card_theme", tr(R.string.theme, "Theme"), tr(R.string.colours_look, "Colours · look"), Icons.Default.Palette, "色", SpaceHues.Fuji, onClick = { onOpenShortcut(HomeShortcut.THEME) }),
            Feature("quick_card_dns", "DNS", tr(R.string.smart_dns_unblock, "Smart DNS · unblock"), Icons.Default.Dns, "護", SpaceHues.Ai, onClick = { onOpenShortcut(HomeShortcut.DNS) }),
            Feature("quick_card_network", tr(R.string.network, "Network"), tr(R.string.vpn_blocked_sites, "VPN · blocked sites"), Icons.Default.Wifi, "通", SpaceHues.Sora, onClick = { onOpenShortcut(HomeShortcut.NETWORK) }),
            Feature("quick_card_tracking", tr(R.string.tracking, "Tracking"), tr(R.string.anilist_mal, "AniList · MAL"), Icons.Default.TrackChanges, "記", SpaceHues.Shu, onClick = { onOpenShortcut(HomeShortcut.TRACKING) }),
            Feature("quick_card_player", tr(R.string.player, "Player"), tr(R.string.pip_captions, "PiP · captions"), Icons.Default.PlayCircle, "奏", SpaceHues.Wakatake, onClick = { onOpenShortcut(HomeShortcut.PLAYER) }),
            Feature("quick_card_navbar", tr(R.string.nav_bar, "Nav bar"), tr(R.string.tabs_shortcuts, "Tabs · shortcuts"), Icons.Default.SpaceDashboard, "道", SpaceHues.Yamabuki, onClick = { onOpenShortcut(HomeShortcut.NAV_BAR) }),
            Feature("quick_card_alerts", tr(R.string.alerts, "Alerts"), tr(R.string.notifications, "Notifications"), Icons.Default.Notifications, "知", SpaceHues.Kobai, onClick = { onOpenShortcut(HomeShortcut.NOTIFICATIONS) }),
            Feature("quick_card_privacy", tr(R.string.privacy, "Privacy"), tr(R.string.lock_incognito, "Lock · incognito"), Icons.Default.Lock, "錠", SpaceHues.Seiji, onClick = { onOpenShortcut(HomeShortcut.PRIVACY) }),
            Feature("quick_card_backup", tr(R.string.backup, "Backup"), tr(R.string.save_restore, "Save · restore"), Icons.Default.Backup, "蔵", SpaceHues.Ai, onClick = { onOpenShortcut(HomeShortcut.BACKUP) }),
            Feature("quick_card_yt_account", tr(R.string.yt_account, "YT account"), tr(R.string.optional_sign_in, "Optional sign-in"), Icons.Default.AccountCircle, "鍵", SpaceHues.Shu, onClick = { onOpenShortcut(HomeShortcut.YOUTUBE_ACCOUNT) }),
            if (tvLayout) null else Feature("quick_card_settings", tr(R.string.settings, "Settings"), tr(R.string.every_option, "Every option"), Icons.Default.Settings, "設", SpaceHues.Sora, onClick = { onOpenShortcut(HomeShortcut.SETTINGS) }),
        )
    }
    var spacesExpanded by rememberSaveable { mutableStateOf(false) }
    val contextLine = when {
        freshSeries == 1 -> "${episodeCards.first { it.fresh }.bookmark.name} has a new episode waiting."
        freshSeries > 1 -> tr(R.string.series_you_follow_have_new_episodes, "%1\$s series you follow have new episodes.", freshSeries)
        !isOnline -> tr(R.string.youre_offline_music_and_videos_on, "You're offline. Music and videos on this phone still play.")
        else -> null
    }

    BoxWithConstraints(modifier.fillMaxSize().testTag("home_screen_root")) {
        val wide = maxWidth >= 600.dp
        val spaceColumns = if (wide) 6 else 4
        val randomColumns = if (wide) 5 else 3
        val listState = dev.asfakul.yumeiro.ui.components.ScrollMemory.list("home")
        // Endless Yumix random: grow it as the end of the page comes into view.
        val nearEnd by remember { derivedStateOf { val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0; last >= listState.layoutInfo.totalItemsCount - 4 } }
        LaunchedEffect(nearEnd, random.groups.size) {
            if (nearEnd && "random" !in hidden && channels.isNotEmpty() && !random.finished) random.more(channels, feed.providers)
        }
        // Group O: Discover needs the Yumeiro catalog part on (its cards open as catalog titles).
        val hubOn by dev.asfakul.yumeiro.sources.hub.YumeiroHub.enabled.collectAsState()
        val discoverOn = hubOn && dev.asfakul.yumeiro.sources.hub.YumeiroHub.catalogOn() && dev.asfakul.yumeiro.sources.hub.HubDiscover.available()
        LaunchedEffect(Unit) { dev.asfakul.yumeiro.online.OnlineHistory.ensureLoaded(context) }
        val discoverHistory by dev.asfakul.yumeiro.online.OnlineHistory.entries.collectAsState()
        val discoverSeeds = remember(discoverHistory) { discoverHistory.take(20).map { it.toItem() } }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().testTag("home_list"),
            contentPadding = PaddingValues(start = Gutter, end = Gutter, top = 2.dp, bottom = 170.dp),
        ) {
            contextLine?.let { line -> item(key = "context", contentType = "context") { ContextLine(line) } }

            // ---- Setup progress (until everything is ready or the card is dismissed) -----------
            if (!setup.complete && !setupCardHidden) item(key = "setup", contentType = "setup") {
                SetupCard(
                    setup.count, setup.total, onOpen = { SetupGuide.show(checklist = true) }, onHide = { SetupGuide.hideCard(context) },
                    onExplore = if (onboarding != SetupGuide.Onboarding.EXPLORED) ({ dev.asfakul.yumeiro.ui.screens.extras.ExploreTour.start() }) else null,
                )
            }

            // ---- 空間 Spaces: every feature in one grid ---------------------------------------------
            if ("spaces" !in hidden) {
                item(key = "spaces_header", contentType = "header") {
                    YuSection("空間", tr(R.string.spaces, "Spaces"), tr(R.string.everything_in_yumeiro, "Everything in YumePlus"))
                }
                // One item for the whole grid, so the tour's spotlight frames every tile (not just row 1).
                item(key = "spaces_grid", contentType = "spaces_grid") {
                    Column(Modifier.fillMaxWidth().tourTarget("home_spaces_grid")) {
                        features.chunked(spaceColumns).forEach { row ->
                            Row(Modifier.fillMaxWidth().padding(bottom = 14.dp).spacesRowFocus().testTag("home_spaces"), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                row.forEach { f -> FeatureTile(f, Modifier.weight(1f)) }
                                repeat(spaceColumns - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
                // Round 9: the extra groups live in ONE item that grows with expandVertically, so
                // the rows below glide down/up with it instead of items popping in one by one.
                item(key = "spaces_more_block", contentType = "spaces_more_block") {
                    val reducedMore = dev.asfakul.yumeiro.ui.components.reducedMotion()
                    androidx.compose.animation.AnimatedVisibility(
                        visible = spacesExpanded,
                        enter = if (reducedMore) androidx.compose.animation.fadeIn(androidx.compose.animation.core.snap()) else
                            androidx.compose.animation.expandVertically(androidx.compose.animation.core.spring(dampingRatio = 0.9f, stiffness = 260f), expandFrom = Alignment.Top) +
                                androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(260, delayMillis = 60)),
                        exit = if (reducedMore) androidx.compose.animation.fadeOut(androidx.compose.animation.core.snap()) else
                            androidx.compose.animation.shrinkVertically(androidx.compose.animation.core.spring(dampingRatio = 1f, stiffness = 320f), shrinkTowards = Alignment.Top) +
                                androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(140)),
                        label = "spacesMore",
                    ) {
                        Column(Modifier.fillMaxWidth().testTag("home_spaces_more_block")) {
                            listOf("go" to ("移" to tr(R.string.go_to, "Go to")), "settings" to ("設" to tr(R.string.quick_settings, "Quick settings"))).forEach { (gk, label) ->
                                val list = if (gk == "go") moreGo else moreSettings
                                SpacesGroupLabel(label.first, label.second)
                                list.chunked(spaceColumns).forEach { row ->
                                    Row(Modifier.fillMaxWidth().padding(bottom = 14.dp).spacesRowFocus().testTag("home_spaces_more_row"), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        row.forEach { f -> FeatureTile(f, Modifier.weight(1f)) }
                                        repeat(spaceColumns - row.size) { Spacer(Modifier.weight(1f)) }
                                    }
                                }
                            }
                        }
                    }
                }
                item(key = "spaces_more", contentType = "spaces_more") {
                    SpacesMoreButton(
                        expanded = spacesExpanded,
                        count = moreGo.size + moreSettings.size,
                        preview = moreSettings.take(4),
                        onClick = {
                            val opening = !spacesExpanded
                            spacesExpanded = opening
                            // Tutor: the user did what the tour asked (open See more) — let the grid
                            // unfold, then move on by itself, like a teacher who saw you get it.
                            if (opening) scope.launch {
                                kotlinx.coroutines.delay(650)
                                dev.asfakul.yumeiro.ui.screens.extras.ExploreTour.advanceIfAt("spaces_more")
                            }
                        },
                    )
                }
            }

            // ---- つづき Continue -----------------------------------------------------------------
            item(key = "continue_header", contentType = "header") {
                YuSection("つづき", tr(R.string.label_continue, "Continue"), tr(R.string.jump_back_in, "Jump back in"))
            }
            item(key = "continue_row", contentType = "continue") {
                val isCurrent = continueTrack != null && selectedTrack?.id == continueTrack.id
                val playMusic = {
                    when {
                        continueTrack == null -> onNavigateToMusic()
                        isCurrent -> onTogglePlayPause()
                        else -> resumeTrack(continueTrack)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RowGap)) {
                    ContinueCard(
                        modifier = Modifier.weight(1f), tag = "home_continue_card",
                        eyebrow = if (isCurrent && isPlaying) tr(R.string.music_playing, "Music · playing") else tr(R.string.music_last_played, "Music · last played"),
                        title = continueTrack?.title ?: tr(R.string.nothing_yet, "Nothing yet"),
                        subtitle = continueTrack?.artist ?: tr(R.string.play_a_song_to_see_it, "Play a song to see it here"),
                        progress = { if (isCurrent && durationMs > 0) positionMs().toFloat() / durationMs else savedAudio?.fraction ?: 0f },
                        onClick = {
                            when {
                                continueTrack == null -> onNavigateToMusic()
                                isCurrent -> onOpenNowPlaying()
                                else -> resumeTrack(continueTrack)
                            }
                        },
                        kanji = "音",
                        playIcon = if (isCurrent && isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        playLabel = if (isCurrent && isPlaying) tr(R.string.pause, "Pause") else if (continueTrack == null) tr(R.string.open_music, "Open music") else tr(R.string.play, "Play"),
                        playTag = "home_continue_play", onPlay = playMusic,
                    ) {
                        if (continueTrack != null) TrackArtwork(artUri = continueTrack.albumArtUri, key = continueTrack.id, size = 400.dp, cornerRadius = 0.dp, contentDescription = continueTrack.album, modifier = Modifier.fillMaxSize())
                        else EmptyArt(Icons.Default.MusicNote)
                    }
                    ContinueCard(
                        modifier = Modifier.weight(1f), tag = "home_continue_video",
                        eyebrow = tr(R.string.video_last_watched, "Video · last watched"),
                        title = resumeVideo?.title ?: tr(R.string.nothing_yet, "Nothing yet"),
                        subtitle = resumeVideo?.subtitle ?: tr(R.string.watch_a_video_to_see_it, "Watch a video to see it here"),
                        progress = { resumeVideo?.progress ?: 0f },
                        onClick = resumeVideo?.onClick ?: onNavigateToVideos,
                        kanji = "映",
                        playIcon = if (resumeVideo == null) Icons.Default.VideoLibrary else Icons.Default.PlayArrow,
                        playLabel = if (resumeVideo == null) tr(R.string.open_videos, "Open videos") else tr(R.string.widget_resume, "Resume"),
                        playTag = "home_continue_video_play", onPlay = resumeVideo?.onClick ?: onNavigateToVideos,
                    ) {
                        val v = resumeVideo
                        when {
                            v?.thumbnail == null -> EmptyArt(Icons.Default.Videocam)
                            v.thumbnailHeaders.isNotEmpty() && v.thumbnail is String -> PosterImage(v.thumbnail, v.thumbnailHeaders, Modifier.fillMaxSize())
                            else -> { EmptyArt(Icons.Default.Videocam); AsyncImage(model = v.thumbnail, contentDescription = v.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                        }
                    }
                }
            }

            // ---- 新着 New episodes -----------------------------------------------------------------
            if ("episodes" !in hidden) {
                val latest = episodeCards.isEmpty() && arrivals.isNotEmpty()
                item(key = "episodes_header", contentType = "header") {
                    YuSection(
                        "新着", if (latest) tr(R.string.latest_from_your_extensions, "Latest from your extensions") else tr(R.string.new_episodes, "New episodes"),
                        when {
                            freshSeries > 0 -> tr(R.string.new_episodes_are_out, "New episodes are out")
                            episodeCards.isNotEmpty() -> tr(R.string.up_next_on_your_list, "Up next on your list")
                            latest -> tr(R.string.just_released, "Just released")
                            else -> tr(R.string.new_episodes, "New episodes")
                        },
                        action = if (episodeCards.isNotEmpty() || latest) tr(R.string.see_all, "See all") else null, onAction = onOpenHues,
                    )
                }
                item(key = "episodes", contentType = "episodes") {
                    when {
                        episodeCards.isNotEmpty() -> EpisodeCarousel(episodeCards) { onOpenOnlineTitle(it.bookmark.toItem()) }
                        latest -> Column {
                            // Group W (B12): while extensions are still adding rows the slides stay as first shown
                            // (a new list each time made the carousel jump back and re-measure); the fuller list
                            // takes over once the feed has finished loading.
                            var held by remember { mutableStateOf(emptyList<dev.asfakul.yumeiro.online.OnlineItem>()) }
                            val fresh = arrivals.take(24)
                            LaunchedEffect(fresh.map { it.key }, feed.loading) { if (held.isEmpty() || !feed.loading) held = fresh }
                            val picks = held.ifEmpty { fresh }
                            val slides = remember(picks) {
                                picks.map { HeroSlide(it.key, it.name, it.posterUrl, it.posterHeaders, tr(R.string.latest, "Latest"), fresh = false, line = it.type, meta = it.api, cta = tr(R.string.widget_open, "Open")) }
                            }
                            HeroCarousel(slides, tag = "home_next_episodes") { i -> onOpenOnlineTitle(picks[i]) }
                            Text(
                                stringResource(R.string.follow_a_series_with_reminders_on),
                                style = MaterialTheme.typography.bodySmall, color = p.textTertiary,
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp, start = 2.dp),
                            )
                        }
                        // Group W (B12): "still loading" also covers the moments before the extension engine is ready
                        // (no feed has started yet): that used to show "No sources" and then jump to the carousel.
                        huesCount > 0 && (feed.loading || !engineReady) -> HeroCarouselSkeleton(caption = true)
                        else -> EpisodesEmpty(hasSources = huesCount > 0, onFind = onOpenHues, onAddSources = onOpenHueStore)
                    }
                }
            }

            // ---- 推薦 For you (B20: this profile's taste, per kind of media) -------------------------------
            if ("foryou" !in hidden) {
                item(key = "completion_prompt", contentType = "prompt") {
                    dev.asfakul.yumeiro.ui.screens.intel.CompletionPrompt(Modifier.padding(top = 16.dp))
                }
                item(key = "for_you", contentType = "for_you") { dev.asfakul.yumeiro.ui.screens.intel.ForYouMix(onOpen = onOpenRec) }
            }

            // ---- 気分 Mood of the hour --------------------------------------------------------------
            if ("moods" !in hidden) item(key = "moods", contentType = "moods") {
                MoodSection(
                    onPlay = onPlayYouTube, online = isOnline, onOffline = onNavigateToMusic,
                    channels = channels, onOpenTitle = onOpenOnlineTitle,
                )
            }

            // ---- 発見 Discover (Group O F5/F6/F9; Yumeiro Cloud, opens as catalog titles) --------------
            if ("discover" !in hidden && discoverOn) {
                item(key = "discover_bar", contentType = "discover_bar") {
                    dev.asfakul.yumeiro.ui.screens.online.DiscoverBar(dev.asfakul.yumeiro.ui.screens.online.Discover.section, onPick = { dev.asfakul.yumeiro.ui.screens.online.Discover.section = it }, modifier = Modifier.discoverBleed(Gutter))
                }
                dev.asfakul.yumeiro.ui.screens.online.Discover.shelves(dev.asfakul.yumeiro.ui.screens.online.Discover.section).forEach { sh ->
                    item(key = "discover_${dev.asfakul.yumeiro.ui.screens.online.Discover.section.name}_${sh.key}", contentType = "discover") {
                        Box(Modifier.discoverBleed(Gutter)) {
                            dev.asfakul.yumeiro.ui.screens.online.DiscoverShelf(sh, discoverSeeds, onOpen = onOpenOnlineTitle)
                        }
                    }
                }
            }

            // ---- 新作 New arrivals (from extensions) -------------------------------------------------
            if ("new" !in hidden && arrivals.isNotEmpty()) {
                item(key = "new_header", contentType = "header") {
                    YuSection("新作", tr(R.string.new_arrivals, "New arrivals"), tr(R.string.fresh_from_your_extensions, "Fresh from your extensions"), action = tr(R.string.see_all, "See all"), onAction = onOpenHues)
                }
                item(key = "new_row", contentType = "row") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(RowGap), modifier = Modifier.fillMaxWidth().testTag("home_new_arrivals")) {
                        items(arrivals, key = { "na_" + it.key }) { item -> dev.asfakul.yumeiro.ui.feed.FeedSlot("new_row") { PosterCard(item, onClick = { onOpenOnlineTitle(item) }, width = 108.dp, showSource = true) } }
                    }
                }
            } else if ("new" !in hidden && channels.isEmpty() && !feed.loading && (allTracks.isNotEmpty() || recentVideos.isNotEmpty())) {
                // No extensions yet: the newest files on this phone stand in.
                val local = (allTracks.sortedByDescending { it.dateAdded }.take(10).map { it.dateAdded to (it as Any) } +
                    recentVideos.sortedByDescending { it.dateAdded }.take(6).map { it.dateAdded to (it as Any) }).sortedByDescending { it.first }.take(12).map { it.second }
                item(key = "new_header", contentType = "header") { YuSection("新作", tr(R.string.new_arrivals, "New arrivals"), tr(R.string.newest_on_this_phone, "Newest on this phone")) }
                item(key = "new_row", contentType = "row") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(RowGap), modifier = Modifier.fillMaxWidth().testTag("home_new_arrivals")) {
                        items(local, key = { a -> if (a is AudioTrack) "nt_${a.id}" else "nv_${(a as VideoItem).id}" }) { a ->
                            if (a is AudioTrack) SquareCard(a.title, a.artist, "home_added_${a.id}", onClick = { onTrackClick(a, local.filterIsInstance<AudioTrack>()) }) {
                                TrackArtwork(artUri = a.albumArtUri, key = a.id, size = 400.dp, cornerRadius = 0.dp, contentDescription = a.album, modifier = Modifier.fillMaxSize())
                            } else if (a is VideoItem) SquareCard(a.title, a.folderName, "home_small_video_${a.id}", video = true, onClick = { onVideoClick(a, local.filterIsInstance<VideoItem>()) }) {
                                TrackArtwork(artUri = null, key = a.id, size = 400.dp, cornerRadius = 0.dp, icon = Icons.Default.Movie, modifier = Modifier.fillMaxSize())
                                AsyncImage(model = dev.asfakul.yumeiro.ui.image.VideoThumb(a.uri), contentDescription = a.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            }
                        }
                    }
                }
            }

            // ---- 人気 Most played --------------------------------------------------------------------
            if ("most" !in hidden && played.isNotEmpty()) {
                item(key = "most_header", contentType = "header") {
                    YuSection("人気", tr(R.string.most_played, "Most played"), tr(R.string.your_top_songs_and_videos, "Your top songs and videos"), action = tr(R.string.see_all, "See all"), onAction = onNavigateToLibrary)
                }
                item(key = "most_row", contentType = "row") {
                    val songs = played.filterIsInstance<Played.Song>().map { it.track }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(RowGap), modifier = Modifier.fillMaxWidth().testTag("home_most_played")) {
                        items(played, key = { "most_" + it.key }) { item ->
                            when (item) {
                                is Played.Song -> SquareCard(
                                    item.track.title, plays(item.count, item.track.artist), "home_most_${item.track.id}",
                                    highlight = selectedTrack?.id == item.track.id, onClick = { onTrackClick(item.track, songs) },
                                ) { TrackArtwork(artUri = item.track.albumArtUri, key = item.track.id, size = 400.dp, cornerRadius = 0.dp, contentDescription = item.track.album, modifier = Modifier.fillMaxSize()) }
                                is Played.Video -> {
                                    val e = item.entry
                                    SquareCard(e.title, plays(e.count, e.subtitle), "home_most_${e.key}", video = true, onClick = {
                                        when (e.kind) {
                                            PlayCounts.Kind.DEVICE -> item.device?.let { onVideoClick(it, listOf(it)) }
                                            PlayCounts.Kind.ONLINE -> if (e.api != null && e.url != null) onOpenOnlineTitle(OnlineItem(e.title, e.url, e.api, e.thumbnail, e.headers))
                                            PlayCounts.Kind.YOUTUBE -> YtItem(e.id, "https://www.youtube.com/watch?v=${e.id}", e.title, e.subtitle, thumbnail = e.thumbnail).let { onPlayYouTube(it, listOf(it)) }
                                        }
                                    }) {
                                        // Painted art underneath, so a missing or slow thumbnail never leaves a blank tile.
                                        TrackArtwork(artUri = null, key = e.key, size = 400.dp, cornerRadius = 0.dp, icon = Icons.Default.Movie, modifier = Modifier.fillMaxSize())
                                        when (e.kind) {
                                            PlayCounts.Kind.DEVICE -> AsyncImage(model = dev.asfakul.yumeiro.ui.image.VideoThumb(e.thumbnail.orEmpty()), contentDescription = e.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                            PlayCounts.Kind.ONLINE -> PosterImage(e.thumbnail, e.headers, Modifier.fillMaxSize())
                                            PlayCounts.Kind.YOUTUBE -> AsyncImage(model = e.thumbnail, contentDescription = e.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // ---- YouTube for you -------------------------------------------------------------------
            if ("yt" !in hidden && ytRelated.isNotEmpty()) {
                item(key = "yt_header", contentType = "header") {
                    YuSection("映像", tr(R.string.on_youtube, "On YouTube"), tr(R.string.because_of_what_you_watched, "Because of what you watched"), action = tr(R.string.see_all, "See all"), onAction = onOpenYouTube)
                }
                item(key = "yt_row", contentType = "row") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(RowGap), modifier = Modifier.fillMaxWidth()) {
                        items(ytRelated, key = { "yt_" + it.id }) { yt -> YtCard(yt, square = false) { onPlayYouTube(yt, ytRelated) } }
                    }
                }
            }

            // ---- 乱 Yumix random: endless, grouped by extension ----------------------------------------
            if ("random" !in hidden && (channels.isNotEmpty() || devicePool.isNotEmpty())) {
                val online = channels.isNotEmpty()
                item(key = "random_header", contentType = "header") {
                    YuSection(
                        "乱", tr(R.string.yumix_random, "Yumix random"), if (online) tr(R.string.endless_picks_by_extension, "Endless picks, by extension") else tr(R.string.shuffled_from_this_phone, "Shuffled from this phone"),
                        modifier = Modifier.testTag("home_feed"),
                        trailing = {
                            GlassPill(tr(R.string.shuffle, "Shuffle"), onClick = { shuffleSeed = System.nanoTime(); HomeMemory.seed = shuffleSeed }, leading = Icons.Default.Shuffle, tag = "home_feed_shuffle", clickLabel = tr(R.string.shuffle, "Shuffle"))
                        },
                    )
                }
                if (online) {
                    random.groups.forEach { g ->
                        item(key = "rg_h_${shuffleSeed}_${g.key}", contentType = "random_group_header") {
                            RandomGroupHeader(g.api, onSeeAll = g.row?.let { r -> { onOpenRow(r) } })
                        }
                        g.items.chunked(randomColumns).forEachIndexed { i, rowItems ->
                            item(key = "rg_${shuffleSeed}_${g.key}_$i", contentType = "random_row") {
                                Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    rowItems.forEach { item -> dev.asfakul.yumeiro.ui.feed.FeedSlot("rg_${g.key}_$i") { PosterCard(item, onClick = { onOpenOnlineTitle(item) }, modifier = Modifier.weight(1f)) } }
                                    repeat(randomColumns - rowItems.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                    item(key = "random_more", contentType = "more") {
                        when {
                            random.loadingMore -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                repeat(randomColumns) { SkeletonBlock(null, 150.dp, Modifier.weight(1f), yuRound(14)) }
                            }
                            random.finished -> EndNote(tr(R.string.thats_everything_your_extensions_have_for, "That's everything your extensions have for now. Shuffle for a new mix."))
                            else -> MoreButton(tr(R.string.load_more, "Load more")) { scope.launch { random.more(channels, feed.providers) } }
                        }
                    }
                } else {
                    val shown = devicePool.take(deviceShown)
                    val cols = if (wide) 4 else 2
                    shown.chunked(cols).forEachIndexed { i, rowVideos ->
                        item(key = "rv_${shuffleSeed}_$i", contentType = "video_row") {
                            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp).testTag("home_video_grid_row"), horizontalArrangement = Arrangement.spacedBy(RowGap)) {
                                rowVideos.forEach { v ->
                                    VideoGridCard(
                                        video = v, onVideoClick = { onVideoClick(v, shown) },
                                        onToggleFavorite = { onToggleVideoFavorite(v.id) }, onOptionsClick = { onVideoOptionsClick(v) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                repeat(cols - rowVideos.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                    item(key = "random_more", contentType = "more") {
                        if (deviceShown < devicePool.size) MoreButton(tr(R.string.show_more_3, "Show %1\$s more", minOf(6, devicePool.size - deviceShown))) { deviceShown += 6 }
                        else EndNote(tr(R.string.thats_every_video_on_this_phone, "That's every video on this phone. Add a Yumix source for endless picks."))
                    }
                }
            }

            if (allTracks.isEmpty() && recentVideos.isEmpty() && channels.isEmpty()) item(key = "empty_device") {
                Box(Modifier.padding(top = 24.dp)) {
                    EmptyMediaView(
                        title = tr(R.string.nothing_on_this_device_yet, "Nothing on this device yet"),
                        subtitle = tr(R.string.put_music_or_videos_in_local, "Put music or videos in local storage and tap Scan — or use Yumix, YouTube or Online music above."),
                        buttonText = tr(R.string.scan_storage, "Scan storage"),
                        onButtonClick = onRescanClick
                    )
                }
            }
            item(key = "end") {
                Column(Modifier.fillMaxWidth().padding(top = 28.dp, bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    GlassPill(tr(R.string.customize_home, "Customize home"), onClick = { customizing = true }, leading = Icons.Default.Tune, tag = "home_customize")
                    Text(
                        stringResource(R.string.youre_all_caught_up), style = MaterialTheme.typography.bodySmall, color = p.textTertiary,
                        modifier = Modifier.padding(top = 12.dp).testTag("home_end"),
                    )
                }
            }
        }
    }

    if (customizing) {
        dev.asfakul.yumeiro.ui.components.YuSheet(onDismissRequest = { customizing = false }, containerColor = p.surfaceContainerHigh, dragHandle = dev.asfakul.yumeiro.ui.components.sheetDragHandle()) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 16.dp).testTag("home_customize_sheet")) {
                Text(stringResource(R.string.customize_home), style = SectionTitleStyle, color = p.textPrimary)
                Text(stringResource(R.string.turn_sections_on_or_off_continue), style = MaterialTheme.typography.bodySmall, color = p.textSecondary, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
                HomeLayout.sections.forEach { (key, label) ->
                    val on = key !in hidden
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(yuRound(12))
                            .clickable(role = Role.Switch) { HomeLayout.toggle(context, key) }.testTag("home_customize_$key").padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(label, style = MaterialTheme.typography.bodyLarge, color = p.textPrimary, modifier = Modifier.weight(1f))
                        Switch(checked = on, onCheckedChange = { HomeLayout.toggle(context, key) }, colors = dev.asfakul.yumeiro.ui.theme.yumeSwitchColors())
                    }
                }
            }
        }
    }
}

private fun plays(n: Int, who: String): String = when {
    n <= 0 -> who
    who.isBlank() -> if (n == 1) "1 play" else "$n plays"
    else -> (if (n == 1) "1 play" else "$n plays") + " · " + who
}

// ---- Setup card (one compact row) -------------------------------------------------------------

@Composable
private fun SetupCard(done: Int, total: Int, onOpen: () -> Unit, onHide: () -> Unit, onExplore: (() -> Unit)? = null) {
    val p = LocalMtPalette.current
    val shape = yuRound(18)
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).clip(shape)
            .background(p.accent.copy(alpha = if (p.isDark) 0.12f else 0.09f))
            .border(1.dp, p.accent.copy(alpha = 0.28f), shape)
            .clickable(role = Role.Button, onClick = onOpen)
            .testTag("home_setup_card")
            .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val accent = p.accent
        val track = p.textPrimary.copy(alpha = 0.12f)
        Box(Modifier.size(36.dp).drawBehind {
            val w = 4.dp.toPx()
            drawArc(track, 0f, 360f, false, style = Stroke(w))
            drawArc(accent, -90f, 360f * (done.toFloat() / total.coerceAtLeast(1)).coerceIn(0f, 1f), false, style = Stroke(w, cap = StrokeCap.Round))
        }, contentAlignment = Alignment.Center) {
            Text("$done", color = p.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.finish_setting_up), style = MaterialTheme.typography.titleSmall, color = p.textPrimary)
            Text(stringResource(R.string.of_ready_sources_dns_alerts, done, total), style = MaterialTheme.typography.bodySmall, color = p.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (onExplore != null) {
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(p.accent.copy(alpha = 0.16f))
                    .clickable(role = Role.Button, onClickLabel = "Take the 1-minute tour", onClick = onExplore).testTag("home_setup_explore")
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.Explore, null, tint = p.accent, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.tour), color = p.accent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
        Box(
            Modifier.minimumInteractiveComponentSize().size(40.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Hide setup card", onClick = onHide).testTag("home_setup_hide"),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Default.Close, stringResource(R.string.hide), tint = p.textTertiary, modifier = Modifier.size(18.dp)) }
    }
}

// ---- Continue cards (the v1.5 two-up layout, tightened) ---------------------------------------

@Composable
private fun ContinueCard(
    modifier: Modifier,
    tag: String,
    eyebrow: String,
    title: String,
    subtitle: String,
    progress: () -> Float,
    onClick: () -> Unit,
    kanji: String,
    playIcon: ImageVector,
    playLabel: String,
    playTag: String,
    onPlay: () -> Unit,
    art: @Composable BoxScope.() -> Unit,
) {
    val p = LocalMtPalette.current
    val shape = yuRound(20)
    val track = p.textPrimary.copy(alpha = 0.10f)
    val accent = p.accent
    Column(
        modifier.yuEntrance("cont_$tag").clip(shape).background(tileFill()).border(1.dp, p.textPrimary.copy(alpha = 0.06f), shape)
            .clickable(onClick = onClick).a11yLabel(eyebrow, title, subtitle).testTag(tag).padding(10.dp),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.25f).clip(yuRound(14)).background(p.textPrimary.copy(alpha = 0.05f))) {
            art()
            KanjiMark(kanji, Modifier.align(Alignment.BottomStart).padding(start = 6.dp), size = 44.sp, alpha = 0.10f)
            Box(
                Modifier.align(Alignment.BottomEnd).padding(8.dp).minimumInteractiveComponentSize().size(42.dp).clip(CircleShape).background(p.accent)
                    .clickable(role = Role.Button, onClick = onPlay).semantics { contentDescription = playLabel }.testTag(playTag),
                contentAlignment = Alignment.Center,
            ) { Icon(playIcon, null, tint = p.onAccent, modifier = Modifier.size(22.dp)) }
        }
        Spacer(Modifier.height(10.dp))
        Text(eyebrow.uppercase(), color = p.textTertiary, fontSize = 10.sp, letterSpacing = 1.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(2.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, color = p.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = p.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(3.dp).drawBehind {
            val r = CornerRadius(size.height / 2)
            drawRoundRect(track, cornerRadius = r)
            val v = progress().coerceIn(0f, 1f)
            if (v > 0f) drawRoundRect(accent, size = Size(size.width * v, size.height), cornerRadius = r)
        })
    }
}

@Composable
private fun EmptyArt(icon: ImageVector) {
    val p = LocalMtPalette.current
    Box(Modifier.fillMaxSize().background(p.textPrimary.copy(alpha = 0.04f)), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = p.textTertiary, modifier = Modifier.size(28.dp))
    }
}

// ---- Spaces ---------------------------------------------------------------------------------

/**
 * A space as a seal (印): a squircle in the space's own Japanese colour with the icon in
 * white, its kanji faintly stamped behind, and the name underneath. No card around it, so
 * the grid breathes; a press sinks the seal a little.
 */
/**
 * TV-3 (NBUG-2b): a Spaces row that is not full (on TV the second row is Sources, Downloads and empty
 * space) let D-pad Right jump to the row above (Downloads → YT Music, run 43949571344), so a remote user
 * moving right and pressing Center opened YouTube Music. Right at the end of a row now stays put, as in
 * Leanback rows; Left still leaves the row (to the TV rail), Up and Down still change rows.
 */
private fun Modifier.spacesRowFocus(): Modifier = this
    .focusProperties { onExit = { if (requestedFocusDirection == androidx.compose.ui.focus.FocusDirection.Right) cancelFocusChange() } }
    .focusGroup()

@Composable
private fun FeatureTile(f: Feature, modifier: Modifier) {
    val p = LocalMtPalette.current
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Column(
        modifier
            .clip(yuRound(18))
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClickLabel = tr(R.string.dw_open, "Open %1\$s", f.title), onClick = f.onClick)
            .semantics(mergeDescendants = true) { contentDescription = "${f.title}, ${f.status}" }
            .padding(vertical = 4.dp)
            .testTag(f.tag),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // R28 item 30: the shared seal (also Library shortcuts and Live TV › Tools).
        dev.asfakul.yumeiro.ui.components.SpaceSeal(f.icon, f.hue, interaction, kanji = f.kanji, badge = f.badge)
        Spacer(Modifier.height(8.dp))
        Text(f.title, color = p.textPrimary, fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        Text(f.status, color = p.textTertiary, fontSize = 10.sp, lineHeight = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

/** Round 8: the extra Spaces shortcuts (mapped to pages / Settings categories by the host). */
enum class HomeShortcut { ASSISTANT, TELEGRAM, PROFILES, STATS, UPCOMING, READING, NOVELS, INBOX, SEARCH, MY_LIST, HISTORY, MARKET, WEBSITES, MIX, EQUALIZER, SOURCE_HEALTH, TOGETHER, THEME, DNS, NETWORK, TRACKING, PLAYER, NAV_BAR, NOTIFICATIONS, PRIVACY, BACKUP, YOUTUBE_ACCOUNT, SETTINGS }

@Composable
private fun SpacesGroupLabel(kanji: String, title: String, modifier: Modifier = Modifier) {
    val p = LocalMtPalette.current
    Row(modifier.fillMaxWidth().padding(start = 4.dp, top = 6.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        // r33 item 36: English (or the chosen language) only, no kanji beside the label.
        Box(Modifier.size(6.dp).clip(CircleShape).background(p.accent))
        Spacer(Modifier.width(8.dp))
        Text(title.uppercase(), color = p.textTertiary, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, modifier = Modifier.semantics { heading() })
    }
}

/**
 * "See more / See less" for Spaces: a full-width quiet pill (48 dp+ touch target) that previews
 * what's inside (a few of the hidden glyphs) and says how many shortcuts it holds. The chevron
 * turns on toggle.
 */
@Composable
private fun SpacesMoreButton(expanded: Boolean, count: Int, preview: List<Feature>, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val p = LocalMtPalette.current
    val reduced = dev.asfakul.yumeiro.ui.components.reducedMotion()
    val turn by androidx.compose.animation.core.animateFloatAsState(
        if (expanded) 180f else 0f,
        if (reduced) androidx.compose.animation.core.snap() else androidx.compose.animation.core.spring(dampingRatio = 0.7f, stiffness = 420f), label = "spacesChevron",
    )
    val shape = yuRound(18)
    Row(
        modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .heightIn(min = 52.dp)
            .clip(shape)
            .background(p.textPrimary.copy(alpha = if (p.isDark) 0.06f else 0.05f))
            .border(1.dp, p.textPrimary.copy(alpha = 0.08f), shape)
            .clickable(role = Role.Button, onClickLabel = if (expanded) tr(R.string.show_fewer_spaces, "Show fewer spaces") else tr(R.string.show_all_spaces, "Show all spaces"), onClick = onClick)
            .semantics { stateDescription = if (expanded) tr(R.string.expanded, "Expanded") else tr(R.string.collapsed, "Collapsed") }
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("home_spaces_more")
            .tourTarget("home_spaces_more"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.animation.AnimatedVisibility(
            visible = !expanded,
            enter = if (reduced) androidx.compose.animation.fadeIn(androidx.compose.animation.core.snap()) else androidx.compose.animation.expandHorizontally(androidx.compose.animation.core.tween(260)) + androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(200, 80)),
            exit = if (reduced) androidx.compose.animation.fadeOut(androidx.compose.animation.core.snap()) else androidx.compose.animation.shrinkHorizontally(androidx.compose.animation.core.tween(220)) + androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120)),
            label = "spacesPreview",
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
            Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                preview.forEach { f ->
                    Box(
                        Modifier.size(26.dp).clip(yuRound(9)).background(f.hue).border(1.5.dp, p.background, yuRound(9)),
                        contentAlignment = Alignment.Center,
                    ) { Icon(f.icon, null, tint = Color.White, modifier = Modifier.size(14.dp)) }
                }
            }
            Spacer(Modifier.width(12.dp))
            }
        }
        androidx.compose.animation.AnimatedContent(
            expanded, Modifier.weight(1f),
            transitionSpec = {
                if (reduced) androidx.compose.animation.fadeIn(androidx.compose.animation.core.snap()) togetherWith androidx.compose.animation.fadeOut(androidx.compose.animation.core.snap())
                else (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220, 60)) + androidx.compose.animation.slideInVertically(androidx.compose.animation.core.tween(260)) { if (targetState) it / 3 else -it / 3 }) togetherWith
                    androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(110))
            },
            label = "spacesMoreText",
        ) { open ->
            Column {
                Text(if (open) tr(R.string.see_less, "See less") else tr(R.string.see_more, "See more"), color = p.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(
                    if (open) tr(R.string.fold_the_extra_shortcuts_away, "Fold the extra shortcuts away") else tr(R.string.more_theme_dns_tracking_network, "%1\$s more · theme, DNS, tracking, network…", count),
                    color = p.textTertiary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(Icons.Default.ExpandMore, null, tint = p.textSecondary, modifier = Modifier.size(24.dp).graphicsLayer { rotationZ = turn })
    }
}

// ---- 気分 Mood of the hour ----------------------------------------------------------------------

@Composable
private fun MoodSection(
    onPlay: (YtItem, List<YtItem>) -> Unit,
    online: Boolean,
    onOffline: () -> Unit,
    channels: List<Pair<String, List<OnlineRow>>>,
    onOpenTitle: (OnlineItem) -> Unit,
) {
    val context = LocalContext.current
    val p = LocalMtPalette.current
    val topics = remember { dev.asfakul.yumeiro.youtube.YtTopics.load(context, music = true).take(8) }
    val hourMood = remember { HomeMoods.forHour(java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)) }
    // The mood picks itself: the hour's mood, or now and then one of your topics, chosen once each
    // time Home opens. The songs inside are shuffled too, so Home never looks the same twice.
    var moodKey by rememberSaveable { mutableStateOf(HomeMoods.autoPick(hourMood, topics, java.util.Random(System.nanoTime())).key) }
    val mood = remember(moodKey) { HomeMoods.all.firstOrNull { it.key == moodKey } ?: moodKey.removePrefix("topic:").let(HomeMoods::fromTopic) }
    var seed by rememberSaveable { mutableStateOf(System.nanoTime()) }
    var tick by remember { mutableIntStateOf(0) }
    // Group W (B12): songs and videos load at the same time (they were one after the other, up to 40 s before
    // the videos row appeared and pushed everything down), each row keeps its loaded height while it loads, and a
    // loaded mood is kept for the session so coming back to Home does not load (and jump) again.
    val memKey = "$moodKey|$seed"
    var songs by remember(memKey) { mutableStateOf(MoodMemory.songs[memKey]) }
    var videos by remember(memKey) { mutableStateOf(MoodMemory.videos[memKey]) }
    var failed by remember { mutableStateOf(false) }
    // Unit tests have no network: don't start a real request there.
    val autoLoad = remember { android.os.Build.FINGERPRINT != "robolectric" }
    LaunchedEffect(mood, tick) {
        if (!autoLoad && tick == 0) { songs = emptyList(); videos = emptyList(); return@LaunchedEffect }
        if (tick == 0 && songs != null && videos != null) return@LaunchedEffect
        songs = null; videos = null; failed = false
        kotlinx.coroutines.coroutineScope {
            launch {
                val r = kotlinx.coroutines.withTimeoutOrNull(20_000) {
                    runCatching {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            YouTube.feed(context, dev.asfakul.yumeiro.youtube.YtFeed(dev.asfakul.yumeiro.youtube.YtFeed.Kind.QUERY, mood.musicQuery, mood.title, tr(R.string.mood, "Mood"), true)).items
                        }
                    }.getOrNull()
                }
                if (r == null) { failed = true; songs = emptyList() }
                else songs = r.distinctBy { it.id }.map { it.copy(music = true) }.shuffled(java.util.Random(seed)).take(14).also { MoodMemory.songs[memKey] = it }
            }
            launch {
                val r = kotlinx.coroutines.withTimeoutOrNull(20_000) {
                    runCatching {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            YouTube.feed(context, dev.asfakul.yumeiro.youtube.YtFeed(dev.asfakul.yumeiro.youtube.YtFeed.Kind.QUERY, mood.videoQuery, mood.title, tr(R.string.mood, "Mood"), false)).items
                        }
                    }.getOrNull()
                }
                videos = r.orEmpty().filterNot { it.live }.distinctBy { it.id }.shuffled(java.util.Random(seed)).take(10).also { if (r != null) MoodMemory.videos[memKey] = it }
            }
        }
    }
    val picks = remember(mood, channels, seed) { HomeMoods.extensionPicks(mood, channels, seed) }

    Column(Modifier.fillMaxWidth().testTag("home_moods")) {
        YuSection(
            null, if (mood.key == hourMood.key) tr(R.string.mood_of_the_hour, "Mood of the hour") else "Mood", mood.title,
        )
        // Mood card: the kanji and a one-line description.
        Row(
            Modifier.fillMaxWidth().clip(yuRound(18)).background(tileFill()).padding(horizontal = 14.dp, vertical = 10.dp)
                .testTag("home_mood_${mood.key.substringBefore(':')}"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            dev.asfakul.yumeiro.ui.components.Icon(Icons.Default.GraphicEq, null, tint = p.accent, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(mood.line, style = MaterialTheme.typography.bodyMedium, color = p.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(stringResource(R.string.songs_videos_picks_from_your_extensions), style = MaterialTheme.typography.bodySmall, color = p.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.height(12.dp))
        if (!online) {
            HintRow(Icons.Default.CloudOff, tr(R.string.moods_need_the_internet, "Moods need the internet"), tr(R.string.your_own_songs_still_play_offline, "Your own songs still play offline."), tr(R.string.my_music, "My music"), onOffline, tag = "home_moods_offline")
            return@Column
        }
        val list = songs
        val vids = videos
        when {
            list != null && vids != null && list.isEmpty() && vids.isEmpty() && picks.isEmpty() -> HintRow(
                Icons.Default.Album,
                if (failed) "Couldn't load ${mood.title}" else tr(R.string.tap_to_load_this_mood, "Tap to load this mood"),
                if (failed) tr(R.string.check_your_connection_then_try_again, "Check your connection, then try again.") else tr(R.string.songs_and_videos_come_from_youtube, "Songs and videos come from YouTube."),
                if (failed) "Try again" else tr(R.string.load, "Load"), onClick = { tick++ }, tag = "home_moods_retry",
            )
            else -> Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                when {
                    list == null -> YtRowSkeleton(square = true)
                    list.isNotEmpty() -> LazyRow(horizontalArrangement = Arrangement.spacedBy(RowGap), modifier = Modifier.fillMaxWidth().testTag("home_mood_songs")) {
                        items(list, key = { "ms_" + it.id }) { yt -> YtCard(yt, square = true) { onPlay(yt, list) } }
                    }
                    else -> HintRow(Icons.Default.Album, if (failed) tr(R.string.songs_didnt_load, "Songs didn't load") else tr(R.string.load_songs_for_this_mood, "Load songs for this mood"), tr(R.string.from_youtube_music, "From YouTube Music."), if (failed) "Try again" else tr(R.string.load, "Load"), onClick = { tick++ }, tag = "home_moods_retry")
                }
                when {
                    vids == null -> YtRowSkeleton(square = false)
                    vids.isNotEmpty() -> LazyRow(horizontalArrangement = Arrangement.spacedBy(RowGap), modifier = Modifier.fillMaxWidth().testTag("home_mood_videos")) {
                        items(vids, key = { "mv_" + it.id }) { yt -> YtCard(yt, square = false) { onPlay(yt, vids) } }
                    }
                }
                if (picks.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(RowGap), modifier = Modifier.fillMaxWidth().testTag("home_mood_extensions")) {
                    items(picks, key = { "mx_" + it.key }) { item -> dev.asfakul.yumeiro.ui.feed.FeedSlot("mood_row") { PosterCard(item, onClick = { onOpenTitle(item) }, width = 96.dp, showSource = true) } }
                }
            }
        }
    }
}

/** Group W (B12): moods loaded this session (key: mood and shuffle seed), so Home does not reload them. */
internal object MoodMemory {
    val songs = java.util.concurrent.ConcurrentHashMap<String, List<YtItem>>()
    val videos = java.util.concurrent.ConcurrentHashMap<String, List<YtItem>>()
}

/** Group W (B12): a row of [YtCard] placeholders with the cards' exact size. */
@Composable
internal fun YtRowSkeleton(square: Boolean) {
    val width = if (square) 120.dp else 200.dp
    LazyRow(horizontalArrangement = Arrangement.spacedBy(RowGap), userScrollEnabled = false, modifier = Modifier.fillMaxWidth().testTag(if (square) "home_mood_songs_skeleton" else "home_mood_videos_skeleton")) {
        items(4) {
            Column(Modifier.width(width).padding(bottom = 10.dp)) {
                Box(Modifier.fillMaxWidth().aspectRatio(if (square) 1f else 16f / 9f).shimmer(yuRound(14)))
                Spacer(Modifier.height(6.dp))
                Box {
                    Text(SpacerLine, style = MaterialTheme.typography.titleSmall, minLines = 2, maxLines = 2, color = Color.Transparent)
                    Column(Modifier.matchParentSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(Modifier.fillMaxWidth(0.9f).height(12.dp).shimmer(yuRound(6)))
                        Box(Modifier.fillMaxWidth(0.5f).height(12.dp).shimmer(yuRound(6)))
                    }
                }
                Text(SpacerLine, style = MaterialTheme.typography.bodySmall, maxLines = 1, color = Color.Transparent)
            }
        }
    }
}

@Composable
private fun HintRow(icon: ImageVector, title: String, text: String, action: String, onClick: () -> Unit, tag: String) {
    val p = LocalMtPalette.current
    Row(
        Modifier.fillMaxWidth().clip(yuRound(18)).background(tileFill())
            .clickable(role = Role.Button, onClick = onClick).testTag(tag).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(p.accent.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = p.accent, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = p.textPrimary)
            Text(text, style = MaterialTheme.typography.bodySmall, color = p.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Text(action, color = p.accent, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
    }
}

// ---- Yumix random -----------------------------------------------------------------------------

@Composable
private fun RandomGroupHeader(api: String, onSeeAll: (() -> Unit)?) {
    val p = LocalMtPalette.current
    Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 10.dp).testTag("home_random_group"), verticalAlignment = Alignment.CenterVertically) {
        // R28 item 22: the extension's logo, else the provider's, else its first letter.
        dev.asfakul.yumeiro.ui.screens.online.ExtensionLogo(api, 26.dp)
        Spacer(Modifier.width(10.dp))
        Text(api, style = MaterialTheme.typography.titleSmall, color = p.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (onSeeAll != null) Text(
            stringResource(R.string.more), color = p.accent, fontWeight = FontWeight.Bold, fontSize = 12.sp,
            modifier = Modifier.clip(RoundedCornerShape(50)).clickable(role = Role.Button, onClickLabel = tr(R.string.more_from, "More from %1\$s", api), onClick = onSeeAll).padding(horizontal = 10.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun MoreButton(label: String, onClick: () -> Unit) {
    val p = LocalMtPalette.current
    Box(
        Modifier.fillMaxWidth().height(48.dp).clip(yuRound(24))
            .border(1.dp, p.textPrimary.copy(alpha = 0.12f), yuRound(24))
            .clickable(role = Role.Button, onClick = onClick).testTag("home_random_more"),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = p.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
}

@Composable
private fun EndNote(text: String) {
    val p = LocalMtPalette.current
    Text(text, style = MaterialTheme.typography.bodySmall, color = p.textTertiary, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
}

// ---- Cards ----------------------------------------------------------------------------------

private fun formatMs(ms: Long): String {
    if (ms <= 0) return "—"
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

/** A 120dp square card (songs, device videos, most-played videos). */
@Composable
private fun SquareCard(
    title: String, subtitle: String, tag: String, video: Boolean = false, highlight: Boolean = false,
    onClick: () -> Unit, art: @Composable BoxScope.() -> Unit,
) {
    val p = LocalMtPalette.current
    Column(Modifier.width(120.dp).yuEntrance("sq_$tag").clip(yuRound(14)).clickable(onClick = onClick).testTag(tag).padding(bottom = 10.dp)) {
        Box(Modifier.size(120.dp).clip(yuRound(14)).background(p.textPrimary.copy(alpha = 0.06f))) {
            art()
            Box(
                Modifier.align(Alignment.BottomStart).padding(6.dp).size(22.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center,
            ) { Icon(if (video) Icons.Default.PlayArrow else Icons.Default.MusicNote, if (video) tr(R.string.video, "Video") else tr(R.string.song, "Song"), tint = Color.White, modifier = Modifier.size(14.dp)) }
        }
        Spacer(Modifier.height(6.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, color = if (highlight) p.accent else p.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = p.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun YtCard(item: YtItem, square: Boolean, onClick: () -> Unit) {
    val p = LocalMtPalette.current
    val width = if (square) 120.dp else 200.dp
    val pressSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Column(Modifier.width(width).yuEntrance("yt_" + item.id).yuPressScale(pressSource).clip(yuRound(14)).clickable(interactionSource = pressSource, indication = androidx.compose.material3.ripple(), onClick = onClick).testTag("home_feed_yt_${item.id}").feedCard("home", item.id).padding(bottom = 10.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(if (square) 1f else 16f / 9f).clip(yuRound(14)).background(p.textPrimary.copy(alpha = 0.06f))) {
            TrackArtwork(artUri = null, key = item.id, size = 400.dp, cornerRadius = 0.dp, icon = if (square) Icons.Default.MusicNote else Icons.Default.SmartDisplay, modifier = Modifier.fillMaxSize())
            AsyncImage(model = item.thumbnail, contentDescription = item.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            if (!square && item.durationSec > 0) Text(
                formatMs(item.durationSec * 1000), color = Color.White, fontSize = 10.sp,
                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(yuRound(6)).background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 5.dp, vertical = 1.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        // Group W (B12): always two title lines and the channel line, so every card in a row is the same height.
        Text(item.title, style = MaterialTheme.typography.titleSmall, color = p.textPrimary, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(item.channel.ifEmpty { " " }, style = MaterialTheme.typography.bodySmall, color = p.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Kept public for other callers: a plain section header with an optional "See all". */
@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, onSeeAll: (() -> Unit)? = null) {
    YuSection(androidx.compose.runtime.remember(title) { dev.asfakul.yumeiro.ui.components.Kana.forTitle(title) }, title, title, modifier, action = if (onSeeAll != null) tr(R.string.see_all, "See all") else null, onAction = onSeeAll)
}

/** Kept for callers/tests that referenced the old Home helpers. */
@Composable
fun rememberGreeting(): String = dev.asfakul.yumeiro.ui.components.greetingForNow()

/** A blank line that keeps a placeholder's text height (not shown, nothing to translate). */
private const val SpacerLine = " "
