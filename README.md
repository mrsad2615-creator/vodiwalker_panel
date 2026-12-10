# HADAF (هدف) — v5.0.0 NEXUS CORE

**100% Air-Gapped Psychometric Instrument & Cognitive Performance Observatory for Android**

HADAF (`v5.0.0`, `versionCode = 50000`) is a native Kotlin + Jetpack Compose 16-module Android flagship engineered with **Calibrated Scientific Luxury** (**OBSIDIAN** Dark `#09090B` + **WARM EDITORIAL IVORY** Light `#F4EFE6`), WCAG 2.2 AA/AAA optical luminance contrast (`NexusColorMath.optimalOnColor`), sub-millisecond `elapsedRealtimeNanos` chronometry, Bayesian `QUEST+` adaptive difficulty, Room SQLite v2 immutability, and `AES-256-GCM` sovereign encrypted backups.

---

## Key Capabilities in v5.1.0

1. **Five Specialized Cognitive Laboratories — 39 Verified Dedicated Protocols (`7 + 9 + 7 + 8 + 8 = 39`) + 4-Stage Standardized Battery**:
   - **LAB 01 — VISION (7 Protocols):** Conjunction Visual Search, 60fps Multiple Object Tracking (`MOT`), Gabor Tilt Discrimination, Radial Peripheral `UFOV`, Matrix Pattern Completion, Spatial Attention Saccade, and Visuospatial Sequence Recall.
   - **LAB 02 — TYPE (9 Protocols):** Zero-Error Precision, Chronometric Sprint, Weak Digraph Remediation, Metronomic Cadence, Blind Masked Typing, Lexical Fluency, Persian `ZWNJ` Orthography, Technical/Numeric Fluency, and Custom Offline Corpus — with **Real Per-Key Accuracy % & Inter-Keystroke Latency (IKI ms) Heatmap**.
   - **LAB 03 — READ (7 Protocols):** Guided Word-Spotlight, Deep Analytical Comprehension, Delayed Keyword Recall, Distractor-Resilient Reading, `ORP` Focal `RSVP`, Self-Regulated Adaptive Pace, and Long-Term Retention — powered by **Shuffled 4-Option Psychometric Question Cards**, cognitive-type badges, post-answer rationales, and the **Anti-Skimming Guardrail** (`ERR = WPM × Comprehension`, clamped to `0` below `60%`).
   - **LAB 04 — BRAIN (8 Protocols):** `3x3` Dual N-Back (`1/2/3-Back`), Theme-Calibrated **Stroop** Inhibition, **Eriksen Flanker & Go/No-Go** (`■`), Executive Task-Set Rule Switching, Reverse Sequence Span, **Zero-Spoiler Deductive Syllogisms** with formal logical rationales, Chained Mental Arithmetic, and Dual-Modality Vigilance (`CPT`).
   - **LAB 05 — MEMORY (8 Protocols):** Verbal Forward Span, Verbal Backward Span, Paired Associates, Delayed Free Recall, Event-Based Prospective Memory, Implicit Sequence Learning (SRT), Visuospatial Pattern Memory, and Running Memory Updating — each with its own scoring rule (WAIS staircase, serial-position bins, intrusion-subtracted recall, calibrated prospective hits, RT-derived implicit index), and none pooled with BRAIN's working memory.
2. **NEXUS CORE v5.1 Optical & Accessibility Engine**:
   - Verified WCAG 2.2 AAA primary text (`>= 15.6:1`), AAA secondary text (`>= 8.9:1`), AA muted labels (`>= 5.1:1`), and automatic luminance-matched button text (`5.38:1` to `9.43:1` across every Dark & Light laboratory accent).
   - Unified 20-glyph `NexusVectorIcon` canvas system (`1.85dp` optical stroke), RTL-aware `CustomSlider`, TalkBack chart `contentDescription` summaries, `>= 48dp` minimum touch targets, and Reduced Motion support.
   - Full bilingual **Persian (`RTL`, Vazirmatn)** and **English (`LTR`, Space Grotesk + Fraunces)** support with tabular numerals (`tnum`).
3. **100% Sovereign Offline Privacy**:
   - `0` network permissions (`INTERNET` and `ACCESS_NETWORK_STATE` verified absent from the merged APK via `aapt2`).
   - `AES-256-GCM` + `PBKDF2-HMAC-SHA256` (`120,000` iterations) encrypted backup and atomic transactional restore.

---

## Verification Without an Android SDK

Two gates run on any machine with a JDK and node — no Gradle, no Android SDK, no emulator:

```bash
npm --prefix /tmp install kotlin-compiler            # once
LADDER_CHECK_CACHE=/tmp/kc-cache tools/ladder-check/run.sh   # 22 ladder tests on the real Kotlin sources
```

`tools/ladder-check` compiles `StageLadder.kt` with the JVM Kotlin compiler and runs the full ladder suite
(`22 tests, 22 passed, 0 failed`). Compose composables and Room cannot be compiled this way — they are
syntax-checked and hand-verified; Gradle remains the gate for those.

## Documentation Index (ASD-STE100)

- [دکترین محصول — چه باید داشته باشد و چه نه](docs/PRODUCT_DOCTRINE_FA.md)
- [گرافیک موتورها — هر میدان چطور کشیده می‌شود و چرا](docs/ENGINE_GRAPHICS_FA.md)
- [بندر نردبان به Kotlin — چه وصل شد و چه نه](docs/LADDER_PORT_KOTLIN_FA.md)
- [برگه‌های طراحی v12.0](design-previews/v12.0/README.md)
- [استاندارد پرچمدار — ده محور با عدد](docs/FLAGSHIP_STANDARD_FA.md)
- [نردبان ۳۶ مرحله‌ای — طراحی و پشتوانهٔ علمی](docs/STAGE_LADDER_36_FA.md)
- [System Architecture](docs/PRODUCT_ARCHITECTURE.md)
- [NEXUS CORE v5.0 Design System](docs/DESIGN_SYSTEM.md)
- [Motion & AGSL Shader Specification](docs/MOTION_AND_SHADER_SPECIFICATION.md)
- [39 Laboratory Protocol Specifications](docs/EXERCISE_PROTOCOLS.md)
- [Chronometric & Psychometric Measurement](docs/MEASUREMENT_SPECIFICATION.md)
- [Database Schema & Non-Destructive Migration](docs/DATA_MODEL.md)
- [Security & AES-256-GCM Backup Vault](docs/SECURITY_MODEL.md)
- [Accessibility & Bilingual Localization](docs/ACCESSIBILITY_AUDIT.md)
- [Build & Verification Guide](docs/BUILD_AND_VERIFICATION.md)
- [Changelog](docs/CHANGELOG.md)
