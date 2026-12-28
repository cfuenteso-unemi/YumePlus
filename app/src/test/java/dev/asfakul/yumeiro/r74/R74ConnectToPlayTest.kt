/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r74

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 22-Dec item 76 B/C: offline, the detail page's Play reads "Connect to play" and is disabled unless the episode is
 * downloaded (savedCopy). Behaviour is proven on a device (connect-to-play device test); this guards the wiring.
 */
class R74ConnectToPlayTest {
    @Test fun detailPlayWaitsForTheConnection() {
        val src = File("src/main/java/dev/asfakul/yumeiro/ui/screens/online/OnlineDetailScreen.kt").readText()
        assertTrue(src.contains("val waitsForNet = !online && savedCopy("))
        assertTrue(src.contains("enabled = !waitsForNet"))
        assertTrue(src.contains("R.string.connect_to_play"))
        assertTrue("playOrSaved and the button share one download check", src.contains("val saved = savedCopy(d, version, index,"))
    }
}
