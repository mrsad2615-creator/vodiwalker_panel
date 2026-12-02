# HADAF (هدف) — Product Architecture Specification

**Document Standard:** ASD-STE100 Simplified Technical English  
**Architecture Pattern:** Strict Multi-Module Clean Architecture + Unidirectional MVI

## 1. Module Topology (16 Gradle Modules)

HADAF enforces strict compile-time dependency boundaries across 16 Gradle modules (`Gradle 8.11.1`, `AGP 8.7.3`, `Kotlin 2.1.10`, `Java 21`):

```text
:app (Hilt Composition Root, Edge-to-Edge Activity, Type-Safe Compose NavHost)
 ├── :feature:home        (3D NEXUS Core Hub, Daily Protocol, Empirical Streak)
 ├── :feature:vision      (Lab 1: 7 Visual Psychophysics & Attention Arenas)
 ├── :feature:type        (Lab 2: 9 Bilingual Keystroke & Persian ZWNJ Arenas)
 ├── :feature:read        (Lab 3: 7 Editorial Reading, RSVP ORP & ERR Arenas)
 ├── :feature:brain       (Lab 4: 8 Executive Function & WM Arenas)
 ├── :feature:analytics   (4-Domain Radar, Longitudinal, SAT & RT Histogram)
 ├── :feature:assessment  (Quarantined-Seed Baseline & Retest Battery)
 ├── :feature:library     (20 Verified Citations, E1-E4 Register, Plan Builder)
 ├── :feature:settings    (Bilingual/Theme/Tier Controls, AES-256-GCM SAF Vault)
 ├── :core:designsystem   (NEXUS CORE Tokens, AGSL Shaders, 3D Lattice, Audio/Haptics)
 ├── :core:database       (19 Room Entities, Append-Only Triggers, ACID Repository)
 ├── :core:chronometry    (SystemClock.elapsedRealtimeNanos, VSYNC Frame Ledger)
 ├── :core:security       (Android Keystore, PBKDF2 210k + AES-256-GCM, Air-Gap Auditor)
 ├── :domain:psychometrics(Pure Kotlin Zero-Android Math, SDT, QUEST, 31 Generators)
 └── :benchmark           (Macrobenchmark Cold-Start & 60 FPS FrameTiming Suite)
```

## 2. Dependency Rules

1. **Pure Domain Isolation (`:domain:psychometrics`):** Contains zero Android framework dependencies. Compiles directly against the Kotlin standard library (`kotlin("jvm")`). All Signal Detection Theory (SDT), MAD outlier filtering, Persian ZWNJ normalization, ORP calculation, and Bayesian QUEST/Staircase engines execute deterministically on any JVM.
2. **Feature Encapsulation (`:feature:*`):** Feature modules depend only on `:domain:psychometrics`, `:core:chronometry`, `:core:security`, `:core:database`, and `:core:designsystem`. Feature modules never depend on other feature modules; cross-feature transitions route exclusively through `@Serializable` destinations in `:app`.
3. **Zero Main-Thread I/O:** Every Room query returns reactive `Flow<T>` streams or executes inside `withContext(Dispatchers.IO)` / `@Transaction` coroutines.

## 3. Unidirectional MVI State Loop

Every screen exposes a single `@Immutable` UI state class via `StateFlow<UiState>` using `SharingStarted.WhileSubscribed(5_000)`:

1. **Intent Dispatch:** User touch/keystroke events capture `SystemClock.elapsedRealtimeNanos()` immediately at the input boundary and emit immutable domain observations to the `ViewModel`.
2. **Domain Evaluation:** Pure engines in `:domain:psychometrics` compute derived metrics (`d'`, `beta`, `IES`, `Cowan's K`, `Net WPM`, `IKI CV`, `ERR`) and Bayesian `AdaptationDecisionSpec`.
3. **ACID Persistence:** `HadafRepository` writes the `ExerciseSession`, append-only `TrialEvent` rows, `SessionMetric`, and `AdaptationDecision` inside one `database.withTransaction` block.
4. **Reactive Render:** Room invalidation triggers `StateFlow` emission, updating Compose UI with critically damped spring physics.
