/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.intel.Interest
import dev.asfakul.yumeiro.ui.screens.online.InterestEntry
import dev.asfakul.yumeiro.ui.screens.online.InterestTarget
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 22-Dec item 58 (manga and novels) on a device: the title page entry marks Interested / Not interested and removes it. */
@RunWith(AndroidJUnit4::class)
class R58BookInterestDeviceTest {
    @get:Rule val rule = createComposeRule()
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val manga = InterestTarget(Interest.Kind.MANGA, "m|r58probe|https://r58.invalid/m/1", "R58 Probe Manga")
    private val novel = InterestTarget(Interest.Kind.NOVEL, "n|r58probe|/novel/1", "R58 Probe Novel")

    @After fun clean() {
        Interest.setMark(ctx, manga.kind, manga.key, manga.title, null)
        Interest.setMark(ctx, novel.kind, novel.key, novel.title, null)
    }

    private fun pick(entry: String, row: String) {
        rule.onNodeWithTag(entry, true).performClick(); rule.waitForIdle()
        rule.waitUntil(5_000) { rule.onAllNodesWithTag(row, true).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithTag(row, true)[0].performClick(); rule.waitForIdle()
    }

    @Test fun mangaAndNovelMarkAndRemove() {
        Interest.snapshot(ctx)
        rule.setContent { Column { InterestEntry(manga, "manga_detail_interest"); InterestEntry(novel, "novel_detail_interest") } }
        rule.waitForIdle()
        pick("manga_detail_interest", "fb_interested")
        rule.waitUntil(5_000) { Interest.snapshot(ctx).mark(manga.kind, manga.key)?.state == Interest.State.INTERESTED }
        pick("novel_detail_interest", "fb_not_interested")
        rule.waitUntil(5_000) { Interest.snapshot(ctx).mark(novel.kind, novel.key)?.state == Interest.State.NOT_INTERESTED }
        assertEquals(Interest.State.INTERESTED, Interest.snapshot(ctx).mark(manga.kind, manga.key)?.state)
        pick("manga_detail_interest", "fb_remove_preference")
        rule.waitUntil(5_000) { Interest.snapshot(ctx).mark(manga.kind, manga.key) == null }
        assertNull(Interest.snapshot(ctx).mark(manga.kind, manga.key))
    }
}
