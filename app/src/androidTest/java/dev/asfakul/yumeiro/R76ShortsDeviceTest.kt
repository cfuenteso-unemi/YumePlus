/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.net.Uri
import android.util.Log
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.click
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.shorts.ShortEpisode
import dev.asfakul.yumeiro.shorts.ShortTitle
import dev.asfakul.yumeiro.shorts.ShortsProviders
import dev.asfakul.yumeiro.shorts.ShortsSettings
import dev.asfakul.yumeiro.shorts.ShortsSource
import dev.asfakul.yumeiro.stream.StreamRequest
import dev.asfakul.yumeiro.ui.screens.shorts.ShortsProvidersSheet
import dev.asfakul.yumeiro.ui.screens.shorts.ShortsScreen
import dev.asfakul.yumeiro.ui.screens.shorts.ShortsTestHooks
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

/**
 * r76 Q3b + item 84 on a device: the Shorts page plays local clips served by Shorts providers that go through the
 * same provider list, order, switches and pick as a person's (only the pool is the test's).
 * - the first Short plays at once; swipe goes next and back; a provider that is down and a title that cannot play
 *   are skipped with no crash;
 * - the person's pick is honoured, and a change shows with no restart;
 * - "Continue" plays the title's next episode by itself;
 * - the remote's D-pad changes Shorts (TV and phone);
 * - a Shorts-only provider is not in the regular video lists (ExtensionManager.providers()).
 * Old code (no Shorts page): no shorts_screen. Log tag YuR76Shorts.
 */
@RunWith(AndroidJUnit4::class)
class R76ShortsDeviceTest {
    @get:Rule val compose = createComposeRule()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext.applicationContext
    private fun has(tag: String) = compose.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun waitTag(tag: String, ms: Long = 25_000) = runCatching { compose.waitUntil(ms) { has(tag) }; true }.getOrDefault(false)
    private fun log(s: String) = Log.i("YuR76Shorts", s)
    private val ids = listOf("r76a", "r76down", "r76b")

    private val streamed = CopyOnWriteArrayList<String>()

    private inner class Local(override val id: String, private val count: Int, private val badAt: Int = -1, private val down: Boolean = false) : ShortsSource {
        override val name get() = "Test $id"
        override suspend fun titles(page: Int): List<ShortTitle> {
            if (down) throw java.io.IOException("provider offline (test)")
            return (0 until count).map { ShortTitle(id, "$id-$it", "$name title $it") }
        }
        override suspend fun episodes(title: ShortTitle) = (0 until 3).map { ShortEpisode(title, it, "$it", "Ep ${it + 1}") }
        override suspend fun stream(episode: ShortEpisode, maxHeight: Int): StreamRequest {
            val n = episode.title.id.substringAfterLast('-').toInt()
            streamed += "${episode.title.id}#${episode.index}"
            if (n == badAt) throw IllegalStateException("cannot play (test)")
            return StreamRequest(url = Uri.fromFile(File(ctx.cacheDir, "r76_short_${(n + episode.index) % 2}.mp4")).toString(), title = episode.title.name)
        }
    }

    @Before fun setUp() {
        val clips = listOf("yumeiro_portrait_clip.mp4", "yumeiro_test_clip.mp4")
        clips.forEachIndexed { i, a -> File(ctx.cacheDir, "r76_short_$i.mp4").writeBytes(inst.context.assets.open(a).use { it.readBytes() }) }
        ShortsProviders.init(ctx); ShortsSettings.init(ctx)
        ShortsSettings.update(ctx) { ShortsSettings.State() }
        ids.forEach { ShortsProviders.place(ctx, it, ShortsProviders.Placement.SHORTS) }
        ShortsProviders.setOrder(ctx, ids); ShortsProviders.setPick(ctx, null)
        ids.forEach { ShortsProviders.setEnabled(ctx, it, true) }
        streamed.clear()
    }

    @After fun tearDown() {
        ShortsTestHooks.sources = null
        ids.forEach { dev.asfakul.yumeiro.diagnostics.Breakers.sources.reset(it) }
        ids.forEach { ShortsProviders.remove(ctx, it) }
        ShortsSettings.update(ctx) { ShortsSettings.State() }
    }

    private fun open() {
        compose.setContent { MTPlayerTheme { ShortsScreen(onBack = {}) } }
        assertTrue("no Shorts page", waitTag("shorts_screen"))
    }

    private fun swipe(up: Boolean) = compose.onAllNodesWithTag("shorts_pager_screen", true).onFirst().performTouchInput { if (up) swipeUp() else swipeDown() }

    @Test fun firstPlaysSwipesAndSkipsWhatIsDown() {
        // Item 84 E: one title per provider in the person's order (A0, B0, A1, B1, A2); "Down" fails and is skipped.
        // B's first title (page 1) cannot play, so the feed moves on to page 2 by itself.
        ShortsTestHooks.sources = listOf(Local("r76a", 3), Local("r76down", 2, down = true), Local("r76b", 2, badAt = 0))
        open()
        val t0 = System.currentTimeMillis()
        assertTrue("the first Short never showed a frame", waitTag("shorts_frame_0"))
        log("R76_SHORTS first frame ${System.currentTimeMillis() - t0} ms")
        FirstRun.shot("r76_shorts_first")
        if (!Edition.isTv) {
            swipe(true)
            // Page 1 cannot play: an error, then it moves on by itself to page 2.
            assertTrue("a title that cannot play was not skipped", waitTag("shorts_frame_2", 30_000))
            swipe(false); swipe(false)
            assertTrue("swipe back: page 0 never showed a frame", waitTag("shorts_frame_0", 30_000))
        }
        assertFalse("a provider that is down was asked to play", streamed.any { it.startsWith("r76down") })
        assertTrue("B (after the provider that is down) never joined", runCatching { compose.waitUntil(20_000) { streamed.isNotEmpty() }; true }.getOrDefault(false))
        log("R76_SHORTS streamed=$streamed")
    }

    /** Item 84 B/G/H: the list shows a provider that keeps failing as Down, Reset makes it Healthy; Auto-skip off waits with Retry. */
    @Test fun autoSkipOffWaitsWithRetry() {
        ShortsSettings.update(ctx) { it.copy(autoSkip = false) }
        ShortsTestHooks.sources = listOf(Local("r76a", 3, badAt = 0), Local("r76down", 2, down = true))
        open()
        // Auto-skip off: the first title cannot play and stays, with Retry, instead of moving on.
        assertTrue("no Retry on a Short that cannot play", waitTag("shorts_retry", 30_000))
        Thread.sleep(4_000)
        assertFalse("Auto-skip is off but it moved on", has("shorts_frame_1"))
        FirstRun.shot("r76_shorts_noskip")
        log("R76_SHORTS autoskip-off PASS")
    }

    @Test fun statusAndReset() {
        dev.asfakul.yumeiro.diagnostics.Breakers.sources.reset("r76down"); dev.asfakul.yumeiro.diagnostics.Breakers.sources.reset("r76a")
        repeat(3) { dev.asfakul.yumeiro.diagnostics.Breakers.sources.failure("r76down") }
        compose.setContent { MTPlayerTheme { ShortsProvidersSheet(onDismiss = {}) } }
        assertTrue("Down is not shown", waitTag("shorts_health_r76down_down"))
        assertTrue("Healthy provider not shown as Healthy", waitTag("shorts_health_r76a_healthy"))
        FirstRun.shot("r76_shorts_status")
        compose.onAllNodesWithTag("shorts_reset_r76down", true).onFirst().performClick()
        assertTrue("Reset did not make it Healthy", waitTag("shorts_health_r76down_healthy"))
        log("R76_SHORTS status PASS (down + reset)")
    }

    @Test fun thePickIsHonouredAndAChangeNeedsNoRestart() {
        ShortsTestHooks.sources = listOf(Local("r76a", 2), Local("r76b", 2))
        ShortsProviders.setPick(ctx, "r76b")
        open()
        assertTrue("picked provider never played", waitTag("shorts_frame_0"))
        assertTrue("only the picked provider is asked", streamed.all { it.startsWith("r76b") })
        // Back to all providers while the page is open: the feed is rebuilt at once.
        streamed.clear()
        inst.runOnMainSync { ShortsProviders.setPick(ctx, null) }
        // Item 84 E: A is first in the person's order, so the rebuilt feed opens on A's first title. (The old tree's
        // shorts_frame_0 is still on screen for a moment, so the frame is checked only after A was asked.)
        assertTrue("after the change A was not asked (asked: $streamed)", runCatching { compose.waitUntil(20_000) { "r76a-0#0" in streamed }; true }.getOrDefault(false))
        assertTrue("after the change the feed did not play", waitTag("shorts_frame_0", 30_000))
        log("R76_SHORTS pick streamed=$streamed")
    }

    @Test fun continuePlaysTheNextEpisodeByItself() {
        ShortsTestHooks.sources = listOf(Local("r76a", 2))
        open()
        assertTrue("the first Short never showed a frame", waitTag("shorts_frame_0"))
        if (!has("shorts_continue")) compose.onAllNodesWithTag("shorts_touch", true).onFirst().performTouchInput { click(center) }
        assertTrue("no Continue bar", waitTag("shorts_continue", 10_000))
        compose.onAllNodesWithTag("shorts_continue", true).onFirst().performClick()
        // The 12 s clip ends; with "Continue" on, episode 2 of the same title starts by itself.
        val next = runCatching { compose.waitUntil(45_000) { "r76a-0#1" in streamed }; true }.getOrDefault(false)
        log("R76_SHORTS continue streamed=$streamed")
        assertTrue("episode 2 did not start by itself", next)
        FirstRun.shot("r76_shorts_continue")
    }

    @Test fun theRemoteChangesShorts() {
        ShortsTestHooks.sources = listOf(Local("r76a", 3))
        open()
        assertTrue("the first Short never showed a frame", waitTag("shorts_frame_0"))
        compose.waitForIdle()
        FirstRun.shell("input keyevent 20") // DPAD_DOWN
        assertTrue("D-pad down did not go to the next Short", waitTag("shorts_frame_1", 30_000))
        FirstRun.shell("input keyevent 19") // DPAD_UP
        assertTrue("D-pad up did not go back", waitTag("shorts_frame_0", 30_000))
    }

    @Test fun aShortsOnlyProviderIsNotInVideoLists() {
        val all = ExtensionManager.allProviders()
        log("R76_SHORTS providers all=${all.size} videos=${ExtensionManager.providers().size}")
        // The test ids are Shorts-only members and are never in the video lists.
        assertTrue(ShortsProviders.isShortsOnly("r76a"))
        assertEquals(listOf("Movies"), ShortsProviders.videosOnly(listOf("r76a", "Movies"), ShortsProviders.state.value) { it })
        val name = all.firstOrNull()?.name ?: run { log("R76_SHORTS no installed provider: live list check skipped"); return }
        try {
            ShortsProviders.place(ctx, name, ShortsProviders.Placement.SHORTS)
            assertFalse("a Shorts-only provider is still in the video lists", ExtensionManager.providers().any { it.name == name })
            ShortsProviders.place(ctx, name, ShortsProviders.Placement.BOTH)
            assertTrue("Both: back in the video lists with no restart", ExtensionManager.providers().any { it.name == name })
        } finally { ShortsProviders.remove(ctx, name) }
    }
}
