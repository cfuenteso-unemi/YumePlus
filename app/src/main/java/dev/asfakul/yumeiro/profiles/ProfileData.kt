/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.profiles

import android.content.Context
import android.util.Log
import kotlinx.coroutines.launch
import java.io.File

/**
 * r62 item 7 (owner: "every profile is fully isolated, a complete clone keyed by profile ID ... Profile reset/delete
 * must remove everything of that profile and nothing of others").
 *
 * One place that knows every store a profile keeps, so deleting and resetting a profile can not miss one:
 * - files: `filesDir/profiles/<id>/` for a profile, the [OWN_FILES] at the top of `filesDir` for the main one
 *   (it keeps the paths from before profiles, so nothing moves on update);
 * - preference files: `<name>@p<id>` for a profile, [ProfilePrefs.isOwn] plain names for the main one;
 * - extensions, add-ons, plugins and repositories ([ProfileScope]);
 * - downloads (normal and private), Telegram (TDLib folders and hints), YouTube, AI and web sign-ins.
 *
 * A store kept per profile must be listed here; `ProfileDataTest` reads the sources and fails for a
 * `Profiles.file(...)` name that is missing from [OWN_FILES].
 */
object ProfileData {
    private const val TAG = "ProfileData"

    /**
     * Paths under `filesDir` that are the main profile's own (a name ending in "/" is a folder). Every other profile
     * has the same names under `filesDir/profiles/<id>/`.
     */
    val OWN_FILES: List<String> = Profiles.PROFILE_FILES + listOf(
        "intel/", "reading/", "manga/library.json", "novel/library.json",
        "ytg_cloud_index.json", "ytg_cloud_jobs", "ytg_cloud_thumbs/",
        "library_categories_video.json", "library_categories_reading.json",
        "title_art/", "title_notes.json", "next_vault.json", "anticipation.json",
        "manga_offline/", "manga_offline_books/", "novel_offline/",
        "manga/fork_seen.json", "novel/fork_seen.json", "fork/news.json", "fork/failures.json",
        // r62 (library lane): the player queue and the episode-alert ledger.
        "last_queue.json", "episode_alerts.json",
        // r63 item 7: the tracker send queue and MAL title links.
        "tracking_v2.json", "mal_links.json",
        // r70 moments (MomentBookmarks): the saved scene bookmarks, one list per profile.
        "moments.json",
    ).distinct()

    /** Pure: [rel] (a path under `filesDir`) is one of the main profile's own files, or inside one of its folders. */
    fun ownTopLevel(rel: String): Boolean {
        val r = rel.trimStart('/')
        return OWN_FILES.any { o ->
            val bare = o.trimEnd('/')
            r == bare || r.startsWith("$bare/") || r == "$bare.tmp" || r == "$bare.bad"
        }
    }

    /** The files of [id] on disk: its folder for a profile, the [OWN_FILES] for the main one. */
    fun wipeFiles(context: Context, id: String) {
        val files = context.applicationContext.filesDir
        if (id != Profiles.DEFAULT) { File(Profiles.root(context), id).deleteRecursively(); return }
        OWN_FILES.forEach { o ->
            val f = File(files, o.trimEnd('/'))
            runCatching { f.deleteRecursively() }
            // The copies SafeJsonFile keeps next to a file.
            listOf(File(f.path + ".tmp"), File(f.path + ".bad")).forEach { runCatching { it.delete() } }
        }
    }

    /**
     * Everything of profile [id] goes. [deleting]: the profile itself is gone too (its seed marks and extension
     * records are dropped); otherwise it is a reset: another profile starts again as a clone of the main profile's
     * sources and settings, the main profile starts with nothing. Nothing of another profile is touched.
     * Must not be called while holding [Profiles]' lock.
     */
    fun wipe(context: Context, id: String, deleting: Boolean) {
        val app = context.applicationContext
        val current = runCatching { Profiles.currentId(app) }.getOrDefault(Profiles.DEFAULT)
        // What the open profile holds in memory is dropped first (pending taste writes land, then go).
        if (id == current) runCatching {
            dev.asfakul.yumeiro.intel.TasteSignals.unload(); dev.asfakul.yumeiro.intel.Discovery.unload()
            dev.asfakul.yumeiro.intel.ai.AiContext.unload(); dev.asfakul.yumeiro.intel.ai.AssistantChats.unload()
            dev.asfakul.yumeiro.intel.ai.AiPersonal.unload(); dev.asfakul.yumeiro.intel.ai.AiSettings.unload()
        }
        // Downloads: their files, notices and workers. The main profile's are reachable only while it is open
        // (a reset of the open profile runs at the next start, see [ProfileReset]).
        step("private downloads") { dev.asfakul.yumeiro.online.download.PrivateDownloads.removeProfile(app, id) }
        if (id != Profiles.DEFAULT) step("downloads") { dev.asfakul.yumeiro.online.download.OnlineDownloads.removeProfile(app, id) }
        else if (id == current) step("downloads") {
            val d = dev.asfakul.yumeiro.online.download.OnlineDownloads
            d.ensureLoaded(app)
            d.items.value.filter { it.profile == Profiles.DEFAULT }.forEach { d.delete(app, it.id) }
        }
        step("files") { wipeFiles(app, id) }
        // Preference files: settings, data, extension settings and the SCOPED_PREFS ones.
        step("prefs") {
            if (id != Profiles.DEFAULT) {
                (Profiles.SCOPED_PREFS + ProfilePrefs.PER_PROFILE_TOO).forEach { n -> runCatching { ProfilePrefs.raw(app, "$n@p$id").edit().clear().commit(); app.deleteSharedPreferences("$n@p$id") } }
                if (deleting) ProfilePrefFiles.removeProfile(app, id) else ProfilePrefFiles.resetProfile(app, id)
            } else {
                ProfilePrefFiles.resetProfile(app, id)
                // The plain "online_settings" file is device-wide (tracker sign-ins, push); only the main profile's
                // adult switch in it is its own.
                wipeLocalAdultSwitch(app)
            }
        }
        step("secrets") { dev.asfakul.yumeiro.intel.ai.AiSettings.forgetProfile(app, id) }
        step("shorts keys") { dev.asfakul.yumeiro.shorts.RestShortsProviders.forgetProfile(app, id) } // r76 item 84
        step("youtube") { dev.asfakul.yumeiro.youtube.YtAccount.forgetProfile(app, id) }
        step("trackers") { dev.asfakul.yumeiro.online.OnlineSettings.forgetProfileSecrets(app, id) } // r63 item 7
        step("web") { forgetWeb(app, id, id == current) }
        step("extensions") { if (deleting) ProfileScope.dropProfile(app, id) else ProfileScope.resetProfile(app, id) }
        step("extension switches") { dev.asfakul.yumeiro.online.ExtensionManager.forgetProfileFlags(app, id) } // r63 item 7
        // Telegram / YTG Cloud: its TDLib folders and hints (its sealed key went with "telegram_account").
        // Off the caller's thread: closing TDLib can take a moment.
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            runCatching { dev.asfakul.yumeiro.online.telegram.td.TgAccounts.forgetProfile(app, id) }
        }
    }

    /** The main profile's adult switch (in the device-wide "online_settings" file). */
    fun wipeLocalAdultSwitch(context: Context) {
        ProfilePrefs.raw(context.applicationContext, "online_settings").edit().putBoolean("adult", false).commit()
    }

    /**
     * [id]'s WebView sign-ins. Another profile's live in their own folders ([ProfileWebView.forget]); the main
     * profile's are the plain WebView folder: emptied through the cookie store when it is open (a reset at start
     * runs before any WebView, so the folder is simply deleted then).
     */
    private fun forgetWeb(app: Context, id: String, open: Boolean) {
        if (id != Profiles.DEFAULT) { ProfileWebView.forget(app, id); return }
        if (!open) return // another profile's process can't reach the main profile's cookie store
        if (ProfileReset.atStart) {
            listOf(File(app.dataDir, "app_webview"), File(app.cacheDir, "WebView"), File(app.dataDir, "app_hws_webview"))
                .forEach { runCatching { it.deleteRecursively() } }
        } else android.os.Handler(android.os.Looper.getMainLooper()).post {
            runCatching { android.webkit.CookieManager.getInstance().removeAllCookies(null); android.webkit.CookieManager.getInstance().flush(); android.webkit.WebStorage.getInstance().deleteAllData() }
        }
    }

    /**
     * r62: leftovers of a profile that no longer exists (a delete interrupted by the app being killed, or a profile
     * list restored from a backup without it): its folder and its "@p<id>" preference files. Cheap (two folder
     * listings); runs at start.
     */
    fun sweepOrphans(context: Context) {
        val app = context.applicationContext
        // Only from a profile list that reads back cleanly: a damaged list must never cost a profile its data.
        val raw = runCatching { ProfilePrefs.raw(app, Profiles.PREFS).getString("list", null) }.getOrNull() ?: return
        val known = runCatching {
            val a = org.json.JSONArray(raw)
            (0 until a.length()).map { a.getJSONObject(it).getString("id") }.toSet() + Profiles.DEFAULT
        }.getOrNull() ?: return
        Profiles.root(app).listFiles()?.filter { it.isDirectory && it.name !in known }?.forEach {
            Log.i(TAG, "removing the files of a profile that is gone")
            it.deleteRecursively()
        }
        val dir = File(app.applicationInfo.dataDir, "shared_prefs")
        val gone = dir.listFiles()?.mapNotNull { f ->
            val n = f.name.removeSuffix(".xml")
            val at = n.lastIndexOf("@p")
            if (!f.name.endsWith(".xml") || at <= 0) null else n.substring(at + 2).takeIf { it.isNotEmpty() && it !in known && it.all(Char::isDigit) }
        }?.toSet().orEmpty()
        gone.forEach { id -> runCatching { ProfilePrefFiles.removeProfile(app, id) } }
    }

    private inline fun step(what: String, block: () -> Unit) {
        runCatching(block).onFailure { Log.w(TAG, "wipe $what: ${it.javaClass.simpleName}") }
    }
}
