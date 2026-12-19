/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r53

import dev.asfakul.yumeiro.online.BackgroundLoad
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** r53 item 15: a screenless foreground update check counts as settled; nothing else changes. */
class R53Item15Test {
    @Test fun screenlessForegroundCheckLoadsHeldPlugins() {
        assertTrue(BackgroundLoad.settledFor(settled = false, checkInForeground = true, noScreen = true))
        val settled = BackgroundLoad.settledFor(false, true, true)
        assertFalse(BackgroundLoad.holdBack(background = false, settled = settled) { true })
    }

    @Test fun otherwiseTheOldRulesStay() {
        assertFalse("a screen is opening: wait for it to settle", BackgroundLoad.settledFor(false, true, noScreen = false))
        assertFalse("no foreground check", BackgroundLoad.settledFor(false, false, true))
        assertTrue(BackgroundLoad.settledFor(true, false, false))
        assertTrue("background process still waits", BackgroundLoad.holdBack(background = true, settled = true) { true })
    }
}
