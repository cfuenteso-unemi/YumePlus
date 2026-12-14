/*
 * Yumeiro — Copyright (C) 2026 siamform
 * forkbycarl changes (2026-12-14): a time limit that really ends the wait.
 * Licensed under the GNU General Public License v3.0 or later.
 */
package dev.asfakul.yumeiro.fork

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull

object UpdateGuard {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Like withTimeoutOrNull, but it also gives up on an extension that blocks its thread (a stuck request, a
     * Cloudflare WebView...). A plain withTimeoutOrNull waits for the blocked call to return. Here the call runs
     * apart: after [ms] the caller goes on and the call is left behind. Null means it timed out.
     */
    suspend fun <T> limit(ms: Long, block: suspend () -> T): T? {
        val call = scope.async { block() }
        return try {
            withTimeoutOrNull(ms) { call.await() }
        } finally {
            if (!call.isCompleted) call.cancel()
        }
    }
}
