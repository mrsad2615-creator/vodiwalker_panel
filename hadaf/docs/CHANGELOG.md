# Changelog

## 1.0.0 — unreleased

First complete implementation of HADAF. Not built, not tested on a device, not signed. See
`TEST_RESULTS.md` for the exact verification state.

### Added

- Four laboratories and nineteen exercises: VISION, TYPE, READ, BRAIN.
- Monotonic session engine with per-trial immutable events, a 100 ms physical floor, deadline and
  interruption exclusion, and one freeze at the end of a run.
- Persian and English text normalization, including yeh and kaf folding, Arabic-Indic digit folding,
  and a mode that keeps the zero-width non-joiner for typing comparison.
- Metric registry with bilingual definitions, units, minimum sample counts, and limitations.
- d′, criterion, MAD trimming, CV, percentile, and a regression that refuses to report a slope it
  cannot support.
- Deterministic adaptive engine R0–R6 with a rule id and bilingual evidence on every decision.
- Assessment comparison rules: difficulty mismatch, thin samples, metric mismatch, and a
  practice-effect warning for a retention check that reuses the baseline set.
- Room schema with nineteen tables, an append-only trial log, and an exported-schema configuration.
- Encrypted backup through the Storage Access Framework: PBKDF2-HMAC-SHA256 at 310 000 iterations,
  AES-256-GCM, SHA-256 checksum, honest header-only preview, additive transactional restore.
- Premium Dark and Premium Light themes, NEXUS CORE mark, three embedded font families, 48 dp minimum
  targets, reduced motion, RTL throughout.
- Elevent Compose screens, view models built from explicit factories, and a navigation graph that
  routes every exercise id to its runtime.
- Nine host-JVM unit test classes, three verification scripts, sixteen documents, and the OFL copies.

### Known gaps

- Never compiled; no APK; no signing; no instrumentation test.
- `app/schemas` is empty until a build runs.
