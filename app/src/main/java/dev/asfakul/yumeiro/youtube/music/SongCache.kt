/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.youtube.music

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * r48 item 15 / 22-Dec item 17: YouTube Music songs you stream are cached, so a song heard once plays again with no
 * connection and shows under "Cached" on YouTube Music's home. A cached song is kept 15 days after its last play
 * (playing it again restarts the 15 days); a song left half-loaded is finished in the background ([SongCacheFill]).
 * "Cache played songs for offline" (Settings › Music & sound, default on) turns all of it off. Downloads stay
 * separate (never expire). The cache lives in the app's cache folder, so Android may still clear it when the phone
 * runs out of space; as a guard, the oldest songs also go first when free space falls under [MIN_FREE_BYTES].
 */
@OptIn(UnstableApi::class)
@Suppress("TooManyFunctions") // One owner of the song cache: its files, its 15-day rule and its switch.
object SongCache {
    const val RETENTION_MS = 15L * 24 * 60 * 60 * 1000
    const val MIN_FREE_BYTES = 500L * 1024 * 1024
    private const val KEY_PREFIX = "ym:"
    private const val PREFS = "ym_song_cache"
    private const val PREF_ON = "auto_cache"
    private const val PLAYED = "played:"
    private const val PREF_DAYS = "keep_days"
    private const val PREF_MAX_MB = "max_mb"
    /** 22-Dec item 17 (owner: full control): how long a song stays after its last play; 0 = until removed. */
    val KEEP_DAY_CHOICES = listOf(7, 15, 30, 0)
    /** The cache's size limit in MB; 0 = no limit (only the free-space guard). */
    val MAX_MB_CHOICES = listOf(0, 500, 1024, 2048, 5120)
    private const val MB = 1024L * 1024L

    @Volatile private var cache: SimpleCache? = null
    private val _changed = MutableStateFlow(0)
    /** Bumps when a song finishes caching or the cache is cleared, so lists can re-read [cachedIds]. */
    val changed: StateFlow<Int> = _changed.asStateFlow()

    fun keyFor(videoId: String) = KEY_PREFIX + videoId
    fun idOf(key: String): String? = key.takeIf { it.startsWith(KEY_PREFIX) }?.removePrefix(KEY_PREFIX)?.takeIf { it.isNotBlank() }

    fun get(context: Context): SimpleCache = cache ?: synchronized(this) {
        cache ?: SimpleCache(
            File(context.applicationContext.cacheDir, "ym_song_cache"),
            NoOpCacheEvictor(),
            StandaloneDatabaseProvider(context.applicationContext),
        ).also { cache = it; runCatching { prune(context, it, System.currentTimeMillis()) } }
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** "Cache played songs for offline" (default on). Off: songs stream and nothing new is cached. */
    fun isEnabled(context: Context): Boolean = prefs(context).getBoolean(PREF_ON, true)

    fun setEnabled(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(PREF_ON, on).apply()
        notifyChanged()
    }

    /** Days a song is kept after its last play (7 / 15 / 30; 0 = until removed). */
    fun keepDays(context: Context): Int = prefs(context).getInt(PREF_DAYS, 15)

    /** Sets [keepDays] and removes what ran out under the new rule. Disk work: off the main thread. */
    fun setKeepDays(context: Context, days: Int) {
        prefs(context).edit().putInt(PREF_DAYS, days.coerceAtLeast(0)).apply()
        prune(context)
        notifyChanged()
    }

    /** The size limit in MB (0 = no limit). */
    fun maxMb(context: Context): Int = prefs(context).getInt(PREF_MAX_MB, 0)

    /** Sets [maxMb] and trims the cache to it (least recently played first). Disk work: off the main thread. */
    fun setMaxMb(context: Context, mb: Int) {
        prefs(context).edit().putInt(PREF_MAX_MB, mb.coerceAtLeast(0)).apply()
        prune(context)
        notifyChanged()
    }

    /** A play of [videoId] now: its kept days start again; the size limit is applied (never to this song). */
    fun touch(context: Context, videoId: String, now: Long = System.currentTimeMillis()) {
        prefs(context).edit().putLong(PLAYED + videoId, now).apply()
        if (maxMb(context) > 0) runCatching { trimToLimit(context, get(context), keep = videoId) }
    }

    /** When [videoId] was last played (0 = never recorded). */
    fun lastPlayed(context: Context, videoId: String): Long = prefs(context).getLong(PLAYED + videoId, 0L)

    /** Pure: a song last played at [lastPlayed] has run out at [now]. */
    internal fun expired(lastPlayed: Long, now: Long, days: Int = 15): Boolean =
        days > 0 && lastPlayed > 0 && now - lastPlayed >= days * 24L * 60 * 60 * 1000

    /**
     * Pure: which songs go so that [sizes] (id to bytes) fits [limitBytes], least recently played ([played]) first,
     * never [keep]. Empty when it already fits or there is no limit.
     */
    internal fun overLimit(sizes: Map<String, Long>, played: Map<String, Long>, limitBytes: Long, keep: String? = null): List<String> {
        var total = sizes.values.sum()
        val out = mutableListOf<String>()
        if (limitBytes <= 0) return out
        for (id in sizes.keys.filter { it != keep }.sortedBy { played[it] ?: 0L }) {
            if (total <= limitBytes) break
            total -= sizes[id] ?: 0L
            out += id
        }
        return out
    }

    private fun trimToLimit(context: Context, c: SimpleCache, keep: String?): Int {
        val p = prefs(context)
        val ids = c.keys.toList().mapNotNull { idOf(it) }
        val sizes = ids.associateWith { c.getCachedBytes(keyFor(it), 0, Long.MAX_VALUE) }
        val gone = overLimit(sizes, ids.associateWith { p.getLong(PLAYED + it, 0L) }, maxMb(context) * MB, keep)
        if (gone.isEmpty()) return 0
        val e = p.edit()
        gone.forEach { runCatching { c.removeResource(keyFor(it)) }; e.remove(PLAYED + it) }
        e.apply()
        notifyChanged()
        return gone.size
    }

    /**
     * Removes songs not played for [keepDays] days (15 by default). A song cached before this rule (no play time yet)
     * gets its days from now. Over the [maxMb] limit, or when free space is short, the least recently played go
     * first. Disk work: off the main thread.
     */
    fun prune(context: Context, now: Long = System.currentTimeMillis()): Int = prune(context, get(context), now)

    private fun prune(context: Context, c: SimpleCache, now: Long): Int {
        val p = prefs(context)
        val e = p.edit()
        var removed = 0
        val ids = c.keys.toList().mapNotNull { k -> idOf(k)?.let { k to it } }
        val played = ids.associate { (_, id) -> id to p.getLong(PLAYED + id, 0L).takeIf { it > 0 } }
        val days = keepDays(context)
        ids.forEach { (k, id) ->
            val at = played[id]
            if (at == null) e.putLong(PLAYED + id, now)
            else if (expired(at, now, days)) { runCatching { c.removeResource(k) }; e.remove(PLAYED + id); removed++ }
        }
        val dir = File(context.applicationContext.cacheDir, "ym_song_cache")
        if (dir.usableSpace in 1 until MIN_FREE_BYTES) {
            ids.filter { (k, _) -> c.getCachedBytes(k, 0, Long.MAX_VALUE) > 0 }
                .sortedBy { (_, id) -> played[id] ?: now }
                .takeWhile { dir.usableSpace < MIN_FREE_BYTES }
                .forEach { (k, id) -> runCatching { c.removeResource(k) }; e.remove(PLAYED + id); removed++ }
        }
        e.apply()
        removed += trimToLimit(context, c, keep = null)
        if (removed > 0) notifyChanged()
        return removed
    }

    /** A cache-reading source for `mtyt://` songs whose misses go to [upstream] (which resolves the stream). */
    fun dataSource(context: Context, upstream: DataSource): CacheDataSource = CacheDataSource(
        get(context), upstream, androidx.media3.datasource.FileDataSource(),
        androidx.media3.datasource.cache.CacheDataSink(get(context), SINK_FRAGMENT_BYTES),
        CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR,
        null,
        { spec -> dev.asfakul.yumeiro.youtube.YouTubeAudioDataSource.videoIdOf(spec.uri)?.let(::keyFor) ?: spec.key ?: spec.uri.toString() },
    )

    private const val SINK_FRAGMENT_BYTES = 5L * 1024 * 1024

    /** True when the whole song [videoId] is in the cache (so it plays offline). */
    fun isComplete(context: Context, videoId: String): Boolean = complete(get(context), keyFor(videoId))

    private fun complete(c: SimpleCache, key: String): Boolean {
        val len = ContentMetadata.getContentLength(c.getContentMetadata(key))
        return len > 0 && c.getCachedBytes(key, 0, len) >= len
    }

    /** Ids of the songs cached in full. Disk work: call off the main thread. */
    fun cachedIds(context: Context): Set<String> {
        val c = get(context)
        return c.keys.mapNotNull { k -> idOf(k)?.takeIf { complete(c, k) } }.toSet()
    }

    /** Bytes the cache holds now. */
    fun sizeBytes(context: Context): Long = get(context).cacheSpace

    /** Bytes cached for song [videoId]. Disk work: off the main thread. */
    fun sizeOf(context: Context, videoId: String): Long = get(context).getCachedBytes(keyFor(videoId), 0, Long.MAX_VALUE)

    /** Removes one song from the cache. */
    fun remove(context: Context, videoId: String) {
        runCatching { get(context).removeResource(keyFor(videoId)) }
        prefs(context).edit().remove(PLAYED + videoId).apply()
        notifyChanged()
    }

    fun clear(context: Context) {
        val c = get(context)
        c.keys.toList().forEach { runCatching { c.removeResource(it) } }
        val p = prefs(context)
        p.edit().apply { p.all.keys.filter { it.startsWith(PLAYED) }.forEach(::remove) }.apply()
        notifyChanged()
    }

    /**
     * 22-Dec item 17: loads the rest of song [videoId] into the cache through [upstream] (which resolves the stream),
     * so a song left half-way still ends up whole. Blocking network and disk work.
     */
    fun fill(context: Context, videoId: String, upstream: DataSource) {
        val spec = androidx.media3.datasource.DataSpec(android.net.Uri.parse(dev.asfakul.yumeiro.youtube.YouTubeAudioDataSource.uriFor(videoId)))
        androidx.media3.datasource.cache.CacheWriter(dataSource(context, upstream), spec, null, null).cache()
        if (isComplete(context, videoId)) notifyChanged()
    }

    /** "12.3 MB" style size for the cache rows. Pure. */
    fun label(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        if (mb >= 1024) return String.format(java.util.Locale.US, "%.1f GB", mb / 1024.0)
        return if (mb >= 1) String.format(java.util.Locale.US, "%.1f MB", mb) else String.format(java.util.Locale.US, "%d KB", (bytes / 1024).coerceAtLeast(if (bytes > 0) 1 else 0))
    }

    fun notifyChanged() { _changed.value = _changed.value + 1 }
}
