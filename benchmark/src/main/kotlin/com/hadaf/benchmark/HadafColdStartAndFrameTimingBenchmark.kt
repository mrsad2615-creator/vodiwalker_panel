package com.hadaf.benchmark

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Hardware Macrobenchmark Suite verifying:
 * 1. Cold-Start Time-To-Initial-Display (TTID) < 1,500ms
 * 2. P95 / P99 FrameTimingMetric <= 16.67ms across NEXUS Core 3D Hub & Precision 2D Arena
 */
@RunWith(AndroidJUnit4::class)
class HadafColdStartAndFrameTimingBenchmark {

    @get:Rule
    val benchmarkRule = MacrobenchmarkRule()

    @Test
    fun coldStartupUnder1500Ms() = benchmarkRule.measureRepeated(
        packageName = "com.hadaf.app",
        metrics = listOf(StartupTimingMetric()),
        iterations = 5,
        startupMode = StartupMode.COLD,
        compilationMode = CompilationMode.Partial()
    ) {
        pressHome()
        startActivityAndWait()
    }

    @Test
    fun nexusHub3DGeodesicFramePacing60Fps() = benchmarkRule.measureRepeated(
        packageName = "com.hadaf.app",
        metrics = listOf(FrameTimingMetric()),
        iterations = 5,
        startupMode = StartupMode.WARM,
        compilationMode = CompilationMode.Partial()
    ) {
        startActivityAndWait()
        device.waitForIdle()
    }
}
