# System Architecture Specification (ASD-STE100)

**Document Version:** 4.0.0  
**Standard:** ASD-STE100 Simplified Technical English  
**Platform:** Native Android (API 26–35, Kotlin 2.1.10, Jetpack Compose)

---

## 1. Purpose

This document defines the modular architecture of HADAF v4.0.0. HADAF operates as a 100% offline psychometric instrument and cognitive training platform.

> **WARNING:** Do not add `android.permission.INTERNET` or `android.permission.ACCESS_NETWORK_STATE` to any module manifest. All data stays on the user device.

---

## 2. Module Topology (16 Gradle Modules)

HADAF separates domain math, hardware timing, local storage, design primitives, and user-interface features into 16 independent Gradle modules:

1. **`:app`** — Hosts `MainActivity`, Hilt dependency graph, root `EnvironmentalBackdrop`, `CinematicNavigationBar`, and `NavHost`.
2. **`:core:common`** — Provides deterministic SplitMix64 pseudorandom generators and coroutine dispatchers.
3. **`:core:chronometry`** — Implements monotonic nanosecond stimulus timing (`SystemClock.elapsedRealtimeNanos()`) and VSYNC frame synchronization (`Choreographer`).
4. **`:core:security`** — Implements `AES-256-GCM` authenticated encryption and `PBKDF2-HMAC-SHA256` key derivation (`120,000` iterations).
5. **`:core:database`** — Implements the 19-entity Room v2 SQLite database, non-destructive migrations, append-only telemetry triggers, and atomic vault restore.
6. **`:core:designsystem`** — Implements **NEXUS CORE v4.0** (**OBSIDIAN** and **WARM EDITORIAL IVORY** themes, 6-layer spatial surfaces, reusable components, procedural acoustic/haptic cues, and custom charts).
7. **`:domain:psychometrics`** — Pure Kotlin module (`0` Android framework dependencies) containing all **31 verified protocols**, Signal Detection Theory ($d'$, $c$, IES, Cowan's $K$), Bayesian `QUEST+` adaptation, Persian ZWNJ orthography normalization, and the Reading Anti-Skimming Guardrail.
8. **`:feature:home`** — Asymmetric Command Center, live readiness summary, 4-laboratory Bento launcher, and daily regimen slots.
9. **`:feature:vision`** — LAB 01 (`7` perceptual and spatial vision protocols).
10. **`:feature:type`** — LAB 02 (`9` bilingual Persian/English typing and motor-cadence protocols).
11. **`:feature:read`** — LAB 03 (`7` controlled reading, ORP RSVP, and comprehension protocols).
12. **`:feature:brain`** — LAB 04 (`8` executive working-memory, inhibitory, switching, and reasoning protocols).
13. **`:feature:analytics`** — Longitudinal performance intelligence, touch-scrubbable trajectories, 28-day consistency matrix, and `QUEST+` difficulty history.
14. **`:feature:library`** — QUEST mastery missions, `AnimatedAchievement` medallions, `InteractiveTimeline` weekly planner, and searchable 31-protocol monograph library.
15. **`:feature:assessment`** — Quarantined 4-domain standardized baseline and independent retest battery.
16. **`:feature:settings`** — Observer identity editor, language/theme/font-scale/motion controls, acoustic/haptic mixer, and sovereign `AES-256-GCM` vault.
17. **`:benchmark`** — Macrobenchmark and baseline-profile verification harness.

---

## 3. Unidirectional MVI Data Flow

Follow these steps for all state mutations across feature modules:

1. The Composable screen emits an explicit user action or ViewModel call.
2. The `@HiltViewModel` executes pure psychometric computation in `:domain:psychometrics`.
3. `HadafRepository` writes immutable `TrialEvent` and `SessionMetricSummary` rows inside a Room transaction.
4. Room emits updated `Flow<T>` snapshots to the ViewModel `StateFlow`.
5. The Composable screen renders real persisted data or an explicit `EmptyStateIllustration` when zero sessions exist.

> **CAUTION:** Never generate synthetic performance numbers when a user has zero recorded sessions. Always display calibrated empty states.
