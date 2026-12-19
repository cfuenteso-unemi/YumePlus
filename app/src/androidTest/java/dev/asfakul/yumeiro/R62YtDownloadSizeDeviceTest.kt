/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.download.DownloadSettings
import dev.asfakul.yumeiro.online.download.DownloadSize
import dev.asfakul.yumeiro.online.download.DownloadTracks
import dev.asfakul.yumeiro.online.download.MediaMux
import dev.asfakul.yumeiro.online.download.OnlineDownloads
import dev.asfakul.yumeiro.online.download.YtDownloadOptions
import dev.asfakul.yumeiro.online.download.YtDownloads
import dev.asfakul.yumeiro.online.download.YtOneSheet
import dev.asfakul.yumeiro.ui.screens.downloads.DownloadPrompt
import dev.asfakul.yumeiro.youtube.YouTube
import dev.asfakul.yumeiro.youtube.YtItem
import dev.asfakul.yumeiro.youtube.YtPrefs
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.extractor.MediaFormat as NpFormat
import org.schabi.newpipe.extractor.services.youtube.ItagItem
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.VideoStream
import java.io.File

/**
 * r62 items 5 + 6 (owner): the real shared download popup for a YouTube video. Asserts:
 *  - every audio-only chip names its size ("Audio only · Opus · 160 kbps · 10 MB");
 *  - an AV1 chip when the video has AV1 streams (Android 10+);
 *  - the size line changes on every codec switch and equals the picked choice's own size (video + its audio), and on
 *    an audio pick equals that audio's size;
 *  - AV1 + AAC and H.264 + AAC join into one playable MP4 on this Android (Media3 writer below 14 for AV1);
 *  - with YouTube reachable: one real small audio and one real small video download finish.
 * A real public video is tried first (Big Buck Bunny, "Me at the zoo"); CI IPs usually get YouTube's bot wall, then
 * the popup runs on a local stream list (logged REAL=false) and the real downloads are skipped (logged).
 * Log tag YuR62Yt; final line "R62_YT PASS".
 */
@RunWith(AndroidJUnit4::class)
class R62YtDownloadSizeDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private val av1MinSdk = 29 // Android 10: first AV1 decoder; r62 offers AV1 downloads from here
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val queued = mutableListOf<String>()
    private var codecBefore = YtDownloadOptions.Codec.AUTO
    private fun log(s: String) = Log.i("YuR62Yt", s)
    private fun has(t: String) = runCatching { rule.onAllNodesWithTag(t, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun settle(ms: Long = 400) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun waitFor(ms: Long = 20_000, ok: () -> Boolean): Boolean {
        val end = SystemClock.uptimeMillis() + ms
        while (SystemClock.uptimeMillis() < end) { if (runCatching(ok).getOrDefault(false)) return true; settle(250) }
        return false
    }
    private fun textOf(tag: String): String = runCatching {
        rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().firstOrNull()?.config?.getOrElse(SemanticsProperties.Text) { emptyList() }?.joinToString { it.text }
    }.getOrNull().orEmpty()
    private fun chips(prefix: String) = rule.onAllNodes(SemanticsMatcher("chip") { n -> n.config.getOrElse(SemanticsProperties.TestTag) { "" }.startsWith(prefix) }, false)
        .fetchSemanticsNodes().map { n -> n.config.getOrElse(SemanticsProperties.TestTag) { "" } to n.config.getOrElse(SemanticsProperties.Text) { emptyList() }.joinToString { it.text } }
        .filter { it.second.isNotBlank() }
    private fun click(tag: String) { rule.onAllNodesWithTag(tag, true)[0].performScrollTo().performClick(); settle() }

    @After fun tearDown() {
        runCatching { YtPrefs.setCodec(ctx, codecBefore) }
        runCatching { DownloadPrompt.dismiss() }
        queued.forEach { id -> runCatching { OnlineDownloads.delete(ctx, id) } }
    }

    private fun realOptions(): Pair<String, List<YtDownloadOptions.Choice>>? {
        for (id in listOf("aqz-KE-bpKQ", "jNQXAC9IVRw")) {
            val got = runCatching { runBlocking { withTimeoutOrNull(45_000) { YtDownloads.optionsFor(ctx, id).second } } }
                .onFailure { log("real $id failed: ${it.javaClass.simpleName}: ${it.message?.take(160)}") }.getOrNull()
            if (!got.isNullOrEmpty()) return id to got
        }
        return null
    }

    private fun stream(n: Int, w: Int, h: Int, codec: String, fmt: NpFormat, bytes: Long) = VideoStream.Builder()
        .setId("$n").setContent("https://invalid.example/yumeiro-r62/v$n", true)
        .setMediaFormat(fmt).setIsVideoOnly(true).setResolution("${h}p")
        .setItagItem(ItagItem.getItag(n).apply { width = w; height = h; setCodec(codec); bitrate = h * 2_000; contentLength = bytes }).build()

    private fun localOptions(): Pair<String, List<YtDownloadOptions.Choice>> {
        val id = "YumeiroR62y"
        val info = StreamInfo(0, YouTube.watchUrl(id), YouTube.watchUrl(id), StreamType.VIDEO_STREAM, id, "Yu R62 sizes", 0)
        info.duration = 600
        info.videoOnlyStreams = listOf(
            stream(137, 1920, 1080, "avc1.640028", NpFormat.MPEG_4, 120_000_000), stream(248, 1920, 1080, "vp9", NpFormat.WEBM, 80_000_000),
            stream(399, 1920, 1080, "av01.0.08M.08", NpFormat.MPEG_4, 60_000_000),
        )
        info.videoStreams = emptyList()
        info.audioStreams = listOf(
            AudioStream.Builder().setId("140").setContent("https://invalid.example/yumeiro-r62/a140", true)
                .setMediaFormat(NpFormat.M4A).setAverageBitrate(128).setItagItem(ItagItem.getItag(140).apply { contentLength = 9_700_000 }).build(),
            // No byte count: the popup works it out from bitrate x length and says "about".
            AudioStream.Builder().setId("251").setContent("https://invalid.example/yumeiro-r62/a251", true)
                .setMediaFormat(NpFormat.WEBMA_OPUS).setAverageBitrate(160).setItagItem(ItagItem.getItag(251)).build(),
        )
        return id to YtDownloads.options(info)
    }

    /** AV1 / H.264 + AAC join on this Android (no YouTube needed): two tracks, the right codecs. */
    private fun mergeOk(videoAsset: String, mime: String): Boolean = runCatching {
        val dir = File(ctx.cacheDir, "r62yt").apply { mkdirs() }
        fun asset(n: String) = File(dir, n).also { f -> InstrumentationRegistry.getInstrumentation().context.assets.open(n).use { i -> f.outputStream().use { i.copyTo(it) } } }
        val out = File(dir, "out_$videoAsset")
        MediaMux.merge(asset(videoAsset), asset("r62_aac.m4a"), out, webm = false)
        val ex = MediaExtractor().apply { setDataSource(out.absolutePath) }
        val mimes = (0 until ex.trackCount).map { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME) }
        ex.release()
        log("merge $videoAsset sdk=${Build.VERSION.SDK_INT} bytes=${out.length()} tracks=$mimes")
        mimes.contains(mime) && mimes.any { it?.startsWith("audio/") == true }
    }.onFailure { log("merge $videoAsset failed: $it") }.getOrDefault(false)

    private fun realDownload(id: String, title: String, c: YtDownloadOptions.Choice): Boolean {
        val err = OnlineDownloads.enqueueYouTube(ctx, id, title, "Yumeiro", null, false, c, keep = false)
        if (err != null) { log("enqueue ${c.label}: $err"); return false }
        val done = waitFor(240_000) { OnlineDownloads.items.value.any { it.ytId == id && it.videoItag == c.videoItag && it.audioItag == c.audioItag && it.status.name in setOf("DONE", "FAILED") } }
        val item = OnlineDownloads.items.value.firstOrNull { it.ytId == id && it.videoItag == c.videoItag && it.audioItag == c.audioItag }
        item?.let { queued += it.id }
        log("download ${c.label} ${c.detail} -> status=${item?.status} bytes=${item?.bytes} total=${item?.total} expected=${c.sizeBytes} err=${item?.error}")
        return done && item?.status == OnlineDownloads.Status.DONE && item.bytes > 0
    }

    @Test fun sizesFollowEveryPickAndAv1IsOffered() {
        FirstRun.toTabs(rule)
        YtPrefs.init(ctx); codecBefore = YtPrefs.codec.value
        YtPrefs.setCodec(ctx, YtDownloadOptions.Codec.AUTO)
        DownloadSettings.init(ctx)
        val real = realOptions()
        val (id, choices) = real ?: localOptions()
        log("REAL=${real != null} id=$id sdk=${Build.VERSION.SDK_INT} choices=${choices.map { "${it.label}/${it.codec}/${it.audioCodec}/${it.sizeBytes}${if (it.sizeEstimated) "~" else ""}" }}")
        val item = YtItem(id = id, url = YouTube.watchUrl(id), title = "Yu R62 sizes", channel = "Yumeiro")
        rule.runOnUiThread { dev.asfakul.yumeiro.ui.screens.online.askYouTubeInSharedPopup(ctx, item, choices) }
        val popup = waitFor { has("download_size") && has("download_track_codec") }
        FirstRun.shot("r62_yt_popup")
        val height = DownloadSettings.quality.value
        // The size of exactly what Download would queue for this pick (pre-r62 API only, so this test also runs on the
        // pre-fix build for the fail-before run).
        fun expected(pick: DownloadTracks.Pick) = YtOneSheet.choose(choices, false, pick)?.takeIf { it.sizeBytes > 0 }
            ?.let { DownloadSize.label(DownloadSize.Size(it.sizeBytes, exact = !it.sizeEstimated)) }.orEmpty()

        // Item 5: every audio chip (index 0 is "Video") names its size.
        val audioChips = chips("download_track_audio_").filter { it.first != "download_track_audio_0" }
        val audioSized = audioChips.isNotEmpty() && audioChips.all { it.second.endsWith(" MB") || it.second.endsWith(" GB") }

        // Item 6: AV1 chip when the list has AV1; the size line follows every codec chip.
        val codecChips = chips("download_track_codec_").filter { it.first != "download_track_codec_0" }
        val av1InList = choices.any { !it.audioOnly && it.codec == "AV1" }
        val av1Chip = codecChips.any { it.second.startsWith("AV1") }
        val seen = ArrayList<Triple<String, String, String>>()
        for ((tag, label) in codecChips) {
            click(tag)
            val codec = label.substringBefore(" + ")
            val want = expected(DownloadTracks.Pick(maxHeight = height, codec = codec))
            waitFor(5_000) { want.isNotBlank() && textOf("download_size").contains(want) }
            seen += Triple(codec, want, textOf("download_size"))
        }
        val codecOk = seen.isNotEmpty() && seen.all { (_, want, line) -> want.isNotBlank() && line.contains(want) }
        val wantDistinct = seen.map { it.second }.distinct().size
        val changes = seen.map { it.third }.distinct().size == wantDistinct
        FirstRun.shot("r62_yt_codec_switched")
        val audioSeen = ArrayList<Pair<String, String>>()
        for ((tag, label) in audioChips) {
            click(tag)
            val want = expected(DownloadTracks.Pick(maxHeight = height, audio = label))
            waitFor(5_000) { want.isNotBlank() && textOf("download_size").contains(want) }
            audioSeen += want to textOf("download_size")
        }
        // r63: with an audio choice picked, the chips say "Audio only" (they kept the opening "Video + audio").
        val audioChipOk = audioSeen.isEmpty() || rule.onAllNodes(
            androidx.compose.ui.test.hasText("Audio only") and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("download_facts")), true,
        ).fetchSemanticsNodes().isNotEmpty()
        val audioOk = audioSeen.isNotEmpty() && audioSeen.all { (want, line) -> want.isNotBlank() && line.contains(want) } && audioChipOk
        FirstRun.shot("r62_yt_audio_picked")
        rule.runOnUiThread { DownloadPrompt.dismiss() }
        settle()

        val av1Merge = if (Build.VERSION.SDK_INT >= av1MinSdk) mergeOk("r62_av1_144p.mp4", "video/av01") else true
        val h264Merge = mergeOk("r62_h264_144p.mp4", "video/avc")

        var realDl = "skipped (YouTube not reachable from this runner)"
        var realOk = true
        if (real != null) {
            val smallAudio = choices.filter { it.audioOnly && it.audioItag > 0 }.minByOrNull { it.sizeBytes.takeIf { s -> s > 0 } ?: Long.MAX_VALUE }
            val smallVideo = choices.filter { !it.audioOnly }.minByOrNull { it.sizeBytes.takeIf { s -> s > 0 } ?: Long.MAX_VALUE }
            val a = smallAudio?.let { realDownload(id, "Yu R62 audio", it) } ?: false
            val v = smallVideo?.let { realDownload(id, "Yu R62 video", it) } ?: false
            realOk = a && v; realDl = "audio=$a video=$v"
        }

        val line = "REAL=${real != null} popup=$popup audioSized=$audioSized audioChips=${audioChips.map { it.second }} av1InList=$av1InList av1Chip=$av1Chip " +
            "codec=$seen codecOk=$codecOk changes=$changes audio=$audioSeen audioChip=$audioChipOk audioOk=$audioOk av1Merge=$av1Merge h264Merge=$h264Merge realDownloads=$realDl"
        val pass = popup && audioSized && av1Chip == av1InList && (real != null || av1Chip == (Build.VERSION.SDK_INT >= av1MinSdk)) &&
            codecOk && changes && (real != null || wantDistinct == codecChips.size) && audioOk && av1Merge && h264Merge && realOk
        log("R62_YT ${if (pass) "PASS" else "FAIL"} $line")
        assertTrue(line, pass)
    }
}
