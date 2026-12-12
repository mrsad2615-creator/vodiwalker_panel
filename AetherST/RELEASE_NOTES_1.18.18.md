# AetherST 1.18.18 — Android preview

Version code: 55

## Changes

- Added local-only connection-quality diagnostics for connection lifecycle events, preconnect searches, live candidate comparisons, path selection, handoff, and fallback decisions.
- Added aggregate RTT/throughput summaries using non-identifying route-family labels; destination, edge identity, proxy URLs, credentials, and request contents are not recorded.
- Added tests for diagnostic formatting, redaction, route-family handling, aggregate statistics, and decision reason codes.
- Kept route-switching policy unchanged in this diagnostics increment; RTT trends remain compare-only and do not directly trigger a switch.

## Verification

This preview is published only after the Android debug build, Roborazzi screenshots, unit/Robolectric tests, and code/design quality gate pass. Clean-emulator/device installation is not part of that release gate.

This is a debug-signed preview APK, not a Play Store release.
