package dev.asfakul.yumeiro.r56

import dev.asfakul.yumeiro.sources.js.JsBridge
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** r56 item 30: whole-video answers to a Range probe are refused on their declared length; text keeps the 5 MB cut. */
class R56OversizedBodyTest {
    private val big = JsBridge.MAX_BODY + 1

    @Test fun mediaOverCapIsRefused() {
        assertTrue(JsBridge.oversizedMedia(big, "video/mp4"))
        assertTrue(JsBridge.oversizedMedia(big, "application/octet-stream"))
        assertTrue(JsBridge.oversizedMedia(big, null))
    }

    @Test fun textAndSmallBodiesAreKept() {
        assertFalse(JsBridge.oversizedMedia(big, "text/html; charset=utf-8"))
        assertFalse(JsBridge.oversizedMedia(big, "application/json"))
        assertFalse(JsBridge.oversizedMedia(big, "application/vnd.apple.mpegurl"))
        assertFalse(JsBridge.oversizedMedia(JsBridge.MAX_BODY, "video/mp4"))
        assertFalse(JsBridge.oversizedMedia(-1, "video/mp4"))
    }
}
