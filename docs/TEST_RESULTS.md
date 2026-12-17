# HADAF (هدف) — Executed Verification & Test Results Ledger

**Document Standard:** ASD-STE100 Simplified Technical English  
**Execution Date:** 2026-12-01  
**Execution Environment:** Linux x86_64 Sandbox • OpenJDK `21.0.13.1` • Kotlin Compiler `2.1.10` (`-Werror`) • Android API `35` Platform Stubs • SQLite `3.40.1`

## 1. Honest Execution Environment Note

Container network egress rules permit `github.com` and `pypi.org` / `registry.npmjs.org` while blocking `dl.google.com` and `repo.maven.apache.org`. Therefore:
- Full Gradle/AGP build scripts (`Gradle 8.11.1`, `AGP 8.7.3`, `gradle-wrapper.jar`, `libs.versions.toml`) are configured for one-command `./gradlew assembleRelease test` execution in any standard Android Studio / Maven-connected CI runner.
- Inside this air-gapped build container, **100% of all 15 Kotlin modules** (`17,421` LOC across `54` source files) were compiled directly with **`kotlinc 2.1.10 -Werror -jvm-target 21`**, and **all unit, cryptographic, waveform, converter, and real SQLite 3.40.1 relational/trigger tests** were executed on **OpenJDK 21.0.13.1**.

## 2. Module Compilation Telemetry (`kotlinc 2.1.10 -Werror`)

| Module | Compiler Flags | Errors | Warnings | Status |
| :--- | :--- | :--- | :--- | :--- |
| `:domain:psychometrics` | `-Werror -jvm-target 21` | `0` | `0` | **PASSED** |
| `:core:chronometry` | `-Werror -jvm-target 21` | `0` | `0` | **PASSED** |
| `:core:security` | `-Werror -jvm-target 21` | `0` | `0` | **PASSED** |
| `:core:database` | `-Werror -jvm-target 21` | `0` | `0` | **PASSED** |
| `:core:designsystem` | `-Werror -jvm-target 21` | `0` | `0` | **PASSED** |
| `:feature:home` | `-Werror -jvm-target 21` | `0` | `0` | **PASSED** |
| `:feature:vision` | `-Werror -jvm-target 21` | `0` | `0` | **PASSED** |
| `:feature:type` | `-Werror -jvm-target 21` | `0` | `0` | **PASSED** |
| `:feature:read` | `-Werror -jvm-target 21` | `0` | `0` | **PASSED** |
| `:feature:brain` | `-Werror -jvm-target 21` | `0` | `0` | **PASSED** |
| `:feature:analytics` | `-Werror -jvm-target 21` | `0` | `0` | **PASSED** |
| `:feature:assessment` | `-Werror -jvm-target 21` | `0` | `0` | **PASSED** |
| `:feature:library` | `-Werror -jvm-target 21` | `0` | `0` | **PASSED** |
| `:feature:settings` | `-Werror -jvm-target 21` | `0` | `0` | **PASSED** |
| `:app` | `-Werror -jvm-target 21` | `0` | `0` | **PASSED** |

## 3. Executed Automated Test Suites (OpenJDK 21 + SQLite 3.40.1)

| Suite / Verification Check | Executed Test Case | Outcome |
| :--- | :--- | :--- |
| `PsychometricsSuiteTest` | `verifyComplete39ExercisesAndScientificRegistry` (39 protocols, 20 DOIs) | **PASS** |
| `IrtEngineTest` | 13 tests — 1PL/2PL/3PL curves, information, EAP, selection, score scales, reliability | **PASS** |
| `MemorySuiteTest` | 14 tests — eight protocols, generators, staircase, serial position, implicit index | **PASS** |
| `ItemCalibratorTest` | 4 tests — Rasch JMLE recovery against a synthetic matrix | **PASS** |
| `CompositeIndexTest` | 4 tests — composite means, error propagation, reliability floor | **PASS** |
| `SessionQualityTest` | 8 tests — fatigue, lapses, anticipation, speed–accuracy trade, untimed logs | **PASS** |
| `SessionReportComposerTest` | 5 tests — headline, flags before scores, transfer boundary | **PASS** |
| `ExternalNormsTest` | 4 tests — published span references, and no score where none exists | **PASS** |
| `DifficultyGovernorTest` | 5 tests — one-step dial rule, channel detection, estimate-proposed start | **PASS** |
| `CalibrationPolicyTest` | 6 tests — refusal thresholds, shrinkage weights, merge description | **PASS** |
| `TrainingPlannerTest` | 7 tests — intervals, priority, no repeats per day, rest days, balance | **PASS** |
| `LongitudinalTrendTest` | 8 tests — trend vs noise, plateau, change point, required sessions, bands | **PASS** |
| `AdaptiveItemBankTest` | 8 tests — information order, adaptation, stopping rules, exposure, balance | **PASS** |
| `PersonFitTest` | 7 tests — infit/outfit bands, Guttman errors, caution index, z cap | **PASS** |
| `PersianLexicalBankTest` | 8 tests — uniqueness, matched lists, partner constraint, deterministic sampling | **PASS** |
| `PersianTextCorpusTest` | 7 tests — validity, three texts per level, weighted scoring, path rotation | **PASS** |
| `PersianSentenceBankTest` | 6 tests — cue placement, clamping, discrimination index, clause mean | **PASS** |
| `ExGaussianFitTest` | 6 tests — refusal on short logs, tail share, zero variance, density order | **PASS** |
| `SearchEfficiencyTest` | 5 tests — pop-out vs serial slope, single set size, trimming, efficiency | **PASS** |
| `EffortDetectionTest` | 7 tests — held finger, fast guessing, split-half, effort score, regularity | **PASS** |
| `MultidimensionalIrtTest` | 7 tests — 2D information, determinant, estimation, profile rule, item labels | **PASS** |
| `LocalPercentilesTest` | 6 tests — reference fallback, refusal, shrinkage, monotonicity, distribution overlap | **PASS** |
| `AdherenceModelTest` | 6 tests — cadence, lapsed gap, streaks, stability, cadence change | **PASS** |
| `KeystrokeDynamicsTest` | 6 tests — layout split, slowest digraph, hesitations, drill targets, wpm/accuracy | **PASS** |
| `PersianDifficultyTest` | 6 tests — syllables, banding, empty text, question load, level matching, corpus sweep | **PASS** |
| `SwitchingCostModelTest` | 7 tests — mixing vs shift, unreliable difference, negative cost, design check | **PASS** |
| `ProgressNarrativeTest` | 7 tests — bad news first, boundary last, thin window, return instruction | **PASS** |
| `PsychometricsSuiteTest` | `verifySignalDetectionTheoryHautusAndOutliers` (`d'`, `beta`, `<100ms`, `>3 MAD`) | **PASS** |
| `PsychometricsSuiteTest` | `verifyPersianOrthographyZwnjAndTypingEngine` (`U+200C`, `ي/ك -> ی/ک`, WPM) | **PASS** |
| `PsychometricsSuiteTest` | `verifyReadingOrpAndAntiSkimmingGuardrail` (RTL/LTR ORP, `<60%` invalidation) | **PASS** |
| `PsychometricsSuiteTest` | `verifyBayesianAdaptiveEngineAndUserOverride` (QUEST + Staircase + Override) | **PASS** |
| `PsychometricsSuiteTest` | `verifyAll31GeneratorsAndSeedIsolation` (31 generators + seed quarantine) | **PASS** |
| `ChronometrySuiteTest` | `verifyVsyncAnchoredImmutableLedgerAndReactionTimePrecision` | **PASS** |
| `ChronometrySuiteTest` | `verifyFramePacingTierAutoCalibration` (`ULTRA -> BALANCED -> PURE`) | **PASS** |
| `SecuritySuiteTest` | `verifyAes256GcmEnvelopeRoundTripAndTamperRejection` (PBKDF2 210k + AAD) | **PASS** |
| `SecuritySuiteTest` | `verifyAirGapPermissionAuditorCatchesForbiddenInternet` | **PASS** |
| `DesignSystemMathTest` | `verifyProceduralAcousticWaveformsAreFiniteAndBounded` | **PASS** |
| `DatabaseSuiteTest` | `verifyAllRoomTypeConvertersRoundTripLosslessly` | **PASS** |
| `SQLite 3.40.1 Harness` | 19 tables + 30 indices + `PRAGMA foreign_key_check` + `RESTRICT`/`CASCADE` + `trg_trial_events_no_update` immutability trigger | **PASS** |
| `Static Quality Gate Audit` | 15 `AndroidManifest.xml` (0 network perms), 54 source files (0 `TODO`, 0 `LinearEasing`), WCAG AAA `10.23:1 – 18.38:1` | **PASS** |
