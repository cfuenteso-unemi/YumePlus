/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * 22-Dec item 80: extensions grouped by the language their manifest declares (English, Hindi, Tamil…), with a
 * count per language and a toggle per language. Nothing is hidden by default ("All languages"). The languages
 * turned off are saved per profile and per list ("videos" = Show videos from, "anime", "manga", "novel").
 */
object ExtensionLanguages {
    /** Extensions whose manifest names no language. */
    const val OTHER = "?"
    const val MULTI = "MULTI"

    fun codeOf(language: String?): String = ExtensionLabels.langCode(language) ?: OTHER

    /** Pure: each language with how many of [names] use it; most first, then by code, "Other" last. */
    fun counts(names: List<String>, language: (String) -> String?): List<Pair<String, Int>> =
        names.groupingBy { codeOf(language(it)) }.eachCount().entries
            .sortedWith(compareBy<Map.Entry<String, Int>> { it.key == OTHER }.thenByDescending { it.value }.thenBy { it.key })
            .map { it.key to it.value }

    /** Pure: [names] without the ones in a language turned off. The order is kept. */
    fun keep(names: List<String>, language: (String) -> String?, off: Set<String>): List<String> =
        if (off.isEmpty()) names else names.filter { codeOf(language(it)) !in off }

    /** Pure: turns [code] on or off. Turning every language off is the same as nothing off ("All languages"). */
    fun toggle(off: Set<String>, code: String, all: Collection<String>): Set<String> {
        val next = if (code in off) off - code else off + code
        return if (all.isNotEmpty() && all.all { it in next }) emptySet() else next
    }

    /** The language's own name in [locale] ("Hindi", "Tamil"); null for [OTHER] and [MULTI] (the screen words those). */
    fun displayName(code: String, locale: Locale = Locale.getDefault()): String? {
        if (code == OTHER || code == MULTI) return null
        val n = runCatching { Locale(code.lowercase()).getDisplayLanguage(locale) }.getOrNull()
        return if (n.isNullOrBlank() || n.equals(code, ignoreCase = true)) code
        else n.replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
    }

    private var prefs: SharedPreferences? = null
    private val _off = MutableStateFlow<Map<String, Set<String>>>(emptyMap())
    /** List → languages turned off there. */
    val off: StateFlow<Map<String, Set<String>>> = _off.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(
            dev.asfakul.yumeiro.profiles.Profiles.prefsName(context, "ext_languages"), Context.MODE_PRIVATE,
        ).also { prefs = it }
        _off.value = p.all.mapNotNull { (k, v) -> (v as? String)?.let { k to decode(it) } }.toMap()
    }

    fun set(context: Context, list: String, codes: Set<String>) {
        init(context)
        if ((_off.value[list] ?: emptySet()) == codes) return
        _off.value = _off.value + (list to codes)
        prefs?.edit()?.apply { if (codes.isEmpty()) remove(list) else putString(list, encode(codes)) }?.apply()
    }

    internal fun encode(codes: Set<String>): String = codes.sorted().joinToString(",")
    internal fun decode(s: String?): Set<String> = s.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()

    internal fun resetForTest() { prefs = null; _off.value = emptyMap() }
}
