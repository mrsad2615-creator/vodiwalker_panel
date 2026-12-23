# Changelog

All notable changes to ARENA UNIFIED are recorded here. Versioning: **MAJOR** for changes to the binding rules, the ladder or the package structure; **MINOR** for new modules, workflows or tools; **PATCH** for corrected facts or wording.

A proposed change is written here first, with a version bump, and applied only with the user's approval. Lessons from a task never edit the skill during that task.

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
