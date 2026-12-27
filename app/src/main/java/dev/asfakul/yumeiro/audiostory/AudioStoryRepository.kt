/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.audiostory

import dev.asfakul.yumeiro.data.model.AudioTrack
import dev.asfakul.yumeiro.network.NetworkClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

/**
 * 22-Dec item 19: reads stories from a provider. One page at a time; [search] with a blank query is the
 * provider's own list (latest or most listened). Nothing here throws: a provider that doesn't answer gives an
 * empty page, and the screen says so.
 */
object AudioStoryRepository {
    const val PAGE = 30
    private const val LIBRIVOX_API = "https://librivox.org/api/feed/audiobooks/?format=json&extended=1"

    /** Tests: answers by URL instead of the network. */
    @Volatile internal var fetchForTest: ((String) -> String?)? = null

    suspend fun page(p: StoryProvider, query: String, page: Int, language: String?): List<Story> {
        val q = query.trim()
        val stories = when (p.engine) {
            Engine.LIBRIVOX -> librivox(p, q, page, erotica = false)
            Engine.LIBRIVOX_EROTICA -> librivox(p, q, page, erotica = true)
            Engine.ARCHIVE -> archive(p, q, page, language)
            Engine.AUDIOBOOK_BANGLA -> audiobookBangla(p, q, page)
            Engine.FEED -> feed(p, q, page)
        }
        return stories.filter { language == null || it.language == null || it.language == language }
    }

    /** The chapters of [s]; the list's own when it had them, otherwise asked from the provider. */
    suspend fun chapters(p: StoryProvider, s: Story): List<Chapter> {
        if (s.chapters.isNotEmpty() || p.engine != Engine.ARCHIVE) return s.chapters
        return ArchiveParse.chapters(get("https://archive.org/metadata/${enc(s.id)}"), s.id)
    }

    /** The chapters as player tracks: one queue, the story's cover as the art, YouTube chapters through the YouTube path. */
    fun tracks(p: StoryProvider, s: Story, chapters: List<Chapter>): List<AudioTrack> = chapters.mapIndexed { i, c ->
        val uri = if (c.url.startsWith(AudiobookBanglaParse.YT_PREFIX)) {
            dev.asfakul.yumeiro.youtube.YouTubeAudioDataSource.uriFor(c.url.removePrefix(AudiobookBanglaParse.YT_PREFIX))
        } else c.url
        AudioTrack(
            id = "story:${p.id}:${s.id}:$i", title = if (chapters.size == 1) s.title else c.title,
            artist = s.author.ifBlank { p.name }, album = s.title, durationMs = c.durationSec * 1000L, uri = uri,
            albumArtUri = s.cover, folderName = p.name, folderPath = p.site,
        )
    }

    private suspend fun librivox(p: StoryProvider, q: String, page: Int, erotica: Boolean): List<Story> {
        val paging = "&limit=$PAGE&offset=${page * PAGE}"
        val genre = if (erotica) "&genre=Erotica" else ""
        if (q.isEmpty()) return withGenres(get(LIBRIVOX_API + genre + paging), p.id, erotica)
        // LibriVox matches a title from its start and an author by name; both are asked and merged.
        val byTitle = withGenres(get(LIBRIVOX_API + genre + "&title=${enc("^$q")}" + paging), p.id, erotica)
        val byAuthor = withGenres(get(LIBRIVOX_API + genre + "&author=${enc(q)}" + paging), p.id, erotica)
        return (byTitle + byAuthor).distinctBy { it.id }
    }

    /** The general list leaves out LibriVox's Erotica genre (it lives in the adult section). */
    private fun withGenres(json: String?, providerId: String, erotica: Boolean): List<Story> {
        if (erotica) return LibriVoxParse.books(json, providerId)
        val genres = LibriVoxParse.genres(json)
        return LibriVoxParse.books(json, providerId).filter { s ->
            genres[s.id].orEmpty().none { it.equals("Erotica", true) } && !AudioStoryCatalog.looksAdult(s.title)
        }
    }

    private suspend fun archive(p: StoryProvider, q: String, page: Int, language: String?): List<Story> {
        val words = q.replace(dev.asfakul.yumeiro.text.RegexCache.get("[^\\p{L}\\p{N} ]"), " ").trim()
        var full = "(${p.query})"
        if (words.isNotEmpty()) full += " AND (title:($words) OR creator:($words) OR subject:($words))"
        if (language == "bn" && "bn" !in p.languages) full += " AND language:(Bengali OR ben)"
        val url = "https://archive.org/advancedsearch.php?q=${enc(full)}&fl%5B%5D=identifier&fl%5B%5D=title&fl%5B%5D=creator" +
            "&fl%5B%5D=subject&fl%5B%5D=language&fl%5B%5D=description&sort%5B%5D=downloads+desc&rows=$PAGE&page=${page + 1}&output=json"
        return ArchiveParse.docs(get(url), p.id, p.adult).map { s -> s.copy(language = s.language ?: p.languages.singleOrNull()) }
    }

    private suspend fun audiobookBangla(p: StoryProvider, q: String, page: Int): List<Story> {
        val url = if (q.isEmpty()) "https://audiobookbangla.com/audiobooks?sortby=latest&page=${page + 1}"
        else "https://audiobookbangla.com/search?q=${enc(q)}&page=${page + 1}"
        return AudiobookBanglaParse.cards(get(url), p.id).filter { !AudioStoryCatalog.looksAdult(it.title) }
    }

    /** A feed is one page; a search filters it by title. */
    private suspend fun feed(p: StoryProvider, q: String, page: Int): List<Story> {
        if (page > 0) return emptyList()
        val items = FeedParse.items(get(p.query), p.id).map { it.copy(language = p.languages.singleOrNull()?.takeIf { l -> l != "mul" }) }
        val general = if (p.adult) items else items.filter { !AudioStoryCatalog.looksAdult(it.title) }
        return if (q.isEmpty()) general else general.filter { it.title.contains(q, true) || it.author.contains(q, true) }
    }

    /** Checks a feed a person wants to add: its own title when it has playable items, null otherwise. */
    suspend fun probeFeed(url: String): String? {
        val xml = get(url) ?: return null
        return if (FeedParse.items(xml, "probe").isEmpty()) null else FeedParse.title(xml).orEmpty()
    }

    private suspend fun get(url: String): String? = fetchForTest?.invoke(url) ?: withContext(Dispatchers.IO) {
        runCatching {
            val call = NetworkClient.get().newCall(Request.Builder().url(url).header("User-Agent", "Yumeiro (https://yumeiro.click)").build())
            call.timeout().timeout(TIMEOUT_SEC, java.util.concurrent.TimeUnit.SECONDS)
            call.execute().use { r -> if (r.isSuccessful) r.body.string() else null }
        }.getOrNull()
    }

    private const val TIMEOUT_SEC = 25L
}

private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8")
