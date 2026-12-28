/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.lagradost.cloudstream3.CloudStreamApp
import com.lagradost.cloudstream3.utils.extractorApis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale

/**
 * r75 parity: extension repos build against CloudStream's master/pre-release library, Yumeiro shipped 4.8.0. Code the
 * newer library has (extractors, changed signatures) worked in CloudStream and failed only in Yumeiro. These checks
 * pin the bundled library to the API extensions are built against, keep the 4.8-era entry points that installed
 * extensions still call, and guard the one call whose meaning changed in 4.9 (setContext).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class R75CloudStreamLibraryTest {

    @Test fun extractorsAddedIn49AreRegisteredForLoadExtractor() {
        val names = extractorApis.map { it.javaClass.name }.toSet()
        for (c in listOf("Hexload", "HubuCloud", "Playmate")) {
            assertTrue("$c missing from extractorApis", "com.lagradost.cloudstream3.extractors.$c" in names)
        }
    }

    @Test fun preReleaseSuspendAesHandlerExists() {
        // Extensions built against the pre-release call the suspend form (4.8.0 only had a blocking one).
        val m = Class.forName("com.lagradost.cloudstream3.extractors.helper.AesHelper").methods.filter { it.name == "cryptoAESHandler" }
        val sigs = m.map { it.parameterTypes.joinToString(",") { p -> p.simpleName } }
        assertTrue("suspend cryptoAESHandler missing: $sigs", "String,byte[],boolean,boolean,Continuation" in sigs)
    }

    @Test fun everyGetCurrentLocaleFacadeExtensionsCallResolves() {
        val want = Locale.getDefault().toLanguageTag()
        for (c in listOf("SubtitleHelperKt", "SubtitleHelperPlatform_jvmKt", "SubtitleHelperPlatform_androidKt")) {
            val v = Class.forName("com.lagradost.cloudstream3.utils.$c").getMethod("getCurrentLocale").invoke(null)
            assertEquals(c, want, v)
        }
    }

    @Test fun libraryGetsARealContext() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        CloudStreamApp.init(ctx)
        assertNotNull("com.lagradost.api.getContext() is null after init", com.lagradost.api.getContext())
    }

    @Test fun noWeakReferencePassedToSetContext() {
        // 4.9 takes the Context itself; a WeakReference compiles (Any?) but the library then stores null.
        val root = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }
        val bad = root.walkTopDown().filter { it.extension == "kt" }
            .filter { Regex("""setContext\(\s*WeakReference""").containsMatchIn(it.readText()) }.map { it.path }.toList()
        assertTrue("setContext(WeakReference) in $bad", bad.isEmpty())
    }
}
