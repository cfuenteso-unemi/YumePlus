/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineHistory
import dev.asfakul.yumeiro.online.OnlineKind
import dev.asfakul.yumeiro.security.Privacy
import dev.asfakul.yumeiro.ui.screens.online.OnlineHistoryScreen
import org.junit.After
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * Q3 (r52, owner: "Library video History not showing; same for music").
 *  a: a movie watched to the end (recorded the way the player records it) is on the History page, marked Watched.
 *     Before the fix record() deleted finished movies from the list the History page shows: the page was empty.
 *  b: (Q3HistoryTabsDeviceTest) videos played from the phone and songs have their own History tabs.
 * Log tag YuQ3: Q3_… lines, Q3_RESULT_A PASS. Shot q3_a_history.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class Q3HistoryDeviceTest {
    @get:Rule val compose = createComposeRule()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("YuQ3", s)
    private val movie = OnlineDetail(
        "YuDemo", "https://yu.test/q3-movie", "Q3 Finished Movie", OnlineKind.MOVIE, "Movie", null, null, emptyMap(), null, 2020,
        emptyList(), null, null, null, "q3-movie-play", emptyMap(), emptyMap(), emptyList(),
    )

    @Before fun setUp() { Privacy.setIncognito(ctx, false); OnlineHistory.seedForTests(ctx, emptyList()) }
    @After fun tearDown() { OnlineHistory.clear(ctx); OnlineHistory.flush() }

    private fun has(tag: String) = runCatching { compose.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun textShown(s: String) = runCatching { compose.onAllNodesWithText(s, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun waitFor(what: String, ms: Long = 8_000, ok: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + ms
        while (SystemClock.uptimeMillis() < end) { compose.waitForIdle(); if (ok()) return; SystemClock.sleep(100) }
        throw AssertionError("timed out: $what")
    }

    @Test fun a_finishedMovieIsInHistory() {
        // 98% of a 100-minute movie: the player's "watched to the end".
        OnlineHistory.record(ctx, movie, "", null, positionMs = 5_880_000, durationMs = 6_000_000)
        OnlineHistory.flush()
        log("Q3_A entries=${OnlineHistory.entries.value.map { it.name + "/" + it.positionMs }}")
        compose.setContent { FirstRun.AppBackground { Box(Modifier.fillMaxSize()) { OnlineHistoryScreen(onBack = {}, onOpenTitle = {}) } } }
        waitFor("history page") { has("online_history_screen") }
        SystemClock.sleep(600); compose.waitForIdle(); FirstRun.shot("q3_a_history")
        waitFor("finished movie listed") { has("history_item_https://yu.test/q3-movie") && textShown("Q3 Finished Movie") }
        waitFor("marked watched") { textShown(ctx.getString(R.string.watched)) }
        log("Q3_RESULT_A PASS")
    }
}
