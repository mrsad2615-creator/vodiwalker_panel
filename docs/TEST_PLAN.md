# HADAF (هدف) — Master Verification & Test Plan

**Document Standard:** ASD-STE100 Simplified Technical English

## 1. Verification Strategy Across 5 Layers

1. **Pure Domain Mathematical & Psychometric Unit Tests (`:domain:psychometrics`):**
   - Verify exact 31-exercise inventory (`7 + 9 + 7 + 8 = 31`), 20 verified peer-reviewed DOIs/PMIDs, and bilingual non-empty text across every protocol.
   - Verify Hautus (1995) log-linear $d'$ and $\beta$ finiteness under extreme `0%` / `100%` hit and false-alarm proportions.
   - Verify non-destructive `<100ms` anticipatory and `>3 MAD` (`1.4826 * MAD`) attentional-lapse outlier classification, Switch Cost, and Flanker Congruence Cost.
   - Verify Persian `ي`/`ك` -> `ی`/`ک` normalization, ZWNJ (`U+200C`) morphological rule insertion, backspace error-recovery latency, and Gross/Net WPM math.
   - Verify script-aware RTL/LTR Optimal Recognition Point (`ORP`) tokenization and the `<60%` comprehension `SKIMMING_INVALID` guardrail.
   - Verify hybrid 3-Down/1-Up Staircase + Weibull Bayesian QUEST convergence, fatigue penalty, and 1-tap user override (`AdaptationUserAction.OVERRIDDEN`).
   - Verify deterministic stimulus generation across all 39 protocols and zero seed collision between `ADAPTIVE_TRAINING` and `INDEPENDENT_ASSESSMENT`.
2. **Chronometry & Cryptographic Security Unit Tests (`:core:chronometry`, `:core:security`):**
   - Verify VSYNC onset + monotonic nanosecond reaction-time ledger accuracy and frame-pacing tier auto-downgrade.
   - Verify `AES-256-GCM` (`PBKDF2-HMAC-SHA256`, 210,000 iterations) `HDF1` AAD header round-trip and single-bit tamper rejection across header, IV, and ciphertext, plus `AirGapSecurityAuditor` detection of forbidden network permissions.
3. **Database Schema, Migration, Trigger & Converter Tests (`:core:database`):**
   - Verify lossless `HadafTypeConverters` round-trips across all domain enums and UTF-8 Persian/English string lists.
   - Verify all 19 Room entity tables, 30 indices, `PRAGMA foreign_key_check`, `ON DELETE RESTRICT` / `ON DELETE CASCADE`, and `trg_trial_events_no_update` immutability trigger on real SQLite `3.40.1`.
4. **Strict Zero-Warning Compiler Gate (`kotlinc 2.1.10 -Werror`):**
   - Compile all 15 application, feature, core, and domain modules with `-Werror -jvm-target 21` enforcing zero errors and zero warnings.
5. **Macrobenchmark & Static Security/Accessibility Audits (`:benchmark` & Python XML/AST Audit):**
   - Verify cold startup and 60 FPS frame timing via `HadafColdStartAndFrameTimingBenchmark`, zero network permissions across all 15 manifests, WCAG 2.2 AAA contrast ratios, zero `TODO` / `NotImplementedError`, and zero `LinearEasing`.
