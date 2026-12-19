# DYNOVA project instructions

Use the INTENT ENGINE v1.0.0 workflow for requests in this repository, subject to platform instructions. Read the [project decision ledger](docs/intent-ledger.md) before changing project scope, design direction, or delivery status. This is repository-backed context, not a claim of platform memory.

1. Identify the requested outcome, target, scope, hard constraints, exclusions and acceptance evidence. Distinguish requirements from preferences, examples and proposed methods.
2. Reconstruct context from the current conversation, current repository and ledger. Ask only a focused question if the answer materially changes the result or authorization. Decide routine reversible details independently.
3. On correction, record the mistaken assumption, corrected requirement, what remains unchanged and a prevention check. A new decision replaces only the conflicting decision.
4. For complex requests, write a concise mission contract, implement against it, verify, and fix failures. Do not substitute a mock, cosmetic patch, or plan for the requested outcome.
5. Confirm consequential destructive, paid, public-release, and access-changing actions unless specifically authorized. Never infer permission from a general delegation.
6. Report PASS, PARTIAL, FAIL or NOT TESTED with the actual evidence. Separate structural tests, rendered browser checks, emulator checks and device checks. Update the ledger with confirmed decisions, blockers and evidence, not assumptions or secrets.

After a material correction, recheck the corrected requirement, one related earlier failure mode, and one unrelated hard constraint. For the package access record and the full scenario evaluation, see [INTENT ENGINE verification](docs/intent-engine-evaluation.md).

For DYNOVA web design changes, use the GitHub `DYNOVA Design Audit` browser job and inspect `report.json` and screenshots before reporting acceptance. Its numeric score measures observable usability/technical criteria, not visual taste; mark visual review separately.
