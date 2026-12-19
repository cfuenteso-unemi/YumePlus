/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.manga

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.intel.ai.AiModel
import dev.asfakul.yumeiro.intel.ai.AiPreset
import dev.asfakul.yumeiro.intel.ai.AiProvider
import dev.asfakul.yumeiro.intel.ai.AiReply
import dev.asfakul.yumeiro.intel.ai.AiRequest
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * r62 item 10 / 28 (manga lane): bubble grouping and reading order, online engines (Google's free endpoint on a local
 * server, Gemini / Groq through a fake provider), text style, OCR quality, retranslate without new OCR, and the
 * preload rules (data limit, Wi-Fi only, Stop).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class R62MangaTranslateTest {
    private lateinit var c: Context
    private var server: MockWebServer? = null
    private val ja = MangaTlPlan.Src.JA
    private fun box(l: Int, t: Int, r: Int, b: Int, text: String, lines: Int = 1) = MangaTlPlan.Box(l, t, r, b, text, lines)

    /** A page of two bubbles, right one first in manga order; each Japanese bubble read as two columns. */
    private class Fake : MangaTlEngine {
        var ocrCalls = 0
        var translated = 0
        override fun ocr(bitmap: Bitmap, src: MangaTlPlan.Src, quality: MangaTranslate.Quality): List<MangaTlPlan.Box> {
            ocrCalls++
            return listOf(
                // left bubble: こんにちは (two columns, right column first)
                MangaTlPlan.Box(130, 100, 160, 300, "こんにちは"),
                // right bubble, same row: ありがとう in two columns
                MangaTlPlan.Box(640, 110, 670, 260, "ござい"), MangaTlPlan.Box(675, 110, 705, 300, "ありがとう"),
            )
        }
        override fun ready(from: String, dst: String) = true
        override fun prepare(from: String, dst: String, wifiOnly: Boolean) {}
        override fun translate(texts: List<String>, from: String, dst: String): List<String> { translated++; return texts.map { "<$it>" } }
        override fun close() {}
    }
    private val fake = Fake()

    @Before fun setUp() {
        c = ApplicationProvider.getApplicationContext()
        MangaTranslate.release(); MangaTranslate.clear(c); MangaTranslate.resetCounts()
        MangaTranslate.engineFactory = { fake }
    }

    @After fun tearDown() {
        MangaTranslate.release(); MangaTranslate.clear(c)
        MangaTranslate.engineFactory = { MlKitTlEngine(it.applicationContext) }
        MangaTlOnline.googleBase = MangaTlOnline.GOOGLE_BASE; MangaTlOnline.providerForTests = null
        MangaTlKeys.setKey(c, MangaTlEngineKind.GEMINI, null)
        server?.close()
    }

    // region order and grouping

    @Test fun autoReadsJapaneseAndRightToLeftPagesRightToLeft() {
        assertEquals(MangaTlOrder.Dir.RTL, MangaTlOrder.resolve(MangaTlOrder.Dir.AUTO, "ja", pagedRtl = false))
        assertEquals(MangaTlOrder.Dir.RTL, MangaTlOrder.resolve(MangaTlOrder.Dir.AUTO, "en", pagedRtl = true))
        assertEquals(MangaTlOrder.Dir.LTR, MangaTlOrder.resolve(MangaTlOrder.Dir.AUTO, "ko", pagedRtl = false))
        assertEquals(MangaTlOrder.Dir.TTB, MangaTlOrder.resolve(MangaTlOrder.Dir.TTB, "ja", pagedRtl = true))
    }

    @Test fun rowsAreReadTopToBottomAndEachRowInTheChosenDirection() {
        val a = box(500, 100, 700, 200, "A") // top right
        val b = box(50, 120, 250, 210, "B") // top left, same row
        val cc = box(300, 500, 500, 600, "C") // second row
        val list = listOf(cc, b, a)
        assertEquals(listOf("A", "B", "C"), MangaTlOrder.boxes(list, MangaTlOrder.Dir.RTL).map { it.text })
        assertEquals(listOf("B", "A", "C"), MangaTlOrder.boxes(list, MangaTlOrder.Dir.LTR).map { it.text })
        assertEquals(listOf("A", "B", "C"), MangaTlOrder.boxes(list, MangaTlOrder.Dir.TTB).map { it.text })
    }

    @Test fun columnsOfOneBubbleJoinRightToLeftAndAFarCaptionStaysApart() {
        val right = box(675, 110, 705, 300, "ありがとう"); val left = box(640, 110, 670, 260, "ござい")
        val caption = box(100, 900, 400, 930, "効果音のような大きな文字", 1)
        val out = MangaTlOrder.group(listOf(left, caption, right), ja)
        assertEquals(2, out.size)
        val bubble = out.single { it.text.startsWith("あ") }
        assertEquals("ありがとうござい", bubble.text)
        assertEquals(640, bubble.l); assertEquals(705, bubble.r); assertEquals(2, bubble.lines)
    }

    @Test fun lettersOfVeryDifferentSizeAreNotJoined() {
        assertFalse(MangaTlOrder.sameBubble(box(0, 0, 200, 100, "BIG"), box(0, 100, 200, 120, "small")))
        assertTrue(MangaTlOrder.sameBubble(box(0, 0, 200, 20, "line one"), box(0, 24, 190, 44, "line two")))
    }

    // endregion
    // region page pipeline

    @Test fun pageBubblesComeInMangaOrderAndRetranslateReusesWhatOcrRead() = runBlocking {
        val bmp = Bitmap.createBitmap(800, 1000, Bitmap.Config.ARGB_8888)
        val s = MangaTranslate.Settings(true, "ja", "en", false)
        val first = MangaTranslate.page(c, "p1", listOf(bmp), s)
        assertEquals(listOf("<ありがとうござい>", "<こんにちは>"), first.map { it.text })
        assertEquals(1, MangaTranslate.ocrRuns); assertEquals(1, MangaTranslate.translateRuns)
        // cached: nothing runs again
        MangaTranslate.page(c, "p1", listOf(bmp), s)
        assertEquals(1, MangaTranslate.translateRuns)
        // retranslate: the translation runs again, the page is not read again
        MangaTranslate.forget(c, listOf("p1"), s)
        MangaTranslate.page(c, "p1", listOf(bmp), s)
        assertEquals(1, MangaTranslate.ocrRuns); assertEquals(2, MangaTranslate.translateRuns)
        // left-to-right order setting reverses the row
        val ltr = MangaTranslate.page(c, "p1", listOf(bmp), s.copy(order = MangaTlOrder.Dir.LTR))
        assertEquals(listOf("<こんにちは>", "<ありがとうござい>"), ltr.map { it.text })
        // another OCR quality reads the page again (different resolution)
        MangaTranslate.page(c, "p1", listOf(bmp), s.copy(quality = MangaTranslate.Quality.ACCURATE))
        assertEquals(2, MangaTranslate.ocrRuns)
    }

    @Test fun qualityScalesTheOcrImage() {
        assertEquals(0.5f, MangaTlPlan.ocrScale(4096, 2000, MangaTranslate.Quality.BALANCED.maxEdge), 0.001f)
        assertEquals(1280f / 4096, MangaTlPlan.ocrScale(4096, 2000, MangaTranslate.Quality.FAST.maxEdge), 0.001f)
        // small pages are read larger in Accurate (small text), never more than twice
        assertEquals(2f, MangaTlPlan.ocrScale(700, 1000, MangaTranslate.Quality.ACCURATE.maxEdge, MangaTranslate.Quality.ACCURATE.upscaleBelow), 0.001f)
        assertEquals(1f, MangaTlPlan.ocrScale(700, 1000, MangaTranslate.Quality.BALANCED.maxEdge, MangaTranslate.Quality.BALANCED.upscaleBelow), 0.001f)
    }

    @Test fun settingsKeepEngineQualityAndOrder() {
        val s = MangaTranslate.Settings(true, "ja", "ar", true, MangaTlEngineKind.GOOGLE, MangaTranslate.Quality.FAST, MangaTlOrder.Dir.TTB)
        MangaTranslate.save(c, s)
        val back = MangaTranslate.settings(c)
        assertEquals(MangaTlEngineKind.GOOGLE, back.engine); assertEquals(MangaTranslate.Quality.FAST, back.quality); assertEquals(MangaTlOrder.Dir.TTB, back.order)
        // the old four-value constructor (subtitles use it) still means on-device
        assertEquals(MangaTlEngineKind.MLKIT, MangaTranslate.Settings(true, "en", "ar", false).engine)
    }

    // endregion
    // region online engines

    @Test fun googleFreeEndpointGetsOnlyTheTextAndKeepsTheOrder() = runBlocking {
        val s = MockWebServer().also { server = it }
        val seen = java.util.Collections.synchronizedList(ArrayList<String>())
        s.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val q = request.body?.utf8().orEmpty().substringAfter("q=").let { java.net.URLDecoder.decode(it, "UTF-8") }
                seen += q + "|" + request.url.queryParameter("sl") + ">" + request.url.queryParameter("tl")
                val out = if (q == "こんにちは") "Hello" else "Thank you"
                return MockResponse.Builder().body("[[[\"$out\",\"$q\",null,null,1]],null,\"ja\"]").build()
            }
        }
        s.start()
        MangaTlOnline.googleBase = s.url("/translate_a/single").toString()
        val out = MangaTlOnline.translate(c, MangaTlEngineKind.GOOGLE, listOf("こんにちは", "ありがとう"), "ja", "en")
        assertEquals(listOf("Hello", "Thank you"), out)
        assertEquals(setOf("こんにちは|ja>en", "ありがとう|ja>en"), seen.toSet())
    }

    @Test fun googleAnswerSegmentsAreJoined() {
        assertEquals("Hello there.", MangaTlParse.parseGoogle("[[[\"Hello \",\"a\"],[\"there.\",\"b\"]],null,\"ja\"]"))
        assertEquals("", MangaTlParse.parseGoogle("[null]"))
    }

    @Test fun geminiWithTheOwnKeyGetsTheBubblesInOrderAndAWrongLengthIsAFailure() = runBlocking {
        var asked: AiRequest? = null
        var keyUsed = ""
        var answer = "{\"t\":[\"Thank you\",\"Hello\"]}"
        MangaTlOnline.providerForTests = { _ ->
            object : AiProvider {
                override val preset = AiPreset.GEMINI
                override suspend fun models(key: String) = emptyList<AiModel>()
                override suspend fun chat(key: String, request: AiRequest): AiReply { asked = request; keyUsed = key; return AiReply(answer, request.model) }
            }
        }
        MangaTlKeys.setKey(c, MangaTlEngineKind.GEMINI, "  test-key-not-real  ")
        assertTrue(MangaTlKeys.hasOwnKey(c, MangaTlEngineKind.GEMINI))
        val out = MangaTlOnline.translate(c, MangaTlEngineKind.GEMINI, listOf("ありがとう", "こんにちは"), "ja", "en")
        assertEquals(listOf("Thank you", "Hello"), out)
        assertEquals("test-key-not-real", keyUsed)
        val r = asked!!
        assertTrue(r.json)
        assertEquals(listOf("ありがとう", "こんにちは"), JSONObject(r.messages.single().text).getJSONArray("bubbles").let { a -> (0 until a.length()).map { a.getString(it) } })
        assertTrue(r.system.contains("Japanese") && r.system.contains("English") && r.system.contains("exactly 2"))
        answer = "{\"t\":[\"only one\"]}"
        assertTrue(runCatching { MangaTlOnline.translate(c, MangaTlEngineKind.GEMINI, listOf("a", "b"), "ja", "en") }.isFailure)
    }

    @Test fun listAnswersAreReadInEveryUsualShape() {
        assertEquals(listOf("a", "b"), MangaTlParse.parseList("{\"t\":[\"a\",\"b\"]}", 2))
        assertEquals(listOf("a", "b"), MangaTlParse.parseList("```json\n{\"translations\":[\"a\",\" b \"]}\n```", 2))
        assertEquals(listOf("a"), MangaTlParse.parseList("[\"a\"]", 1))
        assertNull(MangaTlParse.parseList("{\"t\":[\"a\"]}", 2))
        assertNull(MangaTlParse.parseList("not json", 1))
    }

    @Test fun engineWithoutKeyIsNotUsable() {
        MangaTlKeys.setKey(c, MangaTlEngineKind.GROQ, null)
        assertFalse(MangaTlKeys.usable(c, MangaTlEngineKind.GROQ))
        assertTrue(MangaTlKeys.usable(c, MangaTlEngineKind.GOOGLE))
        assertTrue(MangaTlKeys.usable(c, MangaTlEngineKind.MLKIT))
    }

    // endregion
    // region style

    @Test fun styleIsSavedAndReadBackAndKeepsTextReadable() {
        val s = MangaTlStyle.Style(MangaTlStyle.Font.NOTO_NASKH, 16, 20, 0xFFFFFFFF, 0xFFFFFFFF, 80, MangaTlStyle.Weight.BOLD, MangaTlStyle.Align.END)
        MangaTlStyle.save(c, s)
        assertEquals(s, MangaTlStyle.get(c))
        // white on white becomes black; on the art (no fill) the chosen colour stays
        assertEquals(0xFF000000, MangaTlStyle.readable(s))
        assertEquals(0xFFFFFFFF, MangaTlStyle.readable(s.copy(fillAlpha = 0)))
        assertEquals(MangaTlStyle.MIN_SP to 16, MangaTlStyle.sizeRange(s))
        assertEquals(MangaTlStyle.MIN_SP to 20, MangaTlStyle.sizeRange(s.copy(sizeSp = 0)))
        assertTrue(s.describe().contains("font=naskh") && s.describe().contains("weight=bold") && s.describe().contains("align=end"))
    }

    @Test fun arabicGetsItsOwnFontsAndOtherLanguagesDoNot() {
        val ar = MangaTlStyle.fontsFor("ar")
        assertTrue(MangaTlStyle.Font.NOTO_NASKH in ar && MangaTlStyle.Font.CAIRO in ar && MangaTlStyle.Font.DEFAULT in ar)
        assertFalse(MangaTlStyle.fontsFor("en").any { it.script != null })
        assertTrue(MangaTlStyle.Font.HIND_SILIGURI in MangaTlStyle.fontsFor("bn"))
    }

    // endregion
    // region preload rules

    private var images = 0
    private fun provider(size: Int) = object : MangaProvider {
        override val id = "yu_r62_preload_" + System.nanoTime()
        override val name = "preload"
        override val lang = "en"
        override val ecosystem = "test"
        override val nsfw = false
        override val supportsLatest = false
        override val baseUrl: String? = null
        override suspend fun popular(page: Int) = MangaListPage(emptyList(), false)
        override suspend fun latest(page: Int) = MangaListPage(emptyList(), false)
        override suspend fun search(query: String, page: Int) = MangaListPage(emptyList(), false)
        override suspend fun details(url: String) = MangaDetails(id, url, "t", null)
        override suspend fun chapters(url: String) = emptyList<MangaChapter>()
        override suspend fun pages(chapterUrl: String) = (0 until 3).map { MangaPageRef(it, "$chapterUrl/p$it", "$chapterUrl/i$it") }
        override suspend fun image(page: MangaPageRef): MangaImage { images++; return MangaImage(ByteArray(size), "image/png") }
    }
    private val chapters = (1..5).map { MangaChapter("/c/$it", "Ch $it") }

    @Test fun preloadStopsAtTheDataLimit() = runBlocking {
        MangaChapterPreload.run(c, provider(1000), chapters, limitBytes = 2500)
        assertEquals(3, images)
        val st = MangaChapterPreload.status.value!!
        assertEquals(MangaChapterPreload.Reason.LIMIT, st.stopped); assertFalse(st.running)
    }

    @Test fun preloadWaitsForWifiAndRunsAllWhenAllowed() = runBlocking {
        MangaChapterPreload.run(c, provider(10), chapters, allowed = { false })
        assertEquals(0, images)
        assertEquals(MangaChapterPreload.Reason.METERED, MangaChapterPreload.status.value!!.stopped)
        MangaChapterPreload.run(c, provider(10), chapters)
        assertEquals(15, images)
        assertEquals(MangaChapterPreload.Status(5, 5, 150, false), MangaChapterPreload.status.value)
    }

    @Test fun stopEndsTheRunningPreload() = runBlocking {
        val base = provider(10)
        val p = object : MangaProvider by base {
            override suspend fun image(page: MangaPageRef): MangaImage {
                if (page.url == "/c/2/p0") MangaChapterPreload.cancel()
                return base.image(page)
            }
        }
        MangaChapterPreload.run(c, p, chapters)
        val st = MangaChapterPreload.status.value!!
        assertEquals(MangaChapterPreload.Reason.CANCELLED, st.stopped)
        assertTrue("stopped in chapter 2, got $images images", images in 4..5)
    }

    @Test fun preloadLimitsAreTheOffered() {
        assertEquals(100, MangaReaderPrefs.preloadLimit(7))
        assertEquals(150, MangaReaderPrefs.preloadLimit(150))
    }

    // endregion
}
