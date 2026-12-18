/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.manga.MangaChapter
import dev.asfakul.yumeiro.sources.manga.MangaDetails
import dev.asfakul.yumeiro.sources.manga.MangaImage
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.sources.manga.MangaListPage
import dev.asfakul.yumeiro.sources.manga.MangaPageRef
import dev.asfakul.yumeiro.sources.manga.MangaProvider
import dev.asfakul.yumeiro.ui.navigation.NavRequests
import dev.asfakul.yumeiro.ui.navigation.Screen
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.ByteArrayOutputStream

/**
 * r53 item 16: the manga and novel readers in landscape, in the real app.
 *  a: manga — Reader settings → Rotation → Landscape turns the screen, the page still fills the reader and the
 *     menu still works; Follow the phone gives the screen back; the choice is kept (reopening holds landscape again)
 *     and leaving the reader puts back the screen's own rotation.
 *  b: novel — the same choice in the "Aa" panel; in landscape the panel takes under half the screen so the text
 *     stays in view; leaving puts the rotation back.
 *  c: TV — no rotation choice is offered and the reader never asks for one.
 * Log tag R53_I16: R_… lines, RESULT_<x> PASS. Shots r53_16<x>.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class R53Item16DeviceTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("R53_I16", s)
    private fun shown(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun asked() = rule.activity.requestedOrientation
    private fun landscapeNow() = rule.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    private val provider = object : MangaProvider {
        override val id = "yu_r53_rotation"
        override val name = "R53 rotation test source"
        override val lang = "en"
        override val ecosystem = "test"
        override val nsfw = false
        override val supportsLatest = false
        override val baseUrl: String? = null
        override suspend fun popular(page: Int) = MangaListPage(emptyList(), false)
        override suspend fun latest(page: Int) = MangaListPage(emptyList(), false)
        override suspend fun search(query: String, page: Int) = MangaListPage(emptyList(), false)
        override suspend fun details(url: String) = MangaDetails(id, url, "R53 rotation", null)
        override suspend fun chapters(url: String) = listOf(MangaChapter("$url/1", "R53 Chapter 1", 1f))
        override suspend fun pages(chapterUrl: String) = (0..2).map { MangaPageRef(it, "$chapterUrl/p$it", "r53://$it") }
        override suspend fun image(page: MangaPageRef): MangaImage {
            val bmp = android.graphics.Bitmap.createBitmap(720, 1_100, android.graphics.Bitmap.Config.ARGB_8888)
            bmp.eraseColor(intArrayOf(0xFFE03030.toInt(), 0xFF30C040.toInt(), 0xFF3050E0.toInt())[page.index % 3])
            val out = ByteArrayOutputStream(); bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
            return MangaImage(out.toByteArray(), "image/png")
        }
    }
    private var original = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED

    @Before fun setUp() {
        ctx.getSharedPreferences("manga_reader", 0).edit().remove("rotation").putBoolean("vertical", false).putString("paged", "ltr").commit()
        ctx.getSharedPreferences("novel_reader", 0).edit().remove("rotation").commit()
        FirstRun.shell("settings put system accelerometer_rotation 0")
        FirstRun.shell("settings put system user_rotation 0")
        FirstRun.toTabs(rule)
        FirstRun.dismissPrompts(rule)
        original = asked()
        log("R_SETUP tv=${Edition.isTv} original=$original")
    }

    @After fun tearDown() {
        ctx.getSharedPreferences("manga_reader", 0).edit().remove("rotation").commit()
        ctx.getSharedPreferences("novel_reader", 0).edit().remove("rotation").commit()
        runCatching { rule.runOnUiThread { rule.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED } }
    }

    private fun openManga() {
        MangaLibrary.load(ctx)
        SourceHub.publishManga("yu_r53_rotation_bridge", listOf(provider))
        rule.runOnUiThread { NavRequests.open(Screen.MangaReader.route(provider.id, "r53://rot", "R53 rotation", "r53://rot/1", "R53 Chapter 1")) }
        val ok = runCatching { rule.waitUntil(60_000) { pageShown() }; true }.getOrDefault(false)
        if (!ok) FirstRun.shot("r53_16_reader_not_open")
        assertTrue("the reader shows a page · ${FirstRun.onScreen(rule)}", ok)
        SystemClock.sleep(1_000); rule.waitForIdle()
    }

    private fun pageShown() = runCatching {
        rule.onAllNodesWithContentDescription("Page ", substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }.getOrDefault(false)

    private fun back(readerTag: String) {
        // A first Back may only close the reader's menu; up to three presses leave the reader.
        repeat(3) {
            if (shown(readerTag)) { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; SystemClock.sleep(1_200); rule.waitForIdle() }
        }
        rule.waitUntil(15_000) { !shown(readerTag) }
        rule.waitForIdle()
    }

    private fun openMangaSettings() {
        if (!shown("reader_settings")) rule.onNodeWithTag("manga_reader", true).performTouchInput { click(Offset(width * 0.5f, height * 0.5f)) }
        rule.waitUntil(5_000) { shown("reader_settings") }
        rule.onNodeWithTag("reader_settings", true).performClick()
        rule.waitUntil(5_000) { shown("reader_settings_sheet") }
    }

    private fun pick(tag: String) {
        rule.onNodeWithTag(tag, true).performScrollTo().performClick()
        rule.waitForIdle()
    }

    @Test fun a_mangaLandscape() {
        assumeFalse("a TV does not rotate (c)", Edition.isTv)
        openManga()
        assertTrue("the reader did not start in portrait", !landscapeNow())
        openMangaSettings()
        assertTrue("Reader settings has no Rotation choice", shown("reader_rot_landscape"))
        pick("reader_rot_landscape")
        log("R_A asked=${asked()}")
        assertEquals("Landscape did not ask the screen for landscape", ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, asked())
        rule.waitUntil(15_000) { landscapeNow() }
        rule.onNodeWithTag("reader_settings_done", true).performClick(); rule.waitForIdle()
        SystemClock.sleep(1_000); rule.waitForIdle()
        val root = rule.onNodeWithTag("manga_reader", true).fetchSemanticsNode().boundsInRoot
        log("R_A reader=${root.width}x${root.height} page=${pageShown()}")
        assertTrue("the reader is not wider than tall in landscape ($root)", root.width > root.height)
        assertTrue("no page is shown in landscape", pageShown())
        FirstRun.shot("r53_16a_landscape")
        // The menu still opens and the settings still work in landscape.
        openMangaSettings()
        pick("reader_rot_follow")
        assertEquals("Follow the phone did not give the screen its own rotation back", original, asked())
        rule.waitUntil(15_000) { !landscapeNow() }
        pick("reader_rot_landscape")
        rule.onNodeWithTag("reader_settings_done", true).performClick(); rule.waitForIdle()
        back("manga_reader")
        log("R_A after leaving asked=${asked()}")
        assertEquals("leaving the reader did not put the screen's rotation back", original, asked())
        rule.waitUntil(15_000) { !landscapeNow() }
        // Kept: the next chapter opened holds landscape again.
        openManga()
        assertEquals("the Landscape choice was not kept", ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, asked())
        rule.waitUntil(15_000) { landscapeNow() }
        back("manga_reader")
        assertEquals(original, asked())
        log("RESULT_A PASS")
    }

    @Test fun b_novelLandscape() {
        assumeFalse("a TV does not rotate (c)", Edition.isTv)
        rule.runOnUiThread { NavRequests.open(Screen.NovelReader.route("yu_r53_none", "/r53", "R53 novel", "/r53/1")) }
        rule.waitUntil(30_000) { shown("novel_text_size") }
        rule.onNodeWithTag("novel_text_size", true).performClick()
        rule.waitUntil(5_000) { shown("novel_settings") }
        assertTrue("the Aa panel has no Rotation choice", shown("novel_rot_landscape"))
        pick("novel_rot_landscape")
        log("R_B asked=${asked()}")
        assertEquals("Landscape did not ask the screen for landscape", ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, asked())
        rule.waitUntil(15_000) { landscapeNow() }
        SystemClock.sleep(800); rule.waitForIdle()
        val reader = rule.onNodeWithTag("novel_reader", true).fetchSemanticsNode().boundsInRoot
        val panel = rule.onNodeWithTag("novel_settings", true).fetchSemanticsNode().boundsInRoot
        log("R_B reader=${reader.width}x${reader.height} panel=${panel.height}")
        FirstRun.shot("r53_16b_landscape")
        assertTrue("the reader is not wider than tall in landscape", reader.width > reader.height)
        assertTrue("the Aa panel covers the text in landscape (${panel.height} of ${reader.height})", panel.height <= reader.height * 0.5f)
        back("novel_reader")
        assertEquals("leaving the reader did not put the screen's rotation back", original, asked())
        rule.waitUntil(15_000) { !landscapeNow() }
        log("RESULT_B PASS")
    }

    @Test fun c_tvOffersNoRotation() {
        assumeTrue("TV only", Edition.isTv)
        openManga()
        openMangaSettings()
        assertTrue("a TV offered a rotation choice", !shown("reader_rot_landscape") && !shown("reader_rot_follow"))
        assertEquals("the reader asked a TV to rotate", original, asked())
        log("RESULT_C PASS")
    }
}
