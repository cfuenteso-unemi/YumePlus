/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import dev.asfakul.yumeiro.diagnostics.CrashLog
import dev.asfakul.yumeiro.diagnostics.CrashRecovery
import dev.asfakul.yumeiro.diagnostics.DiagLog
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Item 70 (spec C): a coroutine that fails with no handler of its own goes through the app-wide coroutine handler
 * (found by ServiceLoader in this build, R8 included) before the crash path.
 *  a. the handler is packaged: ServiceLoader finds CoroutineCrashRecorder;
 *  b. a real coroutine on Dispatchers.Default throws: DiagLog gets "uncaught in coroutine <name>" with its type;
 *  c. it is not swallowed: the crash report is written and the recovery screen opens (only the final kill is replaced).
 * Log tag R73CO: RESULT PASS.
 */
@RunWith(AndroidJUnit4::class)
class R73CoroutineCrashDeviceTest {
    @get:Rule val hang = HangDumpRule()
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private val device get() = UiDevice.getInstance(inst)
    private fun log(s: String) = Log.i("R73CO", s)

    @After fun tearDown() { CrashRecovery.endProcessForTests = null }

    @Test fun uncaughtCoroutineIsRecordedAndStillCrashes() {
        val found = java.util.ServiceLoader.load(CoroutineExceptionHandler::class.java, CoroutineExceptionHandler::class.java.classLoader)
            .map { it.javaClass.name }
        log("a: handlers=$found")
        assertTrue("a: the app-wide handler is not packaged ($found)", found.any { it.endsWith(".CoroutineCrashRecorder") })

        ActivityScenario.launch(MainActivity::class.java).use {
            inst.waitForIdleSync()
            SystemClock.sleep(1_500)
            val before = CrashLog.list(ctx).map { r -> r.file.name }.toSet()
            val ended = java.util.concurrent.atomic.AtomicBoolean(false)
            CrashRecovery.endProcessForTests = { ended.set(true) }
            CoroutineScope(Dispatchers.Default + CoroutineName("r73-co-test")).launch { throw IllegalStateException("r73 coroutine crash on purpose") }
            val deadline = SystemClock.uptimeMillis() + 15_000
            while (!ended.get() && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(100)

            val line = DiagLog.events().lastOrNull { e -> e.where == "coroutine" }?.msg.orEmpty()
            log("b: $line")
            assertTrue("b: no coroutine entry in DiagLog ($line)", line.contains("uncaught in coroutine r73-co-test") && line.contains("IllegalStateException") && line.contains("(fatal)"))

            assertTrue("c: the crash path did not run after the handler", ended.get())
            val report = CrashLog.list(ctx).firstOrNull { r -> r.file.name !in before && r.kind == "Crash" }
            assertTrue("c: no crash report", report?.file?.readText().orEmpty().contains("r73 coroutine crash on purpose"))
            val title = ctx.getString(R.string.crash_recovery_title)
            assertTrue("c: recovery screen not shown", device.wait(Until.hasObject(By.text(title)), 15_000))
            device.findObject(By.text(ctx.getString(R.string.close)))?.click()
            device.wait(Until.gone(By.text(title)), 10_000)
            log("RESULT PASS")
        }
    }
}
