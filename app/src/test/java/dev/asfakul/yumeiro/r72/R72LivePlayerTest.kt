package dev.asfakul.yumeiro.r72

import dev.asfakul.yumeiro.player.LivePlayer
import dev.asfakul.yumeiro.player.LivePlayer.Choice
import dev.asfakul.yumeiro.player.VideoPrefs.DefaultPlayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** r72 item 46: Live TV channels have their own player choice; everything else keeps the Default player. */
class R72LivePlayerTest {
    @Test fun a_sameFollowsTheDefaultPlayer() {
        assertEquals(Choice.Yumeiro, LivePlayer.decide(true, LivePlayer.SAME, DefaultPlayer.YUMEIRO))
        assertEquals(Choice.Ask, LivePlayer.decide(true, LivePlayer.SAME, DefaultPlayer.ASK))
        assertEquals(Choice.Other(null), LivePlayer.decide(true, LivePlayer.SAME, DefaultPlayer.EXTERNAL))
    }

    @Test fun b_liveTvUsesItsOwnChoice() {
        assertEquals(Choice.Yumeiro, LivePlayer.decide(true, LivePlayer.YUMEIRO, DefaultPlayer.EXTERNAL))
        assertEquals(Choice.Ask, LivePlayer.decide(true, LivePlayer.ASK, DefaultPlayer.YUMEIRO))
        assertEquals(Choice.Other("org.videolan.vlc"), LivePlayer.decide(true, LivePlayer.app("org.videolan.vlc"), DefaultPlayer.YUMEIRO))
    }

    @Test fun c_otherVideosIgnoreTheLiveChoice() {
        assertEquals(Choice.Yumeiro, LivePlayer.decide(false, LivePlayer.ASK, DefaultPlayer.YUMEIRO))
        assertEquals(Choice.Ask, LivePlayer.decide(false, LivePlayer.YUMEIRO, DefaultPlayer.ASK))
        assertEquals(Choice.Yumeiro, LivePlayer.decide(false, LivePlayer.app("org.videolan.vlc"), DefaultPlayer.YUMEIRO))
    }

    @Test fun d_savedValuesAreCheckedAndChannelsMarked() {
        assertEquals(LivePlayer.SAME, LivePlayer.sanitize(null))
        assertEquals(LivePlayer.SAME, LivePlayer.sanitize("app:"))
        assertEquals(LivePlayer.SAME, LivePlayer.sanitize("vlc"))
        assertEquals("app:org.videolan.vlc", LivePlayer.sanitize("app:org.videolan.vlc"))
        assertFalse(LivePlayer.isLive("ch-test-1"))
        LivePlayer.markLive("ch-test-1")
        assertTrue(LivePlayer.isLive("ch-test-1"))
        repeat(400) { LivePlayer.markLive("ch-fill-$it") }
        assertFalse("bounded list drops the oldest", LivePlayer.isLive("ch-test-1"))
        assertTrue(LivePlayer.isLive("ch-fill-399"))
    }
}
