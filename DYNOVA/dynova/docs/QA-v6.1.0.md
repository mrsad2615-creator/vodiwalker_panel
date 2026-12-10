# DYNOVA 6.1.0 — alignment and motion QA

## What changed
- On Xiaomi/POCO/Redmi Android 12 and 12L, the W1 status-bar accessibility overlay retains the fixed-width visual window and compact input proxy from 6.0.9. A single bounded measurement compares the requested top against the actual screen location of the visual window. A correction is applied to both visual and proxy windows, then checked once; it is rolled back when it does not improve the observed error. It is not continuously recalculated during animation. Configuration/metric changes invalidate the measurement. W2, landscape and below-status-bar placement do not apply this correction.
- The calculated camera anchor uses the height of the actually drawn compact pill, not an enlarged window's height. There is no artificial camera circle. All three sizes share the same window anchor. The platform's cutout bounding rectangle is not necessarily the precise outline or centre of the physical lens.
- W1 manual Y offset can now request a negative window coordinate within the existing -32 dp control; W2 remains below the status bar. Camera adjustment controls are also available on the Permissions page. OEMs may clamp the window or report a conservative rectangular cutout, so manual adjustment can still be necessary or constrained.
- More expressive spring settings and arrival motion; same stored per-activity/per-size profiles and reduced-motion/battery-saver handling. Enabled perimeter light can be visible for compact activities too, which can increase GPU/battery use while the screen is on; disable per activity/size or use battery saver if desired. Explicit accent presets use a single clean hue instead of mixed triads; adaptive music artwork colors remain optional. Selected shared icons are simplified, and semantic signal tokens have cleaner saturated hues.
- Existing activity/size settings are not reset. Small remains the default except incoming calls, and default dialer behavior is unchanged.

## Scope and limitations
This is not a full bespoke redesign of every specialist screen; shared icons/colors and the alignment controls were updated. There was no connected physical device during development. Robolectric/math tests do not prove MIUI placement, visual animation quality, real touch routing, phone calls, or OEM permissions. The automatic correction cannot infer the physical lens's precise centre if the OS reports an inaccurate cutout, and cannot override an OEM that clamps the window. Verify on the actual POCO X3 Pro.

## Device test
1. Install over the previous signed build; confirm accessibility service is connected, the island is enabled, and status-bar placement is selected. Check that existing profiles remain intact.
2. Trigger several activities; view small, medium and large. Confirm the actual physical camera is inside the black island and the anchor does not jump during transitions. If needed, Permissions > camera alignment > Up/Down (1 dp), then reset if necessary. Note the setting value and whether it has any visible effect.
3. Test notification shade swipes and taps on either side of the compact and medium island, plus island tap/long press, expanded controls, screen off/on, orientation, and service restart. Check for clipped content and for the input proxy lining up with the island.
4. Check incoming cellular call without changing default dialer; test any reply/decline actions only when safe. Verify volume, media, battery, timer and notifications.
5. Compare open/close styles and accent options for each activity/size. Check animations disabled by the system and battery saver; check performance/battery on device.

## Design and implementation references
- Android display cutout guidance: https://developer.android.com/develop/ui/views/layout/display-cutout
- Android edge-to-edge/insets: https://developer.android.com/develop/ui/views/layout/edge-to-edge
- AOSP cutouts and device resource geometry: https://source.android.com/docs/core/display/display-cutouts
- Material motion: https://m3.material.io/styles/motion/overview/how-it-works
- Material icons: https://m3.material.io/styles/icons/applying-icons
- Compose motion duration scale: https://developer.android.com/reference/kotlin/androidx/compose/ui/MotionDurationScale
