/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.profiles

import android.content.Context
import android.content.SharedPreferences

/**
 * r41 item 57: each profile has its own settings. Until now the theme, language, player, subtitle, picture,
 * reader and layout settings were one app-wide file, so changing them in one profile changed every profile.
 *
 * Every preference lookup goes through [MTApplication.getSharedPreferences] (the Activity hands its lookups to the
 * application, G12 X2-3), which calls [route]. For a name in [SETTINGS] and a profile other than the main one the
 * file becomes `<name>@p<id>` (the same naming as [Profiles.prefsName]); the main profile keeps the original files,
 * so nothing moves on update. A profile made before 22-Dec item 21 got a copy of the main profile's values the first
 * time it opened one of these files; a profile made or reset since then starts at the defaults ([FRESH]). A profile switch
 * restarts the app, so nothing read for one profile stays in memory for another.
 *
 * Backup, restore and reset work on the real file names ([raw]); they must not be redirected.
 */
object ProfilePrefs {
    /** Personal settings files that are kept per profile. Device-wide ones (network, notifications, app lock, TV
     *  mode, updates, downloads folder) stay shared. r62: extension settings are the profile's own too. */
    val SETTINGS: Set<String> = setOf(
        "mt_appearance",          // theme, accent, UI scale, background
        "discord_presence", // r76 DRP: on/off, what is shared, ToS notice seen
        "mt_language",            // app language
        "mt_player",              // player settings (skip, gestures, speed, autoplay)
        "mt_player_video_prefs",  // local video favourites and hidden folders
        "mt_player_eq_prefs",     // equalizer
        "mt_subtitle_style",      // subtitle look
        "yu_video_prefs",         // Anime4K / video enhancement
        "yu_picture",             // picture look (brightness, contrast...)
        "yu_audio_quality",
        "yumeiro_drc",
        "watch_prefs",            // audio / subtitle languages
        "yu_opening_kinds",
        "yu_last_played",
        "yumeiro_listening",
        "manga_reader", "manga_home", "novel_reader",
        "home_layout", "shelf_layout", "yu_sort", "yu_top_nav", "yumeiro_space",
        "yt_prefs", "reddit_prefs", "genre_memory", "yumix_episodes", "yu_anticipation",
        // r62 item 7 (owner: "every profile is a complete clone, no shared data between profiles, ever"): the rest of
        // the personal settings that were still one file for every profile.
        "yumix_layout", // Show videos from layout
        "yu_torrent", // torrent / link host choices
        "lyrics_online", // online lyrics switch
        "tracking_v2", // tracking on/off and the "watched at" threshold
        // r62 item 7: the profile's sources are its own (extensions are cloned when a profile is made, see
        // ProfileScope), so their settings are too: the built-in sources, the home servers, website address
        // overrides, clone sites, element-blocker rules and extension update / popup choices.
        "yumeiro_catalog", "yumeiro_anime", "yumeiro_classics", "yumeiro_drama", "home_servers",
        "provider_overrides", "site_clones", "yu_web_block", "extension_popups", "yu_ext_update_never", "yu_ext_update_quiet",
        // CloudStream extensions' own settings (com.lagradost DataStore).
        "rebuild_preference",
        // Download quality, auto-delete, parallel downloads, downloader (r62, library and cloud lanes).
        "download_settings",
        // 22-Dec item 30: Streaming (source pick, switch on failure, recap skipping, quality badges).
        "yu_streaming",
    )

    /**
     * r62 item 7: a profile's own data files that were still shared (tracker links per title, scrobble queue,
     * scanlator picks, song edits, new-episode check state). Routed like [SETTINGS], but a profile made from r62 on
     * starts with them empty (they are not settings to inherit). A profile that already existed saw the shared
     * file until now, so it gets one copy the first time (nothing disappears on update), then it is its own.
     */
    val DATA: Set<String> = setOf(
        "title_track_v1", "scrobble", "manga_scanlators_v1", "song_edits", "new_episodes",
    )

    /** r62 item 7: per-extension settings files (Mihon/Aniyomi "source_<id>", JS and script sources). */
    private val EXT_PATTERNS = listOf(Regex("source_-?\\d+"), Regex("js_source_.+"), Regex("script_kv_.+"))

    /** True for a file name that is a profile's own (settings or data); [name] without the "@p<id>" suffix. */
    fun isOwn(context: Context, name: String): Boolean =
        name in SETTINGS || name in DATA || name in Profiles.SCOPED_PREFS || name in PER_PROFILE_TOO ||
            ownPattern(name) || name == context.packageName + "_preferences" || ExtensionPrefNames.known(context, name)

    /** Pure: an extension settings file name, or the app's default preference file (both a profile's own). */
    fun ownPattern(name: String): Boolean = EXT_PATTERNS.any { it.matches(name) } || DEFAULT_PREFS.matches(name)
    private val DEFAULT_PREFS = Regex("dev\\.asfakul\\.yumeiro[a-z.]*_preferences")

    /** Files opened under the profile's name ([Profiles.prefsName]) that are not in [Profiles.SCOPED_PREFS]. */
    val PER_PROFILE_TOO: Set<String> = setOf("yumix_defaults", "auto_download")

    /** r62: [routed] once per name (it runs on every preference lookup, the main thread included). */
    private val routeCache = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    private fun routed(context: Context, name: String): Boolean = routeCache.getOrPut(name) { decideRoute(context, name) }

    private fun decideRoute(context: Context, name: String): Boolean =
        name in SETTINGS || name in DATA || EXT_PATTERNS.any { it.matches(name) } || name == context.packageName + "_preferences" ||
            (!name.startsWith("_") && !name.contains("@p") && name !in Profiles.SCOPED_PREFS && name !in PER_PROFILE_TOO &&
                name !in APP_SHARED && ExtensionPrefNames.openedBy(context, name))

    /** r62: plain file [name] on disk is the main profile's own (not a device-wide one). */
    fun isMainOwnFile(context: Context, name: String): Boolean = name !in DEVICE_PLAIN && isOwn(context, name)

    /** Plain files in [Profiles.SCOPED_PREFS] that are device-wide for the main profile (see [filesOf]). */
    private val DEVICE_PLAIN = setOf("online_settings")

    /** The app's own device-wide files (never an extension's), so no stack is looked at for them. */
    private val APP_SHARED = setOf(Profiles.PREFS, "online_settings", "online_secrets", "mt_network", "feature_flags")

    /** Which profile-scoped settings files were already seeded from the main profile. "_" = never backed up. */
    internal const val SEEDED = "_profile_prefs_seeded"

    /** 22-Dec item 21: "fresh@p<id>" in [SEEDED]: profile <id> was made fresh, so no file of it copies the main one's. */
    internal const val FRESH = "fresh"

    private val bypass = ThreadLocal<Boolean>()

    /** The file name to open for [name] in the current profile. */
    fun route(context: Context, name: String?): String? {
        // r63: decide first, then ask for the profile. Asking first made `Profiles.init` -> its own "profiles" file
        // -> route -> `Profiles.currentId` -> `Profiles.init` recurse until the stack overflowed (CI 50470733588:
        // StackOverflowError inside AccentTone.<clinit>, 144 unit tests failed and the job hung). The main profile
        // keeps the plain names (nothing moves on update); an extension's own file name is still noted by [routed].
        if (name == null || bypass.get() == true || !routed(context, name)) return name
        val id = runCatching { Profiles.currentId(context) }.getOrDefault(Profiles.DEFAULT)
        return if (id == Profiles.DEFAULT) name else "$name@p$id"
    }

    /**
     * Opens [name] for the current profile; [base] is the un-routed lookup (the application's super call).
     * Seeds a profile's copy from the main profile's file once.
     */
    fun open(context: Context, name: String?, mode: Int, base: (String?, Int) -> SharedPreferences): SharedPreferences {
        val target = route(context, name)
        if (target == name || name == null) return base(name, mode)
        // r62: Telegram / YTG Cloud and the other SCOPED_PREFS files are opened under their own @p name by callers;
        // they never reach here. A routed name copies the main profile's values once (see [markNew] for data).
        val mine = base(target, mode)
        val seeded = base(SEEDED, Context.MODE_PRIVATE)
        val fresh = seeded.getBoolean(FRESH + target!!.substring(target.lastIndexOf("@p")), false)
        if (!fresh && !seeded.getBoolean(target, false)) synchronized(this) {
            if (!seeded.getBoolean(target, false)) {
                val main = base(name, mode).all
                val e = mine.edit()
                main.forEach { (k, v) -> if (!mine.contains(k)) put(e, k, v) }
                e.commit()
                seeded.edit().putBoolean(target, true).commit()
            }
        }
        return mine
    }

    @Suppress("UNCHECKED_CAST")
    private fun put(e: SharedPreferences.Editor, k: String, v: Any?) {
        when (v) {
            is Boolean -> e.putBoolean(k, v)
            is Int -> e.putInt(k, v)
            is Long -> e.putLong(k, v)
            is Float -> e.putFloat(k, v)
            is String -> e.putString(k, v)
            is Set<*> -> e.putStringSet(k, v as Set<String>)
        }
    }

    /** The file called exactly [name] (backup, restore, reset), never redirected to the current profile. */
    fun raw(context: Context, name: String, mode: Int = Context.MODE_PRIVATE): SharedPreferences {
        val was = bypass.get()
        bypass.set(true)
        try { return context.applicationContext.getSharedPreferences(name, mode) } finally { bypass.set(was) }
    }

    @androidx.annotation.VisibleForTesting
    internal fun forgetMemoryForTests() { routeCache.clear(); ExtensionPrefNames.forget() }
}
