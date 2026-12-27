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
import dev.asfakul.yumeiro.player.PauseInfo
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.ui.viewmodel.MainViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * 22-Dec item 9: a paused video, untouched, shows "You're watching" with its title; a tap brings the controls back
 * and hides it; playing again keeps it away. Log tag YuR65Pause; "R65_PAUSE PASS".
 */
@RunWith(AndroidJUnit4::class)
class R65PauseInfoDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun log(s: String) = Log.i("YuR65Pause", s)

    @Test fun pausedVideoShowsYoureWatching() {
        FirstRun.toTabs(rule)
        val dir = File(ctx.getExternalFilesDir(null), "r65pause").apply { mkdirs() }
        val f = File(dir, "plain.mp4").apply { writeBytes(inst.context.assets.open("seek_plain60.mp4").use { it.readBytes() }) }
        try {
            val item = VideoItem(id = "r65-pause", title = "Pause card test", durationMs = 60_000L, uri = Uri.fromFile(f).toString(), playbackPositionMs = 0L)
            rule.runOnUiThread { ViewModelProvider(rule.activity)[MainViewModel::class.java].playVideo(item) }
            rule.waitUntil(120_000) { PlaybackDiagnostics.state.value.firstFrame }
            Thread.sleep(1_500)
            inst.runOnMainSync { PlaybackSession.playerForTest?.pause() }
            if (!has("video_seekbar")) { rule.onNodeWithTag("video_player_root", true).performClick(); rule.waitUntil(10_000) { has("video_seekbar") } }
            assertFalse("the card showed at once", has("video_pause_info"))
            val t0 = System.currentTimeMillis()
            rule.waitUntil(PauseInfo.WAIT_KEYS_MS + 6_000) { has("video_pause_info") }
            val after = System.currentTimeMillis() - t0
            val title = rule.onNodeWithTag("video_pause_title", true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text
            val controlsGone = !has("video_seekbar")
            FirstRun.shot("r65_pause_card")
            log("card after=${after}ms title=$title controlsGone=$controlsGone")
            assertEquals("Pause card test", title)
            assertTrue("the controls stayed over the card", controlsGone)
            rule.onNodeWithTag("video_player_root", true).performClick()
            rule.waitUntil(10_000) { has("video_seekbar") && !has("video_pause_info") }
            log("tap: controls back, card gone")
            inst.runOnMainSync { PlaybackSession.playerForTest?.play() }
            Thread.sleep(PauseInfo.WAIT_MS + 2_000); rule.waitForIdle()
            val shownWhilePlaying = has("video_pause_info")
            log("playing: card=$shownWhilePlaying")
            assertFalse("the card showed while playing", shownWhilePlaying)
            log("R65_PAUSE PASS")
        } finally {
            inst.runOnMainSync { PlaybackSession.playerForTest?.stop() }
            f.delete()
        }
    }
}
