/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r37

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import dev.asfakul.yumeiro.data.model.VideoItem
import dev.asfakul.yumeiro.player.VideoPrefs.Control
import dev.asfakul.yumeiro.ui.screens.video.PlayerActionRowPlan
import dev.asfakul.yumeiro.ui.screens.video.PlayerActionRowPlan.Item
import dev.asfakul.yumeiro.ui.screens.video.VideoPlayerActionRow
import dev.asfakul.yumeiro.ui.screens.video.VideoPlayerBottomBar
import dev.asfakul.yumeiro.ui.screens.video.VideoPlayerTopBar
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * r37 item 21: the full-screen player's actions sit in one row of icons under the seek bar (AnymeX, Zangetsu,
 * SkyStream place them there); none is behind the 3-dot menu any more. The docked player is unchanged.
 */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w891dp-h411dp-land-xxhdpi")
class PlayerActionRowTest {
    @get:Rule val rule = createComposeRule()
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private val video = VideoItem(id = "1", title = "Episode", durationMs = 60_000, uri = "file:///x.mp4")

    @Test fun planFollowsTheUsersOrderAndHiddenButtons() {
        val all = Control.entries.toList()
        val items = PlayerActionRowPlan.items(all, emptySet(), hasQuality = true, pipSupported = true, rotated = false, hasEnhance = true, hasOpenIn = true)
        assertEquals(Item.QUALITY, items.first())
        assertTrue(items.containsAll(listOf(Item.AUDIO, Item.SUBTITLES, Item.SPEED, Item.ASPECT, Item.PIP, Item.INFO, Item.ROTATE, Item.LOCK, Item.SLEEP, Item.ANIME4K, Item.OPEN_IN)))
        assertFalse("upright only once turned", Item.ROTATE_RESET in items)
        // r50 item 8: one Subtitles button, no second CC button.
        assertFalse("no separate CC button", Item.CAPTIONS in items)
        val few = PlayerActionRowPlan.items(listOf(Control.SPEED, Control.LOCK) + all.filter { it != Control.SPEED && it != Control.LOCK },
            setOf(Control.INFO, Control.QUALITY), hasQuality = true, pipSupported = false, rotated = true, hasEnhance = false, hasOpenIn = false)
        assertEquals(listOf(Item.SPEED, Item.LOCK), few.take(2))
        assertFalse(Item.INFO in few); assertFalse(Item.QUALITY in few); assertFalse("no PiP on this phone", Item.PIP in few)
        assertTrue(Item.ROTATE_RESET in few); assertFalse(Item.ANIME4K in few); assertFalse(Item.OPEN_IN in few)
        assertEquals(Item.SLEEP, few.last())
        assertTrue(PlayerActionRowPlan.active(compact = false)); assertFalse(PlayerActionRowPlan.active(compact = true))
    }

    private fun fullScreen(clicks: MutableList<String>) = rule.setContent {
        MTPlayerTheme {
            Box(Modifier.fillMaxSize()) {
                VideoPlayerTopBar(video = video, currentSpeed = 1.5f, isPipSupported = true, onBackClick = {}, onAudioTrackClick = {},
                    onSubtitleClick = { clicks += "subs" }, onSpeedClick = {}, onAspectRatioClick = {}, onPipClick = { clicks += "pip" }, onInfoClick = {},
                    onLockClick = { clicks += "lock" }, onCaptionsToggle = { clicks += "cc" },
                    qualityLabel = "1080p", actionsBelow = true, modifier = Modifier.align(Alignment.TopCenter))
                VideoPlayerBottomBar(currentPositionMs = 10_000, durationMs = 60_000, sliderProgress = 0f, isUserSeeking = false,
                    onSeekProgressChange = {}, onSeekProgressFinish = {}, isFullscreen = true, modifier = Modifier.align(Alignment.BottomCenter),
                    actionRow = {
                        VideoPlayerActionRow(currentSpeed = 1.5f, isPipSupported = true, qualityLabel = "1080p", captionsOn = true, sleepLabel = null,
                            enhanceLabel = "Off", rotationDegrees = 0,
                            onQualityClick = { clicks += "quality" }, onAudioTrackClick = { clicks += "audio" }, onCaptionsToggle = { clicks += "cc" },
                            onSubtitleClick = { clicks += "subs" }, onSpeedClick = { clicks += "speed" }, onSpeedLongClick = {},
                            onAspectRatioClick = { clicks += "aspect" }, onPipClick = { clicks += "pip" }, onInfoClick = { clicks += "info" },
                            onRotateClick = { clicks += "rotate" }, onRotateReset = {}, onLockClick = { clicks += "lock" },
                            onSleepTimerClick = { clicks += "sleep" }, onEnhanceClick = { clicks += "a4k" }, onOpenInClick = { clicks += "open" })
                    })
            }
        }
    }

    /**
     * r44 N14 (owner: "too many buttons under the seek bar; AnymeX and Zangetsu organise them"): PiP and lock sit level
     * with the title; the row under the seek bar keeps subtitles (r50 items 7/8: one button, moved down), quality, audio,
     * speed, aspect and one More button holding details, rotate, sleep, Anime4K and Open in. No CC button (r50 item 8).
     */
    @Test fun fullScreenTopToolsShortRowAndMore() {
        val clicks = mutableListOf<String>()
        fullScreen(clicks)
        rule.waitForIdle()
        assertTrue(has("video_player_back_btn")); assertTrue(has("video_player_title"))
        val seek = rule.onNodeWithTag("video_seekbar", true).getUnclippedBoundsInRoot()
        val title = rule.onNodeWithTag("video_player_title", true).getUnclippedBoundsInRoot()
        assertFalse("r50 item 8: no second CC button", has("video_cc_btn"))
        for (t in listOf("video_pip_btn", "video_screen_lock_btn")) {
            assertEquals("$t once, at the top", 1, rule.onAllNodesWithTag(t, true).fetchSemanticsNodes().size)
            val b = rule.onNodeWithTag(t, true).getUnclippedBoundsInRoot()
            assertTrue("$t level with the title ($b vs $title)", b.top < title.bottom && b.bottom > title.top && b.left > title.right)
        }
        val row = listOf("video_subtitle_btn", "video_quality_btn", "video_audio_track_btn", "video_speed_btn", "video_aspect_ratio_btn", "video_more_btn")
        for (t in row) {
            assertEquals("$t once, in the row", 1, rule.onAllNodesWithTag(t, true).fetchSemanticsNodes().size)
            val b = rule.onNodeWithTag(t, true).getUnclippedBoundsInRoot()
            assertTrue("$t sits under the seek bar ($b vs $seek)", b.top >= seek.bottom)
            assertTrue("$t compact: ${b.right - b.left} x ${b.bottom - b.top}", (b.right - b.left) <= 48.5.dp && (b.bottom - b.top) <= 48.5.dp) // r52 A11Y-PLAYER-1 + r55 item 21: 48 x 48 dp touch slot
        }
        for (t in listOf("video_info_btn", "video_rotate_btn", "video_sleep_timer_btn", "video_anime4k_btn", "video_open_in_btn"))
            assertFalse("$t is in More, not on screen", has(t))
        val r = rule.onNodeWithTag("video_action_row", true).getUnclippedBoundsInRoot()
        assertTrue("one slim row (${r.bottom - r.top})", (r.bottom - r.top) <= 49.dp)
        for (t in listOf("video_pip_btn", "video_screen_lock_btn", "video_subtitle_btn", "video_quality_btn", "video_audio_track_btn", "video_speed_btn", "video_aspect_ratio_btn"))
            rule.onNodeWithTag(t, true).performClick()
        // r50 item 8: a long press on Subtitles turns captions on / off.
        rule.onNodeWithTag("video_subtitle_btn", true).performTouchInput { longClick() }; rule.waitForIdle()
        for (m in listOf("video_info_btn_menu", "video_rotate_btn_menu", "video_sleep_timer_menu", "video_anime4k_menu", "video_open_in_menu")) {
            rule.onNodeWithTag("video_more_btn", true).performClick(); rule.waitForIdle()
            assertTrue("More menu open", has("video_more_menu"))
            rule.onNodeWithTag(m, true).performClick(); rule.waitForIdle()
        }
        assertEquals(listOf("pip", "lock", "subs", "quality", "audio", "speed", "aspect", "cc", "info", "rotate", "sleep", "a4k", "open"), clicks)
    }

    /** r44 N14: a narrow portrait screen has no room next to the title; subtitles, PiP and lock stay in the row. */
    @Config(sdk = [36], qualifiers = "w411dp-h891dp-port-xxhdpi")
    @Test fun portraitKeepsTopToolsInTheRow() {
        fullScreen(mutableListOf())
        rule.waitForIdle()
        assertFalse(has("video_top_tools"))
        val seek = rule.onNodeWithTag("video_seekbar", true).getUnclippedBoundsInRoot()
        assertFalse("r50 item 8: no second CC button", has("video_cc_btn"))
        for (t in listOf("video_subtitle_btn", "video_pip_btn", "video_screen_lock_btn", "video_more_btn")) {
            assertEquals("$t once", 1, rule.onAllNodesWithTag(t, true).fetchSemanticsNodes().size)
            assertTrue("$t in the row", rule.onNodeWithTag(t, true).getUnclippedBoundsInRoot().top >= seek.bottom)
        }
    }

    @Test fun dockedPlayerKeepsItsTopBarAndMore() {
        rule.setContent {
            MTPlayerTheme {
                Column {
                    VideoPlayerTopBar(video = video, currentSpeed = 1f, isPipSupported = true, onBackClick = {}, onAudioTrackClick = {},
                        onSubtitleClick = {}, onSpeedClick = {}, onAspectRatioClick = {}, onPipClick = {}, onInfoClick = {}, onLockClick = {},
                        compact = true, actionsBelow = true)
                }
            }
        }
        rule.waitForIdle()
        assertTrue("docked: More stays (the box is small)", has("video_more_btn"))
    }
}
