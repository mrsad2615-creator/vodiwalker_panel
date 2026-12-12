# DYNOVA 6.0.9 — design and verification notes

## Confirmed design decisions
- Settings are scoped to an activity category AND a size (small / medium / large). An override independently controls accent, light enable, light effect, intensity, decorative motion, opening and closing motion. A size with no override inherits the v6.0.8 activity profile or global defaults. Older profiles remain intact during migration; the new nested data is saved in DataStore and included in export/import.
- Music, call, notification, battery/charging, timer, headphones/connectivity, volume, focus/DND, ringer and flashlight have their own profiles. Message and OTP share the notification category; on/off states share their respective activity category. Reset removes only the selected size override, returning it to the inherited activity setting.
- A new activity starts in the small pill; incoming calls follow the existing optional automatic-large-call preference. Taps cycle small → medium → large → small. The medium state is a compact information summary; actionable controls belong in the large state. Stable overlay positioning and cutout safety are retained.
- Opening and closing can independently use Soft, Fluid or Expressive physics. Defaults are restrained. Exit uses the source size's current closing preference; resizing is interruptible. Decorative motion honours system animation disable, app battery saver and per-size motion off. Running timers continue updating.
- Main navigation is now Home / Activities / Settings, with a task-oriented home, direct three-size demonstration, an activity/size studio and a settings hub. Existing detailed pages are preserved through the hub, rather than deleting existing controls. Advanced activity tools remain available behind a disclosure button. Detailed legacy pages have not been individually redesigned from scratch.
- Preview scenarios are simulations and real activities may take priority. Flashlight preview does not turn on the flashlight. User-supplied per-size colour/light preferences apply to the island; no artificial camera circle is added.

## Platform limitations
- Existing 6.0.8 call fallback remains subject to optional Android permissions and OEM/phone restrictions. A source-app supplied safe decline action is preferred; where unavailable, use the phone screen. No dialer change or call-log access.
- This project runs as Android overlay, not Apple's Dynamic Island; device cutouts, OS permissions and manufacturer battery management differ.
- Verify on a real phone, particularly POCO/MIUI/HyperOS: all three sizes and gestures, fast interrupted transitions, disabled system animations, incoming calls, notification content, and narrow touch regions. Automated Robolectric tests do not establish real device/OEM behaviour.

## Design references
- Apple, Design dynamic Live Activities: https://developer.apple.com/videos/play/wwdc2023/10194/ — compact essential content, concentric shape, coherent identity across sizes.
- Material 3 motion physics: https://m3.material.io/styles/motion/overview/how-it-works — physically meaningful springs, responsive interruption and variants.
- Material transitions: https://m3.material.io/styles/motion/transitions/applying-transitions — restrained frequent transitions and reduced-motion accommodation.
- Android accessibility: https://developer.android.com/guide/topics/ui/accessibility/apps — usable control sizes, semantics and practical accessibility.

## Automated validation
- `testDebugUnitTest lintDebug :app:lintVitalRelease :app:assembleRelease --no-daemon --max-workers=1`: BUILD SUCCESSFUL.
- 83 unit and Robolectric tests, zero failures/errors/skips, including independent per-size settings and UI, export and disk reload, all scenario sizes, incoming-call exception and stable centered motion on Android 12 and 14 emulation.
- Release APK was zip-aligned and signed; v1/v2/v3 signatures verify with the same signing certificate as 6.0.8. ADB reported no attached physical device.
