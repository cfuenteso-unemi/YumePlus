/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.manga

/** A manga / manhwa / comic / webtoon item in a list. */
data class MangaItem(val providerId: String, val url: String, val title: String, val cover: String?)

data class MangaListPage(val items: List<MangaItem>, val hasNext: Boolean)

data class MangaDetails(
    val providerId: String,
    val url: String,
    val title: String,
    val cover: String?,
    val author: String? = null,
    val description: String? = null,
    val genres: List<String> = emptyList(),
    val status: String? = null,
)

data class MangaChapter(
    val url: String,
    val name: String,
    val number: Float = -1f,
    val dateUpload: Long = 0,
    val scanlator: String? = null,
)

/** One page of a chapter. [imageUrl] may be null until [MangaProvider.resolve] is called. */
data class MangaPageRef(val index: Int, val url: String, val imageUrl: String?)

/** Image bytes for a page, plus its MIME type when known. */
class MangaImage(val bytes: ByteArray, val mime: String?)

/**
 * Reading source used by the manga reader. Mihon extensions and JavaScript sources implement it;
 * the UI never knows which one it is talking to.
 */
interface MangaProvider {
    /** Stable id, unique across ecosystems. */
    val id: String
    val name: String
    val lang: String
    val ecosystem: String
    val nsfw: Boolean
    val supportsLatest: Boolean
    val baseUrl: String?

    suspend fun popular(page: Int): MangaListPage
    suspend fun latest(page: Int): MangaListPage
    suspend fun search(query: String, page: Int): MangaListPage
    suspend fun details(url: String): MangaDetails
    suspend fun chapters(url: String): List<MangaChapter>
    suspend fun pages(chapterUrl: String): List<MangaPageRef>
    /** Downloads one page image (with the headers and cookies the source needs). */
    suspend fun image(page: MangaPageRef): MangaImage
    /** Headers cover images need (many sources check Referer / User-Agent). */
    fun coverHeaders(): Map<String, String> = emptyMap()
    /**
     * forkbycarl COVER-1: downloads a cover through the source's own HTTP client (its headers, cookie jar, Cloudflare
     * and other interceptors), like Mihon / Chimahon's cover fetcher. Null: the source has no client of its own.
     */
    suspend fun coverBytes(url: String): MangaImage? = null
    /** r44 (owner): the title's page on the source's own website, for "Open in browser"; null when there is none. */
    fun webUrl(url: String): String? = MangaWeb.join(baseUrl, url)
    /** r48 item 26: a chapter's own page on the source's website (its comments live there); null when none. */
    fun chapterWebUrl(chapterUrl: String): String? = webUrl(chapterUrl)

    /**
     * r44 (message 17, manga 2a): the source's own search filters (a fresh copy holding the ones in use), or null
     * when it has none. [useFilters] sets the ones [search] sends (null = the source's defaults).
     */
    fun sourceFilters(): eu.kanade.tachiyomi.source.model.FilterList? = null
    fun useFilters(filters: eu.kanade.tachiyomi.source.model.FilterList?) {}
    /** How many of the source's filters are changed from its defaults (0 = none in use). */
    fun filtersInUse(): Int = 0

    /**
     * r44 (message 17, manga 2b): the source's own settings (Mihon ConfigurableSource): the preferences file they
     * are kept in, or null when the source has no settings; [setupSettings] fills the screen with them.
     */
    fun settingsKey(): String? = null
    fun setupSettings(screen: androidx.preference.PreferenceScreen) {}
}

/** r44: a title's web address from the source's address and the title's own (absolute or a path). */
object MangaWeb {
    fun join(baseUrl: String?, url: String): String? {
        val u = url.trim()
        if (u.startsWith("https://", true) || u.startsWith("http://", true)) return u
        val base = baseUrl?.trim()?.trimEnd('/')?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) } ?: return null
        if (u.isEmpty()) return null
        return base + "/" + u.trimStart('/')
    }
}
