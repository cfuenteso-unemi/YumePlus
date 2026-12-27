/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.util.Log
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.ui.components.CoverGridSkeleton
import dev.asfakul.yumeiro.ui.components.ReaderPageSkeleton
import dev.asfakul.yumeiro.ui.components.Skeletons
import dev.asfakul.yumeiro.ui.components.TextPageSkeleton
import dev.asfakul.yumeiro.ui.screens.sites.TelegramHomeSkeleton
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 22-Dec item 33: the loading states that were spinners are skeletons of their page, and each one stays hidden for the
 * shared delay (150–300 ms) so cached content never flashes one. Drawn on the device's real renderer. Log tag R72_SKEL.
 */
@RunWith(AndroidJUnit4::class)
class R72SkeletonsDeviceTest {
    @get:Rule val rule = createComposeRule()

    private var view: View? = null

    /** The host's pixels. captureToImage needs PixelCopy for windows (API 26); Android 7 TVs draw the view instead. */
    private fun pixels(): (Int, Int) -> Int {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val px = rule.onNodeWithTag("host").captureToImage().toPixelMap()
            return { x, y -> if (x < px.width && y < px.height) px[x, y].toArgb() else 0 }
        }
        rule.waitForIdle()
        val size = rule.onNodeWithTag("host").fetchSemanticsNode().size
        val bmp = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
        InstrumentationRegistry.getInstrumentation().runOnMainSync { view!!.draw(Canvas(bmp)) }
        return { x, y -> bmp.getPixel(x, y) }
    }

    private fun painted(tag: String): Boolean {
        val size = rule.onNodeWithTag("host").fetchSemanticsNode().size
        val px = pixels()
        val bg = px(0, 0)
        var diff = 0
        for (y in 0 until size.height step 8) for (x in 0 until size.width step 8) if (px(x, y) != bg) diff++
        Log.i("R72_SKEL", "$tag painted=$diff")
        return diff > 20
    }

    private fun check(tag: String, content: @Composable () -> Unit) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            view = LocalView.current
            MTPlayerTheme { Box(Modifier.fillMaxWidth().height(560.dp).background(Color.Black).testTag("host")) { content() } }
        }
        rule.mainClock.advanceTimeByFrame()
        assertTrue("$tag on screen", rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        rule.mainClock.advanceTimeBy(Skeletons.APPEAR_DELAY_MS - 60)
        assertTrue("$tag stays hidden before the delay", !painted("${tag}_early"))
        rule.mainClock.advanceTimeBy(Skeletons.FADE_MS + 200L)
        assertTrue("$tag shows after the delay", painted("${tag}_late"))
        Log.i("R72_SKEL", "RESULT $tag PASS")
    }

    @Test fun telegramConnecting() = check("tg_connecting") { TelegramHomeSkeleton(Modifier.testTag("tg_connecting")) }

    @Test fun trackedListGrid() = check("skeleton_grid") { CoverGridSkeleton() }

    @Test fun novelChapter() = check("skeleton_text") { TextPageSkeleton() }

    @Test fun mangaPage() = check("skeleton_page") { ReaderPageSkeleton() }
}
