# Database schema

The local database is `KairosLuxuryProductivityDB`, managed by Dexie and stored in IndexedDB in the WebView.

## Current tables

- `tasks`: task fields, recurrence, project/goal links and dependencies.
- `habits`, `habitLogs`: schedules and explicit completed/partial/missed records. No log means unrecorded.
- `focusSessions`, `activeRun`: history and resumable timer state.
- `goals`, `projects`, `projectStages`: goal → project → stage → task relations.
- `journal`: one local record per day (mood, energy, highlight and note).
- `journalMoments`: timestamped journal moments (moment, win, gratitude, reflection, idea, note) with importance, mood/energy, links to tasks, habits and focus sessions, and up to 20 earlier wordings in `revisions`.
- `reminders`: the user's own reminders (date, time, repeat, priority, snooze, postpone and done counts).
- `reminderLog`: device-local history of reminder events (scheduled, delivered on web, opened, done, snoozed, postponed); capped at 500 rows and not exported.
- `settings`: local preferences. Legacy AI connection settings are removed by schema v7.
- `assistantHistory`: saved deterministic assistant answers; history is not executable.
- `knowledgeNotes`: locally stored note title, plain-text content, tags and pin state.
- `companionMedia`, `companionVaultKeys`: user-owned images stored only as ciphertext, and the device-local key that opens them.
- `eventHistory`, `undoHistory`: local audit and recovery records.
- `permissionGrants`: scoped, expiring local permissions.
- `migrationLog`: successful schema-upgrade records. Secret values are not stored here.

## Keys and integrity

Each table uses a stable string `id`. Habit logs use `${habitId}::${dateKey}`. Task project/goal/dependency fields are validated in application logic and backup import. Dexie does not enforce relational foreign keys; deletion and restore paths must check references explicitly.

## Backup coverage

Backup format v7 covers tasks, habits, logs, focus sessions, goals, preferences, journal, projects, project stages, assistant history, knowledge notes, journal moments and custom reminders; private companion images travel only in encrypted backups (since v6). Event history, undo history, permission grants, active timer state and the reminder history stay on the device. Older backups (v1–v6) still restore.

Finance, notes, routines and automation tables do not exist yet.
