# HADAF debug APK

`hadaf-debug.apk` is the unsigned debug build produced by the `HADAF APK` workflow on GitHub Actions.
It is refreshed on every push that touches `hadaf/**`.

| | |
| --- | --- |
| Size | 19 061 144 bytes |
| SHA-256 | see `SHA256SUMS.txt` in this folder |
| Application id | `ir.hadaf.debug` |
| Minimum Android | 8.0 (API 26) |
| Target Android | 15 (API 35) |

## Download

Direct, no account needed:

```
https://github.com/mrsad2615-creator/vodiwalker_panel/raw/arena/f487a5f0-vodiwalker-panel/apk/hadaf-debug.apk
```

Content delivery mirror:

```
https://raw.githubusercontent.com/mrsad2615-creator/vodiwalker_panel/arena/f487a5f0-vodiwalker-panel/apk/hadaf-debug.apk
```

Verify the download before installing:

```bash
sha256sum hadaf-debug.apk
# compare with SHA256SUMS.txt
```

## Installation

1. Copy the file to the device, or open the link in the device browser.
2. Allow installation from this source when Android asks.
3. Install. The app appears as "HADAF — هدف".

## What this build is not

It is a debug build: not signed for release, not a distribution artifact, and carries the
`.debug` application id, so it installs alongside a release build rather than replacing it.
