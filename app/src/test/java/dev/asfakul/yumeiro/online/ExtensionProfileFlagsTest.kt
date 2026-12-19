/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * r63 item 7: an extension switched off in one profile stayed off in every profile (one `enabled` flag in
 * extensions/state.json). Each profile now keeps its own switches; the shared list keeps the main profile's.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExtensionProfileFlagsTest {
    private fun ext(n: String, on: Boolean = true, auto: Boolean = true) =
        InstalledExtension(n, n, 1, "https://r", "r", "$n.cs3", "https://r/$n", "x", enabled = on, autoUpdate = auto)

    @Test fun aProfileWithoutItsOwnSwitchesSeesTheMainProfiles() {
        val list = listOf(ext("a"), ext("b", on = false))
        assertEquals(list, ExtensionProfileFlags.applyTo(list, null))
    }

    @Test fun switchesRoundTripAndStayApartFromTheSharedList() {
        val main = listOf(ext("a"), ext("b"))
        val base = ExtensionProfileFlags.of(main)
        // Profile 7 turns "a" off and "b"'s auto-update off.
        val mine = listOf(ext("a", on = false), ext("b", auto = false))
        val stored = ExtensionProfileFlags.parse(ExtensionProfileFlags.toJson(mapOf("7" to ExtensionProfileFlags.of(mine))))
        val seen = ExtensionProfileFlags.applyTo(main, stored["7"])
        assertFalse(seen.first { it.internalName == "a" }.enabled)
        assertFalse(seen.first { it.internalName == "b" }.autoUpdate)
        // What goes into the shared list is still the main profile's.
        val written = ExtensionProfileFlags.withBase(mine, base)
        assertTrue(written.all { it.enabled && it.autoUpdate })
    }
}
