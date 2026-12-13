/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later.
 */
package dev.asfakul.yumeiro.fork

import org.junit.Assert.assertEquals
import org.junit.Test

class TitleSourceMetadataTest {
    @Test
    fun keepsSourceAndCountAndNormalizesLanguage() {
        assertEquals(
            listOf("Mihon", "ES", "24 chapters"),
            titleSourceMetadata(" Mihon ", " es ", "24 chapters"),
        )
    }

    @Test
    fun omitsBlankAndAllLanguageValues() {
        assertEquals(
            listOf("LNReader"),
            titleSourceMetadata("LNReader", " all ", " "),
        )
    }

    @Test
    fun removesDuplicateLabels() {
        assertEquals(
            listOf("Mihon", "EN"),
            titleSourceMetadata("Mihon", "en", "Mihon"),
        )
    }
}
