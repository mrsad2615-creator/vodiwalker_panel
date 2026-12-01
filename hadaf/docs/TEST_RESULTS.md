# Test results — what was executed and what was not

This file records the state of verification for the HADAF delivery. It is the only document in the
repository that reports execution status, and it is written to be checkable rather than reassuring.

Date of the last recorded run: 2026-12-01. Runner: GitHub Actions, `ubuntu-latest`, JDK 17 (Temurin),
Android SDK preinstalled on the image, Gradle 8.9.

## The build, executed on GitHub runners

The authoring environment has no JDK, no Android SDK, and no reachable Maven repository, so the
build was moved to a GitHub Actions runner. `.github/workflows/hadaf-apk.yml` runs it there.

| Check | Result |
| --- | --- |
| `gradle :app:assembleDebug` | **BUILD SUCCESSFUL** — `hadaf-debug-apk`, 18 763 712 bytes |
| KSP (Room code generation and query verification) | passed; every DAO query was checked against the schema by Room |
| `gradle :app:testDebugUnitTest` | **passed** — 9 test classes, all green |
| Room schema export | produced during the build (`app/schemas`), not committed by the workflow |
| Workflow run | run `46766146956` on branch `arena/f487a5f0-vodiwalker-panel` |

The debug APK is uploaded as the workflow artifact `hadaf-debug-apk` and is downloadable from the run
page. It is a **debug** build: it is installable, it is not signed for distribution, and it carries
the `ir.hadaf.debug` application id.

## What the first real build found

The build was not green on the first attempt, and the record of that matters more than the green run.
The compiler found, in order:

| # | Finding | Fix |
| --- | --- | --- |
| 1 | `android:postSplashScreenTheme` is not a framework attribute | removed from the v31 splash theme |
| 2 | `@Transaction` was used in `ProfileDao` without its import | import added |
| 3 | `SessionEngine` declared `difficulty` twice, as a constructor property and as a public property | constructor parameter made plain |
| 4 | `AdaptiveEngine` passed `restSuggested` to a `hold()` helper that did not accept it | parameter added with a default |
| 5 | `builtins.serializer<String>()` is not a function; the builtins serializer is a companion extension | `ListSerializer(String.serializer())` |
| 6 | Primary keys were named `sessionId`, `decisionId`, `itemId` while every DAO query used snake case | explicit `@ColumnInfo` names, and the foreign keys updated to match |
| 7 | Nine unit tests asserted behaviour the code did not have | four were code defects, five were wrong expectations — see below |

The unit-test failures were not silenced. Four of them were real defects in the application:

- **Backup checksum.** `BackupFormat.write()` wrote the checksum it was handed instead of computing
  one, so a caller could produce a file that its own parser rejects. The writer now always derives the
  SHA-256 from the ciphertext.
- **Fatigue rule could never fire.** Rule R5 was evaluated after the insufficient-data gate, and a
  collapsed session is exactly a session with too few valid trials, so the gate swallowed it. R5 now
  runs first, before the gate, which is what its purpose requires.
- **Word count split Persian half spaces.** `WordCount.tokens()` normalized in content-index mode,
  which folds the zero-width non-joiner into a space, so «می‌روم» counted as two words. It now
  normalizes in typing mode, which keeps the half space, so the word counts in the reading laboratory
  are no longer inflated.
- **A search slope was asserted on five points** while `Regression.fit` refuses to report below six.
  The test was wrong; the guard is right and stayed.

The remaining five were test-only corrections: a fabricated header checksum, an off-by-one in the
plate logic, a duplicate-tap test that assumed the engine would not advance, and two assertions on the
fatigue branch that were rewritten once the rule order changed.

## What is still not executed

| Not run | Why |
| --- | --- |
| `gradle :app:assembleRelease` | no keystore exists, and none was invented |
| `gradle :app:lintDebug` | not wired into the workflow yet |
| Any instrumentation test, on any device or emulator | none is configured; no screen has been rendered |
| Installation on real hardware | the APK exists but was never installed here |

## Claims that this repository does not make

- It does not claim WCAG 2.2 certification or MASVS certification.
- It does not claim laboratory-grade timing accuracy.
- It does not claim a signed, distributable APK. That is the one step that waits for a keystore.

## Reproduce the run

```bash
gh workflow run hadaf-apk.yml --ref arena/f487a5f0-vodiwalker-panel
gh run watch
gh run download -n hadaf-debug-apk
```

Local reproduction, on a machine with JDK 17 and Android SDK 35:

```bash
cd hadaf
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```
