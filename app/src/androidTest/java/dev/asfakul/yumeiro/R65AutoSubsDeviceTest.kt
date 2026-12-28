/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.util.Log
import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.intel.ai.AiPreset
import dev.asfakul.yumeiro.intel.ai.AiSettings
import dev.asfakul.yumeiro.online.OnlineSubtitle
import dev.asfakul.yumeiro.subtitles.auto.AutoModels
import dev.asfakul.yumeiro.subtitles.auto.AutoSubs
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Collections

/**
 * #109 item 5 on a phone / TV emulator: "Subtitles from speech" end to end, with no mocks inside the app.
 * The clip (r65_speech_digits.mp4: a video track plus stereo 44.1 kHz AAC of the digits "one zero zero zero one
 * nine oh two one oh zero one eight oh three", from vosk-api's Apache-2.0 example test.wav) is served over HTTP and
 * read through the player's own media chain by Media3 Transformer.
 * - On this phone: the real small English Vosk model is downloaded from the official index and recognises the words.
 * - Yumeiro AI: a custom OpenAI-compatible server (this test's local server) gets the WAV upload and answers
 *   verbose_json; the cues are shifted and saved.
 * Both tracks are saved per video and come back from [AutoSubs.saved]. Log tag R65_AUTOSUBS, RESULT PASS.
 */
@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class R65AutoSubsDeviceTest {
    init { dev.asfakul.yumeiro.network.PublicOnly.allowLoopbackForTests = true }

    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = inst.targetContext
    private fun log(s: String) = Log.i("R65_AUTOSUBS", s)
    private lateinit var server: MockWebServer
    private val uploads: MutableList<RecordedRequest> = Collections.synchronizedList(ArrayList())
    private val clip by lazy { inst.context.assets.open("r65_speech_digits.mp4").use { it.readBytes() } }
    private val video get() = server.url("/speech.mp4").toString()

    @Before fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.url.encodedPath) {
                "/speech.mp4" -> MockResponse.Builder().addHeader("Content-Type", "video/mp4").body(Buffer().write(clip)).build()
                "/v1/audio/transcriptions" -> {
                    uploads += request
                    MockResponse.Builder().addHeader("Content-Type", "application/json").body(WHISPER_REPLY).build()
                }
                else -> MockResponse.Builder().code(404).build()
            }
        }
        server.start()
    }

    @After fun tearDown() {
        AutoSubs.cancel()
        AiSettings.clear(ctx)
        server.close()
    }

    private suspend fun runJob(req: AutoSubs.Request, timeoutMs: Long): List<OnlineSubtitle> {
        val got = Collections.synchronizedList(ArrayList<OnlineSubtitle>())
        inst.runOnMainSync { AutoSubs.start(ctx, req, { got += it }) }
        withTimeout(timeoutMs) {
            while (true) {
                when (val s = AutoSubs.status.value) {
                    is AutoSubs.Status.Ready -> break
                    is AutoSubs.Status.Failed -> throw AssertionError("job failed: ${s.message}")
                    else -> delay(POLL_MS)
                }
            }
        }
        // The track is handed over on the main thread just before Ready.
        withTimeout(DELIVER_MS) { while (got.isEmpty()) delay(POLL_MS) }
        return got.toList()
    }

    private fun vttOf(t: OnlineSubtitle): String = File(android.net.Uri.parse(t.url).path!!).readText()

    @Test fun onThisPhoneVoskWritesTheSpokenWords() = runBlocking<Unit> {
        val key = "r65-auto-device-${System.nanoTime()}"
        val en = AutoModels.available(ctx).firstOrNull { it.lang == "en" }
        assertNotNull("the official index lists a small English model", en)
        log("model ${en!!.name} ${en.sizeText}")
        val tracks = runJob(AutoSubs.Request(key, video, AutoSubs.Engine.DEVICE, "en", null), DEVICE_TIMEOUT_MS)
        val vtt = vttOf(tracks.last())
        log("vtt ${vtt.replace('\n', '|')}")
        assertTrue(vtt.startsWith("WEBVTT"))
        val words = vtt.lowercase().split(Regex("[^a-z]+")).toSet()
        val heard = listOf("one", "zero", "nine", "two", "eight", "three").filter { it in words }
        assertTrue("Vosk heard the digits: $heard", heard.size >= 4)
        // The speech starts 1.5 s in; the first cue may not start before it.
        val first = Regex("""(\d\d):(\d\d):(\d\d)\.(\d\d\d) -->""").find(vtt)!!.groupValues
        val startMs = first[2].toLong() * 60_000 + first[3].toLong() * 1000 + first[4].toLong()
        assertTrue("first cue at $startMs ms", startMs in 1000L..4000L)
        val saved = AutoSubs.saved(ctx, key)
        assertEquals(1, saved.size)
        assertTrue(saved.single().auto)
        log("RESULT_DEVICE PASS")
    }

    @Test fun yumeiroAiSendsTheAudioAndSavesTheCues() = runBlocking<Unit> {
        val key = "r65-auto-ai-${System.nanoTime()}"
        AiSettings.setProvider(ctx, AiPreset.CUSTOM)
        AiSettings.setExtra(ctx, server.url("/v1").toString())
        AiSettings.setModel(ctx, "test-chat-model")
        AiSettings.setKey(ctx, "test-only-not-a-real-key")
        assertTrue("AI is ready for speech", AutoSubs.aiReady(ctx))
        val tracks = runJob(AutoSubs.Request(key, video, AutoSubs.Engine.AI, null, null), AI_TIMEOUT_MS)
        assertEquals("one part for an 11 s clip", 1, uploads.size)
        val up = uploads.single()
        assertEquals("Bearer test-only-not-a-real-key", up.headers["Authorization"])
        val body = up.body!!.utf8()
        assertTrue("whisper model", "whisper-1" in body)
        assertTrue("verbose_json", "verbose_json" in body)
        assertTrue("a WAV file", "RIFF" in body && "WAVE" in body)
        assertTrue("no language sent when the AI finds it", "name=\"language\"" !in body)
        val vtt = vttOf(tracks.last())
        log("vtt ${vtt.replace('\n', '|')}")
        assertTrue("one zero zero zero one" in vtt)
        assertTrue("00:00:01.500 --> 00:00:04.000" in vtt)
        assertEquals(listOf("und.vtt"), AutoSubs.saved(ctx, key).map { File(android.net.Uri.parse(it.url).path!!).name })
        log("RESULT_AI PASS")
    }

    private companion object {
        const val POLL_MS = 200L
        const val DELIVER_MS = 5_000L
        const val DEVICE_TIMEOUT_MS = 8 * 60_000L
        const val AI_TIMEOUT_MS = 2 * 60_000L
        const val WHISPER_REPLY = """{"task":"transcribe","language":"english","duration":11.0,"text":"one zero zero zero one nine oh two one oh zero one eight oh three",""" +
            """"segments":[{"id":0,"start":1.5,"end":4.0,"text":" one zero zero zero one"},{"id":1,"start":4.2,"end":9.6,"text":" nine oh two one oh zero one eight oh three"}]}"""
    }
}
