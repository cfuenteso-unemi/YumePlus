/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r62

import dev.asfakul.yumeiro.online.telegram.td.TdException
import dev.asfakul.yumeiro.online.telegram.td.TdHub
import dev.asfakul.yumeiro.online.telegram.td.TdTransport
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

/** r62 crash item 8: TDLib's receive thread backs off and stops on a broken library instead of spinning or dying. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class R62TdHubTest {
    private class Broken : TdTransport {
        val receives = AtomicInteger()
        override fun createClientId(): Int = 1
        override fun send(clientId: Int, request: String) = Unit
        override fun receive(timeoutSeconds: Double): String? { receives.incrementAndGet(); throw UnsatisfiedLinkError("no tdjni") }
        override fun execute(request: String): String? = null
    }

    @Test fun backoffDoublesUpTo30Seconds() {
        assertEquals(listOf(1_000L, 2_000L, 4_000L, 8_000L, 16_000L, 30_000L, 30_000L), (1..7).map { TdHub.backoffMs(it) })
    }

    @Test fun aBrokenLibraryStopsTheLoopAndFailsWaitingCalls() = runBlocking {
        val t = Broken()
        val client = TdHub(t, pollSeconds = 0.01, backoffUnitMs = 10).newClient()
        val err = withTimeout(10_000) { runCatching { client.call("getMe", timeoutMs = 8_000) }.exceptionOrNull() }
        assertTrue("the call fails with Telegram is closed: $err", err is TdException && err.message.orEmpty().contains("closed"))
        assertTrue(client.closed)
        Thread.sleep(300)
        assertEquals("no spinning: the loop stopped after ${TdHub.MAX_FAILS} tries", TdHub.MAX_FAILS, t.receives.get())
    }
}
