/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

import dev.asfakul.yumeiro.player.mpv.MpvOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 22-Dec item 18: font file checks, safe names and libmpv's font options. */
class SubtitleFontsTest {
    @Test fun fontMagic() {
        assertTrue(FontFile.isFontMagic(byteArrayOf(0, 1, 0, 0)))
        assertTrue(FontFile.isFontMagic("OTTO".toByteArray()))
        assertTrue(FontFile.isFontMagic("ttcf".toByteArray()))
        assertFalse(FontFile.isFontMagic("PK\u0003\u0004".toByteArray()))
        assertFalse(FontFile.isFontMagic(byteArrayOf(0, 1)))
    }

    @Test fun safeNames() {
        assertEquals("My Font.ttf", SubtitleFonts.safeName("My Font.ttf"))
        assertEquals("Noto.OTF", SubtitleFonts.safeName("/x/y/Noto.OTF"))
        assertEquals("passwd.ttf", SubtitleFonts.safeName("../../etc/passwd"))
        assertEquals("font.ttf", SubtitleFonts.safeName(""))
        assertEquals("a_b.ttf", SubtitleFonts.safeName("a*b.ttf"))
    }

    @Test fun mpvFontOptions() {
        assertEquals(mapOf("sub-font" to "sans-serif", "sub-ass-style-overrides" to ""), MpvOptions.subtitleFont(null))
        assertEquals(mapOf("sub-font" to "Comic Neue", "sub-ass-style-overrides" to "FontName=Comic Neue"), MpvOptions.subtitleFont("Comic Neue"))
        assertEquals("FontName=A B", MpvOptions.subtitleFont("A,B")["sub-ass-style-overrides"])
    }

    @Test fun styleKeepsTheFont() {
        assertEquals(SubtitleFonts.DEFAULT, SubtitleStyle().font)
        assertEquals("serif", SubtitleStyleSettings.sanitize(SubtitleStyle(font = "serif")).font)
    }
}
