package dev.asfakul.yumeiro.r72

import dev.asfakul.yumeiro.player.PlayerSettings
import dev.asfakul.yumeiro.player.PlayerSettings.StartOrientation
import dev.asfakul.yumeiro.ui.screens.video.PlayerOrientationRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** r72 item 49: the phone player opens in the chosen orientation. */
class R72StartOrientationTest {
    @Test fun a_oldSwitchMigrates() {
        assertEquals(StartOrientation.LANDSCAPE, PlayerSettings.startOrientationFrom(null, oldFullscreen = true))
        assertEquals(StartOrientation.PORTRAIT, PlayerSettings.startOrientationFrom(null, oldFullscreen = false))
        assertEquals(StartOrientation.VIDEO, PlayerSettings.startOrientationFrom("VIDEO", oldFullscreen = true))
        assertEquals("unknown stored value falls back", StartOrientation.LANDSCAPE, PlayerSettings.startOrientationFrom("bogus", true))
    }

    @Test fun b_matchVideo() {
        assertTrue(PlayerOrientationRule.matchVideo(StartOrientation.VIDEO, tv = false, minimized = false, width = 1920, height = 1080))
        assertFalse("upright stays portrait", PlayerOrientationRule.matchVideo(StartOrientation.VIDEO, false, false, 1080, 1920))
        assertFalse("square stays portrait", PlayerOrientationRule.matchVideo(StartOrientation.VIDEO, false, false, 1000, 1000))
        assertFalse("unknown size waits", PlayerOrientationRule.matchVideo(StartOrientation.VIDEO, false, false, 0, 0))
        assertFalse("TV is always full screen already", PlayerOrientationRule.matchVideo(StartOrientation.VIDEO, true, false, 1920, 1080))
        assertFalse("floating player never jumps", PlayerOrientationRule.matchVideo(StartOrientation.VIDEO, false, true, 1920, 1080))
        assertFalse("portrait mode ignores size", PlayerOrientationRule.matchVideo(StartOrientation.PORTRAIT, false, false, 1920, 1080))
    }

    @Test fun c_landscapeIsTheOldRule() {
        assertTrue(PlayerOrientationRule.startFullscreen(tv = false, minimized = false, setting = true))
        assertFalse(PlayerOrientationRule.startFullscreen(tv = false, minimized = false, setting = false))
    }
}
