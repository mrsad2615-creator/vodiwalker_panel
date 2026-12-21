# DYNOVA 6.1.1 — medium layout

## Scope
The user confirmed that the capsule itself aligned with the camera in 6.1.0, and chose an icon-and-text row immediately below the camera for all medium activities. This change does not adjust the window anchor or the Xiaomi fixed-width/touch-proxy policy. It replaces the medium card's vertically centred, full-height row and excess padding with a top-anchored row at the cutout clearance plus 4 dp, with a 12 dp minimum for the no-cutout case. The card is 96 dp tall instead of 104 dp (and its medium window is 104 dp rather than 112 dp), while the full expanded panel retains its previous minimum height. Non-music, single-activity cards no longer add an ornamental trailing dot. The identity icon, text, second-activity badge, music artwork and waveform remain. Content continues to respect privacy redaction and ellipsize long lines. Small and large layouts, profiles, startup size, gestures and calling behavior are not intentionally changed.

We follow the principle of compact information hierarchy and minimising wasted space from Apple's Live Activities design session, while following Android guidance to keep essential content clear of the display cutout. A single-row layout was explicitly selected by the user, rather than copying Apple's sensor-wrapping region layout.

## Validation
Native Robolectric Compose tests exercise all test scenarios in both Persian and English at a 26 dp simulated clearance and check title/icon positions and content bounds. Additional tests cover zero and maximum reported clearance and larger text. Geometry and window regressions remain in the complete suite. These tests simulate the cutout and do not prove actual alignment, readability, touch or performance on POCO/MIUI, nor do they represent a screenshot of a real device. Existing Android API caps clearance at 34 dp; a device reporting an inaccurately small cutout may still need device-specific review.

## References
- https://developer.apple.com/videos/play/wwdc2023/10194/
- https://developer.android.com/develop/ui/views/layout/display-cutout
- https://developer.android.com/develop/ui/compose/text/configure-layout
