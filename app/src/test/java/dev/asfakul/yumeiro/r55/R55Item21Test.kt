/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r55

import androidx.media3.common.C
import androidx.media3.common.Format
import dev.asfakul.yumeiro.player.MediaBadges
import dev.asfakul.yumeiro.ui.screens.video.ActionRowSize
import dev.asfakul.yumeiro.ui.screens.video.PlayerKit
import dev.asfakul.yumeiro.ui.screens.video.PlayerScreenshot
import dev.asfakul.yumeiro.ui.screens.video.PlayerScrim
import dev.asfakul.yumeiro.ui.screens.video.PlayerTimeLabels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** r55 item 21: the modern player overlay (round glass controls, title pill, badges, seek row, screenshot). */
class R55Item21Test {
    private fun src(path: String) = listOf("src/main/java/dev/asfakul/yumeiro/", "app/src/main/java/dev/asfakul/yumeiro/")
        .map { File(it + path) }.first { it.isFile }.readText()

    @Test fun everyControlIsACircle() {
        for (k in PlayerKit.Kind.values()) assertEquals("$k is round", k.tile / 2, k.radius)
        assertTrue("touch slot stays 48 dp", ActionRowSize.Width.value >= 48f && ActionRowSize.Height.value >= 48f)
        assertTrue("TV draws bigger", PlayerKit.scale(true) >= 1.2f && PlayerKit.scale(false) == 1f)
        val kit = src("ui/screens/video/PlayerKit.kt")
        assertTrue(kit.contains(".playerGlass(PlayerKit.Shape"))
    }

    @Test fun noDoubleContainers() {
        val kit = src("ui/screens/video/PlayerKit.kt")
        val tray = kit.substring(kit.indexOf("internal fun PlayerTray("), kit.indexOf("object PlayerTopReserve"))
        assertFalse("the tray draws nothing behind its circles", tray.contains(".background(") || tray.contains(".border("))
        val row = src("ui/screens/video/PlayerActionRow.kt")
        val body = row.substring(row.indexOf("fun VideoPlayerActionRow("), row.indexOf("class PlayerExtra("))
        assertFalse("no tray behind the action row", body.contains(".background(") || body.contains(".border("))
        val controls = src("ui/screens/video/VideoPlayerControls.kt")
        val time = controls.substring(controls.indexOf("internal fun PlayerTimeChip("), controls.indexOf("object PlayerTimeSize"))
        assertFalse("the time is plain text, no chip", time.contains(".background(") || time.contains(".border("))
    }

    @Test fun seekRowLabels() {
        assertEquals("01:05", PlayerTimeLabels.elapsed(65_000))
        assertEquals("-00:55  /  02:00", PlayerTimeLabels.right(65_000, 120_000))
        assertEquals("-00:00  /  02:00", PlayerTimeLabels.right(130_000, 120_000))
    }

    @Test fun mediaBadges() {
        val v = Format.Builder().setSampleMimeType("video/hevc").setWidth(1920).setHeight(1080)
            .setColorInfo(androidx.media3.common.ColorInfo.Builder().setLumaBitdepth(10).setColorTransfer(C.COLOR_TRANSFER_ST2084).build()).build()
        val a = Format.Builder().setSampleMimeType("audio/eac3").setChannelCount(6).build()
        assertEquals(listOf("1080p", "HEVC", "10-bit", "HDR10", "E-AC-3 5.1"), MediaBadges.of(v, a))
        assertEquals(listOf("720p", "H.264", "AAC 2.0"), MediaBadges.video(1280, 720, "video/avc", 8, Format.NO_VALUE) + MediaBadges.audio("audio/mp4a-latm", 2))
        assertEquals(listOf("4K"), MediaBadges.video(3840, 2160, null, Format.NO_VALUE, Format.NO_VALUE))
        assertEquals(null, MediaBadges.audio(null, Format.NO_VALUE))
        assertEquals(emptyList<String>(), MediaBadges.of(null, null))
    }

    @Test fun screenshot() {
        assertTrue(PlayerScreenshot.isBlankFrame(IntArray(144) { 0xFF000000.toInt() }))
        assertTrue("transparent = protected", PlayerScreenshot.isBlankFrame(IntArray(144)))
        assertFalse(PlayerScreenshot.isBlankFrame(IntArray(144) { if (it == 70) 0xFF303030.toInt() else 0xFF000000.toInt() }))
        val n = PlayerScreenshot.fileName("Show: name / Ep 3?", 0L)
        assertTrue(n, n.startsWith("Show_name_Ep_3_") && n.endsWith(".jpg") && !n.contains('/') && !n.contains(':'))
        assertTrue(PlayerScreenshot.fileName("", 0L).startsWith("Yumeiro_"))
        val modal = src("ui/screens/video/VideoPlayerModal.kt")
        assertTrue("phone only", modal.contains("if (!tvPlayer) PlayerTile(Icons.Rounded.PhotoCamera"))
    }

    @Test fun scrimLeavesTheMiddleClear() {
        assertTrue(PlayerScrim.TOP <= 0.65f && PlayerScrim.BOTTOM <= 0.75f)
        assertTrue(src("ui/screens/video/VideoPlayerModal.kt").contains(".background(PlayerScrim.brush)"))
    }
}
