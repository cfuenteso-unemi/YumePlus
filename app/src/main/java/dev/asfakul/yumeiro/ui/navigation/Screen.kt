/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.navigation

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.ui.graphics.vector.ImageVector

sealed class Screen(val route: String) {
    data object Home : Screen("home")
    data object Music : Screen("music")
    data object Videos : Screen("videos")
    data object Stream : Screen("stream")
    data object WebSites : Screen("websites")
    /** F-02 split: saved public Telegram channels on their own page. */
    data object Telegram : Screen("telegram")
    /** R28 item 23: public subreddit feeds. */
    data object Reddit : Screen("reddit")
    /** B15: Live TV → Tools → Sports (live scores and fixtures). */
    data object Sports : Screen("stream/sports")
    data object Library : Screen("library")
    data object Settings : Screen("settings")
    data object Equalizer : Screen("equalizer")
    /** r50 item 41: Music → Music server (lossless, the user's Subsonic-compatible server). */
    data object MusicServer : Screen("music/server")
    /** One stream playlist on its own page; slug = playlist id or "opened" for an unsaved list. */
    data object PlaylistDetail : Screen("stream/playlist/{slug}") {
        const val ARG = "slug"
        fun route(slug: String): String = "stream/playlist/" + android.net.Uri.encode(slug)
    }
    data object Market : Screen("stream/market")
    /** Videos → Online. */
    data object OnlineSearch : Screen("videos/online/search")
    /** Global search across manga, video and novel sources. */
    data object Explore : Screen("explore")
    data object Anime : Screen("explore/anime")
    data object Streaming : Screen("explore/streaming")
    data object More : Screen("more")
    data object OnlineTitle : Screen("videos/online/title?api={api}&url={url}") {
        const val ARG_API = "api"
        const val ARG_URL = "url"
        fun route(api: String, url: String): String =
            "videos/online/title?api=" + android.net.Uri.encode(api) + "&url=" + android.net.Uri.encode(url)
    }
    /** "See all" for one row of an extension's home page. */
    data object OnlineRow : Screen("videos/online/row?api={api}&title={title}&name={name}&data={data}") {
        const val ARG_API = "api"
        const val ARG_TITLE = "title"
        const val ARG_NAME = "name"
        const val ARG_DATA = "data"
        fun route(api: String, title: String, name: String, data: String): String =
            "videos/online/row?api=" + android.net.Uri.encode(api) + "&title=" + android.net.Uri.encode(title) +
                "&name=" + android.net.Uri.encode(name) + "&data=" + android.net.Uri.encode(data)
    }
    /** "See all" for Continue watching. */
    data object OnlineHistory : Screen("videos/online/history")
    /** Group W (B1): "Find something": catalog results with filters (the filter travels as [DiscoverFilter.encode]). */
    data object OnlineDiscover : Screen("videos/online/discover?f={f}") {
        const val ARG_F = "f"
        fun route(f: dev.asfakul.yumeiro.sources.hub.DiscoverFilter = dev.asfakul.yumeiro.sources.hub.DiscoverFilter()): String =
            "videos/online/discover?f=" + android.net.Uri.encode(f.encode())
    }
    /** Group W (B2): every genre and theme, searchable, by kind. */
    data object OnlineGenres : Screen("videos/online/genres?k={k}") {
        const val ARG_K = "k"
        fun route(kind: dev.asfakul.yumeiro.sources.hub.GenreCatalog.Kind = dev.asfakul.yumeiro.sources.hub.GenreCatalog.Kind.ALL): String =
            "videos/online/genres?k=" + kind.name.lowercase()
    }
    /** Group W (B3): every streaming service in the chosen country. */
    data object OnlineServices : Screen("videos/online/services")
    /** F-08: release calendar. */
    data object OnlineUpcoming : Screen("videos/online/upcoming")
    /** F-17: profile statistics. */
    data object Stats : Screen("library/stats")
    /** My List, downloads and watch history for videos. */
    data object OnlineLibrary : Screen("videos/library")
    /** Offline downloads: Permanent / Offline groups, settings and tips. */
    data object Downloads : Screen("videos/downloads")
    /** #62: a downloaded title's offline page (details saved on the phone, its downloaded episodes). */
    data object DownloadedTitle : Screen("videos/downloads/title?a={a}&u={u}&t={t}") {
        fun route(api: String, url: String, title: String): String =
            "videos/downloads/title?a=" + android.net.Uri.encode(api) + "&u=" + android.net.Uri.encode(url) + "&t=" + android.net.Uri.encode(title)
    }
    /** Issue #91: the local library's titles ("My titles"). */
    data object LocalTitles : Screen("videos/local")
    /** Issue #91: one local title's page. */
    data object LocalTitle : Screen("videos/local/title?id={id}") {
        fun route(id: String): String = "videos/local/title?id=" + android.net.Uri.encode(id)
    }
    /** Saved manga and continue reading (was Library's "Reading" tab). */
    data object ReadingLibrary : Screen("library/reading")
    data object MangaLibrary : Screen("library/manga")
    data object NovelLibrary : Screen("library/novels")
    data object Extensions : Screen("videos/online/extensions")
    data object ExtensionMarket : Screen("videos/online/market")
    /** Aniyomi / Mihon / Stremio / JavaScript / home servers. */
    data object SourcesHub : Screen("sources?tab={tab}") {
        const val ARG = "tab"
        /** GROUP D: -1 = the Source overview; 0 Aniyomi, 1 Mihon, 2 Stremio, 3 JavaScript, 4 Home servers, 5 Script repos. */
        fun route(tab: Int = -1): String = "sources?tab=$tab"
    }
    /** forkbycarl: new chapters and episodes of what the person follows. */
    data object News : Screen("fork/news")
    /** forkbycarl: titles the library update could not check, grouped by error. */
    data object UpdateErrors : Screen("fork/update-errors")
    data object Manga : Screen("manga")
    data object MangaTitle : Screen("manga/title?p={p}&u={u}&t={t}&i={i}") {
        fun route(provider: String, url: String, title: String, cover: String? = null): String =
            "manga/title?p=" + android.net.Uri.encode(provider) + "&u=" + android.net.Uri.encode(url) + "&t=" + android.net.Uri.encode(title) +
                "&i=" + android.net.Uri.encode(cover.orEmpty())
    }
    data object MangaReader : Screen("manga/read?p={p}&u={u}&t={t}&c={c}&n={n}") {
        fun route(provider: String, url: String, title: String, chapter: String, name: String): String =
            "manga/read?p=" + android.net.Uri.encode(provider) + "&u=" + android.net.Uri.encode(url) + "&t=" + android.net.Uri.encode(title) +
                "&c=" + android.net.Uri.encode(chapter) + "&n=" + android.net.Uri.encode(name)
    }
    /** NOVEL-1 (item 26): web novels from LNReader plugins. */
    data object Novels : Screen("novels")
    data object NovelSources : Screen("novels/sources")
    data object NovelTitle : Screen("novels/title?p={p}&u={u}&t={t}&i={i}") {
        fun route(plugin: String, path: String, name: String, cover: String? = null): String =
            "novels/title?p=" + android.net.Uri.encode(plugin) + "&u=" + android.net.Uri.encode(path) + "&t=" + android.net.Uri.encode(name) +
                "&i=" + android.net.Uri.encode(cover.orEmpty())
    }
    data object NovelReader : Screen("novels/read?p={p}&u={u}&t={t}&c={c}") {
        fun route(plugin: String, path: String, name: String, chapter: String): String =
            "novels/read?p=" + android.net.Uri.encode(plugin) + "&u=" + android.net.Uri.encode(path) + "&t=" + android.net.Uri.encode(name) +
                "&c=" + android.net.Uri.encode(chapter)
    }
    data object Privacy : Screen("settings/privacy")
    data object Tracking : Screen("settings/tracking")
    /** r33 item 23: the signed-in trackers' own lists, opened from Library › Tools. */
    data object TrackedLists : Screen("library/tracking")
    data object AiSettings : Screen("settings/ai")
    /** r53 item 27: YTG Cloud (files, insights, settings). */
    data object Cloud : Screen("cloud")
    /** 22-Dec item 19: Audio Stories (general and gated 18+ story providers). */
    data object AudioStories : Screen("audio_stories")
    data object Shorts : Screen("shorts")
    /** R28 item 31: the person's instructions, translation style, glossary and notes for Yumeiro AI. */
    data object AiPersonal : Screen("settings/ai/personal")
    /** B21: the assistant space; [ARG] = a MediaCategory code or empty (everything). */
    data object Assistant : Screen("assistant?cat={cat}") {
        const val ARG = "cat"
        fun route(cat: String? = null): String = "assistant?cat=${cat.orEmpty()}"
    }
    data object YouTubeAccount : Screen("settings/youtube")
    data object Backup : Screen("settings/backup")
    data object WatchTogether : Screen("watch/together")
    data object SourceHealth : Screen("sources/health")
}

data class BottomNavItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

/**
 * r31 §4: the pager tabs, in bar order. Reading, Explore and Settings (built-in links, see
 * [NavPrefs.FIXED]) sit beside them. The first is the Yumix slot: it holds the Yumix
 * feed and, when opened from Space, YouTube, Gallery or Live TV in the same place.
 */
val bottomNavItems = listOf(
    BottomNavItem(
        route = Screen.Videos.route,
        label = tr(R.string.yumix, "Yumix"),
        selectedIcon = dev.asfakul.yumeiro.ui.components.YumixLogo.Filled,
        unselectedIcon = dev.asfakul.yumeiro.ui.components.YumixLogo.Icon,
        testTag = "nav_tab_yumix"
    ),
    BottomNavItem(
        route = Screen.Music.route,
        label = tr(R.string.music, "Music"),
        selectedIcon = dev.asfakul.yumeiro.ui.icons.HugeIcons.MusicNote03Duo,
        unselectedIcon = dev.asfakul.yumeiro.ui.icons.HugeIcons.MusicNote03,
        testTag = "nav_tab_music"
    ),
    BottomNavItem(
        route = Screen.Library.route,
        label = tr(R.string.library, "Library"),
        selectedIcon = dev.asfakul.yumeiro.ui.icons.HugeIcons.LibraryDuo,
        unselectedIcon = dev.asfakul.yumeiro.ui.icons.HugeIcons.Library,
        testTag = "nav_tab_library"
    )
)
