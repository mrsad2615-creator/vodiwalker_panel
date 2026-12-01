# Module specifications and acceptance status
| Module | Core workflow | Evidence available | Still needed |
|---|---|---|---|
| Overlay / engines | W1 and W2 attachment, mode, portrait/landscape, tap and safe bounds | `overlay/`, unit tests | OEM permissions, touch/frame capture, collision/rotation on device |
| Media | active source and truthful capabilities, legacy full/optional compact, Titanium compact | `media/`, capsule and previous tests | multiple real players and switching, actual art/seek/output |
| Notifications/calls | compact summary, expanded detail/reply/actions, privacy; calls follow actual OS capabilities | `notifications/` | real apps, privacy/lockscreen, OS version and concurrent events |
| History | record/restore/delete; preserve user's backup decision | `NotificationHistoryStore`, integrity tests | user-facing I/O error and recovery, backup/restore tests |
| Timer/movie | timer lifecycle; movie per-mode deadline, custom/presets/exit | `TimerEngineImpl`, coordinator | process death, time changes, sleep and safe scheduling on hardware |
| Customization | DataStore, presets, both mode preferences and per-activity profiles | `settings/`, existing tests | comprehensive migration/import, profile coverage, accessibility |
| App UI/permissions | setup, discoverability, actionable health, status and errors | `presentation/`, permission repository | screenshot audit, novice journeys, narrow/RTL/TalkBack |
