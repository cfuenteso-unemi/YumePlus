/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.util.Log
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.text.Cue
import androidx.media3.ui.PlayerView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.player.SubtitleFonts
import dev.asfakul.yumeiro.player.SubtitleStyle
import dev.asfakul.yumeiro.player.SubtitleStyleSettings
import dev.asfakul.yumeiro.ui.screens.video.SubtitleStyleEditor
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * 22-Dec item 18 on a real device: a .ttf from the phone is added (copied into the app, real family name), a
 * non-font is refused, the editor picks fonts, and captions really draw in the chosen font (pixels differ from the
 * default). Log tag YuR65Font; "R65_FONT PASS <step>".
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
class R65SubtitleFontDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val rule = createComposeRule()
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("YuR65Font", s)

    /** A real TrueType file from the phone, copied where the picker would hand it over. */
    private fun phoneFont(): File {
        val fonts = File("/system/fonts").listFiles().orEmpty().filter { it.extension.equals("ttf", true) && it.length() in 1..20_000_000 }
        val pick = fonts.firstOrNull { it.name.contains("Mono", true) } ?: fonts.firstOrNull { it.name.contains("Serif", true) } ?: fonts.first()
        return File(ctx.cacheDir, "Picked " + pick.name).also { pick.copyTo(it, overwrite = true) }
    }

    @After fun tidy() {
        SubtitleFonts.custom(ctx).forEach { SubtitleFonts.remove(ctx, it.id) }
        SubtitleStyleSettings.reset(ctx)
    }

    @Test fun a_addAPhoneFontAndRefuseANonFont() {
        val src = phoneFont()
        val r = SubtitleFonts.import(ctx, Uri.fromFile(src))
        assertTrue("import failed: ${r.exceptionOrNull()}", r.isSuccess)
        val f = r.getOrThrow()
        assertTrue("copied into the app", f.file?.isFile == true && f.file!!.parentFile == SubtitleFonts.dir(ctx))
        assertNotNull("real family name read from the file", f.family)
        assertTrue("listed", SubtitleFonts.custom(ctx).any { it.id == f.id })
        src.delete()
        assertTrue("stays after the original is gone", SubtitleFonts.find(ctx, f.id).id == f.id)
        val fake = File(ctx.cacheDir, "fake.ttf").apply { writeText("not a font") }
        val bad = SubtitleFonts.import(ctx, Uri.fromFile(fake))
        assertTrue("a text file is refused", bad.isFailure)
        assertEquals("nothing else saved", 1, SubtitleFonts.custom(ctx).size)
        log("R65_FONT PASS import family=${f.family} file=${f.file?.name} refused=${bad.exceptionOrNull()?.message}")
    }

    private fun render(pv: PlayerView, s: SubtitleStyle): IntArray {
        rule.runOnIdle { pv.setTag(R.id.subtitle_style_tag, null); SubtitleStyleSettings.applyTo(pv, s, null) }
        rule.waitForIdle()
        return rule.runOnIdle {
            val sv = pv.subtitleView!!
            val b = Bitmap.createBitmap(sv.width, sv.height, Bitmap.Config.ARGB_8888)
            sv.draw(Canvas(b))
            IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
        }
    }

    @Test fun b_captionsDrawInTheChosenFont() {
        val added = SubtitleFonts.import(ctx, Uri.fromFile(phoneFont())).getOrThrow()
        var view: PlayerView? = null
        rule.setContent { AndroidView(factory = { c -> PlayerView(c).also { view = it } }, modifier = Modifier.fillMaxSize()) }
        rule.waitForIdle()
        val pv = view!!
        rule.runOnIdle { pv.subtitleView!!.setCues(listOf(Cue.Builder().setText("Subtitles look like this 0123").build())) }
        rule.waitForIdle()
        val own = SubtitleStyle(followSystem = false)
        val def = render(pv, own)
        val again = render(pv, own)
        val mono = render(pv, own.copy(font = "monospace"))
        val file = render(pv, own.copy(font = added.id))
        assertTrue("captions drawn", def.any { it != 0 })
        assertTrue("the same font draws the same", def.contentEquals(again))
        assertFalse("Mono draws differently from Default", def.contentEquals(mono))
        assertFalse("the added font draws differently from Default", def.contentEquals(file))
        log("R65_FONT PASS render mono!=default file!=default")
    }

    @Test fun c_editorPicksAndRemovesFonts() {
        val added = SubtitleFonts.import(ctx, Uri.fromFile(phoneFont())).getOrThrow()
        SubtitleStyleSettings.init(ctx)
        rule.setContent { MTPlayerTheme { SubtitleStyleEditor() } }
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("sub_font_serif", true).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithTag("sub_font_serif", true).onFirst().also { runCatching { it.performScrollTo() } }.performClick(); rule.waitForIdle()
        assertEquals("serif", SubtitleStyleSettings.style.value.font)
        assertFalse("a font choice is the user's own style", SubtitleStyleSettings.style.value.followSystem)
        val tag = "sub_font_" + added.id.lowercase()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithTag(tag, true).onFirst().also { runCatching { it.performScrollTo() } }.performClick(); rule.waitForIdle()
        assertEquals(added.id, SubtitleStyleSettings.style.value.font)
        assertTrue("Add font offered", rule.onAllNodesWithTag("sub_font_add", true).fetchSemanticsNodes().isNotEmpty())
        FirstRun.shot("r65_font_editor")
        rule.onAllNodesWithTag("sub_font_remove", true).onFirst().also { runCatching { it.performScrollTo() } }.performClick()
        rule.waitUntil(10_000) { SubtitleStyleSettings.style.value.font == SubtitleFonts.DEFAULT }
        assertTrue("file removed", SubtitleFonts.custom(ctx).isEmpty())
        // Kept across restarts: the choice is saved.
        SubtitleStyleSettings.customise(ctx) { it.copy(font = "monospace") }
        assertEquals("monospace", ctx.getSharedPreferences("mt_subtitle_style", 0).getString("font", null))
        log("R65_FONT PASS editor")
    }
}
