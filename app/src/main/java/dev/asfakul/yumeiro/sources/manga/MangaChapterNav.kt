/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.manga

/**
 * F-18: the chapters before and after the one being read. Sources list chapters newest first (Mihon /
 * Tachiyomi convention), but not all do, so when every chapter has a number the numbers decide; otherwise
 * the list is read newest first. Duplicated URLs count once.
 */
object MangaChapterNav {
    fun neighbours(chapters: List<MangaChapter>, currentUrl: String): Pair<MangaChapter?, MangaChapter?> {
        val reading = readingOrder(chapters)
        val i = reading.indexOfFirst { it.url == currentUrl }
        if (i < 0) return null to null
        return reading.getOrNull(i - 1) to reading.getOrNull(i + 1)
    }

    /** r53 item 28: the [n] chapters after [currentUrl], in reading order (empty when it is not in the list). */
    fun after(chapters: List<MangaChapter>, currentUrl: String, n: Int): List<MangaChapter> {
        val reading = readingOrder(chapters)
        val i = reading.indexOfFirst { it.url == currentUrl }
        return if (i < 0 || n <= 0) emptyList() else reading.drop(i + 1).take(n)
    }

    private fun readingOrder(chapters: List<MangaChapter>): List<MangaChapter> {
        val list = chapters.distinctBy { it.url }
        val numbered = list.isNotEmpty() && list.all { it.number >= 0f } && list.map { it.number }.distinct().size == list.size
        // MANGA-ORDER-1: without the source's numbers, numbers read from the names decide when every chapter has one.
        val named = !numbered && list.map { MangaChapterOrder.numberOf(it) }.let { n -> n.all { it >= 0f } && n.distinct().size == n.size }
        return when {
            numbered -> list.sortedBy { it.number }
            named -> MangaChapterOrder.readingOrder(list)
            else -> list.reversed()
        }
    }
}
