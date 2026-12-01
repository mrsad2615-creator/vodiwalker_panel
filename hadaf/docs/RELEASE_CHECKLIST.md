# Release checklist

## What already exists in the repository

- `app/build.gradle.kts` with a release build type, R8 with the rules in `app/proguard-rules.pro`,
  `isMinifyEnabled`, `isShrinkResources`, and a signing config that reads `keystore.properties`.
- `keystore.properties` is listed in `.gitignore`. It is **not** in the repository, and no script here
  creates one.
- `resourceConfigurations += listOf("en", "fa")` so the APK carries only the two languages.
- `allowBackup=false`, and `data_extraction_rules.xml` excludes everything, so Android's own cloud
  backup cannot copy the database.
- Version code and name come from `Version.kt` constants mirrored in `BuildInfo.kt`.

## Steps on a machine with the toolchain

1. `cd hadaf`
2. `./gradlew :app:testDebugUnitTest` — record the real result in `docs/TEST_RESULTS.md`.
3. `./gradlew :app:lintDebug` — resolve any error; lint is configured with `abortOnError = true`.
4. `./gradlew :app:assembleDebug`, install on a device, and complete four sessions, one per laboratory.
5. Verify: rotation mid-session, background and return, pause and resume, a wrong backup passphrase, a
   successful export and restore.
6. Check the exported Room schema exists in `app/schemas` and is committed.
7. Create a keystore **outside this repository**, for example:

   ```bash
   keytool -genkeypair -v -keystore ~/hadaf-release.jks \
     -alias hadaf -keyalg RSA -keysize 4096 -validity 10000
   ```

8. Create `hadaf/keystore.properties` with `storeFile`, `storePassword`, `keyAlias`, `keyPassword`.
   Never commit it, never paste it into a chat, never put it in a document.
9. `./gradlew :app:assembleRelease`
10. `apksigner verify --verbose app/build/outputs/apk/release/app-release.apk`
11. Install the release APK, repeat step 4, and confirm the backup file from the debug build restores
    into the release build (same schema version).

## The one step this environment cannot perform

**Signing.** There is no keystore and none can be created here without inventing credentials, which is
forbidden. Everything around signing is prepared: the build type, the R8 rules, the property file
contract, and the ignore entry.

## Do not

- Do not ship with `allowBackup=true`.
- Do not add `INTERNET` for a crash reporter, an update check, or an "improve the app" metric.
- Do not add a destructive migration fallback to make a first build pass.
- Do not loosen a unit test to make it green.
