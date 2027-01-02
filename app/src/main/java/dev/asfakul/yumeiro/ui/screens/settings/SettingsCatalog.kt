/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.settings

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R

// Precompiled once (never during composition, scrolling or per call): see docs/STABILITY-R15.md.
private val RX_SETTINGSCATALOG_1 = Regex("\\s+")

/**
 * The shape of Settings: a short home page of groups, each holding a few categories. A category
 * either opens its own page inside Settings ([route] == null) or jumps to an existing screen
 * ([route] is the key handled by `onOpenPage`). Plain data so ordering and search are unit-tested.
 */
object SettingsCatalog {

    /**
     * FINAL-47 (owner, 2026-11-20): one subject per group and per page. Profiles on Profiles,
     * download things on Downloads, video and music apart. Before, Profiles and Private downloads
     * were inside Privacy, video quality was inside "Audio quality & sound", subtitles and 18+
     * shared "Online videos", lyrics sat in Tracking and torrent streaming in Network.
     */
    enum class Group(val label: String) {
        PROFILE(tr(R.string.sg_profile_feel, "Profile & feel")),
        MEDIA(tr(R.string.sg_video_music, "Video & music")),
        DOWNLOADS(tr(R.string.sg_download_library, "Download & library")),
        PROVIDERS(tr(R.string.sg_providers_extensions, "Providers & extensions")),
        ACCOUNT(tr(R.string.sg_account_social, "Account & social")),
        FORK("YumePlus"),
        ABOUT(tr(R.string.sg_about_developer, "About & developer")),
    }

    enum class Category(
        val group: Group,
        val title: String,
        val summary: String,
        /** Extra words people search for that aren't in the title or summary. */
        val keywords: List<String>,
        /** Key for an existing screen (see SettingsScreen's onOpenPage); null = page inside Settings. */
        val route: String? = null,
        /**
         * R17 (G9 S23): the names of the switches and actions on the page, so typing a setting's
         * own name finds its page. Before, 42 of 51 setting names found nothing (every word had to
         * be in the title, summary or keywords). `SettingsSearchCoverageTest` fails when a switch
         * is added without its name here.
         */
        val settings: List<String> = emptyList(),
    ) {
        APPEARANCE(Group.PROFILE, tr(R.string.look_feel, "Look & feel"), tr(R.string.theme_accent_colour_time_of_day, "Theme, accent colour, time-of-day colours, pure black, backdrop"),
            listOf("theme", "dark", "light", "amoled", "colour", "color", "accent", "ambient", "appearance", "logo", "provider logo", "icon", "seasonal", "christmas", "winter", "snow", "holiday"),
            settings = listOf(tr(R.string.pure_black_amoled, "Pure black (AMOLED)"), tr(R.string.ambient_colour_from_artwork, "Ambient colour from artwork"), tr(R.string.compact_text_and_corners, "Compact text and corners"), tr(R.string.japanese_accents, "Japanese accents"), tr(R.string.backdrop, "Backdrop"), tr(R.string.your_photo, "Your photo"), tr(R.string.intensity, "Intensity"),
                // r41 items 62 / 64 / 61: glass, poster colours, smoothness.
                tr(R.string.r41_poster_colours, "Poster colours"), tr(R.string.r41_glass, "Glass"), tr(R.string.r41_smoothness, "Smoothness"), tr(R.string.r41_jank_detector, "Jank detector"),
                tr(R.string.r72_raw_titles, "Show raw title names as given"),
                // r73 item 53: the opening animation on/off.
                tr(R.string.opening_animation, "Opening animation"),
                // 22-Dec item 68 D.
                tr(R.string.logo_show, "Show provider logos"), tr(R.string.logo_clear_cache, "Clear logo cache"), tr(R.string.logo_custom, "Custom provider logo"),
                // 22-Dec item 83 E.
                tr(R.string.seasonal_theme, "Seasonal theme"), tr(R.string.seasonal_snow, "Snowfall"), tr(R.string.seasonal_message, "Seasonal message"))),
        // r34 item 15: Language is its own page (it was a row inside Look & feel, so people couldn't find it).
        LANGUAGE(Group.PROFILE, tr(R.string.l10n_language, "Language"), tr(R.string.lang_page_summary, "The language YumePlus speaks, with regional variants, or follow the device"),
            listOf("language", "lang", "locale", "translation", "bangla", "bengali", "english", "hindi", "urdu", "arabic", "spanish", "french", "japanese", "chinese", "ভাষা", "भाषा", "لغة", "idioma", "langue", "言語", "语言"),
            settings = listOf(tr(R.string.l10n_device_language, "Device language"))),
        PRIVACY(Group.PROFILE, tr(R.string.privacy_security, "Privacy & security"), tr(R.string.app_lock_incognito_hide_in_recents, "App lock, incognito, hide in recents, permissions and clearing history"),
            listOf("lock", "fingerprint", "biometric", "incognito", "history", "clear", "cache", "permissions", "recents"),
            settings = listOf(tr(R.string.incognito, "Incognito"), tr(R.string.lock_yumeiro, "Lock YumePlus"), tr(R.string.hide_content_in_recents, "Hide content in recents"), tr(R.string.clear_watch_history, "Clear watch history"), tr(R.string.clear_18_history, "Clear 18+ history"), tr(R.string.clear_listening_history, "Clear listening history"), tr(R.string.clear_search_history, "Clear search history"), tr(R.string.clear_notifications, "Clear notifications"), tr(R.string.clear_cache, "Clear cache"), tr(R.string.all_app_permissions, "All app permissions"))),
        PROFILES(Group.PROFILE, tr(R.string.profiles, "Profiles"), tr(R.string.whos_watching_own_history_and_lists, "Who's watching? Own history and lists per person, a PIN or fingerprint, 18+ per profile"),
            listOf("profile", "kids", "family", "child", "pin", "user", "switch", "people", "adult", "nsfw", "18"),
            settings = listOf(tr(R.string.add_profile, "Add profile"), tr(R.string.show_18_content_2, "Show 18+ content"), tr(R.string.keep_18_activity_private, "Keep 18+ activity private"))),
        // r37 item 8: the "Who's watching?" picker: ask at start or not, which profiles it offers, locked profiles' unlock.
        WHOS_WATCHING(Group.PROFILE, tr(R.string.ww_title, "Who's Watching?"), tr(R.string.ww_summary, "The profile picker at start: on or off, which profiles it shows, locked profiles' unlock"),
            listOf("who is watching", "whos watching", "profile picker", "start", "lock", "unlock", "pin", "hide profile", "disable profile"),
            settings = listOf(tr(R.string.ww_ask, "Ask who's watching at start"), tr(R.string.ww_lock, "Locked profiles ask to unlock"))),
        STATS(Group.PROFILE, tr(R.string.your_statistics, "Your statistics"), tr(R.string.watch_and_listen_totals_streaks_and, "Watch and listen totals, streaks and the activity map"),
            listOf("stats", "streak", "activity", "totals", "milestones", "insights", "wrapped", "top artists"), route = "stats"),
        NETWORK(Group.PROVIDERS, tr(R.string.network, "Network"), tr(R.string.smart_dns_dns_fallback_proxy_and, "Smart DNS, DNS fallback, proxy and VPN"),
            listOf("dns", "doh", "vpn", "blocked", "proxy", "socks", "cloudflare", "quad9", "internet", "tls", "conscrypt", "wireguard"),
            settings = listOf(tr(R.string.get_around_blocked_sites_automatically, "Get around blocked sites automatically"), tr(R.string.only_when_system_dns_fails, "Only when system DNS fails"), tr(R.string.automatic_dns_fallback, "Automatic DNS fallback"), tr(R.string.modern_tls_engine, "Modern TLS engine"), tr(R.string.use_wireguard, "Use WireGuard"))),
        // R28 item 44: one page for every plugin, add-on, filter list, engine and built-in library.
        ADDONS(Group.PROVIDERS, tr(R.string.am_title, "Add-ons & libraries"), tr(R.string.am_summary, "Update, roll back, delete or clear the data of extensions, add-ons, engines and filter lists"),
            listOf("addons", "add-ons", "plugins", "extensions", "update", "auto update", "rollback", "roll back", "downgrade", "clear data", "cache",
                "libraries", "tdlib", "libtorrent", "torrent engine", "filter list", "easylist", "ublock"),
            settings = listOf(tr(R.string.am_auto_all, "Update add-ons automatically"), tr(R.string.am_check, "Check add-ons for updates"), tr(R.string.am_update_all, "Update all add-ons"),
                tr(R.string.am_clear_cache, "Clear source caches"), tr(R.string.am_free_rollback, "Free the rollback space"))),
        NOTIFICATIONS(Group.PROFILE, tr(R.string.notifications, "Notifications"), tr(R.string.inbox_alert_types_on_time_push, "Inbox, alert types, on-time push alerts, chime and reminders"),
            listOf("alerts", "inbox", "sound", "chime", "episodes", "news", "push", "test", "unifiedpush", "ntfy", "reliable", "late"),
            settings = listOf(tr(R.string.show_notifications, "Show notifications"), tr(R.string.new_episodes, "New episodes"), tr(R.string.new_extensions, "New extensions"), tr(R.string.new_stream_playlists, "New stream playlists"), tr(R.string.yumeiro_news, "YumePlus news"), tr(R.string.service_alerts, "Service alerts"), tr(R.string.suggestions, "Suggestions"), tr(R.string.yumeiro_chime, "YumePlus chime"), tr(R.string.instant_alerts, "Instant alerts"), tr(R.string.in_app_reminders, "In-app reminders"), tr(R.string.send_a_test_notification, "Send a test notification"), tr(R.string.reliable_alerts_unifiedpush, "Reliable alerts (UnifiedPush)"))),
        BACKGROUND(Group.PROFILE, tr(R.string.background_battery, "Background & battery"), tr(R.string.background_checks_wi_fi_only_battery, "Background checks, Wi-Fi only, battery optimisation"),
            listOf("battery", "doze", "worker", "auto start", "autostart", "killed", "optimisation", "optimization"),
            settings = listOf(tr(R.string.background_checks, "Background checks"), tr(R.string.wi_fi_only, "Wi-Fi only"))),
        CRASHES(Group.ABOUT, tr(R.string.crash_reports, "Crash reports"), tr(R.string.saved_on_this_phone_read_copy, "Saved on this phone. Read, copy or share one with the developer"),
            listOf("crash", "log", "logs", "bug", "error", "freeze", "anr", "report", "diagnostics")),

        FORK_STORAGE(Group.FORK, "Almacenamiento", "Uso por categoría y limpieza selectiva", listOf("cbz", "caché", "descargas")),
        FORK_HOME(Group.FORK, "Inicio / Biblioteca", "Seguir viendo y leyendo", listOf("estantería", "continuar")),
        MANGA_READER(Group.FORK, "Lector", "Modo automático, transición continua y controles",
            listOf("manga", "lector", "lectura", "páginas", "webtoon", "color", "reader", "volume keys")),
        PLAYER(Group.FORK, "Reproductor", "Siguiente episodio, reproducción automática y controles",
            listOf("video", "pip", "floating", "minimize", "background", "volume", "boost", "louder", "compressor", "drc", "night mode", "dynamic range", "dialogue", "stats for nerds", "controls", "buttons", "customize", "landscape", "full screen", "device videos", "hide videos", "clock", "time", "battery", "read-ahead", "buffer", "preload"),
            settings = listOf(tr(R.string.background_play, "Background play"), tr(R.string.picture_in_picture_2, "Picture-in-picture"), tr(R.string.volume_boost_up_to_200, "Volume boost up to 200 %"), tr(R.string.dynamic_range_compressor, "Dynamic range compressor"), tr(R.string.back_button_while_a_video_plays, "Back button while a video plays"), tr(R.string.player_info_overlay, "Player info overlay"),
                tr(R.string.player_controls, "Player controls"), tr(R.string.buttons_on_the_bar, "Buttons on the bar"), tr(R.string.previous_and_next_video, "Previous and next video"), tr(R.string.rewind_and_forward_buttons, "Rewind and forward buttons"), tr(R.string.seek_step, "Seek step"), tr(R.string.fullscreen_button, "Fullscreen button"),
                tr(R.string.start_videos_full_screen, "Start videos in full screen"), tr(R.string.r72_player_opens_in, "Player opens in"), tr(R.string.r72_orient_video, "Match the video"), tr(R.string.show_device_videos, "Show device videos"), tr(R.string.hide_titled_videos, "Hide videos that are in My titles"),
                tr(R.string.show_clock_in_player, "Show the time in the player"), tr(R.string.show_battery_in_player, "Show the battery in the player"), tr(R.string.stream_read_ahead, "Stream read-ahead"),
                // r73 item 55: swipe up / down between episodes in the vertical player.
                tr(R.string.swipe_between_episodes, "Swipe between episodes"))),
        VIDEO_QUALITY(Group.MEDIA, tr(R.string.video_quality_playback, "Video quality & playback"), tr(R.string.default_quality_sub_or_dub_speed, "Default quality, Sub or Dub, speed, decoder, Anime4K, default player, torrents"),
            listOf("video", "resolution", "1080p", "720p", "dub", "sub", "streaming", "stream", "autoplay", "auto play", "next episode", "fallback", "recap", "badge", "renderer", "external player", "vlc", "mx player", "upscale", "torrent", "magnet", "denoise", "de-blur", "sharpen"),
            settings = listOf(tr(R.string.default_quality, "Default quality"), tr(R.string.default_audio, "Default audio"), tr(R.string.default_speed, "Default speed"), tr(R.string.resume_playback, "Resume playback"), tr(R.string.video_decoder, "Video decoder"), tr(R.string.video_renderer, "Video renderer"), tr(R.string.anime4k_enhancement, "Anime4K enhancement"), tr(R.string.anime4k_preset, "Anime4K preset"),
                tr(R.string.default_player, "Default player"), tr(R.string.r72_play_live_tv_in, "Play Live TV in"), tr(R.string.torrent_streaming, "Torrent streaming"), "TorrServer", tr(R.string.prepare_upcoming_episodes, "Prepare upcoming episodes"), tr(R.string.ask_before_playing_from_another_source, "Ask before playing from another source"), tr(R.string.yumix_opens_on, "Yumix opens on"),
                // 22-Dec item 30: Streaming.
                tr(R.string.r71_st_pick, "Starting a video"), tr(R.string.r71_st_auto_switch, "Switch to the next source"), tr(R.string.r71_st_autoplay, "Autoplay"),
                tr(R.string.r71_st_auto_next, "Play the next episode"), tr(R.string.r71_st_skip_recap, "Skip recaps too"), tr(R.string.r71_st_stream_badges, "Quality on sources"),
                tr(R.string.r71_st_poster_badges, "Quality on posters"))),
        // 22-Dec items 29 and 31: which scores a title page shows (and their order) and what the page itself shows.
        TITLE_PAGES(Group.MEDIA, tr(R.string.r71_tp_title, "Title pages & ratings"), tr(R.string.r71_tp_summary, "Which scores show and in what order, the poster, cast, related titles, progress"),
            listOf("rating", "ratings", "score", "imdb", "tmdb", "trakt", "simkl", "anilist", "myanimelist", "mal", "kitsu", "refract", "poster", "details page", "title page", "cast", "age rating", "certificate", "trailer", "recommendations", "tmdb key", "api key", "themoviedb"),
            settings = listOf(tr(R.string.r71_tp_ratings, "Ratings"), tr(R.string.r71_tp_poster_scores, "Scores on posters"), tr(R.string.r71_tp_poster, "Show the poster"), tr(R.string.r71_tp_poster_size, "Poster size"),
                tr(R.string.r70_hero_trailer, "Trailers on title pages"), tr(R.string.r71_tp_age, "Age rating"), tr(R.string.r71_tp_people, "Cast, characters and staff"),
                tr(R.string.r71_tp_related, "Related titles"), tr(R.string.r71_tp_similar, "More like this"), tr(R.string.r71_tp_progress, "Watch progress"), tr(R.string.tmdb_api_key, "TMDB API key"))),
        SUBTITLES(Group.MEDIA, tr(R.string.subtitles_intros, "Subtitles & intros"), tr(R.string.captions_subtitle_style_and_search_skip, "Captions, subtitle style and search, skip intro and outro"),
            listOf("cc", "captions", "subs", "opensubtitles", "subdl", "subsource", "language", "aniskip", "introdb", "intro", "outro", "opening", "ending"),
            settings = listOf(tr(R.string.captions_on_by_default, "Captions on by default"), tr(R.string.subtitle_style, "Subtitle style"), tr(R.string.subtitle_search_language, "Subtitle search language"), tr(R.string.skip_intros_outros, "Skip intros & outros"), tr(R.string.skip_automatically, "Skip automatically"))),

        // r76 Q3b: Shorts (own providers, speed, swipe, auto-advance).
        SHORTS(Group.MEDIA, tr(R.string.shorts_title, "Shorts"), tr(R.string.shorts_settings_summary, "Short dramas: providers, speed, swipe direction and what plays next"),
            listOf("shorts", "short drama", "reels", "vertical", "swipe", "auto advance", "next episode", "dramabox", "reelshort"),
            settings = listOf(tr(R.string.shorts_enable, "Shorts"), tr(R.string.shorts_speed, "Speed"), tr(R.string.shorts_auto_advance, "Go to the next Short at the end"),
                tr(R.string.shorts_auto_skip, "Skip a Short that can't play"),
                tr(R.string.shorts_auto_next_ep, "Play the next episode by itself"), tr(R.string.shorts_sideways, "Swipe sideways instead of up and down"), tr(R.string.shorts_mute_on_open, "Start muted"))),
        MUSIC(Group.MEDIA, tr(R.string.music_sound, "Music & sound"), tr(R.string.hi_res_lossless_or_data_saver, "Hi-Res, lossless or data saver for Wi-Fi and mobile, equalizer, lyrics, Last.fm"),
            listOf("audio", "sound", "eq", "bass", "3d", "virtualizer", "quality", "flac", "lossless", "hi-res", "hires", "dolby", "atmos",
                "kbps", "bitrate", "data saver", "320", "lyrics", "lrclib", "scrobble", "gapless", "cache", "offline songs", "queue", "swipe", "play next"),
            settings = listOf(tr(R.string.audio_quality, "Audio quality"), tr(R.string.equalizer_sound_effects, "Equalizer & sound effects"), tr(R.string.find_lyrics_online, "Find lyrics online"), tr(R.string.last_fm_scrobbling, "Last.fm scrobbling"), tr(R.string.ym_cache_toggle, "Cache played songs for offline"), tr(R.string.fb_swipe_left, "Swipe left on a queued song"), tr(R.string.fb_swipe_right, "Swipe right on a queued song"))),

        DOWNLOADS(Group.DOWNLOADS, tr(R.string.downloads, "Downloads"), tr(R.string.quality_folders_clean_up_and_private, "Quality, folders, clean-up and Private downloads"),
            listOf("offline", "storage", "quality", "delete", "save", "1dm", "adm", "download manager", "external", "private", "vault", "hidden downloads", "speed", "connections", "segments", "fast"),
            settings = listOf(tr(R.string.ask_before_each_download, "Ask before each download"), tr(R.string.permanent_by_default, "Permanent by default"), tr(R.string.save_youtube_and_link_downloads_to, "Save YouTube and link downloads to phone"), tr(R.string.show_tips_on_the_downloads_page, "Show tips on the Downloads page"),
                tr(R.string.hide_the_private_entry, "Hide the Private entry"), tr(R.string.download_connections, "Connections per download"),
                tr(R.string.auto_download_new_episodes, "Download new episodes automatically"), tr(R.string.auto_download_wifi_only, "Only on Wi-Fi"))),

        // r31 §3 (C2a): the Extensions and Market buttons moved here from the Yumix page.
        EXTENSIONS(Group.PROVIDERS, tr(R.string.extensions, "Extensions"), tr(R.string.extensions_settings_summary, "Turn Yumix extensions on or off, set them up and fix problems"),
            listOf("extension", "puzzle", "yumix", "manage extensions", "installed"), route = "extensions"),
        EXTENSION_MARKET(Group.PROVIDERS, tr(R.string.extension_market, "Extension market"), tr(R.string.market_settings_summary, "Find and install extensions for anime, movies and dramas"),
            listOf("market", "store", "shop", "install", "browse extensions", "storefront"), route = "market"),
        SOURCES(Group.PROVIDERS, tr(R.string.ext_providers, "Providers"), tr(R.string.settings_sources_summary_all, "Aniyomi, Mihon, Stremio, script sources (Vega, Nuvio, SkyStream, Zangetsu, Hikari, Sora) and home servers"),
            listOf("extensions", "repo", "repository", "addon", "jellyfin", "plex", "emby", "dlna", "smb", "webdav", "mangayomi",
                "script repos", "javascript", "cloudstream", "providers", "sources", "sora", "vega", "nuvio", "lnreader", "legado"), route = "sources"),
        SOURCE_STATUS(Group.PROVIDERS, tr(R.string.source_status, "Source status"), tr(R.string.see_which_installed_sources_respond_right, "See which installed sources respond right now"),
            listOf("health", "broken", "working", "check"), route = "health"),
        // F-02 split: Telegram and Websites are two pages, each with its own entry.
        TELEGRAM(Group.PROVIDERS, tr(R.string.telegram, "Telegram"), tr(R.string.public_telegram_channels_with_no_login, "Public Telegram channels with no login, TeraBox and DiskWala links in posts"),
            listOf("telegram", "t.me", "channel", "channels", "terabox", "diskwala"), route = "telegram"),
        WEBSITES(Group.PROVIDERS, tr(R.string.websites, "Websites"), tr(R.string.saved_video_sites_the_ad_and, "Saved video sites, the ad and pop-up filter, and opening the real link behind short links"),
            listOf("websites", "sites", "browser", "web", "link", "ad block", "ads", "pop-up", "popup", "short link", "shortener"), route = "websites"),

        TRACKING(Group.ACCOUNT, tr(R.string.tracking, "Tracking"), tr(R.string.anilist_myanimelist_kitsu_trakt_simkl_and, "AniList, MyAnimeList, Kitsu, Trakt, Simkl and Last.fm sign-in"),
            listOf("anilist", "mal", "myanimelist", "kitsu", "trakt", "simkl", "refract", "sync", "list", "progress", "account", "scrobble"), route = "tracking",
            settings = listOf(tr(R.string.scrobble_what_i_play, "Scrobble what I play"), "Last.fm", tr(R.string.tracking_v2, "Tracking V2"))),
        YOUTUBE(Group.ACCOUNT, tr(R.string.yt_set_title, "YouTube"), tr(R.string.yt_set_catalog_line, "Autoplay next, background play, download codec and audio rate, optional sign-in"),
            listOf("google", "login", "sign in", "bot", "age", "cookies", "cookie", "paste", "token", "youtube music", "autoplay", "next", "background", "codec", "vp9", "av1", "h264", "audio", "khz", "hz", "download"), route = "youtube",
            settings = listOf(tr(R.string.yt_set_autonext, "Autoplay next"), tr(R.string.yt_set_background, "Keep playing in the background"), tr(R.string.yt_set_codec, "Video codec"), tr(R.string.yt_set_audio_rate, "Audio sample rate"), tr(R.string.yt_set_audio_format, "Audio format"), tr(R.string.youtube_account, "YouTube account"))),


        ABOUT(Group.ABOUT, tr(R.string.about_developer, "About & developer"), tr(R.string.version_source_code_the_developer_and, "Version, source code, the developer and support"),
            listOf("github", "license", "credits", "donate", "support", "social", "contact")),
        UPDATES(Group.ABOUT, tr(R.string.app_updates, "App updates"), tr(R.string.check_for_new_versions_and_see, "Check for new versions and see what changed"),
            listOf("update", "version", "release", "changelog", "beta")),
        SETUP(Group.ABOUT, tr(R.string.setup_guide, "Setup guide"), tr(R.string.explore_yumeiro_again_or_open_the, "Explore YumePlus again, or open the quick-setup checklist"),
            listOf("onboarding", "tour", "explore", "welcome", "start", "checklist", "getting started"), route = "setup"),
        GUIDE(Group.ABOUT, tr(R.string.user_guide, "User guide"), tr(R.string.how_every_part_of_yumeiro_works, "How every part of YumePlus works"),
            listOf("help", "how to", "tutorial", "faq", "manual"), route = "guide"),

        NAVIGATION(Group.FORK, tr(R.string.navigation_bar, "Navigation bar"), "Pestañas, orden y accesos directos",
            listOf("bottom bar", "tabs", "taskbar", "nav", "shortcut", "menu", "dock"),
            settings = listOf(tr(R.string.reset_to_default, "Reset to default"))),
        FORK_METADATA(Group.FORK, tr(R.string.plus_metadata_title, "Age ratings and metadata"),
            tr(R.string.plus_metadata_summary, "Notice duration in anime and manga, and refresh frequency"),
            listOf("PG", "ALL", "metadata", "clasificación"),
            settings = listOf(tr(R.string.plus_anime_notice, "Anime age notice"),
                tr(R.string.plus_manga_notice, "Manga age notice"),
                tr(R.string.plus_metadata_interval, "Refresh metadata every"))),
        FORK_UPDATES(Group.FORK, "Actualizaciones y novedades", "Biblioteca, categorías, frecuencia y reparación de descargas",
            listOf("carl", "fork", "actualizar", "novedades", "capítulos"), settings = listOf("Actualizar biblioteca cada", "Saltar capítulos duplicados", "Actualizar portadas al revisar")),
        FORK_LOGS(Group.FORK, "Logs", "Diagnóstico local por categoría",
            listOf("registros", "errores", "extensiones", "APK", "caché", "descargas", "SAF", "biblioteca"),
            settings = listOf("Copiar", "Exportar", "Limpiar categoría", "Limpiar todo")),
        LIBRARY(Group.DOWNLOADS, tr(R.string.library_storage, "Library & storage"), tr(R.string.scan_this_device_for_music_and, "Scan this device for music and videos"),
            listOf("scan", "rescan", "media", "files", "folder", "local"),
            settings = listOf(tr(R.string.rescan_this_device, "Rescan this device"))),
        SYNC(Group.ACCOUNT, tr(R.string.sync_title, "Sync"), tr(R.string.sync_summary, "Keep a TV's extensions and their settings the same as this phone's, by QR code on the same Wi-Fi"),
            listOf("sync", "tv", "pair", "qr", "phone", "extensions", "plugins", "copy", "same"),
            settings = listOf(tr(R.string.sync_scan_photo, "Take a photo of the TV's code"), tr(R.string.sync_scan_pick, "Choose a picture of the code"), tr(R.string.sync_paired_tvs, "Paired TVs"), tr(R.string.sync_tv_reset, "New pairing code"))),
        FORK_BACKUP(Group.FORK, "Datos, respaldos y migración", "Copia ZIP de YumePlus e importación y exportación Tachibk",
            listOf("almacenamiento", "restore", "transfer", "phone", "respaldo", "backup", "tachibk", "migrar", "mihon", "chimahon", "importar", "exportar"), route = "backup",
            settings = listOf(tr(R.string.back_up_automatically, "Back up automatically"), tr(R.string.save_loaded_pages_on_the_phone, "Save loaded pages on the phone"), tr(R.string.reset_settings, "Reset settings"), tr(R.string.erase_everything_2, "Erase everything"),
                "Backup de YumePlus", "Importar respaldo Mihon o Chimahon", "Exportar Tachibk")),
        // r53 item 27: Telegram as a cloud drive for downloads.
        YTG_CLOUD(Group.FORK, tr(R.string.ytg_cloud, "YTG Cloud"), tr(R.string.ytg_cloud_summary, "Save downloads to your own Telegram and play them from there"),
            listOf("cloud", "drive", "telegram drive", "upload", "saved messages", "tdenc2", "encrypt", "passphrase", "storage", "folder", "file name", "template"), route = "cloud",
            settings = listOf(tr(R.string.cloud_destination, "Default destination"), tr(R.string.cloud_template, "File name template"),
                tr(R.string.cloud_chunks, "Parallel chunks"), tr(R.string.cloud_encryption, "Encryption"),
                tr(R.string.cloud_default_folder, "Default folder"), tr(R.string.cloud_custom_text, "Custom text for {Custom}"),
                tr(R.string.cloud_restore, "Find my files in Telegram"))),
        AI(Group.FORK, tr(R.string.yumeiro_ai, "YumePlus AI"), "Optional: your own free Gemini, OpenRouter, Groq or Cloudflare key for the Assistant and subtitle translation",
            listOf("ai", "assistant", "gemini", "openrouter", "groq", "cloudflare", "ollama", "llm", "chatgpt", "api key", "translate", "recommend"), route = "ai",
            settings = listOf(tr(R.string.assistant, "Assistant"), tr(R.string.subtitle_translation, "Subtitle translation"), tr(R.string.search_the_web, "Search the web"), tr(R.string.chat, "Chat"), tr(R.string.recommendations, "Recommendations"), tr(R.string.keep_honorifics, "Keep honorifics"))),
        TOGETHER(Group.FORK, tr(R.string.watch_together, "Watch together"), tr(R.string.sync_playback_with_people_on_the, "Sync playback with people on the same Wi-Fi"),
            listOf("party", "sync", "friends", "share"), route = "together");

        companion object {
            val BACKUP get() = FORK_BACKUP
        }
    }

    fun byGroup(): List<Pair<Group, List<Category>>> =
        Group.entries.map { g -> g to Category.entries.filter { it.group == g } }.filter { it.second.isNotEmpty() }

    /**
     * Categories matching every word of [query] (title, summary or keywords; case-insensitive), best
     * matches first: title hits rank above summary hits, which rank above keyword-only hits.
     */
    fun search(query: String): List<Category> {
        val words = query.trim().lowercase().split(RX_SETTINGSCATALOG_1).filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        return Category.entries.mapNotNull { c ->
            val title = c.title.lowercase()
            val summary = c.summary.lowercase()
            val keys = (c.keywords + c.settings).joinToString(" ").lowercase()
            var score = 0
            for (w in words) {
                score += when {
                    title.contains(w) -> 3
                    summary.contains(w) -> 2
                    keys.contains(w) -> 1
                    else -> return@mapNotNull null
                }
            }
            c to score
        }.sortedWith(compareByDescending<Pair<Category, Int>> { it.second }.thenBy { it.first.ordinal }).map { it.first }
    }

    fun fromName(name: String?): Category? = Category.entries.firstOrNull { it.name == (if (name == "BACKUP") "FORK_BACKUP" else name) }

    /** R28 item 17: one search result: a page, or one setting on a page ([setting] is its row title). */
    data class Hit(val category: Category, val setting: String? = null)

    /**
     * R28 item 17: results name the setting itself ("Subtitle style · Subtitles & intros"), and opening one shows
     * that row on its page. Settings whose own name holds every word come first (whole-name matches, then
     * name-starts, then contains), then the pages from [search] that no setting hit already covers. At most 24.
     */
    fun searchSettings(query: String): List<Hit> {
        val words = query.trim().lowercase().split(RX_SETTINGSCATALOG_1).filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        val q = words.joinToString(" ")
        val leaves = Category.entries.flatMap { c -> c.settings.map { c to it } }
            .filter { (_, name) -> val n = name.lowercase(); words.all { n.contains(it) } }
            .sortedWith(compareBy<Pair<Category, String>> { (_, name) ->
                val n = name.lowercase()
                when { n == q -> 0; n.startsWith(q) -> 1; else -> 2 }
            }.thenBy { it.second.length })
            .map { (c, name) -> Hit(c, name) }
        val pages = search(query).filter { c -> leaves.none { it.category == c } || c.title.lowercase().contains(q) }.map { Hit(it) }
        return (leaves + pages).distinct().take(24)
    }

    /** R28 item 17: where each group starts on the Settings home (for the group bar). */
    fun groupOf(c: Category): Group = c.group
}
