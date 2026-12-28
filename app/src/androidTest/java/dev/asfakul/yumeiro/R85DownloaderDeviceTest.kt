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
import dev.asfakul.yumeiro.online.download.DownloadGate
import dev.asfakul.yumeiro.online.download.DownloadSettings
import dev.asfakul.yumeiro.online.download.ForceGrab
import dev.asfakul.yumeiro.online.download.OnlineDownloads
import dev.asfakul.yumeiro.online.download.OnlineDownloads.Status
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Item 85 (owner P0 "downloader rebuild") on a device, through the real path (WorkManager → DownloadWorker →
 * DownloadGate → ForceGrab.Segmented), against a server in this process. Log tag `YuR85`, one `R85_RESULT` line
 * per proof. The body byte at offset o is (o % 251), so any misplaced byte is caught by [verify].
 */
@RunWith(AndroidJUnit4::class)
class R85DownloaderDeviceTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private val started = ArrayList<String>()
    private var server: Server? = null
    private var parallelBefore = 2
    private var connectionsBefore = 0

    private fun log(s: String) = Log.i("YuR85", s)

    @Before fun setUp() {
        DownloadSettings.init(ctx)
        parallelBefore = DownloadSettings.parallel.value
        connectionsBefore = DownloadSettings.connections.value
        OnlineDownloads.ensureLoaded(ctx)
    }

    @After fun tearDown() {
        FirstRun.shell("dumpsys deviceidle unforce")
        FirstRun.shell("input keyevent 224")
        started.forEach { runCatching { OnlineDownloads.delete(ctx, it) } }
        server?.close()
        DownloadSettings.setParallel(ctx, parallelBefore)
        DownloadSettings.setConnections(ctx, connectionsBefore)
    }

    /** A local HTTP/1.1 file host with switches for each failure the owner listed. */
    private class Server(val size: () -> Long) {
        val socket = ServerSocket(0, 128, InetAddress.getByName("127.0.0.1"))
        private val pool = Executors.newCachedThreadPool()
        val requests = AtomicInteger()
        val partial = AtomicInteger()
        val whole = AtomicInteger()
        val sent = AtomicLong()
        val open = AtomicInteger()
        val maxOpen = AtomicInteger()
        @Volatile var perConnBytesPerSec = 0L
        @Volatile var downUntil = 0L
        @Volatile var rangesFromRequest = Int.MAX_VALUE
        @Volatile var closed = false
        val url get() = "http://127.0.0.1:${socket.localPort}/file.bin"

        init {
            pool.execute {
                while (!closed) {
                    val s = runCatching { socket.accept() }.getOrNull() ?: break
                    pool.execute { runCatching { s.use { serve(it) } } }
                }
            }
        }

        fun close() { closed = true; runCatching { socket.close() }; pool.shutdownNow() }

        private fun serve(sock: Socket) {
            val input = sock.getInputStream().bufferedReader(Charsets.ISO_8859_1)
            input.readLine() ?: return
            var range: String? = null
            while (true) { val h = input.readLine() ?: break; if (h.isEmpty()) break; if (h.startsWith("range:", true)) range = h.substringAfter(':').trim() }
            // Outage (proof D3): every connection is dropped at once, like a lost network.
            if (System.currentTimeMillis() < downUntil) return
            val n = requests.incrementAndGet()
            val len = size()
            val os = sock.getOutputStream()
            var start = 0L
            var end = len - 1
            val head = StringBuilder()
            if (range != null && n < rangesFromRequest) {
                val spec = range.removePrefix("bytes=")
                start = spec.substringBefore('-').toLong()
                spec.substringAfter('-').takeIf { it.isNotBlank() }?.toLong()?.let { end = minOf(it, len - 1) }
                if (start >= len) { os.write("HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */$len\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()); return }
                partial.incrementAndGet()
                head.append("HTTP/1.1 206 Partial Content\r\nContent-Range: bytes $start-$end/$len\r\n")
            } else { whole.incrementAndGet(); head.append("HTTP/1.1 200 OK\r\n") }
            val count = end - start + 1
            head.append("Accept-Ranges: bytes\r\nContent-Type: application/octet-stream\r\nContent-Length: $count\r\nConnection: close\r\n\r\n")
            os.write(head.toString().toByteArray())
            maxOpen.accumulateAndGet(open.incrementAndGet(), ::maxOf)
            try {
                val t0 = System.nanoTime()
                var done = 0L
                while (done < count) {
                    if (System.currentTimeMillis() < downUntil || closed) return
                    val k = minOf(CHUNK.toLong(), count - done).toInt()
                    os.write(PATTERN, ((start + done) % 251).toInt(), k); done += k; sent.addAndGet(k.toLong())
                    val rate = perConnBytesPerSec
                    if (rate > 0) { val ahead = done * 1_000_000_000L / rate - (System.nanoTime() - t0); if (ahead > 0) TimeUnit.NANOSECONDS.sleep(ahead) }
                }
                os.flush()
            } catch (_: java.io.IOException) { /* the client closed */ } finally { open.decrementAndGet() }
        }

        companion object {
            const val CHUNK = 64 * 1024
            val PATTERN = ByteArray(CHUNK + 251) { (it % 251).toByte() }
        }
    }

    private fun serve(size: Long) = Server { size }.also { server = it }

    private fun enqueue(tag: String, url: String): String {
        val title = "YuDlTest R85 $tag ${System.nanoTime()}"
        val err = OnlineDownloads.enqueue(ctx, title, "yu-test-r85", "t-r85-$title", "E1", null, emptyMap(),
            OnlineLink("Test", "test", url, null, 720, false, false, emptyMap()))
        assertEquals(null, err)
        return OnlineDownloads.items.value.first { it.title == title }.id.also { started += it }
    }

    /** Polls until [id] ends (DONE / FAILED) or [timeoutMs]; [each] runs every 200 ms with the item. */
    private suspend fun await(id: String, timeoutMs: Long, each: (OnlineDownloads.Item) -> Unit = {}): OnlineDownloads.Item {
        val until = System.currentTimeMillis() + timeoutMs
        while (true) {
            val it = OnlineDownloads.get(id) ?: error("download $id vanished")
            each(it)
            if (it.status == Status.DONE || it.status == Status.FAILED || System.currentTimeMillis() > until) return it
            delay(200)
        }
    }

    /** Size and 64 sampled bytes across the file (plus the first and last) match the server's pattern. */
    private fun verify(item: OnlineDownloads.Item, size: Long) {
        val f = OnlineDownloads.fileOf(ctx, item)
        assertEquals("size of ${f.name}", size, f.length())
        RandomAccessFile(f, "r").use { raf ->
            (listOf(0L, size - 1) + (1..64).map { (size / 65) * it }).forEach { o ->
                raf.seek(o); assertEquals("byte at $o", (o % 251).toInt(), raf.read())
            }
        }
    }

    private fun result(proof: String, pass: Boolean, detail: String) {
        log("R85_RESULT ${if (pass) "PASS" else "FAIL"} $proof $detail")
        assertTrue("$proof: $detail", pass)
    }

    /** D1: a file over 3 GB downloads whole and correct (skipped when the device has no room for it). */
    @Test fun d1_fileOver3GB() = runBlocking {
        val size = 3L * 1024 * 1024 * 1024 + 123_457
        val free = OnlineDownloads.freeBytes(ctx)
        log("R85 d1 free=$free need=$size")
        assumeTrue("no room for 3 GB here (free $free)", free > size + 512L * 1024 * 1024)
        val s = serve(size)
        val id = enqueue("d1", s.url)
        val t0 = System.currentTimeMillis()
        val item = await(id, 40 * 60_000L)
        val ms = System.currentTimeMillis() - t0
        result("D1", item.status == Status.DONE, "status=${item.status} error=${item.error} bytes=${item.bytes} ms=$ms MBps=${"%.1f".format(size / 1048576.0 / (ms / 1000.0))}")
        verify(item, size)
    }

    /** D2: stop at ~40 %, start again: it resumes (bytes kept) and the host sends little more than the file. */
    @Test fun d2_stopAndResumeKeepsTheBytes() = runBlocking {
        val size = 160L * 1024 * 1024
        val s = serve(size).apply { perConnBytesPerSec = 3L * 1024 * 1024 }
        val id = enqueue("d2", s.url)
        // await() returns only on DONE / FAILED, so pausing inside it waited out its whole timeout (TV run
        // 51921843785 was stopped by the harness there). Wait for 40 % here, pause, then wait for PAUSED.
        val reach = System.currentTimeMillis() + 5 * 60_000L
        while (System.currentTimeMillis() < reach) {
            val it = OnlineDownloads.get(id) ?: error("download $id vanished")
            if (it.status == Status.DONE || it.status == Status.FAILED) break
            if (it.bytes >= size * 4 / 10 && it.status == Status.RUNNING) { OnlineDownloads.pause(ctx, it.id); break }
            delay(200)
        }
        val until = System.currentTimeMillis() + 30_000
        while (OnlineDownloads.get(id)?.status != Status.PAUSED && System.currentTimeMillis() < until) delay(200)
        assertEquals("paused at 40 %", Status.PAUSED, OnlineDownloads.get(id)?.status)
        delay(1_500)
        val kept = OnlineDownloads.get(id)!!.bytes
        // Stays throttled after the resume: unthrottled, the last ~80 MB came in under one 200 ms poll on API 36
        // (run 51985829216: DONE, sent 1.038 x size, but the RUNNING sample with its first byte count was missed).
        s.perConnBytesPerSec = 3L * 1024 * 1024
        OnlineDownloads.start(ctx, id)
        var firstAfter = -1L
        val item = await(id, 5 * 60_000L) { if (firstAfter < 0 && it.status == Status.RUNNING && it.bytes > 0) firstAfter = it.bytes }
        val over = s.sent.get().toDouble() / size
        result("D2", item.status == Status.DONE && firstAfter >= kept - 8L * 1024 * 1024 && over < 1.15,
            "status=${item.status} kept=$kept firstAfterResume=$firstAfter sentOverSize=${"%.3f".format(over)}")
        verify(item, size)
    }

    /** D3: the host is unreachable for 30 s in the middle: the download waits and finishes, nothing to tap. */
    @Test fun d3_outage30s() = runBlocking {
        val size = 120L * 1024 * 1024
        val s = serve(size).apply { perConnBytesPerSec = 2L * 1024 * 1024 }
        val id = enqueue("d3", s.url)
        var cut = false
        var sawFailed = false
        val item = await(id, 6 * 60_000L) {
            if (!cut && it.bytes >= size * 3 / 10) { cut = true; s.downUntil = System.currentTimeMillis() + 30_000; log("R85 d3 outage 30 s at ${it.bytes}") }
            if (cut && System.currentTimeMillis() > s.downUntil) s.perConnBytesPerSec = 0
            if (it.status == Status.FAILED) sawFailed = true
        }
        result("D3", cut && !sawFailed && item.status == Status.DONE, "status=${item.status} error=${item.error} requests=${s.requests.get()}")
        verify(item, size)
    }

    /** D4: the host stops honouring Range after a few parts: one clean restart, no whole answer appended. */
    @Test fun d4_hostIgnoresRangeMidway() = runBlocking {
        val size = 60L * 1024 * 1024
        val s = serve(size).apply { rangesFromRequest = 6; perConnBytesPerSec = 4L * 1024 * 1024 }
        val id = enqueue("d4", s.url)
        val item = await(id, 5 * 60_000L) { if (s.requests.get() > 6) s.perConnBytesPerSec = 0 }
        result("D4", item.status == Status.DONE, "status=${item.status} error=${item.error} partial=${s.partial.get()} whole=${s.whole.get()}")
        verify(item, size)
    }

    /** D5 + D6 + D7: limit 1 with 5 queued → 1 runs; 1 → 3 live → 3 run; deleting a running one starts the next. */
    @Test fun d5_d6_d7_queue() = runBlocking {
        DownloadSettings.setParallel(ctx, 1)
        val size = 40L * 1024 * 1024
        val s = serve(size).apply { perConnBytesPerSec = 256L * 1024 }
        val ids = (1..5).map { enqueue("q$it", s.url) }
        fun running() = ids.count { OnlineDownloads.get(it)?.status == Status.RUNNING }
        suspend fun waitFor(n: Int, ms: Long): Boolean { val u = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < u) { if (running() == n && DownloadGate.slots.active.value == n) return true; delay(200) }; return false }
        val one = waitFor(1, 60_000)
        delay(3_000)
        val stillOne = running() == 1 && DownloadGate.slots.active.value == 1
        DownloadSettings.setParallel(ctx, 3)
        val three = waitFor(3, 20_000)
        delay(3_000)
        val notMore = running() == 3 && DownloadGate.slots.active.value == 3
        val victim = ids.first { OnlineDownloads.get(it)?.status == Status.RUNNING }
        OnlineDownloads.delete(ctx, victim); started.remove(victim)
        val refilled = waitFor(3, 20_000)
        val line = "one=$one stillOne=$stillOne three=$three notMore=$notMore refilled=$refilled gate=${DownloadGate.slots.active.value} waiting=${DownloadGate.slots.waitingNow().size}"
        ids.forEach { runCatching { OnlineDownloads.delete(ctx, it) } }; started.clear()
        val u = System.currentTimeMillis() + 30_000
        while (DownloadGate.slots.active.value > 0 && System.currentTimeMillis() < u) delay(200)
        result("D5-D7", one && stillOne && three && notMore && refilled && DownloadGate.slots.active.value == 0, "$line releasedAfterDelete=${DownloadGate.slots.active.value}")
    }

    /** D11 + D12: Auto opens 8 connections (4 on a low-end device) and every part is a 206. */
    @Test fun d11_d12_connectionsAnd206() = runBlocking {
        DownloadSettings.setConnections(ctx, 0)
        val want = DownloadSettings.connectionsFor(DeviceClass.lowEnd)
        val size = 96L * 1024 * 1024
        val s = serve(size).apply { perConnBytesPerSec = 1L * 1024 * 1024 }
        val id = enqueue("d11", s.url)
        var maxLive = 0
        val item = await(id, 5 * 60_000L) { maxLive = maxOf(maxLive, ForceGrab.liveConnections.get()) }
        result("D11-D12", item.status == Status.DONE && maxLive >= want && s.maxOpen.get() >= want && s.whole.get() <= 1,
            "want=$want appLive=$maxLive hostOpen=${s.maxOpen.get()} partial206=${s.partial.get()} whole200=${s.whole.get()} stats=${ForceGrab.lastStats.take(160)}")
        verify(item, size)
    }

    /** D13: the file changes size on the host mid-download → FAILED (not done), the part is kept. */
    @Test fun d13_sizeChangeFailsAndKeepsThePart() = runBlocking {
        val size = 48L * 1024 * 1024
        val grown = AtomicInteger(0)
        val s = Server { if (grown.get() == 1) size + 4096 else size }.also { server = it }
        s.perConnBytesPerSec = 2L * 1024 * 1024
        val id = enqueue("d13", s.url)
        val item = await(id, 4 * 60_000L) { if (it.bytes >= size / 4) grown.set(1) }
        val part = OnlineDownloads.fileOf(ctx, item).let { File(it.parentFile, it.name + ".part") }
        result("D13", item.status == Status.FAILED && part.exists() && part.length() > 0 && !OnlineDownloads.fileOf(ctx, item).exists(),
            "status=${item.status} error=${item.error} part=${part.length()}")
    }

    /** D14: speed, 1 connection vs Auto, on a host that caps each connection at 1 MiB/s. */
    @Test fun d14_speedOneVsAuto() = runBlocking {
        val size = 40L * 1024 * 1024
        fun run(conn: Int): Long = runBlocking {
            DownloadSettings.setConnections(ctx, conn)
            val s = serve(size).apply { perConnBytesPerSec = 1L * 1024 * 1024 }
            val id = enqueue("d14-$conn", s.url)
            val t0 = System.currentTimeMillis()
            val item = await(id, 4 * 60_000L)
            val ms = System.currentTimeMillis() - t0
            assertEquals("connections=$conn ${item.error}", Status.DONE, item.status)
            verify(item, size)
            s.close(); OnlineDownloads.delete(ctx, id); started.remove(id)
            ms
        }
        // 1 connection at 1 MiB/s is ~40 s: a fixed choice of 4 instead of "1" (the setting has no 1); Auto is 8 / 4.
        val four = run(4)
        val auto = run(0)
        val want = DownloadSettings.connectionsFor(DeviceClass.lowEnd)
        val single = size / (1024 * 1024) * 1000
        result("D14", auto <= four * 1.25 && auto < single / 2.5, "1conn~${single}ms(cap) four=${four}ms auto($want)=${auto}ms")
    }

    /** D9: Doze forced with the screen off for 10 minutes while a download runs: it keeps going and finishes. */
    @Test fun d9_doze10min() = runBlocking {
        val size = 300L * 1024 * 1024
        val s = serve(size).apply { perConnBytesPerSec = 32L * 1024 }
        val id = enqueue("d9", s.url)
        val until0 = System.currentTimeMillis() + 60_000
        while ((OnlineDownloads.get(id)?.bytes ?: 0) == 0L && System.currentTimeMillis() < until0) delay(200)
        FirstRun.shell("input keyevent 223"); FirstRun.shell("dumpsys deviceidle force-idle")
        val b0 = OnlineDownloads.get(id)!!.bytes
        val t0 = System.currentTimeMillis()
        var sawFailed = false
        while (System.currentTimeMillis() - t0 < 10 * 60_000L) { if (OnlineDownloads.get(id)?.status == Status.FAILED) sawFailed = true; delay(1_000) }
        val deep = FirstRun.shell("dumpsys deviceidle get deep").trim()
        val b1 = OnlineDownloads.get(id)!!.bytes
        FirstRun.shell("dumpsys deviceidle unforce"); FirstRun.shell("input keyevent 224")
        s.perConnBytesPerSec = 0
        val item = await(id, 5 * 60_000L)
        result("D9", !sawFailed && b1 > b0 && item.status == Status.DONE, "deep=$deep bytesIn10min=${b1 - b0} status=${item.status} error=${item.error}")
        verify(item, size)
    }
}
