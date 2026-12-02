# NEXUS CORE v4.0 Design System Specification (ASD-STE100)

**Document Version:** 4.0.0  
**Aesthetic Direction:** Cinematic Scientific Luxury  
**Module:** `:core:designsystem`

---

## 1. Six-Layer Spatial Architecture

Every non-quarantined screen in HADAF v4.0.0 composes up to six purposeful visual layers:

1. **Layer 01 — `EnvironmentalBackdrop`**: Renders a subtle radial focal light field, calibrated horizontal coordinate hairlines, and micro-grain.
2. **Layer 02 — `SpatialPanel` & `AdaptiveGlassSurface`**: Separates matte anodized/porcelain content containers from controlled frosted-glass floating headers and docks.
3. **Layer 03 — Editorial Content Hierarchy**: Organizes hero readiness metrics, 2x2 laboratory Bento cards, and scientific charts without uniform card repetition.
4. **Layer 04 — Precision Interactive Instruments**: Provides `PrecisionButton`, `CustomSlider`, `ContextualControlPanel`, and `CinematicNavigationBar` with `>= 48dp` touch targets.
5. **Layer 05 — `DynamicLightingSurface`**: Applies state-driven top-rim illumination to active recommendations and unlocked `AnimatedAchievement` crests.
6. **Layer 06 — Tactile Micro-Interactions**: Pairs critically damped spring scale feedback with procedural PCM audio and crisp haptic actuation.

---

## 2. Dual Architectural Color Systems

HADAF provides two complete color and material systems with verified WCAG AAA primary text contrast (`>= 11:1`):

### 2.1 OBSIDIAN (Dark Mode — `DarkObsidianColorTokens`)
- **Primary Canvas:** `#0C0B0A` (Deep Obsidian Black)
- **Matte Surface:** `#151412` (Layered Charcoal)
- **Elevated Surface:** `#1E1C19` (Controlled Graphite)
- **Primary Accent:** `#D8B572` (Champagne Gold)
- **Primary Ink:** `#F6F2EA` (Warm Alabaster — contrast `> 16:1`)

### 2.2 WARM EDITORIAL IVORY (Light Mode — `LightEditorialIvoryTokens`)
- **Primary Canvas:** `#F5F0E6` (Warm Editorial Ivory)
- **Matte Surface:** `#FCF9F3` (Porcelain Matte)
- **Elevated Surface:** `#FFFFFF` (Pure Alabaster)
- **Primary Accent:** `#B5853B` (Burnished Champagne Bronze)
- **Primary Ink:** `#1E1A17` (Deep Espresso Ink — contrast `> 14:1`)

### 2.3 Laboratory Accent Identities
- **LAB 01 (`VISION`):** Mineral Coral-Terracotta (`#E3866B` dark / `#C66247` light)
- **LAB 02 (`TYPE`):** Kinetic Jade Sage (`#6BA88C` dark / `#428065` light)
- **LAB 03 (`READ`):** Editorial Focus Ochre (`#DFAC5E` dark / `#B57D2C` light)
- **LAB 04 (`BRAIN`):** Cognitive Amethyst Mauve (`#AC8CC4` dark / `#7D5C96` light)

---

## 3. Typography & Bilingual Numerals

1. **Persian RTL (`AppLanguage.FA`):** Bundled offline `Vazirmatn` variable font (`vazirmatn_wght.ttf`) with localized Persian digits (`۰`–`۹`) via `NexusFormat`.
2. **English LTR (`AppLanguage.EN`):** Bundled offline `Space Grotesk` (`space_grotesk_wght.ttf`) for UI/tabular metrics and `Fraunces` (`fraunces_variable.ttf`) for editorial display headers.
3. **Tabular Figures:** All chronometric timers, reaction times, and scores enable OpenType `tnum` (`fontFeatureSettings = "tnum"`) to prevent horizontal jitter.

---

## 4. Reusable Component Inventory

`:core:designsystem` exports the following production Composables:
- `EnvironmentalBackdrop`, `HadafBrandSymbol`, `LoadingSequence`
- `SpatialPanel`, `AdaptiveGlassSurface`, `DynamicLightingSurface`
- `CinematicNavigationBar`, `LaboratoryHeader`, `AnimatedStatusIndicator`
- `PrecisionButton`, `MotionProgressIndicator`, `ScientificMetricDisplay`, `ExerciseTimer`
- `CustomSlider`, `ContextualControlPanel`, `AdaptiveBottomSheet`, `CustomDialog`
- `AnimatedAchievement`, `InteractiveTimeline`, `EmptyStateIllustration`
- `InteractiveDataChart`, `ConsistencyMatrixChart`, `DifficultyHistoryChart`, `LaboratoryComparisonBars`, `FourDomainRadarChart`, `ReactionTimeHistogram`, `KeystrokeHeatmapPanel`
