/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.fork

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LibraryHealerTest {
    @Test fun resolvesRootRelativeCoverAgainstProviderBase() {
        assertTrue(LibraryHealer.isBadCover("/covers/one.jpg"))
        assertEquals(
            "https://manga.example/covers/one.jpg",
            LibraryHealer.sanitizeCover("/covers/one.jpg", baseUrl = "https://manga.example/catalog"),
        )
    }
}
