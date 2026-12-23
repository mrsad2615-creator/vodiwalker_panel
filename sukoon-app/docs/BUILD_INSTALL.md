# SUKOON — Build & Install

## Requirements

- **Install the APK (no build needed):** any Android 7.0+ (API 24) device.
- **Build from source:** JDK 17+ (21 recommended), Android SDK with
  `platforms;android-35` and `build-tools;35.0.0`. Gradle 8.10.2 is fetched by
  the wrapper automatically.

## Build

```bash
cd sukoon-app
chmod +x gradlew
./gradlew :app:assembleRelease      # signed release APK
./gradlew :app:testDebugUnitTest    # domain + persistence unit tests
./gradlew :app:assembleDebug        # debug variant (applicationId .debug)
```

Output: `app/build/outputs/apk/release/app-release.apk`

## Install

```bash
adb install -r app/build/outputs/apk/release/app-release.apk
```

or copy the APK to the device and open it (allow "install unknown apps" for
your file manager). The release APK is signed with `signing/sukoon-release.jks`
(passwords in `app/build.gradle.kts`); the same key signs every build so
updates install over previous versions.

## CI build

`.github/workflows/sukoon-apk.yml` builds tests + release APK on every push to
the working branch (and on `workflow_dispatch`). Download the APK from the run's
artifacts. The delivered copy lives at `sukoon-app/dist/SUKOON-v1.0.0.apk`.

## Local domain tests (no Android SDK required)

```bash
./tools/run-local-tests.sh
```

Needs `kotlinc` + `java` on PATH. This runs the exact suite that CI runs under
JUnit.

## Offline guarantee

The manifest declares **no INTERNET permission**. Airplane mode is a supported
and expected way to run SUKOON.
