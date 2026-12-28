/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.profiles

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.ui.theme.AccentTone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * r41 item 57: each profile has its own settings. A new profile starts as a copy of the main profile's settings and
 * then changes on its own; device-wide files stay shared; backup / reset see the real files.
 * Old code: changing the player speed in the second profile changed it in the main profile too.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProfilePrefsTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()
    private fun player() = ctx.getSharedPreferences("mt_player", Context.MODE_PRIVATE)
    private fun file(name: String) = File(File(ctx.applicationInfo.dataDir, "shared_prefs"), "$name.xml")

    @Before fun setUp() { Profiles.resetForTests(ctx); player().edit().clear().commit() }
    @After fun tearDown() { Profiles.select(ctx, Profiles.DEFAULT); player().edit().clear().commit(); Profiles.resetForTests(ctx) }

    @Test fun settingsAreEachProfilesOwn() {
        player().edit().putFloat("speed", 1.5f).putBoolean("auto_skip", true).commit()
        ctx.getSharedPreferences("mt_network", Context.MODE_PRIVATE).edit().putString("dns", "main").commit()
        val kid = Profiles.add(ctx, "Kid", AccentTone.SAKURA)
        Profiles.select(ctx, kid.id)
        assertEquals("22-Dec item 21: a new profile starts at the defaults", 1f, player().getFloat("speed", 1f))
        assertFalse(player().getBoolean("auto_skip", false))
        player().edit().putFloat("speed", 2f).commit()
        assertEquals("device-wide settings stay shared", "main", ctx.getSharedPreferences("mt_network", Context.MODE_PRIVATE).getString("dns", null))
        assertEquals("backup and reset see the real file", 1.5f, ProfilePrefs.raw(ctx, "mt_player").getFloat("speed", 1f))
        Profiles.select(ctx, Profiles.DEFAULT)
        assertEquals("the kid's change stays in the kid's profile", 1.5f, player().getFloat("speed", 1f))
        player().edit().putFloat("speed", 0.75f).commit()
        Profiles.select(ctx, kid.id)
        assertEquals("copied once, not again", 2f, player().getFloat("speed", 1f))
        Profiles.select(ctx, Profiles.DEFAULT)
        assertTrue(Profiles.remove(ctx, kid.id))
        assertFalse("its settings go with it", file("mt_player@p${kid.id}").isFile)
    }

    /** A profile made before 22-Dec item 21 (no fresh mark) keeps the old one-time copy, so nothing changes for it. */
    @Test fun anOlderProfileStillGetsItsOneCopy() {
        player().edit().putFloat("speed", 1.5f).commit()
        val old = Profiles.add(ctx, "Old", AccentTone.SAKURA)
        ProfilePrefs.raw(ctx, ProfilePrefs.SEEDED).edit().remove(ProfilePrefs.FRESH + "@p${old.id}").commit()
        Profiles.select(ctx, old.id)
        assertEquals(1.5f, player().getFloat("speed", 1f))
    }

    @Test fun routeOnlyTouchesSettingsFiles() {
        val kid = Profiles.add(ctx, "Kid", AccentTone.SAKURA)
        Profiles.select(ctx, kid.id)
        assertEquals("mt_player@p${kid.id}", ProfilePrefs.route(ctx, "mt_player"))
        assertEquals("profiles", ProfilePrefs.route(ctx, "profiles"))
        assertEquals("online_settings", ProfilePrefs.route(ctx, "online_settings"))
        Profiles.select(ctx, Profiles.DEFAULT)
        assertEquals("mt_player", ProfilePrefs.route(ctx, "mt_player"))
    }
}
