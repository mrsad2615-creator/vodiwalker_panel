# Motion & AGSL Shader Specification (ASD-STE100)

**Document Version:** 4.0.0  
**Module:** `:core:designsystem`, `:core:chronometry`, `:app`

---

## 1. Purpose

This specification defines the motion physics, AGSL procedural shader pipeline, and VSYNC chronometric quarantine rules in HADAF v4.0.0.

---

## 2. Physics-Driven Motion Tokens (`NexusMotion`)

1. **`criticallyDampedSpring`**: Uses `Spring.DampingRatioNoBouncy` and `Spring.StiffnessMediumLow` for progress bars and layout state transitions. Zero overshoot occurs.
2. **`responsiveTactileSpring`**: Uses `Spring.DampingRatioNoBouncy` and `Spring.StiffnessMedium` for button press compression (`0.97f` scale) and dock pill selection.
3. **`cinematicTween`**: Uses `FastOutSlowInEasing` (`240ms–260ms`) for directional rim illumination and screen cross-fades.

---

## 3. AGSL Procedural Shader & Fallback Pipeline

`EnvironmentalBackdrop` executes a two-tier rendering strategy:

1. **Android 13+ (API 33+ with `RenderingTier.ULTRA`)**: Compiles `NEXUS_ATMOSPHERIC_AGSL` via `android.graphics.RuntimeShader`. The shader computes a top-center focal radial gradient and deterministic hash micro-grain (`grainStrength = 0.018` in Obsidian, `0.010` in Warm Ivory) in a single GPU pass.
2. **Android 8.0–12L (API 26–32) or `RenderingTier.BALANCED`**: Renders a single-pass `Canvas` `Brush.radialGradient` plus lightweight coordinate hairlines.

---

## 4. Chronometric Timing Quarantine Rules

> **WARNING:** Never run ambient shaders, infinite transitions, or particle effects during active timed psychometric trials.

Follow these mandatory quarantine rules:

1. When the user enters `VisionRoute`, `TypeRoute`, `ReadRoute`, `BrainRoute`, or `AssessmentRoute`, `MainActivity` sets `isChronometricQuarantined = true` on `EnvironmentalBackdrop`.
2. `EnvironmentalBackdrop` immediately bypasses `RuntimeShader` and background `drawBehind` passes when `isChronometricQuarantined == true`.
3. When the user selects `RenderingTier.CHRONOMETRIC_PURE` (Reduced Motion), `NexusTheme.isReducedMotion` evaluates to `true`:
   - All `NexusMotion` functions return `snap()` (`0ms` instantaneous state updates).
   - `AnimatedStatusIndicator` disables its infinite pulse loop.
   - `NavHost` transitions drop duration to `0ms`.
