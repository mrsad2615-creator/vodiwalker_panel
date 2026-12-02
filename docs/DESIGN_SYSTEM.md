# HADAF (هدف) — NEXUS CORE Design System Specification

**Document Standard:** ASD-STE100 Simplified Technical English  
**Design Paradigm:** Spatial Precision Instrument (`NEXUS CORE`)

## 1. Dual Atmospheric Lighting Palettes

HADAF implements two distinct optical lighting models rather than simple color inversion:

### 1.1 Obsidian Dark Mode (`DarkObsidianColorTokens`)
- **Primary Canvas (`ObsidianBlack`):** `#090911` (minimizes OLED pixel halation during visual psychophysics).
- **Elevated Surface (`DeepViolet`):** `#171326` with 1dp linear-gradient specular borders (`#47B99AFF` to `#1FD8B66E`).
- **Recessed Arena Well:** `#100E1B`.
- **Primary Ink:** `#F7F5FF` (`18.38:1` WCAG 2.2 AAA contrast against `#090911`).
- **Kinetic Accent (`ElectricViolet`):** `#7546F5`.
- **Luminous Highlight (`SoftLavender`):** `#B99AFF`.
- **Prestige Mastery (`ChampagneGold`):** `#D8B66E` (`10.23:1` AAA contrast against `#090911`).

### 1.2 Editorial Ivory Light Mode (`LightEditorialIvoryTokens`)
- **Primary Canvas (`WarmIvory`):** `#F1E8D6` (calibrated low-glare paper luminance for sustained reading).
- **Elevated Surface (`WarmParchmentElevated`):** `#F9F4EA`.
- **Primary Ink (`DeepEspressoInk`):** `#1A1412` (`14.97:1` WCAG 2.2 AAA contrast against `#F1E8D6`).

### 1.3 Laboratory Signature Accents
- **VISION:** Cryo Ice Blue (`#38BDF8`) + Electric Violet (`#7546F5`).
- **TYPE:** Electric Violet (`#7546F5`) + Laser Mint (`#2DD4BF`) on Anodized Graphite (`#1E1E2A`).
- **READ:** Champagne Gold (`#D8B66E`) + Warm Ivory (`#F1E8D6`) + Deep Espresso Ink (`#1A1412`).
- **BRAIN:** Champagne Gold (`#D8B66E`) + Soft Lavender (`#B99AFF`) on Obsidian (`#090911`).

## 2. Bundled Offline Typography

All font binaries and SIL Open Font Licenses reside locally in `core/designsystem/src/main/res/font/`:
- **Persian Primary (`Vazirmatn`):** Variable weight (`300`–`900`), `includeFontPadding = false`, optimized for dense Persian diacritics and ZWNJ legibility.
- **English & Tabular Telemetry (`Space Grotesk`):** Variable weight (`300`–`700`) with OpenType `fontFeatureSettings = "tnum"` preventing horizontal jitter in live timers and metrics.
- **Editorial Headers & Prose Titles (`Fraunces`):** Optical-size variable serif providing literary authority in READ and Scientific Library headers.

## 3. Spatial 3D Viewport, AGSL Shaders, and 2D Trial Lock

- **Menu & Hub State:** `NexusCore3DViewport` renders an interactive 24-vertex truncated-octahedron geodesic lattice projected via perspective 3D rotation matrices (`Rx * Ry`) over an Android 13+ (API 33) `RuntimeShader` AGSL procedural nebula field (with deterministic radial Canvas fallback on API 26–32).
- **Active Trial Lock (`isPrecision2DLocked = true`):** The instant any timed cognitive trial begins, 3D rotation and background shaders suspend completely, locking the arena onto a flat, zero-distraction 2D orthographic plane.
- **Critically Damped Motion:** Linear easing (`LinearEasing`) is banned across the codebase. All UI transitions use `Spring.DampingRatioNoBouncy` (`zeta = 1.0`).
