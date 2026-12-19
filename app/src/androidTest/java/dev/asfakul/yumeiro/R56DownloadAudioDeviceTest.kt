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
import androidx.media3.common.MimeTypes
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
 * r56 item 4 (owner: "downloaded episodes have no audio"), the stream shapes r53/r54 did not cover. Same method as
 * [R53DownloadAudioDeviceTest]: real WorkManager → DownloadWorker download from a local server, then the saved file in
 * the app's own player must select an audio track and its clock must move.
 *  g) HLS: the video variant names no audio group (CODECS video only) while the playlist lists an audio rendition —
 *     the player plays that rendition (checked: streaming has audio), the old download saved the variant alone.
 *  h) HLS: the variant's AUDIO group matches no EXT-X-MEDIA GROUP-ID (a typo'd group), same effect.
 *  i) HLS CMAF: fMP4 video + fMP4 audio rendition.   j) HLS: TS video + fMP4 audio rendition.
 *  k) DASH: H.264 + AAC in two adaptation sets (fMP4 SegmentTemplate).   l) DASH WebM: VP9 + Opus.
 *  m) DASH mixed: H.264 (mp4) video + Opus (webm) audio — joined into MP4.
 * Assets: assets/r56 (ffmpeg testsrc + 440 Hz tone) and assets/r53 (vo/ao TS). Markers: R56DL_RESULT <case> PASS|FAIL.
 */
@RunWith(AndroidJUnit4::class)
class R56DownloadAudioDeviceTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private val assets = InstrumentationRegistry.getInstrumentation().context.assets
    private val started = ArrayList<String>()
    private val servers = ArrayList<MockWebServer>()
    private fun log(s: String) = Log.i("YuR56Download", s)

    @After fun tearDown() {
        started.forEach { runCatching { OnlineDownloads.delete(ctx, it) } }
        servers.forEach { runCatching { it.close() } }
    }

    private fun serve(extra: Map<String, String>): MockWebServer {
        val s = MockWebServer().also { servers += it }
        s.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val name = request.url.encodedPath.trimStart('/')
                extra[name]?.let { return MockResponse.Builder().body(it).build() }
                val bytes = listOf("r56/$name", "r53/$name").firstNotNullOfOrNull { p -> runCatching { assets.open(p).use { it.readBytes() } }.getOrNull() }
                return bytes?.let { MockResponse.Builder().body(Buffer().write(it)).build() } ?: MockResponse.Builder().code(404).build()
            }
        }
        s.start()
        return s
    }

    private fun download(case: String, link: OnlineLink): Pair<OnlineDownloads.Item?, File?> = runBlocking {
        OnlineDownloads.ensureLoaded(ctx)
        val title = "YuR56 $case ${System.currentTimeMillis()}"
        val err = OnlineDownloads.enqueue(ctx, title, "yu-test-r56", "t-r56-$title", "E1", null, emptyMap(), link)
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
        log("R56DL_CASE $case status=${item?.status} file=${item?.fileName} bytes=${item?.bytes} error='${item?.error}'")
        item to item?.let { OnlineDownloads.fileOf(ctx, it) }?.takeIf { it.isFile }
    }

    /** Plays [uri] in the app's player: (audio selected and no error, audio mime, position reached). */
    private fun playAudio(uri: String, mimeType: String? = null): Triple<Boolean, String?, Long> {
        val inst = InstrumentationRegistry.getInstrumentation()
        var player: ExoPlayer? = null
        inst.runOnMainSync {
            player = StreamMediaFactory.createPlayer(ctx, uri) { uri }.also { p ->
                p.volume = 0f
                p.setMediaItem(MediaItem.Builder().setUri(uri).apply { mimeType?.let { setMimeType(it) } }.build()); p.prepare(); p.play()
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
                mime = groups.firstOrNull { it.isSelected }?.getTrackFormat(0)?.sampleMimeType ?: groups.firstOrNull()?.getTrackFormat(0)?.sampleMimeType
                pos = if (p.playbackState == Player.STATE_READY) p.currentPosition else pos
            }
            if (error != null || (selected && pos > 1_500)) break
        }
        if (uri.startsWith("file:") && error == null) measureSeek(player!!, uri)
        inst.runOnMainSync { player?.release() }
        log("R56DL_PLAY $uri audioSelected=$selected mime=$mime pos=$pos error=$error")
        return Triple(selected && error == null, mime, pos)
    }

    /** Item 28a: a saved file must be seekable and land a seek at once (no "making skippable" repair). */
    private fun measureSeek(p: ExoPlayer, uri: String) {
        val inst = InstrumentationRegistry.getInstrumentation()
        var seekable = false; var target = 0L; val t0 = System.currentTimeMillis()
        inst.runOnMainSync { seekable = p.isCurrentMediaItemSeekable; target = (p.duration * 7 / 10).coerceAtLeast(0); p.seekTo(target) }
        var ready = false; var landed = 0L
        while (!ready && System.currentTimeMillis() - t0 < 10_000) {
            Thread.sleep(20)
            inst.runOnMainSync { ready = p.playbackState == Player.STATE_READY; landed = p.currentPosition }
        }
        val ms = System.currentTimeMillis() - t0
        lastSeek = Triple(seekable, ready, ms)
        log("R56DL_SEEK $uri seekable=$seekable target=$target landed=$landed ready=$ready ms=$ms")
    }

    private var lastSeek: Triple<Boolean, Boolean, Long>? = null

    private fun check(case: String, path: String, extra: Map<String, String> = emptyMap(), dash: Boolean = false, streamToo: Boolean = false) {
        val s = serve(extra)
        val url = s.url("/$path").toString()
        if (streamToo) {
            // The same stream played online: proves the source itself has sound (the download must keep it).
            val (live, liveMime, livePos) = playAudio(url, if (dash) MimeTypes.APPLICATION_MPD else MimeTypes.APPLICATION_M3U8)
            log("R56DL_STREAM $case audio=$live mime=$liveMime pos=$livePos")
            assertTrue("item 4 $case: streaming the source has no audio (test stream broken)", live)
        }
        val (item, file) = download(case, OnlineLink("Test", "test", url, null, 180, !dash, dash, emptyMap()))
        val (audio, mime, pos) = file?.let { playAudio(Uri.fromFile(it).toString()) } ?: Triple(false, null, 0L)
        val seek = lastSeek.also { lastSeek = null }
        val ok = item?.status == Status.DONE && audio && pos > 1_000
        log("R56DL_SEEKCASE $case seekable=${seek?.first} ready=${seek?.second} ms=${seek?.third}")
        log("R56DL_RESULT $case ${if (ok) "PASS" else "FAIL"} file=${item?.fileName} audioMime=$mime pos=$pos")
        assertTrue("item 4 $case: status=${item?.status} error='${item?.error}' file=${item?.fileName} audio=$audio mime=$mime pos=$pos", ok)
    }

    private fun master(media: String, inf: String, audio: String = "ao.m3u8", video: String = "vo.m3u8") = """#EXTM3U
#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="$media",NAME="English",LANGUAGE="en",DEFAULT=YES,AUTOSELECT=YES,URI="$audio"
#EXT-X-STREAM-INF:BANDWIDTH=300000,RESOLUTION=320x180,$inf
$video
"""

    @Test fun g_variantWithoutAudioGroup() =
        check("g-no-audio-group", "m_g.m3u8", mapOf("m_g.m3u8" to master("aac", "CODECS=\"avc1.42c01e\"")), streamToo = true)

    @Test fun h_audioGroupTypo() =
        check("h-group-typo", "m_h.m3u8", mapOf("m_h.m3u8" to master("aac", "AUDIO=\"audio\"")), streamToo = true)

    @Test fun i_cmafVideoAndAudio() =
        check("i-cmaf", "m_i.m3u8", mapOf("m_i.m3u8" to master("aud", "AUDIO=\"aud\"", audio = "ca.m3u8", video = "cv.m3u8")))

    @Test fun j_tsVideoFmp4Audio() =
        check("j-ts-fmp4", "m_j.m3u8", mapOf("m_j.m3u8" to master("aud", "AUDIO=\"aud\"", audio = "ca.m3u8")))

    @Test fun k_dashTwoSets() = check("k-dash-mp4", "dm.mpd", dash = true)

    @Test fun l_dashWebm() = check("l-dash-webm", "dw.mpd", dash = true)

    @Test fun m_dashMixed() = check("m-dash-mixed", "dmix.mpd", dash = true)
}
