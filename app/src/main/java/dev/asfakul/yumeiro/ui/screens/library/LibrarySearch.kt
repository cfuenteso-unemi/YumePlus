/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.library

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.Normalizer

/**
 * r53 item 22: one search rule for every library shelf (Video My List, Manga, Novels). Case, accents and
 * punctuation are ignored and every typed word has to appear, so "re zero" finds "Re:Zero" and
 * "kimetsu yaiba" finds "Kimetsu no Yaiba".
 */
internal object LibrarySearch {
    /** The search field shows once a shelf holds this many titles (one title needs no search). */
    const val FROM = 2

    private val MARKS = Regex("\\p{M}+")
    private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")

    fun words(text: String): List<String> =
        Normalizer.normalize(text, Normalizer.Form.NFD).replace(MARKS, "").lowercase()
            .split(NON_WORD).filter { it.isNotEmpty() }

    fun matches(name: String, query: String): Boolean {
        val want = words(query)
        if (want.isEmpty()) return true
        val have = words(name)
        return want.all { w -> have.any { it.contains(w) } } || have.joinToString("").contains(want.joinToString(""))
    }

    fun <T> filter(items: List<T>, query: String, name: (T) -> String): List<T> =
        if (words(query).isEmpty()) items else items.filter { matches(name(it), query) }
}

/**
 * r53 item 22: a shelf's search field (from [LibrarySearch.FROM] titles) and, when the search leaves nothing of
 * [before] titles, a "Nothing matches." row. Tags: `<tag>_search`, `<tag>_none`.
 */
internal fun androidx.compose.foundation.lazy.LazyListScope.shelfSearch(
    total: Int, before: Int, after: Int, query: androidx.compose.runtime.MutableState<String>, tag: String,
) {
    if (total >= LibrarySearch.FROM) item(tag + "_search") {
        dev.asfakul.yumeiro.ui.components.YuSearchField(query.value, { query.value = it }, dev.asfakul.yumeiro.l10n.tr(dev.asfakul.yumeiro.R.string.search, "Search"), tag + "_search")
    }
    if (before > 0 && after == 0) item(tag + "_none") {
        androidx.compose.material3.Text(
            dev.asfakul.yumeiro.l10n.tr(dev.asfakul.yumeiro.R.string.nothing_matches, "Nothing matches."),
            color = dev.asfakul.yumeiro.ui.theme.TextTertiary, fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp).testTag(tag + "_none"),
        )
    }
}
