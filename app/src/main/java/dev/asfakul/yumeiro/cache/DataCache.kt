/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.cache

import android.content.Context
import dev.asfakul.yumeiro.online.OnlineLink
import dev.asfakul.yumeiro.online.OnlineSubtitle
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import android.util.Log
import dev.asfakul.yumeiro.storage.StorageRoot
import java.io.File
import java.security.MessageDigest
import dev.asfakul.yumeiro.storage.AppLog

/**
 * Round 12: what was loaded once is kept on the phone for a while, so Yumix, details pages and
 * searches open instantly instead of asking every extension again on each visit. Entries expire
 * on their own ([Settings.freshMs]); anything older than [Settings.keepDays] is cleared
 * automatically, and the folder never grows past [Settings.maxBytes]. Pull to refresh always
 * loads fresh.
 *
 * Stored in app-private files by default or in the selected persistent storage root. Plain JSON
 * text the app wrote itself; never code, never sign-in data.
 */
object DataCache {
    private const val TAG = "YuCache"
    internal const val DIR = "data_cache"
    @Volatile private var root: File? = null
    @Volatile private var sourceApp: Context? = null
    @Volatile private var fastRoot: File? = null
    private val fastNamespaces = setOf("manga_advisory", "detail", "facts", "facts_v2", "facts_v3", "facts_v4", "reading_facts", "age", "advisory", "title_snapshot", "facts_id", "facts_studios", "ratings")

    private fun fastFile(ns: String, file: File): File? =
        if (ns in fastNamespaces) fastRoot?.let { File(File(it, ns), file.name) } else null

    private fun saveFast(file: File?, text: String, stamp: Long) {
        if (file == null) return
        val temp = File(file.path + ".tmp")
        runCatching {
            file.parentFile?.mkdirs()
            if (text.length > 512 * 1024) {
                file.delete()
                return
            }
            temp.writeText(text)
            check(temp.setLastModified(stamp) && temp.renameTo(file))
        }.onFailure {
            temp.delete()
            file.delete()
            Log.w(TAG, "metadata", it)
        }
    }
    /**
     * In-memory copies, least recently used first. G12 X12-1: bounded by total size as well as by
     * count. Before, 48 entries of up to 4 MB text each had no total limit (UTF-16: up to ~380 MB),
     * on phones with a 192 MB heap. Pages bigger than a quarter of the budget are read from disk.
     */
    private val memory = LinkedHashMap<String, Pair<Long, String>>(64, 0.75f, true)
    private var memoryChars = 0L
    private const val MAX_MEMORY_ENTRIES = 48
    /** Test hook; otherwise read each time, because DataCache.init runs before DeviceClass.init. */
    internal var memoryBudgetOverride: Long? = null
    private val memoryBudgetChars: Long get() = memoryBudgetOverride ?: if (dev.asfakul.yumeiro.DeviceClass.lowEnd) 2_000_000L else 6_000_000L

    /** Call with the [memory] lock held. */
    private fun remember(mk: String, at: Long, v: String) {
        memory.remove(mk)?.let { memoryChars -= it.second.length }
        if (v.length > memoryBudgetChars / 4) return
        memory[mk] = at to v
        memoryChars += v.length
        val it = memory.entries.iterator()
        while ((memoryChars > memoryBudgetChars || memory.size > MAX_MEMORY_ENTRIES) && it.hasNext()) {
            val e = it.next(); it.remove(); memoryChars -= e.value.second.length
        }
    }

    internal fun memoryCharsForTests(): Long = synchronized(memory) { memoryChars }
    private val locks = Array(64) { Any() }
    private fun lockFor(f: File) = locks[f.path.hashCode() and (locks.size - 1)]
    @Volatile private var logger: ((String, String) -> Unit)? = null
    private fun log(step: String, detail: String) {
        logger?.invoke(step, detail)
    }

    /** User settings (in Settings → Backup, storage & reset). */
    object Settings {
        private const val PREFS = "data_cache"
        @Volatile private var p: android.content.SharedPreferences? = null
        fun init(c: Context) { if (p == null) p = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
        enum class Notice(val key: String, val seconds: Int) {
            ANIME("anime_notice_seconds", 5), MANGA("manga_notice_seconds", 4);

            fun read(get: (String, Int) -> Int) = get(key, seconds).coerceIn(1, 60)
            fun write(value: Int, put: (String, Int) -> Unit) = put(key, value.coerceIn(1, 60))
        }
        fun duration(notice: Notice) = notice.read { key, fallback -> p?.getInt(key, fallback) ?: fallback }
        fun duration(notice: Notice, seconds: Int) = notice.write(seconds) { key, value ->
            p?.edit()?.putInt(key, value)?.apply()
        }
        fun fresh(age: Long?, force: Boolean, interval: Long = freshMs) =
            !force && age != null && age >= 0L && age < interval

        val enabled: Boolean get() = p?.getBoolean("enabled", true) ?: true
        /** How long a saved page counts as fresh (default 6 hours). */
        val freshHours: Int get() = p?.getInt("fresh_hours", 6) ?: 6
        val freshMs: Long get() = freshHours * 3_600_000L
        /** Saved pages older than this are deleted (default 7 days). */
        val keepDays: Int get() = p?.getInt("keep_days", 7) ?: 7
        /** Website cookies are cleared this often (0 = never; default 30 days). */
        val cookieDays: Int get() = p?.getInt("cookie_days", 30) ?: 30
        val maxBytes: Long get() = (p?.getInt("max_mb", 128) ?: 128) * 1024L * 1024
        fun set(enabled: Boolean? = null, freshHours: Int? = null, keepDays: Int? = null, cookieDays: Int? = null, maxMb: Int? = null) {
            val e = p?.edit() ?: return
            enabled?.let { e.putBoolean("enabled", it) }
            freshHours?.let { e.putInt("fresh_hours", it.coerceIn(1, 24 * 7)) }
            keepDays?.let { e.putInt("keep_days", it.coerceIn(1, 60)) }
            cookieDays?.let { e.putInt("cookie_days", it.coerceIn(0, 365)) }
            maxMb?.let { e.putInt("max_mb", it.coerceIn(16, 2048)) }
            e.apply()
        }
        internal var lastJanitor: Long
            get() = p?.getLong("last_janitor", 0) ?: 0
            set(v) { p?.edit()?.putLong("last_janitor", v)?.apply() }
        /** G2 E12 / ST-22: pages saved at or before this moment count as gone ([invalidateAll]). */
        internal var clearedAt: Long
            get() = p?.getLong("cleared_at", 0) ?: 0
            set(v) { p?.edit()?.putLong("cleared_at", v)?.apply() }
        internal fun invalidated(ns: String) = p?.getLong("invalidated:$ns", 0L) ?: 0L
        internal fun invalidate(ns: String, stamp: Long) {
            p?.edit()?.putLong("invalidated:$ns", stamp)?.apply()
        }
        internal var lastCookieClear: Long
            get() = p?.getLong("last_cookie_clear", 0) ?: 0
            set(v) { p?.edit()?.putLong("last_cookie_clear", v)?.apply() }
    }

    /** In-memory copy of [Settings.clearedAt] (read on every lookup). */
    @Volatile private var clearedAt = 0L
    private val clearer = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "yu-cache-clear").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }
    }

    @Synchronized
    fun init(context: Context) {
        val app = context.applicationContext
        if (logger == null) logger = { step, detail -> AppLog.cache(app, step, detail) }
        Settings.init(app)
        sourceApp = app
        fastRoot = File(app.cacheDir, "metadata")
        if (clearedAt == 0L) clearedAt = Settings.clearedAt
        if (root == null) {
            val target = StorageRoot.dataCacheFolder(app) ?: File(app.filesDir, DIR)
            log("raíz", target.path)
            val transient = File(app.cacheDir, DIR)
            if (transient.exists() && transient.canonicalFile != target.canonicalFile) {
                runCatching { copyMissing(transient, target) }
                    .onFailure { Log.w(TAG, "Couldn't preserve transient cache files", it) }
            }
            root = target.apply { mkdirs() }
        }
    }

    /** Moves cache data to storage that Android's system-level "clear cache" action preserves. */
    @Synchronized
    fun usePersistentRoot(context: Context) {
        val app = context.applicationContext
        val target = StorageRoot.dataCacheFolder(app) ?: File(app.filesDir, DIR)
        val current = root ?: File(app.filesDir, DIR)
        if (current.canonicalFile != target.canonicalFile) {
            copyMissing(current, target)
            copyMissing(File(app.cacheDir, DIR), target)
            root = target
            log("migración", "$current → $target")
            clearMemory()
        }
    }

    private fun isManagedCacheFolder(file: File): Boolean =
        file.name == ".nomedia" || file.name == "trailers" || file.name == StorageRoot.CACHE_ASSETS || file.name == StorageRoot.CACHE_VIDEO

    private fun copyMissing(source: File, target: File) {
        if (!source.exists() || source.canonicalFile == target.canonicalFile) return
        if (source.isDirectory) {
            check(target.isDirectory || target.mkdirs()) { "No se pudo crear ${target.absolutePath}." }
            source.listFiles()?.filterNot(::isManagedCacheFolder)
                ?.forEach { child -> copyMissing(child, File(target, child.name)) }
                ?: error("No se pudo leer ${source.absolutePath}.")
        } else if (!target.exists() && source.extension == "json" && source.lastModified() > clearedAt) {
            check(target.parentFile?.isDirectory == true || target.parentFile?.mkdirs() == true) {
                "No se pudo crear la carpeta de ${target.absolutePath}."
            }
            val staged = File.createTempFile("migration-", ".tmp", target.parentFile)
            try {
                source.copyTo(staged, overwrite = true)
                check(staged.setLastModified(source.lastModified())) { "Fecha de caché: $target" }
                if (!target.exists()) check(staged.renameTo(target)) { "Migración de caché: $target" }
            } finally {
                staged.delete()
            }
        }
    }

    internal fun fileFor(ns: String, key: String): File? {
        val r = root ?: return null
        val h = MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }
        return File(File(r, ns.filter { it.isLetterOrDigit() || it == '_' }), "$h.json")
    }

    /** The saved text for [key] when it's younger than [maxAgeMs], else null. */
    fun read(ns: String, key: String, maxAgeMs: Long = Settings.freshMs): String? {
        if (!Settings.enabled) return null
        val now = System.currentTimeMillis()
        val mk = "$ns|$key"
        fun cached() = synchronized(memory) { memory[mk] }?.let { (at, v) ->
            v.takeIf { at > maxOf(clearedAt, Settings.invalidated(ns)) && now - at in -1L..maxAgeMs }
        }
        cached()?.let { return it }
        val f = fileFor(ns, key) ?: return null
        return synchronized(lockFor(f)) {
            cached()?.let { return it }
            runCatching {
                val fast = fastFile(ns, f)
                val source = fast?.takeIf { it.isFile && now - it.lastModified() <= Settings.keepDays * 86_400_000L } ?: f
                if (!source.isFile) {
                    log("miss", f.path)
                    return null
                }
                val at = source.lastModified()
                if (at <= maxOf(clearedAt, Settings.invalidated(ns)) || now - at !in -1L..maxAgeMs) {
                    log("caducada", "$f edad=${now - at}ms")
                    return null
                }
                val text = source.readText()
                val nl = text.indexOf('\n')
                if (nl < 0 || text.substring(0, nl) != key.take(512)) {
                    log("inválida", f.path)
                    return null
                }
                val value = text.substring(nl + 1)
                if (source == f) saveFast(fast, text, at)
                if (at <= maxOf(clearedAt, Settings.invalidated(ns))) return null
                synchronized(memory) { remember(mk, at, value) }
                log("lectura local", f.path)
                value
            }.onFailure { log("error de lectura", "$f $it") }.getOrNull()
        }
    }

    /** Age of the saved entry in ms, or null when there is none. */
    fun ageOf(ns: String, key: String): Long? = fileFor(ns, key)?.takeIf { it.isFile && it.lastModified() > maxOf(clearedAt, Settings.invalidated(ns)) }?.let { System.currentTimeMillis() - it.lastModified() }

    fun write(ns: String, key: String, value: String) {
        if (ns in fastNamespaces && value.trim() in setOf("", "-", "[]", "{}", "null")) return
        if (!Settings.enabled || value.length > 4 * 1024 * 1024) return
        val f = fileFor(ns, key) ?: return
        synchronized(lockFor(f)) {
            val record = key.take(512) + "\n" + value
            val stamp = maxOf(System.currentTimeMillis(), clearedAt + 1, Settings.invalidated(ns) + 1)
            saveFast(fastFile(ns, f), record, stamp)
            val tmp = File(f.parentFile, f.name + ".tmp")
            runCatching {
                f.parentFile?.mkdirs()
                tmp.writeText(record)
                val cutoff = maxOf(clearedAt, Settings.invalidated(ns))
                if (tmp.lastModified() <= cutoff) check(tmp.setLastModified(cutoff + 1))
                check(tmp.renameTo(f)) { "No se pudo guardar $f" }
                synchronized(memory) { remember("$ns|$key", f.lastModified(), value) }
                log("escritura", "$f chars=${value.length}")
            }.onFailure {
                tmp.delete()
                log("error de escritura", "$f $it")
                Log.w(TAG, "write $ns", it)
            }
        }
    }

    fun remove(ns: String, key: String) {
        val f = fileFor(ns, key) ?: return
        synchronized(lockFor(f)) {
            synchronized(memory) { memory.remove("$ns|$key")?.let { memoryChars -= it.second.length } }
            fastFile(ns, f)?.delete()
            log("eliminar", "$f ok=${!f.exists() || f.delete()}")
        }
    }

    /** Drops every saved entry of [ns] (memory now, files on the background thread). FE-7b: account change. */
    fun dropNamespace(ns: String, immediate: Boolean = false) {
        val stamp = System.currentTimeMillis()
        Settings.invalidate(ns, stamp)
        synchronized(memory) { memory.keys.filter { it.startsWith("$ns|") }.forEach { k -> memory.remove(k)?.let { memoryChars -= it.second.length } } }
        val dir = root?.let { File(it, ns.filter { c -> c.isLetterOrDigit() || c == '_' }) } ?: return
        log("invalidar", dir.path)
        val cleanup = Runnable {
            runCatching {
                if (ns in fastNamespaces) fastRoot?.let { root ->
                    File(root, ns).listFiles()?.filter { it.lastModified() <= stamp }?.forEach { it.delete() }
                }
                dir.listFiles()?.forEach { f ->
                    synchronized(lockFor(f)) {
                        if (f.isFile && f.lastModified() <= stamp) f.delete()
                    }
                }
            }.onFailure { log("error de invalidación", "$dir $it") }
        }
        if (immediate) cleanup.run() else clearer.execute(cleanup)
    }

    internal fun namespaceSizes(): Map<String, Long>? = root?.let { dir ->
        dir.listFiles()?.filter { it.isDirectory && !isManagedCacheFolder(it) }
            ?.associate { folder -> folder.name to dataFiles(folder).sumOf(File::length) }
    }

    fun clearMemory() = synchronized(memory) { memory.clear(); memoryChars = 0 }

    /** Deletes everything now, on the calling thread. For background callers and tests; the UI uses [invalidateAll]. */
    fun clearAll() {
        clearMemory()
        sourceApp?.let { EpisodeSources.clear(it, Long.MAX_VALUE) }
        fastRoot?.deleteRecursively()
        root?.listFiles()?.filterNot(::isManagedCacheFolder)?.forEach { it.deleteRecursively() }
        log("limpieza", "$root")
    }

    /**
     * G2 E12 / ST-22: drops every saved page at once without touching the disk on the calling
     * thread. UI actions (adult content switch, extension changes, sign-in, restore) called
     * [clearAll] on the main thread, which deleted up to [Settings.maxBytes] of files there.
     * Now: a stamp makes every page saved until this moment a miss right away (memory and disk,
     * kept across restarts), and the files are deleted on a background thread. Pages saved after
     * the stamp are kept.
     */
    fun invalidateAll() {
        val stamp = System.currentTimeMillis().coerceAtLeast(clearedAt + 1)
        clearedAt = stamp
        Settings.clearedAt = stamp // apply(): saved off the calling thread
        clearMemory()
        log("invalidación global", "$root stamp=$stamp")
        clearer.execute {
            runCatching {
                sourceApp?.let { EpisodeSources.clear(it, stamp) }
                listOfNotNull(root, fastRoot).forEach { dataFiles(it).forEach { f ->
                    synchronized(lockFor(f)) { if (f.lastModified() <= stamp) f.delete() }
                } }
            }.onFailure { Log.w(TAG, "clear", it) }
        }
    }

    /** Test hook: waits until background deletes queued so far are done. */
    internal fun awaitClearForTests() { clearer.submit {}.get(30, java.util.concurrent.TimeUnit.SECONDS) }

    private fun dataFiles(root: File) = root.walkTopDown()
        .onEnter { it == root || !isManagedCacheFolder(it) }
        .filter { it.isFile && it.name != ".nomedia" }

    fun bytesUsed(): Long = root?.let { dataFiles(it).sumOf(File::length) } ?: 0

    /**
     * Deletes entries older than [keepMs], then the oldest ones until the folder fits [maxBytes].
     * Cheap; runs at most every few hours. Returns the bytes freed.
     */
    fun purge(keepMs: Long = Settings.keepDays * 86_400_000L, maxBytes: Long = Settings.maxBytes, now: Long = System.currentTimeMillis()): Long {
        val r = root ?: return 0
        val files = (dataFiles(r) + fastRoot?.let { dataFiles(it) }.orEmpty()).filterNot { it.extension == "tmp" && now - it.lastModified() <= 60_000L }.toMutableList()
        var freed = 0L
        // G12 X12-2: a fresh .tmp is a write in progress (deleting it lost that page); only stale ones go.
        val gone = clearedAt
        files.removeAll { f -> (now - f.lastModified() > keepMs || f.lastModified() <= gone || (f.name.endsWith(".tmp") && now - f.lastModified() > 60_000L)).also { old -> if (old) { freed += f.length(); f.delete() } } }
        var total = files.sumOf { it.length() }
        if (total > maxBytes) {
            for (f in files.sortedBy { it.lastModified() }) {
                if (total <= maxBytes) break
                total -= f.length(); freed += f.length(); f.delete()
            }
        }
        if (freed > 0) {
            clearMemory()
            log("purga", "$r bytes=$freed")
        }
        return freed
    }

    /** Runs the time limits: old pages and (when due) website cookies. Called at app start. */
    fun runJanitor(context: Context, now: Long = System.currentTimeMillis()) {
        StorageRoot.ensureCacheMarker(context)
        init(context)
        if (now - Settings.lastJanitor > 3 * 3_600_000L) {
            runCatching { purge(now = now) }
            Settings.lastJanitor = now
        }
        val days = Settings.cookieDays
        if (days > 0) {
            val last = Settings.lastCookieClear
            if (last == 0L) Settings.lastCookieClear = now
            else if (now - last > days * 86_400_000L) {
                runCatching { dev.asfakul.yumeiro.backup.ResetCenter.clearCookies() }
                Settings.lastCookieClear = now
            }
        }
    }
}

/** Bearer URLs and request headers must never enter SAF, logs or Android backups.
 * All access (including removal) runs on the same serial IO dispatcher. */
internal object EpisodeSources {
    val io = Dispatchers.IO.limitedParallelism(1)
    const val TTL = 30 * 60_000L
    private const val MAX_ENTRY = 256 * 1024
    private val memory = LinkedHashMap<String, Entry>(32, 0.75f, true)
    data class Entry(val link: OnlineLink, val subs: List<OnlineSubtitle>, val saved: Long, val expires: Long) {
        fun valid(now: Long) = now >= saved && now < expires && expires - saved in 1..TTL
        fun stale(now: Long) = expires - now <= (expires - saved) / 5
    }

    fun key(vararg parts: String): String = MessageDigest.getInstance("SHA-256")
        .digest(parts.joinToString("") { it.length.toString() + ":" + it }.toByteArray())
        .joinToString("") { "%02x".format(it) }

    private fun file(app: Context, key: String) = File(File(app.noBackupFilesDir, "episode_sources"), key)
    private fun remember(key: String, entry: Entry) {
        memory[key] = entry
        if (memory.size > 32) memory.remove(memory.keys.first())
    }
    @Synchronized
    fun remove(app: Context, key: String) {
        memory.remove(key)
        runCatching { file(app, key).delete() }
    }

    private fun JSONObject.headers(): Map<String, String> = getJSONObject("headers").let { obj ->
        obj.keys().asSequence().associateWith { obj.getString(it) }
    }

    @Synchronized
    fun clear(app: Context, stamp: Long) {
        memory.entries.removeAll { it.value.saved <= stamp }
        file(app, "pending").parentFile?.listFiles()?.forEach { if (it.lastModified() <= stamp) it.delete() }
    }

    @Synchronized
    fun get(app: Context, key: String): Entry? {
        if (!DataCache.Settings.enabled) return null
        val cutoff = DataCache.Settings.clearedAt
        val now = System.currentTimeMillis()
        memory[key]?.let { if (it.saved > cutoff && it.valid(now)) return it }
        return runCatching {
            val path = file(app, key)
            require(path.length() in 1L..MAX_ENTRY.toLong())
            val obj = JSONObject(path.readText())
            val link = with(obj) {
                OnlineLink(getString("name"), getString("source"), getString("url"),
                    optString("referer").ifBlank { null }, getInt("quality"), getBoolean("hls"),
                    getBoolean("dash"), headers(), audioUnknown = optBoolean("unknown"),
                    providerVersion = optString("version").ifBlank { null })
            }
            require(link.url.startsWith("https://") || link.url.startsWith("http://"))
            val subs = obj.getJSONArray("subs")
            Entry(link, List(subs.length()) { i ->
                with(subs.getJSONObject(i)) { OnlineSubtitle(getString("language"), getString("url"), headers()) }
            }, obj.getLong("saved"), obj.getLong("expires")).also {
                require(it.saved > cutoff && it.valid(now))
                remember(key, it)
                path.setLastModified(now)
            }
        }.onFailure { remove(app, key) }.getOrNull()
    }

    private val expiry = Regex("""[?&](?:expire|expires|exp)=(\d{10})(?:&|$)""", RegexOption.IGNORE_CASE)
    @Synchronized
    fun put(app: Context, key: String, link: OnlineLink, subs: List<OnlineSubtitle>, diskSafe: Boolean) {
        if (!DataCache.Settings.enabled || link.drm != null || link.via != null || link.audioTracks.isNotEmpty() || link.audioOnly ||
            !(link.url.startsWith("https://") || link.url.startsWith("http://"))) return
        val now = System.currentTimeMillis()
        val until = expiry.find(link.url)?.groupValues?.get(1)?.toLongOrNull()?.times(1000L)
        val entry = Entry(link, subs.filterNot { it.auto }, now, minOf(now + TTL, until ?: Long.MAX_VALUE))
        if (!entry.valid(now)) return
        remember(key, entry)
        runCatching {
            val path = file(app, key)
            if (!diskSafe) { path.delete(); return }
            val json = JSONObject().put("saved", now).put("expires", entry.expires)
                .put("url", link.url).put("headers", JSONObject(link.headers)).put("referer", link.referer)
                .put("source", link.source).put("name", link.name).put("quality", link.quality)
                .put("hls", link.isHls).put("dash", link.isDash).put("unknown", link.audioUnknown)
                .put("version", link.providerVersion).put("subs", JSONArray().apply {
                    entry.subs.forEach { put(JSONObject().put("language", it.language).put("url", it.url)
                        .put("headers", JSONObject(it.headers))) }
                }).toString().toByteArray()
            if (json.size > MAX_ENTRY) { path.delete(); return }
            val dir = requireNotNull(path.parentFile)
            dir.mkdirs()
            val tmp = File(dir, "pending")
            tmp.writeBytes(json)
            check(tmp.renameTo(path))
            var bytes = 0L
            dir.listFiles()?.sortedByDescending { it.lastModified() }?.forEach {
                bytes += it.length()
                if (bytes > 8L * 1024 * 1024 || now - it.lastModified() > TTL) it.delete()
            }
        }
    }
}
