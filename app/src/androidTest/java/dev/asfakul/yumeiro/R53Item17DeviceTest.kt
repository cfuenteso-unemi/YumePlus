/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineEpisode
import dev.asfakul.yumeiro.online.OnlineHistory
import dev.asfakul.yumeiro.online.OnlineKind
import dev.asfakul.yumeiro.security.Privacy
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r53 item 17 (watch history; r52 Q3 re-checked in the real app, not a lone History page): what the player records
 * — a movie watched to the end and an episode stopped half way — is on Library › tools › History.
 * Log tag YuR53i17: R53_I17 lines, R53_I17_RESULT PASS. Shot r53_i17_history.
 */
@RunWith(AndroidJUnit4::class)
class R53Item17DeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("YuR53i17", s)
    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun hasText(t: String) = runCatching { rule.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun settle(ms: Long = 900) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + ms
        var done = false
        while (SystemClock.uptimeMillis() < end) { if (runCatching(ok).getOrDefault(false)) { done = true; break }; settle(250) }
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }

    private fun detail(name: String, kind: OnlineKind, play: String?) = OnlineDetail(
        "YuDemo", "https://yu.test/r53-17-$name", name, kind, if (kind == OnlineKind.MOVIE) "Movie" else "TvSeries", null, null,
        emptyMap(), null, 2020, emptyList(), null, null, null, play, emptyMap(), emptyMap(), emptyList(),
    )
    private val movie = detail("R53 History Movie", OnlineKind.MOVIE, "r53-17-movie")
    private val series = detail("R53 History Series", OnlineKind.SERIES, null)
    private val ep3 = OnlineEpisode("r53-17-ep3", "Third", 1, 3, null, null, 24)

    @Before fun setUp() {
        rule.runOnUiThread { Privacy.setIncognito(ctx, false) }
        OnlineHistory.seedForTests(ctx, emptyList())
    }

    @After fun tearDown() { OnlineHistory.clear(ctx); OnlineHistory.flush() }

    @Test fun watchedTitlesAreOnLibraryHistory() {
        // The player's own calls (OnlineSession.onProgress → OnlineHistory.record).
        OnlineHistory.record(ctx, movie, "", null, 5_400_000L, 5_400_000L, 5_100_000L)
        OnlineHistory.record(ctx, series, "", ep3, 600_000L, 1_440_000L, 1_350_000L)
        OnlineHistory.flush()
        log("R53_I17 recorded=${OnlineHistory.entries.value.map { it.name }}")

        FirstRun.toTabs(rule)
        wait("bar") { FirstRun.hasNav(rule, "nav_tab_library") }
        FirstRun.clickTag(rule, "nav_tab_library"); settle()
        wait("Library page") { has("library_screen_root") }
        FirstRun.tapVisible(rule, "library_tools_action"); settle()
        wait("Library tools") { has("lib_sc_history") }
        FirstRun.tapVisible(rule, "lib_sc_history"); settle(1_500)
        wait("History shows the finished movie and the half-watched episode") {
            hasText("R53 History Movie") && hasText("R53 History Series")
        }
        FirstRun.shot("r53_i17_history")
        log("R53_I17_RESULT PASS")
    }
}
