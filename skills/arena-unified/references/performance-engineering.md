# Module H — Graphics Performance Engineering

A visually impressive result that stutters, overheats the device, drains the battery or fails on target devices is not a successful result. Performance is part of visual quality (R08).

Scope: FPS, frame pacing, CPU and GPU, memory, draw calls, overdraw, shader cost, texture bandwidth, battery and thermal behaviour. All of it is measured; adaptive tiers and fallbacks are designed in.

Core rules applied: R05, R06, R08. Lifecycle stages: L3, L6, L8, L10, L11.

## Responsibilities
- Set budgets before building, and measure a baseline before changing anything.
- Find bottlenecks with profilers, not intuition. Optimise in a fixed order and re-measure under the same conditions.
- Design and test quality tiers and fallbacks, including platform power and thermal signals.
- Report every number with its method and evidence level.

## Inputs
- Target devices and refresh rates, the browser and OS matrix, and the build mode.
- The current implementation and any existing metrics.
- The effect, scene and motion inventory (Modules C, D, E, F).

## Outputs
- A budget table: frame time, interaction latency, memory, draw calls, texture memory and load metrics per tier.
- Baseline and after measurements in the measurement record format.
- A tier policy with its triggers, and a fallback list.

## Workflow
This is the v1 optimisation order, kept:
1. Reproduce and isolate the bottleneck.
2. Measure the baseline.
3. Reduce unnecessary work and overdraw.
4. Optimise assets, texture sizes, geometry and batching.
5. Simplify expensive shaders and post-processing.
6. Use adaptive quality and device-aware fallbacks.
7. Re-measure under the same conditions.

## Validation rules
- **H-V1** A baseline exists for every optimisation claim, and is re-measured under identical conditions after the change (R08).
- **H-V2** Every reported number carries:
  - metric, value and unit;
  - tool, and device or proxy;
  - build mode;
  - settings: viewport, DPR, tier;
  - sample count or duration;
  - evidence level (SKILL.md §3).
- **H-V3** On target hardware (E3), the p95 frame time during the tested interaction is within the frame budget. Proxy numbers (E2) are reported only as proxy results; they never back a device claim.
- **H-V4** Continuous effects are checked over a sustained run on device (about 5 minutes or more is recommended), not only a short initial run, to expose thermal throttling.
- **H-V5** Idle cost is zero: a static screen runs no render loop and no infinite animation offscreen or while hidden. Verify by counting running animations and animation-frame callbacks.
- **H-V6** Every expensive feature has a lower tier or a fallback, and each tier is exercised by forcing it.
- **H-V7** Web pages meet INP ≤ 200 ms, CLS ≤ 0.1 and LCP ≤ 2.5 s at the 75th percentile of field data. Lab runs are proxies.
- **H-V8** Memory does not grow across repeated mount/unmount or navigation cycles, for either heap or GPU resources (Modules E and D).
- **H-V9** Power signals are respected where the platform provides them. The Battery Status API is never the only trigger: it is not Baseline, needs a secure context, and is absent in Firefox and Safari (MDN, checked 2026-12-20).

## Budgets
| Refresh rate | Frame budget | Note |
|---|---|---|
| 60 Hz | 16.7 ms | Leave headroom for browser, OS and compositor work |
| 90 Hz | 11.1 ms | — |
| 120 Hz | 8.3 ms | Animations must be timestamp-based (C-V9) |

- Frame pacing matters more than averages. Report p95 and p99 frame times, and the count of frames over budget, not just mean FPS.
- Web interaction targets (Core Web Vitals): INP ≤ 200 ms (good), CLS ≤ 0.1 and LCP ≤ 2.5 s, assessed at p75.
- Set budgets for draw calls, triangles and texture memory per tier from the measured capability of the lowest target device. Never copy generic numbers.

## Evidence levels in practice
| Level | Examples | Can support |
|---|---|---|
| E1 static | Bundle size, texture dimensions, triangle counts from files, code inspection | Size, count and configuration claims |
| E2 proxy | Headless browser, possibly with a software GPU (e.g. SwiftShader); emulators; simulators; desktop GPU instead of the target phone | Relative comparisons on the same proxy (before vs after, tier A vs tier B); correctness |
| E3 target | Representative device with a profiler, in release build | Absolute frame-time, battery and thermal claims |

A software GPU makes fragment-heavy work look far slower, and some CPU work look comparatively cheaper, than a real GPU. Use it for A/B deltas only.

## Measurement record
| Metric | Value | Unit | Tool / method | Device or proxy | Build | Settings (viewport, DPR, tier) | Samples / duration | Level |
|---|---|---|---|---|---|---|---|---|

Sample the frames you mean to measure. An on-demand renderer draws nothing while idle, so per-frame figures sampled over an idle window describe idle time. Request frames inside the window, or drive the interaction, and record how many frames the sample holds. A counter accumulated since page load is not a per-frame figure.

## Profiling tools (verify availability; R06)
- **Web:**
  - Chrome DevTools Performance panel (main thread, GPU, layers, rendering stats);
  - `PerformanceObserver` for long tasks and long animation frames (where supported);
  - the `web-vitals` library for INP, CLS and LCP;
  - three.js `renderer.info`, and Spector.js for WebGL captures;
  - `scripts/visual_probe.cjs` frame and draw-call modes (E2).
- **Android:** Android Studio profilers, Perfetto system traces, `adb shell dumpsys gfxinfo <package>` frame statistics, Macrobenchmark frame timing, JankStats.
- **Apple:** Instruments (Time Profiler; the Animation Hitches and Core Animation instruments; Metal System Trace), Xcode GPU frame capture, MetricKit.
- **Flutter / React Native:** Flutter DevTools in profile mode (UI and raster threads); React Native performance monitor and profilers. Never measure debug builds.
- **Engines:** Unity Profiler, Frame Debugger and Memory Profiler; Unreal Insights, `stat unit` and `stat gpu`; Blender render statistics.

## Bottleneck playbook
| Symptom | Likely bound | Remedies |
|---|---|---|
| Long main-thread tasks during animation; slow INP | CPU / main thread | Remove layout thrash (batch reads before writes); move work off the main thread; virtualise long lists; debounce work |
| Cost grows with resolution, DPR or blur size | GPU fill rate / overdraw | Cap the DPR; reduce the area of transparent layers; half-resolution passes; smaller blur regions; cull hidden layers |
| Cost grows with object count | Draw calls / CPU submission | Instancing, batching, merging, atlases, fewer materials |
| Cost grows with mesh detail | Vertex processing | LOD, simplification, culling |
| Stutters while loading or entering a view | Decode, upload or shader compile | Pre-decode images; compress textures; warm up shaders; use `KHR_parallel_shader_compile`; stream assets |
| Degrades over minutes | Thermal or memory | Lower the sustained tier; fix leaks; render on demand; cap ambient frame rate |

## Adaptive quality tiers
Keep the visual intent across tiers. Reduce expensive secondary detail before harming primary content clarity.

| Tier | Typical content |
|---|---|
| T0 Static | No decorative motion. Static images and gradients, instant or fade transitions. Used for reduced motion (decorative layers) and as the failure fallback. |
| T1 Low | Cheap transitions (transform and opacity); no blur, particles or post-processing; capped DPR |
| T2 Standard | The designed experience at a moderate cost |
| T3 High | Full effects. Only when measured headroom exists. |

**Triggers**, combined with hysteresis (never oscillate between tiers):
- OS reduced motion sets decorative motion layers to T0. Essential feedback stays.
- Low Power Mode (iOS `ProcessInfo.isLowPowerModeEnabled`) or Battery Saver (Android `PowerManager.isPowerSaveMode()`, or `ValueAnimator.areAnimatorsEnabled()` returning false) means T1 or lower.
- Thermal:
  - iOS `ProcessInfo.thermalState` serious or critical means step down;
  - Android `PowerManager.getCurrentThermalStatus()` (API 29+) severe or above, or `getThermalHeadroom()` (API 30+) approaching 1.0, means step down. Some devices always report NONE, so prefer headroom where it is available.
- Measured frame time: if p95 stays over budget for several consecutive seconds, step down. Step up only after a sustained period with headroom.
- Device hints (cores, memory, renderer string) only choose a starting tier. They never replace measurement.
- An explicit in-app user choice overrides automatic selection, except that OS reduced motion is always honoured for decorative motion.
- **Web battery:** `navigator.getBattery()` is limited-availability, requires a secure context and is absent in several major browsers. Feature-detect it and treat it as optional.

## Battery and thermal
- Continuous rendering is the largest controllable drain. Render on demand, and pause offscreen, hidden and idle work (H-V5).
- Cap the frame rate of ambient, decorative rendering when full rate adds nothing.
- Reduce the DPR and post-processing first under thermal pressure.

## Common risks
- Full-screen blur and multiple stacked filters.
- Excessive transparent layers and particle overdraw.
- Large uncompressed textures.
- Unbounded render loops.
- Unnecessary offscreen animation.
- Expensive shadows and reflections on low-end hardware.
- Excessive layout invalidation during animation.
- Measuring debug builds or the wrong device, then generalising the result.

## Acceptance
- Set explicit frame-time goals for the target refresh rates.
- Check sustained behaviour, not only a short initial run.
- Report the device, scene, settings and measurement method.
- If the faster variant runs at the display's frame cap, its measured speed-up is only a lower bound. Say so, or measure GPU time with timer queries where the platform exposes them.
- If profiling is unavailable, state that performance is unmeasured. Never invent metrics (R05).
