/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.Debug
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.stream.IncomingMedia
import dev.asfakul.yumeiro.stream.StreamRequest
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * r61 crash log `native crash-1797657737584` (2.7.1, Galaxy A35, Android 14): the app closed after about 25 minutes of
 * playback with PSS at 1012 MB, after four "free memory while in use" warnings. This test plays a real network video
 * for [MINUTES] minutes and logs memory every 30 s (total, Java, native, graphics) plus any WebView attached to the
 * window. The log (tag `YuSoak`, files/stress/soak.txt) shows whether memory climbs while a video plays.
 */
@RunWith(AndroidJUnit4::class)
class R61PlaybackSoakDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val log = StringBuilder()

    @Before fun clean() {
        settle()
        rule.runOnUiThread { PlaybackSession.releaseNow() }
        PlaybackDiagnostics.reset("")
    }

    /**
     * Waits (at most [SETTLE_MAX_MS]) for a freshly booted emulator to calm down. Device runs 50452086383 and
     * 50453921257 died of an ANR in their first 30 s at load average 31, with system apps not responding too;
     * that measured the boot, not the episode switches.
     */
    private fun settle() {
        val until = System.currentTimeMillis() + SETTLE_MAX_MS
        var load = Double.MAX_VALUE
        while (System.currentTimeMillis() < until) {
            load = runCatching { File("/proc/loadavg").readText().substringBefore(' ').toDouble() }.getOrDefault(-1.0)
            if (load in 0.0..SETTLED_LOAD) break
            Thread.sleep(5_000)
        }
        Log.i("YuSoak", "settled load=$load")
    }

    private fun webViews(v: View?): Int = when (v) {
        is WebView -> 1
        is ViewGroup -> (0 until v.childCount).sumOf { webViews(v.getChildAt(it)) }
        else -> 0
    }

    private fun sample(label: String): Int {
        val m = Debug.MemoryInfo()
        Debug.getMemoryInfo(m)
        var attached = 0
        rule.runOnUiThread { attached = webViews(rule.activity.window.decorView) }
        val s = m.memoryStats
        val line = "$label pss=${m.totalPss / 1024}MB java=${(s["summary.java-heap"] ?: "0").toInt() / 1024}MB " +
            "native=${(s["summary.native-heap"] ?: "0").toInt() / 1024}MB graphics=${(s["summary.graphics"] ?: "0").toInt() / 1024}MB " +
            "webViewsAttached=$attached playing=${PlaybackSession.alive}"
        Log.i("YuSoak", line)
        log.append(line).append('\n')
        return m.totalPss / 1024
    }

    @Test fun memoryStaysFlatWhileAVideoPlays() {
        PlaybackDiagnostics.reset("")
        rule.runOnUiThread {
            IncomingMedia.open(ctx, StreamRequest(url = "https://storage.googleapis.com/exoplayer-test-media-1/mp4/frame-counter-one-hour.mp4", title = "Soak"))
        }
        rule.waitUntil(75_000) { PlaybackDiagnostics.state.value.firstFrame || PlaybackDiagnostics.state.value.error != null }
        assertTrue("first frame: ${PlaybackDiagnostics.state.value}", PlaybackDiagnostics.state.value.firstFrame)
        Thread.sleep(30_000)
        val start = sample("t=0.5m")
        var last = start
        for (i in 1..MINUTES * 2) {
            Thread.sleep(30_000)
            last = sample("t=${0.5 + i * 0.5}m")
        }
        File(ctx.filesDir, "stress").apply { mkdirs() }.resolve("soak.txt").writeText(log.toString())
        Log.i("YuSoak", "growth=${last - start}MB over $MINUTES min")
        assertTrue("PSS grew ${last - start} MB in $MINUTES minutes of playback:\n$log", last - start < MAX_GROWTH_MB)
    }

    /**
     * The crash came after short-drama episodes played one after another (onshort.net, about a minute each). Every
     * switch opens the next video the way the episode list does; memory after 30 switches must stay near the start.
     */
    @Test fun memoryStaysFlatAcrossManyEpisodeSwitches() {
        val urls = listOf(
            "https://storage.googleapis.com/exoplayer-test-media-0/shortform_1.mp4",
            "https://storage.googleapis.com/exoplayer-test-media-0/BigBuckBunny_320x180.mp4",
            "https://storage.googleapis.com/exoplayer-test-media-1/mp4/frame-counter-one-hour.mp4",
        )
        var start = 0
        var last = 0
        for (i in 0 until SWITCHES) {
            PlaybackDiagnostics.reset("")
            rule.runOnUiThread { IncomingMedia.open(ctx, StreamRequest(url = urls[i % urls.size], title = "Episode ${i + 1}")) }
            rule.waitUntil(75_000) { PlaybackDiagnostics.state.value.firstFrame || PlaybackDiagnostics.state.value.error != null }
            assertTrue("episode ${i + 1}: ${PlaybackDiagnostics.state.value}", PlaybackDiagnostics.state.value.firstFrame)
            Thread.sleep(12_000)
            last = sample("episode ${i + 1} created=${PlaybackSession.created} reused=${PlaybackSession.reused}")
            if (i == 2) start = last
        }
        File(ctx.filesDir, "stress").apply { mkdirs() }.resolve("switch.txt").writeText(log.toString())
        Log.i("YuSoak", "switch growth=${last - start}MB over ${SWITCHES - 3} switches")
        assertTrue("PSS grew ${last - start} MB over ${SWITCHES - 3} episode switches:\n$log", last - start < MAX_GROWTH_MB)
    }

    private companion object {
        const val SWITCHES = 30
        const val MINUTES = 12
        const val MAX_GROWTH_MB = 120
        const val SETTLE_MAX_MS = 150_000L
        const val SETTLED_LOAD = 6.0
    }
}
