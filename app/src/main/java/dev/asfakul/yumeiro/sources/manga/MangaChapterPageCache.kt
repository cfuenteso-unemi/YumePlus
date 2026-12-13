/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.manga

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Keeps the current and adjacent chapter page lists ready during one reader session. */
internal class MangaChapterPageCache(private val maxEntries: Int = 3) {
    private val mutex = Mutex()
    private val entries = LinkedHashMap<String, List<MangaPageRef>>(maxEntries, 0.75f, true)
    @Volatile private var snapshot: Map<String, List<MangaPageRef>> = emptyMap()

    init {
        require(maxEntries > 0)
    }

    suspend fun get(providerId: String, chapterUrl: String, load: suspend () -> List<MangaPageRef>): List<MangaPageRef> =
        mutex.withLock {
            val key = "$providerId|$chapterUrl"
            entries[key]?.let { return@withLock it }
            val pages = load()
            entries[key] = pages
            while (entries.size > maxEntries) entries.remove(entries.keys.first())
            snapshot = LinkedHashMap(entries)
            pages
        }

    fun peek(providerId: String, chapterUrl: String): List<MangaPageRef>? = snapshot["$providerId|$chapterUrl"]
}
