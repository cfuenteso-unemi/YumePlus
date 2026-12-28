/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.meta

import java.text.Normalizer
import java.util.Locale

/**
 * r72 item 43 C/D (StreamLah #45): the background trailer in the user's audio language.
 *
 * Studied (ideas only, no code): TMDB's videos have no audio-language field, only a free-text name ("Official Hindi
 * Trailer"), so the name is the signal (Nuvio #4848); a preference list is tried in order and the first match wins
 * (stremio-trailer-addon); and a trailer is never passed off as a language it is not (Trailarr).
 *
 * The languages come from Settings → Player → Preferred audio languages (the same ordered list the player uses).
 * Languages listed before the title's own language are the dubs wanted; the title's own language (or nothing
 * listed) means the original trailer. A language counts only when its full name is written (English or native:
 * "Hindi", "हिन्दी", "Doblado" is not enough), so "Ben" or "Mal" in a title never reads as Bengali or Malayalam.
 */
object TrailerLanguage {
    /** The dub languages wanted, in order: [preferred] up to (not including) [original]; never the original. */
    fun dubTargets(preferred: List<String>, original: String?): List<String> {
        val o = original?.lowercase()
        val before = if (o != null && o in preferred) preferred.takeWhile { it != o } else preferred
        return before.filter { it != o }.distinct()
    }

    /** The language whose full name [text] mentions (first of [among] found), or null. */
    fun mentioned(text: String, among: List<String>): String? {
        val t = fold(text)
        return among.firstOrNull { code -> names(code).any { n -> dev.asfakul.yumeiro.text.RegexCache.get("(?<![\\p{L}\\p{N}])${Regex.escape(n)}(?![\\p{L}\\p{N}])").containsMatchIn(t) } }
    }

    /** Ordered preference, first match wins: the first trailer that names a target language ("Trailer" names first). */
    fun pickDub(trailers: List<TitleFacts.Trailer>, targets: List<String>): Pair<TitleFacts.Trailer, String>? {
        for (lang in targets) {
            val hits = trailers.filter { TitleFacts.youTubeId(it.url) != null && mentioned(it.name, listOf(lang)) == lang }
            val best = hits.firstOrNull { it.name.contains("trailer", true) } ?: hits.firstOrNull()
            if (best != null) return best to lang
        }
        return null
    }

    /** The original trailer: one that names none of [dubs] ("Trailer" names first), else any YouTube one. */
    fun pickOriginal(trailers: List<TitleFacts.Trailer>, dubs: List<String>): TitleFacts.Trailer? {
        val yt = trailers.filter { TitleFacts.youTubeId(it.url) != null }
        val plain = yt.filter { mentioned(it.name, dubs) == null }.ifEmpty { yt }
        return plain.firstOrNull { it.name.contains("trailer", true) } ?: plain.firstOrNull()
    }

    /** What to search for on YouTube, best first: the dubbed trailer, then a dubbed clip (item 43 D). */
    fun queries(title: String, year: Int?, lang: String): List<String> {
        val n = englishName(lang)
        val y = year?.let { " $it" }.orEmpty()
        return listOf("$title$y official trailer $n", "$title$y trailer $n dubbed", "$title $n dubbed clip")
    }

    /** A search result is used only when it names the title and the wanted language, and is not a reaction / review. */
    fun accept(resultTitle: String, title: String, lang: String): Boolean {
        val r = fold(resultTitle)
        val words = fold(title).split(NOT_WORD).filter { it.length > 1 }.take(MAX_TITLE_WORDS)
        val namesTitle = words.isNotEmpty() && words.all { it in r }
        val notTrailer = NOT_A_TRAILER.any { dev.asfakul.yumeiro.text.RegexCache.get("(?<![\\p{L}])$it(?![\\p{L}])").containsMatchIn(r) }
        return namesTitle && !notTrailer && mentioned(resultTitle, listOf(lang)) == lang
    }

    fun englishName(code: String): String = Locale(code).getDisplayLanguage(Locale.ENGLISH).ifBlank { code }

    private const val MAX_TITLE_WORDS = 4
    private val NOT_WORD = Regex("[^\\p{L}\\p{N}]+")
    private val NOT_A_TRAILER = listOf("reaction", "reacts", "review", "explained", "breakdown", "fan made", "fanmade", "parody", "spoof")

    /** A language's full names: English and native (lower-case, accents folded). */
    internal fun names(code: String): Set<String> {
        val l = Locale(code)
        return setOf(l.getDisplayLanguage(Locale.ENGLISH), l.getDisplayLanguage(l)).map { fold(it) }.filter { it.length > 2 && it != code }.toSet() +
            EXTRA[code].orEmpty().map { fold(it) }
    }

    // Native spellings Java's locale data writes differently from what uploaders use.
    private val EXTRA = mapOf(
        "hi" to setOf("हिंदी", "हिन्दी"), "bn" to setOf("bangla", "বাংলা"), "es" to setOf("latino", "castellano"),
        "pt" to setOf("dublado"), "zh" to setOf("mandarin", "cantonese", "中文"), "ta" to setOf("தமிழ்"), "te" to setOf("తెలుగు"),
    )

    internal fun fold(s: String): String = dropLatinMarks(Normalizer.normalize(s.lowercase(Locale.ROOT), Normalizer.Form.NFD))

    /**
     * Accents on Latin letters only ("Español" = "espanol"); Indic vowel signs are part of the word and stay.
     * Same result as the regex "(?<=[a-z])\\p{Mn}+" replaced by "" (a run of marks right after a-z goes), without a regex:
     * this object is first used while the title page is drawn (weekly run 51632555911: compiled on the main thread).
     */
    internal fun dropLatinMarks(s: String): String = buildString(s.length) {
        var i = 0
        var prev = -1
        var dropping = false
        while (i < s.length) {
            val cp = s.codePointAt(i)
            val mark = Character.getType(cp) == Character.NON_SPACING_MARK.toInt()
            dropping = mark && (dropping || prev in 'a'.code..'z'.code)
            if (!dropping) appendCodePoint(cp)
            prev = cp
            i += Character.charCount(cp)
        }
    }
}
