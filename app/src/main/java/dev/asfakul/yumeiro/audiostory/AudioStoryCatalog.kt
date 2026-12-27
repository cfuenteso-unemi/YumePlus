/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.audiostory

/**
 * 22-Dec item 19: the built-in providers. Each was checked by hand (23 Dec 2026) to answer without a key or account:
 *  - LibriVox (https://librivox.org/api/info): public-domain audiobooks read by volunteers; the MP3s are on archive.org.
 *  - The Internet Archive (https://archive.org/developers/): Bangla radio stories (Sunday Suspense and others) and the
 *    Old Time Radio Researchers' radio dramas, through the public advancedsearch and metadata APIs.
 *  - AudiobookBangla.com: a Bangla audiobook site whose cards each carry a YouTube video; Yumeiro plays its sound
 *    through the YouTube audio path it already has (nothing is downloaded from the site).
 *  - 18+: LibriVox's own "Erotica" genre (public-domain classics such as Fanny Hill and Venus in Furs). Shown only
 *    when the person turns adult stories on and confirms their age.
 * The AI story apps named in the request (My Désir, TTS Partner, Fantasia) are closed paid services with no public
 * API, so they can't be built in; people can add any podcast or RSS feed of their own as an 18+ or general provider.
 */
object AudioStoryCatalog {
    const val LIBRIVOX = "librivox"
    const val ARCHIVE_BANGLA = "archive_bangla"
    const val AUDIOBOOK_BANGLA = "audiobookbangla"
    const val ARCHIVE_OTR = "archive_otr"
    const val LIBRIVOX_EROTICA = "librivox_erotica"

    /** Words that keep a title out of the general section (and out of search answers there). */
    private val ADULT_WORDS = Regex(
        "\\b(choti|chodachudi|erotic\\w*|sex\\w*|xxx|porn\\w*|nude|nudity|ullu|hot videos?|web ?series|uncut|18\\+)\\b",
        RegexOption.IGNORE_CASE,
    )

    fun looksAdult(vararg text: String?): Boolean = text.any { !it.isNullOrBlank() && ADULT_WORDS.containsMatchIn(it) }

    private const val BANGLA_QUERY = "mediatype:audio AND (" +
        "title:(\"sunday suspense\") OR subject:(\"sunday suspense\") OR subject:(\"bangla golpo\") OR " +
        "title:(\"bangla golpo\") OR subject:(\"bengali audiobook\") OR subject:(\"bangla audiobook\") OR " +
        "title:(\"bangla audio story\") OR title:(golpokothon) OR subject:(\"bengali story\") OR " +
        "(language:(Bengali OR ben OR Bangla) AND subject:(golpo OR story OR audiobook OR natok OR suspense OR kahini))" +
        ") AND NOT title:(choti) AND NOT subject:(choti)"

    private const val OTR_QUERY = "mediatype:audio AND collection:(oldtimeradio)"

    val BUILT_IN: List<StoryProvider> = listOf(
        StoryProvider(
            LIBRIVOX, "LibriVox", listOf("mul"), Audience.GENERAL, SourceKind.API, Engine.LIBRIVOX,
            listOf(StoryType.AUDIOBOOK, StoryType.NARRATED_STORY), "https://librivox.org",
        ),
        StoryProvider(
            AUDIOBOOK_BANGLA, "AudiobookBangla", listOf("bn"), Audience.GENERAL, SourceKind.WEBSITE, Engine.AUDIOBOOK_BANGLA,
            listOf(StoryType.AUDIOBOOK, StoryType.NARRATED_STORY), "https://audiobookbangla.com",
        ),
        StoryProvider(
            ARCHIVE_BANGLA, "Bangla Golpo · Internet Archive", listOf("bn"), Audience.GENERAL, SourceKind.API, Engine.ARCHIVE,
            listOf(StoryType.NARRATED_STORY, StoryType.RADIO_DRAMA), "https://archive.org", query = BANGLA_QUERY,
        ),
        StoryProvider(
            ARCHIVE_OTR, "Old Time Radio · Internet Archive", listOf("en"), Audience.GENERAL, SourceKind.API, Engine.ARCHIVE,
            listOf(StoryType.RADIO_DRAMA), "https://archive.org", query = OTR_QUERY,
        ),
        StoryProvider(
            LIBRIVOX_EROTICA, "LibriVox · Classic erotica", listOf("en"), Audience.ADULT, SourceKind.API, Engine.LIBRIVOX_EROTICA,
            listOf(StoryType.AUDIOBOOK), "https://librivox.org",
        ),
    )

    fun builtIn(id: String): StoryProvider? = BUILT_IN.firstOrNull { it.id == id }

    /** LibriVox language names to ISO 639-1 codes (the ones the language filter offers; others stay as they are). */
    private val LANG_NAMES = mapOf(
        "english" to "en", "bengali" to "bn", "bangla" to "bn", "ben" to "bn", "eng" to "en", "hindi" to "hi", "hin" to "hi",
        "urdu" to "ur", "arabic" to "ar", "german" to "de", "french" to "fr", "spanish" to "es", "italian" to "it",
        "portuguese" to "pt", "russian" to "ru", "japanese" to "ja", "chinese" to "zh", "dutch" to "nl",
    )

    fun langCode(name: String?): String? {
        val n = name?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        return LANG_NAMES[n] ?: n.takeIf { it.length == 2 }
    }

    /** The languages the filter offers, in this order (Bangla first: the app's home audience). */
    val FILTER_LANGS: List<String> = listOf("bn", "en", "hi", "ur", "ar", "de", "fr", "es")

    /** True when [p] can answer stories in [lang] (null = every language). */
    fun speaks(p: StoryProvider, lang: String?): Boolean = lang == null || "mul" in p.languages || lang in p.languages
}
