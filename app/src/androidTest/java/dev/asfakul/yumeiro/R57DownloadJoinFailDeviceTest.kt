/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.OnlineLink
import dev.asfakul.yumeiro.online.download.OnlineDownloads
import dev.asfakul.yumeiro.online.download.OnlineDownloads.Status
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r57 (r56 note: "DownloadWorker retries a deterministic join error forever, the item stays 'downloading'"). An HLS
 * stream whose audio rendition holds no audio (it points at the video-only playlist): both tracks download, the join
 * can never work. Real WorkManager → DownloadWorker. It must stop within a minute as FAILED with a join message, and
 * leave no track files behind. Old code: "Network error — No audio track…", retried with backoff (~4 min) while the
 * item showed as downloading. Markers: R57JOIN status=… error=… leftovers=… and R57JOIN_RESULT PASS|FAIL.
 */
@RunWith(AndroidJUnit4::class)
class R57DownloadJoinFailDeviceTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private val assets = InstrumentationRegistry.getInstrumentation().context.assets
    private var id: String? = null
    private var server: MockWebServer? = null
    private fun log(s: String) = Log.i("R57JOIN", s)

    @After fun tearDown() {
        id?.let { runCatching { OnlineDownloads.delete(ctx, it) } }
        runCatching { server?.close() }
    }

    private val master = """#EXTM3U
#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="English",LANGUAGE="en",DEFAULT=YES,AUTOSELECT=YES,URI="vo2.m3u8"
#EXT-X-STREAM-INF:BANDWIDTH=300000,RESOLUTION=320x180,CODECS="avc1.42c01e,mp4a.40.2",AUDIO="aud"
vo.m3u8
"""

    @Test fun joinThatCanNeverWorkFailsAtOnce() = runBlocking {
        val s = MockWebServer().also { server = it }
        val vo = assets.open("r53/vo.m3u8").use { String(it.readBytes()) }
        s.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val name = request.url.encodedPath.trimStart('/')
                if (name == "m.m3u8") return MockResponse.Builder().body(master).build()
                if (name == "vo2.m3u8") return MockResponse.Builder().body(vo).build()
                val bytes = runCatching { assets.open("r53/$name").use { it.readBytes() } }.getOrNull()
                return bytes?.let { MockResponse.Builder().body(Buffer().write(it)).build() } ?: MockResponse.Builder().code(404).build()
            }
        }
        s.start()
        OnlineDownloads.ensureLoaded(ctx)
        val title = "YuR57 join ${System.currentTimeMillis()}"
        val link = OnlineLink("Test", "test", s.url("/m.m3u8").toString(), null, 180, true, false, emptyMap())
        val err = OnlineDownloads.enqueue(ctx, title, "yu-test-r57", "t-r57-$title", "E1", null, emptyMap(), link)
        assertTrue("enqueue: $err", err == null)
        val itemId = OnlineDownloads.items.value.first { it.title == title }.id.also { id = it }
        val t0 = System.currentTimeMillis()
        var item = OnlineDownloads.get(itemId)
        var runningMs = 0L
        while (System.currentTimeMillis() - t0 < 75_000) {
            item = OnlineDownloads.get(itemId)
            if (item?.status == Status.FAILED || item?.status == Status.DONE) break
            if (item?.status == Status.RUNNING) runningMs += 250
            delay(250)
        }
        val ms = System.currentTimeMillis() - t0
        val dir = item?.let { OnlineDownloads.fileOf(ctx, it).parentFile }
        val base = item?.let { OnlineDownloads.fileOf(ctx, it).name }.orEmpty()
        val leftovers = dir?.listFiles()?.filter { base.isNotEmpty() && it.name.startsWith("$base.part") }?.map { it.name }.orEmpty()
        log("R57JOIN status=${item?.status} ms=$ms runningMs=$runningMs error='${item?.error}' leftovers=$leftovers")
        val ok = item?.status == Status.FAILED && item.error.orEmpty().contains("join", true) && leftovers.isEmpty()
        log("R57JOIN_RESULT ${if (ok) "PASS" else "FAIL"}")
        assertTrue("join failure: status=${item?.status} after $ms ms, error='${item?.error}', leftovers=$leftovers", ok)
    }
}
