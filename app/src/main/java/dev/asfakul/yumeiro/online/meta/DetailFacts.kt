/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.meta

import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineKind
import dev.asfakul.yumeiro.online.OnlineNextAiring
import java.util.Locale

/**
 * R28-47 (owner: "Yumeiro can't show all stream details"): the rows of the About card that come from the
 * extension's own answer — status, next episode, other names, episode and season counts, audio versions and the
 * sites the source links the title to. They show at once (no network), before the free sources (TitleFacts) add
 * release date, country, companies and the rest. Pure, unit-tested.
 */
object DetailFacts {

    /** Status label: "Ongoing", "Completed" or "Coming soon", or null. */
    fun statusLabel(d: OnlineDetail): String? = when {
        d.comingSoon -> tr(R.string.dt_coming_soon, "Coming soon")
        d.status.equals("Ongoing", ignoreCase = true) -> tr(R.string.dt_ongoing, "Ongoing")
        d.status.equals("Completed", ignoreCase = true) -> tr(R.string.dt_completed, "Completed")
        else -> d.status?.takeIf { it.isNotBlank() }
    }

    /** "Episode 5 · Tue, 3 Dec, 18:00 · in 2 days" (local time), or null when it already aired. */
    fun nextAiringText(n: OnlineNextAiring?, nowMs: Long, locale: Locale = Locale.getDefault(), zone: java.util.TimeZone = java.util.TimeZone.getDefault()): String? {
        n ?: return null
        val at = n.unixTime * 1000
        if (at <= nowMs - 6 * HOUR) return null
        val ep = listOfNotNull(n.season?.takeIf { it > 0 }?.let { "S$it" }, "E${n.episode}").joinToString("")
        val fmt = java.text.SimpleDateFormat("EEE, d MMM, HH:mm", locale).apply { timeZone = zone }
        return tr(R.string.dt_episode_at, "Episode %1\$s · %2\$s", ep, fmt.format(java.util.Date(at))) + " · " + relative(at - nowMs)
    }

    /** "in 2 days", "in 5 h", "in 20 min" or "now". */
    fun relative(ms: Long): String = when {
        ms <= 0 -> tr(R.string.dt_now, "now")
        ms >= 2 * DAY -> tr(R.string.dt_in_days, "in %1\$d days", (ms / DAY).toInt())
        ms >= HOUR -> tr(R.string.dt_in_hours, "in %1\$d h", (ms / HOUR).toInt())
        else -> tr(R.string.dt_in_minutes, "in %1\$d min", (ms / MINUTE).toInt().coerceAtLeast(1))
    }

    internal fun certificate(official: String?, local: String?): String? =
        AgeRating.normalized(official) ?: AgeRating.normalized(local)

    /** "Sub 24 · Dub 12" (each version's episode count), or "24" for one version. */
    fun episodeCounts(d: OnlineDetail): String? {
        val counts = d.episodes.filterValues { it.isNotEmpty() }.map { (v, l) -> v to l.size }
        if (counts.isEmpty()) return null
        if (counts.size == 1) return counts.first().second.toString()
        return counts.joinToString(" · ") { (v, n) -> "${v.ifBlank { "Default" }} $n" }
    }

    /** Known ids → readable site names, in a stable order (MAL, AniList, Kitsu, Simkl, Trakt, IMDb, TMDB, …). */
    fun linkedSites(d: OnlineDetail): List<String> {
        val keys = (d.syncIds.keys.map { it.lowercase(Locale.ROOT) } +
            listOfNotNull(d.malId?.let { "mal" }, d.aniListId?.let { "anilist" }, d.imdbId?.let { "imdb" }, d.tmdbId?.let { "tmdb" })).toSet()
        val known = SITES.filter { (k, _) -> k in keys }.map { it.second }
        val other = keys.filter { k -> SITES.none { it.first == k } }.sorted().map { it.replaceFirstChar { c -> c.titlecase(Locale.ROOT) } }
        return (known + other).distinct()
    }

    /** The rows, label → value, each only when the source gave it. */
    fun rows(d: OnlineDetail, nowMs: Long = System.currentTimeMillis()): List<Pair<String, String>> = buildList {
        statusLabel(d)?.let { add(tr(R.string.dt_status, "Status") to it) }
        nextAiringText(d.nextAiring, nowMs)?.let { add(tr(R.string.dt_next_episode, "Next episode") to it) }
        if (d.altTitles.isNotEmpty()) add(tr(R.string.dt_also_known_as, "Also known as") to d.altTitles.joinToString(" · "))
        if (d.kind != OnlineKind.MOVIE && d.kind != OnlineKind.LIVE) {
            episodeCounts(d)?.let { add(tr(R.string.episodes, "Episodes") to it) }
            val seasons = d.episodes.values.flatten().mapNotNull { it.season }.filter { it > 0 }.distinct().size
            if (seasons > 1) add(tr(R.string.dt_seasons, "Seasons") to seasons.toString())
        }
        val audio = d.versions.filter { it.isNotBlank() }
        if (audio.size > 1 || audio.singleOrNull()?.let { it != "Original" } == true) add(tr(R.string.audio, "Audio") to audio.joinToString(", "))
        val sites = linkedSites(d)
        if (sites.isNotEmpty()) add(tr(R.string.dt_listed_on, "Listed on") to sites.joinToString(", "))
        add(tr(R.string.dt_source, "Source") to d.api)
    }

    private val SITES = listOf(
        "mal" to "MyAnimeList", "myanimelist" to "MyAnimeList", "anilist" to "AniList", "kitsu" to "Kitsu", "simkl" to "Simkl",
        "trakt" to "Trakt", "imdb" to "IMDb", "tmdb" to "TMDB", "tvdb" to "TheTVDB", "anidb" to "AniDB", "livechart" to "LiveChart",
    )

    private const val MINUTE = 60_000L
    private const val HOUR = 60 * MINUTE
    private const val DAY = 24 * HOUR
}
