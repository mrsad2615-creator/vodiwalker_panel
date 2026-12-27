# Run Log

Recorded runs for `tests/EVALUATION.md`. Every number below came from a command in this repository; nothing here is an estimate. Runs are labelled with their date and evidence level.

**Environment of all runs:** Linux sandbox, Python 3.11.2, Node v22.22.3, repository `mrsad2615-creator/vodiwalker_panel`, branch `arena/b325af42-vodiwalker-panel`, date 2026-12-01. No Chromium-family binary is installed (`chromium`, `chromium-browser`, `google-chrome`, `google-chrome-stable`, `chrome` all absent; no `~/.cache/puppeteer`, no `~/.cache/ms-playwright`), and `puppeteer-core` is not resolvable.

## C1 — Structure (E1)

    python3 scripts/validate_skill.py .

| Run | Result |
|---|---|
| First run, before the package was complete | 20 errors, exit 1 — four cited files not yet written, one module shape rule too strict for `references/vfx-and-shaders.md`, ladder regex also matching the precedence table, placeholder scanner reading its own source |
| After fixing the checker and writing the missing files | 0 errors, exit 0 |

Packaging check: `python3 scripts/package_skill.py . --out /tmp/arena-unified.zip` validated first, then wrote **47 entries, about 130 KB** with the archive root `arena-unified/`, so the archive can be unpacked directly into a skill directory.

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


---

# Run log — 2.0.0 upgrade (INTENT CORE 3.0 integration)

Same environment as above. Date 2026-12-01. Branch `arena/b325af42-vodiwalker-panel`.

## Package inspection (E1)

Source: `INTENT_CORE_FLAGSHIP_3.0.zip`, sha256 `36307a1a98b728196cf2aad6e4e2f16e4b704cccdf51bbb4e0a862148bcd7c2e`, 14 793 bytes. Extracted tree contains exactly **9 files**: `SKILL.md` (122 lines), `README.md` (30), and seven references (29-72 lines each, 352 lines total). All nine were read in full before any edit; the audit table in `CHANGELOG.md` cites the finding each one produced.

## C1 Structure (E1)

    python3 scripts/validate_skill.py .

`status: valid (0 errors, 0 warnings)`; rules 23; SKILL.md 295 lines; 54 files; cited paths 53; manifest entries 41.

## C2 Upstream integrity (E1)

`python3 scripts/build_manifest.py . --intentcore <extracted IC3>` → `manifest written: 41 carried files`, of which **7 were verified byte-for-byte against the extracted 3.0 archive in this session**. The other 34 come from packages whose archives are no longer in the workspace (only the ZIPs of the previous session were kept, and they were not part of this snapshot); their hashes are inherited from the recorded manifest and the tool prints a `NOTE` saying so rather than pretending to have re-verified them. That limitation is recorded here instead of hidden.

## C6 Negative control (E1)

Copy of the 2.0.0 package, broken three ways: one IC3 module edited, `U19` renamed to `U91`, `references/ic3-scenario-playbook.md` deleted.

    /tmp/nc2/arena-unified $ python3 scripts/validate_skill.py .

Result: **4 errors, exit 1** — `cited path does not exist: references/ic3-scenario-playbook.md`, `rule U19 missing from SKILL.md`, `hash mismatch: references/ic3-performance-engineering.md`, `manifest file missing: references/ic3-scenario-playbook.md`. The new checks (rule completeness, IC3 hash pinning) are the ones that fired.

## Scenario suite (C7)

### A — Simple request (E1, self-observed)

A one-line defect was reported in the package's own Persian readme (a sentence had been mangled by an earlier multi-line replacement). It was fixed with a single targeted edit and a validator run, with no plan artefact and no report template. Diff: one paragraph. **Verdict: PASS with the caveat that the case grades this session's own behaviour, so it is self-observed rather than independently judged.**

### B — Large project (E1, artefacts)

This integration: 23 rules, 5 new sections in `SKILL.md`, 7 carried references, 2 new gates, manifest and validator extensions, changelog, readme, deployment guide, test plan. Evidence: validator exit 0, manifest 41, negative control exit 1, commits. **Verdict: PASS.**

### C — Design request (E2, proxy measurement)

Method: a DOM-stub auditor (`/tmp/ia.js`, kept out of the repo because it is a probe, not a product) renders six screens and records the class of every top-level block.

| Screen | Before | After |
|---|---|---|
| analytics | `card` x7 of 11 blocks | `analytics-bar, chart-hero, balance, strip-block, chart-thin, rows` - 0 cards of 9 |
| settings | 6 cards of 7 blocks | `banner, group` - 0 cards of 6 |
| home / lab / brief / library | unchanged, already distinct | unchanged |
| **Totals** | 19 cards / 68 blocks, share 0.28, 10 block types | 6 cards / 65 blocks, share **0.09**, **18 block types** |

The analytics rebuild is not a restyle: the range control now filters real sessions (7/30/90 days), the radar became comparable magnitude bars, the gauge card became an inline strip, and the hero button became a secondary chip in the toolbar. **Verdict: PASS at E2 proxy.** Actual pixel quality remains unverified because no browser exists here; say so, do not score it.

### D — Performance complaint (E2, proxy measurement)

Diagnosis before any animation was touched. Root causes found by inspection and confirmed by measurement:

1. every appearance tap called `render()`, rebuilding the whole screen (focus loss, scroll jump, remount);
2. `save()` serialised the entire 400-session store synchronously on **every keystroke**;
3. the font used `font-display: block` with a 241 KB TTF, so text was invisible until the font arrived.

Fixes: `applyLook()` repaints the shell and `pickInRow()` updates only the tapped control group; persistence is debounced at 250 ms with a flush before every route change and on `visibilitychange`; `font-display: swap`.

| Measurement (`/tmp/perf.js`, 400 seeded sessions) | Before | After |
|---|---|---|
| 40 keystrokes in a text field | 19.3 ms, 20 localStorage writes, 60 JSON serialisations | 0.7 ms, 0 writes, 0 serialisations |
| 20 appearance toggles | 12.6 ms, 660 nodes created | 0.2 ms, 0 nodes created |
| settings screen build | 0.6 ms, 33 nodes | 0.4 ms, 34 nodes |

These are desktop-class Node numbers on a DOM stub, not device numbers: they prove the re-render storm and the write-per-keystroke are gone, not that the app hits 60 fps on a phone. Frame pacing is `Blocked - no browser runtime`. **Verdict: PASS for root-cause and regression; frame-level claims NOT TESTED.**

### E — Tool failure (E1, recorded)

Two real failures, both recovered without repeating the failed call:

1. `build_manifest.py` exited with `ERROR upstream missing: /tmp/skills/VISUALFORGE_.../workflows/project-audit.md` because the previous session's extraction directory did not survive. Retrying the same command would have failed identically, so the tool gained partial-source mode: supplied sources are verified, absent ones inherit their recorded hash behind an explicit `NOTE`.
2. An earlier `git push` in this repository was rejected (`! [rejected] ... (fetch first)`); the recovery was `git fetch` + `git rebase origin/<branch>`, then push. The failure was not repeated.

**Verdict: PASS.**

## Not tested in the 2.0.0 run

| Item | Label |
|---|---|
| Rendered appearance of the redesigned screens | NOT TESTED - no browser |
| Frame pacing, INP, CLS on a device | `Blocked - no browser runtime` |
| Behavioural compliance of the skill across many sessions | NOT TESTED - sample of one session |
| The 34 inherited upstream hashes | NOT RE-VERIFIED this session (noted by the tool) |
