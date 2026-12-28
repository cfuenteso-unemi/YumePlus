/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

/** OWN-1 / OWN-6: how a tapped title opens. Pure, unit-tested; flag FeatureFlags.Flag.FAST_TITLE_OPEN. */
object OpenFlow {
    /** The loading layer stays this long over the title page while the page slides in (push is 420 ms). */
    const val HANDOFF_MS = 450L

    /** Go to the title page at once (without waiting for the extension) when the source is known to open one. */
    fun pageFirst(flagOn: Boolean, opensPage: Boolean?): Boolean = flagOn && opensPage == true
    /** On a first visit we can already show the episode screen for explicitly episodic cards. */
    internal fun episodicCard(item: OnlineItem): Boolean = when (item.type) {
        "Anime", "TV series", "Asian drama", "TvSeries", "AsianDrama" -> true
        null, "Video" -> (item.episodes ?: 0) > 1
        else -> false
    }

    /** A title that plays straight away (a film or a live stream), not a page. */
    fun direct(d: OnlineDetail): Boolean = d.episodes.values.all { it.isEmpty() } && d.playData != null && d.unsupportedReason == null

    /**
     * 22-Dec item 25 ("I tap Movie A's poster and Movie B plays"): what the site answered for the tapped card is the
     * same title. Some sites answer an old or moved address with another page (their front page's featured film,
     * the title that took the slug), and the film used to play at once. False only when both names can be compared
     * (Latin letters) and share nothing: no common word, neither name inside the other. Pure.
     */
    fun sameTitle(tapped: String, answered: String): Boolean {
        val a = TitleDedupe.compute(tapped, null).base
        val b = TitleDedupe.compute(answered, null).base
        if (!LATIN.matches(a) || !LATIN.matches(b)) return true
        return a in b || b in a || words(a).intersect(words(b)).isNotEmpty()
    }

    /** The answered [d] plays at once (a film) only when it is the [tapped] title; else its page opens. */
    fun playsAtOnce(tapped: String, d: OnlineDetail?): Boolean = d != null && sameTitle(tapped, d.name) && direct(d)

    private val LATIN = Regex("[a-z0-9 ]+") // blank and all-noise ("\u0000…") names never match: left alone
    private val SMALL = setOf("the", "a", "an", "of", "and", "in", "on", "to", "la", "le", "de", "el", "movie", "film", "part", "season")
    private fun words(s: String): Set<String> = s.split(' ').filter { it.length >= 2 && it !in SMALL && it.any(Char::isLetter) }.toSet()
}
