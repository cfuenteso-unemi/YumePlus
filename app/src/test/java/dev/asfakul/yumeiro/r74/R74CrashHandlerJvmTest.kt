/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r74

import android.app.Activity
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.diagnostics.CrashLog
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * r74: since item 70c, a background-thread exception while an activity was started made the crash handler end
 * "the process". Under Robolectric that is the Gradle test JVM (exit value 10): CI runs 51692637421 and 51697131511
 * lost 134 test classes (4326 -> 3773 tests) without a failure naming them. Here the JVM must still be alive after.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class R74CrashHandlerJvmTest {
    @Test fun aBackgroundCrashWithAnActivityOnScreenDoesNotEndTheTestJvm() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        CrashLog.install(ctx)
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val t = Thread({ throw IllegalStateException("r74 test crash") }, "r74-crash")
        t.start(); t.join(5_000)
        activity.finish()
        assertTrue("the test JVM survived the handler", true)
    }
}
