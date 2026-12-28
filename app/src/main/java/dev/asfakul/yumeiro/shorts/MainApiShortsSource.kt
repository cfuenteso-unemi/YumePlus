/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.shorts

import com.lagradost.cloudstream3.MainAPI
import dev.asfakul.yumeiro.online.LinkEvent
import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineLink
import dev.asfakul.yumeiro.online.OnlinePlayback
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.OnlineSubtitle
import dev.asfakul.yumeiro.stream.StreamRequest
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Item 84 C: any installed extension (CloudStream, Aniyomi, JS, Stremio…) or built-in source as a Shorts provider,
 * through the same calls the rest of the app uses (cache, timeouts, error isolation). Nothing provider-specific.
 */
class MainApiShortsSource(private val api: MainAPI) : ShortsSource {
    override val id: String get() = api.name
    override val name: String get() = api.name

    override suspend fun titles(page: Int): List<ShortTitle> {
        if (page > 1) return emptyList() // home rows are one page; their "See all" paging is not a Shorts feed
        return OnlineRepository.home(api).flatMap { it.items }.distinctBy { it.url }
            .map { ShortTitle(id, it.url, it.name, it.posterUrl, it.posterHeaders) }
    }

    override suspend fun episodes(title: ShortTitle): List<ShortEpisode> = episodesOf(title, OnlineRepository.load(api, title.id))

    override suspend fun stream(episode: ShortEpisode, maxHeight: Int): StreamRequest {
        val links = ArrayList<OnlineLink>()
        val subs = ArrayList<OnlineSubtitle>()
        withTimeoutOrNull(LINKS_MS) {
            OnlineRepository.links(api, episode.data).takeWhile { it !is LinkEvent.Done }.collect { ev ->
                when (ev) {
                    is LinkEvent.Link -> links += ev.link
                    is LinkEvent.Subtitle -> subs += ev.subtitle
                    else -> Unit
                }
            }
        }
        val best = best(links, maxHeight) ?: error("No playable link")
        return OnlinePlayback.request(episode.title.name, best, subs, episode.title.poster)
    }

    companion object {
        const val LINKS_MS = 25_000L

        /** Pure: the title's episodes (first version with any), by number; a movie is one episode. */
        fun episodesOf(title: ShortTitle, d: OnlineDetail): List<ShortEpisode> {
            val eps = d.episodes.values.firstOrNull { it.isNotEmpty() }.orEmpty()
                .withIndex().sortedWith(compareBy({ it.value.season ?: 0 }, { it.value.episode ?: Int.MAX_VALUE }, { it.index })).map { it.value }
            if (eps.isNotEmpty()) return eps.mapIndexed { i, e -> ShortEpisode(title, i, e.data, e.name) }
            return listOfNotNull(d.playData?.let { ShortEpisode(title, 0, it, null) })
        }

        /** Pure: the best video link at or under [maxHeight] (any when none is), never audio-only or a torrent. */
        fun best(links: List<OnlineLink>, maxHeight: Int): OnlineLink? {
            val video = links.filterNot { it.audioOnly || it.url.startsWith("magnet:") || it.url.substringBefore('?').endsWith(".torrent") }
            return video.filter { it.rank <= maxHeight }.maxByOrNull { it.rank } ?: video.minByOrNull { it.rank }
        }
    }
}
