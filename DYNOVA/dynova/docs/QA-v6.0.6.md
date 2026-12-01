# DYNOVA 6.0.6 — QA and release notes

## Scope

- Unplug now updates the existing battery activity with a short disconnected pulse, instead of replacing the independent connectivity/volume event. The battery activity keeps its stable key; a concurrent volume HUD remains in its previous priority slot. Both alerts still expire normally. This addresses the reproduced shared-flow replacement case, not every possible OEM ordering issue.
- Background short taps cycle **medium → large → small → medium**. Small is a condensed activity glyph/status; medium is the normal compact display with its detailed status; large is the existing expanded activity card with available actions. Each new primary activity starts at medium. An incoming call may open large automatically for access to call actions. Tapping empty card space cycles sizes; actual controls, sliders and reply input retain their own behavior. An outside touch or swipe-up closes the expanded card to medium. With always-compact or an app's compact-only rule, large is intentionally unavailable.
- The previous configurable short-tap shortcut is replaced by size cycling. Long press and swipe mappings remain configurable. Drag calibration also accepts a short tap for cycling.
- Small mode reduces continuous ambient effects; expanded non-music activity cards get a subtle activity-coloured aurora governed by the existing edge-glow control. Music keeps its separate aurora setting. Battery saver and screen-off limits continue to apply.
- No changes to the stable-width POCO W1 geometry, fixed visual anchor, narrow touch proxy, or call and notification PendingIntent dispatch.

## Automated checks

- `testDebugUnitTest lintDebug :app:lintVitalRelease :app:assembleRelease --no-daemon --max-workers=1` — see `/home/user/v606-final-validation.log` for the final result.
- Regression tests exercise a real battery-monitor unplug transition while a volume event is active, verifying that both keys/priority slots remain the same; all test scenarios through the size cycle; incoming-call collapse and compact-only behavior.
- Compose motion tests compare small, medium and large bounds and center alignment, alongside existing morph tests. They run on Robolectric API 34 and API 31 profiles in English and Persian as applicable; these are simulations, not a physical-device certification.

## On-device follow-up

No ADB device was attached during this build. On POCO X3 Pro / Android 12, test charging and unplugging while adjusting volume, size cycling in both languages, incoming cellular and VoIP call actions, SMS notifications, drag calibration, inline reply, notification shade and Quick Settings. OEM overlays, physical cutouts, animation and originating-app actions cannot be fully verified without the device. Incoming call actions exist only when the source application supplies a usable action; notification access, permissions, privacy and app filters still apply.
