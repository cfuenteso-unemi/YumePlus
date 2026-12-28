/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r75

import dev.asfakul.yumeiro.ui.theme.LiquidGlass
import dev.asfakul.yumeiro.ui.theme.LiquidGlass.Tier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** r75 (owner, 25 Dec): keep the blur, but light on 4 GB / weak-GPU phones; a sheet blurs its copy once. */
class GlassTierTest {
    private val gib = 1L shl 30

    @Test fun fourGbPhonesAreLite() {
        assertEquals(Tier.LITE, LiquidGlass.tier(lowEnd = false, totalMemBytes = (3.7 * gib).toLong(), osBlur = true, powerSave = false))
        assertEquals(Tier.FULL, LiquidGlass.tier(lowEnd = false, totalMemBytes = 6 * gib, osBlur = true, powerSave = false))
    }

    @Test fun lowEndWeakGpuAndSaverAreLite() {
        assertEquals(Tier.LITE, LiquidGlass.tier(lowEnd = true, totalMemBytes = 8 * gib, osBlur = true, powerSave = false))
        assertEquals(Tier.LITE, LiquidGlass.tier(lowEnd = false, totalMemBytes = 8 * gib, osBlur = false, powerSave = false))
        assertEquals(Tier.LITE, LiquidGlass.tier(lowEnd = false, totalMemBytes = 8 * gib, osBlur = true, powerSave = true))
        // Unknown memory (0) alone does not demote.
        assertEquals(Tier.FULL, LiquidGlass.tier(lowEnd = false, totalMemBytes = 0, osBlur = true, powerSave = false))
    }

    @Test fun liteBlursASmallerCopy() {
        assertTrue(LiquidGlass.LITE_INPUT_SCALE < LiquidGlass.INPUT_SCALE)
        assertTrue(LiquidGlass.LITE_FIRST_BLUR_MS in 500L..3_000L)
    }

    @Test fun sheetBlursItsCopyOnceNotEveryFrame() {
        val src = File("src/main/java/dev/asfakul/yumeiro/ui/components/YuSheet.kt").readText()
        val body = src.substring(src.indexOf("private fun Modifier.frostBackdrop("))
        // The last onDrawBehind is the per-frame draw (the first one is the plain fallback before a snapshot exists).
        val end = body.indexOf("drawRect(fill)")
        val draw = body.substring(body.lastIndexOf("onDrawBehind {", end), end)
        assertTrue("the per-frame draw paints the recorded layer", draw.contains("drawLayer(layer)"))
        assertTrue("the layer is recorded once, in the cache block", body.substring(0, body.lastIndexOf("onDrawBehind {", end)).contains("layer.record("))
        assertFalse("the blurred layer must not be recorded inside onDrawBehind (re-blur per frame)", draw.contains(".record"))
    }
}
