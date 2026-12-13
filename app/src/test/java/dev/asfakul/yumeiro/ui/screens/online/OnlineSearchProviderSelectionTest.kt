/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.online

import org.junit.Assert.assertEquals
import org.junit.Test

class OnlineSearchProviderSelectionTest {
    private data class Provider(val name: String)

    private val providers = listOf(Provider("Aniyomi"), Provider("CloudStream"), Provider("Mihon"))

    @Test
    fun allSourcesAreSelectedWhenNoProviderIsChosen() {
        assertEquals(providers, filterSearchProviders(providers, null) { it.name })
    }

    @Test
    fun selectingProviderLimitsSearchToThatProvider() {
        assertEquals(listOf(providers[1]), filterSearchProviders(providers, "CloudStream") { it.name })
    }

    @Test
    fun unavailableProviderReturnsNoSearchTargets() {
        assertEquals(emptyList<Provider>(), filterSearchProviders(providers, "Missing") { it.name })
    }
}
