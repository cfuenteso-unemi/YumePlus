package dev.asfakul.yumeiro.r70

import dev.asfakul.yumeiro.online.meta.TitleFacts
import dev.asfakul.yumeiro.player.VideoPrefs
import dev.asfakul.yumeiro.ui.screens.online.HeroTrailers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 22-Dec item 11: when the title page's trailer may play, and which one. */
class R70HeroTrailerTest {
    @Test fun wifiOnlyByDefaultAndNeverWhenOff() {
        assertEquals(VideoPrefs.HeroTrailer.WIFI, VideoPrefs.HeroTrailer.entries.first())
        assertTrue(HeroTrailers.allowed(VideoPrefs.HeroTrailer.WIFI, unmetered = true))
        assertFalse(HeroTrailers.allowed(VideoPrefs.HeroTrailer.WIFI, unmetered = false))
        assertTrue(HeroTrailers.allowed(VideoPrefs.HeroTrailer.ALWAYS, unmetered = false))
        assertFalse(HeroTrailers.allowed(VideoPrefs.HeroTrailer.OFF, unmetered = true))
    }

    @Test fun anOfficialYouTubeTrailerFirst() {
        val teaser = TitleFacts.Trailer("Teaser", "https://www.youtube.com/watch?v=aaaaaaaaaaa")
        val official = TitleFacts.Trailer("Official Trailer", "https://www.youtube.com/watch?v=bbbbbbbbbbb")
        val vimeo = TitleFacts.Trailer("Trailer", "https://vimeo.com/1")
        assertEquals(official, HeroTrailers.pick(listOf(vimeo, teaser, official)))
        assertEquals(teaser, HeroTrailers.pick(listOf(vimeo, teaser)))
        assertNull(HeroTrailers.pick(listOf(vimeo)))
    }

    @Test fun holdsTheBackdropForASecond() = assertEquals(1_000L, HeroTrailers.DELAY_MS)
}
