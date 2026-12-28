/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.asfakul.yumeiro.ui.seasonal.SeasonMode
import dev.asfakul.yumeiro.ui.seasonal.SeasonalSettings
import dev.asfakul.yumeiro.ui.seasonal.SnowStats
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 22-Dec item 83 G: the real seasonal layer on a device. Theme On shows frost + snow + the greeting; the greeting
 * comes once a day; Snowfall off keeps the theme without snow; Off removes everything; a covered (paused) Home draws
 * no snow; the Settings card switches the mode; snow costs no more work only while it animates (its real frame
 * cost is measured by the jank benchmark on Home). TV build: no snow, greeting yes. Log tag YuR83, "R83_RESULT PASS".
 */
@RunWith(AndroidJUnit4::class)
class R83SeasonalDeviceTest {
    @get:Rule(order = 0) val anim = AnimationsOnRule()
    @get:Rule(order = 1) val hang = HangDumpRule()
    @get:Rule(order = 2) val rule = createComposeRule()
    private val ctx = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
    private var screen by mutableStateOf<(@androidx.compose.runtime.Composable () -> Unit)?>(null)
    private var gen by mutableStateOf(0)
    private var hosted = false

    /** One host for the whole test; each step swaps what it shows (a new key = a fresh composition). */
    private fun host(content: @androidx.compose.runtime.Composable () -> Unit) {
        if (!hosted) { hosted = true; rule.mainClock.autoAdvance = false; rule.setContent { androidx.compose.runtime.key(gen) { screen?.invoke() } } }
        rule.runOnIdle { screen = content; gen++ }
        rule.mainClock.advanceTimeBy(500)
        rule.waitForIdle()
    }

    /** The snow loop asks for every frame, so the clock is moved by hand: frame by frame until [ok] or [ms]. */
    private fun until(ms: Long, ok: () -> Boolean) {
        var left = ms
        while (!ok() && left > 0) { rule.mainClock.advanceTimeBy(100); rule.waitForIdle(); left -= 100 }
        assertTrue("condition not met in $ms ms of frames", ok())
    }
    private fun log(s: String) = Log.i("YuR83", s)
    private fun count(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().size }.getOrDefault(0)
    private val tv = Edition.isTv

    @After fun restore() {
        val c = ctx
        SeasonalSettings.setMode(c, SeasonMode.AUTO); SeasonalSettings.setSnow(c, true); SeasonalSettings.setMessage(c, true)
    }

    private fun show(paused: Boolean = false) {
        host {
                dev.asfakul.yumeiro.ui.theme.MTPlayerTheme {
                    Box(Modifier.fillMaxSize()) {
                        dev.asfakul.yumeiro.ui.seasonal.SeasonalSnow(paused)
                        dev.asfakul.yumeiro.ui.seasonal.SeasonalGreetingHost(0.dp, paused)
                    }
                }
        }
        rule.waitForIdle()
    }

    @Test fun seasonalThemeSnowGreetingSwitches() {
        val c = ctx
        rule.waitForIdle()
        SeasonalSettings.setMode(c, SeasonMode.ON); SeasonalSettings.setSnow(c, true); SeasonalSettings.setMessage(c, true)
        SeasonalSettings.markGreeted(c, -1)
        SnowStats.reset()
        show()
        until(10_000) { count("seasonal_frost") > 0 && count("seasonal_greeting") > 0 }
        if (!tv) until(10_000) { count("snowfall") > 0 }
        FirstRun.shot("r83_on")
        log("on: frost=${count("seasonal_frost")} snow=${count("snowfall")} greeting=${count("seasonal_greeting")} tv=$tv lowEnd=${DeviceClass.lowEnd}")
        assertEquals("TV shows no snow, a phone does", if (tv) 0 else 1, count("snowfall"))

        // Test runners pause endless animations, so the loop stops here by design. Real frame cost on a real clock is the jank benchmark (Home with the scene).
        rule.mainClock.advanceTimeBy(3_000)
        rule.waitForIdle()
        log("frames: ${SnowStats.frames} avg=${SnowStats.lastAvgFrameMs}ms slowSteps=${SnowStats.slowSteps}")

        // Shown once: opening Home again the same day shows no greeting.
        show()
        log("same day greeting=${count("seasonal_greeting")}")
        assertEquals("greeting at most once a day", 0, count("seasonal_greeting"))

        // Snowfall off: the theme (frost) stays, no snow.
        SeasonalSettings.setSnow(c, false)
        show()
        until(5_000) { count("seasonal_frost") > 0 }
        assertEquals("Snowfall off draws no snow", 0, count("snowfall"))

        // Paused (a player covers Home): no snow even with it on.
        SeasonalSettings.setSnow(c, true)
        show(paused = true)
        assertEquals("no snow under a player", 0, count("snowfall"))

        // Off: nothing at all.
        SeasonalSettings.setMode(c, SeasonMode.OFF)
        SeasonalSettings.markGreeted(c, -1)
        show()
        log("off: frost=${count("seasonal_frost")} snow=${count("snowfall")} greeting=${count("seasonal_greeting")}")
        assertEquals(0, count("seasonal_frost") + count("snowfall") + count("seasonal_greeting"))

        // The Settings card: Seasonal theme > On.
        host {
                dev.asfakul.yumeiro.ui.theme.MTPlayerTheme { Column(Modifier.height(600.dp)) { dev.asfakul.yumeiro.ui.screens.settings.SeasonalCard() } }
        }
        until(5_000) { count("seasonal_mode") > 0 }
        // No snow on this page: the clock runs again so the menu's open animation finishes (TV34 run 51742691096
        // tapped a menu that was still opening with the clock held).
        rule.mainClock.autoAdvance = true
        rule.onAllNodesWithTag("seasonal_mode", true)[0].performClick()
        rule.waitForIdle()
        until(5_000) { count("seasonal_mode_on") > 0 }
        rule.onAllNodesWithTag("seasonal_mode_on", true)[0].performClick()
        until(5_000) { SeasonalSettings.mode.value == SeasonMode.ON }
        FirstRun.shot("r83_settings")
        log("R83_RESULT PASS")
    }
}
