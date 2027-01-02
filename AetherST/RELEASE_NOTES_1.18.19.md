# AetherST 1.18.19 — Android preview

Version code: 56

## Changes

- Serialize the final pre-warm core start against connect/stop invalidation so a cancelled warm bind check cannot start a second core after the session claims its ports.
- During teardown and stale warm-core replacement, track runner ownership and verify the SOCKS and HTTP core/mux listener ports are bindable before reusing them.
- Ignore duplicate connect requests until the in-flight startup or teardown has fully returned.
- Preserve the explicitly selected Psiphon chain's fail-closed behavior; no direct-core fallback is introduced when its routing mux cannot start.
- Add lifecycle-race and paired SOCKS/HTTP port-release regression tests.

## Verification

This preview should be published only after the Android build, unit/Robolectric tests, screenshots, and quality checks pass. CI build success does not prove connectivity on the user's device; device validation remains separate.

This is a debug-signed preview APK, not a Play Store release.
