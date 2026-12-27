/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.OnlineLink
import dev.asfakul.yumeiro.online.download.OnlineDownloads
import dev.asfakul.yumeiro.online.download.OnlineDownloads.Status
import dev.asfakul.yumeiro.stream.StreamMediaFactory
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
import java.io.File

/**
 * r72 item 42 (owner: "downloaded anime episodes have no audio"). Real WorkManager → DownloadWorker downloads from a
 * local server, then the saved file is read and played in the app's player.
 *  n) HLS: a video-only intro (own program table, no audio), #EXT-X-DISCONTINUITY, then the episode (H.264 + AAC).
 *     The joined file used to have no audio at all.
 *  o) HLS: the episode, #EXT-X-DISCONTINUITY, a part from another encoder (other PIDs). Its sound used to be lost.
 *  p) A link that serves a web page (a plugin gave the site's address): it must fail, not be saved as a video.
 *  q) A link that serves the site's style sheet (seen on an Android 7 TV: ".../player/vjs10/m4.css"): it must fail too.
 * Assets: assets/r72 (ffmpeg testsrc + sine). Markers: R72SPL_RESULT <case> PASS|FAIL.
 */
@RunWith(AndroidJUnit4::class)
class R72DownloadSpliceDeviceTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private val assets = InstrumentationRegistry.getInstrumentation().context.assets
    private val started = ArrayList<String>()
    private val servers = ArrayList<MockWebServer>()
    private fun log(s: String) = Log.i("YuR72Splice", s)

    @After fun tearDown() {
        started.forEach { runCatching { OnlineDownloads.delete(ctx, it) } }
        servers.forEach { runCatching { it.close() } }
    }

    private fun serve(extra: Map<String, String>): MockWebServer {
        val s = MockWebServer().also { servers += it }
        s.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val name = request.url.encodedPath.trimStart('/')
                extra[name]?.let { return MockResponse.Builder().addHeader("Content-Type", if (name.endsWith(".css")) "text/css" else "text/html").body(it).build() }
                val bytes = runCatching { assets.open("r72/$name").use { it.readBytes() } }.getOrNull()
                return bytes?.let { MockResponse.Builder().addHeader("Content-Type", "video/mp2t").body(Buffer().write(it)).build() }
                    ?: MockResponse.Builder().code(404).build()
            }
        }
        s.start()
        return s
    }

    private fun download(case: String, link: OnlineLink): Pair<OnlineDownloads.Item?, File?> = runBlocking {
        OnlineDownloads.ensureLoaded(ctx)
        val title = "YuR72 $case ${System.currentTimeMillis()}"
        val err = OnlineDownloads.enqueue(ctx, title, "yu-test-r72", "t-r72-$title", "E1", null, emptyMap(), link)
        assertTrue("enqueue: $err", err == null)
        val id = OnlineDownloads.items.value.first { it.title == title }.id
        started += id
        val until = System.currentTimeMillis() + 120_000
        var item = OnlineDownloads.get(id)
        while (System.currentTimeMillis() < until) {
            item = OnlineDownloads.get(id)
            if (item?.status == Status.DONE || item?.status == Status.FAILED) break
            delay(200)
        }
        log("R72SPL_CASE $case status=${item?.status} file=${item?.fileName} bytes=${item?.bytes} error='${item?.error}'")
        item to item?.let { OnlineDownloads.fileOf(ctx, it) }?.takeIf { it.isFile }
    }

    /** Seconds of each track kind in [f], read by the platform's own extractor. */
    private fun seconds(f: File): Map<String, Double> {
        val x = MediaExtractor()
        return try {
            x.setDataSource(f.path)
            (0 until x.trackCount).associate { i ->
                val fmt = x.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                val us = if (fmt.containsKey(MediaFormat.KEY_DURATION)) fmt.getLong(MediaFormat.KEY_DURATION) else 0L
                mime.substringBefore('/') to us / 1e6
            }
        } catch (e: Exception) {
            log("R72SPL_READ ${f.name} ${e.message}"); emptyMap()
        } finally { x.release() }
    }

    /** Plays [uri] in the app's player: (audio selected and no error, position reached). */
    private fun playAudio(uri: String): Pair<Boolean, Long> {
        val inst = InstrumentationRegistry.getInstrumentation()
        var player: ExoPlayer? = null
        inst.runOnMainSync {
            player = StreamMediaFactory.createPlayer(ctx, uri) { uri }.also { p ->
                p.volume = 0f
                p.setMediaItem(MediaItem.fromUri(uri)); p.prepare(); p.play()
            }
        }
        var selected = false; var pos = 0L; var error: String? = null
        val until = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < until) {
            Thread.sleep(250)
            inst.runOnMainSync {
                val p = player!!
                error = p.playerError?.let { "${it.errorCodeName}: ${it.message}" }
                selected = p.currentTracks.groups.any { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }
                pos = if (p.playbackState == Player.STATE_READY) p.currentPosition else pos
            }
            if (error != null || (selected && pos > 1_500)) break
        }
        inst.runOnMainSync { player?.release() }
        log("R72SPL_PLAY $uri audioSelected=$selected pos=$pos error=$error")
        return (selected && error == null) to pos
    }

    private fun media(vararg segs: Pair<String, Boolean>) = buildString {
        append("#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:3\n#EXT-X-MEDIA-SEQUENCE:0\n#EXT-X-PLAYLIST-TYPE:VOD\n")
        segs.forEach { (name, disc) -> if (disc) append("#EXT-X-DISCONTINUITY\n"); append("#EXTINF:3.0,\n$name\n") }
        append("#EXT-X-ENDLIST\n")
    }

    private fun hls(case: String, playlist: String, wantSec: Double) {
        val s = serve(emptyMap())
        val pl = s.url("/x.m3u8").toString()
        // The playlist is served as text from the same server.
        s.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val name = request.url.encodedPath.trimStart('/')
                if (name == "x.m3u8") return MockResponse.Builder().addHeader("Content-Type", "application/vnd.apple.mpegurl").body(playlist).build()
                val bytes = runCatching { assets.open("r72/$name").use { it.readBytes() } }.getOrNull()
                return bytes?.let { MockResponse.Builder().body(Buffer().write(it)).build() } ?: MockResponse.Builder().code(404).build()
            }
        }
        val (item, file) = download(case, OnlineLink("Test", "test", pl, null, 180, true, false, emptyMap()))
        val sec = file?.let { seconds(it) }.orEmpty()
        val (audio, pos) = file?.let { playAudio(Uri.fromFile(it).toString()) } ?: (false to 0L)
        val a = sec["audio"] ?: 0.0
        val ok = item?.status == Status.DONE && audio && pos > 1_000 && a >= wantSec
        log("R72SPL_RESULT $case ${if (ok) "PASS" else "FAIL"} file=${item?.fileName} tracks=$sec pos=$pos")
        assertTrue("item 42 $case: status=${item?.status} error='${item?.error}' tracks=$sec audio=$audio pos=$pos", ok)
    }

    @Test fun n_silentIntroThenEpisode() =
        hls("n-intro", media("bumper.ts" to false, "main_0.ts" to true, "main_1.ts" to false), 5.5)

    @Test fun o_episodeThenOtherEncoder() =
        hls("o-pid", media("main_0.ts" to false, "main_1.ts" to false, "pid2.ts" to true), 8.5)

    @Test fun p_webPageIsNotAVideo() {
        val page = "<!DOCTYPE html><html><head><title>Video host</title></head><body>Home</body></html>"
        val s = serve(mapOf("home" to page))
        val (item, file) = download("p-page", OnlineLink("Test", "test", s.url("/home").toString(), null, 1080, false, false, emptyMap()))
        val ok = item?.status == Status.FAILED && file == null && item.error.orEmpty().contains("web page")
        log("R72SPL_RESULT p-page ${if (ok) "PASS" else "FAIL"} status=${item?.status} error='${item?.error}' file=${file?.name}")
        assertTrue("item 42 p: status=${item?.status} error='${item?.error}' file=$file", ok)
    }

    @Test fun q_styleSheetIsNotAVideo() {
        val css = ".vjs-big-play-button{display:none!important}\n.video-js .vjs-control-bar{background:#000;height:3em}\n"
        val s = serve(mapOf("m4.css" to css.repeat(40)))
        val (item, file) = download("q-css", OnlineLink("Test", "test", s.url("/m4.css").toString(), null, 1080, false, false, emptyMap()))
        val ok = item?.status == Status.FAILED && file == null && item.error.orEmpty().contains("web page")
        log("R72SPL_RESULT q-css ${if (ok) "PASS" else "FAIL"} status=${item?.status} error='${item?.error}' file=${file?.name}")
        assertTrue("item 42 q: status=${item?.status} error='${item?.error}' file=$file", ok)
    }
}
