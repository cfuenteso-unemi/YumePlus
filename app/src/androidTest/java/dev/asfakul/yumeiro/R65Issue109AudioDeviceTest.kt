/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.net.Uri
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.media3.common.C
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.data.model.VideoItem
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.player.VideoPrefs
import dev.asfakul.yumeiro.ui.viewmodel.MainViewModel
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * #109 item 4: preferred audio languages. A real MP4 with two audio tracks (eng = default, spa) on the real player
 * screen: no list → the file's default (eng); list [es] → spa; list [fr, es] → spa (fr missing, next one used);
 * list [fr] → back to the default (eng). Log tag YuR65Audio; "R65_AUDIO PASS".
 */
@RunWith(AndroidJUnit4::class)
class R65Issue109AudioDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private fun log(s: String) = Log.i("YuR65Audio", s)
    private val asset = "r65_two_audio.mp4"

    private fun selectedAudio(): String? {
        var lang: String? = null
        inst.runOnMainSync {
            PlaybackSession.playerForTest?.currentTracks?.groups
                ?.firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }
                ?.let { g -> (0 until g.length).firstOrNull { g.isTrackSelected(it) }?.let { lang = g.getTrackFormat(it).language } }
        }
        return lang
    }

    private fun play(langs: List<String>, want: String): String? {
        VideoPrefs.setAudioLangs(ctx, langs)
        val dir = File(ctx.getExternalFilesDir(null), "r65audio").apply { mkdirs() }
        val f = File(dir, asset).apply { writeBytes(inst.context.assets.open(asset).use { it.readBytes() }) }
        val item = VideoItem(id = "r65-audio-${langs.joinToString("-")}", title = asset, durationMs = 6_000L, uri = Uri.fromFile(f).toString(), playbackPositionMs = 0L)
        rule.runOnUiThread { ViewModelProvider(rule.activity)[MainViewModel::class.java].playVideo(item) }
        fun ok() = PlaybackDiagnostics.state.value.let { it.uri.contains(asset) && it.firstFrame } && selectedAudio()?.startsWith(want) == true
        runCatching { rule.waitUntil(60_000) { ok() } }
        val got = selectedAudio()
        val passed = ok()
        val line = "langs=$langs want=$want got=$got ok=$passed err=${PlaybackDiagnostics.state.value.error}"
        log(line)
        rule.runOnUiThread { ViewModelProvider(rule.activity)[MainViewModel::class.java].closeVideoPlayer() }
        Thread.sleep(800)
        f.delete()
        return if (passed) null else line
    }

    @After fun restore() { VideoPrefs.setAudioLangs(ctx, emptyList()) }

    @Test fun preferredAudioLanguagePicksTheTrack() {
        FirstRun.toTabs(rule)
        val fails = listOfNotNull(
            play(emptyList(), "en"),
            play(listOf("es"), "es"),
            play(listOf("fr", "es"), "es"),
            play(listOf("fr"), "en"),
        )
        log("R65_AUDIO ${if (fails.isEmpty()) "PASS" else "FAIL $fails"}")
        assertTrue(fails.toString(), fails.isEmpty())
    }
}
