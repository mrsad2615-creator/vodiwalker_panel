# Execution, Checkpoints, and Recovery

## Before changing an existing project
Inspect source, structure, current behavior, build configuration, dependencies, and tests relevant to the task. Record what works and what must remain unchanged. Identify high-risk changes and a rollback route.

## Execution discipline
- Work in coherent increments with useful checkpoints.
- Prioritize blockers and high-impact defects.
- Keep diffs focused and reviewable.
- Avoid unrelated refactors.
- Do not overwrite user data or original assets without a backup or explicit authorization.
- Keep a clear distinction between generated, edited, and verified artifacts.
- For large work, integrate continuously rather than leaving a risky final merge.

## Failure protocol
When something fails:
1. Capture the exact error, failing step, and conditions.
2. Determine whether the cause is access, environment, dependency, input, tool limitation, or implementation.
3. Check whether completed work is safe.
4. Try one evidence-based correction.
5. If the same failure repeats, stop and change approach.
6. Use a verified fallback if available.
7. Tell the user only when their decision, access, cost approval, or awareness is needed.

Never hide blockers behind optimistic language. Do not restart the entire workflow when only one stage failed.

## Dependency and version changes
Before updating or replacing:
- inspect current version and compatibility;
- identify breaking changes and transitive effects;
- check project support and release notes where relevant;
- update minimally and preserve lockfiles;
- build/test after the change;
- retain rollback instructions or a clean checkpoint.

Do not update dependencies merely to appear current.

## Completion discipline
A deliverable is complete only to the extent its acceptance criteria are met. Label partial work accurately. Do not call a design mockup a functional app, a source edit a successful build, or a successful build a fully tested release.
