/*
 * Yumeiro — Copyright (C) 2026 siamform
 * forkbycarl changes (2026-12-12): categories included in / excluded from the library update.
 * Licensed under the GNU General Public License v3.0 or later.
 */
package dev.asfakul.yumeiro.fork

import android.content.Context
import dev.asfakul.yumeiro.library.LibraryCategories
import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.sources.novel.NovelLibrary

/**
 * Like Mihon's "Categories" update setting: a title is updated when it is in an included category (or when nothing is
 * included) and in no excluded category. Excluded wins over included. Anime uses the Video categories; manga and
 * novels use the Reading ones (each with its own choice).
 */
object UpdateFilter {
    enum class Kind(val key: String, val label: String, val domain: LibraryCategories.Domain) {
        ANIME("anime", "anime", LibraryCategories.Domain.VIDEO),
        MANGA("manga", "manga", LibraryCategories.Domain.READING),
        NOVEL("novel", "novelas", LibraryCategories.Domain.READING),
    }

    private const val PREFS = "fork_updates"

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, 0)

    fun included(c: Context, kind: Kind): Set<String> = prefs(c).getStringSet("inc_${kind.key}", null).orEmpty().toSet()

    fun excluded(c: Context, kind: Kind): Set<String> = prefs(c).getStringSet("exc_${kind.key}", null).orEmpty().toSet()

    fun set(c: Context, kind: Kind, included: Set<String>, excluded: Set<String>) {
        prefs(c).edit()
            .putStringSet("inc_${kind.key}", included - excluded)
            .putStringSet("exc_${kind.key}", excluded)
            .apply()
    }

    /** Short text for the Settings row. */
    fun summary(c: Context, kind: Kind): String {
        val i = included(c, kind).size
        val e = excluded(c, kind).size
        return if (i == 0 && e == 0) "Todas" else listOfNotNull(
            if (i > 0) "Incluir $i" else null,
            if (e > 0) "Excluir $e" else null,
        ).joinToString(" · ")
    }

    /** Pure rule: [cats] are the category ids the title is in. */
    fun allows(included: Set<String>, excluded: Set<String>, cats: Set<String>): Boolean {
        if (cats.any { it in excluded }) return false
        return included.isEmpty() || cats.any { it in included }
    }

    private fun <T> pick(c: Context, kind: Kind, list: List<T>, cats: (LibraryCategories.Data, T) -> Set<String>): List<T> {
        val inc = included(c, kind)
        val exc = excluded(c, kind)
        if (inc.isEmpty() && exc.isEmpty()) return list
        LibraryCategories.Store.ensureLoaded(c, kind.domain)
        val data = LibraryCategories.Store.state(kind.domain).value
        return list.filter { allows(inc, exc, cats(data, it)) }
    }

    /**
     * forkbycarl UPD-LOG: why titles were left out, for the update log ("excluida «Raw»: 400 · sin categoría incluida: 15").
     * Names are the person's own; defaults use their id.
     */
    fun mangaReport(c: Context, list: List<MangaLibrary.Entry>): String = report(c, Kind.MANGA, list) { d, e -> d.of("m:" + e.key) }

    private fun <T> report(c: Context, kind: Kind, list: List<T>, cats: (LibraryCategories.Data, T) -> Set<String>): String {
        val inc = included(c, kind)
        val exc = excluded(c, kind)
        if (inc.isEmpty() && exc.isEmpty()) return "sin filtro de categorías"
        LibraryCategories.Store.ensureLoaded(c, kind.domain)
        val data = LibraryCategories.Store.state(kind.domain).value
        val name = { id: String -> data.categories.firstOrNull { it.id == id }?.name ?: id }
        val byExc = HashMap<String, Int>()
        var notIncluded = 0
        var noCategory = 0
        list.forEach { item ->
            val cs = cats(data, item)
            val hit = cs.firstOrNull { it in exc }
            when {
                hit != null -> byExc[hit] = (byExc[hit] ?: 0) + 1
                inc.isNotEmpty() && cs.none { it in inc } -> if (cs.isEmpty()) noCategory++ else notIncluded++
            }
        }
        return listOfNotNull(
            "incluidas: " + (if (inc.isEmpty()) "todas" else inc.joinToString { "«${name(it)}»" }),
            "excluidas: " + (if (exc.isEmpty()) "ninguna" else exc.joinToString { "«${name(it)}»" }),
            byExc.entries.joinToString { "fuera por «${name(it.key)}»: ${it.value}" }.ifBlank { null },
            if (notIncluded > 0) "fuera por no estar en una categoría incluida: $notIncluded" else null,
            if (noCategory > 0) "fuera por no tener categoría: $noCategory" else null,
        ).joinToString(" · ")
    }

    fun manga(c: Context, list: List<MangaLibrary.Entry>): List<MangaLibrary.Entry> =
        pick(c, Kind.MANGA, list) { d, e -> d.of("m:" + e.key) }

    fun novels(c: Context, list: List<NovelLibrary.Entry>): List<NovelLibrary.Entry> =
        pick(c, Kind.NOVEL, list) { d, e -> d.of("n:" + e.key) }

    fun anime(c: Context, list: List<OnlineBookmarks.Bookmark>): List<OnlineBookmarks.Bookmark> =
        pick(c, Kind.ANIME, list) { d, b -> LibraryCategories.videoIds(d, b) }
}
