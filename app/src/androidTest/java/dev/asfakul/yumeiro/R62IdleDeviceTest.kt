/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.Debug
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * r62 item 8 (Android + TV stability, idle audit): the app left alone on its home screen, then in the background,
 * must not grow threads, keep burning CPU, hold wake locks or grow memory. Every 30 s: thread count by group, CPU
 * time of the process (/proc/self/stat utime+stime), PSS, and the app's wake locks from `dumpsys power`.
 * Budgets: foreground idle CPU < [FG_CPU_PCT] % of one core, background < [BG_CPU_PCT] %, thread growth <=
 * [MAX_THREAD_GROWTH], PSS growth < [MAX_PSS_GROWTH_MB] MB, no wake lock held in the background. Log tag YuIdle;
 * files/stress/r62-idle.txt. Runs on phones and TV (the TV home is the same app).
 */
@RunWith(AndroidJUnit4::class)
class R62IdleDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ins get() = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = ins.targetContext
    private val log = StringBuilder()

    private fun shell(cmd: String): String = runCatching {
        ins.uiAutomation.executeShellCommand(cmd).let { pfd ->
            android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes().decodeToString() }
        }
    }.getOrDefault("")

    /** utime + stime of this process in ms. */
    private fun cpuMs(): Long = runCatching {
        val f = File("/proc/self/stat").readText().substringAfterLast(')').trim().split(' ')
        // After ")": state(0) ppid(1) … utime(11) stime(12), in clock ticks (100 Hz on Android).
        (f[11].toLong() + f[12].toLong()) * 10L
    }.getOrDefault(0L)

    private fun wakeLocks(): List<String> =
        shell("dumpsys power").lines().filter { it.contains("WAKE_LOCK", true) && it.contains("uid=${android.os.Process.myUid()}") }.map { it.trim().take(160) }

    private fun threadGroups(): String = Thread.getAllStackTraces().keys.groupingBy { t ->
        t.name.takeWhile { !it.isDigit() && it != '-' && it != ':' && it != '#' }.ifBlank { "other" }.take(18)
    }.eachCount().entries.sortedByDescending { it.value }.take(8).joinToString { "${it.key} ${it.value}" }

    private data class S(val cpuMs: Long, val at: Long, val threads: Int, val pss: Int, val locks: List<String>)

    private fun sample(label: String, prev: S?): S {
        val pss = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }.totalPss / 1024
        val s = S(cpuMs(), SystemClock.elapsedRealtime(), Thread.activeCount().coerceAtLeast(Thread.getAllStackTraces().size), pss, wakeLocks())
        val pct = prev?.let { (s.cpuMs - it.cpuMs) * 100.0 / (s.at - it.at).coerceAtLeast(1) } ?: 0.0
        val line = "$label cpu=${"%.1f".format(pct)}% threads=${s.threads} pss=${s.pss}MB wakeLocks=${s.locks.size} groups=[${threadGroups()}]" +
            if (s.locks.isNotEmpty()) " locks=${s.locks}" else ""
        Log.i("YuIdle", line)
        log.append(line).append('\n')
        return s
    }

    private fun phase(name: String, minutes: Int): Pair<S, S> {
        SystemClock.sleep(20_000) // let the start / switch settle first
        val first = sample("$name start", null)
        var prev = first
        repeat(minutes * 2) { i -> SystemClock.sleep(30_000); prev = sample("$name t=${(i + 1) * 0.5}m", prev) }
        return first to prev
    }

    @Test fun idleAppStaysQuietOnScreenAndInTheBackground() {
        rule.waitForIdle()
        dev.asfakul.yumeiro.online.OnboardingGate.release()
        // Foreground: the home screen, nobody touching it.
        val (f0, f1) = phase("foreground", FG_MINUTES)
        val fgCpu = (f1.cpuMs - f0.cpuMs) * 100.0 / (f1.at - f0.at)
        // Background: Home pressed (the activity stops; background work must wind down).
        shell("input keyevent KEYCODE_HOME")
        val (b0, b1) = phase("background", BG_MINUTES)
        val bgCpu = (b1.cpuMs - b0.cpuMs) * 100.0 / (b1.at - b0.at)
        File(ctx.filesDir, "stress").apply { mkdirs() }.resolve("r62-idle.txt").writeText(log.toString())
        Log.i("YuIdle", "RESULT fgCpu=${"%.1f".format(fgCpu)}% bgCpu=${"%.1f".format(bgCpu)}% threads ${f0.threads}->${f1.threads}->${b1.threads} " +
            "pss ${f0.pss}->${f1.pss}->${b1.pss}MB bgWakeLocks=${b1.locks.size}")
        assertTrue("idle on screen used ${"%.1f".format(fgCpu)}% CPU:\n$log", fgCpu < FG_CPU_PCT)
        assertTrue("idle in the background used ${"%.1f".format(bgCpu)}% CPU:\n$log", bgCpu < BG_CPU_PCT)
        assertTrue("threads grew ${f0.threads} -> ${f1.threads} on screen:\n$log", f1.threads - f0.threads <= MAX_THREAD_GROWTH)
        assertTrue("threads grew ${b0.threads} -> ${b1.threads} in the background:\n$log", b1.threads - b0.threads <= MAX_THREAD_GROWTH)
        assertTrue("PSS grew ${f0.pss} -> ${b1.pss} MB while idle:\n$log", b1.pss - f0.pss < MAX_PSS_GROWTH_MB)
        assertTrue("wake locks held in the background: ${b1.locks}", b1.locks.isEmpty())
    }

    private companion object {
        const val FG_MINUTES = 5
        const val BG_MINUTES = 4
        const val FG_CPU_PCT = 12.0
        const val BG_CPU_PCT = 4.0
        const val MAX_THREAD_GROWTH = 6
        const val MAX_PSS_GROWTH_MB = 60
    }
}
