# Feature catalog

Status meanings: **IMPLEMENTED** means source code exists; **TESTED** means an identified automated test currently passes; **PARTIALLY IMPLEMENTED** means some required behavior exists but the full requested module does not; **NOT TESTED** means no adequate verification was run; **BLOCKED** means an external or irreversible issue prevents release verification.

| Area | Status | Current evidence and limitation |
|---|---|---|
| Dashboard | IMPLEMENTED | `DashboardPage.tsx`; uses local task, habit, goal and focus data. |
| Tasks | TESTED | List, Kanban, Eisenhower view, subtasks, recurrence, filters and dependency fields exist; task and assistant suites cover key flows. Advanced saved views, attachments and custom workflows are absent. |
| Habits | TESTED | Schedule types, quantitative/boolean logs, explicit partial/missed states and yearly views exist. Routines and challenges are absent. |
| Goals / projects | TESTED | Goal-to-project-to-stage-to-task links and weighted stage progress exist; project tests cover creation and stages. Gantt and relationship-map views are absent. |
| Persian calendar | IMPLEMENTED | Local Jalaali date services and daily/weekly/month views exist. ICS import/export code exists; broader multi-calendar support is absent. |
| Focus / Pomodoro | TESTED | Pomodoro, free, interval and countdown modes; saved active-run state; focus tests exist. Android device lifecycle testing was not run in this environment. |
| Sound Studio | TESTED | Bundled recordings, generated sound layers, mixer and native Android audio code exist. Target-device background playback is NOT TESTED here. |
| Journal | TESTED | Part of Home, not a room: the «ژورنال امروز» card, and a full sheet over Home (`JournalView.tsx`) with typed moments and their edit history, mood and energy, a day summary counted from tasks, habits and focus, links to them, and search. Home's stage, overview and global search open a chosen day. `journalHome` and `journalUi` cover it. Rich text and an attachment vault are absent. |
| Analytics / insights | TESTED | Calculations use local records and deterministic rules; analytics tests exist. Financial and routine analytics do not exist. |
| Assistant / Command Center | TESTED | Deterministic local summaries, safe previews, confirmable actions and history exist. No AI execution path is retained. It is not an advanced workflow automation engine. |
| Notifications | IMPLEMENTED | Capacitor local notifications and permission service exist. The reminders live in Settings → «روی گوشی» as four cards (`ReminderCenter.tsx`): the seven-day plan with done, snooze and tomorrow; your own reminders; tone and quiet hours; delivery and history. `remindersSettings` covers them in jsdom. Exact-alarm behavior and notification actions are NOT TESTED on a device. |
| Android widgets | IMPLEMENTED | Daily, annual and focus widgets exist in Java, plus «امروز در یک نگاه» (AgendaWidget): the priority model's next task with its reasons, today's tasks, habits and focus against the goal, and the reminders due in the next 24 hours at their real (quiet-hours) time. It reads only the app's snapshot (`widgetAgenda.ts`), honours hidden titles and hidden samples, and every tap only opens a room (its reminders open Settings at the reminder cards). Its height tiers, larger text, hidden titles and a stale snapshot are rendered and layout-audited on an API 35 emulator by `kairos-widget-emulator.yml`; on-device testing remains NOT TESTED. |
| Theme / navigation / search | IMPLEMENTED | Local preferences, RTL design system, search and configurable shortcuts exist. Some dashboard layouts requested in the master scope are absent. |
| Backup / restore | TESTED | JSON export/import, validation, AES-GCM encrypted backup and settings allowlist exist. Selective per-module restore and attachments are absent. |
| Event history / undo / permissions | IMPLEMENTED | Local event ledger, undo records and scoped permission grants exist. Full coverage for every future module is NOT TESTED. |
| No-AI migration | TESTED | Dexie v7 removes legacy AI settings and endpoint/credential fields; migration tests verify other settings survive and secrets are not copied to migration logs. |
| Knowledge vault | PARTIALLY IMPLEMENTED | Local plain-text notes with title, tags, pinning, search, explicit delete confirmation, Dexie v8 and backup v5 are implemented. Markdown, attachments, backlinks, graph view, note encryption and cross-device export beyond the app backup are absent. |
| Personal finance | NOT IMPLEMENTED | No wallet, transaction or budget module exists. |
| Routine studio | NOT IMPLEMENTED | No ordered routine/step model exists. |
| Automation studio | PARTIALLY IMPLEMENTED | Local planner, deterministic insights and command actions exist. User-authored trigger/condition/action workflows, simulation and execution ledger do not. |
| Gamification | NOT IMPLEMENTED | No XP, level or achievement system exists. |
| Secure app lock / biometric vault | NOT IMPLEMENTED | Backup encryption exists; app lock, biometric gate and Android Keystore-backed user vault do not. |
| Final Android APK | BLOCKED | Java and Android SDK are not available in this workspace. Release signing also needs a safe key-continuity decision. |
