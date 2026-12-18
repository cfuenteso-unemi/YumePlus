/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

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
 * r53 item 4 (owner: "downloaded episodes have no audio"). Each case downloads a real HLS stream through the real
 * WorkManager → DownloadWorker path from a local server, then opens the saved file in the app's own player
 * ([StreamMediaFactory.createPlayer], the one offline playback uses) and requires an audio track to be selected and
 * the audio clock to move. Streams (assets/r53, made with ffmpeg: H.264 + 440 Hz tone):
 *  a) MPEG-TS, AAC muxed;  b) MPEG-TS, MP3 muxed;  c) MPEG-TS, AC-3 muxed;  d) MPEG-TS, E-AC-3 muxed;
 *  e) video-only TS variant + separate audio rendition in TS;  f) video-only TS + separate packed-ADTS audio rendition.
 * Markers: R53DL_RESULT <case> PASS|FAIL.
 */
@RunWith(AndroidJUnit4::class)
class R53DownloadAudioDeviceTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private val assets = InstrumentationRegistry.getInstrumentation().context.assets
    private val started = ArrayList<String>()
    private val servers = ArrayList<MockWebServer>()
    private fun log(s: String) = Log.i("YuR53Download", s)

    @After fun tearDown() {
        started.forEach { runCatching { OnlineDownloads.delete(ctx, it) } }
        servers.forEach { runCatching { it.close() } }
    }

    private fun serve(extra: Map<String, String> = emptyMap()): MockWebServer {
        val s = MockWebServer().also { servers += it }
        s.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val name = request.url.encodedPath.trimStart('/')
                extra[name]?.let { return MockResponse.Builder().body(it).build() }
                return runCatching { assets.open("r53/$name").use { it.readBytes() } }.getOrNull()
                    ?.let { MockResponse.Builder().body(Buffer().write(it)).build() }
                    ?: MockResponse.Builder().code(404).build()
            }
        }
        s.start()
        return s
    }

    private fun download(case: String, url: String): Pair<OnlineDownloads.Item?, File?> = runBlocking {
        OnlineDownloads.ensureLoaded(ctx)
        val title = "YuR53 $case ${System.currentTimeMillis()}"
        val err = OnlineDownloads.enqueue(ctx, title, "yu-test-r53", "t-r53-$title", "E1", null, emptyMap(),
            OnlineLink("Test", "test", url, null, 180, true, false, emptyMap()))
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
        log("R53DL_CASE $case status=${item?.status} file=${item?.fileName} bytes=${item?.bytes} error='${item?.error}'")
        item to item?.let { OnlineDownloads.fileOf(ctx, it) }?.takeIf { it.isFile }
    }

    /** Opens [file] in the app's player; returns "audio=<selected> mime=<…> advanced=<ms>" or an error. */
    private fun playAudio(file: File): Triple<Boolean, String?, Long> {
        val inst = InstrumentationRegistry.getInstrumentation()
        var player: ExoPlayer? = null
        val uri = Uri.fromFile(file).toString()
        inst.runOnMainSync {
            player = StreamMediaFactory.createPlayer(ctx, uri) { uri }.also { p ->
                p.volume = 0f
                p.setMediaItem(MediaItem.fromUri(uri)); p.prepare(); p.play()
            }
        }
        var selected = false; var mime: String? = null; var pos = 0L; var error: String? = null
        val until = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < until) {
            Thread.sleep(250)
            inst.runOnMainSync {
                val p = player!!
                error = p.playerError?.let { "${it.errorCodeName}: ${it.message}" }
                val groups = p.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
                selected = groups.any { it.isSelected }
                mime = groups.firstOrNull()?.getTrackFormat(0)?.sampleMimeType
                pos = if (p.playbackState == Player.STATE_READY) p.currentPosition else pos
            }
            if (error != null || (selected && pos > 1_500)) break
        }
        inst.runOnMainSync { player?.release() }
        log("R53DL_PLAY ${file.name} audioSelected=$selected mime=$mime pos=$pos error=$error")
        return Triple(selected && error == null, mime, pos)
    }

    private fun check(case: String, path: String, extra: Map<String, String> = emptyMap()) {
        val s = serve(extra)
        val (item, file) = download(case, s.url("/$path").toString())
        val (audio, mime, pos) = file?.let { playAudio(it) } ?: Triple(false, null, 0L)
        val ok = item?.status == Status.DONE && audio && pos > 1_000
        log("R53DL_RESULT $case ${if (ok) "PASS" else "FAIL"} file=${item?.fileName} audioMime=$mime pos=$pos")
        assertTrue("item 4 $case: status=${item?.status} error='${item?.error}' file=${item?.fileName} audio=$audio mime=$mime pos=$pos", ok)
    }

    @Test fun a_tsAac() = check("a-ts-aac", "aac.m3u8")
    @Test fun b_tsMp3() = check("b-ts-mp3", "mp3.m3u8")
    @Test fun c_tsAc3() = check("c-ts-ac3", "ac3.m3u8")
    @Test fun d_tsEac3() = check("d-ts-eac3", "eac3.m3u8")

    private fun master(audio: String) = """#EXTM3U
#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="English",LANGUAGE="en",DEFAULT=YES,AUTOSELECT=YES,URI="$audio"
#EXT-X-STREAM-INF:BANDWIDTH=300000,RESOLUTION=320x180,AUDIO="aud"
vo.m3u8
"""

    @Test fun e_renditionTsAudio() = check("e-rendition-ts", "master_ts.m3u8", mapOf("master_ts.m3u8" to master("ao.m3u8")))

    @Test fun f_renditionPackedAac() = check("f-rendition-adts", "master_pa.m3u8", mapOf(
        "master_pa.m3u8" to master("pa.m3u8"),
        "pa.m3u8" to "#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:4\n#EXTINF:4.0,\npa_0.aac\n#EXTINF:4.0,\npa_1.aac\n#EXT-X-ENDLIST\n",
    ))
}
