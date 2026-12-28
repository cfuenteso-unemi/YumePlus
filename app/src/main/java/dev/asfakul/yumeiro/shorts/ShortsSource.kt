/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.shorts

import dev.asfakul.yumeiro.stream.StreamRequest

/** Item 84 B: one short title (a short drama, a clip series) a Shorts provider lists. */
data class ShortTitle(
    /** [ShortsSource.id] of the provider that listed it. */
    val source: String,
    /** The provider's own id / address of the title. */
    val id: String,
    val name: String,
    val poster: String? = null,
    val headers: Map<String, String> = emptyMap(),
) {
    val key: String get() = "$source|$id"
}

/** One episode of a [ShortTitle]; [data] is what the provider needs to play it. */
data class ShortEpisode(val title: ShortTitle, val index: Int, val data: String, val name: String? = null)

/**
 * Item 84 B ("Do NOT hardcode provider-specific logic in the Shorts engine — use a common provider interface"):
 * what every Shorts provider gives. The engine ([ShortsFeed]) and the player only ever call these four.
 * Implementations: [MainApiShortsSource] (any installed extension or built-in source) and [RestShortsSource].
 */
interface ShortsSource {
    /** Stable id (the provider name, or "rest:…" for a REST provider); the key of its health and its prefs. */
    val id: String
    val name: String

    /** Titles to show, page 1 first; empty when there are no more. */
    suspend fun titles(page: Int): List<ShortTitle>

    /** The title's episodes in order (at least one for something playable). */
    suspend fun episodes(title: ShortTitle): List<ShortEpisode>

    /** A playable stream for [episode]; throws when it cannot be played (locked, gone, no link). */
    suspend fun stream(episode: ShortEpisode, maxHeight: Int): StreamRequest
}
