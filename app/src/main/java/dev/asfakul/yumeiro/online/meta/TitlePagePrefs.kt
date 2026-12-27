/*
 * Copyright (C) 2026 Yumeiro contributors.
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 */
package dev.asfakul.yumeiro.online.meta

import android.content.Context
import dev.asfakul.yumeiro.online.meta.TitleFacts.Rating
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 22-Dec items 29 and 31: Settings → Title pages & ratings, per profile. Which rating services show on title pages
 * (and in what order), whether posters carry a score, and what a title page shows: the poster and its size, the age
 * rating, cast / staff, related titles, "More like this", watch progress. Changes show at once (a StateFlow); every
 * score is still loaded, so a service turned back on appears without a reload.
 */
object TitlePagePrefs {
    enum class Service(val key: String, val label: String) {
        SOURCE("source", "This source's score"), IMDB("imdb", "IMDb"), TMDB("tmdb", "TMDB"), TRAKT("trakt", "Trakt"),
        SIMKL("simkl", "Simkl"), ANILIST("anilist", "AniList"), MAL("mal", "MyAnimeList"), KITSU("kitsu", "Kitsu"),
        REFRACT("refract", "Your Refract"),
    }

    enum class PosterSize(val dp: Int, val label: String) { SMALL(90, "Small"), MEDIUM(110, "Medium"), LARGE(132, "Large") }

    data class State(
        val order: List<Service> = Service.entries,
        val off: Set<Service> = emptySet(),
        val posterScores: Boolean = true,
        val poster: Boolean = true,
        val posterSize: PosterSize = PosterSize.MEDIUM,
        val ageRating: Boolean = true,
        val people: Boolean = true,
        val related: Boolean = true,
        val similar: Boolean = true,
        val progress: Boolean = true,
        // r72 item 43 A: title pages keep the source's own full name (RawTitles).
        val rawTitles: Boolean = false,
    )

    private const val FILE = "title_page"
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    @Volatile private var loadedFor: String? = null

    /** Reads this profile's choices (again after a profile switch). */
    fun init(context: Context) {
        val name = dev.asfakul.yumeiro.profiles.Profiles.prefsName(context, FILE)
        if (loadedFor == name) return
        val p = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        _state.value = decode(p.getString("order", null), p.getString("off", null)).copy(
            posterScores = p.getBoolean("poster_scores", true), poster = p.getBoolean("poster", true),
            posterSize = PosterSize.entries.firstOrNull { it.name == p.getString("poster_size", null) } ?: PosterSize.MEDIUM,
            ageRating = p.getBoolean("age", true), people = p.getBoolean("people", true), related = p.getBoolean("related", true),
            similar = p.getBoolean("similar", true), progress = p.getBoolean("progress", true),
            rawTitles = p.getBoolean("raw_titles", false),
        )
        loadedFor = name
    }

    fun update(context: Context, change: (State) -> State) {
        init(context)
        val s = change(_state.value)
        _state.value = s
        context.getSharedPreferences(dev.asfakul.yumeiro.profiles.Profiles.prefsName(context, FILE), Context.MODE_PRIVATE).edit()
            .putString("order", s.order.joinToString(",") { it.name }).putString("off", s.off.joinToString(",") { it.name })
            .putBoolean("poster_scores", s.posterScores).putBoolean("poster", s.poster).putString("poster_size", s.posterSize.name)
            .putBoolean("age", s.ageRating).putBoolean("people", s.people).putBoolean("related", s.related)
            .putBoolean("similar", s.similar).putBoolean("progress", s.progress).putBoolean("raw_titles", s.rawTitles).apply()
    }

    fun setShown(context: Context, svc: Service, shown: Boolean) = update(context) { it.copy(off = if (shown) it.off - svc else it.off + svc) }
    fun move(context: Context, svc: Service, by: Int) = update(context) { it.copy(order = moved(it.order, svc, by)) }

    // region pure (unit tested)

    /** A saved order (unknown names dropped, services added later appended) and the hidden set. */
    internal fun decode(order: String?, off: String?): State {
        fun names(s: String?) = s.orEmpty().split(',').mapNotNull { n -> Service.entries.firstOrNull { it.name == n.trim() } }
        val saved = names(order).distinct()
        return State(order = saved + Service.entries.filter { it !in saved }, off = names(off).toSet())
    }

    internal fun moved(order: List<Service>, svc: Service, by: Int): List<Service> {
        val i = order.indexOf(svc)
        if (i < 0) return order
        val to = (i + by).coerceIn(0, order.lastIndex)
        return order.toMutableList().apply { removeAt(i); add(to, svc) }
    }

    /** The service a title page score comes from; an extension's own score is [Service.SOURCE]. */
    fun serviceOf(source: String): Service = when (source.lowercase()) {
        "imdb" -> Service.IMDB
        "tmdb" -> Service.TMDB
        "trakt" -> Service.TRAKT
        "simkl" -> Service.SIMKL
        "anilist" -> Service.ANILIST
        "myanimelist", "mal" -> Service.MAL
        "kitsu" -> Service.KITSU
        TrackerRatings.REFRACT_OWN.lowercase(), "refract" -> Service.REFRACT
        else -> Service.SOURCE
    }

    /** The scores to show, in the person's order, without the services they turned off. */
    fun arrange(list: List<Rating>, s: State): List<Rating> =
        list.filter { serviceOf(it.source) !in s.off }.sortedBy { s.order.indexOf(serviceOf(it.source)) }

    internal fun resetForTest() { loadedFor = null; _state.value = State() }
    // endregion
}
