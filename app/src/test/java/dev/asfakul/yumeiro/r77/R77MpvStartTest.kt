/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r77

import dev.asfakul.yumeiro.player.mpv.MpvOptions
import dev.asfakul.yumeiro.player.mpv.decodesInSoftware
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** r77 (run 51990788245): what made the first mpv video wait 8.6 s for its first frame. */
class R77MpvStartTest {
    @Test fun mpvsOwnScriptsAreOff() {
        val g = MpvOptions.global(lowEnd = true, caFile = "/x/cacert.pem")
        // The on-screen controller scanned every system font on the play thread right after the first frame.
        assertEquals("no", g["osc"])
        assertEquals("no", g["ytdl"])
        assertEquals("no", g["load-stats-overlay"])
        assertEquals("no", g["load-console"])
        assertEquals("no", g["load-auto-profiles"])
        // Subtitles still go through libass.
        assertEquals("yes", g["sub-ass"])
    }

    @Test fun aCodecAlreadyInSoftwareIsNotReloaded() {
        assertTrue("libmpv chose software (wmv2)", decodesInSoftware(false, "no"))
        assertTrue("the stall check switched", decodesInSoftware(true, "mediacodec-copy"))
        assertFalse("hardware decoder in use", decodesInSoftware(false, "mediacodec-copy"))
        assertFalse("no decoder yet", decodesInSoftware(false, ""))
        val wmv = MpvOptions.Playing(true, true, false, true, false, 0.0, decodesInSoftware(false, "no"))
        assertFalse(MpvOptions.hardwareStalled(wmv))
    }
}
