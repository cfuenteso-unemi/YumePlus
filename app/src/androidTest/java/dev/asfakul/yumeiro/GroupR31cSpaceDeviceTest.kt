/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.ui.space.SpacePrefs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import kotlin.math.abs

/**
 * r31 corrections group O (item 5) in the real app: Yumeiro Space draws the decorated seal of the stable release
 * (each tool in its own hue, the brands in their real colours), and Live TV › Tools draws the very same tile, so the
 * Websites tool looks the same in both. Pixels are read from the rendered seals. Log tag YuR31cSpace.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GroupR31cSpaceDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("YuR31cSpace", s)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun settle(ms: Long = 900) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r31c_space_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }
    private fun size(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().first().size

    /** The seal's body colour: a pixel on the left edge, below the top sheen and clear of the glyph and kanji. */
    private fun body(tag: String): IntArray {
        // 18 tools (r76): a seal can sit below the fold, so bring it on screen before reading its pixels.
        runCatching { rule.onAllNodesWithTag(tag, true)[0].performScrollTo() }; rule.waitForIdle()
        val px = rule.onAllNodesWithTag(tag, true)[0].captureToImage().toPixelMap()
        val c = px[(px.width * 0.14f).toInt(), (px.height * 0.55f).toInt()]
        return intArrayOf((c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt())
    }
    private fun far(a: IntArray, b: IntArray) = abs(a[0] - b[0]) + abs(a[1] - b[1]) + abs(a[2] - b[2]) > 60
    private fun near(a: IntArray, b: IntArray) = abs(a[0] - b[0]) + abs(a[1] - b[1]) + abs(a[2] - b[2]) < 40

    @Before fun clean() { SpacePrefs.reset(ctx) }
    @After fun tearDown() { runCatching { SpacePrefs.reset(ctx) } }

    private fun openSpace() {
        FirstRun.toTabs(rule); settle()
        FirstRun.clickTag(rule, "nav_tab_yumix"); settle()
        wait("Yumix logo in the header") { has("yumix_logo") }
        FirstRun.clickTag(rule, "yumix_logo")
        wait("Yumeiro Space opens") { has("space_sheet") && has("space_tile_audio") }
        settle(700)
    }

    @Test fun a_spaceToolsAreDecoratedSealsInTheirOwnHues() {
        openSpace()
        val ids = SpacePrefs.DEFAULTS.map { it.id }
        val missing = ids.filterNot { has("space_tile_${it}_seal") }
        assertTrue("every Space tool draws the decorated seal; missing $missing", missing.isEmpty())
        val first = size("space_tile_${ids[0]}_seal")
        ids.forEach { assertEquals("one seal size for $it", first, size("space_tile_${it}_seal")) }
        // No Downloads tool since r39: Audio takes its place.
        val colours = listOf("yumix", "live", "audio", "extensions", "manga").associateWith { body("space_tile_${it}_seal") }
        log("R31CSPACE a hues=${colours.mapValues { it.value.toList() }}")
        val pairs = colours.values.toList().let { l -> l.indices.flatMap { i -> (i + 1 until l.size).map { l[i] to l[it] } } }
        assertTrue("tools are told apart by their own hue, not one accent tint", pairs.count { (x, y) -> far(x, y) } >= pairs.size - 2)
        FirstRun.shot("r31c_space_a_seals")
        log("R31CSPACE_RESULT_A PASS")
    }

    @Test fun b_brandsWearTheirRealColours() {
        openSpace()
        val yt = body("space_tile_youtube_seal"); val ytm = body("space_tile_ytmusic_seal")
        val tg = body("space_tile_telegram_seal"); val rd = body("space_tile_reddit_seal")
        log("R31CSPACE b yt=${yt.toList()} ytm=${ytm.toList()} tg=${tg.toList()} rd=${rd.toList()}")
        assertTrue("YouTube red", yt[0] > 170 && yt[1] < 80 && yt[2] < 80)
        assertTrue("YouTube Music red", ytm[0] > 170 && ytm[1] < 80 && ytm[2] < 80)
        assertTrue("Telegram blue", tg[2] > 170 && tg[0] < 110 && tg[2] > tg[1])
        assertTrue("Reddit orange", rd[0] > 200 && rd[1] in 30..140 && rd[2] < 70)
        log("R31CSPACE_RESULT_B PASS")
    }

    @Test fun c_liveTvToolsUseTheSameTile() {
        openSpace()
        val spaceSize = size("space_tile_websites_seal"); val spaceHue = body("space_tile_websites_seal")
        FirstRun.clickTag(rule, "space_tile_live")
        wait("Live TV opens from Space") { !has("space_sheet") && has("live_tools_button") }
        FirstRun.clickTag(rule, "live_tools_button")
        wait("Live TV Tools") { has("live_tools_sheet") && has("stream_websites_seal") }
        settle(700)
        val liveSize = size("stream_websites_seal"); val liveHue = body("stream_websites_seal")
        log("R31CSPACE c space=$spaceSize/${spaceHue.toList()} live=$liveSize/${liveHue.toList()}")
        assertEquals("Space and Live TV draw one seal size", spaceSize, liveSize)
        assertTrue("Websites wears one colour in Space and Live TV", near(spaceHue, liveHue))
        val tools = listOf("live_tool_playlists", "live_tool_link", "live_tool_file", "market_entry", "live_tool_add_url", "live_tool_new", "live_tool_sync", "live_tool_recent")
        val bare = tools.filterNot { has("${it}_seal") }
        assertTrue("every Live TV tool is a seal tile; bare $bare", bare.isEmpty())
        FirstRun.shot("r31c_space_c_live_tools")
        log("R31CSPACE_RESULT_C PASS")
    }

    @Test fun d_tvSealsTakeFocus() {
        assumeTrue("TV only", Edition.isTv)
        openSpace()
        rule.onAllNodesWithTag("space_tile_youtube", true)[0].performSemanticsAction(SemanticsActions.RequestFocus); settle(400)
        val focused = rule.onAllNodesWithTag("space_tile_youtube", true).fetchSemanticsNodes().first().config.getOrNull(SemanticsProperties.Focused)
        FirstRun.shot("r31c_space_d_tv_focus")
        assertEquals("the seal tile takes the remote's focus", true, focused)
        log("R31CSPACE_RESULT_D PASS")
    }
}
