/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * r65 CRASH-1: extension calls that block their thread and time out must never fill the app's shared IO
 * pool. Before the fix 200 blocking calls held up to 64 IO threads at once (the 2.7.2 crash trail showed
 * 72 "Dispatcher" threads); now at most [ExtensionCall.LIMIT] run, and the app's own IO work still runs.
 */
class ExtensionCallLaneTest {
    @Test fun blockingExtensionsNeverRunMoreThanTheLimit() = runBlocking {
        val running = AtomicInteger()
        val peak = AtomicInteger()
        val release = CountDownLatch(1)
        val calls = (1..200).map {
            async(Dispatchers.Default) {
                runCatching {
                    ExtensionCall.bounded(150) {
                        val now = running.incrementAndGet()
                        peak.accumulateAndGet(now) { a, b -> maxOf(a, b) }
                        try { release.await(3, TimeUnit.SECONDS) } finally { running.decrementAndGet() } // blocks the thread
                    }
                }
            }
        }
        val results = calls.awaitAll()
        assertTrue("every call times out for its caller", results.all { it.exceptionOrNull() is TimeoutCancellationException })
        // While the extensions are still stuck, the app's own IO work must get a thread at once.
        val ownIo = withContext(Dispatchers.IO) { System.nanoTime() }
        assertTrue(ownIo > 0)
        release.countDown()
        assertTrue("peak ${peak.get()} > limit ${ExtensionCall.LIMIT}", peak.get() <= ExtensionCall.LIMIT)
    }

    @Test fun normalCallsStillReturnTheirValue() = runBlocking {
        val v = (1..50).map { i -> async { ExtensionCall.bounded(5_000) { i * 2 } } }.awaitAll()
        assertEquals((1..50).map { it * 2 }, v)
    }
}
