# DYNOVA 6.0.8 — implementation and validation notes

## Visual design
- Removed the artificial circular camera cover added in 6.0.7. Actual device cutout insets continue to reserve space for content; no simulated lens is painted over the card.
- The compact content was compared against 6.0.5: it is the same except for the post-6.0.5 charger-disconnected wording needed by the 6.0.6 stability fix. Existing centered-window and touch-proxy changes remain intact.
- Medium/expanded notification cards use a subtle smoked, translucent dark fill in dark themes. This is a glass-like appearance, not cross-window background blur. Medium and expanded notification badges use the source application's icon when available. Only notification metadata actually shared by Android/the source app is shown.
- Activity profiles independently control accent, decorative motion, light enabled, medium light style, and intensity. Profiles are stored in DataStore and included in preset backup/restore. Related event states intentionally share a category (e.g. DND on/off; messages and OTP). The master lighting and OS reduced-motion/battery-saving settings still apply. Live time counters remain live when decorative animation is disabled.

## Cellular calls and privacy
- The system default dialer is never changed. Optional READ_PHONE_STATE is used to detect ringing and ANSWER_PHONE_CALLS to request answering via the platform. Neither caller number nor call history is requested by the fallback. Android may restrict or change these APIs; permission and actual call state are rechecked before action. Answer dispatch is not treated as proof of call completion.
- When the default phone application publishes call notification action tokens, those tokens are preferred. The fallback never uses `TelecomManager.endCall()`: this may disconnect the wrong foreground call when another call is waiting. If there is no source-provided safe decline action, the island offers to open the phone UI; decline there. The fallback is limited to ringing rather than claiming full call lifecycle control.
- The monitor runs while the app process is alive and refreshes after permissions change. OEM process management, notification listener availability, screen overlays, multi-SIM/call-waiting, device support and foreground call screens can affect behavior. VoIP and source-app private data remain subject to Android and the respective app's exposed APIs.

## Device QA required
No physical device was connected during development. Before assuming compatibility, test on the intended MIUI/HyperOS phone: grant overlay/accessibility and notification listener access, optionally grant both call permissions; verify incoming cellular call when the phone is locked/unlocked and the app is backgrounded, answer, caller notification-provided decline, fallback open-system-UI, active call + call waiting, both SIMs, revoked permissions, process restart and background battery restrictions. Check cutout position, three sizes, animations, touch pass-through and notifications from several apps. Do not infer physical-device success from emulator/Robolectric tests alone.

## References
Android TelecomManager: https://developer.android.com/reference/android/telecom/TelecomManager
Android CallStyle notifications: https://developer.android.com/develop/ui/compose/notifications/call-style
Android call state: https://developer.android.com/reference/android/telephony/TelephonyCallback.CallStateListener
Apple Dynamic Island design: https://developer.apple.com/videos/play/wwdc2023/10194/

## Automated result
- `testDebugUnitTest lintDebug :app:lintVitalRelease :app:assembleRelease --no-daemon --max-workers=1`: BUILD SUCCESSFUL.
- 80 unit/Robolectric tests, zero failures, errors or skipped. Includes profile preset/data-store round trip and a permission-gated ringing fallback with no unsafe decline.
- Release APK alignment and v1/v2/v3 signing verified. No physical ADB device connected.
