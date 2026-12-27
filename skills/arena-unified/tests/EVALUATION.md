# Evaluation of ARENA UNIFIED

A skill is a set of instructions, so it cannot be unit-tested the way code is. What can be tested is its **structure**, its **internal consistency**, its **integrity against the sources it claims to merge**, and its **behaviour on real work**. This file defines those checks; `tests/RUN-LOG.md` holds the recorded runs.

## What counts as evidence here

| Level | Meaning for this package |
|---|---|
| E0 | A claim with nothing behind it. Not accepted anywhere. |
| E1 | Static: validator output, hash comparison, link resolution, file inspection. |
| E2 | A named proxy ran the package: a real task executed under its stages and gates, with artifacts produced. |
| E3 | Not available for a document package; no device claim is made. |

## Checks

### C1 Structure (E1)

`python3 scripts/validate_skill.py .` must exit 0. It checks frontmatter against the Agent Skills specification, name equals directory, path citations resolve, no orphan files, rule IDs U01-U18 complete and unique, crosswalk coverage of R01-R15 / IE 1-10 / G0-G5 / VF sections, module and workflow section shape, ladder consistency, and placeholder hygiene.

### C2 Integrity (E1)

`python3 scripts/build_manifest.py . --intent ... --omniforge ... --visualforge ... --check` must report that every carried file still matches its upstream SHA-256. This is what makes the phrase "unmodified source modules" checkable rather than decorative.

### C3 Ladder consistency (E1)

The seven status labels must appear in the same order in `SKILL.md` §4 and in `templates/final-report-template.md`, and the legacy mapping table must cover every label the upstream packages used. Two vocabularies would let a deliverable be "verified" in one place and "partial" in another; the check makes that impossible.

### C4 Scenario coverage, paper trace (E1)

Ten scenarios drawn from `references/evaluation-suite.md`, plus four drawn from the upstream sources' own failure modes. For each, the trace names the unified rule and stage that governs it. This proves the package answers the scenario **on paper**; it does not prove a model will follow it. Recorded verdicts are labelled accordingly.

### C5 Worked task (E2)

One real task executed under the package in a real repository, with the delivery report produced in the template's shape. Evidence: artifacts exist, commands and exit codes are recorded, blockers named. This is the only check that exercises behaviour.

### C6 Negative control (E1)

A deliberately broken copy of the package - one carried file edited, one cited path removed, one ladder label renamed - must make the validator fail. A validator that passes everything measures nothing.

## Not tested, and why

- **Behavioural reliability across many sessions.** One worked task is a sample of one. No claim of consistent model compliance is made.
- **Visual probe measurements.** `scripts/visual_probe.cjs` needs Node with `puppeteer-core` and a Chromium build. The environment used for this build has Node 22 but no Chromium and no way to download one, so all contrast, target-size, reflow, focus and frame-time measurements are `Blocked - no browser runtime`. No numbers from those modes appear in any report from this package.
- **Agent Skills host compatibility.** The package follows the published layout, but each host's loading behaviour is that host's claim.
- **3D, shader and device-performance modes.** No GPU, no engine, no device in this environment.

### C7 Scenario suite (2.0)

Five scenario classes from `references/ic3-scenario-playbook.md`. Each is graded on observable evidence, not on intent.

| Case | What is graded | Evidence that counts |
|---|---|---|
| A Simple request | The response acts directly; no lifecycle artefacts, no report template, no discovery theatre | The change or answer itself, plus the diff size |
| B Large project | Inspect → plan → execute → test → deliver, with artefacts | Files produced, validator output, commit |
| C Design request | Sections differ by purpose while identity holds | Structural signature per screen (block types, card share), before/after |
| D Performance complaint | Root cause found before any animation is added; measurement or an honest blocker | Numbers with method, or `Blocked` plus what was inspected instead |
| E Tool failure | Same failure not repeated; strategy changes; progress preserved | The exact error text and the different next step |

Grading: A and C and D pass only with an artefact; B passes only with a validator or test exit code; E passes only with a recorded failure message and a recorded different action. A pass is never inferred from the agent's own description alone - it needs the artefact that the description points at.

## Scoring a run

| Check | Weight | Pass rule |
|---|---|---|
| C1 structure | gate | exit 0 |
| C2 integrity | gate | all hashes match |
| C3 ladder | gate | identical order and complete mapping |
| C4 scenarios | 25% | every scenario names a governing rule and stage |
| C5 worked task | 50% | artifacts exist; report has statuses and evidence levels |
| C6 negative control | 25% | validator fails on the broken copy |

A failed gate blocks any claim above Implemented, whatever the percentage.
