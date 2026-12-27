/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.diagnostics.CrashLog
import dev.asfakul.yumeiro.diagnostics.DiagLog
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * r73 item 70 C (ANR watchdog): a main thread frozen long enough for Android's "isn't responding" (5 s) is reported
 * WHILE it is still frozen, so the report exists even when Android kills the app.
 *  a. 5 s into a 6.5 s freeze (main thread still blocked) the diagnostics log has a Freeze entry "still not responding";
 *  b. at the same moment a "Freeze" crash report exists whose stack names the frozen call (freezeMainThreadForTest);
 *  c. the app answers again after the freeze (the watchdog never blocks the main thread itself).
 * Log tag R73FR: R73FR_RESULT <part> PASS, RESULT PASS.
 */
@RunWith(AndroidJUnit4::class)
class R73FreezeReportDeviceTest {
    @get:Rule val hang = HangDumpRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("R73FR", s)

    private fun freezeMainThreadForTest(ms: Long) = SystemClock.sleep(ms)

    @Test fun freezeIsReportedBeforeAndroidCouldKillTheApp() {
        ActivityScenario.launch(MainActivity::class.java).use {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            SystemClock.sleep(2_500) // the watchdog pings once a second; let it settle on the idle app
            val reportsBefore = CrashLog.list(ctx).map { r -> r.file.name }.toSet()
            val wallStart = System.currentTimeMillis() // only entries of this freeze count (start-up can stall on an emulator)
            val started = CountDownLatch(1)
            val frozen = AtomicBoolean(true)
            Handler(Looper.getMainLooper()).post {
                started.countDown()
                freezeMainThreadForTest(6_500)
                frozen.set(false)
            }
            assertTrue("main thread never ran the freeze", started.await(5, TimeUnit.SECONDS))
            val t0 = SystemClock.uptimeMillis()
            SystemClock.sleep(5_000)
            val stillFrozen = frozen.get()
            val entry = DiagLog.events().lastOrNull { e -> e.cat == DiagLog.Cat.FREEZE && e.at >= wallStart && e.msg.contains("still not responding") }
            val report = CrashLog.list(ctx).firstOrNull { r -> r.kind == "Freeze" && r.file.name !in reportsBefore }
            val reportText = report?.file?.readText().orEmpty()
            log("after ${SystemClock.uptimeMillis() - t0} ms: stillFrozen=$stillFrozen entry=${entry?.msg} report=${report?.file?.name}")
            assertTrue("the check must run while the main thread is still frozen", stillFrozen)
            assertTrue("a: no 'still not responding' Freeze entry while frozen", entry != null)
            log("R73FR_RESULT a PASS")
            if (report == null) log("b: reports now: " + CrashLog.list(ctx).joinToString { r -> "${r.file.name}=${r.kind}@${r.time}" } + " · before: $reportsBefore")
            assertTrue("b: no new Freeze report while frozen", report != null)
            assertTrue("b: the report does not name the frozen call:\n$reportText", reportText.contains("freezeMainThreadForTest"))
            log("R73FR_RESULT b PASS")
            val answered = CountDownLatch(1)
            Handler(Looper.getMainLooper()).post { answered.countDown() }
            assertTrue("c: the main thread did not answer after the freeze", answered.await(10, TimeUnit.SECONDS))
            log("R73FR_RESULT c PASS")
            log("RESULT PASS")
        }
    }
}
