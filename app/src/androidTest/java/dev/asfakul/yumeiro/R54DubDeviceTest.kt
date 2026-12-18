/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.player.PlayerSettings
import dev.asfakul.yumeiro.stream.IncomingMedia
import dev.asfakul.yumeiro.stream.StreamRequest
import dev.asfakul.yumeiro.stream.StreamSubtitle
import dev.asfakul.yumeiro.stream.SubtitleTiming
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * r54 item 8 (D54-dub) slice 1, "Speak subtitles", on the real player with a real stream: the switch in the
 * subtitle translation sheet turns it on; the device's text-to-speech says each subtitle line, mixed into the
 * player's sound at the line's time while the original is lowered by 12 dB; after a seek the lines land again.
 *
 * The clip (q16_speech_bursts.mp4) has speech-band sound at known times and silence between; the subtitle lines
 * sit in those silent gaps, so any sound there is the dub's. The mixer's trace (one row per audio block: media ms,
 * peak in, peak out, gain of the original) is read by name (reflection), so the same test runs before the feature
 * exists and fails there with "missing", which is the fail-before.
 */
@RunWith(AndroidJUnit4::class)
class R54DubDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = inst.targetContext
    private fun log(s: String) = Log.i("YuR54Dub", s)
    private lateinit var server: MockWebServer
    private lateinit var base: String
    private val id = 7_054_008L

    /** Lines in the clip's silent gaps (11150–13120, 30750–32450, 33720–35680, 59380–61510 ms). */
    private val cues = listOf(
        11_300L..12_950L to "Hello there, my friend.",
        30_900L..32_300L to "Where are we going now?",
        33_850L..35_500L to "It is getting late.",
        59_500L..61_350L to "Come back tomorrow.",
    )
    private fun t(ms: Long) = "%02d:%02d:%02d,%03d".format(ms / 3_600_000, ms / 60_000 % 60, ms / 1000 % 60, ms % 1000)
    private val srt: String by lazy {
        cues.mapIndexed { i, (r, s) -> "${i + 1}\n${t(r.first)} --> ${t(r.last)}\n$s\n" }.joinToString("\n")
    }

    private class Row(val ms: Long, val inPeak: Float, val outPeak: Float, val gain: Float)

    private fun mixer(): Any? = runCatching { Class.forName("dev.asfakul.yumeiro.player.DubMixer").getField("INSTANCE").get(null) }.getOrNull()
    private fun dub(): Any? = runCatching { Class.forName("dev.asfakul.yumeiro.subtitles.dub.SubtitleDub").getField("INSTANCE").get(null) }.getOrNull()
    private fun call(o: Any?, name: String): Any? = o?.javaClass?.getMethod(name)?.invoke(o)
    private fun status(): String = runCatching {
        val flow = call(dub(), "getStatus") as kotlinx.coroutines.flow.StateFlow<*>
        flow.value.toString()
    }.getOrDefault("missing")
    private fun traceText(): String = call(mixer(), "traceForTest") as String
    /**
     * The rows after the seek to [from]: blocks the audio sink had queued before the seek (r57: on the low-RAM phone
     * the voice takes long to load, playback is already past line 1 then, and its ducked blocks came first).
     */
    private fun trace(from: Long): List<Row> = traceRows().dropWhile { it.ms !in from..from + 3_000 }
    private fun traceRows(): List<Row> = traceText().lines().mapNotNull { l ->
        l.trim().split(' ').takeIf { it.size == 4 && it[0].toLongOrNull() != null }?.let { Row(it[0].toLong(), it[1].toFloat(), it[2].toFloat(), it[3].toFloat()) }
    }

    /** What the dub did (its notes in the trace) and the gain seen around [r], for a failure message. */
    private fun report(rows: List<Row>, r: LongRange): String {
        val notes = traceText().lines().filter { it.startsWith("#") }.takeLast(12).joinToString(" | ")
        val near = rows.filter { it.ms in (r.first - 1_000)..(r.last + 1_000) }
        val gains = near.filterIndexed { i, _ -> i % 10 == 0 }.joinToString(" ") { "${it.ms}:${"%.2f".format(it.gain)}" }
        return "dub=${status()} rows=${rows.size} span=${rows.firstOrNull()?.ms}..${rows.lastOrNull()?.ms} notes=[$notes] gains=[$gains]"
    }

    @Before fun setUp() {
        val clip = inst.context.assets.open("q16_speech_bursts.mp4").use { it.readBytes() }
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val p = request.url.encodedPath
                if (p == "/sub/dub.srt") return MockResponse.Builder().code(200).addHeader("Content-Type", "application/x-subrip").body(srt).build()
                if (p != "/speech.mp4") return MockResponse.Builder().code(404).build()
                val range = request.headers["Range"]
                val start = range?.removePrefix("bytes=")?.substringBefore('-')?.toLongOrNull() ?: 0L
                if (start >= clip.size) return MockResponse.Builder().code(416).addHeader("Content-Range", "bytes */${clip.size}").build()
                val end = (range?.substringAfter('-', "")?.toLongOrNull() ?: (clip.size - 1L)).coerceAtMost(clip.size - 1L)
                return MockResponse.Builder().code(if (range != null) 206 else 200)
                    .addHeader("Content-Type", "video/mp4").addHeader("Accept-Ranges", "bytes")
                    .apply { if (range != null) addHeader("Content-Range", "bytes $start-$end/${clip.size}") }
                    .body(Buffer().write(clip, start.toInt(), (end - start + 1).toInt())).build()
            }
        }
        server.start()
        base = "http://${server.hostName}:${server.port}"
        dev.asfakul.yumeiro.profiles.Profiles.init(ctx)
        PlayerSettings.init(ctx)
        rule.runOnUiThread { PlaybackSession.releaseNow() }
        SubtitleTiming.offsetUs = 0
        FirstRun.toTabs(rule)
        PlaybackDiagnostics.reset("")
    }

    @After fun tearDown() {
        runCatching { dub()?.let { d -> d.javaClass.getMethod("setEnabled", Context::class.java, java.lang.Boolean.TYPE).invoke(d, ctx, false) } }
        runCatching { call(mixer(), "stopTraceForTest") }
        runCatching { rule.runOnUiThread { PlaybackSession.releaseNow() } }
        SubtitleTiming.offsetUs = 0
        runCatching { server.close() }
    }

    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun wait(what: String, ms: Long = 30_000, cond: () -> Boolean) {
        val ok = runCatching { rule.waitUntil(ms) { cond() }; true }.getOrDefault(false)
        if (!ok) FirstRun.shot("r54_dub_fail")
        assertTrue("$what (after ${ms}ms) · dub=${status()} · playback=${PlaybackDiagnostics.state.value} · ${FirstRun.onScreen(rule)}", ok)
    }
    private fun <T> onPlayer(read: (androidx.media3.exoplayer.ExoPlayer) -> T): T? {
        var out: T? = null
        rule.runOnUiThread { PlaybackSession.playerForTest?.let { out = read(it) } }
        return out
    }
    private fun showControls(tag: String) {
        repeat(5) {
            if (has(tag)) return
            if (!has("video_more_btn")) runCatching { rule.onAllNodesWithTag("video_player_root", true)[0].performClick() }
            if (runCatching { rule.waitUntil(3_000) { has(tag) }; true }.getOrDefault(false)) return
        }
    }
    private fun tap(tag: String) {
        wait("control $tag") { has(tag) }
        rule.onAllNodesWithTag(tag, true)[0].also { n -> runCatching { n.performScrollTo() } }.performClick()
        rule.waitForIdle()
    }
    private fun play() = onPlayer { it.playWhenReady = true }
    private fun positionMs() = onPlayer { it.currentPosition } ?: 0L

    /**
     * The checks on one line, from the trace rows in its window: the original is lowered from (about) the line's
     * start, there is sound in the silent gap (the voice), and away from every line the original is untouched.
     */
    private fun checkLine(rows: List<Row>, r: LongRange, what: String) {
        val duck = 0.2512f
        val inLine = rows.filter { it.ms in r }
        val why = report(rows, r)
        log("$what: $why")
        assertTrue("$what: the mixer saw the line's time (${inLine.size} blocks) · $why", inLine.size >= 5)
        val firstDucked = inLine.firstOrNull { abs(it.gain - duck) < 0.02f }
        assertTrue("$what: original lowered by 12 dB during the line · $why", firstDucked != null)
        log("$what start: ducked from ${firstDucked!!.ms} ms (cue ${r.first})")
        assertTrue("$what: the line starts at ${firstDucked.ms} ms, within 150 ms of the cue at ${r.first} · $why", abs(firstDucked.ms - r.first) <= 150)
        val voiced = inLine.filter { it.inPeak in 0f..0.02f && it.outPeak > 0.05f }
        val maxIn = inLine.maxOf { it.inPeak }
        val maxOut = inLine.maxOf { it.outPeak }
        log("$what: in ≤ $maxIn, out ≤ $maxOut, voiced blocks ${voiced.size}/${inLine.size}")
        assertTrue("$what: the gap is silent in the video (in ≤ $maxIn)", maxIn <= 0.02f)
        assertTrue("$what: the voice is heard in the gap (out ≤ $maxOut, ${voiced.size} voiced blocks) · $why", voiced.size >= 3)
    }

    @Test fun speakSubtitlesSaysEachLineOnTimeOverTheLoweredOriginal() {
        assertTrue("DubMixer missing", mixer() != null)
        assertTrue("SubtitleDub missing", dub() != null)
        rule.runOnUiThread {
            IncomingMedia.open(ctx, StreamRequest(url = "$base/speech.mp4", title = "R54 dub",
                subtitles = listOf(StreamSubtitle(url = "$base/sub/dub.srt", label = "English", language = "en", mimeType = "application/x-subrip"))),
                id = id.toString())
        }
        wait("first frame", 60_000) { PlaybackDiagnostics.state.value.firstFrame }
        rule.runOnUiThread { PlaybackSession.playerForTest?.apply { repeatMode = Player.REPEAT_MODE_ONE; playWhenReady = true } }
        wait("subtitle track selected", 20_000) { onPlayer { p -> p.currentTracks.groups.any { it.type == C.TRACK_TYPE_TEXT && it.isSelected } } == true }

        // The switch in the subtitle translation sheet (subtitles → Translate).
        showControls("video_subtitle_btn")
        tap("video_subtitle_btn")
        tap("translate_subtitle_btn")
        wait("translation sheet") { has("player_translate_dialog") }
        tap("subtitle_dub")
        FirstRun.shot("r54_dub_sheet_on")
        wait("dub ready or unavailable", 60_000) { status().startsWith("Speaking") || status().startsWith("Unavailable") }
        val st = status()
        log("status: $st")
        if (st.startsWith("Unavailable")) {
            FirstRun.shot("r54_dub_unavailable")
            assertTrue("the sheet says why · $st", has("subtitle_dub_status"))
            assumeTrue("no text-to-speech voice on this device: $st", false)
        }

        // Line 1 (11.3 s): start before it, let the lines be made, play through it.
        call(mixer(), "startTraceForTest")
        onPlayer { it.seekTo(5_000) }
        play()
        wait("played past line 1", 60_000) { positionMs() in 13_400..20_000 }
        var rows = trace(5_000)
        log("trace rows ${rows.size}")
        checkLine(rows, cues[0].first, "line 1")
        val before = rows.filter { it.ms in 8_000L..10_800L }
        assertTrue("before line 1 the original is untouched", before.isNotEmpty() && before.all { abs(it.gain - 1f) < 0.001f })

        // After a seek forward, line 4 (59.5 s) lands on its time too.
        call(mixer(), "startTraceForTest")
        onPlayer { it.seekTo(55_000) }
        play()
        wait("played past line 4", 60_000) { positionMs() in 61_800..70_000 }
        rows = trace(55_000)
        checkLine(rows, cues[3].first, "line 4 after a seek")
        FirstRun.shot("r54_dub_after_seek")
        assertTrue("playback keeps going", onPlayer { it.playbackState == Player.STATE_READY || it.playbackState == Player.STATE_BUFFERING } == true)
    }
}
