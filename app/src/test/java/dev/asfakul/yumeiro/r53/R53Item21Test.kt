/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r53

import androidx.compose.ui.unit.dp
import dev.asfakul.yumeiro.ui.screens.video.PlayerKit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** r53 item 21: the centre player controls are round translucent glass (D53-11). */
class R53Item21Test {
    private fun src(path: String) = listOf("src/main/java/dev/asfakul/yumeiro/", "app/src/main/java/dev/asfakul/yumeiro/")
        .map { File(it + path) }.first { it.isFile }.readText()

    @Test fun centreButtonsAreRoundGlass() {
        val k = PlayerKit.Kind.ROUND
        assertEquals("round: corner is half the tile", k.tile / 2, k.radius)
        assertEquals(52.dp, k.tile)
        assertTrue("translucent fill", PlayerKit.GlassFill.alpha in 0.08f..0.3f)
        assertTrue("translucent wash under it", PlayerKit.GlassScrim.alpha in 0.15f..0.45f)
        val controls = src("ui/screens/video/VideoPlayerControls.kt")
        assertTrue(controls.contains("kind = PlayerKit.Kind.ROUND"))
        assertTrue("play / pause shares the glass", controls.contains("PlayerKit.GlassFill") && controls.contains("PlayerKit.GlassRim"))
    }
}
