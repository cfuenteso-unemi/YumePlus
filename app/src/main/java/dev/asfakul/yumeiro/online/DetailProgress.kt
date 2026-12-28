/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

/**
 * r50 items 46 / 47 (owner: "stream details don't show correctly for the selected Sub / Dub and season"; "watch
 * progress in the overview is not correct against the user's watch history; Yumeiro supports all extensions at once").
 *
 * The title page reads the same watch history whichever extension, address or Sub / Dub the user watched on:
 * - an episode counts watched when it was finished here, or when the history of the same title (this source in any
 *   version, or another source, matched by folded name and kind) has watched past it in the same season: the way
 *   trackers count progress (AniList / MAL progress = episodes watched up to the last one);
 * - the overview counts the season on screen when the title has several seasons;
 * - Play continues the episode in history even when it was watched in the other version or on another source, and
 *   plays the picked season's first episode when the user picked a season that history is not in.
 * All pure (unit-tested in r50/DetailProgressTest).
 */
object DetailProgress {
    const val DONE_FRACTION = 0.92f

    private fun fold(t: String) = SearchRanker.normalize(t.replace("'", "").replace("\u2019", ""))

    /** Every history entry of this title: this page's own, and the same title on other sources / addresses. */
    fun sameTitle(list: List<OnlineHistory.Entry>, api: String, url: String, name: String, series: Boolean): List<OnlineHistory.Entry> {
        val want = fold(name)
        return list.filter { (it.api == api && it.url == url) || (want.isNotEmpty() && (it.episodeData != null) == series && fold(it.name) == want) }
    }

    private fun sameSeason(a: Int?, b: Int?) = a == b || a == null || b == null

    /** Whether history [h] has watched past (or finished) episode [e]. */
    fun watchedBy(e: OnlineEpisode, h: OnlineHistory.Entry): Boolean {
        val n = h.number ?: return false
        val ep = e.episode ?: return false
        if (!sameSeason(e.season, h.season)) return false
        return ep < n || (ep == n && h.fraction >= DONE_FRACTION)
    }

    /** Highest episode reached per season. A missing season matches every season in either direction. */
    class WatchedIndex(history: List<OnlineHistory.Entry>) {
        private val seasons = HashMap<Int?, OnlineHistory.Entry>()
        private var furthest: OnlineHistory.Entry? = null

        init {
            for (entry in history) {
                val number = entry.number ?: continue
                fun advances(previous: OnlineHistory.Entry?): Boolean =
                    previous == null || number > requireNotNull(previous.number) ||
                        (number == previous.number && entry.fraction > previous.fraction)
                if (advances(seasons[entry.season])) seasons[entry.season] = entry
                if (advances(furthest)) furthest = entry
            }
        }

        fun contains(episode: OnlineEpisode): Boolean {
            val season = episode.season ?: return furthest?.let { watchedBy(episode, it) } == true
            return seasons[season]?.let { watchedBy(episode, it) } == true ||
                seasons[null]?.let { watchedBy(episode, it) } == true
        }
    }

    fun watchedCount(episodes: List<OnlineEpisode>, finishedHere: (OnlineEpisode) -> Boolean, history: List<OnlineHistory.Entry>): Int {
        val index = WatchedIndex(history)
        return episodes.count { finishedHere(it) || index.contains(it) }
    }

    /** The episodes the overview counts: the season on screen when there are several, else all of them. */
    fun overviewEpisodes(all: List<OnlineEpisode>, seasonCount: Int, seasonNumber: Int?): List<OnlineEpisode> =
        if (seasonCount > 1) all.filter { it.season == seasonNumber } else all

    /**
     * The index in [ordered] to continue: the history episode by its data, else (watched in the other version or on
     * another source) the same season and number. Null when history has none on this list.
     */
    fun resumeIndex(newest: OnlineHistory.Entry?, ordered: List<OnlineEpisode>): Int? {
        val h = newest ?: return null
        h.episodeData?.let { ed -> ordered.indexOfFirst { it.data == ed }.takeIf { it >= 0 }?.let { return it } }
        return OnlineHistory.episodeIndexFor(h, ordered)?.takeIf { it >= 0 }
    }

    /**
     * The spot to resume [target] at when history watched it in the other version or on another source (its own saved
     * spot is used otherwise: null). Not for a finished episode or the first 15 s.
     */
    fun crossResumeMs(newest: OnlineHistory.Entry?, target: OnlineEpisode?, isResume: Boolean): Long? {
        val h = newest ?: return null
        val t = target ?: return null
        if (!isResume || h.episodeData == t.data) return null
        if (h.fraction >= DONE_FRACTION || h.positionMs <= 15_000L) return null
        return h.positionMs
    }

    /**
     * What Play plays: the history episode, unless the user picked a season it is not in; then that season's first
     * episode. [seasonIndexes] are the indexes (in the full list) of the season on screen.
     */
    fun playTarget(resume: Int?, size: Int, seasonPicked: Boolean, seasonIndexes: List<Int>): Int? {
        if (size <= 0) return null
        if (seasonPicked && seasonIndexes.isNotEmpty() && (resume == null || resume !in seasonIndexes)) return seasonIndexes.first()
        return resume ?: 0
    }
}
