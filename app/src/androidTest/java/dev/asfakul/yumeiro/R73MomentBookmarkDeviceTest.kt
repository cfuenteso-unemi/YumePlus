/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import androidx.compose.ui.semantics.getOrNull
import android.util.Log
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.newTvSeriesLoadResponse
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.Qualities
import com.lagradost.cloudstream3.utils.newExtractorLink
import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.OnlineSession
import dev.asfakul.yumeiro.online.OtherSources
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.player.PlayerSettings
import dev.asfakul.yumeiro.sources.SourceHub
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

/**
 * r73 item 54 (StreamLah #44): bookmarks of moments say which episode they are in.
 *  a. S01E05 of a local series plays; at 0:20 "Bookmark this moment" in the player's More menu saves it;
 *  b. the title page lists it as "S01E05 - 0:20 - <date>";
 *  c. a tap on it plays S01E05 from 0:20;
 *  d. its remove button takes it off the page.
 * Log tag R73BM: R73BM_RESULT <part> PASS, RESULT PASS.
 */
@RunWith(AndroidJUnit4::class)
class R73MomentBookmarkDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private fun log(s: String) = Log.i("R73BM", s)
    private lateinit var clip: ByteArray
    private lateinit var server: ServerSocket
    @Volatile private var running = true
    private var hubWasOn = true
    private var fullWas = false

    private class Series(base: String) : MainAPI() {
        override var name = "YuR73 Moments"
        override var mainUrl = base
        override val supportedTypes = setOf(TvType.TvSeries)
        override suspend fun load(url: String): LoadResponse =
            newTvSeriesLoadResponse("R73 Moments Show", url, TvType.TvSeries, (1..6).map { n -> newEpisode("$mainUrl/v/e$n") { season = 1; episode = n; name = "Chapter $n" } })
        override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit): Boolean {
            callback(newExtractorLink("Main", "Main", "$data/clip.mp4") { quality = Qualities.P720.value })
            return true
        }
    }

    @Before fun setUp() {
        FirstRun.grant()
        clip = inst.context.assets.open("seek_plain60.mp4").use { it.readBytes() }
        server = ServerSocket(0)
        thread(isDaemon = true, name = "r73-moments-server") {
            while (running) { val s = runCatching { server.accept() }.getOrNull() ?: break; thread(isDaemon = true) { serve(s) } }
        }
        rule.runOnUiThread { PlaybackSession.releaseNow() }
        OtherSources.init(ctx); OtherSources.setMode(ctx, OtherSources.Mode.OFF)
        hubWasOn = dev.asfakul.yumeiro.sources.hub.YumeiroHub.enabled.value
        if (hubWasOn) dev.asfakul.yumeiro.sources.hub.YumeiroHub.setEnabled(ctx, false)
        fullWas = PlayerSettings.startFullscreen.value
        PlayerSettings.setStartFullscreen(ctx, true)
        clearMoments()
        FirstRun.toTabs(rule)
        FirstRun.dismissPrompts(rule)
        PlaybackDiagnostics.reset("")
    }

    @After fun tearDown() {
        running = false
        runCatching { rule.runOnUiThread { OnlineSession.end(); PlaybackSession.releaseNow() } }
        SourceHub.remove(BRIDGE)
        PlayerSettings.setStartFullscreen(ctx, fullWas)
        if (dev.asfakul.yumeiro.sources.hub.YumeiroHub.enabled.value != hubWasOn) dev.asfakul.yumeiro.sources.hub.YumeiroHub.setEnabled(ctx, hubWasOn)
        OtherSources.setMode(ctx, OtherSources.defaultMode(DeviceClass.lowEnd))
        clearMoments()
        runCatching { server.close() }
    }

    /** The moments list is emptied through the app's own store when it exists (it does not before item 54). */
    private fun clearMoments() = runCatching {
        val c = Class.forName("dev.asfakul.yumeiro.online.MomentBookmarks")
        c.getDeclaredMethod("clearForTest", android.content.Context::class.java).apply { isAccessible = true }.invoke(c.getField("INSTANCE").get(null), ctx)
    }

    private fun serve(s: Socket) = runCatching {
        s.use {
            val reader = s.getInputStream().bufferedReader()
            val lines = generateSequence { reader.readLine() }.takeWhile { it.isNotEmpty() }.toList()
            if (lines.firstOrNull()?.startsWith("GET") != true) return@use
            val range = lines.firstOrNull { it.startsWith("Range:", true) }?.substringAfter("=")?.substringBefore("-")?.trim()?.toLongOrNull()
            val from = (range ?: 0L).toInt().coerceIn(0, clip.size)
            val head = buildString {
                append("HTTP/1.1 ${if (range != null) "206 Partial Content" else "200 OK"}\r\nContent-Type: video/mp4\r\nAccept-Ranges: bytes\r\n")
                append("Content-Length: ${clip.size - from}\r\n")
                if (range != null) append("Content-Range: bytes $from-${clip.size - 1}/${clip.size}\r\n")
                append("Connection: close\r\n\r\n")
            }
            val out = s.getOutputStream(); out.write(head.toByteArray()); out.write(clip, from, clip.size - from); out.flush()
        }
    }

    private fun has(t: String) = runCatching { rule.onAllNodesWithTag(t, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun textOf(t: String) = runCatching { rule.onAllNodesWithTag(t, true).fetchSemanticsNodes()[0].config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }.orEmpty() }.getOrDefault("")
    private fun settle(ms: Long = 600) { Thread.sleep(ms); runCatching { rule.waitForIdle() } }
    private fun wait(what: String, ms: Long, cond: () -> Boolean) {
        val end = android.os.SystemClock.uptimeMillis() + ms
        var ok = false
        while (android.os.SystemClock.uptimeMillis() < end) {
            if (runCatching { cond() }.getOrDefault(false)) { ok = true; break }
            runCatching { rule.waitForIdle() }; Thread.sleep(400)
        }
        if (!ok) FirstRun.shot("r73bm_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after $ms ms) · phase=${OnlineSession.state.value?.phase} playback=${PlaybackDiagnostics.state.value} · ${FirstRun.onScreen(rule)}", ok)
    }
    private fun tap(tag: String) {
        val n = rule.onAllNodesWithTag(tag, true)[0]
        // The More menu scrolls; on pixel_3a (run 51580712199) its last row sat below the menu's view and a tap missed it.
        runCatching { n.performScrollTo() }
        if (Edition.isTv) n.performSemanticsAction(SemanticsActions.OnClick) else n.performClick()
        settle(500)
    }
    private fun position(): Long { var p = 0L; rule.runOnUiThread { p = PlaybackSession.playerForTest?.currentPosition ?: 0L }; return p }
    private fun showControls() {
        repeat(5) {
            if (has("video_more_btn")) return
            if (Edition.isTv) inst.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_DPAD_CENTER)
            else runCatching { rule.onAllNodesWithTag("video_player_root", true)[0].performClick() }
            settle(900)
        }
    }
    private fun closePlayer() {
        repeat(4) {
            if (!has("video_player_root") && !has("floating_close")) return
            if (has("floating_close")) runCatching { rule.onAllNodesWithTag("floating_close", true)[0].performClick() }
            else rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
            settle(1_000)
        }
        wait("player closed", 10_000) { !has("video_player_root") && !has("floating_close") }
    }

    private fun detail(): OnlineDetail {
        val base = "http://127.0.0.1:${server.localPort}"
        val api = Series(base)
        SourceHub.publishVideo(BRIDGE, SourceHub.Ecosystem.CLOUDSTREAM, listOf(api))
        OnlineRepository.clearCaches()
        return runBlocking { OnlineRepository.load(api, "$base/title/r73m") }
    }

    @Test fun momentBookmarksNameTheEpisode() {
        val d = detail()
        val v = d.versions.first()
        val eps = OnlineSession.episodesOf(d, v)
        val e5 = eps.indexOfFirst { it.season == 1 && it.episode == 5 }
        assertTrue("S01E05 in the list", e5 >= 0)

        // a. play S01E05, go to 0:20, bookmark from the player's More menu
        rule.runOnUiThread { OnlineSession.play(ctx, d, v, e5, resumeMs = 0L) }
        wait("first frame", 60_000) { PlaybackDiagnostics.state.value.firstFrame }
        rule.runOnUiThread { PlaybackSession.playerForTest?.seekTo(20_000L) }
        wait("at 0:20", 20_000) { position() >= 19_500 }
        rule.runOnUiThread { PlaybackSession.playerForTest?.pause() }
        settle(800)
        showControls()
        wait("More in the player", 10_000) { has("video_more_btn") }
        tap("video_more_btn")
        wait("Bookmark this moment in More", 8_000) { has("video_bookmark_menu") }
        tap("video_bookmark_menu")
        wait("the moment saved", 5_000) { dev.asfakul.yumeiro.online.MomentBookmarks.items.value.isNotEmpty() }
        log("R73BM_RESULT a PASS at ${position()}")

        // b. the title page lists it with its episode
        closePlayer()
        rule.runOnUiThread { OnlineSession.end(); PlaybackSession.releaseNow() }
        wait("app open", 30_000) { com.lagradost.cloudstream3.utils.AppContextUtils.opener != null }
        rule.runOnUiThread { com.lagradost.cloudstream3.utils.AppContextUtils.opener?.invoke(d.url, d.api, "") }
        wait("title page", 30_000) { has("online_detail_list") }
        runCatching { rule.onAllNodesWithTag("online_detail_list", true)[0].performScrollToNode(hasTestTag("moment_line_0")) }
        settle(600)
        // The list loads after the page (pixel_3a api33, run 51573162034): scroll again until it is there.
        wait("the bookmark on the title page", 20_000) {
            // A lazy list only finds composed rows; on the small screen the section is below them, so go by its key.
            has("moment_line_0") || run { runCatching { rule.onAllNodesWithTag("online_detail_list", true)[0].performScrollToKey("moments") }; settle(300); has("moment_line_0") }
        }
        val line = textOf("moment_line_0")
        log("line: $line")
        assertTrue("S01E05 - 0:2x - <date>: '$line'", Regex("""^S01E05 - 0:(19|2\d) - \d{1,2} \S+ \d{4}$""").matches(line))
        log("R73BM_RESULT b PASS '$line'")

        // c. a tap plays S01E05 from there
        PlaybackDiagnostics.reset("")
        tap("moment_row_0")
        wait("playing from the bookmark", 60_000) { PlaybackDiagnostics.state.value.firstFrame && OnlineSession.state.value?.api == d.api }
        val s = OnlineSession.state.value!!
        assertEquals("the bookmarked episode", eps[e5].data, s.episodes.getOrNull(s.index)?.data)
        wait("at the bookmarked time", 20_000) { position() >= 18_500 }
        log("R73BM_RESULT c PASS at ${position()}")

        // d. remove
        closePlayer()
        rule.runOnUiThread { OnlineSession.end(); PlaybackSession.releaseNow() }
        wait("title page again", 20_000) { has("online_detail_list") }
        runCatching { rule.onAllNodesWithTag("online_detail_list", true)[0].performScrollToNode(hasTestTag("moment_delete_0")) }
        settle(600)
        tap("moment_delete_0")
        wait("the bookmark removed", 10_000) { !has("moment_line_0") }
        log("R73BM_RESULT d PASS")
        log("RESULT PASS")
    }

    private companion object { const val BRIDGE = "yu-r73-moments" }
}
