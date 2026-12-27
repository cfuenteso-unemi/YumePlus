/*
 * Copyright (C) 2026 Yumeiro contributors.
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 */
package dev.asfakul.yumeiro.online

/**
 * 22-Dec item 34: everything a source says about itself, for the badges on a source row and the Source details sheet.
 * Read from the link's name and source text (what the extension wrote) plus the link's own fields. Pure; a field the
 * source does not give stays null / empty and is not shown.
 */
object SourceDetails {
    data class Details(
        val provider: String,
        val quality: String?,
        val size: String?,
        /** ISO 639-1 codes the name mentions, in order. */
        val languages: List<String>,
        val multiAudio: Boolean,
        /** DUB / SUB from the name or the version, null when neither is known. */
        val kind: AudioLanguages.Kind?,
        val videoCodec: String?,
        /** Audio codec and channels ("Dolby 5.1"). */
        val sound: String?,
        val hdr: String?,
        val release: String?,
        val group: String?,
        val seeders: Int?,
        val format: String?,
        val via: String?,
        val url: String,
        val rawName: String,
        val drm: Boolean,
    )

    private val codecRules = listOf(
        "AV1" to Regex("""(?i)(?<![a-z0-9])av1(?![a-z0-9])"""),
        "x265" to Regex("""(?i)(?<![a-z0-9])(?:x265|h[ .]?265|hevc)(?![a-z0-9])"""),
        "x264" to Regex("""(?i)(?<![a-z0-9])(?:x264|h[ .]?264|avc)(?![a-z0-9])"""),
        "VP9" to Regex("""(?i)(?<![a-z0-9])vp9(?![a-z0-9])"""),
    )
    private val hdrRules = listOf(
        "Dolby Vision" to Regex("""(?i)(?<![a-z0-9])(?:dolby[ .-]?vision|dovi|dv)(?![a-z0-9])"""),
        "HDR10+" to Regex("""(?i)(?<![a-z0-9])hdr10(?:\+|plus)"""),
        "HDR10" to Regex("""(?i)(?<![a-z0-9])hdr10(?![a-z0-9+])"""),
        "HDR" to Regex("""(?i)(?<![a-z0-9])hdr(?![a-z0-9])"""),
    )
    private val wordSplit = Regex("""[^\p{L}\p{N}-]+""")
    private val resRx = Regex("""(?i)\d{3,4}p""")
    private val seedRx = Regex("""(?i)(?:👤|seeders?|seeds?|\bS:)\s*:?\s*(\d{1,6})""")
    /** A scene / release group: the last "-NAME" before an optional extension, e.g. "…x265-RARBG.mkv". */
    private val groupRx = Regex("""-([A-Za-z0-9]{2,15})(?:\.(?:mkv|mp4|avi|webm))?\s*(?:\]|\)|$)""")
    private val notGroups = setOf("DL", "RIP", "HD", "SD", "AUDIO", "SUB", "DUB", "HEVC", "AVC", "X264", "X265", "AV1")

    fun of(link: OnlineLink, version: String = ""): Details {
        val text = link.name + " " + link.source
        val facts = SourceFacts.of(link, link.audioVersion(version))
        val audio = AudioLanguages.classify(text, link.audioVersion(version))
        val langs = languages(text).let { l -> audio.language?.takeIf { it != AudioLanguages.MULTI && it !in l }?.let { l + it } ?: l }
        val multi = audio.language == AudioLanguages.MULTI || facts.audio.any { it == dev.asfakul.yumeiro.l10n.tr(dev.asfakul.yumeiro.R.string.multi_audio, "Multi audio") } || langs.size > 1
        val sound = facts.audio.filter { a -> a.firstOrNull()?.isDigit() == true || a in SOUND_NAMES }.joinToString(" ").ifBlank { null }
        return Details(
            provider = link.source.ifBlank { link.name },
            quality = facts.quality,
            size = facts.size,
            languages = langs,
            multiAudio = multi,
            kind = audio.kind,
            videoCodec = codecRules.firstOrNull { it.second.containsMatchIn(text) }?.first,
            sound = sound,
            hdr = hdrRules.firstOrNull { it.second.containsMatchIn(text) }?.first,
            release = facts.release,
            group = group(link.name),
            seeders = seedRx.find(text)?.groupValues?.get(1)?.toIntOrNull(),
            format = facts.format,
            via = link.via?.takeIf { it != OnlineSession.SAVED_VIA },
            url = link.url,
            rawName = link.name,
            drm = link.drm != null,
        )
    }

    /** Every language the text names, in the order written ("Hindi + English" → hi, en). */
    fun languages(text: String): List<String> {
        val out = ArrayList<String>()
        for (w in text.split(wordSplit)) {
            if (w.length < 3) continue
            AudioLanguages.codeOfName(w)?.let { if (it !in out) out += it }
        }
        return out
    }

    fun group(name: String): String? = groupRx.find(name.trim())?.groupValues?.get(1)
        ?.takeIf { it.uppercase() !in notGroups && !it.all(Char::isDigit) && !it.matches(resRx) }

    /** A country flag for a language, for the badge (the most common country for streams in that language). */
    fun flag(code: String): String? = FLAG_COUNTRY[code]?.let { cc ->
        String(Character.toChars(0x1F1E6 + (cc[0] - 'A'))) + String(Character.toChars(0x1F1E6 + (cc[1] - 'A')))
    }

    /** The compact badges on a source row: quality, language, Dub / Sub, size (item 34 C). */
    fun badges(d: Details): List<String> = listOfNotNull(
        d.quality,
        if (d.multiAudio) dev.asfakul.yumeiro.l10n.tr(dev.asfakul.yumeiro.R.string.multi_audio, "Multi audio")
        else d.languages.firstOrNull()?.let { c -> listOfNotNull(flag(c), c.uppercase()).joinToString(" ") },
        d.kind?.label,
        d.size,
    )

    /** The line under the badges: what the badges don't already say (release, format, codec, HDR, sound). */
    fun extraLine(d: Details): String = listOfNotNull(d.release, d.format, d.videoCodec, d.hdr, d.sound).joinToString(" · ")

    private val SOUND_NAMES = setOf("Atmos", "TrueHD", "DTS", "Dolby", "AAC", "Opus", "FLAC")
    private val FLAG_COUNTRY = mapOf(
        "en" to "GB", "ja" to "JP", "ko" to "KR", "zh" to "CN", "hi" to "IN", "ta" to "IN", "te" to "IN", "ml" to "IN",
        "kn" to "IN", "bn" to "BD", "mr" to "IN", "ur" to "PK", "es" to "ES", "pt" to "BR", "fr" to "FR", "de" to "DE",
        "it" to "IT", "ru" to "RU", "ar" to "SA", "tr" to "TR", "id" to "ID", "ms" to "MY", "th" to "TH", "vi" to "VN",
        "fil" to "PH", "tl" to "PH", "pl" to "PL", "nl" to "NL", "uk" to "UA", "fa" to "IR", "he" to "IL", "pa" to "IN",
        "gu" to "IN", "ne" to "NP", "si" to "LK",
    )
}
