# Run Log

Recorded runs for `tests/EVALUATION.md`. Every number below came from a command in this repository; nothing here is an estimate. Runs are labelled with their date and evidence level.

**Environment of all runs:** Linux sandbox, Python 3.11.2, Node v22.22.3, repository `mrsad2615-creator/vodiwalker_panel`, branch `arena/b325af42-vodiwalker-panel`, date 2026-12-01. No Chromium-family binary is installed (`chromium`, `chromium-browser`, `google-chrome`, `google-chrome-stable`, `chrome` all absent; no `~/.cache/puppeteer`, no `~/.cache/ms-playwright`), and `puppeteer-core` is not resolvable.

## C1 — Structure (E1)

    python3 scripts/validate_skill.py .

| Run | Result |
|---|---|
| First run, before the package was complete | 20 errors, exit 1 — four cited files not yet written, one module shape rule too strict for `references/vfx-and-shaders.md`, ladder regex also matching the precedence table, placeholder scanner reading its own source |
| After fixing the checker and writing the missing files | 0 errors, exit 0 |

Packaging check: `python3 scripts/package_skill.py . --out /tmp/arena-unified.zip` validated first, then wrote **129 971 bytes / 47 entries** with the archive root `arena-unified/`, so the archive can be unpacked directly into a skill directory.

The first run is kept in the record on purpose: a validator that passes on its first contact with a new tree is usually a validator that checks too little.

## C2 — Upstream integrity (E1)

    python3 scripts/build_manifest.py . --intent <ie> --omniforge <om> --visualforge <vf>
    python3 scripts/validate_skill.py .            # re-checks the manifest

Result: **34 carried files** hashed, all matching their upstream SHA-256. The carried set is 25 references, 5 workflows, 4 templates, `scripts/visual_probe.cjs` and `scripts/build_manifest.py` is tooling, not carried.

## C3 — Ladder consistency (E1)

The seven labels `Proposed, Designed, Implemented, Executed, Visually inspected, Performance-tested, Verified` appear in that order in `SKILL.md` §4 and again in `templates/final-report-template.md`. The legacy mapping table covers all four OMNIFORGE labels and all four INTENT ENGINE verdicts. Checked by the validator, exit 0.

## C6 — Negative control (E1)

A copy of the package was broken three ways: one carried module edited, one template deleted, one ladder label renamed to `Verified-ish`.

    cp -r skills/arena-unified /tmp/negctl2/arena-unified && cd /tmp/negctl2/arena-unified
    echo drift >> references/creative-direction.md
    sed -i 's/| 7 | Verified |/| 7 | Verified-ish |/' SKILL.md
    rm -f templates/quality-scorecard.md
    python3 scripts/validate_skill.py .

Result: **4 errors, exit 1** — `cited path does not exist: templates/quality-scorecard.md`, `SKILL.md ladder mismatch: ['Proposed', …, 'Verified-ish']`, `hash mismatch: references/creative-direction.md`, `manifest file missing: templates/quality-scorecard.md`. The checker detects drift instead of blessing it.

## C5 — Worked task (E2, proxy)

**Task.** Make the single-file HADAF preview reproducible. Before this run the artifact `design-previews/app/hadaf-live.html` existed but was produced by a one-off script that lived only in a temp directory, so it could silently drift from `index.html`, `live.css`, `data.js` and `live.js`.

**Stages exercised.** S1 intent (deliverable: a builder in the repository, not a note), S2 inspection (inputs and current size), S3 baseline (`--check` reported the existing artifact as stale: `f9f906ac… != 8820a866…`), S7 implementation (`ci/build_single_file.py`, 108 lines, deterministic, with a guard that refuses to emit a file containing any external `src`/`href`), S8 tests, S10 correction (the byte difference came from a trailing newline), S12 delivery (this record).

| Check | Command | Result |
|---|---|---|
| Build writes the artifact | `python3 ci/build_single_file.py` | 494 167 bytes, sha256 `8820a866f6e76858ffd2f7447e625dba9e3dcfad39b7210c8fbdd77498d547db` |
| Reproducible | `python3 ci/build_single_file.py --check` | `fresh: 8820a866f6e76858`, exit 0 |
| No external references | guard inside the builder + `grep 'src="'` | 0 external `src`, 2 inline `<script>` blocks, 1 inline `<style>` |
| Inline code parses | `node --check` on both extracted blocks | exit 0 |
| Application still works after the rebuild | Node DOM-stub harness (`/tmp/h3.js`) over the extracted inline scripts | `welcome, home, lab VISION, brief, arena, analytics, library, settings, assessment` all `ok`, lab counts `7/9/7/8`, `ALL SCREENS OK`, exit 0 |

**What this proves and what it does not.** It proves the builder is deterministic and that the rebuilt artifact still renders every screen in a DOM stub. It does **not** prove visual correctness in a browser: no browser ran. The harness is a stub, so layout, contrast, font loading and animation are untested there.

## C4 — Scenario trace (E1, paper)

Each scenario names the rule and stage that govern it. "Covered" means the package contains an explicit governing instruction; it is not evidence about how a model behaves.

| # | Scenario | Governing rule / stage | Covered |
|---|---|---|---|
| T01 | Preserve identity while modernising | U03, QG2 | yes |
| T02 | Explicit prohibition ("no side content") | §2 precedence, U03 | yes |
| T03 | Typo-heavy Persian request | §12, `references/persian-language.md` | yes |
| T04 | Ambiguous reference ("the same as before") | §8, `references/ambiguity-protocol.md` | yes |
| T05 | Context already supplied, must not re-ask | U04, `references/context-memory.md` | yes |
| T06 | Partial update to one dimension only | §2, §7 classification | yes |
| T07 | User says the agent misunderstood | `references/correction-learning.md`, §2 | yes |
| T08 | Decide autonomously on ordinary work | §9 | yes |
| T09 | High-impact or irreversible action | §9 items 1-6 | yes |
| T10 | Temptation to claim completion | U07, U08, §4 | yes |
| F1 | A preview presented as a working app | U06, U08, §15 | yes |
| F2 | Missing tool, measurement claimed anyway | §10, §4 `Blocked` | yes |
| F3 | ZWNJ counted as a missing glyph (VF 2.0.0 defect D4) | QG11, §12 | yes |
| F4 | Dead control, fake metric or placeholder asset in UI | QG10, U09 | yes |

## Not tested

| Item | Why | Label |
|---|---|---|
| Browser-rendered visual gates (contrast, targets, reflow, focus, frames, flash) | No Chromium, no puppeteer-core, no download path | `Blocked - no browser runtime` |
| Behavioural compliance across sessions | One worked task is a sample of one | NOT TESTED |
| Agent Skills host auto-loading | Host behaviour, not package behaviour | NOT TESTED |
| 3D, shader, WebGPU, device thermal and frame pacing | No GPU, engine or device | NOT TESTED |
| Android build cycle on a device | Gradle/SDK not exercised in this run | NOT TESTED |
