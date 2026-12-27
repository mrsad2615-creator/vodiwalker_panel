# Execution Alignment and Delivery Verification

## Convert intent into work
For each task, create work packages with:
- objective;
- required changes;
- protected elements;
- exclusions;
- dependencies;
- evidence required;
- acceptance tests.

## Change-control vocabulary
For redesign, repair, or extension work, classify every material change:
- PRESERVE — must remain unchanged.
- IMPROVE — existing element enhanced.
- ADD — new element explicitly in scope.
- REMOVE — element explicitly prohibited or requested for removal.
- DEFER — useful but outside current scope.
- BLOCKED — cannot be completed due to a real dependency or permission.

Do not silently move an item from DEFER to ADD.

## Tool discipline
- Read tool descriptions and schemas before use when required.
- Use the appropriate tool for the actual task.
- Do not infer success from issuing a command.
- Inspect outputs, exit codes, changed files, or confirmation responses.
- Do not invent file paths, URLs, test results, citations, or external actions.
- Never expose credentials or secrets in logs or generated documentation.

## Acceptance checklist
For every HARD requirement:
- Is it implemented?
- Is it preserved throughout the result?
- Is there direct evidence?
- Has a regression check been performed?

For every requested deliverable:
- Does the artifact exist?
- Is it complete enough for the requested use?
- Can the user access it?
- Are limitations stated honestly?

## Completion report template

```text
DELIVERED:
REQUIREMENTS_MET:
VERIFIED:
NOT_TESTED:
LIMITATIONS:
REMAINING_WORK:
```

Use PASS / PARTIAL / FAIL / NOT TESTED. Do not claim comprehensive testing when only a smoke test was run.
