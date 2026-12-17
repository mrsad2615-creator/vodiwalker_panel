# Build, Verification & Release Guide (ASD-STE100)

**Document Version:** 4.0.0  
**CI Workflow:** `.github/workflows/build-hadaf-apk.yml`

---

## 1. Prerequisites

1. Install JDK 17 (`Temurin 17`).
2. Install Android SDK Platform `35` and Build-Tools `35.0.0`.
3. Ensure `gradle.properties` sets `ksp.useKSP2=false` for Kotlin `2.1.10` + Room `2.7.1` compatibility.

---

## 2. Execute Automated Unit Tests

Run the complete unit test suite across psychometrics, chronometry, security, database, and design system modules:

```bash
./gradlew :domain:psychometrics:test \
          :core:chronometry:testDebugUnitTest \
          :core:security:testDebugUnitTest \
          :core:designsystem:testDebugUnitTest \
          --no-daemon
```

Expected result:
- `:domain:psychometrics:test`: Verifies all 31 protocol generators, SDT ($d'$, $c$, IES, $K$), `QUEST+` adaptation, Persian ZWNJ normalization, and Anti-Skimming Guardrail.
- `:core:chronometry:testDebugUnitTest`: Verifies monotonic nanosecond RT math and outlier filtering.
- `:core:security:testDebugUnitTest`: Verifies `AES-256-GCM` round-trip encryption and tamper rejection.
- `:core:designsystem:testDebugUnitTest`: Verifies procedural PCM audio bounds, WCAG contrast for **OBSIDIAN** (`>= 12:1`) and **WARM EDITORIAL IVORY** (`>= 11:1`), distinct 4-lab accents, and zero English leakage in Persian `NexusFormat`.

---

## 3. Build Signed Release APK

1. Run the release assembly task with R8 code shrinking and resource shrinking enabled:
   ```bash
   ./gradlew :app:assembleRelease --no-daemon
   ```
2. Locate the output APK at:
   `app/build/outputs/apk/release/app-release.apk`

---

## 4. Verify Sovereign Air-Gap Manifest

Inspect the compiled release APK with `aapt` to confirm zero network permissions:

```bash
$ANDROID_HOME/build-tools/35.0.0/aapt dump permissions app/build/outputs/apk/release/app-release.apk
```

> **WARNING:** The command output must contain `0` occurrences of `android.permission.INTERNET` or `android.permission.ACCESS_NETWORK_STATE`. The CI pipeline fails automatically if any network permission is present.
