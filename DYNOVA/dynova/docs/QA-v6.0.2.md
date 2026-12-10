# DYNOVA 6.0.2 — motion and typography verification

- Package `com.dynova.island`; version code 602; Android 10+ (API 29); target API 35.
- APK SHA-256: `55354ca1872e637f10ff946d832c0ddc3570bcc047b6330dbf9a56d2d27ee32a`.
- Signing certificate SHA-256 `567af904dd1bec47cd02a9c76fa6c47f20250bed868dfa44ab03c4f23b689e23`, matching previous releases. Signature schemes v1/v2/v3 and zip alignment verified.
- `testDebugUnitTest lintDebug :app:lintVitalRelease :app:assembleRelease` succeeded on JDK 17. `:testing` ran 44 tests without failures or errors; lint may report warnings.
- Prior to the fix, frame-by-frame Compose/Robolectric tests detected 65.5 px RTL and 67.5 px LTR horizontal drift in the split-activity shell. After separating primary-shell placement from the droplet, the same test passes with a 3 px tolerance, including a simulated window width change mid-collapse. Tests also cover single-activity transitions in both languages.
- The compact split, expanded music and Persian dashboard were inspected in native-Skia screenshots. Tests check selected Persian glyphs, tabular digit widths for the three static numeric font weights, and the transport icon grid.
- No physical device was connected to ADB: actual WindowManager, display-cutout, OEM rendering, font behavior and touch hitboxes still require device testing. Tests do not establish that the app is bug-free.
