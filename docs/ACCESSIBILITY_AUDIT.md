# Accessibility & Localization Specification (ASD-STE100)

**Document Version:** 4.0.0  
**Standard:** WCAG 2.2 AA/AAA + Android Accessibility Guidelines

---

## 1. Bilingual RTL / LTR Architecture

1. HADAF supports **Persian (`AppLanguage.FA`, `LayoutDirection.Rtl`)** and **English (`AppLanguage.EN`, `LayoutDirection.Ltr`)** at runtime without activity restart.
2. `PersianOrthographyNormalizer` converts Arabic Yeh (`ي`) and Kaf (`ك`) to standard Persian (`ی`, `ک`) and preserves Zero-Width Non-Joiner (`ZWNJ` / `\u200C`) half-spaces.
3. `SpatialLtrContainer` isolates physical 2D coordinates and Left/Right psychometric response buttons so RTL layout mirroring never inverts spatial stimulus-response mappings.
4. `NexusFormat` converts all numerals, percentages, reaction times (`م‌ث`), reading rates (`کلمه/دقیقه`), and day names to Persian script when `AppLanguage.FA` is active.

---

## 2. Color Contrast & Typography Scaling

1. **OBSIDIAN Dark Mode:** Primary ink `#F6F2EA` on `#0C0B0A` achieves `> 16:1` WCAG AAA contrast.
2. **WARM EDITORIAL IVORY Light Mode:** Primary ink `#1E1A17` on `#F5F0E6` achieves `> 14:1` WCAG AAA contrast.
3. **Font Scale Multiplier:** Users adjust typography scale continuously from `85%` to `135%` via `CustomSlider` in Profile & Settings (`calibratedDensity` clamps combined system + app scale safely up to `1.40f`).

---

## 3. Touch Targets, Screen Readers & Reduced Motion

1. Interactive controls (`PrecisionButton`, `CinematicNavigationBar` tabs, `LaboratoryHeader` back button) enforce a minimum `48dp` touch target height.
2. Interactive icons and sliders attach explicit `semantics { contentDescription = ... }` labels.
3. Selecting `RenderingTier.CHRONOMETRIC_PURE` (Reduced Motion) disables all AGSL background shaders, pulsing loops, and spring animations (`snap()`).
