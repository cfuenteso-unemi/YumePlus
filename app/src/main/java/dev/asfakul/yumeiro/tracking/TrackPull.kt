/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.tracking

import android.content.Context
import dev.asfakul.yumeiro.network.NetworkClient
import dev.asfakul.yumeiro.online.OnlineEpisode
import dev.asfakul.yumeiro.sources.manga.MangaChapter
import dev.asfakul.yumeiro.tracking.TrackerLists.Service
import dev.asfakul.yumeiro.tracking.mal.MalTrack
import dev.asfakul.yumeiro.tracking.v2.TrackQueue

/**
 * r53 item 18 (tracker two-way sync): progress already goes from Yumeiro to the trackers (TrackV2 / TitleTrack.save).
 * This is the other way: when a title page opens, the progress on the trackers the title is on (AniList, MyAnimeList,
 * Kitsu, Simkl, Trakt) marks the episodes / chapters up to it watched / read here. Only ever adds: nothing watched or
 * read here is taken away, and a lower tracker number changes nothing.
 *
 * Episodes are matched by number, so only a title shown as one season is marked (tracker entries count one season).
 */
object TrackPull {
    /** Pure → unit tested: episode data to mark watched for tracker progress [remote]. */
    fun episodesToMark(episodes: List<OnlineEpisode>, remote: Int, watched: (OnlineEpisode) -> Boolean): List<String> {
        val oneSeason = episodes.mapNotNull { it.season }.distinct().size <= 1
        return if (remote <= 0 || !oneSeason) emptyList()
        else episodes.withIndex().filter { (i, e) -> (e.episode ?: (i + 1)) <= remote && !watched(e) }.map { it.value.data }
    }

    /** Pure → unit tested: chapter urls to mark read for tracker progress [remote] (chapters without a number stay). */
    fun chaptersToMark(chapters: List<MangaChapter>, remote: Int, read: Set<String>): List<String> =
        numberedToMark(chapters.map { Triple(it.url, it.name, it.number.toDouble()) }, remote, read)

    /** Pure → unit tested: the same for any chapter list as (id, name, number) — novels use their chapter paths. */
    fun numberedToMark(chapters: List<Triple<String, String, Double?>>, remote: Int, read: Set<String>): List<String> {
        if (remote <= 0) return emptyList()
        return chapters.filter { (id, name, number) ->
            id !in read && (TrackQueue.chapterNumber(name, number?.takeIf { it >= 1.0 }) ?: Int.MAX_VALUE) <= remote
        }.map { it.first }
    }

    /** Pure → unit tested: the highest progress among the list entries found for this title. */
    fun highest(found: List<TrackerLists.Entry?>): Int = found.maxOfOrNull { it?.progress ?: 0 } ?: 0

    /**
     * The highest progress for title [key] on the trackers it is linked on (blocking; call off the main thread).
     * A tracker that fails to answer is left out; 0 when none is linked or signed in.
     */
    fun remoteProgress(context: Context, key: String, title: String, manga: Boolean, year: Int? = null): Int {
        TitleTrack.ensureLoaded(context)
        MalTrack.ensureLoaded(context)
        val links = TitleTrack.links.value[key].orEmpty().toMutableMap()
        MalTrack.links.value[key]?.let { m -> if (Service.MAL !in links) links[Service.MAL] = TitleTrack.Link(m.malId.toString(), m.title) }
        if (links.isEmpty()) return 0
        val client = NetworkClient.get(context)
        val found = links.filterKeys { it in TitleTrack.services(manga) && TitleTrack.signedIn(it) }.map { (s, link) ->
            runCatching {
                val list = TrackerLists.cached(s, manga) ?: TrackerLists.load(context, client, s, manga)
                TitleTrack.findInList(list, link, title, year)
            }.getOrNull()
        }
        return highest(found)
    }
}
