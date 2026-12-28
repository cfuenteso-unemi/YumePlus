/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.data.model.VideoItem
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.player.SubtitleStyle
import dev.asfakul.yumeiro.player.SubtitleStyleSettings
import dev.asfakul.yumeiro.player.VideoPrefs
import dev.asfakul.yumeiro.player.mpv.MpvPlayer
import dev.asfakul.yumeiro.ui.viewmodel.MainViewModel
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * 22-Dec item 18, owner 2026-12-23 ("it should support all kind of file type"): on the mpv engine the subtitle style
 * (here the colour) reaches SRT, WebVTT and ASS subtitles. Real libmpv, real player screen; mpv's own screenshot with
 * subtitles is read back pixel by pixel. ASS keeps its own colour while "keep the file's styling" is on and takes the
 * user's colour when it is off. Old code: mpv took only the font, so yellow never appeared. Log tag YuR65MpvSub.
 */
@RunWith(AndroidJUnit4::class)
class R65MpvSubtitleStyleDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private val dir by lazy { File(ctx.getExternalFilesDir(null), "r65mpvsub").apply { mkdirs() } }
    private fun log(s: String) = Log.i("YuR65MpvSub", s)

    private fun mpv(): MpvPlayer? { var p: MpvPlayer? = null; inst.runOnMainSync { p = PlaybackSession.enginePlayerForTest as? MpvPlayer }; return p }

    private fun command(vararg args: String): Boolean {
        val l = CountDownLatch(1); var ok = false
        mpv()?.commandForTest(*args) { ok = it; l.countDown() } ?: return false
        l.await(15, TimeUnit.SECONDS); return ok
    }

    private fun property(name: String): String? {
        val l = CountDownLatch(1); var v: String? = null
        mpv()?.propertyForTest(name) { v = it; l.countDown() } ?: return null
        l.await(15, TimeUnit.SECONDS); return v
    }

    /** mpv's screenshot with subtitles; counts yellow and blue pixels. */
    private fun shot(name: String): Pair<Int, Int> {
        val f = File(dir, "$name.png").apply { delete() }
        assertTrue("screenshot command", command("screenshot-to-file", f.path, "subtitles"))
        runCatching { rule.waitUntil(15_000) { f.isFile && f.length() > 0 } }
        val b = BitmapFactory.decodeFile(f.path) ?: return -1 to -1
        var yellow = 0; var blue = 0
        val px = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
        px.forEach { c ->
            val r = (c shr 16) and 0xFF; val g = (c shr 8) and 0xFF; val bl = c and 0xFF
            if (r > 200 && g > 180 && bl < 130) yellow++
            if (bl > 200 && r < 90 && g < 90) blue++
        }
        f.copyTo(File(dir, "keep_$name.png"), overwrite = true)
        return yellow to blue
    }

    private fun style(s: SubtitleStyle) {
        SubtitleStyleSettings.set(ctx, s)
        val want = "#FF%06X".format(s.color.argb and 0xFFFFFF)
        runCatching { rule.waitUntil(10_000) { property("sub-color")?.equals(want, true) == true } }
        rule.waitForIdle(); Thread.sleep(600) // libmpv redraws the paused frame
    }

    private fun write(name: String, text: String) = File(dir, name).apply { writeText(text) }

    @After fun restore() {
        runCatching { rule.runOnUiThread { ViewModelProvider(rule.activity)[MainViewModel::class.java].closeVideoPlayer() } }
        VideoPrefs.setEngine(ctx, VideoPrefs.Engine.AUTO)
        SubtitleStyleSettings.reset(ctx)
        dir.deleteRecursively()
    }

    @Test fun theStyleReachesEverySubtitleType() {
        FirstRun.toTabs(rule)
        VideoPrefs.setEngine(ctx, VideoPrefs.Engine.MPV)
        val clip = File(dir, "clip.mp4").apply { writeBytes(inst.context.assets.open("yumeiro_test_clip.mp4").use { it.readBytes() }) }
        val line = "WWWW MMMM WWWW MMMM"
        val srt = write("t.srt", "1\n00:00:00,000 --> 00:10:00,000\n$line\n")
        val vtt = write("t.vtt", "WEBVTT\n\n00:00:00.000 --> 00:10:00.000\n$line\n")
        val ass = write("t.ass", """
            [Script Info]
            ScriptType: v4.00+
            PlayResX: 640
            PlayResY: 360

            [V4+ Styles]
            Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding
            Style: Default,sans-serif,40,&H00FF0000,&H00FF0000,&H00000000,&H00000000,1,0,0,0,100,100,0,0,1,2,0,2,10,10,20,1

            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:00.00,0:10:00.00,Default,,0,0,0,,$line
        """.trimIndent() + "\n")
        val item = VideoItem(id = "r65-mpvsub", title = "clip", durationMs = 6_000L, uri = Uri.fromFile(clip).toString(), playbackPositionMs = 0L)
        rule.runOnUiThread { ViewModelProvider(rule.activity)[MainViewModel::class.java].playVideo(item) }
        rule.waitUntil(60_000) { PlaybackDiagnostics.state.value.firstFrame && mpv() != null }
        inst.runOnMainSync { PlaybackSession.enginePlayerForTest?.let { it.pause(); it.seekTo(1_000) } }
        Thread.sleep(1_500)
        val own = SubtitleStyle(followSystem = false, size = 1.5f, edge = SubtitleStyle.Edge.NONE)
        val fails = ArrayList<String>()
        for ((name, file) in listOf("srt" to srt, "vtt" to vtt)) {
            assertTrue("sub-add $name", command("sub-add", file.path, "select"))
            Thread.sleep(800)
            style(own)
            val white = shot("${name}_white")
            style(own.copy(color = SubtitleStyle.TextColor.YELLOW))
            val yellow = shot("${name}_yellow")
            log("$name white=$white yellow=$yellow")
            if (yellow.first - white.first < MIN_PIXELS) fails += "$name: yellow not drawn (white=$white yellow=$yellow)"
            command("sub-remove")
        }
        assertTrue("sub-add ass", command("sub-add", ass.path, "select"))
        Thread.sleep(800)
        style(own.copy(color = SubtitleStyle.TextColor.YELLOW, keepFileStyling = true))
        val kept = shot("ass_kept")
        style(own.copy(color = SubtitleStyle.TextColor.YELLOW, keepFileStyling = false))
        val forced = shot("ass_forced")
        log("ass kept=$kept forced=$forced override=${property("sub-ass-override")}")
        if (kept.second < MIN_PIXELS) fails += "ass: its own blue not kept ($kept)"
        if (forced.first - kept.first < MIN_PIXELS) fails += "ass: the user's yellow not applied ($kept -> $forced)"
        log("R65_MPVSUB ${if (fails.isEmpty()) "PASS" else "FAIL $fails"}")
        assertTrue(fails.toString(), fails.isEmpty())
    }

    private companion object { const val MIN_PIXELS = 300 }
}
