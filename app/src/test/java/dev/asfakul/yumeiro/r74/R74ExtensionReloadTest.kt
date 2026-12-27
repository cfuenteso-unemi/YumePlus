/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r74

import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.online.ExtensionManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** 22-Dec item 76 B: a failed extension says "Extension unavailable" with Reload; Reload of nothing installed is a no. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class R74ExtensionReloadTest {
    @Test fun reloadOfAMissingExtensionIsFalse() = runBlocking {
        assertFalse(ExtensionManager.reload(ApplicationProvider.getApplicationContext(), "no.such.extension"))
    }

    @Test fun theCardOffersReloadNotTheRawError() {
        val src = File("src/main/java/dev/asfakul/yumeiro/ui/screens/online/ExtensionsScreen.kt").readText()
        assertTrue(src.contains("extension_reload_\${ext.internalName}"))
        assertTrue(src.contains("ExtensionManager.reload(context, ext.key)"))
        assertFalse("raw error text is gone", src.contains("stringResource(R.string.couldnt_start, it)"))
    }
}
