/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

import androidx.media3.common.TrackSelectionParameters

/**
 * #109 item 4: preferred audio languages in priority order. Media3 picks the first language the video has and falls
 * back to the video's default track when it has none of them; mpv gets the same list as its alang (MpvTracks).
 */
object AudioPriority {
    /** Languages offered in Settings, in the order shown (codes AudioLanguages also reads from link names). */
    val OFFERED = listOf(
        "en", "es", "pt", "fr", "de", "it", "ru", "ja", "ko", "zh", "hi", "bn", "ta", "te", "ml", "kn", "mr", "ur",
        "ar", "tr", "id", "ms", "th", "vi", "tl", "pl", "uk", "nl", "fa",
    )

    fun parse(raw: String?): List<String> =
        raw.orEmpty().split(',').map { it.trim().lowercase() }.filter { it.length in 2..3 && it.all(Char::isLetter) }.distinct()

    fun encode(list: List<String>): String = list.joinToString(",")

    /** Adds [code] at the end, or takes it out when it is already in the list. */
    fun toggle(list: List<String>, code: String): List<String> = if (code in list) list - code else list + code

    /** Moves the language at [index] one place up (higher priority). */
    fun up(list: List<String>, index: Int): List<String> =
        if (index <= 0 || index >= list.size) list else list.toMutableList().apply { add(index - 1, removeAt(index)) }

    /** The player's track choice with this list; an empty list leaves [p] as it is (the video's default track). */
    @Suppress("SpreadOperator") // Media3 only takes varargs; the list is a handful of codes, once per player.
    fun apply(p: TrackSelectionParameters, list: List<String>): TrackSelectionParameters =
        if (list.isEmpty() || p.preferredAudioLanguages == list) p
        else p.buildUpon().setPreferredAudioLanguages(*list.toTypedArray()).build()
}
