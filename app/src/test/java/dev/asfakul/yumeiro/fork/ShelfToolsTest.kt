/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.fork

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ShelfToolsTest {
    @Test fun fetchDateLatestChapterAndAddedDateUseSeparateValues() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tools = ShelfTools(context, "sort-${System.nanoTime()}")
        val recentChapter = ShelfRow("Recent chapter", latest = 30, fetchedAt = 10, addedAt = 5)
        val recentlyFetched = ShelfRow("Recently fetched", latest = 20, fetchedAt = 40, addedAt = 25)
        val rated = ShelfRow("Rated", trackerScore = 8.5)
        val unrated = ShelfRow("Unrated", trackerScore = 0.0)
        val entries = listOf(recentChapter, recentlyFetched)

        tools.pick(ShelfSort.TRACKER_SCORE)
        assertEquals("Rated", tools.apply(listOf(unrated, rated)) { it }.first().title)
        tools.pick(ShelfSort.FETCH_DATE)
        assertEquals("Recently fetched", tools.apply(entries) { it }.first().title)
        tools.pick(ShelfSort.LATEST)
        assertEquals("Recent chapter", tools.apply(entries) { it }.first().title)
        tools.pick(ShelfSort.DATE_ADDED)
        assertEquals("Recently fetched", tools.apply(entries) { it }.first().title)
    }
}
