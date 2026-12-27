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
import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.intel.ai.AiPreset
import dev.asfakul.yumeiro.intel.ai.AiSettings
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.player.PlayerSettings
import dev.asfakul.yumeiro.player.VideoPrefs
import dev.asfakul.yumeiro.stream.IncomingMedia
import dev.asfakul.yumeiro.stream.StreamRequest
import dev.asfakul.yumeiro.subtitles.auto.AutoSubs
import dev.asfakul.yumeiro.subtitles.dub.SubtitleDub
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

/**
 * 22-Dec #1 "AI dub" on a phone / TV emulator, from the user's side: a video with no subtitles at all → Audio menu →
 * AI dub → Dub it. Yumeiro reads the sound (Media3 Transformer, the player's own chain), the speech service (a local
 * OpenAI-compatible server here) writes it, the track goes in and is turned on, and the device's text-to-speech
 * starts speaking it (status Speaking). On the mpv engine the same switch says plainly that the dub needs Media3.
 * Fail-before: on old code there is no AI dub entry in the Audio menu. Log tag R66_DUB, RESULT_* PASS.
 */
@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class R66AiDubDeviceTest {
    init { dev.asfakul.yumeiro.network.PublicOnly.allowLoopbackForTests = true }

    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = inst.targetContext
    private fun log(s: String) = Log.i("R66_DUB", s)
    private lateinit var server: MockWebServer
    private lateinit var base: String
    @Volatile private var uploads = 0
    private val clip by lazy { inst.context.assets.open("r65_speech_digits.mp4").use { it.readBytes() } }

    @Before fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.url.encodedPath) {
                "/speech.mp4" -> ranged(request)
                "/v1/audio/transcriptions" -> {
                    uploads++
                    MockResponse.Builder().addHeader("Content-Type", "application/json").body(WHISPER_REPLY).build()
                }
                else -> MockResponse.Builder().code(404).build()
            }
        }
        server.start()
        base = "http://${server.hostName}:${server.port}"
        dev.asfakul.yumeiro.profiles.Profiles.init(ctx)
        PlayerSettings.init(ctx)
        AiSettings.setProvider(ctx, AiPreset.CUSTOM)
        AiSettings.setExtra(ctx, "$base/v1")
        AiSettings.setModel(ctx, "test-chat-model")
        AiSettings.setKey(ctx, "test-only-not-a-real-key")
        rule.runOnUiThread { PlaybackSession.releaseNow() }
        FirstRun.toTabs(rule)
        PlaybackDiagnostics.reset("")
    }

    @After fun tearDown() {
        runCatching { SubtitleDub.setEnabled(ctx, false) }
        runCatching { AutoSubs.cancel() }
        runCatching { VideoPrefs.setEngine(ctx, VideoPrefs.Engine.AUTO) }
        runCatching { AiSettings.clear(ctx) }
        runCatching { rule.runOnUiThread { PlaybackSession.releaseNow() } }
        runCatching { server.close() }
    }

    private fun ranged(request: RecordedRequest): MockResponse {
        val range = request.headers["Range"]
        val start = range?.removePrefix("bytes=")?.substringBefore('-')?.toLongOrNull() ?: 0L
        if (start >= clip.size) return MockResponse.Builder().code(416).addHeader("Content-Range", "bytes */${clip.size}").build()
        val end = (range?.substringAfter('-', "")?.toLongOrNull() ?: (clip.size - 1L)).coerceAtMost(clip.size - 1L)
        return MockResponse.Builder().code(if (range != null) 206 else 200)
            .addHeader("Content-Type", "video/mp4").addHeader("Accept-Ranges", "bytes")
            .apply { if (range != null) addHeader("Content-Range", "bytes $start-$end/${clip.size}") }
            .body(Buffer().write(clip, start.toInt(), (end - start + 1).toInt())).build()
    }

    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun wait(what: String, ms: Long = 30_000, cond: () -> Boolean) {
        val ok = runCatching { rule.waitUntil(ms) { cond() }; true }.getOrDefault(false)
        if (!ok) FirstRun.shot("r66_dub_fail")
        assertTrue("$what (after ${ms}ms) · dub=${SubtitleDub.status.value} auto=${AutoSubs.status.value} · ${FirstRun.onScreen(rule)}", ok)
    }
    private fun tap(tag: String) {
        wait("control $tag") { has(tag) }
        rule.onAllNodesWithTag(tag, true)[0].also { n -> runCatching { n.performScrollTo() } }.performClick()
        rule.waitForIdle()
    }

    /** The Audio menu: its own button when it is in the bar, else through More. */
    private fun openAudioMenu() {
        repeat(5) {
            if (has("video_audio_track_btn") || has("video_more_btn")) return@repeat
            runCatching { rule.onAllNodesWithTag("video_player_root", true)[0].performClick() }
            runCatching { rule.waitUntil(3_000) { has("video_audio_track_btn") || has("video_more_btn") } }
        }
        if (has("video_audio_track_btn")) tap("video_audio_track_btn") else { tap("video_more_btn"); tap("video_audio_track_btn_menu") }
        wait("audio menu") { has("audio_track_dialog") }
    }

    private fun open(title: String) {
        rule.runOnUiThread { IncomingMedia.open(ctx, StreamRequest(url = "$base/speech.mp4", title = title), id = "7066001${System.nanoTime() % 1000}") }
        wait("first frame", 60_000) { PlaybackDiagnostics.state.value.firstFrame }
    }

    @Test fun aiDubFromTheAudioMenuSpeaksAVideoWithNoSubtitles() {
        VideoPrefs.setEngine(ctx, VideoPrefs.Engine.MEDIA3)
        open("R66 AI dub")
        openAudioMenu()
        tap("ai_dub_btn")
        wait("AI dub dialog") { has("auto_subs_dialog") }
        tap("auto_subs_engine_ai")
        // Spoken = "find it by itself"; the dub language left Off here keeps the test off Google's servers.
        tap("auto_subs_target")
        tap("auto_subs_target_off")
        FirstRun.shot("r66_dub_dialog")
        tap("auto_subs_start")
        wait("subtitles made from speech", 120_000) { AutoSubs.status.value is AutoSubs.Status.Ready || AutoSubs.status.value is AutoSubs.Status.Failed }
        val made = AutoSubs.status.value
        assertTrue("job: $made", made is AutoSubs.Status.Ready)
        assertTrue("the sound was sent once ($uploads)", uploads == 1)
        wait("the dub is switched on by itself") { SubtitleDub.on.value }
        var selected: String? = null
        wait("the made track is the one on", 20_000) {
            rule.runOnUiThread {
                selected = PlaybackSession.playerForTest?.currentTracks?.groups?.firstOrNull { it.type == C.TRACK_TYPE_TEXT && it.isSelected }
                    ?.let { g -> (0 until g.length).firstOrNull { g.isTrackSelected(it) }?.let { g.getTrackFormat(it).label } }
            }
            selected?.contains("(auto") == true
        }
        log("track on: $selected")
        wait("voice ready or a reason", 60_000) { SubtitleDub.status.value.let { it is SubtitleDub.Status.Speaking || it is SubtitleDub.Status.Unavailable } }
        val st = SubtitleDub.status.value
        log("dub status: $st")
        FirstRun.shot("r66_dub_status")
        assumeTrue("no text-to-speech voice on this device: $st", st is SubtitleDub.Status.Speaking)
        log("RESULT_DUB PASS")
    }

    @Test fun onMpvTheDubSaysItNeedsMedia3() {
        VideoPrefs.setEngine(ctx, VideoPrefs.Engine.MPV)
        open("R66 AI dub mpv")
        SubtitleDub.setEnabled(ctx, true)
        wait("a plain reason on mpv", 20_000) { SubtitleDub.status.value is SubtitleDub.Status.Unavailable }
        val st = SubtitleDub.status.value as SubtitleDub.Status.Unavailable
        log("mpv: ${st.message}")
        assertTrue("says Media3, not passthrough: ${st.message}", "Media3" in st.message && "passthrough" !in st.message)
        log("RESULT_MPV PASS")
    }

    private companion object {
        const val WHISPER_REPLY = """{"task":"transcribe","language":"english","duration":11.0,"text":"one zero zero zero one nine oh two one oh zero one eight oh three",""" +
            """"segments":[{"id":0,"start":1.5,"end":4.0,"text":" one zero zero zero one"},{"id":1,"start":4.2,"end":9.6,"text":" nine oh two one oh zero one eight oh three"}]}"""
    }
}
