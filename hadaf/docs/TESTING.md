# Testing

## Layers

| Layer | Location | Runs on | Protects |
| --- | --- | --- | --- |
| Syntax gate | `tools/check_kotlin_syntax.py` | any machine with Python | that every file parses, so a structural mistake is caught before a build |
| Reference arithmetic | `tools/verify_math.py` | Python 3 | the formulas and the golden values the Kotlin tests assert |
| Asset consistency | `tools/verify_references.py` | Python 3 | that the catalog and the reference asset agree |
| Unit tests | `app/src/test/java/ir/hadaf/**` | host JVM, JUnit 4 + Truth | normalization, statistics, typing, the trial loop, adaptation, assessment, backup crypto and container |
| Instrumentation | not present | — | nothing yet |

## What the unit tests cover, and why each suite exists

- **TextNormalizerTest** — folding rules. A change here moves every typing score, so each rule has a
  named test.
- **MetricsTest** — mean, median, sample SD, CV, MAD, outlier trimming, percentile, d′, criterion,
  Acklam's inverse normal, regression. Golden values were produced by an independent Python reference
  (`tools/verify_math.py`), not by the Kotlin code they check.
- **TypingTest** — alignment operations, accuracy, corrected errors, the WPM formulas, the rhythm
  guard, timer start at first keystroke, pause subtraction.
- **SessionEngineTest** — the trial loop: one response per stimulus, the 100 ms floor, the deadline,
  backgrounding, early stop, completion state.
- **AdaptiveEngineTest** — every rule and its boundary: mastery raises, speed alone does not, one good
  session holds, failure lowers, fatigue suggests rest, thin data blocks everything, the range is
  respected.
- **AssessmentEngineTest** — comparability rules: difficulty mismatch, thin samples, metric mismatch,
  direction for a lower-is-better metric, practice-effect warning.
- **BackupCryptoTest**, **BackupFormatTest** — round trip, wrong passphrase, tampered ciphertext, nonce
  uniqueness, key length, weak iteration count, bad magic, truncation, future schema.
- **DeterministicRandomTest** — reproducibility, bounds, shuffle identity.

## Rules for this suite

- A test may not assert a behaviour that the code does not have. If a test fails, the code or the test
  changes; the assertion is not loosened to make it pass.
- No test is written that requires a device, the network, or a real clock.
- No test asserts a scientific claim.
- Timing in tests uses `ManualClock`, never `System.nanoTime()`.

## How to run, on a machine with the toolchain

```bash
cd hadaf
./gradlew :app:testDebugUnitTest
./gradlew :app:lintDebug
```

## What has not been done

The tests in `app/src/test` have **never been executed**. This environment has no JDK, no Android SDK,
and no reachable Maven repository, so neither Gradle nor a Kotlin compiler can run here. The only
executed checks are the three Python scripts. `docs/TEST_RESULTS.md` records exactly this, and no file
in this repository describes the unit tests as passing.
