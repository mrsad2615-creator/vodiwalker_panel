# Database schema

Room, version 1, `exportSchema = true`, schemas written to `app/schemas`. There is no destructive
migration anywhere in the build.

## Tables

| Table | Purpose | Keys and indexes |
| --- | --- | --- |
| `exercise_definition` | the exercise catalog as stored data | unique (`exercise_id`, `version`) |
| `exercise_claim` | claims attached to an exercise, with an evidence level | composite index on `exercise_id` |
| `evidence_record` | a derived row per claim that has support | FK to `exercise_claim` |
| `scientific_reference` | the reference register | unique `reference_id` |
| `user_profile` | one row, created on first launch | primary key `id = 1` |
| `baseline_record` | baseline values per metric | index on (`exercise_id`, `metric_id`) |
| `assessment_point` | a comparable measurement used by comparison rules | index on `recorded_at` |
| `exercise_session` | one row per session, with a stable uid | unique `session_uid` |
| `trial_event` | the raw, append-only trial log | index on `session_uid` |
| `session_metric` | computed metric values for a session | index on (`session_uid`, `metric_id`) |
| `adaptation_decision` | every level decision with its rule id | index on `decided_at` |
| `training_plan` | a scheduled plan | — |
| `plan_item` | one exercise inside a plan | FK to `training_plan` |
| `achievement` | unlocked achievements | unique `achievement_id` |
| `streak_record` | daily practice streak | — |
| `reading_content` | the reading library | unique `content_id` |
| `reading_question` | questions for a text | FK to `reading_content` |
| `app_event_log` | lifecycle and diagnostic events, no personal content | index on `occurred_at` |

Nineteen tables, matching the specification.

## Integrity rules

- `trial_event` has no update and no delete annotation on its DAO. The only way a trial changes is a
  new row, and the only way rows leave is a full data reset.
- `evidence_record` holds a foreign key to `exercise_claim` with `onDelete = RESTRICT`. A claim that is
  cited by evidence cannot be deleted while the citation exists.
- `exercise_session.session_uid` is a 128-bit value generated at session start and preserved through
  backup and restore, which is what makes deduplication possible.
- Metric rows reference the session by uid, and a metric that could not be computed has no row at all.

## Migration policy

Version 1 is the initial schema. `Migrations.ALL` is an empty array on purpose: there is no version 0,
and inventing a migration from a schema that never shipped would be fabrication. When version 2 is
needed, the following rules apply:

1. Additive changes only: new tables, new nullable columns, new indexes.
2. A destructive fallback is never configured. A failed migration must surface, not wipe data.
3. The exported schema JSON for both versions is committed before the migration is written.
4. The backup schema version is bumped at the same time, and the restore path rejects a file from a
   future schema with `SCHEMA_FROM_FUTURE`.

## Queries worth stating

- History: sessions ordered by start time, one page of twenty.
- Trend: metric values for one exercise, newest first, limited to the number of points the chart can
  honestly show.
- Baseline comparison: the most recent baseline point and the most recent point of the same metric at
  the same difficulty.
- Backup export: sessions and trials in one read each, so the payload is consistent.
