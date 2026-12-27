/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r73

import dev.asfakul.yumeiro.sources.tachiyomi.TachiyomiExtensions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** An extension that needs a newer Android says so (TV api24 run 51608593636 showed "Not a valid APK"). */
class R73ExtensionAndroidVersionTest {
    @Test fun aNewerAndroidIsNamed() {
        assertEquals("This extension needs Android 8.0 or newer; this device has Android 7.0", TachiyomiExtensions.unsupportedMessage(26, 24))
        assertEquals("This extension needs Android 16 or newer; this device has Android 14", TachiyomiExtensions.unsupportedMessage(36, 34))
        assertNull("the device is new enough: another reason", TachiyomiExtensions.unsupportedMessage(26, 26))
        assertNull("unknown minSdk", TachiyomiExtensions.unsupportedMessage(null, 24))
        assertEquals("(API 40)", TachiyomiExtensions.androidName(40))
    }
}
