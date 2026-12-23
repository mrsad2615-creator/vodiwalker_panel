# SUKOON — CI Results (delivered build)

Run: `Build SUKOON Android APK` · run id `51211594267` · branch
`arena/8bed6d6a-vodiwalker-panel` · commit `6160abb`

| Step | Result |
|---|---|
| Checkout / Java 21 / Android SDK 35 / signing identity | ✅ |
| `./gradlew :app:testDebugUnitTest` (full app compile + domain suite under JUnit) | ✅ |
| `./gradlew :app:assembleRelease` (signed release) | ✅ |
| Artifact upload (`SUKOON-1.0.0-b3-6160abb`) | ✅ |
| APK committed to `sukoon-app/dist/SUKOON-v1.0.0.apk` | ✅ |

Duration: 4m 07s. Total CI cycles to green: 3 (two Kotlin import errors were
caught by the annotation-based error channel and fixed).

Delivered APK verification (structural):
- binary `AndroidManifest.xml`, `resources.arsc`, 2 × `classes.dex`
- 5 bundled OFL fonts (Amiri ×2, Vazirmatn, Cormorant Garamond, Cinzel)
- APK Signature Scheme **v2/v3 block present** (signed with `signing/sukoon-release.jks`)
- key classes verified in dex: `MainActivity`, `CounterEngine`, `BeadRenderer`
- size: **7.98 MB**

Earlier runs: `51209995267` (failed: wrong `CounterConfig` import), `51211036390`
(failed: same + `BoxScope` import) — both defects fixed in commits `1b1d435`/`6160abb`.
