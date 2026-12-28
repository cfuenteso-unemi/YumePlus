package dev.asfakul.yumeiro.r65

import androidx.media3.common.TrackSelectionParameters
import dev.asfakul.yumeiro.player.AudioPriority
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** #109 item 4: the preferred audio languages list (stored order, editing, and what the player is given). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AudioPriorityTest {
    @Test fun storedListKeepsOrderAndDropsJunk() {
        assertEquals(listOf("es", "en", "ja"), AudioPriority.parse(" es,EN,,ja,es,x1,toolong"))
        assertEquals(emptyList<String>(), AudioPriority.parse(null))
        assertEquals("es,en", AudioPriority.encode(listOf("es", "en")))
    }

    @Test fun editingAddsRemovesAndMovesUp() {
        val l = listOf("es", "en", "ja")
        assertEquals(listOf("es", "en", "ja", "hi"), AudioPriority.toggle(l, "hi"))
        assertEquals(listOf("es", "ja"), AudioPriority.toggle(l, "en"))
        assertEquals(listOf("es", "ja", "en"), AudioPriority.up(l, 2))
        assertEquals(l, AudioPriority.up(l, 0))
        assertEquals(l, AudioPriority.up(l, 9))
    }

    @Test fun playerGetsTheLanguagesInOrderAndNothingWhenEmpty() {
        val p = TrackSelectionParameters.DEFAULT_WITHOUT_CONTEXT
        assertEquals(listOf("es", "en"), AudioPriority.apply(p, listOf("es", "en")).preferredAudioLanguages)
        assertSame("empty list leaves the video's default track", p, AudioPriority.apply(p, emptyList()))
    }
}
