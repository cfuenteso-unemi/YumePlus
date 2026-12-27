/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

import dev.asfakul.yumeiro.stream.StreamAudio
import java.util.concurrent.ConcurrentHashMap

/**
 * 22-Dec item 26 (dubs missing): a source that gives the dub as a separate audio file names its language (Aniyomi's
 * `Video.audioTracks` "English"), but the CloudStream link that carries it to the player has no room for a name and
 * a separate file has no language inside, so the dub showed as a nameless "Track 2" or not at all. The names are kept
 * here by file address and put back on the player's track.
 */
object AudioLabels {
    private const val MAX = 2_000
    private val labels = ConcurrentHashMap<String, String>()

    /** The source named the audio file at [url] [label] ("English", "Dub (en)"). */
    fun note(url: String, label: String?) {
        val l = label?.trim().orEmpty()
        if (url.isBlank() || l.isEmpty()) return
        if (labels.size >= MAX) labels.clear()
        labels[url] = l
    }

    fun of(url: String): String? = labels[url]

    /** A separate audio file as the player gets it, with the name and language its source gave. */
    fun audio(url: String, headers: Map<String, String>): StreamAudio {
        val label = of(url)
        return StreamAudio(url = url, label = label, language = label?.let { OnlinePlayback.languageTag(it) }, headers = headers)
    }

    /**
     * The separate audio file behind one of the player's track groups. The player merges the video (source 0) with
     * each separate file (1, 2…) and names every group "<source>:<id>", so "1:…" is the first separate file. Null for
     * the video's own tracks and unknown ids.
     */
    fun separateFor(groupId: String?, separate: List<StreamAudio>): StreamAudio? {
        val n = groupId?.substringBefore(':', "")?.toIntOrNull() ?: return null
        return if (n >= 1) separate.getOrNull(n - 1) else null
    }

    internal fun forgetForTest() = labels.clear()
}
