/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.player.PlayerSettings
import dev.asfakul.yumeiro.stream.IncomingMedia
import dev.asfakul.yumeiro.stream.StreamRequest
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r53 item 24: the subtitle translation (regular player) has its own "Search subtitles online": it opens the subtitle
 * search for this video and, when that closes, the translation comes back (a file picked there is its source).
 */
@RunWith(AndroidJUnit4::class)
class R53Item24DeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = inst.targetContext
    private lateinit var server: MockWebServer

    @Before fun setUp() {
        val clip = inst.context.assets.open("yumeiro_skip_2950.mp4").use { it.readBytes() }
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.url.encodedPath != "/v.mp4") return MockResponse.Builder().code(404).build()
                val range = request.headers["Range"]
                val start = range?.removePrefix("bytes=")?.substringBefore('-')?.toLongOrNull() ?: 0L
                if (start >= clip.size) return MockResponse.Builder().code(416).addHeader("Content-Range", "bytes */${clip.size}").build()
                val end = (range?.substringAfter('-', "")?.toLongOrNull() ?: (clip.size - 1L)).coerceAtMost(clip.size - 1L)
                return MockResponse.Builder().code(if (range != null) 206 else 200)
                    .addHeader("Content-Type", "video/mp4").addHeader("Accept-Ranges", "bytes")
                    .apply { if (range != null) addHeader("Content-Range", "bytes $start-$end/${clip.size}") }
                    .body(Buffer().write(clip, start.toInt(), (end - start + 1).toInt())).build()
            }
        }
        server.start()
        dev.asfakul.yumeiro.profiles.Profiles.init(ctx)
        PlayerSettings.init(ctx)
        rule.runOnUiThread { PlaybackSession.releaseNow() }
        FirstRun.toTabs(rule)
        PlaybackDiagnostics.reset("")
    }

    @After fun tearDown() {
        runCatching { rule.runOnUiThread { PlaybackSession.releaseNow() } }
        runCatching { server.close() }
    }

    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun wait(what: String, ms: Long = 20_000, cond: () -> Boolean) {
        val ok = runCatching { rule.waitUntil(ms) { cond() }; true }.getOrDefault(false)
        if (!ok) FirstRun.shot("r53_item24_fail")
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", ok)
    }
    private fun tap(tag: String) {
        wait("tap $tag") { has(tag) }
        rule.onAllNodesWithTag(tag, true)[0].also { n -> runCatching { n.performScrollTo() } }.performClick()
        rule.waitForIdle()
    }
    private fun showControls(tag: String) {
        repeat(5) {
            if (has(tag)) return
            if (!has("video_more_btn")) runCatching { rule.onAllNodesWithTag("video_player_root", true)[0].performClick() }
            if (runCatching { rule.waitUntil(3_000) { has(tag) }; true }.getOrDefault(false)) return
        }
    }

    @Test fun translationSearchesSubtitlesOnlineAndComesBack() {
        val url = "http://${server.hostName}:${server.port}/v.mp4"
        rule.runOnUiThread { IncomingMedia.open(ctx, StreamRequest(url = url, title = "Solo Leveling S01E03", subtitles = emptyList()), id = "7053024") }
        wait("first frame", 60_000) { PlaybackDiagnostics.state.value.firstFrame }
        showControls("video_subtitle_btn")
        tap("video_subtitle_btn")
        tap("translate_subtitle_btn")
        wait("translation dialog") { has("player_translate_dialog") }
        FirstRun.shot("r53_item24_translate")
        tap("subtitle_translate_search")
        wait("subtitle search opens from the translation") { has("subtitle_query") && !has("player_translate_dialog") }
        FirstRun.shot("r53_item24_search")
        // r54 (TV34/TV24 49997987064): on TV the first Back only takes focus off the focused search box (Compose's
        // text field does this when no keyboard shows), the second closes the search, as a remote user presses it.
        // It stops as soon as the search is gone, so it never presses past the translation.
        var backs = 0
        while (has("subtitle_query") && backs < 3) {
            Espresso.pressBack(); backs++
            runCatching { rule.waitUntil(4_000) { !has("subtitle_query") } }
        }
        android.util.Log.i("YuR53Item24", "search closed after $backs Back press(es)")
        wait("translation comes back after the search") { has("player_translate_dialog") && !has("subtitle_query") }
    }
}
