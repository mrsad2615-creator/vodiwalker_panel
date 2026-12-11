# DYNOVA 6.2.0 — Noir Glass and overlay compositing

## Design scope
NOIR_GLASS is an additional selectable theme. On new installs it is the default; an existing persisted theme choice is retained, and the dashboard offers an Apply Noir Glass action. It also appears with the three existing themes under Settings > Appearance. Changing the theme changes only `themeMode`, not independent activity/size profiles, accessibility permissions, call settings, positioning, gesture settings, battery saver or animation controls.

The theme uses neutral dark tonal surfaces, a more restrained Fresnel highlight, squircle icon containers, flatter selected navigation, a common page-header divider, and a quieter ambient wash on the island. These shared components and tokens affect the app's screens; this is a visual system refresh rather than a distinct bespoke layout rewrite of every specialist screen. Previous theme choices remain available. The edge-light, motion, artwork, privacy, and activity settings remain in place.

## Overlay backdrop
The existing notification shell used `glassOpacity` when drawing the shell directly into a translucent window, which can mix whatever is behind it into the visual panel. The shell now draws an opaque black (or opaque light in the light theme) shield beneath the existing surface tint for every theme. The tint and sheen give an impression of glass; there is no claim of genuine blur of other apps/windows. Opacity still controls in-app surface appearance and the notification tint over the shield. Alpha animation may temporarily reveal the backdrop as the island appears/disappears; the opaque-shield guarantee concerns a settled visible panel's interior, not antialiased edges or intentional fade transitions.

No changes were made to camera placement, stable-width handling on Xiaomi Android 12, input-proxy routing, call handling, or the compact/medium/large switching state machine. Continued physical-device testing is necessary, particularly for MIUI compositor behavior and animated/interactive states.

## Validation approach
- Native Robolectric test compares settled expanded notification pixels over two distinctly coloured fake backgrounds across themes and opacity values, using software rendering. It also checks selected token contrast. Not a guarantee of GPU/OEM behavior.
- Existing unit and regression tests, debug lint, release vital lint and signed release build remain required.
- Physical POCO X3 Pro Android 12 was not connected. Test overlay over bright and moving notifications, screenshots/video, light/dark apps and lock screen; test permissions, gestures, keyboard, touch outside, incoming calls, sizing, animations, battery saver, large fonts, and accessibility on device.
- This does not certify every text/control against accessibility standards or every UI screen at all device sizes. Conduct TalkBack, contrast and font-scale testing on device.

## References
- Material 3 colour roles and contrast: https://m3.material.io/styles/color/system/overview
- Android accessibility guidance: https://developer.android.com/guide/topics/ui/accessibility/apps
- Apple material legibility and selective glass use: https://developer.apple.com/design/human-interface-guidelines/materials.md
- Motion and reduced motion: https://m3.material.io/styles/motion/overview/how-it-works
- Android display cutouts: https://developer.android.com/develop/ui/views/layout/display-cutout
