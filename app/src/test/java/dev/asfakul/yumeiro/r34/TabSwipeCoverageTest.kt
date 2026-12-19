/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r34

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * r34 item 13: every page with tabs switches them with a left / right swipe. A page that draws a tab row (any of
 * the app's tab looks, or its own tab enum / tab chips) must also use `tabSwipe` or a pager.
 */
class TabSwipeCoverageTest {
    private val root = File("src/main/java/dev/asfakul/yumeiro/ui/screens")

    /** Tab rows the app draws: the shared looks plus the pages that keep their own tab state. */
    private val tabMarks = listOf("SegmentedTabs(", "PillTabRow(", "MarketTab.entries.forEach", "c.tabs, key =", "WatchTab.available(", "DetailTabRow(")

    /** Files that only define a tab row for a page that swipes, or whose row is not tabs. */
    private val notPages = mapOf(
        "online/DetailTabs.kt" to "defines DetailTabRow; OnlineDetailScreen swipes",
        "online/ExtensionShelfUi.kt" to "the shelf's SegmentedTabs; ExtensionsScreen swipes",
        "sites/RedditHome.kt" to "RedditSortBar: Hot/New/Top sort filter (behind Search), not tabs",
    )

    @Test fun everyTabbedPageSwipes() {
        val missing = root.walkTopDown().filter { it.extension == "kt" }.mapNotNull { f ->
            val s = f.readText()
            val tabbed = tabMarks.any { it in s }
            val swipes = "tabSwipe(" in s || "HorizontalPager(" in s
            val path = f.relativeTo(root).invariantSeparatorsPath
            if (tabbed && !swipes && path !in notPages) path else null
        }.toList()
        assertTrue("tabbed pages without swipe: $missing", missing.isEmpty())
    }

    @Test fun theThreePagesFixedInR34Swipe() {
        for (p in listOf("online/ExtensionMarketScreen.kt", "youtube/YtChannelPage.kt", "online/OnlinePlayerUi.kt")) {
            assertTrue("$p has no tab swipe", ".tabSwipe(" in File(root, p).readText())
        }
    }
}
