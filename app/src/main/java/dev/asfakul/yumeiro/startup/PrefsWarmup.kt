package dev.asfakul.yumeiro.startup

import android.content.Context

/**
 * R15 audit: the first frame reads the theme, music library, equalizer and scrobbler settings on the
 * main thread. The first `getSharedPreferences` call for a file checks the disk and every read waits
 * for the XML to be parsed, which StrictMode flagged at startup (and which costs tens of milliseconds
 * on a slow eMMC phone). Opening those files on a background thread right after a staged restore has
 * been applied means the main thread later gets the cached, already-loaded instance.
 *
 * Must run after [dev.asfakul.yumeiro.backup.PendingRestore.applyIfAny]: a restore replaces these files
 * and the framework caches the instance for the life of the process.
 */
object PrefsWarmup {
    /** Files read while the first screen is drawn. */
    val FIRST_FRAME = listOf(
        "yumeiro_tv_mode",        // TvMode, read in MainActivity.onCreate (R16 stall, run 43671209244)
        "play_counts",            // PlayCounts (Home "Most played")
        "mt_appearance",          // ThemeSettings
        "mt_player_video_prefs",  // OfflineMediaRepository: favourites, hidden folders
        "mt_player_music_prefs",  // OfflineMediaRepository: favourites, playlists, history
        "mt_player_eq_prefs",     // EqualizerManager
        "scrobble",               // Scrobbler
        "online_settings",
        "online",
        "pinned_extensions",
        "extension_order", // 22-Dec item 38: ExtensionOrder.init
        "shorts_providers", // item 84: ShortsProviders.init
        "download_settings",
        "provider_overrides",
        // Second StrictMode pass (device run 43629395323):
        "mt_streams",             // StreamRepository
        "mt_updater",             // UpdatePreferences
        "yu_opening_kinds",       // OpeningKinds
        "watch_prefs",            // AudioLanguages
        "mt_subtitle_style",      // SubtitleStyleSettings
        "mt_player",              // PlayerSettings
        "yu_last_played",         // LastPlayed
        "yumeiro_listening",      // ListeningTime
        "browser_check",          // BrowserCheck cached UA
        // R16 third StrictMode pass (device run 43683520404, api36), still read on main at start:
        "yu_nav",                 // NavPrefs
        "setup_guide",            // SetupGuide.shouldAutoShow
        "home_layout",            // HomeLayout.load
        "yt_topics",              // YtTopics.load
        "search_recent",          // RecentSearches
        "backup_meta",            // BackupMeta.takeNote
        "notify_settings",        // NotifySettings
        "permission_center",      // PermissionCenter
        "push_wake",              // PushWake
        "background_work",        // BackgroundHealth
        "yu_sort",                // MainViewModel sort orders (R16 G5)
        "discovery_state",
        "reliability_guide",      // ReliabilityGuide
        "reminders",              // Reminders
        "mt_network",             // NetworkSettings (G12 X11-2; Settings and the first request read it)
        "feature_flags",          // FeatureFlags (FF-LOAD: isOn reads the saved file, first frame included)
        // r34 item 11 (GroupR34NavLagDeviceTest run 47433528042, StrictMode): still read on main at start or on a
        // page move.
        "yu_top_nav",             // TopNavPrefs.init
        "yumix_defaults",         // YumixDefaults.init
        "yt_library",             // r36 B7 YtSubs/YtPlaylists (YouTube page; was read on main, TV run 47600102470)
        "yumix_deck",             // r36 YumixDeckPrefs.init (Yumix home's card switches; was read on main, TV run 47597134914)
        "yumeiro_catalog",        // YumeiroHub.seedDefault
        "activity_log",           // ActivityLog (Library's activity card, first Library visit)
        "_profile_pass",          // Profiles.consumePass (ProfileSession.decide, MainActivity.onCreate)
        "shelf_layout", // r75 ShelfLayout.init (Library / Reading grid; read on main, GroupR34NavLag run 51835276503)
    )

    /** Files opened under the profile's name ([dev.asfakul.yumeiro.profiles.Profiles.prefsName]) that are not in
     *  SCOPED_PREFS (the backup's per-profile list). */
    val PER_PROFILE_TOO = setOf("yumix_defaults")

    fun start(context: Context) {
        val app = context.applicationContext
        Thread({
            // filesDir is cached by the context after the first call (a stat/mkdir on disk).
            runCatching { app.filesDir }
            // getSharedPreferences() starts each file's load on its own thread, so asking for all
            // of them first loads them side by side; the main thread then finds most ready instead
            // of waiting for a file far down a one-by-one list (R16: 3rd entry still read on main).
            // B19 (GH-47): files kept per profile are warmed under the open profile's name.
            val all = FIRST_FRAME.mapNotNull { n ->
                runCatching {
                    val name = if (n in dev.asfakul.yumeiro.profiles.Profiles.SCOPED_PREFS || n in PER_PROFILE_TOO) dev.asfakul.yumeiro.profiles.Profiles.prefsName(app, n) else n
                    app.getSharedPreferences(name, Context.MODE_PRIVATE)
                }.getOrNull()
            }
            // contains() waits for the load, so any parse cost lands here, not on the main thread.
            for (p in all) runCatching { p.contains("") }
            // FF-LOAD: the flag map is built here so the first isOn on the main thread finds it ready.
            runCatching { dev.asfakul.yumeiro.FeatureFlags.warm(app) }
            // The inbox JSON file is read when Home draws its bell badge.
            runCatching { dev.asfakul.yumeiro.notify.Inbox.ensureLoaded(app) }
            // Issue #79: own posters / banners are known before the Library draws (no flash of the source's art).
            runCatching { dev.asfakul.yumeiro.library.TitleArt.warm(app) }
            // r34 item 11: the Library's activity card decoded this list on main during the move to Library.
            runCatching { dev.asfakul.yumeiro.stats.ActivityLog.ensureLoaded(app) }
            // R35b item 3: tracker tokens are opened through the Keystore (~150 ms each) here, not while Tracking draws.
            runCatching { dev.asfakul.yumeiro.online.OnlineSettings.warmSecrets(app) }
            // FINAL-47: after an update, one Inbox note on where the new features are.
            runCatching { dev.asfakul.yumeiro.notify.WhatsNew.postOnce(app) }
            // R16 (stress 43687396407 StrictMode): the page backdrop checks its photo file, Home
            // reads the bookmarks and downloads JSON files; all three ran on main at first draw.
            runCatching { dev.asfakul.yumeiro.ui.theme.BackdropSettings.init(app) }
            runCatching { dev.asfakul.yumeiro.online.OnlineBookmarks.ensureLoaded(app) }
            runCatching { dev.asfakul.yumeiro.online.download.OnlineDownloads.ensureLoaded(app) }
            runCatching { dev.asfakul.yumeiro.network.NetworkSettings.init(app) }
            // G12 X2-2: Home's setup checklist asks for the media and notification permission;
            // the first binder call in a process is uncached, so make it here, not in composition.
            runCatching { dev.asfakul.yumeiro.ui.screens.extras.PermissionCenter.readSetupPerms(app) }
            // Loading the FFmpeg native libraries reads the APK; do it here, not when the first player is built.
            runCatching { dev.asfakul.yumeiro.stream.YumeiroRenderersFactory.ffmpegAvailable }
        }, "yu-prefs").apply { priority = Thread.NORM_PRIORITY }.start()
    }
}
