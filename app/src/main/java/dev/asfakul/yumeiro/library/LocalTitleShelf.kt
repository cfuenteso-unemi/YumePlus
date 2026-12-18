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
        titles.flatMapTo(HashSet()) { t -> LocalLibrary.episodes(t, videos).map { it.video.uri } }

    /** [videos] without the ones in [titled] while [hide] is on. Pure. */
    fun visible(videos: List<VideoItem>, titled: Set<String>, hide: Boolean): List<VideoItem> =
        if (!hide || titled.isEmpty()) videos else videos.filterNot { it.uri in titled }

    /**
     * The titles on [shelf]. Favourites: the title is marked as a favourite. Watching: an episode was started, newest
     * watch first. All: A–Z. Pure.
     */
    fun of(shelf: Shelf, titles: List<LocalLibrary.Title>, videos: List<VideoItem>): List<LocalLibrary.Title> = when (shelf) {
        Shelf.ALL -> titles.sortedBy { it.name.lowercase() }
        Shelf.FAVOURITE -> titles.filter { it.favorite }.sortedBy { it.name.lowercase() }
        Shelf.WATCHING -> titles.map { it to lastWatched(it, videos) }.filter { it.second > 0L }.sortedByDescending { it.second }.map { it.first }
    }

    private fun lastWatched(t: LocalLibrary.Title, videos: List<VideoItem>): Long =
        LocalLibrary.episodes(t, videos).maxOfOrNull { e -> if (e.video.playbackPositionMs > 0L || e.video.lastWatchedTimestamp > 0L) maxOf(e.video.lastWatchedTimestamp, 1L) else 0L } ?: 0L
}
