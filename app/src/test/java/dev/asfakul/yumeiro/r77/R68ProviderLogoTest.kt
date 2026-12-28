/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r77

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.ui.components.ProviderLogoSettings
import dev.asfakul.yumeiro.ui.components.cleanLogoUrl
import dev.asfakul.yumeiro.ui.screens.online.ExtensionLogos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 22-Dec item 68 C/D: provider logo switch, the user's own logo first in the chain, kept per profile. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class R68ProviderLogoTest {
    private val c: Context = ApplicationProvider.getApplicationContext()

    @Test fun onlyRealAddressesAreAccepted() {
        assertEquals("https://x.org/a.png", cleanLogoUrl("  https://x.org/a.png "))
        assertNull(cleanLogoUrl("ftp://x.org/a.png"))
        assertNull(cleanLogoUrl("https://"))
        assertNull(cleanLogoUrl(""))
        assertNull(cleanLogoUrl(null))
    }

    @Test fun overrideComesFirstAndSurvivesReload() {
        assertTrue(ProviderLogoSettings.setOverride(c, "R68Prov", "https://logo.example/r68.png"))
        assertEquals("https://logo.example/r68.png", ExtensionLogos.urlFor("R68Prov", 1))
        ProviderLogoSettings.load(c)
        assertEquals("https://logo.example/r68.png", ProviderLogoSettings.overrideFor("R68Prov"))
        // An invalid address clears it.
        assertFalse(ProviderLogoSettings.setOverride(c, "R68Prov", "not a url"))
        assertNull(ProviderLogoSettings.overrideFor("R68Prov"))
    }

    @Test fun showSwitchDefaultsOnAndPersists() {
        ProviderLogoSettings.load(c)
        assertTrue(ProviderLogoSettings.show.value)
        ProviderLogoSettings.setShow(c, false)
        ProviderLogoSettings.load(c)
        assertFalse(ProviderLogoSettings.show.value)
        ProviderLogoSettings.setShow(c, true)
    }

    @Test fun clearCacheForgetsLookups() {
        ProviderLogoSettings.setOverride(c, "R68Clear", "https://logo.example/c.png")
        ProviderLogoSettings.clearCache(c)
        assertTrue(ExtensionLogos.knownUrls().isEmpty())
        ProviderLogoSettings.setOverride(c, "R68Clear", null)
    }

    @Test fun keptPerProfileAndBackedUp() {
        assertTrue("provider_logos" in Profiles.SCOPED_PREFS)
    }
}
