/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lagradost.cloudstream3.APIHolder
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.ExtensionReview
import dev.asfakul.yumeiro.online.LinkEvent
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.download.OnlineDownloads
import dev.asfakul.yumeiro.online.download.OnlineDownloads.Status
import dev.asfakul.yumeiro.stream.StreamMediaFactory
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit

/**
 * r72 item 42 (owner: "downloaded anime episodes have no audio; the online stream has sound"). r53/r56 cover 13
 * stream shapes from a local server; this one asks REAL anime extensions for a real episode and downloads it the way
 * the title page does (OnlineDownloads.enqueueEpisodes → DownloadWorker: link pick, HLS/DASH/split join, TS→MP4,
 * seek index). The saved file is then checked against the stream it came from:
 *  - the source: what the online link carries (HLS master: audio codecs in CODECS, EXT-X-MEDIA audio renditions);
 *  - the file: every track (platform MediaExtractor), audio samples must cover the video, decoded PCM must not be
 *    silence (where the phone has a decoder), and the app's own player must select an audio track and play.
 * A provider the CI network can't reach (no search / links) is SKIPPED in the log, not passed.
 * Markers: R72DLA_SOURCE, R72DLA_FILE, R72DLA_RESULT <provider> PASS|FAIL|SKIP.
 */
@RunWith(AndroidJUnit4::class)
class R72AnimeDownloadAudioDeviceTest {
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private val http = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build()
    private val started = ArrayList<String>()
    private fun log(s: String) = Log.i("YuR72DLA", s)

    @After fun tearDown() { started.forEach { runCatching { OnlineDownloads.delete(ctx, it) } } }

    @Test fun a_hiAnime() = case("HiAnime")
    @Test fun b_animePahe() = case("AnimePahe")
    @Test fun c_anichi() = case("Anichi")
    @Test fun d_kickassanime() = case("Kickassanime")
    @Test fun e_animesaltHindi() = case("Animesalt")
    @Test fun f_toonstreamHindi() = case("Toonstream")
    @Test fun g_anizone() = case("Anizone")
    @Test fun h_aniKoto() = case("AniKoto")

    private fun case(plugin: String) {
        val sc = ActivityScenario.launch(MainActivity::class.java)
        val verdict = try { runBlocking { run(plugin) } } finally { sc.close() }
        log("R72DLA_RESULT $plugin ${verdict.first} ${verdict.second}")
        assumeTrue("$plugin skipped: ${verdict.second}", verdict.first != "SKIP")
        assertTrue("$plugin: ${verdict.second}", verdict.first == "PASS")
    }

    private suspend fun run(plugin: String): Pair<String, String> {
        ExtensionManager.start(ctx); ExtensionManager.ensureLoaded(ctx)
        val before = APIHolder.allProviders.toList().toSet()
        val inst = runCatching { ExtensionManager.installFromUrl(ctx, PH + "$plugin.cs3", ExtensionReview.Mode.AUTO) }
        if (inst.isFailure) return "SKIP" to "install: ${inst.exceptionOrNull()?.message}"
        val api = (APIHolder.allProviders.toList() - before).firstOrNull()
            ?: APIHolder.allProviders.firstOrNull { it.name.contains(plugin.removeSuffix("Provider"), true) }
            ?: return "SKIP" to "no provider after install"
        for (q in QUERIES) {
            val hits = withTimeoutOrNull(60_000) { runCatching { OnlineRepository.searchPage(api, q, 1) }.getOrNull() }.orEmpty()
            val hit = hits.firstOrNull() ?: continue
            val detail = withTimeoutOrNull(90_000) { runCatching { OnlineRepository.load(api, hit.url) }.getOrNull() } ?: continue
            // Sub first, then Dub (a Hindi / English dub is often a separate audio rendition).
            for ((version, eps) in detail.episodes.entries.sortedBy { if (it.key.contains("dub", true)) 1 else 0 }) {
                val ep = eps.firstOrNull { it.episode == 1 } ?: eps.firstOrNull() ?: continue
                val source = describeSource(api, ep.data)
                log("R72DLA_SOURCE ${api.name} q=$q title='${detail.name}' version='$version' ep=${ep.episode} $source")
                if (source.startsWith("links=0")) continue
                OnlineDownloads.ensureLoaded(ctx)
                val n = OnlineDownloads.enqueueEpisodes(ctx, detail, version, listOf(0 to ep), keep = false, maxHeight = 360)
                val item = OnlineDownloads.items.value.firstOrNull { it.titleUrl == detail.url && it.data == ep.data } ?: continue
                started += item.id
                log("R72DLA_QUEUED ${api.name} queued=$n id=${item.id}")
                var now = OnlineDownloads.get(item.id)
                val until = System.currentTimeMillis() + DOWNLOAD_MS
                while (System.currentTimeMillis() < until) {
                    now = OnlineDownloads.get(item.id)
                    if (now?.status == Status.DONE || now?.status == Status.FAILED) break
                    delay(1_000)
                }
                log("R72DLA_DL ${api.name} status=${now?.status} file=${now?.fileName} bytes=${now?.bytes} hls=${now?.isHls} dash=${now?.isDash} " +
                    "audioUrl=${now?.audioUrl != null} moreAudio=${now?.moreAudio?.size} url=${now?.url?.take(90)} error='${now?.error}'")
                if (now?.status != Status.DONE) {
                    OnlineDownloads.delete(ctx, item.id); started -= item.id
                    // Still RUNNING with data after DOWNLOAD_MS: the link works but this network is too slow for a whole
                    // episode (TV api24 run 51620099595: 157 MB of HLS in 7 min). Trying more titles only runs the job out.
                    if (now?.status == Status.RUNNING && now.bytes > 0L) return "SKIP" to "download still running after ${DOWNLOAD_MS / 60_000} min (bytes=${now.bytes}): too slow on this network"
                    continue
                }
                val file = OnlineDownloads.fileOf(ctx, now).takeIf { it.isFile } ?: return "FAIL" to "DONE but no file"
                val report = inspect(file)
                val play = playAudio(file)
                log("R72DLA_FILE ${api.name} ${file.name} size=${file.length()} $report player=$play")
                val ok = report.ok && play.first
                return (if (ok) "PASS" else "FAIL") to "version='$version' file=${file.name} ${report.text} player=$play source=$source"
            }
        }
        return "SKIP" to "no episode downloaded from ${api.name} on this network"
    }

    /** What the online links carry: first links' shapes; for HLS the master's audio (CODECS / EXT-X-MEDIA). */
    private suspend fun describeSource(api: com.lagradost.cloudstream3.MainAPI, data: String): String {
        val events = withTimeoutOrNull(120_000) { OnlineRepository.links(api, data).takeWhile { it !is LinkEvent.Done }.toList() }.orEmpty()
        val links = events.filterIsInstance<LinkEvent.Link>().map { it.link }
        val first = links.take(3).joinToString(" | ") { l ->
            val shape = if (l.isHls) hlsAudio(l.url, l.headers, l.referer) else ""
            "${l.source}/${l.quality} hls=${l.isHls} dash=${l.isDash} extAudio=${l.audioTracks.size} $shape"
        }
        return "links=${links.size} $first"
    }

    private fun hlsAudio(url: String, headers: Map<String, String>, referer: String?): String = runCatching {
        val b = Request.Builder().url(url)
        headers.forEach { (k, v) -> runCatching { b.header(k, v) } }
        referer?.takeIf { it.isNotBlank() && headers.keys.none { k -> k.equals("Referer", true) } }?.let { b.header("Referer", it) }
        http.newCall(b.build()).execute().use { r ->
            val t = r.body.string()
            val codecs = Regex("""CODECS="([^"]+)"""").findAll(t).map { it.groupValues[1] }.distinct().take(3).toList()
            val media = t.lines().count { it.startsWith("#EXT-X-MEDIA:") && "TYPE=AUDIO" in it }
            "master=${"#EXT-X-STREAM-INF" in t} codecs=$codecs audioRenditions=$media key=${"#EXT-X-KEY" in t} map=${"#EXT-X-MAP" in t}"
        }
    }.getOrElse { "probe ${it.javaClass.simpleName}" }

    private class Report(val ok: Boolean, val text: String)

    /**
     * Every track of [file]; audio must exist, its samples must reach at least 90 % of the video's last sample, and
     * decoded PCM over 20 s from the middle must not be silence (skipped only when the phone has no decoder).
     */
    private fun inspect(file: File): Report {
        val ex = MediaExtractor()
        return try {
            ex.setDataSource(file.absolutePath)
            val tracks = (0 until ex.trackCount).map { ex.getTrackFormat(it) }
            val mimes = tracks.map { it.getString(MediaFormat.KEY_MIME) }
            val audio = mimes.indexOfFirst { it?.startsWith("audio/") == true }
            val video = mimes.indexOfFirst { it?.startsWith("video/") == true }
            if (audio < 0) return Report(false, "tracks=$mimes NO AUDIO TRACK")
            val aEnd = lastSample(ex, audio); val vEnd = if (video >= 0) lastSample(ex, video) else aEnd
            val cover = if (vEnd > 0) aEnd.toDouble() / vEnd else 1.0
            val rms = decodeRms(file, audio, vEnd / 2)
            val loud = rms == null || rms > SILENCE_RMS
            val diag = if (loud) "" else " diag=" + mimes.indices.filter { mimes[it]?.startsWith("audio/") == true }.joinToString(" ; ") { trackDiag(file, it) }
            Report(cover >= 0.9 && loud, "tracks=$mimes audioEndMs=${aEnd / 1000} videoEndMs=${vEnd / 1000} cover=${"%.2f".format(cover)} rms=$rms$diag")
        } catch (t: Throwable) {
            Report(false, "unreadable: ${t.message}")
        } finally { ex.release() }
    }

    /** For a silent result (TV api34, run 51585560081): the track's format and its first samples (size, first bytes, time). */
    private fun trackDiag(file: File, track: Int): String = runCatching {
        val ex = MediaExtractor().apply { setDataSource(file.absolutePath); selectTrack(track) }
        try {
            val f = ex.getTrackFormat(track)
            val buf = ByteBuffer.allocate(1 shl 20)
            val first = (0 until 3).mapNotNull {
                val n = ex.readSampleData(buf, 0); if (n < 0) return@mapNotNull null
                val head = (0 until minOf(4, n)).joinToString("") { i -> "%02x".format(buf.get(i)) }
                val t = ex.sampleTime; ex.advance(); "$n@${t / 1000}ms:$head"
            }
            "#$track ${f.getString(MediaFormat.KEY_MIME)} sr=${runCatching { f.getInteger(MediaFormat.KEY_SAMPLE_RATE) }.getOrNull()} ch=${runCatching { f.getInteger(MediaFormat.KEY_CHANNEL_COUNT) }.getOrNull()} csd0=${f.getByteBuffer("csd-0")?.let { c -> (0 until c.remaining()).joinToString("") { i -> "%02x".format(c.get(c.position() + i)) } }} lang=${runCatching { f.getString(MediaFormat.KEY_LANGUAGE) }.getOrNull()} first=$first"
        } finally { ex.release() }
    }.getOrElse { "#$track diag ${it.javaClass.simpleName}: ${it.message}" }

    private fun lastSample(ex: MediaExtractor, track: Int): Long {
        for (i in 0 until ex.trackCount) ex.unselectTrack(i)
        ex.selectTrack(track)
        ex.seekTo(Long.MAX_VALUE / 4, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        var last = ex.sampleTime
        if (last < 0) { ex.seekTo(0, MediaExtractor.SEEK_TO_PREVIOUS_SYNC); last = ex.sampleTime }
        while (ex.advance()) last = maxOf(last, ex.sampleTime)
        return last.coerceAtLeast(0)
    }

    /** RMS of 16-bit PCM decoded from [fromUs] for 20 s; null when no decoder for the track (not a failure). */
    private fun decodeRms(file: File, track: Int, fromUs: Long): Double? {
        val ex = MediaExtractor().apply { setDataSource(file.absolutePath); selectTrack(track) }
        val f = ex.getTrackFormat(track)
        val codec = runCatching { MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME)!!).apply { configure(f, null, null, 0); start() } }.getOrNull()
            ?: run { ex.release(); return null }
        var sum = 0.0; var n = 0L
        try {
            ex.seekTo(fromUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            val stop = ex.sampleTime.coerceAtLeast(0) + 20_000_000L
            val until = System.currentTimeMillis() + 20_000
            while (System.currentTimeMillis() < until) {
                if (!inputDone) {
                    val i = codec.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val buf = codec.getInputBuffer(i)!!
                        val size = ex.readSampleData(buf, 0)
                        if (size < 0 || ex.sampleTime > stop) { codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputDone = true } else { codec.queueInputBuffer(i, 0, size, ex.sampleTime, 0); ex.advance() }
                    }
                }
                val o = codec.dequeueOutputBuffer(info, 10_000)
                if (o >= 0) {
                    val out: ByteBuffer = codec.getOutputBuffer(o)!!
                    out.position(info.offset); out.limit(info.offset + info.size)
                    val s = out.order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                    while (s.hasRemaining()) { val v = s.get().toDouble(); sum += v * v; n++ }
                    codec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
        } finally { runCatching { codec.stop() }; codec.release(); ex.release() }
        return if (n == 0L) 0.0 else Math.sqrt(sum / n)
    }

    /** The app's own offline player (as R53): audio selected, no error, position moves. */
    private fun playAudio(file: File): Triple<Boolean, String?, Long> {
        val inst = InstrumentationRegistry.getInstrumentation()
        var player: ExoPlayer? = null
        val uri = Uri.fromFile(file).toString()
        inst.runOnMainSync {
            player = StreamMediaFactory.createPlayer(ctx, uri) { uri }.also { p -> p.volume = 0f; p.setMediaItem(MediaItem.fromUri(uri)); p.prepare(); p.play() }
        }
        var selected = false; var mime: String? = null; var pos = 0L; var error: String? = null
        val until = System.currentTimeMillis() + 20_000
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
            if (error != null || (selected && pos > 2_000)) break
        }
        if (!selected) inst.runOnMainSync { player?.let { p -> error = error ?: "state=${p.playbackState} loading=${p.isLoading} dur=${p.duration} groups=${p.currentTracks.groups.size}" } }
        inst.runOnMainSync { player?.release() }
        return Triple(selected && error == null && pos > 1_000, if (error != null && mime != null) "$mime $error" else mime ?: error, pos)
    }

    companion object {
        const val PH = "https://raw.githubusercontent.com/phisher98/cloudstream-extensions-phisher/builds/"
        val QUERIES = listOf("One Piece", "Naruto", "Frieren", "Dandadan", "Doraemon", "Shinchan")
        const val DOWNLOAD_MS = 7 * 60_000L
        /** 16-bit PCM RMS under this is silence (a real dialogue / music track is in the hundreds or more). */
        const val SILENCE_RMS = 8.0
    }
}
