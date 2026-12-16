# Database schema

The local database is `KairosLuxuryProductivityDB`, managed by Dexie and stored in IndexedDB in the WebView.

## Current tables

- `tasks`: task fields, recurrence, project/goal links and dependencies.
- `habits`, `habitLogs`: schedules and explicit completed/partial/missed records. No log means unrecorded.
- `focusSessions`, `activeRun`: history and resumable timer state.
- `goals`, `projects`, `projectStages`: goal → project → stage → task relations.
- `journal`: one local record per day.
- `settings`: local preferences. Legacy AI connection settings are removed by schema v7.
- `assistantHistory`: saved deterministic assistant answers; history is not executable.
- `knowledgeNotes`: locally stored note title, plain-text content, tags and pin state.
- `eventHistory`, `undoHistory`: local audit and recovery records.
- `permissionGrants`: scoped, expiring local permissions.
- `migrationLog`: successful schema-upgrade records. Secret values are not stored here.

## Keys and integrity

Each table uses a stable string `id`. Habit logs use `${habitId}::${dateKey}`. Task project/goal/dependency fields are validated in application logic and backup import. Dexie does not enforce relational foreign keys; deletion and restore paths must check references explicitly.

## Backup coverage

Backup format v5 currently covers tasks, habits, logs, focus sessions, goals, preferences, journal, projects, project stages and assistant history and knowledge notes. Event history, undo history, permission grants, active timer state and future attachments are not exported. Do not describe backup as a full database image.

Finance, notes, routines and automation tables do not exist yet.
