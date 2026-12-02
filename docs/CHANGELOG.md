# HADAF Changelog (ASD-STE100)

## v5.0.0 — Calibrated Optical Contrast, Zero-Spoiler Psychometrics & 31-Engine Flagship (2026-12-01)

### Psychometric & Cognitive Engine Integrity (`:domain:psychometrics`, `:feature:*`)
1. **Balanced & Shuffled Reading Comprehension Bank**: Rebalanced all 30 bilingual reading questions to uniform answer-key entropy (`{0:7, 1:7, 2:8, 3:8}`) plus runtime Fisher-Yates option permutation (`ComprehensionQuestion.shuffled(rng)`) and localized cognitive-type badges.
2. **Zero-Spoiler Deductive Syllogisms**: Expanded the bilingual syllogism bank to 16 formal arguments (`Barbara`, `Celarent`, `Modus Ponens`, `Modus Tollens`, `Disjunctive`, `Affirming the Consequent`, `Denying the Antecedent`, `Undistributed Middle`, `Illicit Major`), stripped pre-answer validity spoilers from premise strings, and added post-trial formal `rationale` explanations.
3. **Genuine 4-Stage Standardized Baseline Battery**: Replaced placeholder buttons in `StandardizedAssessmentScreen` with 4 real interactive evaluation stages across Peripheral Vision, Executive Rule Switching, Chronometric Typing, and Shuffled Reading Comprehension.
4. **Live Per-Key Typing Telemetry**: Connected `TypeLaboratoryScreen` keystroke capture to real per-character hit/error accuracy and mean Inter-Keystroke Interval (`IKI ms`) heatmaps.

### Optical Color Calibration & Accessibility (`:core:designsystem`)
1. Implemented **NEXUS CORE v5.0** WCAG 2.2 AA/AAA palettes (`#09090B` Obsidian Dark & `#F4EFE6` Warm Editorial Ivory) and `NexusColorMath.optimalOnColor` guaranteeing `5.38:1`–`9.43:1` contrast on every filled button across both themes.
2. Built the 20-glyph `NexusVectorIcon` system, multi-line `PsychometricQuestionOptionCard`, RTL-aware `CustomSlider` (`LayoutDirection.Rtl` support), TalkBack chart `contentDescription` summaries, and `>= 48dp` touch targets across all laboratories.

## v4.0.0 — Flagship Cinematic Scientific Luxury & 6-Layer Transformation (2026-12-01)

### Design System & Brand Identity (`:core:designsystem`, `:app`)
1. Implemented **NEXUS CORE v4.0** dual material systems: **OBSIDIAN** (`#0C0B0A` + Champagne Gold `#D8B572`) and **WARM EDITORIAL IVORY** (`#F5F0E6` + Espresso Ink `#1E1A17` + Burnished Champagne `#B5853B`).
2. Built the 6-layer spatial architecture (`EnvironmentalBackdrop` with API 33+ AGSL `RuntimeShader` and API 26–32 Canvas fallback, `SpatialPanel`, `AdaptiveGlassSurface`, `DynamicLightingSurface`, `PrecisionButton`, `CinematicNavigationBar`, `LaboratoryHeader`, `AnimatedStatusIndicator`, `CustomSlider`, `ContextualControlPanel`, `ExerciseTimer`, `AdaptiveBottomSheet`, `CustomDialog`, `LoadingSequence`, `EmptyStateIllustration`, `AnimatedAchievement`, and `InteractiveTimeline`).
3. Enforced automatic VSYNC timing quarantine (`isChronometricQuarantined = true`) across all active psychometric routes and full `RenderingTier.CHRONOMETRIC_PURE` reduced-motion support.
4. Upgraded adaptive launcher icons (`ic_launcher_background.xml`, `ic_launcher_foreground.xml`, and Android 13+ `ic_launcher_monochrome.xml`) to the HADAF Concentric Focal Aperture & Champagne Gold Prism mark.

### Screen-by-Screen Transformation (`:feature:*`)
1. **HOME Command Center (`:feature:home`)**: Redesigned with floating glass header, one-tap Obsidian/Ivory & FA/EN switches, strictly real readiness KPIs (removed synthetic `42%` empty fallback), recommended next protocol spotlight, 2x2 laboratory Bento grid with protocol monograph inspector sheet, and honest zero-session empty state.
2. **ANALYTICS Performance Intelligence (`:feature:analytics`)**: Added touch-scrubbable `InteractiveDataChart` trajectories, 28-day `ConsistencyMatrixChart`, real `QUEST+` `DifficultyHistoryChart`, `LaboratoryComparisonBars`, and localized empty states.
3. **QUEST, Regimen Planner & Monograph Library (`:feature:library`)**: Built 3-tab observatory with `AnimatedAchievement` crests, 4 laboratory expeditions, `CustomSlider` weekly regimen synthesizer, `InteractiveTimeline`, and searchable 31-protocol scientific library with zero raw English leakage in Persian mode.
4. **PROFILE & Sovereign Vault (`:feature:settings`)**: Added persistent observer identity & focus-lab editor (`updateProfileIdentity`), continuous typography scale & acoustic/haptic `CustomSlider` mixers, reduced-motion tier selector, `AES-256-GCM` vault inspector, and `CustomDialog` purge confirmation.
5. **VISION, TYPE, READ & BRAIN Laboratories + Standardized Battery**: Upgraded all 4 studio overviews and briefing decks to `LaboratoryProtocolDeck` and `LaboratoryBriefingDeck` while preserving 100% of all **31 verified protocols**, ORP RSVP, Anti-Skimming Guardrail, Persian ZWNJ normalization, and distinct cognitive arenas.

### Verification & Documentation
1. Expanded `:core:designsystem` unit tests (`DesignSystemMathTest`) to verify WCAG AAA contrast (`> 12:1`), 4-lab pigment distinctness, and bilingual Persian/English formatting across all 31 protocols.
2. Rewrote `/docs` technical specifications in **ASD-STE100 Simplified Technical English**.
