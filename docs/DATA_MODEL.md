# HADAF (هدف) — Relational Data Model Specification

**Document Standard:** ASD-STE100 Simplified Technical English  
**Database Engine:** AndroidX Room `2.6.1` (SQLite `3.40+`, Schema Version `2`)  
**Exported Schema Path:** `core/database/schemas/com.hadaf.core.database.HadafDatabase/2.json`

## 1. Entity Inventory (All 19 Mandatory Relational Tables)

| # | Entity Class | SQLite Table Name | Primary Key | Foreign Keys & Delete Policy | Purpose |
| :--- | :--- | :--- | :--- | :--- | :--- |
| 1 | `UserProfile` | `user_profiles` | `profile_id` | — | Local observer profile, onboarding & baseline flags. |
| 2 | `ExerciseDefinition` | `exercise_definitions` | `exercise_id` | — | Bilingual metadata & calibrated level (`1..10`) for all 31 exercises. |
| 3 | `ExerciseVersion` | `exercise_versions` | `version_id` | `exercise_definitions(CASCADE)` | Algorithm version tag & stimulus hash for longitudinal auditability. |
| 4 | `ExerciseSession` | `exercise_sessions` | `session_id` | `user_profiles(CASCADE)`, `exercise_definitions(RESTRICT)`, `exercise_versions(RESTRICT)` | Completed session header, seed domain, deterministic seed, monotonic duration. |
| 5 | `TrialEvent` | `trial_events` | `event_id` | `exercise_sessions(CASCADE)` | **Strictly append-only** nanosecond onset/response ledger + `OutlierFlag`. |
| 6 | `SessionMetric` | `session_metrics` | `metric_id` | `exercise_sessions(CASCADE)` | Derived SDT (`d'`, `beta`), `IES`, `K`, `Net WPM`, `IKI CV`, `ERR` summary. |
| 7 | `Assessment` | `assessments` | `assessment_id` | `user_profiles(CASCADE)` | Standardized Baseline / Independent Retest battery header. |
| 8 | `AssessmentResult` | `assessment_results` | `result_id` | `assessments(CASCADE)`, `exercise_definitions(RESTRICT)` | Per-laboratory normalized score, accuracy, and median RT. |
| 9 | `BaselineRecord` | `baseline_records` | `baseline_id` | `user_profiles(CASCADE)`, `exercise_definitions(RESTRICT)` | Anchored domain baseline score & initial difficulty calibration. |
| 10 | `AdaptationDecision` | `adaptation_decisions` | `decision_id` | `exercise_sessions(CASCADE)`, `exercise_definitions(RESTRICT)` | Glass-Box QUEST posterior, staircase step, bilingual rationale & user governance. |
| 11 | `TrainingPlan` | `training_plans` | `plan_id` | `user_profiles(CASCADE)` | Weekly protocol enforcing `<= 6` active days (`>= 1` mandatory rest day). |
| 12 | `TrainingPlanItem` | `training_plan_items` | `item_id` | `training_plans(CASCADE)`, `exercise_definitions(RESTRICT)` | Scheduled daily exercise slot and completion state. |
| 13 | `Achievement` | `achievements` | `achievement_id` | `user_profiles(CASCADE)` | Empirical psychometric mastery milestones (zero artificial currency). |
| 14 | `ScientificReference` | `scientific_references` | `ref_id` | — | 20 verified peer-reviewed citations with unique `doi` index. |
| 15 | `EvidenceRecord` | `evidence_records` | `record_id` | `exercise_definitions(CASCADE)` | 62 outcome-to-evidence (`E1–E4`) and `TransferScope` mappings. |
| 16 | `ReadingContent` | `reading_contents` | `passage_id` | — | Pre-bundled Persian & English reading passages with readability scores. |
| 17 | `ReadingQuestion` | `reading_questions` | `question_id` | `reading_contents(CASCADE)` | Comprehension verification questions (`MAIN_IDEA`, `INFERENCE`, `DETAIL`). |
| 18 | `UserPreference` | `user_preferences` | `preference_id` | `user_profiles(CASCADE)` | Language, Dark/Light theme, `RenderingTier`, font scale, audio/haptics, custom corpus. |
| 19 | `BackupMetadata` | `backup_metadata` | `backup_id` | — | Audit log of encrypted exports and verified transactional restores. |

## 2. Append-Only Ledger Enforcement

`HadafDatabase.installAppendOnlyLedgerTriggers` installs `trg_trial_events_no_update` (`BEFORE UPDATE ON trial_events`), raising `ABORT: HADAF Ledger Violation: trial_events is strictly append-only and immutable` whenever any code attempts to mutate historical trial timestamps or outcomes.

## 3. Deterministic Migrations

`HadafMigrations.MIGRATION_1_2` upgrades v1 schemas deterministically by creating `backup_metadata` and its `index_backup_metadata_created_at_epoch_ms` index without destructive table drops.
