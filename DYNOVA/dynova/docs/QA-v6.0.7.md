# DYNOVA 6.0.7 — Medium card and motion QA

## Design

The previous v6.0.6 'medium' was still a one-line compact pill. The user asked to treat that pill as the small size and to make medium a non-obtrusive summary card, approximately half the height of large, with animations but without controls. The new medium is a dedicated ~104 dp shell in a 112 dp canvas, with a bounded width, activity icon/artwork, two glanceable lines, moving artwork/visualizer or activity-coloured ambient lighting and a secondary activity badge when applicable. The large panel has at least twice the medium shell height subject to screen bounds. The medium starts by default for an active activity, while incoming calls can still automatically open large. Cycle: medium → large → small → medium; actual buttons and reply remain in large.

Medium respects the existing edge-glow and light-show switches, screen interactivity, battery saver and Android animator-off setting. Essential live timer and call information still updates while decorative motion is disabled. The screen-centered physical camera region remains black; small, medium and large morph around a fixed center anchor. W1 retains a fixed visual window on POCO Android 12 with a bounded touch proxy sized to the medium rather than the stable-width transparent canvas. W2 medium uses a bounded canvas. Always-compact and per-app compact-only rules override medium/large for safety.

## Reference guidance

- Apple WWDC 2023 — Design dynamic Live Activities: https://developer.apple.com/videos/play/wwdc2023/10194/ (glanceable information, tight fit, relative position coherence, use motion purposefully; iOS behavior is an inspiration, not an Android system API).
- Material Design transitions: https://m3.material.io/styles/motion/transitions/applying-transitions (stable layouts, purposeful transitions and reduced-motion support).
- Android touch-through guidance: https://developer.android.com/about/versions/12/behavior-changes-all#untrusted-touch-events (accessibility windows are trusted; real OEM behavior must still be checked).

## Validation

Full command and final result: `/home/user/v607-final-validation.log`.
Regression coverage includes all activity scenarios and size cycling, medium geometry with W1/W2 and POCO stable width, pixel-based comparison of animated medium frames, API 31/API 34 centered morph bounds, black camera pixels, existing charging/volume and touch tests. Robolectric emulates Android behavior and is not a substitute for a physical phone.

No connected device was available for testing. On POCO X3 Pro/Android 12, validate visible lighting (turn off battery saver / enable edge glow and light show), three-size cycling, split activity order, status-bar/Quick Settings gestures, incoming cellular and VoIP calls, notifications, inline reply and long-running timer updates. Some notification/call functionality still depends on Android permissions, OS policies and the source app's supplied actions.
