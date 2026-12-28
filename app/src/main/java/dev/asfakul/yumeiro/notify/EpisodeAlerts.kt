/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.notify

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * r62 item 11: which episodes of followed titles were already seen, notified and auto-downloaded, per profile.
 *
 * Before, a new-episode alert was keyed by the episode COUNT and the clock hour ("ep-<title>-<hour>"): two checks
 * across an hour boundary (periodic + Home + push wake-up + the alarm clock catch-up) could post the same episode
 * twice, and a source that renumbered (count down, then up) re-announced old episodes. Now every episode has its own
 * key (title + version + season/episode number), stored with the time it was first seen as UTC epoch ms, and is
 * written down BEFORE the notification is posted — a re-run, a crash after posting, or a timezone change can't post
 * it again. The times are UTC; only the screen turns them into local time.
 *
 * File: <profile>/episode_alerts.json, {"v":1,"e":{"<key>":{"t":<utc ms>,"n":1,"d":1,"w":1}}} (notified, downloaded, download waiting).
 */
object EpisodeAlerts {
    /** Entries no check listed for this long are forgotten (a title removed from the source / the list). */
    const val KEEP_MS = 180L * 24 * 3_600_000
    /** A missed auto-download (no Wi-Fi, low storage) is retried for this long after the episode was first seen. */
    const val DOWNLOAD_RETRY_MS = 7L * 24 * 3_600_000
    internal const val FILE = "episode_alerts.json"

    /** [waiting]: an auto-download was wanted but held (no Wi-Fi, low storage); retried for [DOWNLOAD_RETRY_MS]. */
    data class Entry(
        val firstSeenUtc: Long, val notified: Boolean = false, val downloaded: Boolean = false, val waiting: Boolean = false,
        // lastSeenUtc: the last check that still listed it; an episode a title still lists is never forgotten (nor re-announced).
        val lastSeenUtc: Long = firstSeenUtc,
    )

    /** One episode as the source lists it now: its [key] and place [index] in watch order. */
    data class Ep(val key: String, val index: Int)

    /** Unseen keys beyond the count's growth that still count as new (a swapped or re-added episode). */
    const val RENUMBER_SLACK = 2

    /** What a check found for one title: [fresh] never seen before; [toNotify] fresh and not yet announced. */
    data class Plan(val fresh: List<Ep>, val toNotify: List<Ep>, val retryDownload: List<Ep>, val seededOnly: Boolean)

    /** The key of one episode. Season/episode numbers when the source has them (stable across link tokens), else place. */
    fun episodeKey(titleKey: String, version: String, season: Int?, episode: Int?, index: Int): String =
        "$titleKey|$version|" + if (episode != null) "s${season ?: 0}e$episode" else "i$index"

    /**
     * Pure. [current]: the title's episodes now. A title seen for the first time is only written down ([seededOnly]),
     * except its last [newByCount] episodes, which the older count-based check already called new (so updating the app
     * does not lose an alert, nor floods one per old episode).
     */
    fun plan(ledger: Map<String, Entry>, titlePrefix: String, current: List<Ep>, newByCount: Int, now: Long): Plan {
        val known = ledger.keys.any { it.startsWith(titlePrefix) }
        val unseen = current.filter { it.key !in ledger }
        // A known title with many unseen keys at once was renumbered or re-keyed by its source, not given a new season
        // overnight: only as many as the count grew are new (the rest are written down quietly).
        val renumbered = known && unseen.size > newByCount.coerceAtLeast(0) + RENUMBER_SLACK
        val fresh = if (known && !renumbered) unseen else current.takeLast(newByCount.coerceAtLeast(0)).filter { it.key !in ledger }
        val retry = current.filter { e -> ledger[e.key]?.let { it.waiting && !it.downloaded && now - it.firstSeenUtc in 0..DOWNLOAD_RETRY_MS } == true }
        return Plan(fresh, fresh.filter { ledger[it.key]?.notified != true }, retry, seededOnly = !known && fresh.isEmpty())
    }

    // ---------------------------------------------------------------- store (per profile, one writer at a time)

    private var cache: Pair<String, MutableMap<String, Entry>>? = null

    @Synchronized
    fun snapshot(c: Context): Map<String, Entry> = HashMap(load(c))

    /**
     * Writes [seen] (first seen now, unless already known; last seen now) and marks [notified], then saves. Called
     * before the notification is posted.
     */
    @Synchronized
    fun record(c: Context, seen: Collection<String>, notified: Collection<String> = emptyList(), now: Long = System.currentTimeMillis()) {
        val m = load(c)
        seen.forEach { k -> m[k] = m[k]?.copy(lastSeenUtc = maxOf(now, m.getValue(k).lastSeenUtc)) ?: Entry(now) }
        notified.forEach { k -> m[k] = (m[k] ?: Entry(now)).copy(notified = true) }
        m.entries.removeAll { now - it.value.lastSeenUtc > KEEP_MS }
        save(c, m)
    }

    /** Auto-download of [keys]: [queued] true marks them downloaded; false marks them held (retried for a week). */
    @Synchronized
    fun markDownload(c: Context, keys: Collection<String>, queued: Boolean, now: Long = System.currentTimeMillis()) {
        if (keys.isEmpty()) return
        val m = load(c)
        keys.forEach { k -> m[k] = (m[k] ?: Entry(now)).let { if (queued) it.copy(downloaded = true, waiting = false) else it.copy(waiting = true) } }
        save(c, m)
    }

    private fun load(c: Context): MutableMap<String, Entry> {
        val profile = runCatching { dev.asfakul.yumeiro.profiles.Profiles.currentId(c) }.getOrDefault("")
        cache?.let { (p, m) -> if (p == profile) return m }
        val f = file(c)
        val m = if (f.isFile) decode(runCatching { f.readText() }.getOrDefault("")) else HashMap()
        cache = profile to m
        return m
    }

    private fun save(c: Context, m: Map<String, Entry>) = runCatching {
        val f = file(c); f.parentFile?.mkdirs()
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(encode(m))
        if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
    }

    @Synchronized
    internal fun resetForTests(c: Context? = null) { cache = null; c?.let { runCatching { file(it).delete() } } }

    internal fun encode(m: Map<String, Entry>): String = JSONObject().put("v", 1).put("e", JSONObject().apply {
        m.forEach { (k, e) -> put(k, JSONObject().put("t", e.firstSeenUtc).put("s", e.lastSeenUtc).put("n", e.notified.bit()).put("d", e.downloaded.bit()).put("w", e.waiting.bit())) }
    }).toString()

    internal fun decode(s: String): MutableMap<String, Entry> = runCatching {
        val o = JSONObject(s).optJSONObject("e") ?: return@runCatching HashMap<String, Entry>()
        val out = HashMap<String, Entry>()
        o.keys().forEach { k -> o.optJSONObject(k)?.let { e -> out[k] = Entry(e.optLong("t"), e.optInt("n") == 1, e.optInt("d") == 1, e.optInt("w") == 1, e.optLong("s", e.optLong("t"))) } }
        out
    }.getOrDefault(HashMap())
}

private fun Boolean.bit() = if (this) 1 else 0

private fun file(c: Context): File = dev.asfakul.yumeiro.profiles.Profiles.file(c, EpisodeAlerts.FILE)
