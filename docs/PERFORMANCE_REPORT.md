# HADAF (هدف) — Chronometric & Rendering Performance Report

**Document Standard:** ASD-STE100 Simplified Technical English

## 1. Frame-Time & Chronometric Determinism Architecture

| Subsystem | Engineering Mechanism | Target Budget | Verification Artifact |
| :--- | :--- | :--- | :--- |
| Stimulus Onset Timing | `withFrameNanos` / `Choreographer.FrameCallback` + `SystemClock.elapsedRealtimeNanos()` | `< 1 ms` clock jitter | `ChronometrySuiteTest` (`PASS`) |
| Active Cognitive Arena | `isPrecision2DLocked = true` disables 3D perspective & AGSL background shaders during timed trials | `<= 16.67 ms` (`60 FPS` P95) | `NexusCore3DAndShaders.kt` + `HadafColdStartAndFrameTimingBenchmark.kt` |
| Automatic Thermal Fallback | `FramePacingMonitor` downgrades `ULTRA -> BALANCED -> CHRONOMETRIC_PURE` if jank exceeds `12%` over rolling frames | Zero sustained frame drops | `verifyFramePacingTierAutoCalibration` (`PASS`) |
| Procedural Audio Synthesis | In-memory 16-bit 44.1 kHz PCM `ShortArray` `AudioTrack.MODE_STATIC` buffers | Zero disk I/O during trials | `DesignSystemMathTest` (`PASS`) |
| Cold-Start Initialization | Asynchronous `Dispatchers.IO` Room seeding (`HadafApplication`) + R8 code/resource shrinking | `< 1,500 ms` TTID | `HadafColdStartAndFrameTimingBenchmark.kt` |

## 2. Memory & Asset Footprint

- **Zero External Audio/3D Mesh Bloat:** All 3D truncated-octahedron geometry, AGSL nebula shaders, 10 vector glyphs, and 6 synesthetic acoustic cues are synthesized mathematically in Kotlin/AGSL.
- **Bundled Variable Fonts:** Three variable `.ttf` files (`vazirmatn_wght.ttf`, `space_grotesk_wght.ttf`, `fraunces_variable.ttf`) replace 18+ static weight files, keeping total bundled font payload compact and 100% offline.
- **Compose Recomposition Stability:** All MVI UI state models across all 9 feature modules and `:app` are annotated `@Immutable`, and numeric readouts use `tnum` tabular figures to eliminate layout relayout passes during 200ms timer ticks.
