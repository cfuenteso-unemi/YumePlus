/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.image

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Q8 (r52, low-end smoothness audit): poster decoding is CPU work, and on a 4-core low-RAM phone it ran on
 * Dispatchers.IO threads at the same priority as the UI and render threads, so a fling that brought in a dozen
 * posters competed with drawing the frame. Decoding now has its own few threads, named [NAME_PREFIX], below the
 * UI in priority ([NICE]): a poster can arrive one frame later, a frame is not dropped for it. Network fetches
 * stay on IO (they mostly wait).
 */
object ImageThreads {
    const val NAME_PREFIX = "yu-img-"

    /** Linux nice value of a decode thread: 0 is the default (UI work is below 0), 10 is background. */
    const val NICE = 5

    /** Pure rule: how many decode threads (low-end phones get fewer, so decoding never fills every core). */
    fun count(lowEnd: Boolean): Int = if (lowEnd) 2 else 3

    fun decoder(lowEnd: Boolean): CoroutineDispatcher {
        val n = AtomicInteger()
        return Executors.newFixedThreadPool(count(lowEnd)) { r ->
            Thread({ runCatching { android.os.Process.setThreadPriority(NICE) }; r.run() }, NAME_PREFIX + n.incrementAndGet())
                .apply { isDaemon = true }
        }.asCoroutineDispatcher()
    }
}
