/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.player.SubtitleStyle
import dev.asfakul.yumeiro.player.SubtitleStyleSettings
import dev.asfakul.yumeiro.ui.screens.video.SubtitleStyleDialog
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r72 item 49 (StreamLah #32): the caption style dialog offers sizes below 60 %. Every size chip is reachable (the row
 * scrolls), 40 % is picked, and it is what the player gets and what is saved.
 * Log tag R72CAP: R72CAP_RESULT <part> PASS, RESULT PASS.
 */
@RunWith(AndroidJUnit4::class)
class R72CaptionSizeDeviceTest {
    @get:Rule val rule = createComposeRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private var was = SubtitleStyle()

    @Before fun setUp() { SubtitleStyleSettings.init(ctx); was = SubtitleStyleSettings.style.value }
    @After fun tearDown() { SubtitleStyleSettings.set(ctx, was) }

    @Test fun smallCaptionSizesCanBePicked() {
        rule.setContent { MTPlayerTheme { SubtitleStyleDialog(onDismiss = {}) } }
        val n = SubtitleStyle.SIZES.size
        assertEquals("eight sizes", 8, n)
        for (i in 0 until n) assertTrue("chip $i shown", rule.onAllNodesWithTag("sub_size_$i", true).fetchSemanticsNodes().isNotEmpty())
        Log.i("R72CAP", "R72CAP_RESULT chips PASS sizes=${SubtitleStyle.SIZES}")
        rule.onNodeWithTag("sub_size_${n - 1}").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(2f, SubtitleStyleSettings.style.value.size, 0.001f)
        rule.onNodeWithTag("sub_size_0").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("sub_size_0").assertIsSelected()
        assertEquals("40 % reaches the player", 0.4f, SubtitleStyleSettings.style.value.size, 0.001f)
        assertEquals("40 % is saved", 0.4f, ctx.getSharedPreferences("mt_subtitle_style", 0).getFloat("size", -1f), 0.001f)
        Log.i("R72CAP", "R72CAP_RESULT pick PASS")
        Log.i("R72CAP", "RESULT PASS")
    }
}
