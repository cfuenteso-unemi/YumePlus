package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.subtitles.dub.SubtitleDub
import dev.asfakul.yumeiro.ui.screens.video.AudioTrackDialog
import dev.asfakul.yumeiro.ui.screens.video.AudioTrackInfo
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 22-Dec item 22: the AI dub is a playable track in the Audio menu, not a hidden toggle. With a dub ready (a made
 * or loaded subtitle on) one tap plays it and it reads "Playing" while the original reads "Under the AI dub";
 * picking a real track goes back to that sound; with nothing ready the tap opens "Generate AI dub".
 * Log tag R71_DUBTRACK, RESULT_DUBTRACK PASS.
 */
@RunWith(AndroidJUnit4::class)
class R71AiDubTrackDeviceTest {
    @get:Rule val rule = createComposeRule()
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private fun has(t: String) = rule.onAllNodesWithTag(t, true).fetchSemanticsNodes().isNotEmpty()

    @Before fun off() { SubtitleDub.setEnabled(ctx, false) }
    @After fun offAfter() { SubtitleDub.setEnabled(ctx, false) }

    private val tracks = listOf(
        AudioTrackInfo(0, 0, "ja", "Japanese", 2, 48_000, isSelected = true, codec = "AAC"),
        AudioTrackInfo(0, 1, "ja", "Commentary", 2, 48_000, isSelected = false, codec = "AAC"),
    )

    @Test fun aiDubIsATrack() {
        var ready by mutableStateOf(true)
        var shown by mutableStateOf(true)
        var generator = 0
        var picked: Pair<Int, Int>? = null
        rule.setContent {
            MTPlayerTheme {
                if (shown) AudioTrackDialog(tracks, onSelectTrack = { g, t -> picked = g to t }, onDismiss = { shown = false },
                    onAiDub = { generator++ }, dubReady = ready)
            }
        }
        // Ready: one tap plays the dub; it is the playing track, the original sits under it.
        rule.onNodeWithTag("ai_dub_status", true).assertTextContains("Ready", substring = true)
        rule.onNodeWithTag("ai_dub_btn", true).performClick(); rule.waitForIdle()
        assertTrue("the dub did not start", SubtitleDub.on.value)
        assertEquals("a ready dub must not be made again", 0, generator)
        assertTrue(has("ai_dub_playing"))
        assertTrue(rule.onAllNodesWithText("Under the AI dub", substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        Log.i("R71_DUBTRACK", "PLAY PASS")

        // "New dub" opens the generator (another language) without stopping the one that plays.
        rule.onNodeWithTag("ai_dub_new", true).performClick(); rule.waitForIdle()
        assertEquals(1, generator)
        assertTrue(SubtitleDub.on.value)

        // A real track: back to that sound, the dub stops.
        rule.onNodeWithTag("audio_track_item_1", true).performClick(); rule.waitForIdle()
        assertEquals(0 to 1, picked)
        assertFalse("picking a track did not leave the dub", SubtitleDub.on.value)
        Log.i("R71_DUBTRACK", "SWITCH PASS")

        // Nothing ready: the tap opens "Generate AI dub" and does not pretend to speak.
        ready = false; shown = true; rule.waitForIdle()
        rule.onNodeWithTag("ai_dub_btn", true).performClick(); rule.waitForIdle()
        assertEquals(2, generator)
        assertFalse(SubtitleDub.on.value)
        assertFalse(has("ai_dub_new"))
        Log.i("R71_DUBTRACK", "RESULT_DUBTRACK PASS")
    }
}
