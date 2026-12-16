# Known issues / unresolved
1. No connected device: overlay visibility on POCO/MIUI is undiagnosed; interaction, clipping, rotations, standby, reliability and battery remain unverified.
2. Timer checkpoint restores after process recreation on the same boot, but no OS-scheduled completion is implemented; reboot recovery pauses at the last checkpoint. Movie deadlines use wall-clock and coordinator; expiry while process absent and clock changes are not proven.
3. History can include sensitive text/OTP and participates in backup by user decision; no dedicated encryption verified. Existing backups may retain older copies.
4. History read/write error is shown with retry and confirmed clear. Corrupted data is preserved on read failure, but automatic repair/export is not provided. As of 6.4.3 the last failed write is retained in memory and retried on request or before the next mutation; it is lost on process death, and a subsequent record can be lost if flushing fails again.
5. Visualizers/light shows and explicitly marked demo mode use synthetic data; audit all production entry points to ensure labels are always clear.
6. Some switches, sliders, segmented controls and chips have 48dp layout/semantics coverage, but TalkBack, font scaling, RTL and full workflows still need real-device assessment.
7. Existing signing fallback credential should be considered exposed; key rotation must preserve update compatibility.
8. App's full feature set, dependencies, licenses, risks and competitors have not been exhaustively audited. Do not claim parity or readiness.

### 6.3.8-alpha.1 iteration
- Timer checkpoint/recovery is implemented with same-boot elapsed clock and reboot pause, but **not** alarm scheduling; no completion alert during a killed process/force-stop or guarantee after reboot. Asynchronous persistence may lose the last interaction on abrupt termination. A corrupt checkpoint is preserved and blocks writes for that engine session; diagnostic only, no timer recovery UI yet. No real-device restart, force-stop, reboot, clock-change, battery/OEM tests.
- Notification history error/explicit clear confirmation added, but export/repair of damaged file is not provided; failed incoming records are not replayed. `allowBackup` and history transfer remain as previously chosen.
- Switch semantics/size improved, yet standalone non-setting-row switches still need label audit; full TalkBack, actual touch, RTL and large-font device tests remain.
- Product-level redesign, complete feature parity, saved multiprofile/automation and all modules' full acceptance remain open. Do not represent this iteration as the completed flagship upgrade.

### 6.3.9-alpha.1 iteration
- Named profiles are based on existing limited preset data, not complete backups and not every possible setting. Corrupted profile storage is preserved but no repair/export tool exists. Actual device restore and backup not tested. Applying presets preserves active movie deadlines, unlike prior behavior that reset legacy movie deadline.
- Scheduled focus is hourly, daily and local-time based; no day-of-week selection or trigger/scene automation. No Android DND control; manual focus and schedule are separate and OR-combined. Coroutine reevaluation may be delayed when app is suspended; new events re-evaluate. No real-world DST, time-zone or sleep test.
- Slider semantics improve accessibility but do not certify accessibility for all controls, UI, locales or devices. Remaining 6.3.8 issues persist.

### 6.4.0-alpha.1 iteration
- New settings transactions trade previous optimistic coalescing for disk-commit acknowledgement. Slider throughput, touch smoothness and low-space failure behavior need device testing. Error shown on Home; settings changes that fail must be retried. The underlying DataStore file is not automatically repaired or reset.
- Titanium priority and multi-activity selections are now independent, retaining previous defaults for migration. Incoming calls override configured ordering; transient alerts may use additional priority boosts. Device experience not yet tested.
- Schedule now accepts days and minute precision but is evaluated by the active process/events; OS suspension, time zone/DST and device reboot timing require hardware verification. It does not alter system DND. The timer still has no OS-scheduled exact completion when the process is absent.
- Full flagship visual redesign, total functionality parity, device/OEM validation and measured performance are not complete. No release readiness or score claimed.

### 6.4.3-alpha.1 work in progress
- Home live identity, scenario selector and timer panel redesigned; no device screenshots, touch/RTL/TalkBack/large font testing, or visual head-to-head available. Other activity panel redesigns and opening choreography remain open.
- History retry now replays a pending write while the process lives, not a durable retry queue; filesystem fault tests do not simulate real power loss or a full disk.
- Sample flashlight button ends sample instead of controlling real torch. Other general actions can still affect real device/settings and the UI warns accordingly.

### 6.4.4-alpha.1 screenshot-driven change
- The 208dp shell floor was removed and expanded WM window now resizes after measuring content. Fake-host layout tests cannot establish actual overlay bounds, touch pass-through, keyboard focus, resize jank, clipping, cutout safety or behavior when rapidly switching activities on MIUI; real device is needed. Keep this change under scrutiny.
- Charging watts may be estimated from device-dependent values; no guarantee of instantaneous power or charger protocol. The percentage and wattage in sample mode are simulated.
- Other panels, full app design, iconography, real performance and practical competitor comparisons remain open.
