/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.library

import dev.asfakul.yumeiro.data.model.VideoItem

/**
 * r53 item 28 (offline): My titles shown as All / Favourites / Watching, and the device videos that already belong to
 * one of the person's titles kept out of the Video tab's "All videos" list (they are reached through the title).
 */
object LocalTitleShelf {
    enum class Shelf(val key: String) { ALL("all"), FAVOURITE("fav"), WATCHING("watching") }

    /** The device videos that are an episode of any title (by uri). Pure. */
    fun inTitles(titles: List<LocalLibrary.Title>, videos: List<VideoItem>): Set<String> =
        titles.flatMapTo(HashSet()) { t -> LocalLibrary.episodes(t, videos, withHidden = true).map { it.video.uri } } // r62: hidden too

    /** [videos] without the ones in [titled] while [hide] is on, and never the ones [hidden] in a title (r62). Pure. */
    fun visible(videos: List<VideoItem>, titled: Set<String>, hide: Boolean, hidden: Set<String> = emptySet()): List<VideoItem> {
        val out = if (!hide || titled.isEmpty()) videos else videos.filterNot { it.uri in titled }
        return if (hidden.isEmpty()) out else out.filterNot { it.uri in hidden }
    }

    /** r62 item 28: every video uri hidden in one of [titles]. Pure. */
    fun hiddenIn(titles: List<LocalLibrary.Title>): Set<String> = titles.flatMapTo(HashSet()) { it.hidden }

    /**
     * The titles on [shelf]. Favourites: the title is marked as a favourite. Watching: an episode was started, newest
     * watch first. All: A–Z. Pure.
     */
    fun of(shelf: Shelf, titles: List<LocalLibrary.Title>, videos: List<VideoItem>): List<LocalLibrary.Title> = when (shelf) {
        Shelf.ALL -> titles.sortedBy { it.name.lowercase() }
        Shelf.FAVOURITE -> titles.filter { it.favorite }.sortedBy { it.name.lowercase() }
        Shelf.WATCHING -> titles.map { it to lastWatched(it, videos) }.filter { it.second > 0L }.sortedByDescending { it.second }.map { it.first }
    }

    internal fun lastWatched(t: LocalLibrary.Title, videos: List<VideoItem>): Long =
        LocalLibrary.episodes(t, videos).maxOfOrNull { e -> if (e.video.playbackPositionMs > 0L || e.video.lastWatchedTimestamp > 0L) maxOf(e.video.lastWatchedTimestamp, 1L) else 0L } ?: 0L

    // region r62 item 28: My titles under the same category tabs as saved titles (All, Favorites, Watching, ...)

    /** The key of [t] in the Video categories file: by folder (an auto folder title keeps it once edited), else id. */
    fun categoryKey(t: LocalLibrary.Title): String = "local:" + (t.folder?.let { "f:$it" } ?: t.id)

    /**
     * Category ids [t] is in. Favorites: its heart. Status: the one set here; else Watching once an episode was
     * started ([lastWatchedAt] > 0) — a title of one's own has no status of its own. Own categories add up. Pure.
     */
    fun categoryIds(d: LibraryCategories.Data, t: LocalLibrary.Title, lastWatchedAt: Long): Set<String> = buildSet {
        if (t.favorite) add(LibraryCategories.Builtin.FAVORITES.id)
        val own = d.of(categoryKey(t))
        val status = own.firstOrNull { LibraryCategories.Builtin.of(it)?.status != null }
        when {
            status != null -> add(status)
            lastWatchedAt > 0L -> add(LibraryCategories.Builtin.WATCHING.id)
        }
        addAll(own.filter { LibraryCategories.Builtin.of(it) == null })
    }

    /** Titles in category [id] (null = All): Watching newest watch first, the rest A–Z. Pure. */
    fun inCategory(d: LibraryCategories.Data, titles: List<LocalLibrary.Title>, videos: List<VideoItem>, id: String?): List<LocalLibrary.Title> {
        val watched = titles.associate { it.id to lastWatched(it, videos) }
        val list = if (id == null) titles else titles.filter { id in categoryIds(d, it, watched[it.id] ?: 0L) }
        return if (id == LibraryCategories.Builtin.WATCHING.id) list.sortedByDescending { watched[it.id] ?: 0L }
            else list.sortedBy { it.name.lowercase() }
    }

    /** Per category id, how many of [titles] are in it. Pure. */
    fun counts(d: LibraryCategories.Data, titles: List<LocalLibrary.Title>, videos: List<VideoItem>): Map<String, Int> {
        val out = HashMap<String, Int>()
        titles.forEach { t -> categoryIds(d, t, lastWatched(t, videos)).forEach { out[it] = (out[it] ?: 0) + 1 } }
        return out
    }

    /** What a Set categories pick means for [t]: its heart, and the status / own categories kept in the file. Pure. */
    fun pick(picked: List<String>): Pair<Boolean, Set<String>> {
        val fav = LibraryCategories.Builtin.FAVORITES.id
        return (fav in picked) to picked.filterTo(LinkedHashSet()) { it != fav }
    }

    // endregion
}
