/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.intel

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * 22-Dec items 60-E / 61: a small on-device music taste profile, per profile, never uploaded.
 *
 * - A song played to the end (or repeated) is a positive signal for the song and its artist.
 * - A song skipped in its first 5 seconds is a weak negative (the song more than the artist).
 * - Music searches are kept (last 20) as seeds.
 * - Incognito (the private session, item 62-D) records nothing.
 *
 * The Mix page's "Because you play ..." seeds come from [seeds]: the artists with the best score, minus artists the
 * user said Don't recommend (Interest creator weight LESS), plus artists marked Recommend more first.
 */
object MusicTaste {
    const val SKIP_MS = 5_000L
    private const val MAX_ARTISTS = 300
    private const val MAX_SONGS = 1_000
    private const val MAX_SEARCHES = 20

    enum class Outcome { STARTED, FINISHED, REPEATED, SKIPPED_EARLY }

    data class Profile(
        val artists: Map<String, Int> = emptyMap(),
        val names: Map<String, String> = emptyMap(),
        val songs: Map<String, Int> = emptyMap(),
        val searches: List<String> = emptyList(),
    )

    @Volatile private var cached: Pair<String, Profile>? = null

    fun profile(c: Context): Profile {
        val name = dev.asfakul.yumeiro.profiles.Profiles.prefsName(c, TASTE_PREFS)
        cached?.takeIf { it.first == name }?.let { return it.second }
        val p = runCatching { decode(JSONObject(tasteFile(c).getString("p", "{}") ?: "{}")) }.getOrDefault(Profile())
        cached = name to p
        return p
    }

    private fun save(c: Context, p: Profile) {
        cached = dev.asfakul.yumeiro.profiles.Profiles.prefsName(c, TASTE_PREFS) to p
        tasteFile(c).edit().putString("p", encode(p).toString()).apply()
    }

    /** Pure: the profile after one song outcome. */
    fun apply(p: Profile, songKey: String, artist: String, o: Outcome): Profile {
        val (song, art) = when (o) {
            Outcome.STARTED -> 0 to 1
            Outcome.FINISHED -> 2 to 1
            Outcome.REPEATED -> 3 to 2
            Outcome.SKIPPED_EARLY -> -2 to -1
        }
        val a = fold(artist).takeIf { it.isNotEmpty() && it != "<unknown>" && it != "unknown artist" }
        val songs = if (song == 0) p.songs else bump(p.songs, songKey, song, MAX_SONGS)
        val artists = if (a == null) p.artists else bump(p.artists, a, art, MAX_ARTISTS)
        val names = if (a == null) p.names else (p.names + (a to artist.trim())).filterKeys { it in artists }
        return p.copy(songs = songs, artists = artists, names = names)
    }

    fun record(c: Context, songKey: String, artist: String, o: Outcome) {
        if (dev.asfakul.yumeiro.security.Privacy.incognito.value || songKey.isBlank()) return
        runCatching { save(c, apply(profile(c), songKey, artist, o)) }
    }

    fun searched(c: Context, q: String) {
        if (dev.asfakul.yumeiro.security.Privacy.incognito.value) return
        val t = q.trim().takeIf { it.length >= 2 } ?: return
        val p = profile(c)
        save(c, p.copy(searches = (listOf(t) + p.searches.filterNot { it.equals(t, true) }).take(MAX_SEARCHES)))
    }

    /** 62-E: Clear all music history also clears this profile. */
    fun clear(c: Context) { save(c, Profile()) }

    /** Pure: how an outcome is classified from how long the song played and why it ended. */
    fun outcome(playedMs: Long, ended: Boolean, repeated: Boolean): Outcome = when {
        repeated -> Outcome.REPEATED
        ended -> Outcome.FINISHED
        playedMs in 0 until SKIP_MS -> Outcome.SKIPPED_EARLY
        else -> Outcome.STARTED
    }

    /**
     * Pure: up to [max] seed artists. Recommend more ([more]) first, then the best positive score, then [fallback]
     * (the old most-played order); never one in [less] (Don't recommend) or with a negative score.
     */
    fun seeds(p: Profile, fallback: List<String>, more: Set<String>, less: Set<String>, max: Int): List<String> {
        val blocked = less.map { fold(it) }.toSet()
        val scored = p.artists.entries.filter { it.value > 0 }.sortedByDescending { it.value }.map { p.names[it.key] ?: it.key }
        val negative = p.artists.filterValues { it < 0 }.keys
        return (more.toList() + scored + fallback)
            .filter { fold(it) !in blocked && fold(it) !in negative && it.isNotBlank() }
            .distinctBy { fold(it) }.take(max)
    }

    internal fun encode(p: Profile): JSONObject = JSONObject()
        .put("a", JSONObject().apply { p.artists.forEach { (k, v) -> put(k, v) } })
        .put("n", JSONObject().apply { p.names.forEach { (k, v) -> put(k, v) } })
        .put("s", JSONObject().apply { p.songs.forEach { (k, v) -> put(k, v) } })
        .put("q", JSONArray(p.searches))

    internal fun decode(o: JSONObject): Profile {
        fun ints(j: JSONObject?) = j?.keys()?.asSequence()?.associateWith { j.optInt(it) }.orEmpty()
        val n = o.optJSONObject("n")
        val q = o.optJSONArray("q")
        return Profile(
            artists = ints(o.optJSONObject("a")),
            names = n?.keys()?.asSequence()?.associateWith { n.optString(it) }.orEmpty(),
            songs = ints(o.optJSONObject("s")),
            searches = (0 until (q?.length() ?: 0)).map { q?.optString(it).orEmpty() },
        )
    }
}

private const val TASTE_CAP = 100
private const val TASTE_PREFS = "music_taste"
private fun tasteFile(c: Context) = c.applicationContext.getSharedPreferences(dev.asfakul.yumeiro.profiles.Profiles.prefsName(c, TASTE_PREFS), Context.MODE_PRIVATE)
private fun fold(s: String) = s.trim().lowercase()

private fun bump(m: Map<String, Int>, k: String, d: Int, max: Int): Map<String, Int> {
    val next = m + (k to ((m[k] ?: 0) + d).coerceIn(-TASTE_CAP, TASTE_CAP))
    return if (next.size <= max) next else next.entries.sortedByDescending { kotlin.math.abs(it.value) }.take(max).associate { it.key to it.value }
}
