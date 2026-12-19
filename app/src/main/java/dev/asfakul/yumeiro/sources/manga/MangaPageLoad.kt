/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.manga

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * r48 (#91, "manga reading is laggy, closes, loads slowly; the browser is smooth"): how reader pages are fetched
 * and decoded. Before, every page on screen or just off it was decoded at the same time (a fast fling started a
 * dozen decodes of up to 96 MB each: the app ran out of memory and closed), and a page was only downloaded when it
 * came on screen (one by one, so each page waited for its own download, where a browser loads them all ahead).
 * Now at most [DECODES] pages are decoded at once and the next [AHEAD] pages are downloaded to the disk copy
 * ([MangaPageBytes]) while the current one is read; one download per page even when asked twice.
 */
object MangaPageLoad {
    const val DECODES = 2
    const val AHEAD = 4
    private val gate = Semaphore(DECODES)
    private val active = AtomicInteger(0)
    private val peak = AtomicInteger(0)

    /** Most decodes that ran at the same time since [resetPeak] (for tests). */
    val peakDecodes: Int get() = peak.get()
    fun resetPeak() { peak.set(0); widest.set(0) }

    private val widest = AtomicInteger(0)
    /** r53 item 28: the widest page decoded since [resetPeak] (for tests: Original quality keeps the full width). */
    val widestDecoded: Int get() = widest.get()
    fun noteWidth(w: Int) { widest.accumulateAndGet(w) { a, b -> maxOf(a, b) } }
    private val decodedPages = AtomicInteger(0)
    /** r62 item 10 (5): page images decoded so far (tests: retranslating or showing the original decodes nothing). */
    val pagesDecoded: Int get() = decodedPages.get()
    fun noteDecoded() { decodedPages.incrementAndGet() }

    suspend fun <T> decode(block: suspend () -> T): T = gate.withPermit {
        val now = active.incrementAndGet()
        peak.accumulateAndGet(now) { a, b -> maxOf(a, b) }
        try { block() } finally { active.decrementAndGet() }
    }

    /** The pages to download ahead of [current] (the next [n], within the chapter). */
    fun ahead(current: Int, size: Int, n: Int = AHEAD): List<Int> =
        if (size <= 0) emptyList() else ((current.coerceAtLeast(0) + 1)..minOf(size - 1, current + n)).toList()
}
