/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r76

import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.online.OnlineSettings
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.shorts.RestShortsProviders
import dev.asfakul.yumeiro.shorts.ShortsProviders
import dev.asfakul.yumeiro.shorts.ShortsSettings
import dev.asfakul.yumeiro.ui.theme.AccentTone
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Owner (26 Dec): "Yumeiro has a profile system, so another profile starts fresh." The Shorts list, settings and
 * REST entries are the open profile's own files; a new profile starts empty; its API keys are its own and leave
 * with it. A profile switch restarts the app, so a switch here = select + the stores reloading.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class R84ShortsProfilesTest {
    private val c get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun reload() { ShortsProviders.resetForTest(); ShortsSettings.resetForTest(); RestShortsProviders.resetForTest() }

    // Profiles is process-wide: start and end with only the default profile, so no other test sees ours.
    @Before fun clean() { Profiles.resetForTests(c); reload() }
    @After fun back() { Profiles.resetForTests(c); reload() }

    @Test fun aNewProfileStartsFreshAndTheFirstKeepsItsOwn() {
        reload()
        ShortsProviders.place(c, "DramaBox", ShortsProviders.Placement.SHORTS)
        ShortsSettings.update(c) { it.copy(speed = 1.5f, axis = ShortsSettings.Axis.HORIZONTAL) }
        val kid = Profiles.add(c, "Kid", AccentTone.entries.first())
        Profiles.select(c, kid.id); reload()
        ShortsProviders.init(c); ShortsSettings.init(c); RestShortsProviders.init(c)
        assertEquals("a new profile has no Shorts providers", ShortsProviders.State(), ShortsProviders.state.value.copy(version = 0))
        assertEquals("a new profile has the default Shorts settings", ShortsSettings.State(), ShortsSettings.state.value)
        assertTrue(RestShortsProviders.entries.value.isEmpty())
        ShortsProviders.place(c, "ReelShort", ShortsProviders.Placement.BOTH)
        Profiles.select(c, Profiles.DEFAULT); reload()
        ShortsProviders.init(c); ShortsSettings.init(c)
        assertEquals("the first profile keeps its own list", listOf("DramaBox"), ShortsProviders.state.value.members)
        assertEquals(1.5f, ShortsSettings.state.value.speed)
        listOf("shorts_providers", "shorts_rest", "shorts_settings").forEach { assertTrue("$it is per profile", it in Profiles.SCOPED_PREFS) }
    }

    @Test fun apiKeysAreEachProfilesOwnAndLeaveWithIt() {
        val kid = Profiles.add(c, "Kid 2", AccentTone.entries.first())
        OnlineSettings.setSecret(c, RestShortsProviders.keyPrefix(Profiles.DEFAULT) + "https://a.example", "main-key-0001")
        OnlineSettings.setSecret(c, RestShortsProviders.keyPrefix(kid.id) + "https://a.example", "kid-key-00002")
        Profiles.select(c, kid.id)
        assertEquals("kid-key-00002", RestShortsProviders.key(c, "https://a.example"))
        Profiles.select(c, Profiles.DEFAULT)
        assertEquals("main-key-0001", RestShortsProviders.key(c, "https://a.example"))
        RestShortsProviders.forgetProfile(c, kid.id)
        assertNull("a removed profile's key is gone", OnlineSettings.secret(RestShortsProviders.keyPrefix(kid.id) + "https://a.example"))
        assertEquals("another profile's key is untouched", "main-key-0001", RestShortsProviders.key(c, "https://a.example"))
        val wipe = java.io.File("src/main/java/dev/asfakul/yumeiro/profiles/ProfileData.kt").takeIf { it.exists() }
            ?: java.io.File("app/src/main/java/dev/asfakul/yumeiro/profiles/ProfileData.kt")
        assertTrue("profile delete / reset forgets the Shorts keys", "RestShortsProviders.forgetProfile" in wipe.readText())
    }
}
