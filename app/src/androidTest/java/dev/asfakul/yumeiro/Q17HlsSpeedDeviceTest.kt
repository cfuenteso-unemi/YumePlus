/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.network.NetworkClient
import dev.asfakul.yumeiro.online.download.HlsDownloader
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Q17 (r52, owner: "the internal downloader is stuck and never acts like 1DM/ADM"). On the device, against a
 * local server, through the app's own HTTP client:
 *  a) a 16-segment HLS stream whose host takes 400 ms per segment must not be fetched one segment at a time
 *     (16 × 400 ms = 6.4 s); several segments are in flight, and the file is still byte-for-byte in order;
 *  b) one segment whose first answer stalls for 25 s must not hold the download (old: the 20 s read timeout,
 *     then a retry); a second request for it is started once it is clearly slower than the others;
 *  c) resume is unchanged: with 6 segments recorded, those 6 are not fetched again and the file is complete.
 */
@RunWith(AndroidJUnit4::class)
class Q17HlsSpeedDeviceTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private lateinit var server: MockWebServer
    private val seg = 16
    private val segBytes = 192 * 1024
    private val data = Array(seg) { i -> ByteArray(segBytes) { ((it * 31 + i * 7) % 251).toByte() } }
    private val hits = ConcurrentHashMap<Int, AtomicInteger>()
    private val inFlight = AtomicInteger()
    private val maxInFlight = AtomicInteger()
    @Volatile private var delayMs = 400L
    @Volatile private var stallSegment = -1

    private fun log(s: String) = Log.i("YuQ17", s)

    @Before fun start() {
        // r54: Auto is 2 connections on low-end phones (all CI emulators count as low-end), so the test picks 4 in
        // the "Connections per download" setting, the way a person would, and checks that the download uses it.
        dev.asfakul.yumeiro.online.download.DownloadSettings.setConnections(ctx, 4)
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                if (path == "/v.m3u8") return MockResponse.Builder().addHeader("Content-Type", "application/vnd.apple.mpegurl").body(
                    buildString {
                        append("#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:4\n#EXT-X-MEDIA-SEQUENCE:0\n")
                        repeat(seg) { append("#EXTINF:4.0,\ns$it.ts\n") }
                        append("#EXT-X-ENDLIST\n")
                    },
                ).build()
                val i = Regex("""/s(\d+)\.ts""").matchEntire(path)?.groupValues?.get(1)?.toInt() ?: return MockResponse.Builder().code(404).build()
                val n = hits.getOrPut(i) { AtomicInteger() }.incrementAndGet()
                val now = inFlight.incrementAndGet(); maxInFlight.accumulateAndGet(now) { a, b -> maxOf(a, b) }
                try {
                    // The answer is held here, on this connection's thread, so parallel requests overlap for real.
                    Thread.sleep(if (i == stallSegment && n == 1) 25_000L else delayMs)
                } catch (_: InterruptedException) { }
                inFlight.decrementAndGet()
                return MockResponse.Builder().addHeader("Content-Type", "video/mp2t").body(Buffer().write(data[i])).build()
            }
        }
        server.start()
    }

    @After fun stop() {
        runCatching { server.close() }
        dev.asfakul.yumeiro.online.download.DownloadSettings.setConnections(ctx, 0)
    }

    private val url get() = "http://${server.hostName}:${server.port}/v.m3u8"
    private val expected get() = data.fold(ByteArray(0)) { a, b -> a + b }

    private fun save(out: File): Long = runBlocking { HlsDownloader(NetworkClient.get(ctx), emptyMap()).download(url, out) { _, _ -> } }

    @Test fun a_segmentsAreFetchedInParallelAndInOrder() {
        val out = File(ctx.cacheDir, "q17a.ts").apply { delete() }; File(out.parentFile, out.name + ".idx").delete()
        val t0 = System.nanoTime()
        val n = save(out)
        val ms = (System.nanoTime() - t0) / 1_000_000
        log("a: $seg segments × $delayMs ms in $ms ms, max in flight ${maxInFlight.get()}")
        assertEquals(expected.size.toLong(), n)
        assertArrayEquals("the file is the segments in order", expected, out.readBytes())
        assertTrue("segments were fetched one at a time (max in flight ${maxInFlight.get()})", maxInFlight.get() >= 3)
        assertTrue("16 × 400 ms segments took $ms ms (one at a time is 6400 ms)", ms < 3_200)
    }

    @Test fun b_aStalledSegmentDoesNotHoldTheDownload() {
        stallSegment = 5; delayMs = 150
        val out = File(ctx.cacheDir, "q17b.ts").apply { delete() }; File(out.parentFile, out.name + ".idx").delete()
        val t0 = System.nanoTime()
        save(out)
        val ms = (System.nanoTime() - t0) / 1_000_000
        log("b: stalled segment 5 asked ${hits[5]?.get()} times, download $ms ms")
        assertArrayEquals(expected, out.readBytes())
        assertTrue("a 25 s stall on one segment held the download for $ms ms", ms < 12_000)
    }

    @Test fun c_resumeSkipsRecordedSegments() {
        delayMs = 50
        val out = File(ctx.cacheDir, "q17c.ts").apply { delete() }
        out.writeBytes(data.take(6).fold(ByteArray(0)) { a, b -> a + b })
        File(out.parentFile, out.name + ".idx").writeText("6:${6L * segBytes}")
        save(out)
        assertArrayEquals(expected, out.readBytes())
        assertTrue("recorded segments were fetched again: ${(0 until 6).filter { hits.containsKey(it) }}", (0 until 6).none { hits.containsKey(it) })
        assertEquals("each new segment once", (6 until seg).map { 1 }, (6 until seg).map { hits[it]?.get() ?: 0 })
        out.delete()
    }
}
