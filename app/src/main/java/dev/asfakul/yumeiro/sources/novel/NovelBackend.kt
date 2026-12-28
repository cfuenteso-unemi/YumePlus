/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.novel

/**
 * R28 item 39: a novel source that is not an LNReader plugin (Legado book sources, Sora novel modules,
 * Mangayomi novel sources). Novels uses every format the same way: one list of sources, the same pages,
 * the same reader; only how a page is fetched differs. Answers are Yumeiro's own models.
 */
interface NovelBackend {
    suspend fun popular(page: Int, latest: Boolean): List<NovelItem>
    suspend fun search(query: String, page: Int): List<NovelItem>
    suspend fun details(path: String): NovelDetails
    /** More chapters for sources whose list is split in pages (most formats list them all in [details]). */
    suspend fun chapterPage(path: String, page: Int): List<NovelChapter> = emptyList()
    /** The chapter as HTML (plain text is wrapped in paragraphs by [NovelBackends.asHtml]). */
    suspend fun chapterHtml(path: String): String
    fun webUrl(path: String): String? = null
    /** False when the source has no list of its own (search only): Popular says so instead of showing nothing. */
    val hasPopular: Boolean get() = true
}

object NovelBackends {
    const val LNREADER = "lnreader"
    const val LEGADO = "legado"
    const val SORA = "sora"
    /** #109 item 6: MiruTime Lua plugins. */
    const val MIRUTIME = "mirutime"
    const val MANGAYOMI = "mangayomi"
    /** r55 item 33: a novel website added by its address (sources/websites). */
    const val WEBSITE = "website"
    /** r73 item 48: Mihon-format novel extensions (Tsundoku / NovelSourcery), see TsundokuNovels. */
    const val TSUNDOKU = "tsundoku"

    private val tag = Regex("<\\s*(p|div|br|h[1-6]|article|section|span|img)\\b", RegexOption.IGNORE_CASE)

    /** Plain text (one paragraph per line, as Legado and some Sora modules answer) becomes HTML; HTML stays. */
    fun asHtml(text: String): String {
        if (tag.containsMatchIn(text)) return text
        return text.replace("\r\n", "\n").split('\n').map { it.trim() }.filter { it.isNotEmpty() }
            .joinToString("") { "<p>" + it.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;") + "</p>" }
    }
}
