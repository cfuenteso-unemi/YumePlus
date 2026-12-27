/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.profiles.Profiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * 22-Dec item 77 A: the per-release reliability suite. scripts/device-check.sh runs this class in phases:
 * - a_prepare: past first run, on the tabs.
 * - the script, with the app outside any test: 20 cold starts, 20 warm starts (Home then back = background/foreground),
 *   10 rotations, 10 theme switches, 10 app-language switches (Android 13+), 100 monkey taps, airplane mode on/off
 *   x3 in the foreground, low-memory trims; it counts crashes (crash buffer) and ANRs, and reads PSS before/after.
 * - b_profiles: 5 profiles, 20 switches; each switch reads only that profile's own value (no mixup).
 * - c_verdict: the script's numbers (instrumentation argument r77): 0 crashes, 0 ANRs, every start reached the screen,
 *   the app alive at the end. Start times and memory are reported ("R77 ..." lines) as evidence.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class R77ReliabilityDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private fun log(m: String) = Log.i("YuR77", m)

    @Test fun a_prepare() {
        FirstRun.toTabs(rule)
        Thread.sleep(5_000)
        log("prepared")
    }

    @Test fun b_profiles() {
        FirstRun.toTabs(rule)
        val made = ArrayList<String>()
        try {
            while (Profiles.all(ctx).size < 5) made += Profiles.add(ctx, "R77 P${Profiles.all(ctx).size + 1}", Profiles.all(ctx).first().tone).id
            val ids = Profiles.all(ctx).map { it.id }.take(5)
            ids.forEach { id ->
                assertTrue(Profiles.select(ctx, id) || Profiles.currentId(ctx) == id)
                ctx.getSharedPreferences(Profiles.prefsName(ctx, "r77_marker"), Context.MODE_PRIVATE).edit().putString("who", id).commit()
            }
            var mixups = 0
            repeat(20) { i ->
                val id = ids[(i * 3 + 1) % ids.size]
                Profiles.select(ctx, id)
                assertEquals("switch ${i + 1}", id, Profiles.currentId(ctx))
                val who = ctx.getSharedPreferences(Profiles.prefsName(ctx, "r77_marker"), Context.MODE_PRIVATE).getString("who", null)
                if (who != id) { mixups++; log("mixup at switch ${i + 1}: open=$id read=$who") }
            }
            log("R77 profiles=5 switches=20 mixups=$mixups")
            assertEquals("no profile mixup", 0, mixups)
        } finally {
            Profiles.select(ctx, Profiles.DEFAULT)
            made.forEach { runCatching { Profiles.remove(ctx, it) } }
        }
    }

    @Test fun c_verdict() {
        val raw = InstrumentationRegistry.getArguments().getString("r77").orEmpty()
        log("R77 script: $raw")
        val m = raw.split(' ').mapNotNull { kv -> kv.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
        assertTrue("the script ran: '$raw'", m.isNotEmpty())
        assertEquals("crashes during the suite", "0", m["crashes"])
        assertEquals("ANRs during the suite", "0", m["anr"])
        assertEquals("cold starts that reached the screen", "20", m["cold_ok"])
        assertEquals("warm starts that reached the screen", "20", m["warm_ok"])
        assertEquals("alive after airplane / low memory / monkey", "1", m["alive"])
        log("R77_RESULT PASS cold_median_ms=${m["cold_median"]} warm_median_ms=${m["warm_median"]} pss_kb=${m["pss_start"]}->${m["pss_end"]}")
    }
}
