/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r74

import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.FeatureFlags
import dev.asfakul.yumeiro.diagnostics.FeatureContainment
import dev.asfakul.yumeiro.diagnostics.FeatureContainment.Feature
import dev.asfakul.yumeiro.diagnostics.FeatureContainment.Health
import dev.asfakul.yumeiro.diagnostics.StartupGuard
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 22-Dec item 72: errors count against their own feature; a switched-off feature reads off; Safe Mode after 3 crashed starts. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class R74FeatureContainmentTest {
    private val ctx: android.content.Context = ApplicationProvider.getApplicationContext()

    @After fun clean() {
        ctx.getSharedPreferences("feature_switches", 0).edit().clear().commit()
        ctx.getSharedPreferences("yu_startup_guard", 0).edit().clear().commit()
        FeatureContainment.resetForTest(); StartupGuard.resetForTest(); FeatureFlags.reload()
    }

    private fun err(cls: String) = RuntimeException("x").apply { stackTrace = arrayOf(StackTraceElement(cls, "run", "F.kt", 1)) }

    @Test fun classifiesByWhereAndStack() {
        assertEquals(Feature.YTG_CLOUD, FeatureContainment.classify("init", err("dev.asfakul.yumeiro.cloud.CloudTd")))
        assertEquals(Feature.TELEGRAM, FeatureContainment.classify("x", err("dev.asfakul.yumeiro.online.telegram.td.TgAccounts")))
        assertEquals(Feature.EXTENSIONS, FeatureContainment.classify("Extension code on main", err("com.example.Foo")))
        assertNull(FeatureContainment.classify("x", err("java.lang.Thread")))
    }

    @Test fun healthFromRecentErrorsOnly() {
        val now = 10_000_000L
        assertEquals(Health.HEALTHY, FeatureContainment.healthOf(emptyList(), now))
        assertEquals(Health.DEGRADED, FeatureContainment.healthOf(listOf(now - 1), now))
        assertEquals(Health.FAILING, FeatureContainment.healthOf(listOf(now - 1, now - 2, now - 3), now))
        assertEquals(Health.HEALTHY, FeatureContainment.healthOf(listOf(now - FeatureContainment.WINDOW_MS - 1), now))
    }

    @Test fun oneFeatureFailingLeavesTheOthersHealthy() {
        repeat(3) { FeatureContainment.noteError("init", err("dev.asfakul.yumeiro.cloud.CloudTd")) }
        assertEquals(Health.FAILING, FeatureContainment.health(Feature.YTG_CLOUD))
        assertEquals(Health.HEALTHY, FeatureContainment.health(Feature.PLAYER))
        FeatureContainment.reset(Feature.YTG_CLOUD)
        assertEquals(Health.HEALTHY, FeatureContainment.health(Feature.YTG_CLOUD))
    }

    @Test fun killSwitchTurnsOnlyThatFeaturesFlagsOff() {
        FeatureFlags.attach(ctx); FeatureFlags.reload()
        assertTrue(FeatureFlags.on(ctx, FeatureFlags.Flag.TELEGRAM_PUBLIC))
        FeatureContainment.setOff(ctx, Feature.TELEGRAM, true)
        assertFalse(FeatureFlags.on(ctx, FeatureFlags.Flag.TELEGRAM_PUBLIC))
        assertFalse(FeatureFlags.isOn(FeatureFlags.Flag.TELEGRAM_LOGIN))
        assertTrue("other features untouched", FeatureFlags.on(ctx, FeatureFlags.Flag.UPCOMING))
        FeatureContainment.setOff(ctx, Feature.TELEGRAM, false)
        assertTrue(FeatureFlags.on(ctx, FeatureFlags.Flag.TELEGRAM_PUBLIC))
    }

    @Test fun safeModeAfterThreeCrashedStartsAndOnlyThen() {
        FeatureFlags.attach(ctx)
        repeat(2) { StartupGuard.begin(ctx); StartupGuard.crashed(ctx) }
        StartupGuard.begin(ctx)
        assertFalse(StartupGuard.safeMode(ctx))
        StartupGuard.confirm(ctx) // a stable start resets the count
        repeat(2) { StartupGuard.begin(ctx); StartupGuard.crashed(ctx) }
        assertFalse(StartupGuard.safeMode(ctx))
        StartupGuard.begin(ctx); StartupGuard.crashed(ctx)
        assertTrue(StartupGuard.safeMode(ctx))
        FeatureFlags.reload()
        assertFalse("every switchable feature is off", FeatureFlags.on(ctx, FeatureFlags.Flag.SCRIPTS_VEGA))
        StartupGuard.leaveSafeMode(ctx)
        assertTrue(FeatureFlags.on(ctx, FeatureFlags.Flag.SCRIPTS_VEGA))
    }

    @Test fun aCrashAfterTheStartWasStableDoesNotCount() {
        StartupGuard.begin(ctx); StartupGuard.confirm(ctx); StartupGuard.crashed(ctx)
        assertEquals(0, ctx.getSharedPreferences("yu_startup_guard", 0).getInt("crashed_starts", 0))
    }
}
