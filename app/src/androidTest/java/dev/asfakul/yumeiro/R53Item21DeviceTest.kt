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
 * r55 item 21 (modern player): every control is its own glass circle (no tray behind a group), the title is a pill with
 * the media badges under it, the seek row reads elapsed | bar | -remaining and the times move while playing, every
 * action is reachable (touch), the D-pad walks Play -> top row and Play -> seek bar -> action row (TV), Screenshot saves.
 *
 * r53 item 21: the centre player controls are round translucent glass buttons: previous / next (and rewind / forward when on) 52 dp
 * circles, play / pause an 80 dp circle (D53-11).
 */
@RunWith(AndroidJUnit4::class)
class R53Item21DeviceTest {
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
        // The "Screenshot saved" pill outlives its test; clear it so the next test's screenshots show the seek row.
        repeat(3) { dev.asfakul.yumeiro.ui.components.AppMessages.current.value?.let { m -> runCatching { rule.runOnUiThread { dev.asfakul.yumeiro.ui.components.AppMessages.dismiss(m.id) } } } }
        runCatching { rule.runOnUiThread { PlaybackSession.releaseNow() } }
        runCatching { server.close() }
    }

    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun wait(what: String, ms: Long = 20_000, cond: () -> Boolean) {
        val ok = runCatching { rule.waitUntil(ms) { cond() }; true }.getOrDefault(false)
        if (!ok) FirstRun.shot("r53_item21_fail")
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

    private fun sizeDp(tag: String): Pair<Float, Float> {
        val b = rule.onAllNodesWithTag(tag, true)[0].fetchSemanticsNode().boundsInRoot
        val d = ctx.resources.displayMetrics.density
        return b.width / d to b.height / d
    }

    @Test fun centreControlsAreRoundGlass() {
        val url = "http://${server.hostName}:${server.port}/v.mp4"
        rule.runOnUiThread { IncomingMedia.open(ctx, StreamRequest(url = url, title = "Round controls", subtitles = emptyList()), id = "7053021") }
        wait("first frame", 60_000) { PlaybackDiagnostics.state.value.firstFrame }
        rule.runOnUiThread { PlaybackSession.playerForTest?.pause() }
        showControls("video_previous_btn_tile")
        wait("centre controls") { has("video_previous_btn_tile") && has("video_play_pause_btn") }
        FirstRun.shot("r53_item21_controls")
        for (tag in listOf("video_previous_btn_tile", "video_next_btn_tile")) {
            val (w, h) = sizeDp(tag)
            assertTrue("$tag is a 52 dp circle tile, x1.2 on TV (was ${w}x$h dp)", kotlin.math.abs(w - 52f * k) < 1.5f && kotlin.math.abs(h - 52f * k) < 1.5f)
        }
        val (pw, ph) = sizeDp("video_play_pause_btn")
        assertTrue("play / pause is an 80 dp circle (was ${pw}x$ph dp)", kotlin.math.abs(pw - 80f) < 1.5f && kotlin.math.abs(ph - 80f) < 1.5f)
    }

    private val tv get() = Edition.isTv
    private val k get() = if (tv) 1.2f else 1f

    private fun openPaused(title: String) {
        val url = "http://${server.hostName}:${server.port}/v.mp4"
        rule.runOnUiThread { IncomingMedia.open(ctx, StreamRequest(url = url, title = title, subtitles = emptyList()), id = "7055021") }
        wait("first frame", 60_000) { PlaybackDiagnostics.state.value.firstFrame }
        rule.runOnUiThread { PlaybackSession.playerForTest?.pause() }
        showControls("video_seek_row")
        wait("modern controls") { has("video_seek_row") && has("video_player_title_pill") }
    }

    private fun text(tag: String): String = rule.onAllNodesWithTag(tag, true)[0].fetchSemanticsNode().config
        .getOrElse(androidx.compose.ui.semantics.SemanticsProperties.Text) { emptyList() }.joinToString("") { it.text }

    private fun log(m: String) = android.util.Log.i("R55Item21", m)

    @Test fun r55_controlsAreSeparateCirclesWithPillAndBadges() {
        openPaused("Modern controls")
        FirstRun.shot("r55_item21_overlay")
        val tools = buildList {
            add("video_audio_track_btn_tile"); add("video_subtitle_btn_tile"); add("video_speed_btn_tile"); add("video_more_btn_tile")
            if (!tv) { add("video_screenshot_btn_tile"); add("video_fullscreen_btn_tile") }
        }
        for (t in tools) {
            wait("tool $t") { has(t) }
            val (w, h) = sizeDp(t)
            log("$t ${w}x$h")
            assertTrue("$t is a ${40 * k} dp circle tile (was ${w}x$h dp)", kotlin.math.abs(w - 40f * k) < 1.5f && kotlin.math.abs(h - 40f * k) < 1.5f)
        }
        val (bw, bh) = sizeDp("video_player_back_btn_tile")
        assertTrue("Back is a ${44 * k} dp circle (was ${bw}x$bh)", kotlin.math.abs(bw - 44f * k) < 1.5f && kotlin.math.abs(bh - bw) < 1f)
        val (pw, ph) = sizeDp("video_player_title_pill")
        assertTrue("title pill is ${44 * k} dp high and wider than high (${pw}x$ph)", kotlin.math.abs(ph - 44f * k) < 1.5f && pw > ph)
        assertTrue("badges row under the title", has("video_player_badges"))
        // No container behind the action row: its height is the 48 dp slot, not a tray with padding.
        val (_, trayH) = sizeDp("video_action_tray")
        assertTrue("action row has no tray around it (height $trayH)", trayH <= 48f * k + 1.5f)
        // Seek row: elapsed left of the bar, remaining right of it, all on one line.
        val pos = rule.onAllNodesWithTag("video_time_position", true)[0].fetchSemanticsNode().boundsInRoot
        val bar = rule.onAllNodesWithTag("video_seekbar", true)[0].fetchSemanticsNode().boundsInRoot
        val rem = rule.onAllNodesWithTag("video_time_duration", true)[0].fetchSemanticsNode().boundsInRoot
        log("pos=$pos bar=$bar rem=$rem remText=${text("video_time_duration")}")
        assertTrue("elapsed | bar | remaining", pos.right <= bar.left + 1f && bar.right <= rem.left + 1f && rem.center.y in bar.top..bar.bottom)
        assertTrue("remaining starts with '-'", text("video_time_duration").startsWith("-"))
    }

    @Test fun r55_seekTimesUpdateWhilePlaying() {
        openPaused("Times update")
        rule.runOnUiThread { PlaybackSession.playerForTest?.seekTo(0L); PlaybackSession.playerForTest?.play() }
        showControls("video_time_position")
        fun secs(t: String) = t.substringBefore("  /").trimStart('-').split(':').fold(0) { a, p -> a * 60 + (p.toIntOrNull() ?: 0) }
        // r56: a slow phone (api33-lowram) still showed the pre-seek "00:02" for a frame; start from the seek's label.
        runCatching { rule.waitUntil(5_000) { showControls("video_time_position"); secs(text("video_time_position")) <= 1 } }
        val e0 = text("video_time_position"); val r0 = text("video_time_duration")
        var e1 = e0; var r1 = r0
        val moved = runCatching { rule.waitUntil(8_000) { showControls("video_time_position"); e1 = text("video_time_position"); r1 = text("video_time_duration"); secs(e1) > secs(e0) && secs(r1) < secs(r0) }; true }.getOrDefault(false)
        log("elapsed $e0 -> $e1, remaining $r0 -> $r1")
        assertTrue("elapsed and remaining move while playing ($e0 -> $e1, $r0 -> $r1)", moved)
        assertTrue("elapsed grows", secs(e1) > secs(e0)); assertTrue("remaining shrinks", secs(r1) < secs(r0))
        assertTrue("right label keeps '-left  /  length' (${text("video_time_duration")})", text("video_time_duration").contains("  /  "))
    }

    @Test fun r55_everyActionIsReachable() {
        if (tv) return // touch path; the TV path is r55_dpadWalksTheControls
        openPaused("All actions")
        val row = listOf("video_audio_track_btn", "video_subtitle_btn", "video_speed_btn", "video_aspect_ratio_btn", "video_more_btn",
            "video_screenshot_btn", "video_fullscreen_btn", "video_player_back_btn", "video_player_title_pill")
        for (t in row) {
            wait("action $t") { has(t) }
            val n = rule.onAllNodesWithTag(t, true)[0].fetchSemanticsNode()
            assertTrue("$t is clickable", n.config.contains(androidx.compose.ui.semantics.SemanticsActions.OnClick))
        }
        val lockOk = has("video_screen_lock_btn")
        assertTrue("Lock reachable (top row or action row)", lockOk)
        tap("video_more_btn")
        wait("More menu") { has("video_more_menu") }
        for (t in listOf("video_info_btn_menu", "video_sleep_timer_menu")) assertTrue("$t in More", has(t))
        FirstRun.shot("r55_item21_more")
        inst.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK); rule.waitForIdle()
        showControls("video_player_title_pill")
        tap("video_player_title_pill")
        wait("details from the title pill") { rule.onAllNodes(androidx.compose.ui.test.isDialog(), true).fetchSemanticsNodes().isNotEmpty() || FirstRun.onScreen(rule).contains(ctx.getString(R.string.video_details)) }
    }

    @Test fun r55_screenshotSaves() {
        if (tv) return
        openPaused("Shot test")
        val before = System.currentTimeMillis()
        tap("video_screenshot_btn")
        var msg = ""
        val ok = runCatching { rule.waitUntil(15_000) { msg = dev.asfakul.yumeiro.ui.components.AppMessages.current.value?.text.orEmpty(); msg.isNotEmpty() }; true }.getOrDefault(false)
        log("screenshot message: $msg")
        FirstRun.shot("r55_item21_screenshot")
        assertTrue("a message after Screenshot ($msg)", ok)
        // By name, so this class also builds on the code before item 21 (fail-before run).
        val id = ctx.resources.getIdentifier("player_screenshot_saved", "string", ctx.packageName)
        assertTrue("the Screenshot strings exist", id != 0)
        val saved = ctx.getString(id, "").trim()
        assertTrue("saved, not failed / protected ($msg)", msg.startsWith(saved))
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            val c = ctx.contentResolver.query(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, arrayOf(android.provider.MediaStore.MediaColumns.DISPLAY_NAME),
                "${android.provider.MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?", arrayOf("Shot_test_%"), null)
            val names = c?.use { cur -> buildList { while (cur.moveToNext()) add(cur.getString(0)) } }.orEmpty()
            log("saved files: $names (since $before)")
            assertTrue("a Shot_test_*.jpg in Pictures/Yumeiro", names.any { it.endsWith(".jpg") })
        }
    }

    @Test fun r55_dpadWalksTheControls() {
        if (!tv) return // the D-pad path is the TV's; phones are covered by r55_everyActionIsReachable
        openPaused("Dpad walk")
        fun focusedTag(): String? {
            val n = rule.onAllNodes(androidx.compose.ui.test.isFocused(), true).fetchSemanticsNodes().firstOrNull() ?: return null
            var cur: androidx.compose.ui.semantics.SemanticsNode? = n
            while (cur != null) {
                val key = androidx.compose.ui.semantics.SemanticsProperties.TestTag
                if (cur.config.contains(key)) return cur.config[key]
                cur = cur.parent
            }
            return null
        }
        fun press(code: Int) { inst.sendKeyDownUpSync(code); rule.waitForIdle(); Thread.sleep(150) }
        // TV opens the controls with focus on Play (playFocus).
        runCatching { rule.waitUntil(6_000) { focusedTag() == "video_play_pause_btn" } }
        val seen = mutableListOf<String?>(focusedTag())
        // Up from the centre reaches the top row (Back, title pill or a top tool).
        val top = setOf("video_player_back_btn", "video_pip_btn", "video_screen_lock_btn", "video_top_tools")
        var reachedTop = false
        repeat(4) { if (!reachedTop) { press(android.view.KeyEvent.KEYCODE_DPAD_UP); showControls("video_seek_row"); val t = focusedTag(); seen += t; if (t in top) reachedTop = true } }
        FirstRun.shot("r55_item21_dpad_top")
        // Down from the top: centre, then the seek bar, then the action row.
        var reachedSeek = false; var reachedRow = false
        repeat(8) {
            if (!reachedRow) {
                press(android.view.KeyEvent.KEYCODE_DPAD_DOWN); showControls("video_seek_row")
                val t = focusedTag(); seen += t
                if (t == "video_seekbar") reachedSeek = true
                if (t != null && rule.onAllNodes(androidx.compose.ui.test.isFocused() and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("video_action_tray")), true).fetchSemanticsNodes().isNotEmpty()) reachedRow = true
            }
        }
        FirstRun.shot("r55_item21_dpad_row")
        log("focus walk: $seen top=$reachedTop seek=$reachedSeek row=$reachedRow")
        assertTrue("D-pad Up reaches the top row ($seen)", reachedTop)
        assertTrue("D-pad Down reaches the seek bar ($seen)", reachedSeek)
        assertTrue("D-pad Down reaches the action row ($seen)", reachedRow)
    }

    /**
     * r56 item 21 polish: with a long title, in portrait and (phones) after Full screen in landscape, no control is
     * cut off by the screen edge and no two controls overlap. Screenshots of both for the review.
     */
    @Test fun r56_layoutHoldsInPortraitAndLandscape() {
        openPaused("Oppenheimer (2023) IMAX 1080p 10bit BluRay HEVC x265 Hindi English 5.1 a very long title")
        checkLayout(if (tv) "tv" else "portrait")
        if (tv) return
        // The system's one-time "Viewing full screen" card would cover the landscape screenshot.
        runCatching { inst.uiAutomation.executeShellCommand("settings put secure immersive_mode_confirmations confirmed").close() }
        tap("video_fullscreen_btn")
        val wide = runCatching {
            rule.waitUntil(10_000) { ctx.resources.displayMetrics.let { it.widthPixels > it.heightPixels } }; true
        }.getOrDefault(false)
        log("landscape after Full screen: $wide")
        Thread.sleep(800)
        showControls("video_seek_row")
        wait("controls in landscape") { has("video_seek_row") && has("video_player_title_pill") }
        checkLayout("landscape")
        tap("video_fullscreen_btn")
    }

    private fun checkLayout(name: String) {
        rule.waitForIdle()
        Thread.sleep(400)
        FirstRun.shot("r56_item21_$name")
        val root = rule.onAllNodesWithTag("video_player_root", true)[0].fetchSemanticsNode().boundsInRoot
        val fixed = listOf("video_player_back_btn_tile", "video_player_title_pill", "video_time_position", "video_seekbar",
            "video_time_duration", "video_play_pause_btn", "video_previous_btn_tile", "video_next_btn_tile")
        val tiles = rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("tagged") { it.config.contains(androidx.compose.ui.semantics.SemanticsProperties.TestTag) }, true)
            .fetchSemanticsNodes().mapNotNull { n ->
                val t = n.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.TestTag) { "" }
                if (t.endsWith("_btn_tile") && t !in fixed) t to n.boundsInRoot else null
            }.distinctBy { it.first }
        val boxes = fixed.filter { has(it) }.map { it to rule.onAllNodesWithTag(it, true)[0].fetchSemanticsNode().boundsInRoot } + tiles
        log("$name root=$root boxes=${boxes.joinToString { "${it.first}=${it.second}" }}")
        // Inside the player (the action row may scroll sideways, so its circles are only checked against each other).
        for ((t, b) in boxes) if (t in fixed) {
            assertTrue("$name: $t inside the player ($b in $root)", b.left >= root.left - 1f && b.right <= root.right + 1f && b.top >= root.top - 1f && b.bottom <= root.bottom + 1f)
        }
        for (i in boxes.indices) for (j in i + 1 until boxes.size) {
            val (ta, a) = boxes[i]; val (tb, b) = boxes[j]
            val ov = a.intersect(b)
            assertTrue("$name: $ta and $tb overlap ($a / $b)", ov.width <= 1f || ov.height <= 1f)
        }
        // The title pill ends before the top tools; the time labels are not squeezed to an ellipsis.
        val pill = rule.onAllNodesWithTag("video_player_title_pill", true)[0].fetchSemanticsNode().boundsInRoot
        assertTrue("$name: title pill has room (${pill.width})", pill.width > 120f * ctx.resources.displayMetrics.density)
        assertTrue("$name: right time label full (${text("video_time_duration")})", text("video_time_duration").contains("  /  "))
    }
}
