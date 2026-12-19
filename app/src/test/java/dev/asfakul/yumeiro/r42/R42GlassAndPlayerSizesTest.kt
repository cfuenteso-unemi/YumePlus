/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r42

import androidx.compose.ui.unit.dp
import dev.asfakul.yumeiro.ui.components.YuSheetDefaults
import dev.asfakul.yumeiro.ui.screens.video.ActionRowSize
import dev.asfakul.yumeiro.ui.screens.video.PlayerKit
import dev.asfakul.yumeiro.ui.screens.video.ResumePillPlace
import dev.asfakul.yumeiro.ui.components.AppMessagePlace
import dev.asfakul.yumeiro.ui.screens.video.PlayerTimeSize
import dev.asfakul.yumeiro.ui.theme.GlassStyle.Strength
import dev.asfakul.yumeiro.ui.theme.ModalGlass
import dev.asfakul.yumeiro.ui.theme.Palettes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** r42: frosted modals blurred in the app (like the dock) and the player row at AnymeX's measures. */
@RunWith(RobolectricTestRunner::class)
class R42GlassAndPlayerSizesTest {
    private val main = File("src/main/java/dev/asfakul/yumeiro").takeIf { it.exists() } ?: File("app/src/main/java/dev/asfakul/yumeiro")
    private fun src(path: String) = File(main, path).readText()

    @Test fun a_frostedOnlyWithARealBlur() {
        assertTrue(ModalGlass.frosted(true, true, true, Strength.FROSTED, videoUp = false, testOff = false))
        assertFalse("no source", ModalGlass.frosted(true, false, true, Strength.FROSTED, false, false))
        assertFalse("blur off (Android 11, low RAM)", ModalGlass.frosted(true, true, false, Strength.FROSTED, false, false))
        assertFalse("Solid", ModalGlass.frosted(true, true, true, Strength.SOLID, false, false))
        assertFalse("a video picture on screen", ModalGlass.frosted(true, true, true, Strength.FROSTED, true, false))
        assertFalse("sheet opted out", ModalGlass.frosted(false, true, true, Strength.FROSTED, false, false))
    }

    /** Dark frosted sheets let about a fifth of the (blurred) page through, like the dock (0.78 glass, no dim). */
    @Test fun b_frostedSheetIsClearGlass() {
        for (p in listOf(Palettes.Dark, Palettes.Afterglow, Palettes.Midnight, Palettes.Evening)) {
            val a = YuSheetDefaults.container(p, true, null, Strength.FROSTED).alpha
            val through = (1f - YuSheetDefaults.glassDim(true, true)) * (1f - a)
            assertTrue("${p.scene}: ${"%.3f".format(through)} of the page shows through (glass $a)", through >= 0.15f)
            val dense = YuSheetDefaults.container(p, false, null, Strength.FROSTED).alpha
            assertTrue("${p.scene}: without blur the sheet is dense ($dense)", dense >= 0.9f)
        }
    }

    @Test fun c_blurIsTheAppsOwnEverywhere() {
        val act = src("MainActivity.kt")
        assertTrue(act.contains("LocalModalFrost provides modalFrost"))
        val sheet = src("ui/components/YuSheet.kt")
        // A sheet is its own window: it blurs its own copy of the page (PixelCopy), not a source in the app's window.
        assertTrue(sheet.contains("ModalGlass.snapshot(window)"))
        assertTrue(sheet.contains(".frostBackdrop(backdrop"))
        assertTrue(sheet.contains("BlurEffect(px, px"))
        assertFalse(sheet.contains("blurBehindRadius"))
        assertTrue(sheet.contains("containerColor = if (frosted) Color.Transparent else fill"))
        assertTrue(src("ui/screens/video/VideoPlayerModal.kt").contains("VideoOnScreenEffect()"))
        assertTrue(src("ui/screens/youtube/ShortsPlayer.kt").contains("VideoOnScreenEffect()"))
    }

    /**
     * AnymeX ControlButton (compact): 36 dp tile, 20 dp icon; time 14 sp semibold. r52 A11Y-PLAYER-1: the touch slot is
     * 48 dp wide (accessibility minimum, AccessibilityDeviceTest), not AnymeX's 42 dp pitch; the tile look is unchanged.
     */
    @Test fun d_playerRowAtAnymexMeasures() {
        // r55 item 21 (D55-i21): the tile is a 40 dp glass circle now (owner-approved redesign).
        assertEquals(40.dp, ActionRowSize.Tile)
        assertEquals(20.dp, ActionRowSize.Icon)
        assertEquals(48.dp, ActionRowSize.Width)
        assertFalse(src("ui/screens/video/VideoPlayerControls.kt").contains("slot = 42.dp"))
        assertTrue(ActionRowSize.Height >= 44.dp)
        assertEquals(14f, PlayerTimeSize.SP)
        assertTrue(src("ui/screens/video/VideoPlayerControls.kt").contains("fontFeatureSettings = \"tnum\""))
    }

    /** AnymeX's ControlButton sizes (compact / normal / primary), its play button and info chips. */
    @Test fun e_playerKitAtAnymexMeasures() {
        // r55 item 21 (D55-i21): every kind is a circle (corner = half the tile).
        assertEquals(40.dp, PlayerKit.Kind.COMPACT.tile); assertEquals(20.dp, PlayerKit.Kind.COMPACT.icon); assertEquals(20.dp, PlayerKit.Kind.COMPACT.radius)
        assertEquals(44.dp, PlayerKit.Kind.NORMAL.tile); assertEquals(24.dp, PlayerKit.Kind.NORMAL.icon); assertEquals(22.dp, PlayerKit.Kind.NORMAL.radius)
        assertEquals(44.dp, PlayerKit.Kind.PRIMARY.tile); assertEquals(24.dp, PlayerKit.Kind.PRIMARY.icon); assertEquals(22.dp, PlayerKit.Kind.PRIMARY.radius)
        assertEquals(80.dp, PlayerKit.PlaySize); assertEquals(42.dp, PlayerKit.PlayIcon); assertEquals(32.dp, PlayerKit.CenterGap)
        assertEquals(12f, PlayerKit.ChipText.value); assertEquals(14f, PlayerKit.TitleText.value)
        val controls = src("ui/screens/video/VideoPlayerControls.kt")
        assertTrue(controls.contains("kind = PlayerKit.Kind.PRIMARY"))
        assertTrue(controls.contains("Icons.AutoMirrored.Rounded.ArrowBackIos"))
    }

    /** No dot under an active action: its tint already says it is on. */
    @Test fun f_noActiveDot() {
        val row = src("ui/screens/video/PlayerActionRow.kt")
        assertFalse(row.contains("if (active) Box("))
        // r55 item 21: the player's controls are circles now (they were rounded squares, no circle, in r42).
        assertTrue(src("ui/screens/video/PlayerKit.kt").contains("CircleShape"))
    }

    /** The online / stream tools are compact icon tiles at the end of the top bar, not labelled pills under it. */
    @Test fun g_topToolsAreCompactTiles() {
        val online = src("ui/screens/online/OnlinePlayerUi.kt")
        assertFalse(online.contains("padding(top = 60.dp"))
        assertTrue(online.contains("PlayerBarTile(a.icon, a.label, a.tag, a.onClick)"))
        assertFalse(src("ui/screens/watch/StreamWatchPanel.kt").contains("padding(top = 60.dp"))
    }

    /** Toasts sit 10 dp over the dock, measured from the screen's bottom (no fixed 150 dp). */
    @Test fun h_toastsOverTheDock() {
        val app = src("ui/screens/MTPlayerApp.kt")
        assertFalse(app.contains("Dp(150f)"))
        assertTrue(app.contains("dockUnder -> tabBottomH + dev.asfakul.yumeiro.ui.components.AppMessagePlace.GAP"))
        assertEquals(10.dp, AppMessagePlace.GAP)
    }

    /** The resume notice is small and centred, drawn after the overlay, under the play button while controls show. */
    @Test fun i_resumePillSmallAndCentred() {
        val modal = src("ui/screens/video/VideoPlayerModal.kt")
        val pill = modal.indexOf("ResumePill(")
        val overlay = modal.indexOf("overlay?.invoke(")
        assertTrue("drawn after the overlay", pill > overlay && overlay > 0)
        assertTrue(modal.substring(pill, pill + 800).contains(".align(Alignment.Center)"))
        assertTrue(ResumePillPlace.Height <= 34.dp)
        assertTrue("clears the 80 dp play button", ResumePillPlace.Drop >= 40.dp + ResumePillPlace.Height / 2 + 8.dp)
    }

    /** A long sheet stops under the status bar, never at the top bezel. */
    @Test fun j_sheetStopsUnderTheStatusBar() {
        assertEquals(800.dp - 24.dp - YuSheetDefaults.TopGap, YuSheetDefaults.maxHeight(800.dp, 24.dp))
        assertTrue(YuSheetDefaults.TopGap >= 32.dp)
        assertEquals(0.dp, YuSheetDefaults.maxHeight(0.dp, 24.dp))
        assertTrue(src("ui/components/YuSheet.kt").contains("Modifier.heightIn(max = maxH)"))
    }
}
