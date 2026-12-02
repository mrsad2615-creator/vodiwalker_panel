# HADAF (هدف) — Offline Bilingual Psychometric & Motor-Cognitive Laboratory

**Platform:** Android 8.0+ (`minSdk 26`, `targetSdk 35`) • **Architecture:** 16-Module Clean Architecture + MVI • **Privacy:** 100% Air-Gapped (`0` Network Permissions)

**HADAF (`هدف`)** is a research-grounded, bilingual (**Persian RTL** + **English LTR**) Android cognitive-motor instrument built around four specialized laboratories and **31 playable, chronometrically instrumented protocols**:

1. **LAB 1 — VISION (7 Protocols):** Feature & Conjunction Visual Search, Elastic Multiple Object Tracking (MOT), Orientation/Contrast Discrimination, Peripheral UFOV Detection, Spatial Matrix Induction, Posner Endogenous/Exogenous Cueing, and Corsi-Block Sequence Recall.
2. **LAB 2 — TYPE (9 Protocols):** Zero-Error Precision, 60s Chronometric Sprint, Algorithmic Weak-Digraph Practice, Metronomic Cadence (`IKI CV`), Blind/Masked Typing, Lexical Fluency, Persian ZWNJ (`U+200C`, نیم‌فاصله) & Orthography Normalization (`ي/ك` $\to$ `ی/ک`), Error-Recovery Latency, and Custom Local Corpus Practice.
3. **LAB 3 — READ (7 Protocols):** Spotlight Paced Reading, Deep Comprehension, Consolidation-Buffered Recall, Distractor-Resilient Reading, Script-Aware Optimal Recognition Point (`ORP`) RSVP, Live Adaptive Pace, and Long-Term Retention — protected by the mandatory `<60%` comprehension **Anti-Skimming Guardrail** ($\text{ERR} = \text{WPM} \times \text{Comprehension}\%$).
4. **LAB 4 — BRAIN (8 Protocols):** Dual Spatial-Symbolic N-Back, Go/No-Go & Eriksen Flanker Inhibitory Control, Monsell Task Switching, Forward/Backward Sequence Span, Deductive Syllogisms, Fluid Pattern Induction, Chained Mental Arithmetic, and Sustained Divided Vigilance.

## Key Engineering Highlights

- **Hardware Monotonic Chronometry (`:core:chronometry`):** Uses `SystemClock.elapsedRealtimeNanos()` + `withFrameNanos` VSYNC onset capture, append-only `TrialEvent` SQLite immutability triggers, and non-destructive `<100ms` anticipatory & `>3 MAD` (`1.4826 * MAD`) outlier classification.
- **Glass-Box Bayesian Adaptation (`:domain:psychometrics`):** Hybrid Transformed 3-Down/1-Up Staircase + Weibull Bayesian QUEST threshold estimator with bilingual factor breakdowns and 1-tap `Inspect / Accept / Override` user governance.
- **NEXUS CORE Spatial Design System (`:core:designsystem`):** Obsidian (`#090911`) & Warm Editorial Ivory (`#F1E8D6`) lighting themes (WCAG 2.2 AAA `10.23:1 – 18.38:1`), bundled variable `Vazirmatn`, `Space Grotesk` (`tnum`), and `Fraunces` fonts, interactive 3D geodesic lattice + AGSL `RuntimeShader` (automatically locked to a flat 2D plane during active timed trials), critically damped springs, and procedural 44.1 kHz PCM audio/haptics.
- **19-Entity Room Database & AES-256-GCM SAF Vault (`:core:database`, `:core:security`):** Pre-seeded offline catalog (`20` verified DOIs/PMIDs, `31` protocols, `62` `E1–E4` evidence records, `10` bilingual passages, `30` comprehension questions) and `PBKDF2-HMAC-SHA256` (`210,000` iterations) + `AES-256-GCM` authenticated backups (`*.hdfbak`) with two-phase transactional Restore Preview.

## Building & Verifying

In a Maven-connected Android Studio Ladybug+ or CI environment (`JDK 21`):

```bash
./gradlew testDebugUnitTest assembleRelease
```

## Complete Specification Index (`/docs`)

- Product & Design: [`PRODUCT_REQUIREMENTS.md`](docs/PRODUCT_REQUIREMENTS.md) • [`PRODUCT_ARCHITECTURE.md`](docs/PRODUCT_ARCHITECTURE.md) • [`DESIGN_SYSTEM.md`](docs/DESIGN_SYSTEM.md) • [`BRAND_IDENTITY.md`](docs/BRAND_IDENTITY.md)
- Science & Psychometrics: [`SCIENTIFIC_FOUNDATION.md`](docs/SCIENTIFIC_FOUNDATION.md) • [`EVIDENCE_REGISTER.md`](docs/EVIDENCE_REGISTER.md) • [`EXERCISE_PROTOCOLS.md`](docs/EXERCISE_PROTOCOLS.md) • [`MEASUREMENT_SPECIFICATION.md`](docs/MEASUREMENT_SPECIFICATION.md) • [`SCIENTIFIC_LIMITATIONS.md`](docs/SCIENTIFIC_LIMITATIONS.md) • [`RESEARCH_CHANGELOG.md`](docs/RESEARCH_CHANGELOG.md)
- Data, Security & QA: [`DATA_MODEL.md`](docs/DATA_MODEL.md) • [`SECURITY_MODEL.md`](docs/SECURITY_MODEL.md) • [`ACCESSIBILITY_AUDIT.md`](docs/ACCESSIBILITY_AUDIT.md) • [`PERFORMANCE_REPORT.md`](docs/PERFORMANCE_REPORT.md) • [`TEST_PLAN.md`](docs/TEST_PLAN.md) • [`TEST_RESULTS.md`](docs/TEST_RESULTS.md) • [`RELEASE_CHECKLIST.md`](docs/RELEASE_CHECKLIST.md) • [`CHANGELOG.md`](docs/CHANGELOG.md)
