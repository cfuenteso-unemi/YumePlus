/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r73

import dev.asfakul.yumeiro.ui.screens.splash.SplashGate
import dev.asfakul.yumeiro.ui.screens.splash.StartupAnimation
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** r73 item 53 (StreamLah #41): Settings › Look & feel › Opening animation off = no opening at all. */
class R73OpeningToggleTest {
    @After fun tearDown() { StartupAnimation.setForTest(true); SplashGate.resetForTest() }

    @Test fun offSkipsTheOpening() {
        SplashGate.resetForTest()
        StartupAnimation.setForTest(true)
        assertTrue("on by default: the opening plays", SplashGate.shouldShow(true))
        StartupAnimation.setForTest(false)
        assertFalse("off: straight to Home", SplashGate.shouldShow(true))
        StartupAnimation.setForTest(true)
        assertFalse("a just-picked profile still skips it", SplashGate.shouldShow(false))
        SplashGate.markPlayed()
        assertFalse("once per process as before", SplashGate.shouldShow(true))
    }
}
