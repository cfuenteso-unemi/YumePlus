/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.app.ActivityManager
import android.content.Context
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
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r73 item 70 A/B: a crash while Yumeiro is on screen ends on Yumeiro's own recovery screen, not Android's dialog.
 * The real uncaught handler chain runs (DiskFullGuard → ExtensionGuard → CrashLog); only the final process kill is
 * replaced, because this test lives in the app's process.
 *  a. the report is written with its type (Unknown, fatal) and the crash message;
 *  b. the recovery screen opens in the separate :restart process with the message, Try again and Close;
 *  c. Try again has focus first with a remote or keyboard (the first D-pad key lands on it);
 *  d. Try again opens Yumeiro again and the recovery screen is gone.
 * Log tag R73CR: R73CR_RESULT <part> PASS, RESULT PASS.
 */
@RunWith(AndroidJUnit4::class)
class R73CrashRecoveryDeviceTest {
    @get:Rule val hang = HangDumpRule()
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = inst.targetContext
    private val device get() = UiDevice.getInstance(inst)
    private fun log(s: String) = Log.i("R73CR", s)

    @After fun tearDown() { CrashRecovery.endProcessForTests = null }

    private fun restartProcessRunning(): Boolean =
        (ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).runningAppProcesses.orEmpty()
            .any { it.processName == ctx.packageName + ":restart" }

    @Test fun crashOnScreenShowsRecoveryAndTryAgainReopens() {
        // The reopened app asks for its start-up permissions (runs 51686065201 and 51687980922: the system dialog
        // covered Yumeiro in d). Those prompts are normal start-up behaviour, not part of the recovery screen.
        listOf("android.permission.READ_MEDIA_VIDEO", "android.permission.READ_MEDIA_AUDIO", "android.permission.POST_NOTIFICATIONS",
            "android.permission.READ_EXTERNAL_STORAGE")
            .forEach { p -> runCatching { inst.uiAutomation.grantRuntimePermission(ctx.packageName, p) } }
        ActivityScenario.launch(MainActivity::class.java).use {
            inst.waitForIdleSync()
            SystemClock.sleep(1_500)
            val before = CrashLog.list(ctx).map { r -> r.file.name }.toSet()
            var ended = false
            CrashRecovery.endProcessForTests = { ended = true }
            val crash = IllegalStateException("r73 test crash on purpose")
            val worker = Thread({ Thread.getDefaultUncaughtExceptionHandler()!!.uncaughtException(Thread.currentThread(), crash) }, "r73-crash")
            worker.start(); worker.join(15_000)
            assertTrue("the handler did not reach the recovery path", ended)

            val report = CrashLog.list(ctx).firstOrNull { r -> r.file.name !in before && r.kind == "Crash" }
            val text = report?.file?.readText().orEmpty()
            log("report=${report?.file?.name}\n${text.lineSequence().take(8).joinToString("\n")}")
            assertTrue("a: no new crash report", report != null)
            assertTrue("a: report lacks the message", text.contains("r73 test crash on purpose"))
            assertTrue("a: report lacks the type line", text.contains("Type: Unknown (fatal)"))
            log("R73CR_RESULT a PASS")

            val title = ctx.getString(R.string.crash_recovery_title)
            assertTrue("b: recovery screen not shown", device.wait(Until.hasObject(By.text(title)), 15_000))
            assertTrue("b: Try again missing", device.hasObject(By.text(ctx.getString(R.string.try_again))))
            assertTrue("b: Close missing", device.hasObject(By.text(ctx.getString(R.string.close))))
            assertTrue("b: the screen is not in the :restart process", restartProcessRunning())
            log("R73CR_RESULT b PASS")

            // A phone starts in touch mode, where Android focuses no button; the first D-pad key (TV remote,
            // keyboard) leaves touch mode and must land on Try again.
            if (!device.findObject(By.text(ctx.getString(R.string.try_again))).isFocused) {
                device.pressDPadDown()
                SystemClock.sleep(500)
            }
            val tryAgain = device.findObject(By.text(ctx.getString(R.string.try_again)))
            assertTrue("c: Try again is not focused first", tryAgain.isFocused)
            log("R73CR_RESULT c PASS")

            tryAgain.click()
            assertTrue("d: recovery screen still shown", device.wait(Until.gone(By.text(title)), 15_000))
            assertTrue("d: Yumeiro did not come back", device.wait(Until.hasObject(By.pkg(ctx.packageName).depth(0)), 15_000))
            val deadline = SystemClock.uptimeMillis() + 10_000
            while (restartProcessRunning() && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(250)
            assertTrue("d: the :restart helper process stayed alive", !restartProcessRunning())
            log("R73CR_RESULT d PASS")
            log("RESULT PASS")
        }
    }
}
