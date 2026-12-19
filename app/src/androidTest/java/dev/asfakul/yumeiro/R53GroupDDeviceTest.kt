/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Intent
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.notify.AppNotifier
import dev.asfakul.yumeiro.sources.manga.MangaItem
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r53 item 23: "A new chapter is out. Tap to read." opened only the inbox. The test saves a manga, then delivers the
 * exact intent the notification's tap sends (MainActivity, OPEN_INBOX, the item id and its link) and checks that
 * the title's page opens. Only APIs that existed before the fix are used, so it also runs on the old code.
 */
@RunWith(AndroidJUnit4::class)
class R53GroupDDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val manga = MangaItem("r53-notify", "https://r53.invalid/manga/1", "R53 Notify Manga", null)

    @Before fun setUp() {
        FirstRun.toTabs(rule)
        FirstRun.dismissPrompts(rule)
        MangaLibrary.load(ctx)
        if (MangaLibrary.get(manga.providerId, manga.url)?.saved != true) MangaLibrary.toggleSaved(ctx, manga)
    }

    @After fun tearDown() {
        if (MangaLibrary.get(manga.providerId, manga.url)?.saved == true) MangaLibrary.toggleSaved(ctx, manga)
    }

    @Test fun tapToReadOpensTheTitle() {
        val key = "${manga.providerId}|${manga.url}"
        // The link ChapterUpdates now puts on the notification ("open:m:<library key>").
        val tap = Intent(ctx, MainActivity::class.java).setAction(AppNotifier.ACTION_OPEN_INBOX)
            .putExtra(AppNotifier.EXTRA_ITEM, "ch-m|$key-12").putExtra(AppNotifier.EXTRA_LINK, "open:m:$key")
        // Delivered to the running activity's own intent handler (what onNewIntent runs for the singleTop activity);
        // relaunching through startActivity from the test thread stalled the emulator (run 49906838380).
        rule.runOnUiThread {
            MainActivity::class.java.getDeclaredMethod("handleIntent", Intent::class.java)
                .apply { isAccessible = true }.invoke(rule.activity, tap)
        }
        val end = android.os.SystemClock.uptimeMillis() + 15_000
        var title = false
        var inbox = false
        while (android.os.SystemClock.uptimeMillis() < end && !(title && !inbox)) {
            runCatching { rule.waitForIdle() }
            title = rule.onAllNodesWithText(manga.title, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            inbox = rule.onAllNodesWithTag("inbox_screen", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            Thread.sleep(400)
        }
        Log.i("YuR53D", "R53_D23 title=$title inbox=$inbox")
        FirstRun.shot("r53_d23_tap_to_read")
        assertTrue("tapping the chapter notification opens the title, not the inbox: title=$title inbox=$inbox", title && !inbox)
    }
}
