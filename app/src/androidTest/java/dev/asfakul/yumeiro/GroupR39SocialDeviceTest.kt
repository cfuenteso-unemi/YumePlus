/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.telegram.TelegramPublic
import dev.asfakul.yumeiro.online.telegram.TelegramSeen
import dev.asfakul.yumeiro.online.telegram.td.TgVideo
import dev.asfakul.yumeiro.online.web.SavedSites
import dev.asfakul.yumeiro.ui.screens.sites.TG_TILE_MIN
import dev.asfakul.yumeiro.ui.screens.sites.TgVideoTile
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import dev.asfakul.yumeiro.ui.tv.LocalTvMode
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * r37 items 20 and 27 on a real emulator.
 *  a item 27: a public Telegram channel's videos sit in a grid of at least two columns (Telegram's web preview page
 *    served locally from the androidTest fixture, the same page t.me/s/<channel> returns).
 *  b item 27: a signed-in chat's video tile names a 1920×764 film "1080p" (not "764p"), in the ≥2-column grid.
 *    The tiles are the app's own TgVideoTile in the app's grid; the chat itself needs a Telegram account
 *    (MANUAL_TESTS.md).
 *  (c, item 20 — Reddit's in-app post list — is superseded: r75 Q3 Reddit is reddit.com in the browser, R75RedditBrowserDeviceTest.)
 * Log tag YuR39Social; R39SOCIAL_RESULT_<x> PASS.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GroupR39SocialDeviceTest {
    @get:Rule val compose = createComposeRule()
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private val tv = Edition.isTv
    private var server: MockWebServer? = null
    private fun log(s: String) = Log.i("YuR39Social", s)
    private fun has(tag: String) = compose.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val done = runCatching { compose.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r39_social_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms)", done)
    }
    private fun tagged(prefix: String) = SemanticsMatcher("tag $prefix*") {
        it.config.getOrElseNullable(SemanticsProperties.TestTag) { null }?.startsWith(prefix) == true
    }
    /** Distinct left edges of the nodes on the first row = the columns. */
    private fun columns(prefix: String): Int {
        val boxes = compose.onAllNodes(tagged(prefix), true).fetchSemanticsNodes().map { it.boundsInRoot }
        val top = boxes.minOfOrNull { it.top } ?: return 0
        return boxes.filter { kotlin.math.abs(it.top - top) < 4f }.map { it.left.toInt() }.distinct().size
    }

    @After fun tearDown() {
        TelegramPublic.base = "https://t.me"; TelegramPublic.clearCache()
        runCatching { inst.runOnMainSync { SavedSites.remove(ctx, TelegramPublic.channelUrl("yutest")) } }
        runCatching { server?.close() }
    }

    @Test fun a_item27_publicChannelGridHasTwoColumns() {
        val html = inst.context.assets.open("telegram/channel.html").use { it.readBytes().decodeToString() }
        val s = MockWebServer()
        s.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.url.encodedPath) {
                "/s/yutest" -> MockResponse.Builder().addHeader("Content-Type", "text/html; charset=utf-8").body(html).build()
                else -> MockResponse.Builder().code(404).build()
            }
        }
        s.start(); server = s
        TelegramPublic.base = s.url("/").toString(); TelegramPublic.clearCache()
        inst.runOnMainSync { SavedSites.init(ctx); SavedSites.add(ctx, "@yutest"); TelegramSeen.forget(ctx, "yutest") }
        compose.setContent { CompositionLocalProvider(LocalTvMode provides tv) { MTPlayerTheme { dev.asfakul.yumeiro.ui.screens.sites.WebSitesScreen(onBack = {}, only = SavedSites.Kind.TELEGRAM) } } }
        wait("site row") { has("site_row") }
        compose.onAllNodesWithTag("site_row", true).onFirst().performClick()
        wait("channel") { has("tg_channel") }
        wait("posts") { compose.onAllNodes(tagged("tg_post_"), true).fetchSemanticsNodes().size >= 2 }
        compose.waitForIdle()
        val n = columns("tg_post_")
        log("a columns=$n")
        FirstRun.shot("r39_social_a_grid")
        assertTrue("at least two columns of videos: $n", n >= 2)
        log("R39SOCIAL_RESULT_A PASS columns=$n")
    }

    @Test fun b_item27_tileNamesWidescreenFilm1080p() {
        val films = (1..4).map { i ->
            TgVideo(chatId = 1, messageId = i.toLong(), fileId = i, name = "Yu R39 Film $i.mkv", mimeType = "video/x-matroska",
                size = 2_000_000_000, durationSec = 7_200 + i, width = 1920, height = 764, date = 0, caption = "", thumbFileId = 0)
        }
        compose.setContent {
            CompositionLocalProvider(LocalTvMode provides tv) {
                MTPlayerTheme {
                    androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
                        columns = dev.asfakul.yumeiro.ui.components.AtLeastColumns(TG_TILE_MIN),
                        // The narrowest phone the app supports.
                        modifier = Modifier.width(320.dp).testTag("r39_grid"),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(films.size) { i ->
                            TgVideoTile(films[i], films[i].name, thumb = { null }, progress = 0f, onPlay = {}, onDownload = null,
                                modifier = Modifier.testTag("r39_tile_$i"))
                        }
                    }
                }
            }
        }
        wait("tiles") { has("r39_tile_0") }
        val labels = compose.onAllNodesWithText("1080p", substring = true, useUnmergedTree = true).fetchSemanticsNodes().size
        val wrong = compose.onAllNodesWithText("764p", substring = true, useUnmergedTree = true).fetchSemanticsNodes().size
        val n = columns("r39_tile_")
        log("b labels1080=$labels wrong764=$wrong columns=$n")
        FirstRun.shot("r39_social_b_tiles")
        assertTrue("a 1920×764 film reads 1080p", labels >= 1 && wrong == 0)
        assertTrue("two columns even at 320 dp: $n", n >= 2)
        log("R39SOCIAL_RESULT_B PASS")
    }
}
