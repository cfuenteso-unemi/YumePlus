/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import androidx.compose.ui.semantics.getOrNull
import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.ui.screens.splash.SplashGate
import dev.asfakul.yumeiro.ui.screens.splash.SplashProbe
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r73 item 53 (StreamLah #41): Settings › Look & feel › Opening animation.
 *  a. on (default) a cold start plays the opening (splash_screen_root shows, its motion runs);
 *  b. turned off with the switch, the next cold start opens straight on Home: the opening never shows, the probe
 *     never starts, and Home's bar is there sooner than the opening's hand-over;
 *  c. turned on again, the opening plays again.
 * Each start is a new activity with the process state of a cold start (SplashGate, the saved setting read again).
 * Log tag R73OP: R73OP_RESULT <part> PASS, RESULT PASS.
 */
@RunWith(AndroidJUnit4::class)
class R73OpeningToggleDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private var scenario: ActivityScenario<MainActivity>? = null
    private fun log(s: String) = Log.i("R73OP", s)
    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun saved(): Boolean? = ctx.getSharedPreferences("yu_startup", Context.MODE_PRIVATE).let { if (it.contains("opening_on")) it.getBoolean("opening_on", true) else null }
    private fun home() = FirstRun.hasNav(rule, "nav_tab_settings") || FirstRun.hasNav(rule, "nav_tab_home")

    /** The process state of a cold start: no opening played yet, the saved setting read from disk. */
    private fun coldState() {
        SplashGate.resetForTest()
        SplashProbe.reset()
        runCatching {
            val c = Class.forName("dev.asfakul.yumeiro.ui.screens.splash.StartupAnimation")
            c.getMethod("reloadForTest", Context::class.java).invoke(c.getField("INSTANCE").get(null), ctx)
        }
    }

    /**
     * The test's frame clock drives every composition (run 51573162034: polled with a plain sleep, nothing advanced it,
     * so the opening's motion never started on the old code nor the new). One frame step per poll.
     */
    private fun tick() { runCatching { rule.mainClock.advanceTimeBy(40) }; Thread.sleep(15) }

    /** A cold start; returns (opening seen, ms until Home's bar). */
    private fun start(): Pair<Boolean, Long> {
        runCatching { scenario?.close() }
        runCatching { rule.activityRule.scenario.onActivity { it.finish() } }
        coldState()
        val t0 = SystemClock.uptimeMillis()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        var seen = false; var homeAt = -1L
        val end = t0 + 30_000
        while (SystemClock.uptimeMillis() < end) {
            if (has("splash_screen_root")) seen = true
            if (!has("splash_screen_root") && home()) { homeAt = SystemClock.uptimeMillis() - t0; break }
            tick()
        }
        // A short watch after Home, so a late opening is caught too.
        val until = SystemClock.uptimeMillis() + 2_500
        while (SystemClock.uptimeMillis() < until) { if (has("splash_screen_root")) seen = true; tick() }
        log("start seen=$seen homeAt=$homeAt probe=${SplashProbe.dump()}")
        assertTrue("Home after the start · ${FirstRun.onScreen(rule)}", homeAt >= 0)
        return seen to homeAt
    }

    private fun setSwitch(on: Boolean) {
        FirstRun.dismissPrompts(rule)
        FirstRun.openSettingsCategory(rule, "appearance")
        runCatching { rule.waitUntil(15_000) { has("settings_page_appearance") } }
        FirstRun.scrollTo(rule, "toggle_opening_animation")
        assertTrue("the Opening animation switch in Look & feel · ${FirstRun.onScreen(rule)}",
            runCatching { rule.waitUntil(10_000) { has("toggle_opening_animation") }; true }.getOrDefault(false))
        val n = rule.onAllNodesWithTag("toggle_opening_animation", true)[0]
        val now = n.fetchSemanticsNode().config.getOrNull(SemanticsProperties.ToggleableState)?.let { it == androidx.compose.ui.state.ToggleableState.On }
        if (now != on) {
            runCatching { n.performScrollTo() }
            if (Edition.isTv) n.performSemanticsAction(SemanticsActions.OnClick) else n.performClick()
            rule.waitForIdle()
        }
        assertTrue("saved $on (is ${saved()})", runCatching { rule.waitUntil(5_000) { saved() == on }; true }.getOrDefault(false))
    }

    @After fun tearDown() {
        ctx.getSharedPreferences("yu_startup", Context.MODE_PRIVATE).edit().remove("opening_on").commit()
        coldState()
        runCatching { scenario?.close() }
    }

    @Test fun openingAnimationCanBeTurnedOff() {
        FirstRun.grant()
        ctx.getSharedPreferences("yu_startup", Context.MODE_PRIVATE).edit().remove("opening_on").commit()
        val (onSeen, onHome) = start()
        assertTrue("a: on by default the opening plays", onSeen)
        assertTrue("a: its motion ran (${SplashProbe.dump()})", SplashProbe.shownAtNs != 0L)
        log("R73OP_RESULT a PASS homeAt=$onHome")

        setSwitch(false)
        val (offSeen, offHome) = start()
        assertTrue("b: off, the opening still showed", !offSeen)
        assertEquals("b: the opening never started", 0L, SplashProbe.shownAtNs)
        log("b: Home after ${offHome}ms (with the opening ${onHome}ms)")
        assertTrue("b: straight on Home is quicker than the opening's hand-over ($offHome vs $onHome ms)", offHome < onHome)
        log("R73OP_RESULT b PASS homeAt=$offHome")

        setSwitch(true)
        val (againSeen, _) = start()
        assertTrue("c: on again, the opening plays", againSeen)
        log("R73OP_RESULT c PASS")
        log("RESULT PASS")
    }
}
