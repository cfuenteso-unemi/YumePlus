/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.data.model.AudioTrack
import dev.asfakul.yumeiro.data.model.VideoItem
import dev.asfakul.yumeiro.online.OnlineHistory
import dev.asfakul.yumeiro.security.Privacy
import dev.asfakul.yumeiro.ui.screens.online.DeviceHistory
import dev.asfakul.yumeiro.ui.screens.online.HistoryPage
import dev.asfakul.yumeiro.ui.screens.online.MusicHistoryData
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Q3 (r52): the History page's "On this phone" and "Music" tabs. Without phone videos or songs there are no tabs;
 * with them, each tab lists them and a tap plays the one tapped (songs with the rest as the queue).
 * Log tag YuQ3: Q3_RESULT_B PASS. Shots q3_b_device, q3_b_music.
 */
@RunWith(AndroidJUnit4::class)
class Q3HistoryTabsDeviceTest {
    @get:Rule val compose = createComposeRule()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val now = System.currentTimeMillis()
    private val videos = listOf(
        VideoItem("v1", "Q3 Phone Clip", 60_000, "content://q3/v1", playbackPositionMs = 20_000, lastWatchedTimestamp = now - 60_000),
        VideoItem("v2", "Q3 Holiday", 120_000, "content://q3/v2", playbackPositionMs = 10_000, lastWatchedTimestamp = now - 3_600_000),
    )
    private val songs = listOf(
        AudioTrack("t1", "Q3 Song One", "Artist", "Album", 180_000, "content://q3/t1"),
        AudioTrack("t2", "Q3 Song Two", "Artist", "Album", 200_000, "content://q3/t2"),
    )

    @Before fun setUp() { Privacy.setIncognito(ctx, false); OnlineHistory.seedForTests(ctx, emptyList()) }
    @After fun tearDown() { OnlineHistory.clear(ctx); OnlineHistory.flush() }

    private fun has(tag: String) = runCatching { compose.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun textShown(s: String) = runCatching { compose.onAllNodesWithText(s, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun waitFor(what: String, ms: Long = 8_000, ok: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + ms
        while (SystemClock.uptimeMillis() < end) { compose.waitForIdle(); if (ok()) return; SystemClock.sleep(100) }
        throw AssertionError("timed out: $what")
    }

    @Test fun b_phoneAndMusicTabs() {
        var played: String? = null
        var queue: List<String> = emptyList()
        compose.setContent {
            FirstRun.AppBackground {
                Box(Modifier.fillMaxSize()) {
                    HistoryPage(
                        onBack = {}, onOpenTitle = {},
                        device = DeviceHistory(videos, onPlay = { played = it.id }),
                        music = MusicHistoryData(songs, onPlay = { t, q -> played = t.id; queue = q.map { it.id } }),
                    )
                }
            }
        }
        waitFor("tabs") { has("history_tab_1") && has("history_tab_2") }
        compose.onNodeWithTag("history_tab_1", true).performClick()
        waitFor("phone videos") { has("history_device_list") && textShown("Q3 Phone Clip") && textShown("Q3 Holiday") }
        SystemClock.sleep(400); compose.waitForIdle(); FirstRun.shot("q3_b_device")
        compose.onNodeWithTag("video_row_v1", true).performClick(); compose.waitForIdle()
        assertEquals("v1", played)
        compose.onNodeWithTag("history_tab_2", true).performClick()
        waitFor("songs") { has("history_music_list") && textShown("Q3 Song Two") }
        SystemClock.sleep(400); compose.waitForIdle(); FirstRun.shot("q3_b_music")
        compose.onNodeWithTag("history_track_t2", true).performClick(); compose.waitForIdle()
        assertEquals("t2", played); assertEquals(listOf("t1", "t2"), queue)
        compose.onNodeWithTag("history_tab_0", true).performClick()
        waitFor("streams again") { !has("history_music_list") }
        Log.i("YuQ3", "Q3_RESULT_B PASS")
    }
}
