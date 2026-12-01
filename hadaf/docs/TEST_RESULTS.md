# Test results — what was executed and what was not

This file records the state of verification **at the time of writing**, in this environment. It is the
only file in the repository that reports execution status, and it is deliberately blunt.

Date: 2026-12-01. Environment: Linux sandbox, no JDK, no Android SDK, no Gradle distribution, no
emulator, no network access to Maven Central, Google Maven, or services.gradle.org.

## Executed

| Check | Command | Result |
| --- | --- | --- |
| Kotlin syntax | `python3 tools/check_kotlin_syntax.py .` | **93 files parsed, 588.4 KB, 0 files with syntax errors** |
| Reference arithmetic | `python3 tools/verify_math.py` | **26/26 checks passed** |
| Science asset consistency | `python3 tools/verify_references.py` | **all checks passed** — 19 references, 17 with a DOI, 3 verified live, 19 cited, 0 unknown, 0 unused, 4 reading texts (2 en, 2 fa) |
| Resource consistency | `python3 tools/check_resources.py` | **all checks passed** — 177 strings, 107 referenced, 0 missing, 70 defined but not yet referenced |
| JSON validity of both assets | parsed by the two scripts above and by `json` | valid |

The syntax gate uses `tree-sitter-kotlin`. It proves that each file is a well-formed Kotlin parse
tree. It does **not** prove that the file type-checks, that a symbol resolves, or that the program is
correct. A missing import or a signature mismatch passes this gate and fails `kotlinc`.

The resource check confirms that every `R.string`, `R.drawable`, and `R.font` reference resolves, that
the English and Persian inventories are identical, and that every `Routes.*` name used in navigation is
declared. Seventy strings are defined and not yet referenced by a screen — accessibility labels, unit
labels, and copy for panels that are still plain text. They are inventory, not dead code paths, and
`lint` will list them for removal after the first build.

`verify_math.py` is an independent Python implementation of the same formulas with the same constants.
It confirms the arithmetic and it produces the golden values used in the Kotlin tests. It does not
execute a single line of Kotlin.

## Not executed

| Not run | Why | Consequence |
| --- | --- | --- |
| `./gradlew assembleDebug` | no JDK, no Android SDK, no reachable repository | the application has never been compiled |
| `./gradlew testDebugUnitTest` | same | the 9 unit test classes have never run |
| `./gradlew lintDebug` | same | the lint configuration is written but unverified |
| Room schema export | needs KSP at build time | `app/schemas` is empty until a build runs |
| Any instrumentation test | no device or emulator | no screen has been rendered |
| APK installation | no build | nothing has been installed on hardware |
| Release signing | no keystore, and none was invented | no signed artifact exists |

## Claims that this repository does not make

- It does not claim that HADAF compiles.
- It does not claim that any test passes.
- It does not claim that the interface has been seen on a screen.
- It does not claim WCAG 2.2 certification or MASVS certification.
- It does not claim laboratory-grade timing accuracy.

## What a reviewer should run first, on a machine with the toolchain

```bash
cd hadaf
./gradlew :app:testDebugUnitTest   # then this file must be rewritten with the real result
./gradlew :app:assembleDebug
./gradlew :app:lintDebug
```

If any of those fail, the honest report is the failure output, and this document is wrong until it is
updated.
