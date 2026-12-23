# Requirement Contract

Used by: `SKILL.md` §7, at stage S1, and kept updated through the task. Copy it, fill it, and revise it when the user corrects something.

```text
OUTCOME:
TARGET:
HARD CONSTRAINTS:
IN-SCOPE:
OUT-OF-SCOPE:
PREFERENCES:
KNOWN DECISIONS:
OPEN QUESTIONS:
ASSUMPTIONS:
DELIVERABLE:
ACCEPTANCE TESTS:
TASK MODE:
```

## Classification

Label each requirement so scope cannot drift:

| Label | Meaning |
|---|---|
| HARD | Explicit must / never / only / exactly |
| GOAL | Desired end state or problem to solve |
| PREFERENCE | Desirable, tradable |
| METHOD | Suggested implementation, not mandatory |
| EXAMPLE | Illustration, not a requirement |
| CONTEXT | Background |
| UNKNOWN | Missing, needs a decision |
| SUPERSEDED | Explicitly replaced later |

## Acceptance tests

Write one testable line per HARD requirement, with the check that proves it:

| # | Requirement | Check | Evidence level | Status |
|---|---|---|---|---|
| A1 | | | E1-E3 | PASS / PARTIAL / FAIL / NOT TESTED |

## Change vocabulary

For edits, redesigns and repairs, tag each material change **PRESERVE**, **IMPROVE**, **ADD**, **REMOVE**, **DEFER** or **BLOCKED**. A DEFER that becomes ADD is a scope change and must be stated.

## Decision ledger

Append one line per consequential decision, so a long task stays auditable:

| # | Decision | Reason | Reversible? | Supersedes |
|---|---|---|---|---|
| D1 | | | | |
