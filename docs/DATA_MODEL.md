# Database Schema & Migration Specification (ASD-STE100)

**Document Version:** 4.0.0  
**Module:** `:core:database` (`HadafDatabase`, schema version `2`)

---

## 1. Schema Overview (19 Room Entities)

`HadafDatabase` stores all user profiles, preferences, catalog definitions, immutable trial events, session summaries, adaptive decisions, assessments, plans, milestones, and vault audit logs in 19 normalized SQLite tables:

1. `user_profiles`, `user_preferences`
2. `laboratory_domains`, `exercise_definitions`, `protocol_versions`, `stimulus_templates`
3. `exercise_sessions`, `trial_events`, `session_metric_summaries`, `domain_subscores`
4. `typing_key_telemetry`, `reading_comprehension_records`
5. `adaptation_decisions`
6. `standardized_assessments`, `assessment_domain_results`, `baseline_records`
7. `training_plans`, `training_plan_items`
8. `achievement_milestones`, `backup_snapshot_records`

---

## 2. Append-Only Telemetry Integrity

`HadafDatabase` installs a SQLite `BEFORE UPDATE` trigger (`trg_trial_events_immutable`) on `trial_events`. Any attempt to mutate historical nanosecond reaction-time observations aborts immediately.

---

## 3. Non-Destructive Migration Rules

> **WARNING:** Never enable `fallbackToDestructiveMigration()` on user data.

1. Version `1 -> 2` executes explicit `MIGRATION_1_2` (`ALTER TABLE user_preferences ADD COLUMN customTypingCorpus TEXT NOT NULL DEFAULT ''`).
2. HADAF v4.0.0 preserves Room schema version `2` (`core/database/schemas/com.hadaf.core.database.HadafDatabase/2.json`) with 100% backward compatibility for existing v2.0.0 and v3.0.0 installations.
