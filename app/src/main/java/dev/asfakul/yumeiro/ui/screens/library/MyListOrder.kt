/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.library

import android.content.Context
import dev.asfakul.yumeiro.online.OnlineBookmarks
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * r36 N1 (#74 "make library like AnymeX and Aniyomi"): what both apps' libraries have and My List lacked:
 * search inside the library, a sort (title, date added, last watched, new episodes) in either direction and a
 * "Downloaded" filter, plus a downloaded-count badge on each cover. Pure, so it is unit-tested.
 */
internal object MyListOrder {
    enum class Sort(val tag: String) { ADDED("added"), TITLE("title"), WATCHED("watched"), NEW_EPISODES("new_eps") }

    /**
     * [status] null = all, "FAV" = favorites, else a [OnlineBookmarks.Status] name. [watchedAt] and [downloaded] are
     * keyed by [OnlineBookmarks.Bookmark.key]. [descending] = newest / Z / most first.
     */
    fun apply(
        items: List<OnlineBookmarks.Bookmark>, query: String, status: String?, downloadedOnly: Boolean,
        sort: Sort, descending: Boolean, watchedAt: Map<String, Long>, downloaded: Map<String, Int>,
    ): List<OnlineBookmarks.Bookmark> {
        val kept = items.filter { b ->
            (status == null || (status == "FAV" && b.favorite) || b.status.name == status) &&
                (!downloadedOnly || (downloaded[b.key] ?: 0) > 0) &&
                LibrarySearch.matches(b.name, query)
        }
        val asc: Comparator<OnlineBookmarks.Bookmark> = when (sort) {
            Sort.ADDED -> compareBy { it.addedAt }
            Sort.TITLE -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            Sort.WATCHED -> compareBy<OnlineBookmarks.Bookmark> { watchedAt[it.key] ?: 0L }.thenBy { it.addedAt }
            Sort.NEW_EPISODES -> compareBy<OnlineBookmarks.Bookmark> { it.newEpisodes }.thenBy { it.addedAt }
        }
        return kept.sortedWith(if (descending) asc.reversed() else asc)
    }

    /** Default direction when a sort is picked: A→Z for title, newest / most first otherwise (as AnymeX). */
    fun defaultDescending(sort: Sort) = sort != Sort.TITLE
}

/** The open profile's My List sort (prefs "library_order", in Profiles.SCOPED_PREFS). */
internal object MyListOrderPrefs {
    const val PREFS = "library_order"
    data class Choice(val sort: MyListOrder.Sort = MyListOrder.Sort.ADDED, val descending: Boolean = true)

    private val _choice = MutableStateFlow(Choice())
    val choice: StateFlow<Choice> = _choice

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(
        runCatching { dev.asfakul.yumeiro.profiles.Profiles.prefsName(context, PREFS) }.getOrDefault(PREFS), Context.MODE_PRIVATE)

    fun init(context: Context) {
        val p = prefs(context)
        val sort = MyListOrder.Sort.entries.firstOrNull { it.tag == p.getString("sort", null) } ?: MyListOrder.Sort.ADDED
        _choice.value = Choice(sort, p.getBoolean("desc", MyListOrder.defaultDescending(sort)))
    }

    fun set(context: Context, choice: Choice) {
        _choice.value = choice
        prefs(context).edit().putString("sort", choice.sort.tag).putBoolean("desc", choice.descending).apply()
    }
}
