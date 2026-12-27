/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r74

import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.SearchResponse
import dev.asfakul.yumeiro.diagnostics.Breakers
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.PriorityGate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

/**
 * 22-Dec item 71 (example: 1 of 4 extensions blocked by Cloudflare): after 3 failures the background sweep skips it
 * without asking; a search the person starts still asks.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class R74SweepBreakerTest {
    private class Blocked(override var name: String) : MainAPI() {
        override var mainUrl = "https://blocked.invalid"
        val calls = AtomicInteger()
        override suspend fun search(query: String): List<SearchResponse> { calls.incrementAndGet(); throw java.io.IOException("403 cloudflare") }
        override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse? = null
    }

    @Test fun openBreakerIsSkippedInTheSweepOnly() = runBlocking {
        Breakers.resetForTest()
        val api = Blocked("YuR74Blocked ${System.nanoTime()}")
        repeat(3) { i -> OnlineRepository.search("q$i ${System.nanoTime()}", listOf(api), lane = PriorityGate.BACKGROUND).first() }
        assertEquals(3, api.calls.get())
        val u = OnlineRepository.search("q4 ${System.nanoTime()}", listOf(api), lane = PriorityGate.BACKGROUND).first()
        assertEquals("open: skipped without asking", 3, api.calls.get())
        assertEquals(OnlineRepository.PAUSED, u.error)
        OnlineRepository.search("q5 ${System.nanoTime()}", listOf(api)).first()
        assertEquals("the person's own search still asks", 4, api.calls.get())
        Breakers.resetForTest()
    }
}
