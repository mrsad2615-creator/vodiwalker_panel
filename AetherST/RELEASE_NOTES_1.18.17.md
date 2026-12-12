# AetherST 1.18.17 — Android preview

Version code: 54

## Changes

- Hardened connection recovery around stale core listeners, including preflight checks for the required SOCKS listener and the optional HTTP proxy listener.
- Tightened Psiphon fallback eligibility so fallback respects the selected provider, dual-layer configuration, and last-resort recovery setting.
- Improved connection-path reporting so direct core connectivity is not presented as a confirmed Psiphon chain.
- Unified link-recovery notices across the dashboard, scout card, and system notification, with clearer path-specific messages.
- Strengthened SOCKS mux handoff/retry behavior and added focused policy, listener, notice, and mux tests.

## Verification

GitHub Actions run 48998731003 passed Android debug APK builds, Roborazzi screenshot rendering, the app unit/Robolectric test suite, and the code/design quality gate. The release workflow publishes debug-signed preview APKs for arm64-v8a and universal Android devices; this is not a Play Store release.
