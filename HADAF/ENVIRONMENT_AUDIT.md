# HADAF environment audit

Date: 2026-11-30

## Existing repository

The checkout is an existing Python-based Vodiwalker service, not an Android project. Its existing files were left unchanged. There was no Gradle project, Android manifest, or Android application source in the repository root at the time of this audit.

## Available and missing tools

- Python 3.11.2 and Node.js 22.22.3 are installed.
- `java`, `gradle`, `kotlinc`, `adb`, and `sdkmanager` were not found on PATH.
- `ANDROID_HOME` is not set. No Java runtime or Android SDK tools were found in the locations inspected.
- HTTPS access to the GitHub API succeeded. Requests to Google's Android SDK repository and Google Maven failed. A request to Maven Central also failed. These checks establish that those requests failed in this environment; they do not establish that no alternative mirror exists.
- No Android device, emulator, SDK, or release signing configuration was established during this audit.

## Stage 0 gate: blocked

The required Android build and test toolchain is not available. The required dependencies cannot be retrieved from their official repositories using the tested connections. There is no existing Android build to validate. No application, release APK, Android test result, device performance result, or security audit can be claimed from this audit.

To unblock the gate, provide an environment with a supported JDK, Android SDK, Gradle/Android Gradle Plugin and required dependency access, plus an Android device or emulator for functional testing. Release signing also requires an appropriate signing key; signing alone would not resolve the other blockers. Verify all tool versions and dependency provenance before use.

## Alternative: GitHub-hosted Actions

The repository has GitHub Actions runs. On 2026-11-30, the GitHub CLI showed a successful Android-related build in run 46200413819 on a different branch. This is evidence that a hosted build is a possible alternative, not evidence that HADAF builds or runs. The Actions permissions and runner administration API endpoints returned HTTP 403 to this integration; workflow listings and run details were readable.

`.github/workflows/hadaf-environment.yml` checks a hosted runner for Java, Android SDK command-line tools, and access to the official SDK, Android Gradle Plugin, and Kotlin repositories. It does not build HADAF, install an emulator, exercise the app, validate signing, or replace device tests. Its result must be checked separately. The local toolchain limitations above remain applicable.

The hosted environment check passed in run 46496400642: Java 17, SDK command-line tools, and the three tested official repository endpoints were available. That run reported `setup-java@v4` deprecation; the workflow was updated to v5. The updated check passed in run 46496509491 without that warning. This does not establish emulator or device availability, nor does it verify an application build.
