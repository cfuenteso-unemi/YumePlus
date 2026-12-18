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
import dev.asfakul.yumeiro.player.DubMixer
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.player.PlayerSettings
import dev.asfakul.yumeiro.stream.IncomingMedia
import dev.asfakul.yumeiro.stream.StreamRequest
import dev.asfakul.yumeiro.stream.StreamSubtitle
import dev.asfakul.yumeiro.stream.SubtitleTiming
import dev.asfakul.yumeiro.subtitles.dub.DubVoice
import dev.asfakul.yumeiro.subtitles.dub.Pcm
import dev.asfakul.yumeiro.subtitles.dub.SubtitleDub
import dev.asfakul.yumeiro.subtitles.dub.SystemDubVoice
import dev.asfakul.yumeiro.subtitles.dub.VoiceCheck
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * r55 item 8: the "Speak subtitles" cases the r54 test (R54DubDeviceTest, the device's own voice) leaves out, on the
 * real player with the same clip and lines:
 *  - a device without a text-to-speech engine: the sheet says so, the sound is untouched, the video keeps playing;
 *  - no decoded sound reaching the mixer while playing, which is what encoded passthrough to a receiver looks like
 *    (simulated by turning the video's sound track off; a real AC-3 receiver is in MANUAL_TESTS): the dub says it
 *    isn't available instead of waiting forever, and the video keeps playing;
 *  - the mixer, ducking and a seek with a stand-in voice (a tone), so a TV without any engine (Android TV 7) is
 *    still checked end to end.
 */
@RunWith(AndroidJUnit4::class)
class R55DubCasesDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = inst.targetContext
    private fun log(s: String) = Log.i("YuR55Dub", s)
    private lateinit var server: MockWebServer
    private lateinit var base: String
    private val id = 7_055_008L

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

    private fun status(): String = SubtitleDub.status.value.toString()
    private fun traceText(): String = DubMixer.traceForTest()
    private fun trace(): List<Row> = traceText().lines().mapNotNull { l ->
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
        runCatching { SubtitleDub.setEnabled(ctx, false) }
        SubtitleDub.voiceFactory = { SystemDubVoice(it) }
        DubMixer.stopTraceForTest()
        runCatching { rule.runOnUiThread { PlaybackSession.releaseNow() } }
        SubtitleTiming.offsetUs = 0
        runCatching { server.close() }
    }

    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun wait(what: String, ms: Long = 30_000, cond: () -> Boolean) {
        val ok = runCatching { rule.waitUntil(ms) { cond() }; true }.getOrDefault(false)
        if (!ok) FirstRun.shot("r55_dub_fail")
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

    /** A voice that is a 440 Hz tone, 1.2 s long, at 22.05 kHz ([check] = what prepare answers). */
    private class ToneVoice(private val check: VoiceCheck) : DubVoice {
        override suspend fun prepare(lang: String?): VoiceCheck = check
        override suspend fun speak(text: String, rate: Float): Pcm {
            val n = (22_050 * 1.2f / rate.coerceAtLeast(0.5f)).toInt()
            return Pcm(ShortArray(n) { i -> (kotlin.math.sin(2 * Math.PI * 440 * i / 22_050) * 13_000).toInt().toShort() }, 22_050)
        }
        override fun close() = Unit
    }

    /** Opens the clip with its subtitle, plays it, and turns the dub on from the subtitle translation sheet. */
    private fun openAndTurnOn(beforePlay: (androidx.media3.exoplayer.ExoPlayer) -> Unit = {}) {
        rule.runOnUiThread {
            IncomingMedia.open(ctx, StreamRequest(url = "$base/speech.mp4", title = "R55 dub",
                subtitles = listOf(StreamSubtitle(url = "$base/sub/dub.srt", label = "English", language = "en", mimeType = "application/x-subrip"))),
                id = id.toString())
        }
        wait("first frame", 60_000) { PlaybackDiagnostics.state.value.firstFrame }
        rule.runOnUiThread { PlaybackSession.playerForTest?.apply { repeatMode = Player.REPEAT_MODE_ONE; beforePlay(this); playWhenReady = true } }
        wait("subtitle track selected", 20_000) { onPlayer { p -> p.currentTracks.groups.any { it.type == C.TRACK_TYPE_TEXT && it.isSelected } } == true }
        showControls("video_subtitle_btn")
        tap("video_subtitle_btn")
        tap("translate_subtitle_btn")
        wait("translation sheet") { has("player_translate_dialog") }
        tap("subtitle_dub")
    }

    private fun keepsPlaying(what: String) {
        play()
        val from = positionMs()
        wait("$what: the video keeps playing (from $from ms)", 20_000) { positionMs() > from + 1_500 }
    }

    @Test fun a_noEngineSaysSoAndLeavesTheSoundAlone() {
        SubtitleDub.voiceFactory = { ToneVoice(VoiceCheck.NO_ENGINE) }
        DubMixer.startTraceForTest()
        openAndTurnOn()
        wait("dub unavailable", 30_000) { SubtitleDub.status.value is SubtitleDub.Status.Unavailable }
        val msg = (SubtitleDub.status.value as SubtitleDub.Status.Unavailable).message
        log("no engine: $msg")
        assertTrue("says there is no engine: $msg", msg == ctx.getString(R.string.dub_no_engine))
        wait("the sheet shows why") { has("subtitle_dub_status") }
        FirstRun.shot("r55_dub_no_engine")
        assertTrue("the mixer is off", !DubMixer.on)
        keepsPlaying("no engine")
        val rows = trace()
        assertTrue("the original sound is never lowered (${rows.size} blocks)", rows.isNotEmpty() && rows.all { abs(it.gain - 1f) < 0.001f })
        assertTrue("nothing was mixed in", rows.all { abs(it.outPeak - it.inPeak) < 0.02f })
    }

    @Test fun b_noDecodedSoundStopsTheDubAndPlaybackGoesOn() {
        SubtitleDub.voiceFactory = { ToneVoice(VoiceCheck.OK) }
        // No sound track decoded = no block reaches the mixer, as with passthrough to a receiver.
        openAndTurnOn { p -> p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build() }
        play()
        val t0 = System.currentTimeMillis()
        wait("dub gives up without decoded sound", 30_000) { SubtitleDub.status.value is SubtitleDub.Status.Unavailable }
        val took = System.currentTimeMillis() - t0
        val msg = (SubtitleDub.status.value as SubtitleDub.Status.Unavailable).message
        log("no decoded sound: after $took ms: $msg")
        assertTrue("says passthrough: $msg", msg == ctx.getString(R.string.dub_passthrough))
        assertTrue("the mixer is off", !DubMixer.on)
        FirstRun.shot("r55_dub_no_decoded_sound")
        keepsPlaying("no decoded sound")
        assertTrue("playback is fine", onPlayer { it.playerError == null } == true)
    }

    @Test fun c_toneVoiceIsMixedOnTimeDuckedAndAfterASeek() {
        SubtitleDub.voiceFactory = { ToneVoice(VoiceCheck.OK) }
        openAndTurnOn()
        wait("dub speaking", 30_000) { SubtitleDub.status.value is SubtitleDub.Status.Speaking }
        FirstRun.shot("r55_dub_tone_on")
        DubMixer.startTraceForTest()
        onPlayer { it.seekTo(5_000) }
        play()
        wait("played past line 1", 60_000) { positionMs() in 13_400..20_000 }
        var rows = trace()
        checkLine(rows, cues[0].first, "line 1")
        val before = rows.filter { it.ms in 8_000L..10_800L }
        assertTrue("before line 1 the original is untouched", before.isNotEmpty() && before.all { abs(it.gain - 1f) < 0.001f })
        DubMixer.startTraceForTest()
        onPlayer { it.seekTo(55_000) }
        play()
        wait("played past line 4", 60_000) { positionMs() in 61_800..70_000 }
        rows = trace()
        checkLine(rows, cues[3].first, "line 4 after a seek")
        // Turned off mid-video: the original is back at once.
        rule.runOnUiThread { SubtitleDub.setEnabled(ctx, false) }
        DubMixer.startTraceForTest()
        onPlayer { it.seekTo(29_000) }
        play()
        wait("played past line 2", 60_000) { positionMs() in 32_600..40_000 }
        rows = trace().filter { it.ms in cues[1].first }
        assertTrue("off: line 2 is not spoken and the original not lowered (${rows.size})", rows.isNotEmpty() && rows.all { abs(it.gain - 1f) < 0.001f && it.outPeak <= 0.02f })
        FirstRun.shot("r55_dub_tone_off")
    }
}
