# DYNOVA v6.0.5 — Call, SMS & Compact Touch Reliability

- **Package**: `com.dynova.island`
- **Version**: `6.0.5` (`versionCode = 605`)
- **SDK**: `minSdk = 29` (Android 10) · `targetSdk = 35` (Android 15) · `compileSdk = 35`
- **Architecture**: 13-Module Clean Architecture (Kotlin 2.0.21 + Jetpack Compose + Coroutines/StateFlow + DataStore + Android 13+ AGSL `RuntimeShader`)
- **Languages**: Full Bilingual Persian (`fa`, RTL, bundled `Estedad` font) & English (`en`, LTR, bundled `Sora` & `Space Grotesk` tabular numerals)
- **Privacy**: **100% Offline & Zero-Mic** — `INTERNET` and `ACCESS_NETWORK_STATE` explicitly stripped (`tools:node="remove"`), zero `RECORD_AUDIO`, zero analytics, zero screen-content reading (`canRetrieveWindowContent="false"`, `accessibilityEventTypes=""`).

---

## What's new in v6.0.5

- The accessibility-overlay engine keeps the existing fixed visual-window width, but when compact it uses a smaller input-only overlay and forwards touches into the visual view. The visual overlay becomes non-touchable in this state. This frees more space on the sides of the status bar; split mode, unusual sizing, expansion, a failed input window or OEM behavior can still cause interference. Android 12 explicitly treats accessibility overlay windows as trusted for passing through touches: https://developer.android.com/about/versions/12/behavior-changes-all#untrusted-touch-events . The standard application-overlay engine does not use this two-window mechanism.
- Incoming call controls only appear when the originating notification supplies an actual matching action. Opening a call UI is not considered answering, and dispatching an action is not proof that the call changed state: the app waits for the originating call app's notification update. If an action is unavailable, the open-call button is available when the source app supplies an intent; otherwise use the system call screen. Some SIM and VoIP apps do not expose controllable actions. No new phone permissions or default-dialer role are requested.
- Notification parsing falls back from blank fields, real fresh messages/calls take precedence over active demos, and the Notifications page distinguishes an enabled listener from a connected listener. SMS display remains subject to notification access, settings, filtering, privacy, and the messaging app/OS delivering a notification.
- New API-31 Robolectric tests exercise notification listener ingestion through SMS arbitration, Android CallStyle action delivery, fallback safety, compact touch geometry and forwarded event coordinates. They cannot verify real call behavior or SystemUI touch dispatch on MIUI.

## What's new in v6.0.4

- The accessibility overlay uses an explicit no-fit-insets policy on API 30+, matching the display-relative position calculations and reducing a potential double status-bar offset. Device/OEM placement is not guaranteed. The Android application overlay remains a fallback below the status bar; Android restricts its layer relative to system windows.
- The permissions page distinguishes the system enabled toggle, the live service connection, the selected fallback and the actually attached window. A user-invoked placement button chooses the automatic engine, enables cover placement and cutout detection, and resets vertical offset. It does not grant access or force MIUI to reconnect a service. Optional permissions and troubleshooting are collapsed until requested.
- Added two light-show styles, Velvet Glow and Twin Comets, rendered using the Skia path for consistent behavior across Android versions; these effects are synthetic animations rather than sound/beat analysis. Android 12 motion-width compatibility from 6.0.3 remains in place.
- Test coverage includes API 31 insets, enabled-versus-connected states, engine selection, the placement action and native-Skia render checks. No POCO X3 Pro is connected, so actual MIUI rendering, service recovery and touch behavior must be validated on device.
- Android reference: https://developer.android.com/reference/android/view/WindowManager.LayoutParams

## What's new in v6.0.3

- On Xiaomi/POCO/Redmi devices running Android 12 (API 31/32), the overlay window keeps the same horizontal width and center from compact through expanded and back, avoiding horizontal `WindowManager` relayout as a possible cause of the MIUI jump. Its height still follows the open/compact state. On these devices the transparent touch region is wider when compact; select the safe W2 engine below the status bar if touch interference occurs. Other devices retain the existing geometry.
- Home includes a bilingual quick-access grid for Music, Alerts, Appearance, Activities, Settings and Permissions. The Permissions screen explains the Android 12 compatibility tradeoff on matching devices.
- API-31 native-Skia/Compose and pure geometry tests exercise both languages and fixed-width invariants; they cannot model MIUI's actual compositor or replace a physical-device test.

## What's new in v6.0.2

- The primary island and secondary droplet are independently positioned. The primary shell remains centered during split, expansion and collapse, including across the delayed WindowManager resize. Frame-by-frame Compose tests exercise both Persian RTL and English LTR.
- Expanded split-window geometry reserves symmetric room for the secondary droplet; physical devices and narrow OEM-specific displays still require validation.
- Navigation and playback vector strokes are more legible; previous/next controls use distinctive filled glyphs. Bundled Estedad and Sora remain the Persian and English text faces; three static Space Grotesk weights provide tabular Latin numerals without relying on device-specific variable-font behavior.

## What's new in v6.0.1

- Preserve the same horizontal anchor while compact, expanded and during the collapse window latch; delay the split droplet until the panel is nearly compact to avoid sudden relayout.
- Route notifications with text from applications and Android system packages, including ongoing notifications and group summaries. Media and calls use their dedicated engines. Fresh notifications can surface over boosted music; recently posted events are considered on listener reconnect.
- The Notifications screen provides an explicit "Enable notifications for all apps" action that clears app exclusions and mute rules and disables Focus. Android notification access and a working overlay remain required; visibility is subject to OS/OEM behavior, user privacy settings and notification content.
- Improve album colors by lifting dark chromatic covers while limiting saturation and selecting a more harmonious accent triad.

## What's new in v6.0.0

- Idle auto-hide is on by default. Expanded cards auto-collapse after 8 seconds by default (5, 8, 12 seconds, or off); reply, slider drag and incoming call interactions hold the panel open.
- Paused media sleeps after 45 seconds by default (15, 45, 120 seconds, or never), with an explicit dismiss control. The optional volume HUD is off by default and does not interrupt an expanded media card.
- Expanded Pro Music Studio adds a live media-volume slider, system audio-output picker, quick seeking, classified MediaSession custom actions, and an elapsed/remaining-time display. Actual control availability depends on the active player and Android device.
- Notification panels favor system-provided RemoteInput reply choices, retain a held notification while expanded, and filter silent/system service notifications. These behaviors depend on notification-listener access and the originating app.
- The island uses an interruptible morph, a fixed expanded window, draw-phase animations and cached shader resources. Album art is bounded to 384 px for the overlay cache.
- Fresh v6 settings use versioned DataStore keys for the changed defaults; existing settings saved under older keys for those options are not migrated automatically.

## Previous v5.0.0 upgrades

Historical descriptions below may use promotional terminology; the lighting and visualizers are simulated and are not audio-frequency analysis.

1. **Concert-Grade Music Island, 3-Color Album Triad & Perimeter Edge Light-Show (`:designsystem`, `:media`, `:core`, `:overlay`)**
   - **18-Bin HSV Tri-Color Album Extraction** (`ArtworkMemoryCache.extractAlbumTriad`): extracts a harmonized `primary`, `secondary`, and `tertiary` color triad directly from every track's `MediaMetadata` album cover, with synthetic artistic chord harmonies when secondary buckets are sparse.
   - **4 Perimeter Edge Light-Show Modes** (`EdgeLightShowMode`): `AURORA_FLOW` (travelling multi-color perimeter aura), `BEAT_PULSE` (rhythmic simulated corner glow), `PRISM_CHASE` (dual opposing prismatic comets), and `OFF` — powered by GPU AGSL `AURORA_EDGE_LIGHTSHOW_AGSL` on Android 13+ with a seamless Skia `SweepGradient` fallback on Android 10–12, strictly confined inside the capsule so the punch-hole core stays `#000000` and exterior alpha stays `0`.
   - **5 Zero-Mic Studio Visualizers** (`MusicVisualizerStyle`): `HARMONIC_BARS` (simulated bars with floating luminous peak pearls), `SILK_WAVE` (dual ribbon cubic Bézier sine waves), `ORBIT_PULSE` (concentric glowing radar halo), `MATRIX_DOTS` (crisp retro-futuristic LED dot matrix), and `VINYL_GROOVE` (micro-grooved rotating LP with anisotropic studio light sheen & album label) — zero `RECORD_AUDIO` permission required.
   - **Apple-Music-Inspired Aurora Mesh Backdrop** (`AuroraMeshBackdrop`), **Liquid Scrub Bar** (`LiquidScrubBar`) with glowing pearl thumb + haptic scrub feedback + live elapsed/remaining timestamps, **Like / Favorite (`MediaSession` custom actions)** or `\u200E-10s` / `\u200E+10s` quick skip chips, and **1-Tap System Audio Output Switcher** (cascading Android 11–15 SystemUI output dialog → `ACTION_MEDIA_OUTPUT` → Bluetooth panel → Sound settings).

2. **Hyper-Fluid Notification Arrival & Suction Collapse Choreography, Smart Replies & Stacked Pager (`:domain`, `:notifications`, `:overlay`)**
   - **3 Arrival Styles** (`NotificationArrivalStyle`): `AURORA_RIPPLE` (luminous perimeter wave + elastic breath + double-pulse haptic), `SILK_BLOOM` (velvet breath expansion), and `MINIMAL_GLIDE` (ultra-clean fade).
   - **Suction Collapse Implosion**: horizontal swipe-to-dismiss and auto-timeout pull cards organically back into the selfie-camera singularity (`scaleX` / `scaleY` spring implosion + delicate close tick) instead of popping abruptly.
   - **Rubber-Band Gesture Physics + Vertical Pull-Down to Expand**: hyperbolic tangent drag stretch (`tanh`) horizontally, finger-down pull to blossom open, swipe-up to tuck closed.
   - **1-Tap Bilingual Smart Reply Chips** (`باشه 👍`, `مرسی 🙏`, `الان میام`, `تماس می‌گیرم` / `OK 👍`, `Thanks 🙏`, `On my way`, `Call you soon`) plus native `RemoteInput.choices` right above direct inline reply.
   - **Multi-Notification Stack Badge & Pager** (`1/N ›`) + **Auto-Expand Preview** toggle + configurable **3–12s Display Duration** slider.

3. **Live Volume HUD, Focus / DND HUD, Pocket Command Hub & 25m Pomodoro (`:battery`, `:overlay`, `:presentation`)**
   - **Live Media Volume HUD**: intercepts `android.media.VOLUME_CHANGED_ACTION` (opt-in toggle, off by default in v6) to display a hyper-smooth compact volume capsule with cyan headphones/speaker icon, gradient volume bar, and tabular `%`, prioritized as a brief instant HUD (`score = 130`) that pops cleanly over music and snaps right back.
   - **Live Focus / Do Not Disturb HUD**: reacts to `NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED` with Priority / Alarms / Total Silence / Off states.
   - **Pocket Command Hub** (long-press or expand idle capsule): 4 circular liquid-glass action buttons (Flashlight, Ringer cycle, Audio Output Switcher, Quick 5m Timer), 1-tap **Last OTP Code Rescue Banner** (holds most recent OTP in memory for 10 minutes), and instant **1m / 5m / 25m Pomodoro / Stopwatch** micro-dock, plus radial countdown ring around compact timers.

4. **8-Act Interactive Cinema Showcase & 100% Offline JSON Preset Backup/Restore (`:settings`, `:overlay`, `:presentation`)**
   - Tap **Live Show / دموی زنده** on the Dashboard to watch DYNOVA automatically choreograph Music Concert → Expanded Vinyl + Aurora → Incoming Persian Message → Expanded Smart Replies → Incoming Call → Live Volume HUD → Radial Focus Timer → Pocket Command Hub.
   - Export all 40+ visual, light-show, visualizer, choreography, gesture, and geometry customizations to a compact offline JSON preset (clipboard) and restore in one tap.

---

## Build & Verify

```bash
# JDK 17 and Android SDK 35 required; set local.properties or ANDROID_HOME.
./gradlew :testing:testDebugUnitTest
./gradlew lintDebug :app:lintVitalRelease :app:assembleRelease
```

Release signing requires the original signing key and credentials. The source archive intentionally excludes the signing keystore; its release fallback uses the debug key if no release keystore is present, so it cannot update the separately signed release APK without the original key.
