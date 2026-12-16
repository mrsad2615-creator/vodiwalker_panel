# Offline architecture and verification

## Implemented safeguards

- App data lives in local IndexedDB through Dexie.
- Fonts, icons, audio and images are packaged with the app.
- The Android manifest removes `INTERNET` and `ACCESS_NETWORK_STATE` permissions from the merged manifest.
- No AI transport module or AI SDK is present in the application source. Deterministic assistant logic reads local records.
- A source scan of `src` found no `fetch`, `XMLHttpRequest` or `WebSocket` calls outside tests. This does not inspect transitive native plugin code or Android merged dependencies; it is not proof of total network inactivity.
- Legacy AI endpoint and key settings are removed by Dexie v7 and omitted by the backup preference allowlist.
- The PWA service worker precaches local build assets. Android does not use the web service worker as its APK update mechanism.
- Automated offline tests run core navigation and local command handling with `fetch` unavailable.

## Intentional external links

Some lesson citations and sound-license references are ordinary links. Opening a citation requires a network connection. Core app functions do not require those links.

## Not yet verified

- The merged Android manifest was not built in this workspace because Java and Android SDK are absent.
- Airplane Mode installation and launch were not tested on a physical device or emulator.
- Android notification, widget and background-audio behavior were not tested on-device.
- Browser offline installation and cold-start after cache eviction were not tested.

Use status **NOT TESTED** for those claims until a device-level test is performed. The app must not claim absolute offline acceptance yet.
