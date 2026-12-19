/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.benchmark

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.TraceSectionMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * G12 X2: cold start of the R8 preview build, without any AOT (what a fresh install from an APK
 * gets before ART has profiled it) and with the baseline profile. Results land in the
 * `*-benchmarkData.json` the workflow uploads (timeToInitialDisplayMs, timeToFullDisplayMs).
 */
@RunWith(AndroidJUnit4::class)
class StartupBenchmark {
    @get:Rule val rule = MacrobenchmarkRule()

    @Test fun coldStartNoCompilation() = start(CompilationMode.None())

    @Test fun coldStartBaselineProfile() = start(CompilationMode.Partial(BaselineProfileMode.Require))

    // r63 item 28a: the first video of a session (app already on Home, a video opened from a file manager), from the
    // player being asked to open it to its first rendered frame (the app's "YuPlayerOpen" trace section, which
    // PlaybackTimings writes). The debug build the device tests use is never AOT-compiled, so only this build shows
    // what the baseline profile does for the player screen.
    @Test fun playerFirstOpenNoCompilation() = playerOpen(CompilationMode.None())

    @Test fun playerFirstOpenBaselineProfile() = playerOpen(CompilationMode.Partial(BaselineProfileMode.Require))

    @OptIn(ExperimentalMetricApi::class)
    private fun playerOpen(mode: CompilationMode) {
        var path = ""
        rule.measureRepeated(
            packageName = TARGET,
            metrics = listOf(TraceSectionMetric("YuPlayerOpen", TraceSectionMetric.Mode.First)),
            compilationMode = mode,
            startupMode = null,
            iterations = 6,
            setupBlock = {
                Journeys.grantPermissions(device)
                killProcess()
                startActivityAndWait()
                Journeys.firstFrameSettles(device)
                Journeys.passWelcome(device)
                path = LocalVideo.put(device).orEmpty()
            },
        ) {
            LocalVideo.open(device, path)
            Thread.sleep(4_000)
        }
    }

    private fun start(mode: CompilationMode) = rule.measureRepeated(
        packageName = TARGET,
        metrics = listOf(StartupTimingMetric()),
        compilationMode = mode,
        startupMode = StartupMode.COLD,
        iterations = 8,
        setupBlock = { Journeys.grantPermissions(device); pressHome() },
    ) {
        startActivityAndWait()
        Journeys.firstFrameSettles(device)
    }
}

internal const val TARGET = "dev.asfakul.yumeiro.preview"
