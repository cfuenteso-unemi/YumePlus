/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.click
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
import dev.asfakul.yumeiro.sources.novel.NovelLibrary
import dev.asfakul.yumeiro.sources.novel.NovelSources
import dev.asfakul.yumeiro.ui.screens.manga.MangaReaderScreen
import dev.asfakul.yumeiro.ui.screens.novel.NovelReaderScreen
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.ByteArrayOutputStream
import java.util.Collections
import java.util.zip.CRC32
import java.util.zip.DeflaterOutputStream

/**
 * R29 item 3: the manga and novel readers, driven like a reader would on a real phone or TV emulator.
 * The manga pages come from a test source made here (solid PNGs, one colour per page); the novel runs through the real
 * novel engine with a plugin served by a local test web server (three chapters).
 *  a: paged manga — a swipe turns the page (it was swallowed by the zoom handler).
 *  b: right-to-left manga — a swipe to the right turns to the next page.
 *  c: tap zones — a tap on the right third turns the page; the page slider jumps to the last page.
 *  d: remote / keyboard — D-pad right turns the page in paged mode.
 *  e: reader settings — choosing a mode in the settings sheet is kept and the reader follows it.
 *  f: novel look — page colour, font and line spacing are applied and kept after re-opening.
 *  g: novel auto-scroll — the text moves on its own, faster / slower change the speed, stop stops.
 *  h: novel chapters — the next chapter is fetched ahead; the chapter list opens chapter 3.
 *  i: novel remote — D-pad down scrolls the text a screen.
 *  k: #109 item 2 — a translated chapter is kept: after re-opening the reader it shows the translation at once with no
 *     second engine call; "Delete saved translation" brings the original back and removes the file.
 *  j: novel read aloud — the read-aloud bar opens; with a voice engine a paragraph is marked as read, without one
 *     the reader says so (logged as TTS_ENGINE=yes/no; real voices are in MANUAL_TESTS).
 * Log tag GR29_READER: R_… lines, RESULT_<x> PASS. Shots r29r_<x>.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GroupR29ReaderDeviceTest {
    // Fixtures are served from MockWebServer on 127.0.0.1, which plugin / script requests otherwise refuse.
    init { dev.asfakul.yumeiro.network.PublicOnly.allowLoopbackForTests = true }

    @get:Rule val compose = createComposeRule()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("GR29_READER", s)
    private fun shown(tag: String) = runCatching { compose.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)

    // ---- manga ---------------------------------------------------------------------------------------------
    private val colours = listOf(intArrayOf(0xE0, 0x30, 0x30), intArrayOf(0x30, 0xC0, 0x40), intArrayOf(0x30, 0x50, 0xE0), intArrayOf(0xE0, 0xC0, 0x30))
    private val provider = object : MangaProvider {
        override val id = "yu_r29_reader"
        override val name = "R29 reader test source"
        override val lang = "en"
        override val ecosystem = "test"
        override val nsfw = false
        override val supportsLatest = false
        override val baseUrl: String? = null
        override suspend fun popular(page: Int) = MangaListPage(emptyList(), false)
        override suspend fun latest(page: Int) = MangaListPage(emptyList(), false)
        override suspend fun search(query: String, page: Int) = MangaListPage(emptyList(), false)
        override suspend fun details(url: String) = MangaDetails(id, url, "R29", null)
        // r33 (carried item 22): the "swipe" title has two chapters, to swipe between.
        override suspend fun chapters(url: String) = if (url.endsWith("swipe")) listOf(MangaChapter("$url/2", "R29 Chapter 2", 2f), MangaChapter("$url/1", "R29 Chapter 1", 1f))
            else listOf(MangaChapter("$url/1", "R29 Chapter 1", 1f))
        override suspend fun pages(chapterUrl: String) = colours.indices.map { MangaPageRef(it, "$chapterUrl/p$it", "r29://$it") }.also { pagesAsked += chapterUrl }
        override suspend fun image(page: MangaPageRef) = MangaImage(png(720, 1_100, colours[page.index]), "image/png")
    }

    private val pagesAsked: MutableList<String> = Collections.synchronizedList(ArrayList())

    private fun png(w: Int, h: Int, rgb: IntArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10))
        fun chunk(type: String, data: ByteArray) {
            val len = data.size
            out.write(byteArrayOf((len ushr 24).toByte(), (len ushr 16).toByte(), (len ushr 8).toByte(), len.toByte()))
            val t = type.toByteArray(Charsets.US_ASCII)
            out.write(t); out.write(data)
            val crc = CRC32().apply { update(t); update(data) }.value
            out.write(byteArrayOf((crc ushr 24).toByte(), (crc ushr 16).toByte(), (crc ushr 8).toByte(), crc.toByte()))
        }
        val ihdr = ByteArrayOutputStream().apply {
            fun i32(v: Int) = write(byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte()))
            i32(w); i32(h); write(8); write(2); write(0); write(0); write(0)
        }.toByteArray()
        chunk("IHDR", ihdr)
        val row = ByteArray(1 + w * 3).also { r -> for (x in 0 until w) for (c in 0..2) r[1 + x * 3 + c] = rgb[c].toByte() }
        val idat = ByteArrayOutputStream()
        DeflaterOutputStream(idat).use { d -> repeat(h) { d.write(row) } }
        chunk("IDAT", idat.toByteArray())
        chunk("IEND", ByteArray(0))
        return out.toByteArray()
    }

    private fun mangaPrefs(vertical: Boolean, paged: String?) {
        val e = ctx.getSharedPreferences("manga_reader", 0).edit().clear().putBoolean("vertical", vertical)
        if (paged != null) e.putString("paged", paged)
        e.commit()
    }

    /** The page filling the screen in paged mode ("Page N" whose visible part is most of the reader's width). */
    private fun pageOnScreen(): String? {
        val root = runCatching { compose.onNodeWithTag("manga_reader", true).fetchSemanticsNode().boundsInRoot }.getOrNull() ?: return null
        val nodes = runCatching { compose.onAllNodesWithContentDescription("Page ", substring = true, useUnmergedTree = true).fetchSemanticsNodes() }.getOrDefault(emptyList())
        return nodes.mapNotNull { n -> n.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull()?.takeIf { it.startsWith("Page ") }?.let { it to n.boundsInRoot.width } }
            .filter { it.second >= root.width * 0.6f }.maxByOrNull { it.second }?.first
    }

    private fun openManga(tag: String) {
        MangaLibrary.load(ctx)
        SourceHub.publishManga("yu_r29_reader_bridge", listOf(provider))
        compose.setContent { FirstRun.AppBackground { Box(Modifier.fillMaxSize()) { MangaReaderScreen(provider.id, "r29://$tag", "R29 $tag", "r29://$tag/1", "R29 Chapter 1", onBack = {}) } } }
        compose.waitUntil(60_000) { pageOnScreen() != null }
        SystemClock.sleep(1_500); compose.waitForIdle()
    }

    private fun waitPage(p: String, ms: Long = 8_000): Boolean = runCatching { compose.waitUntil(ms) { pageOnScreen() == p }; true }.getOrDefault(false)

    private fun swipeReader(leftward: Boolean) = compose.onNodeWithTag("manga_reader", true).performTouchInput {
        val y = height * 0.5f
        val a = Offset(width * 0.85f, y); val b = Offset(width * 0.15f, y)
        swipe(if (leftward) a else b, if (leftward) b else a, durationMillis = 250)
    }

    @Test fun a_pagedSwipeTurnsThePage() {
        mangaPrefs(vertical = false, paged = "ltr"); openManga("a")
        log("R_A start=${pageOnScreen()}")
        assertEquals("Page 1", pageOnScreen())
        swipeReader(leftward = true); compose.waitForIdle()
        val ok = waitPage("Page 2"); FirstRun.shot("r29r_a")
        log("R_A after swipe=${pageOnScreen()}")
        assertTrue("a swipe did not turn the page (still ${pageOnScreen()})", ok)
        swipeReader(leftward = false); compose.waitForIdle()
        assertTrue("a swipe back did not return to page 1", waitPage("Page 1"))
        log("RESULT_A PASS")
    }

    @Test fun b_rightToLeftSwipeRightIsNext() {
        mangaPrefs(vertical = false, paged = "rtl"); openManga("b")
        assertEquals("Page 1", pageOnScreen())
        swipeReader(leftward = false); compose.waitForIdle()
        val ok = waitPage("Page 2"); FirstRun.shot("r29r_b")
        log("R_B after swipe right=${pageOnScreen()}")
        assertTrue("right to left: a swipe to the right did not go to the next page (${pageOnScreen()})", ok)
        log("RESULT_B PASS")
    }

    @Test fun c_tapZonesAndPageSlider() {
        mangaPrefs(vertical = false, paged = "ltr"); openManga("c")
        // The menu shows when the chapter opens and hides by itself; then a side tap turns the page.
        compose.waitUntil(8_000) { !shown("reader_back") }
        compose.onNodeWithTag("manga_reader", true).performTouchInput { click(Offset(width * 0.92f, height * 0.5f)) }
        compose.waitForIdle()
        val tapped = waitPage("Page 2"); log("R_C after right tap=${pageOnScreen()}")
        assertTrue("a tap on the right third did not turn the page", tapped)
        // Bring the menu back (a middle tap) and jump with the slider.
        if (!shown("reader_page_slider")) compose.onNodeWithTag("manga_reader", true).performTouchInput { click(Offset(width * 0.5f, height * 0.5f)) }
        compose.waitUntil(5_000) { shown("reader_page_slider") }
        compose.onNodeWithTag("reader_page_slider", true).performSemanticsAction(SemanticsActions.SetProgress) { it(3f) }
        compose.waitForIdle()
        val jumped = waitPage("Page 4"); FirstRun.shot("r29r_c")
        log("R_C after slider=${pageOnScreen()}")
        assertTrue("the page slider did not jump to the last page", jumped)
        log("RESULT_C PASS")
    }

    /**
     * r48 item 26: the chapter's actions are at the bottom, right above the page slider (thumb reach), the top bar
     * keeps only Back and the titles, and "Open in browser" opens this chapter's own page.
     */
    @Test fun c2_actionsAboveSliderAndChapterBrowser() {
        mangaPrefs(vertical = false, paged = "ltr")
        val web = object : MangaProvider by provider {
            override val id = "yu_r48_reader"
            override fun chapterWebUrl(chapterUrl: String): String? = "https://example.org/chapter/" + chapterUrl.substringAfterLast('/')
        }
        MangaLibrary.load(ctx)
        SourceHub.publishManga("yu_r48_reader_bridge", listOf(web))
        compose.setContent { FirstRun.AppBackground { Box(Modifier.fillMaxSize()) { MangaReaderScreen(web.id, "r29://c2", "R48 c2", "r29://c2/1", "R29 Chapter 1", onBack = {}) } } }
        compose.waitUntil(60_000) { pageOnScreen() != null }
        if (!shown("reader_page_slider")) compose.onNodeWithTag("manga_reader", true).performTouchInput { click(Offset(width * 0.5f, height * 0.5f)) }
        compose.waitUntil(5_000) { shown("reader_page_slider") && shown("reader_open_browser") }
        val root = compose.onNodeWithTag("manga_reader", true).fetchSemanticsNode().boundsInRoot
        fun b(tag: String) = compose.onNodeWithTag(tag, true).fetchSemanticsNode().boundsInRoot
        val actions = b("reader_actions"); val slider = b("reader_page_slider"); val top = b("reader_top_bar")
        FirstRun.shot("r48_26_reader_actions")
        log("R48_26 root=$root top=$top actions=$actions slider=$slider")
        assertTrue("actions not above the slider", actions.bottom <= slider.top + 1f)
        assertTrue("actions not in the bottom part", actions.top > root.height * 0.6f)
        for (t in listOf("reader_prev", "reader_next", "reader_mode", "reader_settings", "reader_open_browser")) {
            val n = b(t)
            assertTrue("$t not in the bottom actions", n.top >= actions.top - 1f && n.bottom <= actions.bottom + 1f)
            assertTrue("$t under 48 dp", n.height >= 47f * ctx.resources.displayMetrics.density)
        }
        assertTrue("top bar still holds actions", b("reader_settings").top > top.bottom)
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            // The browser is not started: a monitor takes the intent (Android 8+ lets it answer in place of the start).
            var opened: android.net.Uri? = null
            val ins = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            val mon = object : android.app.Instrumentation.ActivityMonitor() {
                override fun onStartActivity(intent: android.content.Intent): android.app.Instrumentation.ActivityResult? =
                    if (intent.action == android.content.Intent.ACTION_VIEW) { opened = intent.data; android.app.Instrumentation.ActivityResult(0, null) } else null
            }
            ins.addMonitor(mon)
            try {
                compose.onNodeWithTag("reader_open_browser", true).performClick(); compose.waitForIdle()
            } finally { ins.removeMonitor(mon) }
            log("R48_26 opened=$opened")
            assertTrue("opened $opened", opened?.toString() == "https://example.org/chapter/1")
        }
        log("R48_26_RESULT PASS")
    }

    @Test fun d_dpadTurnsThePage() {
        mangaPrefs(vertical = false, paged = "ltr"); openManga("d")
        val inst = InstrumentationRegistry.getInstrumentation()
        inst.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT); compose.waitForIdle()
        val ok = waitPage("Page 2"); FirstRun.shot("r29r_d")
        log("R_D after DPAD_RIGHT=${pageOnScreen()}")
        assertTrue("D-pad right did not turn the page", ok)
        inst.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT); compose.waitForIdle()
        assertTrue("D-pad left did not go back", waitPage("Page 1"))
        log("RESULT_D PASS")
    }

    @Test fun e_settingsSheetModeIsKept() {
        mangaPrefs(vertical = true, paged = null); openManga("e")
        if (!shown("reader_settings")) compose.onNodeWithTag("manga_reader", true).performTouchInput { click(Offset(width * 0.5f, height * 0.5f)) }
        compose.waitUntil(5_000) { shown("reader_settings") }
        compose.onNodeWithTag("reader_settings", true).performClick(); compose.waitForIdle()
        compose.waitUntil(5_000) { shown("reader_settings_sheet") }
        compose.onNodeWithTag("reader_mode_rtl", true).performClick(); compose.waitForIdle()
        compose.onNodeWithTag("reader_settings_done", true).performClick(); compose.waitForIdle()
        compose.waitUntil(10_000) { shown("reader_pager") }
        SystemClock.sleep(800); FirstRun.shot("r29r_e")
        val p = ctx.getSharedPreferences("manga_reader", 0)
        val kept = p.all.filterKeys { it.startsWith("mode|") }.values.toList() + listOfNotNull(p.getString("paged", null))
        log("R_E prefs=$kept vertical=${p.getBoolean("vertical", true)}")
        assertTrue("right to left was not kept: $kept", kept.contains("rtl"))
        log("RESULT_E PASS")
    }

    // ---- novel ---------------------------------------------------------------------------------------------
    private lateinit var server: MockWebServer
    private val requests: MutableList<String> = Collections.synchronizedList(ArrayList())
    private fun base() = "http://${server.hostName}:${server.port}/"
    private fun html(b: String) = MockResponse.Builder().code(200).setHeader("Content-Type", "text/html; charset=utf-8").body(b).build()
    private val words = "the river kept its own counsel while the lanterns of the old town flickered one after another in the wind".split(" ")
    private fun chapter(c: Int) = (1..10).joinToString("") { n -> "<p>C${c}P$n " + (0 until 160).joinToString(" ") { words[(it * 7 + n) % words.size] } + ".</p>" }
    private val plugin = """
"use strict";
Object.defineProperty(exports, "__esModule", { value: true });
var fetch_1 = require("@libs/fetch");
var cheerio_1 = require("cheerio");
var Yu = (function () {
  function Yu() { this.id = "yur29"; this.name = "Yu R29 Reader Test"; this.site = "SITE/"; this.version = "1.0.0"; this.icon = ""; }
  Yu.prototype.popularNovels = function () { return Promise.resolve([{ name: "Three Rivers", path: "novel/three" }]); };
  Yu.prototype.searchNovels = function () { return Promise.resolve([]); };
  Yu.prototype.parseNovel = async function (path) {
    return { path: path, name: "Three Rivers", chapters: [
      { name: "Chapter 1", path: "novel/three/1", chapterNumber: 1 },
      { name: "Chapter 2", path: "novel/three/2", chapterNumber: 2 },
      { name: "Chapter 3", path: "novel/three/3", chapterNumber: 3 } ] };
  };
  Yu.prototype.parseChapter = async function (path) {
    var ${"$"} = (0, cheerio_1.load)(await fetch_1.fetchText(this.site + path));
    return ${"$"}("#content").html() || "";
  };
  return Yu;
}());
exports.default = new Yu();
""".trimIndent()

    private fun startNovel() = runBlocking {
        // Chapters fetched ahead stay in memory for the whole process; each test starts without them.
        dev.asfakul.yumeiro.sources.novel.NovelChapterCache.clear()
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                requests += path
                return when {
                    path == "/plugins.min.json" -> MockResponse.Builder().code(200).setHeader("Content-Type", "application/json").body(
                        """[{"id":"yur29","name":"Yu R29 Reader Test","site":"${base()}","lang":"English","version":"1.0.0","url":"${base()}yur29.js","iconUrl":""}]""",
                    ).build()
                    path == "/yur29.js" -> MockResponse.Builder().code(200).body(plugin.replace("SITE/", base())).build()
                    path.startsWith("/novel/three/") -> html("""<div id="content">${chapter(path.substringAfterLast('/').toIntOrNull() ?: 0)}</div>""")
                    else -> MockResponse.Builder().code(404).body("not here").build()
                }
            }
        }
        server.start()
        NovelSources.ensureLoaded(ctx); NovelLibrary.ensureLoaded(ctx)
        NovelLibrary.forget(ctx, "yur29", "novel/three")
        NovelSources.addRepo(ctx, base() + "plugins.min.json").getOrThrow()
        NovelSources.install(ctx, NovelSources.available(ctx).first { it.id == "yur29" }).getOrThrow()
        val keepSource = ctx.getSharedPreferences("novel_reader", Context.MODE_PRIVATE).getString("source", null)
        ctx.getSharedPreferences("novel_reader", Context.MODE_PRIVATE).edit().clear().apply { if (keepSource != null) putString("source", keepSource) }.putInt("size", 18).commit()
    }

    private var novelKey by androidx.compose.runtime.mutableIntStateOf(0)
    private fun openNovel(chapter: String = "novel/three/1") {
        compose.setContent { FirstRun.AppBackground { Box(Modifier.fillMaxSize()) {
            androidx.compose.runtime.key(novelKey) { NovelReaderScreen("yur29", "novel/three", "Three Rivers", chapter, onBack = {}) }
        } } }
        compose.waitUntil(60_000) { shown("novel_text") }
        SystemClock.sleep(1_000); compose.waitForIdle()
    }

    /** Y of the first paragraph's top (moves up as the text scrolls); null when it scrolled off. */
    private fun firstParaY(): Float? = runCatching {
        compose.onAllNodes(hasAnyAncestor(hasTestTag("novel_text")), true).fetchSemanticsNodes()
            .firstOrNull { n -> n.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text?.startsWith("C1P1 ") == true }?.positionInRoot?.y
    }.getOrNull()

    private fun topParaLabel(): String? = runCatching {
        val top = compose.onNodeWithTag("novel_text", true).fetchSemanticsNode().boundsInRoot.top
        compose.onAllNodes(hasAnyAncestor(hasTestTag("novel_text")), true).fetchSemanticsNodes()
            .mapNotNull { n -> n.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text?.substringBefore(' ')?.takeIf { it.startsWith("C") }?.let { it to n } }
            .firstOrNull { (_, n) -> n.positionInRoot.y + n.size.height > top + 1f }?.first
    }.getOrNull()

    private fun chapterTitle(): String? = runCatching {
        compose.onNodeWithTag("subpage_title", true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text
    }.getOrNull()

    @Test fun f_novelLookIsAppliedAndKept() {
        startNovel(); openNovel()
        compose.onNodeWithTag("novel_text_size", true).performClick(); compose.waitForIdle()
        compose.waitUntil(5_000) { shown("novel_theme_sepia") }
        compose.onNodeWithTag("novel_theme_sepia", true).performClick(); compose.waitForIdle()
        compose.onNodeWithTag("novel_font_serif", true).performClick(); compose.waitForIdle()
        compose.onNodeWithTag("novel_lh_3", true).performClick(); compose.waitForIdle()
        SystemClock.sleep(500); FirstRun.shot("r29r_f_set")
        val p = ctx.getSharedPreferences("novel_reader", Context.MODE_PRIVATE)
        log("R_F theme=${p.getString("theme", null)} font=${p.getString("font", null)} lh=${p.getFloat("line_height", 0f)}")
        assertEquals("sepia", p.getString("theme", null))
        assertEquals("serif", p.getString("font", null))
        assertEquals(2.2f, p.getFloat("line_height", 0f), 0.001f)
        novelKey++; compose.waitForIdle()
        compose.waitUntil(60_000) { shown("novel_text") }
        compose.onNodeWithTag("novel_text_size", true).performClick(); compose.waitForIdle()
        compose.waitUntil(5_000) { shown("novel_theme_sepia") }
        val sel = compose.onNodeWithTag("novel_theme_sepia", true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected)
        FirstRun.shot("r29r_f_reopen")
        log("R_F reopened sepia selected=$sel")
        assertEquals("the page colour was not kept", true, sel)
        log("RESULT_F PASS")
    }

    @Test fun g_novelAutoScroll() {
        startNovel(); openNovel()
        val y0 = firstParaY() ?: error("first paragraph not shown")
        compose.onNodeWithTag("novel_more", true).performClick(); compose.waitForIdle()
        // Auto-scroll asks for every frame, so Compose is never idle while it runs: the test drives the clock
        // by hand (3 s of frames) instead of waiting for an idle that cannot come.
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("novel_menu_autoscroll", true).performClick()
        repeat(10) { compose.mainClock.advanceTimeByFrame() }
        assertTrue("the auto-scroll bar did not show", shown("novel_auto_bar"))
        compose.mainClock.advanceTimeBy(3_000)
        val y1 = firstParaY() ?: Float.NEGATIVE_INFINITY
        log("R_G y0=$y0 after 3 s=$y1")
        assertTrue("auto-scroll did not move the text ($y0 → $y1)", y1 < y0 - 30f)
        repeat(3) { compose.onNodeWithTag("novel_as_faster", true).performClick(); repeat(3) { compose.mainClock.advanceTimeByFrame() } }
        val speed = compose.onNodeWithTag("novel_as_speed", true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text
        log("R_G speed label=$speed pref=${ctx.getSharedPreferences("novel_reader", 0).getInt("auto_speed", 0)}")
        assertEquals(6, ctx.getSharedPreferences("novel_reader", 0).getInt("auto_speed", 0))
        compose.onNodeWithTag("novel_as_stop", true).performClick(); repeat(10) { compose.mainClock.advanceTimeByFrame() }
        compose.mainClock.autoAdvance = true; compose.waitForIdle()
        SystemClock.sleep(500)
        val s1 = topParaLabel(); val a = firstParaY(); SystemClock.sleep(1_500); compose.waitForIdle(); val b = firstParaY()
        FirstRun.shot("r29r_g")
        log("R_G stopped top=$s1 a=$a b=$b")
        assertTrue("auto-scroll did not stop", !shown("novel_auto_bar") && a == b)
        log("RESULT_G PASS")
    }

    @Test fun h_novelPrefetchAndChapterList() {
        startNovel(); openNovel()
        compose.waitUntil(10_000) { requests.contains("/novel/three/2") }
        log("R_H requests=$requests")
        assertTrue("the next chapter was not fetched ahead", requests.contains("/novel/three/2"))
        compose.onNodeWithTag("novel_more", true).performClick(); compose.waitForIdle()
        compose.onNodeWithTag("novel_menu_chapters", true).performClick(); compose.waitForIdle()
        compose.waitUntil(5_000) { shown("novel_chapter_2") }
        FirstRun.shot("r29r_h_sheet")
        compose.onNodeWithTag("novel_chapter_2", true).performClick(); compose.waitForIdle()
        compose.waitUntil(20_000) { topParaLabel()?.startsWith("C3") == true }
        log("R_H title=${chapterTitle()} top=${topParaLabel()}")
        assertEquals("Chapter 3", chapterTitle())
        FirstRun.shot("r29r_h")
        log("RESULT_H PASS")
    }

    @Test fun i_novelDpadScrolls() {
        startNovel(); openNovel()
        val y0 = firstParaY() ?: error("first paragraph not shown")
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
        compose.waitForIdle(); SystemClock.sleep(800); compose.waitForIdle()
        val y1 = firstParaY() ?: Float.NEGATIVE_INFINITY
        FirstRun.shot("r29r_i")
        log("R_I y0=$y0 after DPAD_DOWN=$y1")
        assertTrue("D-pad down did not scroll the text ($y0 → $y1)", y1 < y0 - 200f)
        log("RESULT_I PASS")
    }

    /** #109 item 2: a fake engine ("ES:" + text) counts the calls; the real store and reader do the rest. */
    @Test fun k_novelTranslationIsKept() {
        startNovel()
        val calls = java.util.concurrent.atomic.AtomicInteger()
        val fake = object : dev.asfakul.yumeiro.sources.manga.MangaTlEngine {
            override fun ocr(bitmap: android.graphics.Bitmap, src: dev.asfakul.yumeiro.sources.manga.MangaTlPlan.Src, quality: dev.asfakul.yumeiro.sources.manga.MangaTranslate.Quality) = emptyList<dev.asfakul.yumeiro.sources.manga.MangaTlPlan.Box>()
            override fun ready(from: String, dst: String) = true
            override fun prepare(from: String, dst: String, wifiOnly: Boolean) {}
            override fun translate(texts: List<String>, from: String, dst: String): List<String> { calls.incrementAndGet(); return texts.map { "ES:$it" } }
            override fun close() {}
        }
        val tl = dev.asfakul.yumeiro.sources.manga.MangaTranslate
        val keepSettings = tl.settings(ctx); val keepFactory = tl.engineFactory
        try {
            tl.release(); tl.engineFactory = { fake }
            tl.save(ctx, keepSettings.copy(dst = "es"))
            dev.asfakul.yumeiro.sources.novel.NovelTranslations.delete(ctx, dev.asfakul.yumeiro.sources.novel.NovelTranslations.Key("yur29", "novel/three/1", "es"))
            fun texts(): List<String> = runCatching {
                compose.onAllNodes(hasAnyAncestor(hasTestTag("novel_text")), true).fetchSemanticsNodes()
                    .mapNotNull { it.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text }
            }.getOrDefault(emptyList())
            fun translatedShown() = texts().any { it.startsWith("ES:C1P1 ") }
            fun originalShown() = texts().let { t -> t.any { it.startsWith("C1P1 ") } && t.none { it.startsWith("ES:") } }
            openNovel()
            compose.onNodeWithTag("novel_translate", true).performClick()
            if (!tl.allowedOn(ctx)) {
                // A TV: ML Kit's terms exclude TVs, so the on-device engine is refused with a note (Google Translate on
                // a TV is test l). Nothing may be translated or saved.
                compose.waitUntil(10_000) {
                    compose.onAllNodes(hasTestTag("novel_tl_note"), true).fetchSemanticsNodes().isNotEmpty()
                }
                val saved = dev.asfakul.yumeiro.sources.novel.NovelTranslations.has(ctx, dev.asfakul.yumeiro.sources.novel.NovelTranslations.Key("yur29", "novel/three/1", "es"))
                log("R_K tv refused calls=${calls.get()} saved=$saved")
                assertTrue("a TV ran the on-device engine (${calls.get()} calls, saved=$saved)", calls.get() == 0 && !saved && !translatedShown())
                log("RESULT_K PASS (tv)")
                return
            }
            compose.waitUntil(20_000) { translatedShown() }
            compose.waitUntil(10_000) { dev.asfakul.yumeiro.sources.novel.NovelTranslations.has(ctx, dev.asfakul.yumeiro.sources.novel.NovelTranslations.Key("yur29", "novel/three/1", "es")) }
            val first = calls.get()
            log("R_K translated calls=$first")
            // Leave the reader and come back (a new reader, the chapter read again from the cache).
            novelKey++; compose.waitForIdle()
            runCatching { compose.waitUntil(20_000) { shown("novel_text") && translatedShown() } }
            SystemClock.sleep(1_000); compose.waitForIdle()
            log("R_K reopened calls=${calls.get()} shown=${translatedShown()}")
            FirstRun.shot("r29r_k_saved")
            assertTrue("re-opening translated the chapter again (${calls.get()} vs $first calls)", calls.get() == first && translatedShown())
            compose.onNodeWithTag("novel_more", true).performClick(); compose.waitForIdle()
            compose.onNodeWithTag("novel_menu_tl_delete", true).performClick(); compose.waitForIdle()
            compose.waitUntil(10_000) { originalShown() }
            val gone = !dev.asfakul.yumeiro.sources.novel.NovelTranslations.has(ctx, dev.asfakul.yumeiro.sources.novel.NovelTranslations.Key("yur29", "novel/three/1", "es"))
            log("R_K deleted file_gone=$gone original=${originalShown()}")
            assertTrue("the saved translation was not deleted", gone)
            log("RESULT_K PASS")
        } finally {
            tl.release(); tl.engineFactory = keepFactory; tl.save(ctx, keepSettings)
            dev.asfakul.yumeiro.sources.novel.NovelTranslations.delete(ctx, dev.asfakul.yumeiro.sources.novel.NovelTranslations.Key("yur29", "novel/three/1", "es"))
        }
    }

    /** #109 item 1: Google Translate picked in the reader's Aa panel translates the chapter (a local server stands in for Google). */
    @Test fun l_novelGoogleTranslate() {
        startNovel()
        val asked = java.util.concurrent.atomic.AtomicInteger()
        val server = mockwebserver3.MockWebServer()
        server.dispatcher = object : mockwebserver3.Dispatcher() {
            override fun dispatch(request: mockwebserver3.RecordedRequest): mockwebserver3.MockResponse {
                asked.incrementAndGet()
                val q = request.body?.utf8().orEmpty().substringAfter("q=").let { java.net.URLDecoder.decode(it, "UTF-8") }
                val out = q.split('\n').joinToString("\n") { "G:$it" }
                val body = org.json.JSONArray().put(org.json.JSONArray().put(org.json.JSONArray().put(out).put(q))).put(org.json.JSONObject.NULL).put("en")
                return mockwebserver3.MockResponse.Builder().body(body.toString()).build()
            }
        }
        server.start()
        val tl = dev.asfakul.yumeiro.sources.manga.MangaTranslate
        val online = dev.asfakul.yumeiro.sources.manga.MangaTlOnline
        val key = dev.asfakul.yumeiro.sources.novel.NovelTranslations.Key("yur29", "novel/three/1", "es")
        val keepSettings = tl.settings(ctx)
        try {
            online.googleBase = server.url("/translate_a/single").toString()
            tl.save(ctx, keepSettings.copy(dst = "es", engine = dev.asfakul.yumeiro.sources.manga.MangaTlEngineKind.MLKIT))
            dev.asfakul.yumeiro.sources.novel.NovelTranslations.delete(ctx, key)
            openNovel()
            compose.onNodeWithTag("novel_text_size", true).performClick(); compose.waitForIdle()
            compose.waitUntil(5_000) { shown("novel_tl_engine_google") }
            runCatching { compose.onNodeWithTag("novel_tl_engine_google", true).performScrollTo() }
            compose.onNodeWithTag("novel_tl_engine_google", true).performClick(); compose.waitForIdle()
            val picked = tl.settings(ctx).engine
            FirstRun.shot("r29r_l_engine")
            log("R_G picked=$picked")
            assertEquals(dev.asfakul.yumeiro.sources.manga.MangaTlEngineKind.GOOGLE, picked)
            compose.onNodeWithTag("novel_text_size", true).performClick(); compose.waitForIdle()
            compose.onNodeWithTag("novel_translate", true).performClick()
            fun texts(): List<String> = runCatching {
                compose.onAllNodes(hasAnyAncestor(hasTestTag("novel_text")), true).fetchSemanticsNodes()
                    .mapNotNull { it.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text }
            }.getOrDefault(emptyList())
            runCatching { compose.waitUntil(30_000) { texts().any { it.startsWith("G:C1P1 ") } } }
            val shownNow = texts().any { it.startsWith("G:C1P1 ") }
            SystemClock.sleep(500); FirstRun.shot("r29r_l_google")
            log("R_G requests=${asked.get()} translated=$shownNow")
            assertTrue("the chapter was not translated by Google (${asked.get()} requests)", shownNow && asked.get() >= 1)
            log("RESULT_G PASS")
        } finally {
            online.googleBase = dev.asfakul.yumeiro.sources.manga.MangaTlOnline.GOOGLE_BASE
            tl.save(ctx, keepSettings)
            dev.asfakul.yumeiro.sources.novel.NovelTranslations.delete(ctx, key)
            server.close()
        }
    }

    @Test fun j_novelReadAloud() {
        startNovel(); openNovel()
        compose.onNodeWithTag("novel_more", true).performClick(); compose.waitForIdle()
        compose.onNodeWithTag("novel_menu_tts", true).performClick(); compose.waitForIdle()
        var engine: Boolean? = null
        runCatching {
            compose.waitUntil(30_000) {
                when {
                    shown("novel_tts_para") -> { engine = true; true }
                    shown("novel_tl_note") && !shown("novel_tts_bar") -> { engine = false; true }
                    else -> false
                }
            }
        }
        FirstRun.shot("r29r_j")
        log("R_J TTS_ENGINE=${when (engine) { true -> "yes"; false -> "no"; null -> "timeout" }}")
        assertTrue("read aloud neither started nor said there is no voice engine", engine != null)
        if (engine == true) {
            compose.onNodeWithTag("novel_tts_pause", true).performClick(); compose.waitForIdle()
            compose.onNodeWithTag("novel_tts_stop", true).performClick(); compose.waitForIdle()
            assertTrue("the read-aloud bar did not close", !shown("novel_tts_bar"))
        }
        log("RESULT_J PASS")
    }

    // ---- r33 (carried r32 item 22): swipe left / right between chapters ------------------------------------
    private fun swipeOn(tag: String, leftward: Boolean) = compose.onNodeWithTag(tag, true).performTouchInput {
        val y = height * 0.45f
        val a = Offset(width * 0.9f, y); val b = Offset(width * 0.1f, y)
        swipe(if (leftward) a else b, if (leftward) b else a, durationMillis = 300)
    }

    @Test fun k_novelSwipeLeftNextChapterRightPrevious() {
        startNovel(); openNovel()
        assertEquals("Chapter 1", chapterTitle())
        swipeOn("novel_swipe", leftward = true); compose.waitForIdle()
        val next = runCatching { compose.waitUntil(20_000) { chapterTitle() == "Chapter 2" && topParaLabel()?.startsWith("C2") == true }; true }.getOrDefault(false)
        FirstRun.shot("r33_swipe_novel_next")
        log("R_K after swipe left title=${chapterTitle()} top=${topParaLabel()}")
        assertTrue("a swipe to the left did not open the next chapter (${chapterTitle()})", next)
        swipeOn("novel_swipe", leftward = false); compose.waitForIdle()
        val back = runCatching { compose.waitUntil(20_000) { chapterTitle() == "Chapter 1" }; true }.getOrDefault(false)
        log("R_K after swipe right title=${chapterTitle()}")
        assertTrue("a swipe to the right did not open the previous chapter (${chapterTitle()})", back)
        // A short sideways nudge does not turn the chapter.
        compose.onNodeWithTag("novel_swipe", true).performTouchInput { swipe(Offset(width * 0.55f, height * 0.45f), Offset(width * 0.45f, height * 0.45f), durationMillis = 600) }
        compose.waitForIdle(); SystemClock.sleep(1_500)
        assertEquals("a short nudge turned the chapter", "Chapter 1", chapterTitle())
        log("RESULT_K PASS")
    }

    private fun openSwipeManga() {
        pagesAsked.clear()
        MangaLibrary.load(ctx)
        SourceHub.publishManga("yu_r29_reader_bridge", listOf(provider))
        compose.setContent { FirstRun.AppBackground { Box(Modifier.fillMaxSize()) { MangaReaderScreen(provider.id, "r29://swipe", "R29 swipe", "r29://swipe/1", "R29 Chapter 1", onBack = {}) } } }
        compose.waitUntil(60_000) { pagesAsked.isNotEmpty() && (shown("reader_strip") || shown("reader_pager")) }
        SystemClock.sleep(2_000); compose.waitForIdle()
    }

    @Test fun l_mangaStripSwipeLeftNextChapterRightPrevious() {
        mangaPrefs(vertical = true, paged = null); openSwipeManga()
        log("R_L opened asked=$pagesAsked")
        swipeOn("reader_swipe", leftward = true); compose.waitForIdle()
        val next = runCatching { compose.waitUntil(20_000) { pagesAsked.lastOrNull() == "r29://swipe/2" }; true }.getOrDefault(false)
        FirstRun.shot("r33_swipe_manga_next")
        log("R_L after swipe left asked=$pagesAsked")
        assertTrue("strip: a swipe to the left did not open the next chapter ($pagesAsked)", next)
        SystemClock.sleep(1_500); compose.waitForIdle()
        swipeOn("reader_swipe", leftward = false); compose.waitForIdle()
        val back = runCatching { compose.waitUntil(20_000) { pagesAsked.lastOrNull() == "r29://swipe/1" && pagesAsked.size >= 3 }; true }.getOrDefault(false)
        log("R_L after swipe right asked=$pagesAsked")
        assertTrue("strip: a swipe to the right did not open the previous chapter ($pagesAsked)", back)
        log("RESULT_L PASS")
    }

    @Test fun m_mangaPagedSwipePastFirstPageIsPreviousChapter() {
        mangaPrefs(vertical = false, paged = "ltr"); pagesAsked.clear()
        MangaLibrary.load(ctx)
        SourceHub.publishManga("yu_r29_reader_bridge", listOf(provider))
        compose.setContent { FirstRun.AppBackground { Box(Modifier.fillMaxSize()) { MangaReaderScreen(provider.id, "r29://swipe", "R29 swipe", "r29://swipe/2", "R29 Chapter 2", onBack = {}) } } }
        compose.waitUntil(60_000) { pageOnScreen() != null }
        SystemClock.sleep(1_500); compose.waitForIdle()
        assertEquals("Page 1", pageOnScreen())
        // Pages still turn as before.
        swipeReader(leftward = true); compose.waitForIdle()
        assertTrue("paged: the swipe no longer turns the page", waitPage("Page 2"))
        swipeReader(leftward = false); compose.waitForIdle()
        assertTrue("paged: the swipe back no longer returns to page 1", waitPage("Page 1"))
        assertEquals("a page swipe changed the chapter ($pagesAsked)", listOf("r29://swipe/2"), pagesAsked.toList())
        // On the first page, swiping on towards the start opens the chapter before.
        swipeOn("reader_swipe", leftward = false); compose.waitForIdle()
        val prev = runCatching { compose.waitUntil(20_000) { pagesAsked.lastOrNull() == "r29://swipe/1" }; true }.getOrDefault(false)
        FirstRun.shot("r33_swipe_manga_paged_prev")
        log("R_M asked=$pagesAsked")
        assertTrue("paged: swiping past the first page did not open the previous chapter ($pagesAsked)", prev)
        log("RESULT_M PASS")
    }

    @After fun tearDown() {
        runCatching { SourceHub.remove("yu_r29_reader_bridge") }
        for (t in listOf("a", "b", "c", "d", "e", "swipe")) runCatching { MangaLibrary.remove(ctx, "${provider.id}|r29://$t") }
        if (::server.isInitialized) {
            runCatching { NovelSources.uninstall(ctx, "yur29") }
            runCatching { NovelSources.state.value.repos.filter { it.startsWith(base()) }.forEach { NovelSources.removeRepo(ctx, it) } }
            runCatching { NovelLibrary.forget(ctx, "yur29", "novel/three") }
            runCatching { server.close() }
        }
        ctx.getSharedPreferences("manga_reader", 0).edit().clear().commit()
    }
}
