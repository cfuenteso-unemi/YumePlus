/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.navigation

import androidx.compose.material.icons.filled.Error as ErrorIconSel
import androidx.compose.material.icons.outlined.ErrorOutline as ErrorIconUnsel
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import android.content.Context
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.outlined.Cloud as OutlinedCloud
import androidx.compose.material.icons.outlined.Headphones as OutlinedHeadphones
import androidx.compose.material.icons.outlined.DownloadForOffline as OutlinedDownloadForOffline
import androidx.compose.material.icons.filled.DownloadForOffline
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Settings → Navigation bar.
 *
 * r31 §4 (owner): the built-in links include Yumix, Music, Reading, Library, Explore and Settings.
 * Yumix, Music and Library are pager tabs; the other links open their own pages. The person can
 * add custom links and reorder or hide any built-in link.
 *
 * r34 item 16 (owner): Yumix (first) and Settings (last) stay fixed. Music, Reading and Library are editable: they
 * move anywhere between the two (among the custom links too) and can be taken off the bar and put back.
 *
 * r36 B10 (#62-10, owner: "do not force fixed pins"): nothing is locked any more. Every link, Yumix and Settings
 * included, moves anywhere and can be taken off the bar; at least [MIN_BAR] stays. Settings off the bar is still one
 * tap away (a gear in the top bar on phones, the rail's own Settings on TV). r36 N2 (#74): each profile keeps its own bar.
 */
object NavPrefs {
    const val SHORTCUT_PREFIX = "shortcut:"
    private const val EXPLORE_ROUTE = SHORTCUT_PREFIX + "explore"
    /** Up to six custom links after the built-in destinations (the bar scrolls sideways). */
    const val MAX_SHORTCUTS = 6
    /** Built-in destinations, in their initial bar order. */
    val FIXED: List<String> = listOf(
        Screen.Videos.route, Screen.Music.route, SHORTCUT_PREFIX + "reading", Screen.Library.route, EXPLORE_ROUTE, SHORTCUT_PREFIX + "settings",
    )
    /** r36 B10: no link is locked (kept for callers; always empty). */
    val LOCKED: List<String> = emptyList()
    /** r36 B10: every built-in link may move or come off the bar. */
    val EDITABLE: List<String> = FIXED
    /** r36 B10: the bar never goes empty. */
    const val MIN_BAR = 1
    private val SETTINGS = SHORTCUT_PREFIX + "settings"
    const val MIN_ITEMS = 6
    const val MAX_ITEMS = MIN_ITEMS + MAX_SHORTCUTS

    /** A shortcut the user can pin to the bar; tapping it opens that page. */
    enum class Shortcut(val id: String, val label: String, val detail: String, val item: BottomNavItem, val newer: Boolean = false) {
        MANGA("manga", tr(R.string.manga, "Manga"), tr(R.string.your_reading_list_and_manga_sources, "Your reading list and manga sources"), nav("manga", tr(R.string.manga, "Manga"), dev.asfakul.yumeiro.ui.icons.HugeIcons.Book02Duo, dev.asfakul.yumeiro.ui.icons.HugeIcons.Book02)),
        NOVELS("novels", tr(R.string.novels, "Novels"), tr(R.string.web_novels_from_lnreader_sources, "Web novels from LNReader sources"), nav("novels", tr(R.string.novels, "Novels"), dev.asfakul.yumeiro.ui.icons.HugeIcons.BookOpen02Duo, dev.asfakul.yumeiro.ui.icons.HugeIcons.BookOpen02)),
        MANGA_LIBRARY("manga_library", tr(R.string.manga, "Manga"), tr(R.string.library, "Library"), nav("manga_library", tr(R.string.manga, "Manga"), dev.asfakul.yumeiro.ui.icons.HugeIcons.Book02Duo, dev.asfakul.yumeiro.ui.icons.HugeIcons.Book02)),
        NOVEL_LIBRARY("novel_library", tr(R.string.novels, "Novels"), tr(R.string.library, "Library"), nav("novel_library", tr(R.string.novels, "Novels"), dev.asfakul.yumeiro.ui.icons.HugeIcons.BookOpen02Duo, dev.asfakul.yumeiro.ui.icons.HugeIcons.BookOpen02)),
        LIVE("live", tr(R.string.live_tv, "Live TV"), tr(R.string.channels_and_your_playlists, "Channels and your playlists"), nav("live", tr(R.string.sports_live, "Live"), dev.asfakul.yumeiro.ui.icons.HugeIcons.Tv01Duo, dev.asfakul.yumeiro.ui.icons.HugeIcons.Tv01)),
        // r39 item 37: Downloads is no longer a bar link; downloaded titles stand in Library / Reading. A saved "downloads" is dropped.
        EXTENSIONS("extensions", tr(R.string.extensions, "Extensions"), tr(R.string.install_and_manage_extensions, "Install and manage extensions"), nav("extensions", tr(R.string.exts, "Exts"), dev.asfakul.yumeiro.ui.icons.HugeIcons.PuzzleDuo, dev.asfakul.yumeiro.ui.icons.HugeIcons.Puzzle)),
        SOURCES("sources", tr(R.string.as_sources, "Sources"), tr(R.string.repositories_health_and_sites, "Repositories, health and sites"), nav("sources", tr(R.string.as_sources, "Sources"), dev.asfakul.yumeiro.ui.icons.HugeIcons.HierarchyDuo, dev.asfakul.yumeiro.ui.icons.HugeIcons.Hierarchy)),
        YOUTUBE("youtube", tr(R.string.youtube, "YouTube"), tr(R.string.videos_from_youtube, "Videos from YouTube"), nav("youtube", tr(R.string.youtube, "YouTube"), dev.asfakul.yumeiro.ui.icons.HugeIcons.YoutubeDuo, dev.asfakul.yumeiro.ui.icons.HugeIcons.Youtube)),
        SEARCH("search", tr(R.string.search, "Search"), tr(R.string.search_every_extension_at_once, "Search every extension at once"), nav("search", tr(R.string.search, "Search"), dev.asfakul.yumeiro.ui.icons.HugeIcons.Search01Duo, dev.asfakul.yumeiro.ui.icons.HugeIcons.Search01)),
        ANIME("anime", "Anime", "Fuentes y catálogos de anime", nav("anime", "Anime", dev.asfakul.yumeiro.ui.icons.HugeIcons.Tv01Duo, dev.asfakul.yumeiro.ui.icons.HugeIcons.Tv01)),
        STREAMING("streaming", "Streaming", "Fuentes y catálogos de series y películas", nav("streaming", "Streaming", dev.asfakul.yumeiro.ui.icons.HugeIcons.Globe02Duo, dev.asfakul.yumeiro.ui.icons.HugeIcons.Globe02)),
        MORE("more", "Más", "Descargas, historial y ajustes", nav("more", "Más", dev.asfakul.yumeiro.ui.icons.HugeIcons.Settings01Duo, dev.asfakul.yumeiro.ui.icons.HugeIcons.Settings01)),
        EXPLORE("explore", tr(R.string.explore, "Explore"), "Search manga, anime and novel sources", nav("explore", tr(R.string.explore, "Explore"), dev.asfakul.yumeiro.ui.icons.HugeIcons.Search01Duo, dev.asfakul.yumeiro.ui.icons.HugeIcons.Search01)),
        WEBSITES("websites", tr(R.string.websites, "Websites"), tr(R.string.play_videos_from_sites_you_saved, "Play videos from sites you saved"), nav("websites", tr(R.string.sites, "Sites"), dev.asfakul.yumeiro.ui.icons.HugeIcons.Globe02Duo, dev.asfakul.yumeiro.ui.icons.HugeIcons.Globe02)),
        TELEGRAM("telegram", tr(R.string.telegram, "Telegram"), tr(R.string.videos_from_public_telegram_channels, "Videos from public Telegram channels"), nav("telegram", tr(R.string.telegram, "Telegram"), dev.asfakul.yumeiro.ui.icons.HugeIcons.TelegramDuo, dev.asfakul.yumeiro.ui.icons.HugeIcons.Telegram)),
        // R28 item 23: public subreddit feeds (clips play with their sound).
        REDDIT("reddit", tr(R.string.reddit, "Reddit"), tr(R.string.public_subreddit_feeds, "Public subreddit feeds"), nav("reddit", tr(R.string.reddit, "Reddit"), dev.asfakul.yumeiro.ui.icons.HugeIcons.RedditDuo, dev.asfakul.yumeiro.ui.icons.HugeIcons.Reddit)),
        // B15: live scores and fixtures (Live TV → Tools → Sports), pinnable like the other tools.
        SPORTS("sports", tr(R.string.sports_title, "Sports"), tr(R.string.sports_shortcut_detail, "Live scores and fixtures"), nav("sports", tr(R.string.sports_title, "Sports"), dev.asfakul.yumeiro.ui.icons.HugeIcons.FootballDuo, dev.asfakul.yumeiro.ui.icons.HugeIcons.Football)),
        YUMIX("yumix", tr(R.string.yumix, "Yumix"), tr(R.string.anime_movies_and_shows_from_your, "Anime, movies and shows from your extensions"), nav("yumix", tr(R.string.yumix, "Yumix"), dev.asfakul.yumeiro.ui.components.YumixLogo.Filled, dev.asfakul.yumeiro.ui.components.YumixLogo.Icon)),
        YTMUSIC("ytmusic", tr(R.string.youtube_music, "YouTube Music"), tr(R.string.songs_albums_and_artists_online, "Songs, albums and artists online"), nav("ytmusic", tr(R.string.yt_music, "YT Music"), dev.asfakul.yumeiro.ui.icons.HugeIcons.Album02Duo, dev.asfakul.yumeiro.ui.icons.HugeIcons.Album02)),
        MIX("mix", tr(R.string.music_mix, "Music mix"), tr(R.string.your_songs_and_youtube_music_woven, "Your songs and YouTube Music woven together"), nav("mix", tr(R.string.mix, "Mix"), dev.asfakul.yumeiro.ui.icons.HugeIcons.ShuffleDuo, dev.asfakul.yumeiro.ui.icons.HugeIcons.Shuffle)),
        DEVICE_VIDEOS("device_videos", tr(R.string.gallery, "Gallery"), tr(R.string.videos_and_folders_on_this_phone, "Videos and folders on this phone"), nav("device_videos", tr(R.string.gallery, "Gallery"), dev.asfakul.yumeiro.ui.icons.HugeIcons.Image01Duo, dev.asfakul.yumeiro.ui.icons.HugeIcons.Image01)),
        // r31 §5: device audio (songs and recordings on this phone), the Music page in its device mode.
        AUDIO("audio", tr(R.string.audio, "Audio"), tr(R.string.audio_tool_detail, "Songs and recordings on this phone"), nav("audio", tr(R.string.audio, "Audio"), dev.asfakul.yumeiro.ui.icons.HugeIcons.MusicNote01Duo, dev.asfakul.yumeiro.ui.icons.HugeIcons.MusicNote01)),
        // r37 item 6: My List is no longer a bar link (Library and Reading hold the lists); a saved "mylist" is dropped.
        HISTORY("history", tr(R.string.history, "History"), tr(R.string.continue_what_you_were_watching, "Continue what you were watching"), nav("history", tr(R.string.history, "History"), dev.asfakul.yumeiro.ui.icons.HugeIcons.Clock01Duo, dev.asfakul.yumeiro.ui.icons.HugeIcons.Clock01)),
        MARKET("market", tr(R.string.extension_market, "Extension market"), tr(R.string.find_and_install_new_extensions, "Find and install new extensions"), nav("market", tr(R.string.market, "Market"), dev.asfakul.yumeiro.ui.icons.HugeIcons.Store01Duo, dev.asfakul.yumeiro.ui.icons.HugeIcons.Store01)),
        HEALTH("health", tr(R.string.source_health, "Source health"), tr(R.string.which_sources_work_right_now, "Which sources work right now"), nav("health", tr(R.string.health, "Health"), dev.asfakul.yumeiro.ui.icons.HugeIcons.Pulse01Duo, dev.asfakul.yumeiro.ui.icons.HugeIcons.Pulse01)),
        EQUALIZER("equalizer", tr(R.string.equalizer, "Equalizer"), tr(R.string.sound_presets_and_bands, "Sound presets and bands"), nav("equalizer", "EQ", dev.asfakul.yumeiro.ui.icons.HugeIcons.SlidersHorizontalDuo, dev.asfakul.yumeiro.ui.icons.HugeIcons.SlidersHorizontal)),
        WATCH_TOGETHER("watch_together", tr(R.string.watch_together, "Watch together"), tr(R.string.watch_in_sync_with_friends, "Watch in sync with friends"), nav("watch_together", tr(R.string.together, "Together"), dev.asfakul.yumeiro.ui.icons.HugeIcons.UserGroupDuo, dev.asfakul.yumeiro.ui.icons.HugeIcons.UserGroup)),
        INBOX("inbox", tr(R.string.inbox, "Inbox"), tr(R.string.news_and_messages_from_yumeiro, "News and messages from YumePlus"), nav("inbox", tr(R.string.inbox, "Inbox"), dev.asfakul.yumeiro.ui.icons.HugeIcons.InboxDuo, dev.asfakul.yumeiro.ui.icons.HugeIcons.Inbox)),
        SETTINGS("settings", tr(R.string.settings, "Settings"), tr(R.string.every_option_in_one_place, "Every option in one place"), nav("settings", tr(R.string.settings, "Settings"), dev.asfakul.yumeiro.ui.icons.HugeIcons.Settings01Duo, dev.asfakul.yumeiro.ui.icons.HugeIcons.Settings01)),
        // OL-10 (owner): the newer pages can be pinned too (shown only with NAV_MORE_DESTINATIONS).
        PROFILES("profiles", tr(R.string.profiles, "Profiles"), tr(R.string.whos_watching_pin_18_per_person, "Who's watching, PIN, 18+ per person"), nav("profiles", tr(R.string.profiles, "Profiles"), dev.asfakul.yumeiro.ui.icons.HugeIcons.UserCircleDuo, dev.asfakul.yumeiro.ui.icons.HugeIcons.UserCircle), newer = true),
        STATS("stats", tr(R.string.your_statistics, "Your statistics"), tr(R.string.streaks_totals_and_the_activity_map, "Streaks, totals and the activity map"), nav("stats", tr(R.string.stats, "Stats"), dev.asfakul.yumeiro.ui.icons.HugeIcons.Analytics01Duo, dev.asfakul.yumeiro.ui.icons.HugeIcons.Analytics01), newer = true),
        UPCOMING("upcoming", tr(R.string.airing_soon, "Airing soon"), tr(R.string.new_episodes_of_what_you_follow, "New episodes of what you follow"), nav("upcoming", tr(R.string.bs9_s_airing, "Airing"), dev.asfakul.yumeiro.ui.icons.HugeIcons.Calendar03Duo, dev.asfakul.yumeiro.ui.icons.HugeIcons.Calendar03), newer = true),
        READING("reading", tr(R.string.reading, "Reading"), tr(R.string.manga_and_books_you_read, "Manga and books you read"), nav("reading", tr(R.string.reading, "Reading"), dev.asfakul.yumeiro.ui.icons.HugeIcons.BookOpen01Duo, dev.asfakul.yumeiro.ui.icons.HugeIcons.BookOpen01)),
        // B21: the assistant space, pinnable to the bar (phone) or the rail (TV).
        ASSISTANT("assistant", tr(R.string.yumeiro_ai, "YumePlus AI"), tr(R.string.ask_for_what_to_watch_or, "Ask for what to watch or read next"), nav("assistant", "AI", dev.asfakul.yumeiro.ui.icons.HugeIcons.AiMagicDuo, dev.asfakul.yumeiro.ui.icons.HugeIcons.AiMagic)),
        TRACKING("tracking", tr(R.string.tracking, "Tracking"), tr(R.string.anilist_and_myanimelist_sync, "AniList and MyAnimeList sync"), nav("tracking", tr(R.string.tracking, "Tracking"), dev.asfakul.yumeiro.ui.icons.HugeIcons.Target02Duo, dev.asfakul.yumeiro.ui.icons.HugeIcons.Target02), newer = true),
        // H-12 (owner item 12): straight to "Play link" (URL, M3U8, MPD, RTSP, magnet), the Network Stream page.
        NETWORK_STREAM("network_stream", tr(R.string.network_stream, "Network stream"), tr(R.string.play_a_link_url_m3u8_dash, "Play a link: URL, M3U8, DASH, RTSP or magnet"), nav("network_stream", tr(R.string.stream, "Stream"), dev.asfakul.yumeiro.ui.icons.HugeIcons.Link01Duo, dev.asfakul.yumeiro.ui.icons.HugeIcons.Link01)),
        // forkbycarl: new chapters and episodes.
        NEWS("news", "Actualizaciones", "Capítulos y episodios nuevos de lo que sigues", nav("news", "Actualizaciones", dev.asfakul.yumeiro.ui.icons.HugeIcons.Notification01Duo, dev.asfakul.yumeiro.ui.icons.HugeIcons.Notification01)),
        // forkbycarl: titles the update could not check, grouped by error (like Mihon's "Update errors").
        UPDATE_ERRORS("update_errors", "Errores de actualización", "Títulos que no se pudieron revisar y por qué", nav("update_errors", "Errores", androidx.compose.material.icons.Icons.Filled.ErrorIconSel, androidx.compose.material.icons.Icons.Outlined.ErrorIconUnsel)),
        // r53 (owner, 17 Dec 02:37): YTG Cloud, in Yumeiro Space by default and removable like every tool.
        // 22-Dec item 19: Audio Stories, in Yumeiro Space by default.
        AUDIO_STORIES("audio_stories", tr(R.string.r71_audio_stories, "Audio stories"), tr(R.string.r71_audio_stories_detail, "Audiobooks, narrated stories and radio dramas"), nav("audio_stories", tr(R.string.r71_stories_short, "Stories"), androidx.compose.material.icons.Icons.Filled.Headphones, androidx.compose.material.icons.Icons.Outlined.OutlinedHeadphones)),
        // 22-Dec item 23: the Offline gallery (every download and the phone's own videos and music), in Yumeiro Space.
        OFFLINE("offline", tr(R.string.r71_offline_gallery, "Offline gallery"), tr(R.string.r71_offline_gallery_detail, "Downloaded movies, series, videos and songs"), nav("offline", tr(R.string.offline, "Offline"), androidx.compose.material.icons.Icons.Filled.DownloadForOffline, androidx.compose.material.icons.Icons.Outlined.OutlinedDownloadForOffline)),
        // r76 Q3b / item 84: Shorts from the person's own Shorts providers (Yumeiro Space and the bar).
        SHORTS("shorts", tr(R.string.shorts_title, "Shorts"), tr(R.string.shorts_detail, "Short dramas and clips from your Shorts providers"), nav("shorts", tr(R.string.shorts_title, "Shorts"), dev.asfakul.yumeiro.ui.icons.HugeIcons.Video01Duo, dev.asfakul.yumeiro.ui.icons.HugeIcons.Video01)),
        CLOUD("cloud", tr(R.string.ytg_cloud, "YTG Cloud"), tr(R.string.ytg_cloud_summary, "Save downloads to your own Telegram and play them from there"), nav("cloud", tr(R.string.ytg_cloud, "YTG Cloud"), androidx.compose.material.icons.Icons.Filled.Cloud, androidx.compose.material.icons.Icons.Outlined.OutlinedCloud)),
        ;
        companion object {
            fun of(id: String?): Shortcut? = entries.firstOrNull { it.id == id }
            /** OL-10: what Settings -> Navigation bar offers (the newer ones only with their flags on). */
            fun offered(): List<Shortcut> = entries.filter { s ->
                isCustom(s) && (!s.newer || (dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.NAV_MORE_DESTINATIONS) &&
                    (s != STATS || dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.PROFILE_STATS))))
            }
        }
    }

    data class Config(
        /** The pager tabs on the bar, in bar order (Yumix first). */
        val tabs: List<String> = DEFAULT_TABS,
        /** Custom links the person added (never one of the built-in destinations). */
        val shortcuts: List<Shortcut> = emptyList(),
        /** r34 item 16: order of everything between Yumix and Settings (editable built-ins and custom links). */
        val order: List<String> = emptyList(),
        /** r34 item 16: editable built-ins taken off the bar. */
        val hidden: Set<String> = emptySet(),
    ) {
        val size get() = routes.size
        val pinnedIds: Set<String> get() = routes.mapNotNull { route ->
            route.takeIf { it.startsWith(SHORTCUT_PREFIX) }?.removePrefix(SHORTCUT_PREFIX)
        }.toSet()
        /** Bar routes in bar order: Yumix, the middle in the person's order, Settings. */
        val routes: List<String> get() {
            val custom = shortcuts.map { SHORTCUT_PREFIX + it.id }
            val middle = EDITABLE.filter { it !in hidden } + custom
            // r34 orders list every built-in on the bar; an older one (custom links only, maybe a stray tab) keeps the
            // built-ins in their places ahead of the custom links.
            val shownBuiltIns = EDITABLE.filter { it !in hidden }
            // r36 B10: an order saved before r36 never held Yumix (r36 saves it unless Yumix is off the bar); such a
            // bar keeps the old places, Yumix first and Settings last.
            val yumix = Screen.Videos.route
            val o = if (order.isNotEmpty() && yumix !in order && yumix !in hidden) listOf(yumix) + (order - SETTINGS) + SETTINGS else order
            val ord = if (shownBuiltIns.all { it in o }) o
                else (shownBuiltIns - SETTINGS) + o.filter { it !in EDITABLE } + shownBuiltIns.filter { it == SETTINGS }
            return (ord.filter { it in middle } + middle).distinct()
        }
    }

    private val DEFAULT_TABS = bottomNavItems.map { it.route }
    /** Shortcuts that are already built-in destinations or duplicate the Yumix slot. */
    private val NOT_CUSTOM = setOf("explore", "reading", "settings", "yumix")
    private const val PREFS = "yu_nav"
    /** r36 N2: the open profile's bar (the default profile keeps "yu_nav"; a new profile starts from it). */
    private fun prefs(context: Context): android.content.SharedPreferences {
        val name = runCatching { dev.asfakul.yumeiro.profiles.Profiles.prefsName(context, PREFS) }.getOrDefault(PREFS)
        val own = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        if (name == PREFS || own.contains("order") || own.contains("hidden") || own.contains("shortcuts")) return own
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }
    private fun ownPrefs(context: Context) = context.getSharedPreferences(
        runCatching { dev.asfakul.yumeiro.profiles.Profiles.prefsName(context, PREFS) }.getOrDefault(PREFS), Context.MODE_PRIVATE)

    private fun includeExplore(order: List<String>): List<String> {
        if (order.isEmpty() || EXPLORE_ROUTE in order) return order
        val settingsIndex = order.indexOf(SETTINGS)
        return if (settingsIndex >= 0) order.toMutableList().apply { add(settingsIndex, EXPLORE_ROUTE) } else order + EXPLORE_ROUTE
    }

    private val _config = MutableStateFlow(Config())
    val config: StateFlow<Config> = _config.asStateFlow()
    @Volatile private var loaded = false

    fun init(context: Context) {
        if (loaded) return
        val p = prefs(context)
        val savedOrder = p.getString("order", null)?.split(',')?.filter { it.isNotBlank() }.orEmpty()
        _config.value = sanitize(
            Config(
                shortcuts = p.getString("shortcuts", null)?.split(',')?.mapNotNull { Shortcut.of(it) }.orEmpty(),
                order = includeExplore(savedOrder),
                hidden = p.getString("hidden", null)?.split(',')?.filter { it.isNotBlank() }.orEmpty().toSet(),
            ),
        )
        loaded = true
    }

    /** Tests: forget the loaded bar so the next [init] reads the open profile's. */
    fun unloadForTests() { loaded = false; _config.value = Config() }

    /** True for a custom link the person can add to the built-in destinations. */
    fun isCustom(s: Shortcut): Boolean = s.id !in NOT_CUSTOM

    /** All three tabs, no fixed duplicates, no repeats, at most [MAX_SHORTCUTS] custom links. */
    internal fun sanitize(c: Config): Config {
        val shortcuts = c.shortcuts.filter { isCustom(it) }.distinct().take(MAX_SHORTCUTS)
        val hidden = c.hidden.filter { it in EDITABLE }.toSet()
        var probe = Config(DEFAULT_TABS, shortcuts, c.order, hidden)
        // r36 B10: never an empty bar; Yumix comes back if everything was taken off.
        if (probe.routes.size < MIN_BAR) probe = probe.copy(hidden = hidden - Screen.Videos.route)
        val tabs = probe.routes.filter { r -> DEFAULT_TABS.contains(r) }
        return Config(tabs, shortcuts, probe.routes, probe.hidden)
    }

    /**
     * Moves [route] to bar position [to]; r36 B10: any link, to any position. False for a link off the bar or a
     * position outside it.
     */
    fun move(context: Context, route: String, to: Int): Boolean {
        val c = _config.value
        val r = c.routes.toMutableList()
        val from = r.indexOf(route)
        if (from < 0 || to !in r.indices) return false
        if (from == to) return true
        r.add(to, r.removeAt(from))
        return commit(context, c.copy(order = r))
    }

    /** Where a link put back on the bar goes: before Settings when Settings is last (the familiar place), else at the end. */
    private fun withAdded(c: Config, route: String): List<String> {
        val r = c.routes
        return if (r.lastOrNull() == SETTINGS && route != SETTINGS) r.dropLast(1) + route + SETTINGS else r + route
    }

    /** Puts a built-in link (r36 B10: Yumix and Settings too) on the bar or takes it off; the last one stays. */
    fun setTab(context: Context, route: String, shown: Boolean): Boolean {
        if (route !in EDITABLE) return false
        val c = _config.value
        if (shown == (route !in c.hidden)) return true
        if (shown && c.size >= MAX_ITEMS) return false
        if (!shown && c.size <= MIN_BAR) return false
        return commit(context, if (shown) c.copy(hidden = c.hidden - route, order = withAdded(c, route)) else c.copy(hidden = c.hidden + route, order = c.routes - route))
    }

    /** True when [route] is the only link left, so it cannot come off. */
    fun isLast(c: Config, route: String): Boolean = c.routes.size <= MIN_BAR && route in c.routes

    /** Built-in destinations currently taken off the bar. */
    fun barHidden(c: Config): List<BottomNavItem> = EDITABLE.filter { it in c.hidden }.mapNotNull { r ->
        bottomNavItems.firstOrNull { it.route == r } ?: Shortcut.of(r.removePrefix(SHORTCUT_PREFIX))?.item
    }

    /** True for a built-in link that is on the bar now. */
    fun isShown(c: Config, route: String): Boolean = route in c.routes

    fun setShortcut(context: Context, shortcut: Shortcut, shown: Boolean): Boolean {
        if (!isCustom(shortcut)) return false
        val c = _config.value
        if (shown && shortcut in c.shortcuts) return true
        if (shown && c.size >= MAX_ITEMS) return false
        if (!shown && shortcut in c.shortcuts && c.size <= MIN_BAR) return false
        val next = if (shown) c.copy(shortcuts = c.shortcuts + shortcut, order = withAdded(c, SHORTCUT_PREFIX + shortcut.id))
            else c.copy(shortcuts = c.shortcuts - shortcut, order = c.routes - (SHORTCUT_PREFIX + shortcut.id))
        return commit(context, next)
    }

    fun reset(context: Context) { commit(context, Config()) }

    /** False when the change would pass the custom-link limit (the caller explains why). */
    private fun commit(context: Context, next: Config): Boolean {
        if (next.shortcuts.size > MAX_SHORTCUTS || next.size > MAX_ITEMS) return false
        val clean = sanitize(next)
        _config.value = clean
        ownPrefs(context).edit()
            .putString("shortcuts", clean.shortcuts.joinToString(",") { it.id })
            .putString("order", clean.order.joinToString(","))
            .putString("hidden", clean.hidden.joinToString(","))
            .remove("tabs")
            .apply()
        return true
    }

    /** The pager tabs on the bar, in bar order (Yumix first). Hidden ones follow as pages (see MTPlayerApp). */
    fun tabItems(c: Config): List<BottomNavItem> = c.tabs.mapNotNull { r -> bottomNavItems.firstOrNull { it.route == r } }

    /**
     * r53 item 2: the pager settled on page [at] of [pages]. A page off the bar ([tabs]) that no shortcut asked for
     * ([asked]) was reached by a swipe past the last tab (or kept after its tab was switched off): the page to go back
     * to, the last tab on the bar. Null = the page may stay. Pure.
     */
    fun hiddenPageBack(pages: List<String>, tabs: List<String>, at: Int, asked: String?): Int? {
        val route = pages.getOrNull(at)
        val stays = route == null || route in tabs || route == asked || tabs.isEmpty()
        return if (stays) null else pages.indexOfLast { it in tabs }.takeIf { it >= 0 }
    }

    /** Every built-in destination and user-pinned shortcut, in bar order. */
    fun barItems(c: Config): List<BottomNavItem> = c.routes.mapNotNull { r ->
        bottomNavItems.firstOrNull { it.route == r } ?: Shortcut.of(r.removePrefix(SHORTCUT_PREFIX))?.item
    }

    private fun nav(id: String, label: String, sel: androidx.compose.ui.graphics.vector.ImageVector, unsel: androidx.compose.ui.graphics.vector.ImageVector) =
        BottomNavItem(SHORTCUT_PREFIX + id, label, sel, unsel, if (id == "reading" || id == "settings") "nav_tab_$id" else "nav_shortcut_$id")
}
