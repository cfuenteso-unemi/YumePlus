/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.net.Uri
import android.util.Log
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.data.model.VideoItem
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.player.SeekBuffer
import dev.asfakul.yumeiro.ui.viewmodel.MainViewModel
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * 22-Dec item 10: the seek bar shows the loaded part of the video live, in light white. A stream from a slow local
 * server (16 KB a second, the clip is 0.5 MB / 60 s) must show a loaded bar that grows while paused; a downloaded file
 * shows it full. Log tag YuR65Loaded; "R65_LOADED PASS".
 */
@RunWith(AndroidJUnit4::class)
class R65SeekLoadedDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private val clip: ByteArray by lazy { inst.context.assets.open("seek_plain60.mp4").use { it.readBytes() } }
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun log(s: String) = Log.i("YuR65Loaded", s)

    private fun play(item: VideoItem) {
        rule.runOnUiThread { ViewModelProvider(rule.activity)[MainViewModel::class.java].playVideo(item) }
        // The player of this video, really playing (firstFrame can still be the last test's).
        rule.waitUntil(120_000) { var on = false; inst.runOnMainSync { on = PlaybackSession.playerForTest?.isPlaying == true }; on }
        inst.runOnMainSync { PlaybackSession.playerForTest?.pause() }
    }

    /** Lets [ms] pass for the app too: in a Compose test the app's delays only run with the test clock. */
    private fun waitApp(ms: Long) {
        val end = System.currentTimeMillis() + ms
        rule.waitUntil(ms + 5_000) { System.currentTimeMillis() >= end }
    }

    private fun showControls() {
        if (!has("video_seekbar")) { rule.onNodeWithTag("video_player_root", true).performClick(); rule.waitUntil(10_000) { has("video_seekbar") } }
    }

    private fun shownLoaded(): String? = runCatching {
        rule.onAllNodesWithTag("video_seek_loaded", true)[0].fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)
    }.getOrNull()

    @Test fun a_streamShowsTheLoadedPartGrowing() {
        FirstRun.toTabs(rule)
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val m = request.headers["Range"]?.let { Regex("bytes=(\\d+)-(\\d*)").find(it) }
                val a = m?.groupValues?.get(1)?.toInt() ?: 0
                val b = m?.groupValues?.get(2)?.ifEmpty { null }?.toInt()?.coerceAtMost(clip.size - 1) ?: (clip.size - 1)
                val r = MockResponse.Builder().addHeader("Content-Type", "video/mp4").addHeader("Accept-Ranges", "bytes")
                if (m != null) r.code(206).addHeader("Content-Range", "bytes $a-$b/${clip.size}")
                return r.body(Buffer().write(clip.copyOfRange(a, b + 1))).throttleBody(16_384, 1, TimeUnit.SECONDS).build()
            }
        }
        server.start()
        try {
            val url = server.url("/r65/loaded.mp4").toString()
            play(VideoItem(id = "r65-loaded-net", title = "Loaded bar", durationMs = 60_000L, uri = url, playbackPositionMs = 0L))
            showControls()
            waitApp(1_000)
            val f1 = SeekBuffer.fraction.value
            val s1 = shownLoaded()
            waitApp(6_000)
            showControls(); rule.waitForIdle()
            val f2 = SeekBuffer.fraction.value
            val s2 = shownLoaded()
            FirstRun.shot("r65_loaded_net")
            var played: Long? = null
            inst.runOnMainSync { played = PlaybackSession.playerForTest?.currentPosition }
            val line = "net f1=$f1 shown1=$s1 f2=$f2 shown2=$s2 played=$played"
            log(line)
            assertTrue("nothing loaded is shown: $line", f1 > 0f && s2 != null)
            assertTrue("the loaded bar did not grow while paused: $line", f2 > f1 && f2 < 1f)
            log("R65_LOADED PASS net")
        } finally {
            inst.runOnMainSync { PlaybackSession.playerForTest?.stop() }
            server.close()
        }
    }

    @Test fun b_downloadedFileIsAllLoaded() {
        FirstRun.toTabs(rule)
        val dir = File(ctx.getExternalFilesDir(null), "r65loaded").apply { mkdirs() }
        val f = File(dir, "plain.mp4").apply { writeBytes(clip) }
        try {
            play(VideoItem(id = "r65-loaded-file", title = "Loaded file", durationMs = 60_000L, uri = Uri.fromFile(f).toString(), playbackPositionMs = 0L))
            showControls()
            rule.waitUntil(10_000) { shownLoaded() != null }
            val shown = shownLoaded()
            FirstRun.shot("r65_loaded_file")
            log("file fraction=${SeekBuffer.fraction.value} shown=$shown")
            assertEquals("loaded 100%", shown)
            log("R65_LOADED PASS file")
        } finally {
            f.delete()
        }
    }
}
