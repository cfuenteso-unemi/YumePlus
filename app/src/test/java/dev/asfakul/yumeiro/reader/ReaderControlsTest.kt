/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.reader

import android.view.KeyEvent
import dev.asfakul.yumeiro.sources.manga.MangaReaderControls
import dev.asfakul.yumeiro.sources.manga.MangaReaderControls.Action
import dev.asfakul.yumeiro.sources.manga.MangaReaderControls.Mode
import dev.asfakul.yumeiro.sources.novel.NovelChapterCache
import dev.asfakul.yumeiro.sources.novel.NovelReaderPrefs
import dev.asfakul.yumeiro.sources.novel.NovelSpeech
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** R29 item 3: the manga and novel readers' pure rules (taps, keys, preload, zoom, auto-scroll, cache, speech). */
class ReaderControlsTest {
    private val w = 1000f
    private val h = 2000f

    @Test fun pagedTapZonesFollowTheReadingDirection() {
        assertEquals(Action.PREV, MangaReaderControls.tap(100f, 1000f, w, h, Mode.PAGED_LTR, true))
        assertEquals(Action.NEXT, MangaReaderControls.tap(900f, 1000f, w, h, Mode.PAGED_LTR, true))
        assertEquals(Action.MENU, MangaReaderControls.tap(500f, 1000f, w, h, Mode.PAGED_LTR, true))
        // Right to left: the left side is the next page.
        assertEquals(Action.NEXT, MangaReaderControls.tap(100f, 1000f, w, h, Mode.PAGED_RTL, true))
        assertEquals(Action.PREV, MangaReaderControls.tap(900f, 1000f, w, h, Mode.PAGED_RTL, true))
    }

    @Test fun webtoonTapZonesAreTopAndBottom() {
        assertEquals(Action.PREV, MangaReaderControls.tap(500f, 100f, w, h, Mode.WEBTOON, true))
        assertEquals(Action.NEXT, MangaReaderControls.tap(500f, 1900f, w, h, Mode.WEBTOON, true))
        assertEquals(Action.MENU, MangaReaderControls.tap(500f, 1000f, w, h, Mode.WEBTOON, true))
        assertEquals(Action.NEXT, MangaReaderControls.tap(950f, 1000f, w, h, Mode.WEBTOON, true))
    }

    @Test fun tapZonesOffAlwaysShowTheMenu() {
        for (m in Mode.entries) assertEquals(Action.MENU, MangaReaderControls.tap(10f, 10f, w, h, m, false))
        assertEquals(Action.MENU, MangaReaderControls.tap(10f, 10f, 0f, 0f, Mode.PAGED_LTR, true))
    }

    @Test fun keysTurnPagesAndRemoteFollowsDirection() {
        assertEquals(Action.NEXT, MangaReaderControls.key(KeyEvent.KEYCODE_DPAD_RIGHT, Mode.PAGED_LTR, false))
        assertEquals(Action.PREV, MangaReaderControls.key(KeyEvent.KEYCODE_DPAD_RIGHT, Mode.PAGED_RTL, false))
        assertEquals(Action.NEXT, MangaReaderControls.key(KeyEvent.KEYCODE_DPAD_LEFT, Mode.PAGED_RTL, false))
        assertEquals(Action.NEXT, MangaReaderControls.key(KeyEvent.KEYCODE_DPAD_DOWN, Mode.WEBTOON, false))
        assertEquals(Action.MENU, MangaReaderControls.key(KeyEvent.KEYCODE_DPAD_CENTER, Mode.WEBTOON, false))
        assertNull(MangaReaderControls.key(KeyEvent.KEYCODE_VOLUME_DOWN, Mode.PAGED_LTR, false))
        assertEquals(Action.NEXT, MangaReaderControls.key(KeyEvent.KEYCODE_VOLUME_DOWN, Mode.PAGED_LTR, true))
        assertEquals(Action.PREV, MangaReaderControls.key(KeyEvent.KEYCODE_VOLUME_UP, Mode.PAGED_LTR, true))
        assertNull(MangaReaderControls.key(KeyEvent.KEYCODE_BACK, Mode.PAGED_LTR, true))
    }

    @Test fun preloadAheadNearestFirstAndStaysInRange() {
        assertEquals(listOf(6, 7, 8, 9, 4), MangaReaderControls.preload(5, 20, lowRam = false))
        assertEquals(listOf(6, 7, 4), MangaReaderControls.preload(5, 20, lowRam = true))
        assertEquals(listOf(1, 2), MangaReaderControls.preload(0, 3, lowRam = false))
        assertEquals(listOf(8), MangaReaderControls.preload(9, 10, lowRam = false))
        assertTrue(MangaReaderControls.preload(0, 0, lowRam = false).isEmpty())
    }

    @Test fun adjacentChapterPreloadIsSmallerOnLowRamDevices() {
        assertEquals(listOf(0, 1), MangaReaderControls.chapterStartPages(10, lowRam = false))
        assertEquals(listOf(0), MangaReaderControls.chapterStartPages(10, lowRam = true))
        assertEquals(listOf(0), MangaReaderControls.chapterStartPages(1, lowRam = false))
        assertTrue(MangaReaderControls.chapterStartPages(0, lowRam = false).isEmpty())
    }

    @Test fun panNeverShowsPastThePageEdge() {
        assertEquals(0f to 0f, MangaReaderControls.clampPan(300f, -300f, 1f, w, h))
        assertEquals(500f to -1000f, MangaReaderControls.clampPan(9_000f, -9_000f, 2f, w, h))
        // A double tap on the centre zooms the centre; on a corner it keeps the corner (clamped to the edge).
        assertEquals(0f to 0f, MangaReaderControls.zoomAt(500f, 1000f, 2f, w, h))
        assertEquals(500f to 1000f, MangaReaderControls.zoomAt(0f, 0f, 2f, w, h))
    }

    @Test fun modeKeysRoundTrip() {
        for (m in Mode.entries) assertEquals(m, Mode.of(m.key))
        assertNull(Mode.of("nope"))
        assertTrue(Mode.PAGED_RTL.paged && !Mode.WEBTOON.paged)
    }

    @Test fun novelKeysAndTaps() {
        assertEquals(1, NovelReaderPrefs.key(KeyEvent.KEYCODE_DPAD_DOWN, false))
        assertEquals(-1, NovelReaderPrefs.key(KeyEvent.KEYCODE_DPAD_UP, false))
        assertNull(NovelReaderPrefs.key(KeyEvent.KEYCODE_VOLUME_DOWN, false))
        assertEquals(1, NovelReaderPrefs.key(KeyEvent.KEYCODE_VOLUME_DOWN, true))
        assertEquals(-1, NovelReaderPrefs.key(KeyEvent.KEYCODE_VOLUME_UP, true))
        assertNull(NovelReaderPrefs.key(KeyEvent.KEYCODE_DPAD_LEFT, true))
        assertEquals(-1, NovelReaderPrefs.tap(100f, 1000f, true))
        assertEquals(1, NovelReaderPrefs.tap(900f, 1000f, true))
        assertEquals(0, NovelReaderPrefs.tap(500f, 1000f, true))
        assertEquals(0, NovelReaderPrefs.tap(900f, 1000f, false))
    }

    @Test fun novelPercentAndAutoSpeed() {
        assertEquals(0, NovelReaderPrefs.percent(-1f))
        assertEquals(50, NovelReaderPrefs.percent(0.5f))
        assertEquals(100, NovelReaderPrefs.percent(2f))
        assertEquals(12f, NovelReaderPrefs.autoDpPerSecond(1), 0.001f)
        assertEquals(102f, NovelReaderPrefs.autoDpPerSecond(10), 0.001f)
        assertEquals(102f, NovelReaderPrefs.autoDpPerSecond(99), 0.001f)
        var last = 0f
        for (l in NovelReaderPrefs.MIN_AUTO..NovelReaderPrefs.MAX_AUTO) { val v = NovelReaderPrefs.autoDpPerSecond(l); assertTrue(v > last); last = v }
    }

    @Test fun nextChapterCacheKeepsOnlyTheLatestFew() {
        NovelChapterCache.clear()
        for (i in 1..6) NovelChapterCache.put("p", "c$i", "text $i")
        assertNull(NovelChapterCache.get("p", "c1"))
        assertNull(NovelChapterCache.get("p", "c2"))
        assertEquals("text 6", NovelChapterCache.get("p", "c6"))
        assertNull(NovelChapterCache.get("other", "c6"))
        NovelChapterCache.clear()
    }

    @Test fun speechSplitsLongParagraphsAtSentenceBreaks() {
        assertEquals(listOf("Short."), NovelSpeech.split("  Short.  ", 100))
        val long = (1..40).joinToString(" ") { "Sentence number $it is here." }
        val parts = NovelSpeech.split(long, 120)
        assertTrue(parts.size > 1)
        assertTrue(parts.all { it.length <= 120 })
        assertTrue(parts.dropLast(1).all { it.endsWith(".") })
        assertEquals(long.replace(" ", ""), parts.joinToString("").replace(" ", ""))
        val noSpaces = "x".repeat(250)
        assertTrue(NovelSpeech.split(noSpaces, 100).all { it.length <= 100 })
        assertEquals(250, NovelSpeech.split(noSpaces, 100).sumOf { it.length })
    }
}
