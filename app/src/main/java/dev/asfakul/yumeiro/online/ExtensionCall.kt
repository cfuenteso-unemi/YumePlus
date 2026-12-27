/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.coroutineContext

/**
 * G10 ER-30 (NBUG-8): a timeout around extension code that does not depend on that code suspending.
 *
 * `withTimeout { api.load(url) }` only fires when the extension suspends; one that blocks its thread
 * (a blocking Jsoup/OkHttp call, `runBlocking`, `Thread.sleep`) kept the page loading for as long as it
 * blocked, and leaving the page waited for it too. Here the extension runs as a detached job and the
 * caller only awaits it, so the timeout (or the caller's own cancellation) returns at once and the job is
 * cancelled. A thread the extension really blocks lives on until the extension returns.
 * A timeout still throws [kotlinx.coroutines.TimeoutCancellationException], as before (ADR-029 rule 10).
 *
 * r65 CRASH-1 (2.7.2 SIGABRT reports, Pixel 6a / Android 17, 20–22 Dec): the detached jobs ran on the
 * shared [Dispatchers.IO]. A job whose caller timed out kept its thread while the extension blocked, so
 * a Yumix load or an all-repos search over hundreds of providers filled all 64 IO threads ("Dispatcher 72"
 * in the trail = 64 IO + 8 Default, 261–273 threads, RSS 525–953 MB) and the app's own IO (database,
 * images, player setup) queued behind them: freeze, then Android aborted the process. The jobs now run on
 * [lane], a view of IO capped at [LIMIT] threads: extensions can never hold more than that, and the
 * rest of the app keeps its IO threads. A job that times out while still queued never starts.
 */
internal object ExtensionCall {
    /** Most extension calls that run (and may block a thread) at the same time. */
    val LIMIT: Int get() = if (dev.asfakul.yumeiro.DeviceClass.lowEnd) 12 else 24

    /**
     * r75 item 73 (GroupV api33-lowram run 51767566946): the lane was a view of IO, so up to 24 extensions parsed
     * pages at normal priority next to the UI thread; on a 2-core phone Home frames waited for CPU (0.7-1.5 s
     * stalls in Compose layout, a different frame each sample). The lane now has its own threads at
     * THREAD_PRIORITY_BACKGROUND (same cap), like [ExtensionGuard.dispatcher].
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    internal val lane: CoroutineDispatcher by lazy {
        if (dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.EXTENSION_BG_PRIORITY)) ExtensionThreads.pool("yu-call-", LIMIT)
        else Dispatchers.IO.limitedParallelism(LIMIT)
    }

    private val detached by lazy { CoroutineScope(SupervisorJob() + lane) }

    suspend fun <T> bounded(timeoutMs: Long, block: suspend () -> T): T {
        // The caller's context minus its Job: ProviderBase and other elements still reach the extension.
        val work = detached.async(coroutineContext.minusKey(Job) + lane) { block() }
        try {
            return withTimeout(timeoutMs) { work.await() }
        } finally {
            work.cancel()
        }
    }
}
