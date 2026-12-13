/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r52

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineHistory
import dev.asfakul.yumeiro.online.OnlineKind
import dev.asfakul.yumeiro.security.Privacy
import dev.asfakul.yumeiro.ui.screens.online.HistoryTab
import dev.asfakul.yumeiro.ui.screens.online.historyTabs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Q3 (r52): a movie watched to the end stays in History (marked) and leaves only Continue watching. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Q3HistoryTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private val movie = OnlineDetail(
        "Demo", "https://x/m", "A Movie", OnlineKind.MOVIE, "Movie", null, null, emptyMap(), null, 2020,
        emptyList(), null, null, null, "m-1", emptyMap(), emptyMap(), emptyList(),
    )

    @Before fun clean() {
        OnlineHistory.unloadForTests()
        Privacy.setIncognito(ctx, false); OnlineHistory.clear(ctx)
    }

    @Test fun finishedMovieStaysInHistoryButNotInContinueWatching() {
        OnlineHistory.record(ctx, movie, "", null, positionMs = 5_900_000, durationMs = 6_000_000)
        val e = OnlineHistory.entries.value.single()
        assertTrue("watched to the end is marked finished", e.finished)
        assertEquals(emptyList<OnlineHistory.Entry>(), OnlineHistory.forFeed(OnlineHistory.entries.value, adultOn = false, private = false))
        assertEquals(listOf(e), OnlineHistory.forFeed(OnlineHistory.entries.value, adultOn = false, private = false, keepFinished = true))
        // Not offered to continue from another source of the same title either.
        assertNull(OnlineHistory.elsewhere(OnlineHistory.entries.value, "Other", "https://y/m", "A Movie", series = false))
    }

    @Test fun halfWatchedMovieIsStillContinueWatching() {
        OnlineHistory.record(ctx, movie, "", null, positionMs = 1_000_000, durationMs = 6_000_000)
        val e = OnlineHistory.entries.value.single()
        assertTrue(!e.finished)
        assertEquals(listOf(e), OnlineHistory.forFeed(OnlineHistory.entries.value, adultOn = false, private = false))
        assertNotNull(OnlineHistory.elsewhere(OnlineHistory.entries.value, "Other", "https://y/m", "A Movie", series = false))
    }

    @Test fun finishedSurvivesSaveAndLoad() {
        OnlineHistory.record(ctx, movie, "", null, positionMs = 5_900_000, durationMs = 6_000_000)
        val e = OnlineHistory.entries.value.single()
        assertEquals(e, OnlineHistory.entryFrom(OnlineHistory.entryJson(e)))
        OnlineHistory.flush(); OnlineHistory.unloadForTests(); OnlineHistory.ensureLoaded(ctx)
        assertTrue(OnlineHistory.entries.value.single().finished)
    }

    @Test fun tabsOnlyWhenThereIsSomethingToShow() {
        assertEquals(listOf(HistoryTab.STREAMS), historyTabs(0, 0))
        assertEquals(listOf(HistoryTab.STREAMS, HistoryTab.DEVICE), historyTabs(3, 0))
        assertEquals(listOf(HistoryTab.STREAMS, HistoryTab.MUSIC), historyTabs(0, 2))
        assertEquals(listOf(HistoryTab.STREAMS, HistoryTab.DEVICE, HistoryTab.MUSIC), historyTabs(1, 1))
    }
}
