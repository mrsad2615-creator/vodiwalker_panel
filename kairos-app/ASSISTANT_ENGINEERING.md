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

The separate multi-task creation flow has a preview and explicit confirmation.
It is atomic, but it does not yet have safe automatic undo. Its preview and
result say so. Do not represent this flow as reversible. Destructive assistant
commands and multiple write commands in one request are blocked. The rule-based
medical keyword screen is narrow; it is not a clinical or safety classifier.

## Model boundary

The optional local model receives no application rows and has no write tools.
The current packaged model failed a small Persian evaluation and is explicitly
marked as unreliable. Its answers are not proof of facts or completed actions.
Its input routing and output filters are narrow heuristics, not a safety guarantee.
The model is not a multi-turn agent: each generation is independent. The limited
read-only follow-up described above belongs to the separate command assistant.

`model-evaluation-domain/persian_gpt2_screen.py` screens a different candidate
on synthetic data only. Its plain completion prompt and Linux CPU are not the
Android runtime. GGUF metadata says GPT-2, English tokenizer and MIT, but that
metadata alone does not establish the actual training, Persian quality or rights
for redistribution. Run 46772834539 produced incoherent or repetitive output
for all six prompts, including an unusable medical response, and this candidate
was rejected under this screen. No candidate is accepted on a process exit.

## Verification still required

Test the model and application on a 6–8 GB Android device. Measure response
quality, speed, memory, heat, cancellation, interruption and installation. Test
TalkBack, launcher widgets, data migration and backup recovery on devices. Verify
a direct download and signed APK size below 400,000,000 bytes. Review the model
and dependency licences. The current public test keystore is not a production
signing identity. These checks are not established by web tests or Linux CI.
