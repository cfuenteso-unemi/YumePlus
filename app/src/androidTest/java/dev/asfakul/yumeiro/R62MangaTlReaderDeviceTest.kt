/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Rect
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.manga.MangaChapter
import dev.asfakul.yumeiro.sources.manga.MangaDetails
import dev.asfakul.yumeiro.sources.manga.MangaImage
import dev.asfakul.yumeiro.sources.manga.MangaListPage
import dev.asfakul.yumeiro.sources.manga.MangaPageLoad
import dev.asfakul.yumeiro.sources.manga.MangaPageRef
import dev.asfakul.yumeiro.sources.manga.MangaProvider
import dev.asfakul.yumeiro.sources.manga.MangaTlOrder
import dev.asfakul.yumeiro.sources.manga.MangaTlPlan
import dev.asfakul.yumeiro.sources.manga.MangaTlStyle
import dev.asfakul.yumeiro.sources.manga.MangaTranslate
import dev.asfakul.yumeiro.ui.screens.manga.MangaReaderScreen
import dev.asfakul.yumeiro.ui.screens.manga.TlStyleKey
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.util.concurrent.atomic.AtomicInteger

/**
 * r62 item 10 on the device, with real ML Kit (on-device OCR and translation; the ja→en pack is downloaded once, then
 * nothing leaves the phone). Page: assets/manga/tl_page.png (こんにちは top panel, ありがとう bottom panel).
 *  a: ML Kit offline engine: both bubbles in reading order; the two bubbles side by side follow RTL / LTR / Auto.
 *  b: Text style: changes show on the preview at once and not on the page; Apply puts them on the page and saves them.
 *  c: Retranslate this page and the whole chapter, and Original / translation: the translation runs again (or the
 *     original shows) without the source being asked for the image again and without decoding it again; OCR is not
 *     run again either.
 *  d: TV: Translate pages is not offered (ML Kit on TV is outside its terms; owner decision ADR-044).
 * Log tag R62TLR: RESULT_<x> PASS.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class R62MangaTlReaderDeviceTest {
    @get:Rule val compose = createComposeRule()
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private fun log(s: String) = Log.i("R62TLR", s)
    private val bytes by lazy { InstrumentationRegistry.getInstrumentation().context.assets.open("manga/tl_page.png").use { it.readBytes() } }
    private val page by lazy { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }
    private val s = MangaTranslate.Settings(true, "ja", "en", false)
    private val tv get() = Edition.isTv

    private val images = AtomicInteger(0)
    private val run = System.nanoTime()
    private val fake = object : MangaProvider {
        override val id = "yu_test_r62_tl"
        override val name = "R62 TL source"
        override val lang = "ja"
        override val ecosystem = "test"
        override val nsfw = false
        override val supportsLatest = false
        override val baseUrl: String? = null
        override suspend fun popular(page: Int) = MangaListPage(emptyList(), false)
        override suspend fun latest(page: Int) = MangaListPage(emptyList(), false)
        override suspend fun search(query: String, page: Int) = MangaListPage(emptyList(), false)
        override suspend fun details(url: String) = MangaDetails(id, url, "R62", null)
        override suspend fun chapters(url: String) = listOf(MangaChapter("$url/1", "R62 Chapter 1", 1f))
        override suspend fun pages(chapterUrl: String) = listOf(MangaPageRef(0, "$chapterUrl/p0", "r62tl-$run://tl_page"))
        override suspend fun image(page: MangaPageRef): MangaImage { images.incrementAndGet(); return MangaImage(bytes, "image/png") }
    }

    @After fun tearDown() {
        runCatching { SourceHub.remove("yu_r62_tl_bridge") }
        MangaTranslate.save(ctx, s.copy(on = false))
        MangaTlStyle.save(ctx, MangaTlStyle.Style())
        MangaTranslate.release()
    }

    private fun summary(out: List<MangaTlPlan.Bubble>) = out.map { it.source + " -> " + it.text }
    private fun greeting(t: String) = t.lowercase().let { l -> listOf("hello", "good afternoon", "good day", "hi").any { g -> Regex("\\b$g\\b").containsMatchIn(l) } }

    @Test fun a_mlkitOfflineReadsTheRealPageInOrder() = runBlocking<Unit> {
        assumeTrue("TV has no Translate pages (see d)", !tv)
        MangaTranslate.clear(ctx)
        assertTrue("ja→en pack: ${MangaTranslate.prepare(ctx, s).exceptionOrNull()}", MangaTranslate.prepare(ctx, s).isSuccess)
        val out = MangaTranslate.page(ctx, "r62|tl_page|mlkit", listOf(page), s)
        log("A page=${summary(out)}")
        assertEquals("two bubbles: ${summary(out)}", 2, out.size)
        assertTrue("top panel first: ${summary(out)}", "にちは" in out[0].source && greeting(out[0].text))
        assertTrue("then ありがとう: ${summary(out)}", "がとう" in out[1].source && "thank" in out[1].text.lowercase())
        val side = Bitmap.createBitmap(1000, 600, Bitmap.Config.ARGB_8888).also { b ->
            val cv = Canvas(b); cv.drawColor(android.graphics.Color.WHITE)
            cv.drawBitmap(page, Rect(55, 65, 465, 275), Rect(20, 150, 430, 360), null)
            cv.drawBitmap(page, Rect(295, 635, 745, 865), Rect(530, 140, 980, 370), null)
        }
        val rtl = MangaTranslate.page(ctx, "r62|side|mlkit", listOf(side), s.copy(order = MangaTlOrder.Dir.RTL))
        val ltr = MangaTranslate.page(ctx, "r62|side|mlkit", listOf(side), s.copy(order = MangaTlOrder.Dir.LTR))
        val auto = MangaTranslate.page(ctx, "r62|side|mlkit", listOf(side), s)
        log("A rtl=${summary(rtl)} ltr=${summary(ltr)} auto=${summary(auto)}")
        assertTrue("RTL: right bubble first: ${summary(rtl)}", rtl.size == 2 && "がとう" in rtl[0].source)
        assertTrue("LTR: left bubble first: ${summary(ltr)}", ltr.size == 2 && "にちは" in ltr[0].source)
        assertTrue("Auto on Japanese = RTL: ${summary(auto)}", "がとう" in auto[0].source)
        log("RESULT_A PASS")
    }

    // region reader helpers

    private fun nodes(prefix: String): List<SemanticsNode> = runCatching {
        compose.onAllNodes(SemanticsMatcher("tag starts with $prefix") { it.config.getOrElseNullable(SemanticsProperties.TestTag) { null }?.startsWith(prefix) == true }, useUnmergedTree = true).fetchSemanticsNodes()
    }.getOrDefault(emptyList())
    private fun shown(tag: String) = nodes(tag).any { it.config.getOrElseNullable(SemanticsProperties.TestTag) { null } == tag }
    private fun styleOf(tag: String): String = nodes(tag).first { it.config.getOrElseNullable(SemanticsProperties.TestTag) { null } == tag }.config.getOrElse(TlStyleKey) { "" }
    private fun boxes() = nodes("tl_box_0_")

    /** Semantic click: works while a dialog is up and on the low-RAM image where touch injection failed (run 50464976309). */
    private fun tap(tag: String) {
        compose.waitUntil(10_000) { shown(tag) }
        runCatching { compose.onNodeWithTag(tag, true).performScrollTo() }
        compose.onNodeWithTag(tag, true).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
    }

    /** The reader's menu hides while reading; a tap in the middle brings it back. */
    private fun menu() {
        if (!shown("reader_translate")) compose.onNodeWithTag("manga_reader", true).performTouchInput { click(androidx.compose.ui.geometry.Offset(width * 0.5f, height * 0.5f)) }
        compose.waitUntil(5_000) { shown("reader_translate") }
    }

    private fun openReader() {
        ctx.getSharedPreferences("manga_reader", 0).edit().putBoolean("vertical", false).commit()
        MangaTranslate.save(ctx, s)
        SourceHub.publishManga("yu_r62_tl_bridge", listOf(fake))
        compose.setContent { FirstRun.AppBackground { Box(Modifier.fillMaxSize()) { MangaReaderScreen(fake.id, "r62tl://m", "R62", "r62tl://m/1", "R62 Chapter 1", onBack = {}) } } }
        compose.waitUntil(240_000) { boxes().size >= 2 }
    }

    // endregion

    @Test fun b_stylePreviewChangesOnlyOnApply() {
        assumeTrue(!tv)
        MangaTlStyle.save(ctx, MangaTlStyle.Style())
        openReader()
        val before = styleOf("tl_box_0_0")
        log("B page style before=$before")
        assertTrue(before.contains("weight=medium") && before.contains("size=0"))
        menu(); tap("reader_translate"); tap("tl_style_open")
        tap("tl_weight_bold"); tap("tl_size_16"); tap("tl_fill_FFFFF8E1"); tap("tl_align_start")
        val preview = styleOf("tl_preview")
        log("B preview=$preview page=${styleOf("tl_box_0_0")}")
        assertTrue("preview shows the choice: $preview", preview.contains("weight=bold") && preview.contains("size=16") && preview.contains("fill=FFFFF8E1") && preview.contains("align=start"))
        assertEquals("the page waits for Apply", before, styleOf("tl_box_0_0"))
        FirstRun.shot("r62_tl_preview")
        tap("tl_style_apply")
        compose.waitUntil(5_000) { styleOf("tl_box_0_0").contains("weight=bold") }
        val after = styleOf("tl_box_0_0")
        log("B page style after=$after")
        assertTrue("page uses the applied style: $after", after.contains("size=16") && after.contains("fill=FFFFF8E1") && after.contains("align=start"))
        assertEquals(MangaTlStyle.Weight.BOLD, MangaTlStyle.get(ctx).weight)
        tap("tl_done")
        FirstRun.shot("r62_tl_applied")
        // Cancel keeps the style.
        menu(); tap("reader_translate"); tap("tl_style_open"); tap("tl_weight_normal"); tap("tl_style_cancel"); tap("tl_done")
        assertTrue("Cancel kept the style", styleOf("tl_box_0_0").contains("weight=bold"))
        log("RESULT_B PASS")
    }

    @Test fun c_retranslateAndOriginalNeverReloadTheImage() {
        assumeTrue(!tv)
        MangaTranslate.clear(ctx) // the first translation reads the page (OCR kept in memory), as in real reading
        openReader()
        Thread.sleep(1_000)
        val img0 = images.get(); val dec0 = MangaPageLoad.pagesDecoded
        val ocr0 = MangaTranslate.ocrRuns; val tr0 = MangaTranslate.translateRuns
        log("C start images=$img0 decodes=$dec0 ocr=$ocr0 translate=$tr0")
        menu(); tap("reader_translate"); tap("tl_redo_page")
        compose.waitUntil(60_000) { MangaTranslate.translateRuns > tr0 && boxes().size >= 2 }
        val tr1 = MangaTranslate.translateRuns
        log("C after page: images=${images.get()} decodes=${MangaPageLoad.pagesDecoded} ocr=${MangaTranslate.ocrRuns} translate=$tr1")
        tap("tl_redo_chapter")
        compose.waitUntil(60_000) { MangaTranslate.translateRuns > tr1 && boxes().size >= 2 }
        tap("tl_done")
        log("C after chapter: images=${images.get()} decodes=${MangaPageLoad.pagesDecoded} ocr=${MangaTranslate.ocrRuns} translate=${MangaTranslate.translateRuns}")
        assertEquals("the source was asked for the image again", img0, images.get())
        assertEquals("the page image was decoded again", dec0, MangaPageLoad.pagesDecoded)
        assertEquals("OCR ran again (only the translation should)", ocr0, MangaTranslate.ocrRuns)
        // Original / translation.
        val tr2 = MangaTranslate.translateRuns
        menu(); tap("reader_tl_original")
        compose.waitUntil(5_000) { boxes().isEmpty() }
        FirstRun.shot("r62_tl_original")
        tap("reader_tl_original")
        compose.waitUntil(5_000) { boxes().size >= 2 }
        assertEquals("showing the translation again translated again", tr2, MangaTranslate.translateRuns)
        assertEquals(img0, images.get()); assertEquals(dec0, MangaPageLoad.pagesDecoded)
        log("RESULT_C PASS")
    }

    @Test fun d_tvDoesNotOfferTranslation() {
        assumeTrue("phone: covered by a–c", tv)
        assertFalse(MangaTranslate.allowedOn(ctx))
        MangaTranslate.save(ctx, s)
        SourceHub.publishManga("yu_r62_tl_bridge", listOf(fake))
        compose.setContent { FirstRun.AppBackground { Box(Modifier.fillMaxSize()) { MangaReaderScreen(fake.id, "r62tl://m", "R62", "r62tl://m/1", "R62 Chapter 1", onBack = {}) } } }
        compose.waitUntil(60_000) { runCatching { compose.onAllNodes(SemanticsMatcher("page") { n -> n.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }.any { it.startsWith("Page ") } }, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false) }
        Thread.sleep(3_000)
        assertFalse("Translate pages offered on TV", shown("reader_translate"))
        assertTrue("translated boxes on TV", boxes().isEmpty())
        log("RESULT_D PASS")
    }
}
