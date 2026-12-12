# KAIROS assistant: implementation and limits

## Read path

The command assistant uses local rules. It does not use model text to call tools.
It reads tasks, habits, logs, focus sessions, goals, projects and stages in one
IndexedDB read transaction. It reads a fresh snapshot for each submitted command.
If settings are missing or the read fails, it does not invent an empty workspace.
Hidden sample parents and their linked logs, stages and focus sessions are excluded.
The answer is a point-in-time snapshot. It can become old after it is shown.

The assistant supports specific commands, not unrestricted Persian conversation.
It supports a small set of short read-only follow-ups about the last task or focus
report in the current app session. It shows its interpretation. A follow-up does
not grant permission and cannot trigger a write. If there is no matching topic,
it asks for the subject. Unsupported periods receive a clarification, not a
substituted time range. Focus reports distinguish a calendar week from the rolling
seven-day report. The weekly overview is explicitly a rolling seven-day comparison.
Focus duration uses recorded seconds. An in-progress session may not yet be stored.

## Write path

Only the existing task and project edits have a confirmation and guarded undo.
The app checks the complete before-snapshot, sample visibility and date inside
its write transaction. It reconstructs the allowed change instead of trusting a
caller-provided after-snapshot. Undo checks that the row still matches the result.
The latest available assistant edit is shown after a restart while its undo row
remains in the local database. Undo history is not included in backup v4. Changes
to recurring tasks use the normal task screen instead.

The multi-task creation flow writes its tasks, audit events and batch snapshot in
one transaction after preview and confirmation. A separate confirmation archives
all unchanged tasks in that batch; it does not delete them. It refuses the whole
batch if a task changed, is missing, is depended on by another task, has a linked
focus record, or is linked to the stored or currently displayed timer. Each
archive creates a normal undo entry so an unchanged archive can be restored.
Batch entries are excluded from the generic undo handler. Old batches without
this snapshot cannot be reversed by this feature. Undo entries are not in v4
backup and can be pruned. The timer is not yet a single source of truth across
Android and WebView; an in-memory or native race can escape these checks. Since
rows are archived rather than deleted, the feature does not claim to solve that
race. Destructive assistant commands and multiple write commands are blocked.
The medical keyword screen is not a clinical or safety classifier.

## Model-free assistant (current version)

The model UI, Capacitor plugin, native inference engine, model assets and opt-in
model APK workflow have been removed. Build CI inspects the APK for model weights
and the former inference library. Past experiment results remain as research
records, not as a model included in the app. Earlier APKs are unchanged.

The assistant is a local rule-based feature, not free-form generative AI. Its
suggestion cards use the same sample-filtered snapshot as the command center:
open and overdue tasks, task dependencies, undated tasks and recorded habit
patterns. They explain their evidence, link to the relevant screen and never
change records automatically. Missing dependencies are treated conservatively.
Recommendations are not predictions, and unrecorded habits do not prove failure.
The medical keyword screen is narrow and not a safety classifier.

## Verification still required

Test installation, upgrade, backup recovery, TalkBack and launcher widgets on
physical Android devices. The public test keystore is not a production signing
identity. Web tests and CI builds do not establish device behavior.
