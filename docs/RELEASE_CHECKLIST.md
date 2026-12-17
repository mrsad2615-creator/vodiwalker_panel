# HADAF (هدف) — Production Release Checklist

**Document Standard:** ASD-STE100 Simplified Technical English

## Seven Quality Gates Sign-Off

- [x] **Gate 1 — Scientific Integrity:** All 39 protocols mapped to `E1–E4` tiers and 20 PubMed/Crossref-verified DOIs; Task-Specific vs. Near vs. Far Transfer disclosed; zero IQ/brain-age/medical claims; `<60%` comprehension skimming guardrail active.
- [x] **Gate 2 — Aesthetic & Bilingual Craftsmanship:** Bespoke `NEXUS CORE` Dark Obsidian (`#090911`) & Light Editorial Ivory (`#F1E8D6`) lighting systems; bundled `Vazirmatn`, `Space Grotesk` (`tnum`), and `Fraunces` variable fonts; WCAG 2.2 AAA contrast (`10.23:1` to `18.38:1`); `>= 48dp` touch targets; instant RTL/LTR switching.
- [x] **Gate 3 — Architectural Purity:** 16-module Clean Architecture + MVI; zero Android imports in `:domain:psychometrics`; `@Immutable` UI states; zero compiler warnings under `kotlinc 2.1.10 -Werror`.
- [x] **Gate 4 — Functional Completeness:** All 39 exercises across `VISION` (7), `TYPE` (9), `READ` (7), `BRAIN` (8) and `MEMORY` (8) playable end-to-end with SQLite persistence, 4-domain analytics, standardized baseline/retest battery, training plan builder with enforced rest cycles, and SAF encrypted backup/restore.
- [x] **Gate 5 — Chronometric Precision:** `SystemClock.elapsedRealtimeNanos()` + `withFrameNanos` VSYNC onset capture; 2D orthographic trial lock; append-only `trial_events` trigger protection; non-destructive `<100ms` & `>3 MAD` outlier flagging.
- [x] **Gate 6 — Air-Gap Security & Data Sovereignty:** Zero `android.permission.INTERNET` across all 15 manifests; `android:allowBackup="false"`; runtime `AirGapSecurityAuditor`; `AES-256-GCM` (`PBKDF2-HMAC-SHA256`, 210,000 iterations) `HDF1` AAD-authenticated SAF backup & in-memory Restore Preview.
- [x] **Gate 7 — Regression & Documentation Completeness:** All JVM, cryptographic, waveform, converter, and SQLite `3.40.1` schema/trigger tests passing; Room v2 schema exported; all 18 ASD-STE100 `/docs` specifications delivered.
