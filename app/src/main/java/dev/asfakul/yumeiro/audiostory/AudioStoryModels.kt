/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.audiostory

/**
 * 22-Dec item 19: Audio Stories. A provider is an add-on (like an extension): it has a name, the languages it
 * covers, whether it is general or 18+, and how it is reached (a public API, a website or an RSS feed). Stories
 * from every provider play in Yumeiro's own audio player.
 */
enum class Audience { GENERAL, ADULT }

/** How a provider is reached; shown on its card so people know what they add. */
enum class SourceKind { API, WEBSITE, FEED }

/** What a provider mostly offers (a provider can offer several). */
enum class StoryType { AUDIOBOOK, NARRATED_STORY, RADIO_DRAMA, PODCAST }

/** The engine that reads a provider; a custom provider is always a [FEED]. */
enum class Engine { LIBRIVOX, LIBRIVOX_EROTICA, ARCHIVE, AUDIOBOOK_BANGLA, FEED }

data class StoryProvider(
    val id: String,
    val name: String,
    /** ISO 639-1 codes ("bn", "en"); "mul" = many languages. */
    val languages: List<String>,
    val audience: Audience,
    val kind: SourceKind,
    val engine: Engine,
    val types: List<StoryType>,
    /** The page people can visit (also the logo's host). */
    val site: String,
    /** Built-in providers can be turned off but not removed; added ones can be removed. */
    val builtIn: Boolean = true,
    /** [Engine.ARCHIVE]: the search query; [Engine.FEED]: the feed URL. */
    val query: String = "",
) {
    val adult: Boolean get() = audience == Audience.ADULT
}

/** One story (a book, a show, a single narrated story). */
data class Story(
    val id: String,
    val providerId: String,
    val title: String,
    val author: String = "",
    val cover: String? = null,
    val description: String = "",
    /** ISO 639-1 code when known. */
    val language: String? = null,
    val durationSec: Long = 0,
    /** Chapters known from the list itself (LibriVox extended answers, a feed item, a website card). */
    val chapters: List<Chapter> = emptyList(),
)

data class Chapter(val title: String, val url: String, val durationSec: Long = 0)
