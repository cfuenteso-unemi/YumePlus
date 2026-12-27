/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r77

import dev.asfakul.yumeiro.music.QueueSwipe
import org.junit.Assert.assertEquals
import org.junit.Test

/** 22-Dec item 60-A: Play next / Move to end keep the playing song and every other song in order. */
class R60QueueSwipeTest {
    private val q = listOf("a", "b", "c", "d", "e")

    @Test fun playNextAfterCurrent() {
        // "c" is playing (2); "e" plays next.
        val to = QueueSwipe.playNextTarget(4, 2)
        assertEquals(listOf("a", "b", "c", "e", "d"), QueueSwipe.moved(q, 4, to))
    }

    @Test fun playNextFromBeforeCurrent() {
        // "a" moves to right after the playing "c".
        val to = QueueSwipe.playNextTarget(0, 2)
        assertEquals(listOf("b", "c", "a", "d", "e"), QueueSwipe.moved(q, 0, to))
    }

    @Test fun moveToEndAndBadIndices() {
        assertEquals(listOf("a", "c", "d", "e", "b"), QueueSwipe.moved(q, 1, q.lastIndex))
        assertEquals(q, QueueSwipe.moved(q, 9, 0))
        assertEquals(q, QueueSwipe.moved(q, 1, 1))
    }

    @Test fun unknownCodeFallsBack() {
        assertEquals(QueueSwipe.Action.REMOVE, QueueSwipe.Action.of("x", QueueSwipe.Action.REMOVE))
        assertEquals(QueueSwipe.Action.MOVE_TO_END, QueueSwipe.Action.of("end", QueueSwipe.Action.REMOVE))
    }
}
