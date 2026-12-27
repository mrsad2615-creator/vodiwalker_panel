# Changelog

All notable changes to ARENA UNIFIED are recorded here. Versioning: **MAJOR** for changes to the binding rules, the ladder or the package structure; **MINOR** for new modules, workflows or tools; **PATCH** for corrected facts or wording.

A proposed change is written here first, with a version bump, and applied only with the user's approval. Lessons from a task never edit the skill during that task.

## [2.0.0] — 2026-12-01

**INTENT CORE FLAGSHIP 3.0 becomes the primary behavior layer.** This is a MINOR-to-MAJOR step: the ladder, evidence scale and gate set survive; five rules, two gates, a depth-tier model and seven carried references are new.

**Input added:** `INTENT_CORE_FLAGSHIP_3.0.zip`, sha256 `36307a1a98b728196cf2aad6e4e2f16e4b704cccdf51bbb4e0a862148bcd7c2e`, 9 files (SKILL.md, README.md, 7 references), 504 lines. All nine were read before any edit.

**Audit of 1.0.0 that drove the change**

| Finding | Type | Resolution |
|---|---|---|
| The intent layer was INTENT ENGINE 1.0.0, written before 3.0 and narrower on judgement, tool preflight and autonomy | Outdated | 3.0 supplies the behaviour layer; 1.0.0 stays as deep reference |
| Four status vocabularies (VF 7-level ladder, OMNI 4 labels, IE 4 verdicts, IC3 5 labels) risked the same deliverable being "verified" in one file and "partial" in another | Duplicated | One ladder, one translation table covering all four upstream systems |
| Every task entered a 12-stage lifecycle; 3.0 explicitly forbids ceremony on small requests | Conflicting | Depth tiers T0/T1/T2 (§4); stages apply per tier |
| No rule required section-specific information architecture; QG3 rewarded coherence, not fitness for purpose | Missing | U19 design autonomy, QG12 section fit, `SKILL.md` §9 patterns table |
| Performance was "measure, don't guess" without the interaction path: input, state ownership, remounts, layout shift, stale work | Weak | U12 rewritten, U23 added, QG13 interaction performance, `SKILL.md` §10 |
| Tool readiness existed only as "detect the environment" | Missing | U20 plus `SKILL.md` §12: preflight, choose by outcome, upgrade test, stop-loss after two identical failures |
| Failure handling had evidence rules but no recovery sequence or checkpoint discipline | Missing | `SKILL.md` §13, `references/ic3-execution-and-recovery.md` |
| Scope creep had no internal test | Missing | U22 scope control questions |
| Review had gates but no red-team pass | Weak | `references/ic3-strict-review-and-acceptance.md`, six review questions in `SKILL.md` §17 |

**What changed**

- Rules 18 → 23: U19 design autonomy, U20 tool readiness and fallbacks, U21 proportional process, U22 scope control, U23 measurable experience. U12 was rewritten around the interaction path.
- Gates 11 → 13: QG12 section fit, QG13 interaction performance.
- New `SKILL.md` §4 depth tiers, §9 design autonomy with a purpose-to-composition table, §10 performance contract, §12 tool readiness, §13 execution and recovery.
- Seven IC3 references carried byte-identical as `references/ic3-*.md`; `scripts/build_manifest.py` gained `--intentcore` and the manifest now pins 41 carried files.
- `scripts/validate_skill.py` now also checks that the crosswalk maps all twelve IC3 principles, all five IC3 status labels, and the IC3 reference rename table.
- `tests/EVALUATION.md` gains the five scenario tests (A-E) and `tests/RUN-LOG.md` records their results.

**Kept deliberately.** The seven-level ladder, the E0-E3 evidence scale, QG1-QG11, the carried OMNIFORGE and VISUALFORGE modules, the Persian contract, and the structural validator. 3.0's philosophy is a judgement layer, not a replacement for measured gates; deleting the gates would have been a regression dressed as an upgrade.

**Not done, on purpose.** No unrelated skill was touched. `skills/arena-unified.zip` is a build output and is regenerated, not hand-edited. INTENT ENGINE 1.0.0's `arena-deployment.md` stays carried and remains superseded on deployment by `DEPLOY-ARENA.md`.

## [1.0.0] — 2026-12-01

First unified release. Merges three user-supplied packages into one entry point.

**Inputs, with the versions they came in as:**

| Package | Version in this release | Notes |
|---|---|---|
| INTENT ENGINE | 1.0.0 (`INTENT-ENGINE-Arena-v1.0.0.zip`) | SKILL.md plus seven references; the eighth, `arena-deployment.md`, is carried and superseded on deployment by `DEPLOY-ARENA.md` |
| OMNIFORGE | undated skill pack (`OMNIFORGE_Arena_Skill_Pack.zip`) | Six companion documents; no version field exists in the pack, so none is claimed |
| VISUALFORGE | 2.0.1 (`VISUALFORGE_Arena_Skill_v2.0.1.zip`) | Supersedes 2.0.0 and 1.0.0; the 2.0.1 probe fixes D1-D11 and is what this package carries |

**What was merged, not rewritten.** Modules are carried byte-identical; `tests/upstream-manifest.json` records each SHA-256 and `scripts/build_manifest.py --check` verifies it. The merge happens in `SKILL.md` and `references/upstream-crosswalk.md`.

**Decisions taken during the merge.**

1. **One ladder, seven levels, from VISUALFORGE.** It is a strict superset of OMNIFORGE's four evidence labels and of INTENT ENGINE's four verdicts, so the other two are translated into it instead of living beside it. A deliverable can no longer be "verified" in one file and "partial" in another.
2. **One evidence scale, E0-E3.** VISUALFORGE already defined it; OMNIFORGE's labels map onto it without loss.
3. **Approval matrix is the union.** VISUALFORGE's five categories plus OMNIFORGE's six, deduplicated into six. A rule is never removed to make the merge tidier: where two packages granted different autonomy, the stricter version wins.
4. **Lifecycle keeps S1-S12 and maps onto all three upstream lifecycles.** VF L1-L12 is one-to-one; OMNI G0-G5 and INTENT phases 1-8 map by stage, and the table is in `SKILL.md` §6 so a reader coming from any package can navigate.
5. **Two new rules and two new gates.** U13 (real product, not decoration), U17 (secrets), QG10 (product completeness), QG11 (locale and glyphs). They are labelled extensions in the crosswalk and add coverage the sources left implicit; none weakens an upstream rule.
6. **Persian is a product-level contract**, not a footnote: `SKILL.md` §12 binds digits, direction, ZWNJ and claim language.
7. **Probe shipped, not claimed.** `scripts/visual_probe.cjs` is carried unchanged and marked unrunnable without Chromium. The package states the blocker instead of implying measurements exist.

**Removed from the delivered tree:** upstream ZIPs, binary test evidence (`tests/evidence/*.jpg`), HTML fixtures and the upstream harnesses. They belong to the VISUALFORGE release, are not needed to operate this package, and would have added roughly 600 KB of binaries to the repository. The upstream archives remain the source of truth for them.

**Not carried:** `OMNIFORGE/SKILL.md` and `VISUALFORGE/SKILL.md` as separate files. Their binding content is merged into `SKILL.md`; keeping three rival entry points would recreate the conflict this release removes. Every upstream section is reachable through the crosswalk.

## Proposals (not applied)

- **P1 — Probe vendoring.** Bundle a Chromium build or a Playwright driver so visual gates can reach E2 in browserless sandboxes. Blocked: no download path in this environment, and a ~150 MB binary does not belong in a source repository.
- **P2 — Behavioural evaluation.** Run the C4 scenario set through five independent sessions and record compliance. Requires multiple sessions; not attempted, not claimed.
- **P3 — Persian orthography lint.** A script that flags Latin digits, `ي`/`ك` Arabic forms, missing ZWNJ in known compounds and mixed direction punctuation in product strings. Useful, but it needs a curated word list that does not exist yet.
