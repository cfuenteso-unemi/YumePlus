/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r52

import dev.asfakul.yumeiro.library.ChapterUpdates
import org.junit.Assert.assertEquals
import org.junit.Test

/** Q5 (r52): the chapter-count rules behind "new chapters" notices. */
class Q5ChapterUpdatesTest {
    @Test fun theFirstCheckOnlyLearnsTheCount() {
        assertEquals(0, ChapterUpdates.added(null, 12))
        assertEquals(12, ChapterUpdates.keep(null, 12))
    }

    @Test fun moreChaptersAreNew() {
        assertEquals(2, ChapterUpdates.added(3, 5))
        assertEquals(0, ChapterUpdates.added(5, 5))
    }

    @Test fun anEmptyOrShorterAnswerIsNotNewAndKeepsTheOldCount() {
        assertEquals(0, ChapterUpdates.added(5, 0))
        assertEquals(5, ChapterUpdates.keep(5, 0))
        assertEquals(0, ChapterUpdates.added(5, 4)) // a source that lost a chapter
        assertEquals(4, ChapterUpdates.keep(5, 4))
    }
}
