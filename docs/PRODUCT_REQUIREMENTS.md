# HADAF (هدف) — Product Requirements Specification

**Document Standard:** ASD-STE100 Simplified Technical English  
**Version:** 1.0.0  
**Release Date:** 2026-12-01  
**Target Platform:** Android 8.0+ (`minSdk = 26`, `targetSdk = 35`, `compileSdk = 35`)

## 1. Product Purpose and Scope

HADAF (`هدف`, meaning *Target / Purpose*) is a 100% offline, air-gapped, bilingual (Persian RTL and English LTR) psychometric and motor-cognitive laboratory for Android devices. The application measures and trains domain-specific cognitive-motor performance across four specialized laboratories containing 31 playable protocols:

1. **LAB 1 — VISION (7 Protocols):** Visual search, multiple object tracking (MOT), orientation discrimination, peripheral detection (UFOV), matrix pattern recognition, endogenous/exogenous spatial cueing, and Corsi-block sequence recall.
2. **LAB 2 — TYPE (9 Protocols):** Precision accuracy, chronometric sprint, algorithmic weak-digraph practice, metronomic rhythm stabilization, blind/masked typing, lexical fluency, Persian ZWNJ (`U+200C`) syntactic orthography, error-recovery mechanics, and local custom corpus practice.
3. **LAB 3 — READ (7 Protocols):** Paced spotlight reading, deep comprehension verification, immediate and delayed active recall, distractor-resilient reading, RSVP with script-aware Optimal Recognition Point (ORP), adaptive pace control, and long-term text retention.
4. **LAB 4 — BRAIN (8 Protocols):** Dual/Single N-Back updating, inhibitory control (Go/No-Go + Flanker), task-set switching, forward/backward sequence span, deductive syllogisms, fluid rule induction, chained mental arithmetic, and sustained divided vigilance.

## 2. Non-Negotiable Functional Requirements

| Requirement ID | Category | Specification | Verification Method |
| :--- | :--- | :--- | :--- |
| `REQ-AIRGAP-01` | Data Sovereignty | The application MUST NOT request `android.permission.INTERNET`, `ACCESS_NETWORK_STATE`, or `ACCESS_WIFI_STATE`. | Static XML audit across all 15 `AndroidManifest.xml` files + runtime `AirGapSecurityAuditor`. |
| `REQ-CHRONO-01` | Chronometry | All reaction times and inter-keystroke intervals MUST use hardware monotonic `SystemClock.elapsedRealtimeNanos()` and `Choreographer` VSYNC onset timestamps. | `ChronometrySuiteTest` + static code inspection (`System.currentTimeMillis()` banned from RT math). |
| `REQ-BILINGUAL-01` | Localization | Every screen, instruction, scientific claim, and Glass-Box adaptation explanation MUST render natively in Persian (`fa`, RTL) and English (`en`, LTR) with instant runtime switching. | `PsychometricsSuiteTest` + `HadafNexusTheme` `LocalLayoutDirection` verification. |
| `REQ-TYPE-FA-01` | Persian Orthography | The typing engine MUST normalize Arabic `ي`/`ك` to Persian `ی`/`ک` and explicitly score Zero-Width Non-Joiner (`U+200C`, نیم‌فاصله) placement. | `PersianOrthographyAndTypingEngine` unit tests. |
| `REQ-READ-GUARD-01` | Anti-Gaming | Effective Reading Rate (`ERR = WPM * Comprehension%`) MUST invalidate any reading session where comprehension falls below `60%`. | `ReadingPsychometricsEngine` guardrail tests (`SKIMMING_INVALID`). |
| `REQ-ADAPT-01` | Glass-Box AI | Every difficulty adjustment MUST record a bilingual explanation and allow 1-tap `INSPECTED`, `ACCEPTED`, or `OVERRIDDEN` user governance. | `BayesianAdaptiveEngine` + `GlassBoxAdaptationCard` MVI flow. |
| `REQ-SEED-01` | Assessment Purity | Standardized baseline and periodic retest batteries MUST draw from quarantined PRNG seed namespaces (`BASELINE_ASSESSMENT`, `INDEPENDENT_ASSESSMENT`) distinct from `ADAPTIVE_TRAINING`. | `verifyAll31GeneratorsAndSeedIsolation` JVM test. |
| `REQ-VAULT-01` | Backup Security | User exports MUST use Storage Access Framework (SAF) encrypted with `AES-256-GCM` (`PBKDF2-HMAC-SHA256`, 210,000 iterations) and provide an in-memory Restore Preview before database commit. | `SecuritySuiteTest` + `TransactionalBackupManager`. |

## 3. Prohibited Practices

- Zero cloud accounts, analytics SDKs, crash-reporting beacons, or advertising identifiers.
- Zero pseudoscientific claims ("brain age", "IQ inflation", "dementia prevention", or camera-free "eye tracking").
- Zero coercive dark patterns (no streak-loss penalties, artificial virtual currencies, or manipulative push notifications).
