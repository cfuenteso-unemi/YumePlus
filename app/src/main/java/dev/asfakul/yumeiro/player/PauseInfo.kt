/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

import dev.asfakul.yumeiro.online.OnlineSession

private val PAUSE_TAGS = Regex("<[^>]+>")
private val PAUSE_SPACES = Regex("\\s+")

/**
 * 22-Dec item 9: the "You're watching" card over a paused video (like Netflix's / Prime Video's pause screen): after
 * [WAIT_MS] paused without a touch the controls fade and the title, season / episode and synopsis show; a tap
 * brings the controls back, playing again fades it out.
 */
object PauseInfo {
    /** Paused and untouched this long before the card shows (remote / keyboard: a little longer). */
    const val WAIT_MS = 6_000L
    const val WAIT_KEYS_MS = 8_000L

    data class Card(val title: String, val episode: String?, val synopsis: String?)

    /** The controls may give way to the card: paused after the first frame, nothing else on screen, full player. */
    @Suppress("LongParameterList")
    fun mayWait(
        playing: Boolean, firstFrame: Boolean, ended: Boolean, buffering: Boolean, dialogOpen: Boolean,
        locked: Boolean, seeking: Boolean, small: Boolean, error: Boolean,
    ): Boolean = !playing && firstFrame && !ended && !buffering && !dialogOpen && !locked && !seeking && !small && !error

    /** What the card says: the online title's own name, episode and synopsis when it is one, else the video's title. */
    fun card(videoTitle: String, online: OnlineSession.State?): Card {
        val d = online?.detail ?: return Card(videoTitle, null, null)
        val ep = online.episodes.getOrNull(online.index)
        val number = buildList {
            ep?.season?.let { add("S$it") }
            ep?.episode?.let { add("E$it") }
        }.joinToString(" ")
        val name = ep?.name?.let(::plain)?.takeIf { it.isNotBlank() && !it.equals("Episode ${ep.episode}", ignoreCase = true) }
        val episode = listOfNotNull(number.ifBlank { null }, name).joinToString(" · ").ifBlank { null }
        val synopsis = (ep?.description ?: d.plot)?.let(::plain)?.takeIf { it.isNotBlank() }
        return Card(d.name.ifBlank { videoTitle }, episode, synopsis)
    }

    /** Extension synopses often carry HTML tags and entities. */
    internal fun plain(s: String): String = s.replace(PAUSE_TAGS, " ")
        .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ")
        .replace(PAUSE_SPACES, " ").trim()
}
