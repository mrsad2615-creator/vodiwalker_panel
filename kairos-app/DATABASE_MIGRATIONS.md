# Database migrations

Dexie schema version and JSON backup version are separate.

| Dexie version | Change |
|---|---|
| 1 | Tasks, habits, habit logs, focus sessions, goals and settings. |
| 2 | Persisted active focus run. |
| 3 | Daily journal. |
| 4 | Event history, undo history, permission grants and migration log. |
| 5 | Projects, stages and task project/goal/dependency/estimate fields. A row snapshot is recorded. |
| 6 | Deterministic assistant history. |
| 7 | Removes legacy AI endpoint, model, consent and key fields from settings. Preserves all other settings and records a count-only migration log. |
| 8 | Adds the local `knowledgeNotes` table and indexes. Existing records are not modified. |
| 9 | Adds `companionMedia` (user images stored only as ciphertext) and `companionVaultKeys` (a device-local, non-extractable key). Existing records are not modified. |
| 10 | Adds `journalMoments` (the journal timeline, with edit history), `reminders` (the user's own reminders) and `reminderLog` (device-local reminder history, capped at 500 rows). Purely additive: no existing row is read or rewritten. New optional fields (habit category and goal, journal energy, quiet hours, reminder tone) need no index and no upgrade step. |

## Safety

Dexie runs each upgrade transactionally. Migration v7 never copies credential values into its log. `ensureSettings` also strips legacy keys if they appear in an imported or manually modified row. Backup preferences use an allowlist; unknown legacy fields are ignored.

## Verification

`src/test/migration.test.ts` creates an actual v3 database, seeds user data and retired AI settings, opens the current database, then verifies preserved data, removed secret fields and migration logs. Schema v8 adds the notes table without rewriting existing rows. Run it with:

`src/test/migrationV10.test.ts` builds a genuine v9 database (every table as shipped at v9), opens it at v10, and checks that every earlier row is unchanged, that the three new tables exist and start empty, and that pre-v10 rows read correctly without the new optional fields.

```bash
npm test -- --run src/test/migration.test.ts src/test/migrationV10.test.ts
```

Future schema changes must add a versioned migration and a legacy-database test. Do not edit old migration definitions after release.
