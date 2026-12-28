/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r77

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.ui.seasonal.SeasonGreeting
import dev.asfakul.yumeiro.ui.seasonal.SeasonMode
import dev.asfakul.yumeiro.ui.seasonal.SeasonRules
import dev.asfakul.yumeiro.ui.seasonal.SeasonalSettings
import dev.asfakul.yumeiro.ui.seasonal.SnowEnv
import androidx.compose.ui.geometry.Offset
import dev.asfakul.yumeiro.ui.seasonal.FlakeLayer
import dev.asfakul.yumeiro.ui.seasonal.GarlandLine
import dev.asfakul.yumeiro.ui.seasonal.SnowField
import dev.asfakul.yumeiro.ui.seasonal.platformToday
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** 22-Dec item 83: seasonal theme dates, switches, snow limits and the once-a-day greeting. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class R83SeasonalTest {
    private val c: Context = ApplicationProvider.getApplicationContext()
    private fun d(m: Int, day: Int) = LocalDate.of(2026, m, day)
    private val phone = SnowEnv(tv = false, lowEnd = false, powerSave = false, reducedMotion = false, snowOn = true)

    @Test fun seasonIsDecemberFirstToJanuarySixth() {
        assertFalse(SeasonRules.inSeason(d(11, 30)))
        assertTrue(SeasonRules.inSeason(d(12, 1)))
        assertTrue(SeasonRules.inSeason(d(12, 25)))
        assertTrue(SeasonRules.inSeason(LocalDate.of(2027, 1, 6)))
        assertFalse(SeasonRules.inSeason(LocalDate.of(2027, 1, 7)))
        assertFalse(SeasonRules.inSeason(d(7, 15)))
    }

    @Test fun modeAutoOnOff() {
        assertTrue(SeasonRules.active(SeasonMode.AUTO, d(12, 25)))
        assertFalse(SeasonRules.active(SeasonMode.AUTO, d(7, 15)))
        assertTrue(SeasonRules.active(SeasonMode.ON, d(7, 15)))
        assertFalse(SeasonRules.active(SeasonMode.OFF, d(12, 25)))
        assertEquals(SeasonMode.AUTO, SeasonMode.of(null))
        assertEquals(SeasonMode.OFF, SeasonMode.of("off"))
    }

    @Test fun greetingByDate() {
        assertEquals(SeasonGreeting.CHRISTMAS, SeasonRules.greeting(d(12, 25)))
        assertEquals(SeasonGreeting.NEW_YEAR, SeasonRules.greeting(d(12, 31)))
        assertEquals(SeasonGreeting.NEW_YEAR, SeasonRules.greeting(LocalDate.of(2027, 1, 1)))
        assertEquals(SeasonGreeting.HOLIDAYS, SeasonRules.greeting(d(12, 10)))
    }

    @Test fun snowRespectsTvBatteryMotionSwitchAndLowEnd() {
        assertEquals(SeasonRules.FLAKES_PHONE, SeasonRules.flakes(phone, 0))
        assertEquals(SeasonRules.FLAKES_LOW_END, SeasonRules.flakes(phone.copy(lowEnd = true), 0))
        assertEquals(0, SeasonRules.flakes(phone.copy(tv = true), 0))
        assertEquals(0, SeasonRules.flakes(phone.copy(powerSave = true), 0))
        assertEquals(0, SeasonRules.flakes(phone.copy(reducedMotion = true), 0))
        assertEquals(0, SeasonRules.flakes(phone.copy(snowOn = false), 0))
        // The frame guard halves the snow, then stops it.
        assertEquals(SeasonRules.FLAKES_PHONE / 2, SeasonRules.flakes(phone, 1))
        assertEquals(0, SeasonRules.flakes(phone, 3))
        assertEquals(0, SeasonRules.flakes(phone.copy(lowEnd = true), 2))
    }

    @Test fun greetingAtMostOncePerDay() {
        assertTrue(SeasonRules.showGreeting(messageOn = true, active = true, lastShownDay = 10, today = 11))
        assertFalse(SeasonRules.showGreeting(messageOn = true, active = true, lastShownDay = 11, today = 11))
        assertFalse(SeasonRules.showGreeting(messageOn = false, active = true, lastShownDay = 10, today = 11))
        assertFalse(SeasonRules.showGreeting(messageOn = true, active = false, lastShownDay = 10, today = 11))
    }

    @Test fun flakesAreStableSparseAndOnScreen() {
        val a = SnowField.make(36)
        val b = SnowField.make(36)
        assertEquals(a.map { it.x }, b.map { it.x })
        assertEquals(SeasonRules.FLAKES_PHONE, SnowField.make(500).size)
        for (s in listOf(0f, 3.3f, 61f, 3600f)) a.forEach { f ->
            val p = SnowField.at(f, s)
            assertTrue(p.y >= -0.05f && p.y <= 1.05f)
            assertTrue(p.x >= -0.05f && p.x <= 1.05f)
        }
    }

    @Test fun sceneStillOnTvBatteryMotionAndAfterGuard() {
        assertTrue(SeasonRules.animates(phone, 0))
        assertTrue(SeasonRules.animates(phone.copy(lowEnd = true), 2))
        assertFalse(SeasonRules.animates(phone.copy(tv = true), 0))
        assertFalse(SeasonRules.animates(phone.copy(powerSave = true), 0))
        assertFalse(SeasonRules.animates(phone.copy(reducedMotion = true), 0))
        assertFalse(SeasonRules.animates(phone, 3))
    }

    @Test fun threeDepthsWithAFewCrystals() {
        val f = SnowField.make(36)
        val near = f.count { it.layer == FlakeLayer.NEAR }
        val far = f.count { it.layer == FlakeLayer.FAR }
        assertEquals(4, near)
        assertTrue(far in 14..18)
        assertTrue(f.filter { it.layer == FlakeLayer.NEAR }.all { it.radius >= 5.5f })
        assertTrue(f.filter { it.layer == FlakeLayer.FAR }.all { it.radius < 2f && it.alpha < 0.5f })
        assertEquals(2, SnowField.make(18).count { it.layer == FlakeLayer.NEAR })
    }

    @Test fun touchGustPushesAwayThenFades() {
        val touch = Offset(100f, 100f)
        val right = SnowField.gust(Offset(140f, 100f), touch, 0f, 120f, 46f)
        assertTrue("pushed to the right", right.x > 0f && right.y == 0f)
        val up = SnowField.gust(Offset(100f, 60f), touch, 0f, 120f, 46f)
        assertTrue("pushed up", up.y < 0f)
        assertTrue("weaker later", SnowField.gust(Offset(140f, 100f), touch, 0.8f, 120f, 46f).x < right.x)
        assertEquals(Offset.Zero, SnowField.gust(Offset(140f, 100f), touch, SnowField.GUST_SECONDS, 120f, 46f))
        assertEquals(Offset.Zero, SnowField.gust(Offset(300f, 100f), touch, 0f, 120f, 46f))
        assertEquals(Offset.Zero, SnowField.gust(touch, touch, 0f, 120f, 46f))
        assertTrue("never more than the push", right.x <= 46f)
    }

    @Test fun sparksFlyOutAndFade() {
        val (d0, a0) = SnowField.spark(0, 0f)
        val (d1, a1) = SnowField.spark(0, 0.4f)
        assertEquals(0f, d0, 0.001f)
        assertEquals(1f, a0, 0.001f)
        assertTrue(d1 > d0 && a1 < a0)
        assertEquals(0f to 0f, SnowField.spark(0, SnowField.SPARK_SECONDS))
    }

    @Test fun garlandHangsInScallopsAndTwinkles() {
        val g = GarlandLine(width = 1000f, top = 10f, sag = 20f, swags = 3)
        val pts = (0 until 14).map { SnowField.bulb(it, 14, g) }
        assertTrue(pts.all { it.x in 0f..1000f && it.y in 10f..30.001f })
        assertTrue(pts.zipWithNext().all { (a, b) -> b.x > a.x })
        assertEquals(10f, SnowField.swag(0f, g).y, 0.001f)
        assertEquals(30f, SnowField.swag(1f / 6, g).y, 0.01f)
        for (i in 0 until 6) for (t in listOf(0f, 0.7f, 5f, 90f)) assertTrue(SnowField.twinkle(i, t) in 0.349f..1.001f)
    }

    @Test fun switchesPersistPerProfile() {
        SeasonalSettings.setMode(c, SeasonMode.OFF)
        SeasonalSettings.setSnow(c, false)
        SeasonalSettings.setMessage(c, false)
        SeasonalSettings.load(c)
        assertEquals(SeasonMode.OFF, SeasonalSettings.mode.value)
        assertFalse(SeasonalSettings.snow.value)
        assertFalse(SeasonalSettings.message.value)
        SeasonalSettings.setMode(c, SeasonMode.AUTO); SeasonalSettings.setSnow(c, true); SeasonalSettings.setMessage(c, true)
        SeasonalSettings.markGreeted(c, 7)
        assertEquals(7L, SeasonalSettings.lastGreetingDay(c))
        assertTrue("seasonal" in Profiles.SCOPED_PREFS)
    }

    /** r76 gate (tv-api24 stall): the date comes from the platform calendar and matches java.time's today. */
    @Test fun frameGuardStepsAreKeptAcrossStartsAndResetBySwitches() {
        SeasonalSettings.setSnow(c, true)
        assertEquals(0, SeasonalSettings.slowSteps.value)
        repeat(5) { SeasonalSettings.noteSlow(c) }
        assertEquals(SeasonRules.MAX_SLOW_STEPS, SeasonalSettings.slowSteps.value)
        SeasonalSettings.load(c) // a new start reads the same decision back
        assertEquals(SeasonRules.MAX_SLOW_STEPS, SeasonalSettings.slowSteps.value)
        assertFalse(SeasonRules.animates(phone, SeasonalSettings.slowSteps.value))
        SeasonalSettings.setMode(c, SeasonMode.AUTO)
        SeasonalSettings.load(c)
        assertEquals(0, SeasonalSettings.slowSteps.value)
        SeasonalSettings.noteSlow(c); SeasonalSettings.setSnow(c, true); SeasonalSettings.load(c)
        assertEquals(0, SeasonalSettings.slowSteps.value)
    }

    @Test fun platformTodayMatchesLocalDate() {
        val before = LocalDate.now()
        val got = platformToday()
        assertTrue(got == before || got == LocalDate.now())
    }
}
