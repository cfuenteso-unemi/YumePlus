/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.video

import org.junit.Assert.assertEquals
import org.junit.Test

/** r73 item 55 (StreamLah #47): Swipe between episodes on/off. */
class R73SwipeEpisodesTest {
    @Test fun on_isTheOldBehaviour() {
        assertEquals(VerticalMode.Swipe.NEXT, VerticalMode.swipeUp(hasNext = true, locked = false, episodes = true))
        assertEquals(VerticalMode.Swipe.PREVIOUS, VerticalMode.swipeDown(hasPrevious = true, locked = false, episodes = true))
        assertEquals(VerticalMode.Swipe.LEAVE, VerticalMode.swipeDown(hasPrevious = false, locked = false, episodes = true))
        assertEquals("default stays on", VerticalMode.Swipe.NEXT, VerticalMode.swipeUp(hasNext = true, locked = false))
    }

    @Test fun off_noEpisodeSwipes() {
        assertEquals(VerticalMode.Swipe.NONE, VerticalMode.swipeUp(hasNext = true, locked = false, episodes = false))
        assertEquals(VerticalMode.Swipe.NONE, VerticalMode.swipeDown(hasPrevious = true, locked = false, episodes = false))
        assertEquals(VerticalMode.Swipe.NONE, VerticalMode.swipeDown(hasPrevious = false, locked = false, episodes = false))
    }

    @Test fun off_centreSwipesAreBrightnessOrVolume() {
        // With no swipe up / down handler (what "off" gives the overlay), a centre drag is brightness / volume.
        assertEquals(DragMode.VOLUME, DragRule.pick(false, 0f, -80f, 500f, 1000f, swipeDown = false, swipeUp = false))
        assertEquals(DragMode.BRIGHTNESS, DragRule.pick(false, 0f, 80f, 450f, 1000f, swipeDown = false, swipeUp = false))
        assertEquals("on: up in the centre is the episode swipe", DragMode.SWIPE_UP, DragRule.pick(false, 0f, -80f, 500f, 1000f, swipeDown = true, swipeUp = true))
    }
}
