/*
 * Yumeiro — Copyright (C) 2026 siamform
 * forkbycarl changes (2026-12-13): Explore › Sources in the style of Mihon / Chimahon: recently used, pinned and
 * then every source grouped by language, each with its icon, language and a pin.
 * Licensed under the GNU General Public License v3.0 or later.
 */
package dev.asfakul.yumeiro.fork

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/** Pure rules for the Sources list (unit tested). Ids are "KIND|key", the same source in every list. */
object ExploreSourceSections {
    const val RECENT = "recent"
    const val PINNED = "pinned"
    const val MAX_RECENT_SHOWN = 3
    const val MAX_RECENT_KEPT = 8

    data class Section<T>(val key: String, val title: String, val items: List<T>)

    /**
     * Recently used (newest first, up to [maxRecent]) and pinned at the top, as Chimahon shows them (a source can be in
     * both); then the rest grouped by language: the phone's language first, "Varios" last, the others by name.
     */
    fun <T> arrange(
        sources: List<T>,
        id: (T) -> String,
        language: (T) -> String,
        name: (T) -> String,
        pinned: Set<String>,
        recent: List<String>,
        preferredLanguage: String = Locale.getDefault().language,
        maxRecent: Int = MAX_RECENT_SHOWN,
    ): List<Section<T>> {
        val byId = sources.associateBy(id)
        val out = ArrayList<Section<T>>()
        val recentItems = recent.distinct().mapNotNull { byId[it] }.take(maxRecent)
        if (recentItems.isNotEmpty()) out += Section(RECENT, "Usado recientemente", recentItems)
        val pinnedItems = sources.filter { id(it) in pinned }.sortedBy { name(it).lowercase() }
        if (pinnedItems.isNotEmpty()) out += Section(PINNED, "Ancladas", pinnedItems)
        val preferred = baseLanguage(preferredLanguage)
        sources.filter { id(it) !in pinned }
            .groupBy { languageKey(language(it)) }
            .toList()
            .sortedWith(compareBy<Pair<String, List<T>>>(
                { (k, _) -> when { k == preferred -> 0; k == MULTI -> 2; else -> 1 } },
                { (k, _) -> languageName(k).lowercase() },
            ))
            .forEach { (k, list) -> out += Section("lang:$k", languageName(k), list.sortedBy { name(it).lowercase() }) }
        return out
    }

    /** [id] goes to the front of the recently used list; the list keeps at most [max]. */
    fun pushRecent(recent: List<String>, id: String, max: Int = MAX_RECENT_KEPT): List<String> =
        (listOf(id) + recent.filter { it != id }).take(max)

    fun togglePin(pinned: Set<String>, id: String): Set<String> = if (id in pinned) pinned - id else pinned + id

    private const val MULTI = "multi"

    /** "es", "ES", "es-419", "Español" → a stable group key ("es", "es-419", "multi"…). */
    fun languageKey(raw: String): String {
        val t = raw.trim().replace('_', '-').lowercase(Locale.ROOT)
        if (t.isEmpty() || t == "all" || t == "multi" || t == "other" || t == "varios" || t == "multilingual") return MULTI
        NAMES.entries.firstOrNull { it.value.lowercase(Locale.ROOT) == t }?.let { return it.key }
        WORDS[t]?.let { return it }
        return t
    }

    private fun baseLanguage(code: String): String = code.trim().lowercase(Locale.ROOT).substringBefore('-').substringBefore('_')

    /** Spanish name of a language key; unknown codes use the phone's own name for them. */
    fun languageName(key: String): String = NAMES[key] ?: if (key == MULTI) "Varios" else
        runCatching { Locale.forLanguageTag(key).getDisplayName(Locale("es")).replaceFirstChar { it.titlecase(Locale("es")) } }
            .getOrNull()?.takeIf { it.isNotBlank() && !it.equals(key, ignoreCase = true) } ?: key.uppercase(Locale.ROOT)

    /** Flag for a language key (empty when it has no clear country), as Chimahon labels its sources. */
    fun flag(key: String): String {
        val region = FLAGS[key] ?: return ""
        return region.uppercase(Locale.ROOT).map { c -> String(Character.toChars(0x1F1E6 + (c - 'A'))) }.joinToString("")
    }

    private val NAMES = mapOf(
        "es" to "Español", "es-419" to "Español (Latinoamérica)", "en" to "English", "pt" to "Português", "pt-br" to "Português (Brasil)",
        "ja" to "日本語", "ko" to "한국어", "zh" to "中文", "zh-hans" to "中文 (简体)", "zh-hant" to "中文 (繁體)", "fr" to "Français",
        "de" to "Deutsch", "it" to "Italiano", "ru" to "Русский", "id" to "Bahasa Indonesia", "vi" to "Tiếng Việt", "th" to "ไทย",
        "tr" to "Türkçe", "ar" to "العربية", "pl" to "Polski", "uk" to "Українська", "hi" to "हिन्दी", "fil" to "Filipino",
        MULTI to "Varios",
    )

    private val WORDS = mapOf(
        "spanish" to "es", "english" to "en", "portuguese" to "pt", "japanese" to "ja", "korean" to "ko", "chinese" to "zh",
        "french" to "fr", "german" to "de", "italian" to "it", "russian" to "ru", "indonesian" to "id", "vietnamese" to "vi",
        "thai" to "th", "turkish" to "tr", "arabic" to "ar", "polish" to "pl", "ukrainian" to "uk",
    )

    private val FLAGS = mapOf(
        "es" to "ES", "es-419" to "MX", "en" to "US", "pt" to "PT", "pt-br" to "BR", "ja" to "JP", "ko" to "KR", "zh" to "CN",
        "zh-hans" to "CN", "zh-hant" to "TW", "fr" to "FR", "de" to "DE", "it" to "IT", "ru" to "RU", "id" to "ID", "vi" to "VN",
        "th" to "TH", "tr" to "TR", "ar" to "SA", "pl" to "PL", "uk" to "UA", "hi" to "IN", "fil" to "PH",
    )
}

/** Pinned and recently used sources of Explore, kept on the phone. */
object ExploreSourcePrefs {
    private const val FILE = "explore_sources"
    private val _pinned = MutableStateFlow<Set<String>>(emptySet())
    private val _recent = MutableStateFlow<List<String>>(emptyList())
    val pinned: StateFlow<Set<String>> = _pinned.asStateFlow()
    val recent: StateFlow<List<String>> = _recent.asStateFlow()
    @Volatile private var loaded = false

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun ensureLoaded(c: Context) {
        if (loaded) return
        val p = prefs(c)
        _pinned.value = p.getStringSet("pinned", emptySet()).orEmpty().toSet()
        _recent.value = p.getString("recent", null).orEmpty().split('\n').filter { it.isNotBlank() }
        loaded = true
    }

    fun togglePin(c: Context, id: String) {
        ensureLoaded(c)
        _pinned.value = ExploreSourceSections.togglePin(_pinned.value, id)
        prefs(c).edit().putStringSet("pinned", _pinned.value).apply()
    }

    fun used(c: Context, id: String) {
        ensureLoaded(c)
        _recent.value = ExploreSourceSections.pushRecent(_recent.value, id)
        prefs(c).edit().putString("recent", _recent.value.joinToString("\n")).apply()
    }
}
