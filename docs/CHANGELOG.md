# HADAF (هدف) — Product Changelog

**Document Standard:** ASD-STE100 Simplified Technical English

## [1.0.0] — 2026-12-01

### Added
- **Multi-Module Flagship Architecture:** Delivered 16 Gradle modules (`:app`, `:domain:psychometrics`, `:core:chronometry`, `:core:security`, `:core:database`, `:core:designsystem`, `:feature:home`, `:feature:vision`, `:feature:type`, `:feature:read`, `:feature:brain`, `:feature:analytics`, `:feature:assessment`, `:feature:library`, `:feature:settings`, `:benchmark`).
- **31 Playable Psychometric & Motor-Cognitive Protocols:**
  - `VISION` (7): Conjunction Search, Elastic MOT, Orientation/Contrast Discrimination, Peripheral UFOV, Spatial Matrix Induction, Posner Cueing, Corsi Sequence Recall.
  - `TYPE` (9): Zero-Error Precision, 60s Chronometric Sprint, Weak-Digraph Generator, Metronomic Cadence, Blind/Masked Typing, Lexical Fluency, Persian ZWNJ (`U+200C`) Orthography, Error-Recovery Mechanics, Custom Offline Corpus.
  - `READ` (7): Spotlight Paced Reading, Deep Comprehension, Immediate/Delayed Recall, Distractor-Resilient Reading, Script-Aware ORP RSVP, Live Adaptive Pace, Long-Term Retention (`ERR` + `<60%` skimming guardrail).
  - `BRAIN` (8): Dual Spatial-Symbolic N-Back, Go/No-Go + Eriksen Flanker, Monsell Task Switching, Forward/Backward Sequence Span, Deductive Syllogisms, Fluid Pattern Induction, Chained Mental Arithmetic, Dual Vigilance.
- **NEXUS CORE Spatial Design System:** Dual Obsidian/Ivory lighting palettes, bundled `Vazirmatn`/`Space Grotesk`/`Fraunces` variable fonts, AGSL procedural nebula shader + 24-vertex 3D geodesic lattice with automatic 2D trial lock, and procedural 44.1 kHz PCM synesthetic audio + haptics.
- **19-Entity Room Persistence & AES-256-GCM SAF Vault:** Exported v2 Room schema JSON, SQLite append-only `trial_events` trigger, first-launch bilingual seeding, and authenticated `HDF1` encrypted backup with Restore Preview.
- **18 ASD-STE100 Technical & Scientific Specifications** in `/docs`.
