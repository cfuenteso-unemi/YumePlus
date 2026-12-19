/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.backup

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import android.app.ActivityManager
import android.content.Context
import android.webkit.CookieManager
import dev.asfakul.yumeiro.network.NetworkClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Reset options, from gentle to complete. Cache and cookies are cleared on the spot; resets that
 * touch data the app holds in memory (history, settings, extensions) are staged and applied at
 * the next launch by [PendingRestore], the same safe path a restore takes. Every reset offers a
 * backup first.
 */
object ResetCenter {
    enum class Scope(val id: String, val label: String, val hint: String, val needsRestart: Boolean) {
        CACHE("cache", tr(R.string.clear_cache, "Clear cache"), tr(R.string.saved_pages_posters_and_temporary_files, "Saved pages, posters and temporary files. Everything loads fresh once"), false),
        COOKIES("cookies", tr(R.string.clear_cookies, "Clear cookies"), tr(R.string.website_sign_ins_and_cloudflare_checks, "Website sign-ins and Cloudflare checks. Some sources may ask for a check again"), false),
        HISTORY("history", tr(R.string.clear_watch_and_search_history, "Clear watch and search history"), "Continue watching, recent searches, play counts", true),
        SETTINGS("settings", tr(R.string.reset_settings, "Reset settings"), "Every switch back to default. Your library, sources and extensions stay", true),
        EXTENSIONS("extensions", tr(R.string.remove_all_extensions_and_sources, "Remove all extensions and sources"), "Extensions, repositories, playlists, servers, add-ons", true),
    }

    fun labelOf(id: String) = Scope.entries.firstOrNull { it.id == id }?.label?.lowercase()
        ?: dev.asfakul.yumeiro.profiles.ProfileReset.idsIn(listOf(id)).firstOrNull()?.let { "profile" } ?: id

    /**
     * r62 item 7 ("no shared data between profiles, ever"): a reset from the Reset centre is the open profile's.
     * Pure: a preference file another profile owns (its "@p<id>" files, or the main profile's own plain files when
     * another profile is open) is left alone. Device-wide files are reset as before.
     */
    internal fun prefOfOther(name: String, current: String, mainOwn: (String) -> Boolean): Boolean {
        val at = name.lastIndexOf("@p")
        if (at > 0) return name.substring(at + 2) != current
        return current != dev.asfakul.yumeiro.profiles.Profiles.DEFAULT && mainOwn(name)
    }

    private val sourceDirs = listOf("extensions", "tachiyomi", "js", "stremio", "streams", "servers")

    /** Clears caches now; returns the bytes freed. */
    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    suspend fun clearCache(context: Context): Long = withContext(Dispatchers.IO) {
        val c = context.applicationContext
        var freed = 0L
        // r31 §11: Telegram's folder is cleared through TDLib while it runs (deleting under an open TDLib breaks its
        // file database); every other cache folder is emptied on disk.
        val tg = File(c.cacheDir, "tg")
        val tgOpen = dev.asfakul.yumeiro.online.telegram.td.TgAccounts.openClient()
        if (tgOpen != null) freed += runCatching {
            dev.asfakul.yumeiro.online.telegram.td.TgCache.clear(c, tgOpen, dev.asfakul.yumeiro.online.telegram.td.TgAccounts.inUse())
        }.getOrDefault(0L)
        // r48 item 15: the song cache is open while the app runs; it is emptied through its index.
        val imageCache = coil.Coil.imageLoader(c).diskCache
        val imageDir = imageCache?.directory?.toFile()
        val songs = File(c.cacheDir, "ym_song_cache")
        freed += runCatching { val before = sizeOf(songs); dev.asfakul.yumeiro.youtube.music.SongCache.clear(c); before - sizeOf(songs) }.getOrDefault(0L)
        val videoCache = dev.asfakul.yumeiro.stream.VideoDiskCache
        freed += videoCache.clear(c)
        val videoDir = File(c.cacheDir, videoCache.PRIVATE_DIR)
        listOfNotNull(c.cacheDir, c.externalCacheDir, c.codeCacheDir.takeIf { false }).forEach { root ->
            root.listFiles()?.forEach { file ->
                if ((tgOpen != null && file == tg) || file == songs || file == videoDir) return@forEach
                val before = sizeOf(file)
                if (file == imageDir) imageCache?.clear() else file.deleteRecursively()
                freed += before - sizeOf(file)
            }
        }
        val data = dev.asfakul.yumeiro.cache.DataCache
        val dataBefore = data.bytesUsed()
        data.clearAll()
        dev.asfakul.yumeiro.sources.tachiyomi.AniyomiPlaybackPreferences.clearRecent()
        freed += dataBefore - data.bytesUsed()
        val storage = dev.asfakul.yumeiro.storage.StorageRoot
        storage.folderFile(c, "cache/${storage.CACHE_ASSETS}")?.listFiles()?.forEach { file ->
            val before = sizeOf(file)
            if (file == imageDir) {
                imageCache?.clear()
            } else if (file.name in setOf("image_cache", "manga_pages", "intel-meta", "lyrics_online")
                || file.name.startsWith("upcoming_") || file.name.startsWith("epg_")
            ) {
                file.deleteRecursively()
            }
            freed += before - sizeOf(file)
        }
        runCatching { dev.asfakul.yumeiro.sources.manga.MangaTranslate.clear(c) } // F-11: in-memory page translations too
        freed
    }

    fun clearCookies() {
        NetworkClient.cookies.clear()
        // WebView's cookie store wants the main thread on some Android versions.
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            runCatching { CookieManager.getInstance().removeAllCookies(null); CookieManager.getInstance().flush() }
        }
    }

    fun sizeOf(f: File): Long = if (f.isFile) f.length() else f.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    suspend fun cacheBytes(context: Context): Long = withContext(Dispatchers.IO) {
        val storage = dev.asfakul.yumeiro.storage.StorageRoot
        val persistent = storage.folderFile(context, "cache")
        listOfNotNull(context.cacheDir, context.externalCacheDir, persistent).sumOf { sizeOf(it) } +
            if (persistent == null) dev.asfakul.yumeiro.cache.DataCache.bytesUsed() else 0
    }

    /** Stages the data resets for the next launch. The caller makes a safety backup first, then restarts. */
    fun stage(context: Context, scopes: Set<Scope>) {
        scopes.filter { !it.needsRestart }.forEach { s -> if (s == Scope.COOKIES) clearCookies() }
        val staged = scopes.filter { it.needsRestart }.map { it.id }.toSet()
        if (staged.isNotEmpty()) PendingRestore.writePlan(context, PendingRestore.Plan(reset = staged))
    }

    /** Runs at launch, before anything loads (from [PendingRestore]). */
    internal fun applyNow(context: Context, ids: Set<String>) {
        // R17 (G9 S24): both resets go value by value through [PrefSections]. Before, "Reset
        // settings" cleared whole files, so playlists, favourites and resume points kept in the
        // player's files went with the switches, and the history reset left device resume points,
        // recently played songs, Jump back in and online searches behind.
        // r62 item 7: a staged "Reset profile" (ProfileReset): everything of that profile, nothing of another.
        dev.asfakul.yumeiro.profiles.ProfileReset.idsIn(ids).forEach { id -> runCatching { dev.asfakul.yumeiro.profiles.ProfileReset.applyAtStart(context, id) } }
        val current = runCatching { dev.asfakul.yumeiro.profiles.Profiles.currentId(context) }.getOrDefault(dev.asfakul.yumeiro.profiles.Profiles.DEFAULT)
        // r62 item 7: only the open profile's files and the device-wide ones (before: every profile's).
        val prefNames = Backup.prefsDir(context).listFiles()?.filter { it.extension == "xml" }?.map { it.nameWithoutExtension }
            ?.filter { Backup.prefIncluded(it) && !prefOfOther(it, current) { n -> dev.asfakul.yumeiro.profiles.ProfilePrefs.isMainOwnFile(context, n) } }.orEmpty()
        if ("history" in ids) {
            // B9: with the .tmp / .bad copies (a leftover .tmp was read back at the next start). r62: the open profile's.
            HistoryWipe.deleteFiles(context, current)
            prefNames.forEach { name -> removeWhere(context, name) { k -> PrefSections.isHistory(name, k) } }
            HistoryWipe.dropSearchCaches(context, live = false)
        }
        if ("extensions" in ids) resetExtensions(context, current)
        if ("settings" in ids) {
            // Library, sources and device-bound files (never in [prefNames]) survive; so do the
            // first-run guides, which would otherwise run again.
            val keep = setOf("setup_guide", "starter_extensions")
            prefNames.filter { it !in keep }.forEach { name ->
                removeWhere(context, name) { k -> PrefSections.sectionOf(name, k) == Backup.Section.SETTINGS }
            }
            // NBUG-13: the proxy settings went with mt_network; its sealed password goes too.
            context.getSharedPreferences(dev.asfakul.yumeiro.network.AppProxy.SECRET_PREFS, Context.MODE_PRIVATE).edit().clear().commit()
            // r58 item 33: the WireGuard tunnel goes down and its config goes too.
            runCatching { dev.asfakul.yumeiro.network.YuWireGuard.remove(context) }
        }
    }

    /** The "extensions" reset of the open profile [current]. */
    private fun resetExtensions(context: Context, current: String) {
        val files = context.filesDir
        val alone = runCatching { dev.asfakul.yumeiro.profiles.Profiles.all(context).size <= 1 }.getOrDefault(true)
        if (alone) {
            sourceDirs.forEach { d -> File(files, d).walkBottomUp().forEach { it.setWritable(true); it.delete() } }
            context.getSharedPreferences("tachiyomi_bridge", Context.MODE_PRIVATE).edit().clear().commit()
        } else {
            // r62 item 7: other profiles keep theirs; the open profile owns nothing any more (a file nobody else
            // has goes when its store is next read).
            runCatching { dev.asfakul.yumeiro.profiles.ProfileScope.removeAllOf(context, current) }
        }
        // r62: routed to the open profile's own file (ProfilePrefs).
        context.getSharedPreferences("provider_overrides", Context.MODE_PRIVATE).edit().clear().commit()
    }

    /** Erases everything, like a fresh install (Android closes the app). */
    fun eraseEverything(context: Context) {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        if (am?.clearApplicationUserData() != true) {
            // Fallback (should not happen): wipe our folders and restart.
            listOf(context.filesDir, context.cacheDir, Backup.prefsDir(context)).forEach { d -> d.listFiles()?.forEach { it.deleteRecursively() } }
            Restart.now(context)
        }
    }
}

private fun removeWhere(context: Context, name: String, test: (String) -> Boolean) {
    val p = dev.asfakul.yumeiro.profiles.ProfilePrefs.raw(context, name) // r41 item 57: the real file
    val gone = p.all.keys.filter(test)
    if (gone.isEmpty()) return
    val ed = p.edit()
    gone.forEach { ed.remove(it) }
    ed.commit()
}
