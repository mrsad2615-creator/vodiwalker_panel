# NEXUS CORE v5.0 Design System Specification (ASD-STE100)

**Document Version:** 5.0.0  
**Aesthetic Direction:** Calibrated Scientific Luxury (WCAG 2.2 AA & AAA Verified)  
**Module:** `:core:designsystem`

---

## 1. Six-Layer Spatial & Optical Architecture

Every non-quarantined screen in HADAF v5.0.0 composes six purposeful visual layers:

1. **Layer 01 — `EnvironmentalBackdrop`**: Renders a calibrated focal light field, coordinate hairlines, and micro-grain (automatically suspended during VSYNC chronometric trials).
2. **Layer 02 — `SpatialPanel` & `AdaptiveGlassSurface`**: Separates matte charcoal/ivory containers from frosted-glass headers and docks with multi-plane ambient + key shadows.
3. **Layer 03 — Editorial Content Hierarchy**: Organizes readiness telemetry, 2x2 laboratory Bento cards, and accessible charts.
4. **Layer 04 — Precision Interactive Instruments**: Provides `PrecisionButton` (with `NexusColorMath.optimalOnColor`), RTL-aware `CustomSlider`, `PsychometricQuestionOptionCard`, and `CinematicNavigationBar` with `>= 48dp` touch targets.
5. **Layer 05 — `NexusVectorIcon` System**: Renders 20 unified `24x24` geometric glyphs (`1.85dp` stroke, rounded joins) eliminating raster/emoji inconsistencies.
6. **Layer 06 — Tactile & Reduced-Motion Micro-Interactions**: Pairs damped spring feedback with procedural acoustic chimes while honoring `RenderingTier.CHRONOMETRIC_PURE`.

---

## 2. Dual Calibrated WCAG 2.2 AA/AAA Color Systems

### 2.1 OBSIDIAN (Dark Mode — `DarkObsidianColorTokens`)
- **Primary Canvas:** `#09090B`
- **Matte Surface:** `#121216` · **Elevated Surface:** `#1A1A20` · **Recessed Well:** `#050507`
- **Primary Ink:** `#F6F3EC` (`17.8:1` AAA) · **Secondary Ink:** `#C4BDB2` (`10.2:1` AAA) · **Muted Ink:** `#9C9488` (`5.88:1` AA)
- **Champagne Gold Accent:** `#D8AE5E` (paired with `#0D0C0B` button text -> `9.43:1` AAA)

### 2.2 WARM EDITORIAL IVORY (Light Mode — `LightEditorialIvoryTokens`)
- **Primary Canvas:** `#F4EFE6`
- **Matte Surface:** `#FDFBF7` · **Elevated Surface:** `#FFFFFF` · **Recessed Well:** `#E9E1D4`
- **Primary Ink:** `#181512` (`15.6:1` AAA) · **Secondary Ink:** `#463E37` (`8.9:1` AAA) · **Muted Ink:** `#6B6055` (`5.14:1` AA)
- **Burnished Bronze Accent:** `#8A5A19` (paired with `#FAF7F2` button text -> `5.65:1` AA)

### 2.3 Laboratory Accent Identities (`>= 5.38:1` Button Contrast Across Both Themes)
- **LAB 01 (`VISION`):** `#E57A5C` (Dark) / `#A83E24` (Ivory)
- **LAB 02 (`TYPE`):** `#4AC294` (Dark) / `#1B6B4A` (Ivory)
- **LAB 03 (`READ`):** `#E0A952` (Dark) / `#8C5812` (Ivory)
- **LAB 04 (`BRAIN`):** `#9B7DF2` (Dark) / `#5A3D94` (Ivory)
