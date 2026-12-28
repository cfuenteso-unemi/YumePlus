/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

import dev.asfakul.yumeiro.stream.StreamAudio
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** 22-Dec item 26: a dub given as a separate audio file keeps its source's name on the player's track. */
@RunWith(RobolectricTestRunner::class)
class R71DubTracksTest {
    @After fun clear() = AudioLabels.forgetForTest()

    @Test fun theSourcesNameReachesThePlayer() {
        AudioLabels.note("https://cdn.test/a/eng.m3u8", "English")
        val a = AudioLabels.audio("https://cdn.test/a/eng.m3u8", mapOf("Referer" to "https://s.test/"))
        assertEquals("English", a.label)
        assertEquals("en", a.language)
        assertEquals("https://s.test/", a.headers["Referer"])
    }

    @Test fun anUnnamedFileStaysUnnamed() {
        AudioLabels.note("https://cdn.test/x.aac", "  ")
        val a = AudioLabels.audio("https://cdn.test/x.aac", emptyMap())
        assertNull(a.label); assertNull(a.language)
    }

    @Test fun mergedGroupsMapToTheirSeparateFile() {
        val sep = listOf(StreamAudio("u1", "English", "en"), StreamAudio("u2", "Hindi", "hi"))
        assertNull("the video's own track", AudioLabels.separateFor("0:1", sep))
        assertEquals("English", AudioLabels.separateFor("1:", sep)?.label)
        assertEquals("Hindi", AudioLabels.separateFor("2:0", sep)?.label)
        assertNull(AudioLabels.separateFor("3:0", sep))
        assertNull(AudioLabels.separateFor(null, sep))
        assertNull(AudioLabels.separateFor("audio-en", sep))
    }
}
