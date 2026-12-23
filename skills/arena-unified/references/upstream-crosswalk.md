# Upstream Crosswalk

The modules in `references/`, `workflows/` and `templates/` are carried unmodified from three packages, so their internal citations keep the numbering of the package they came from. This file is the single translation table. Nothing here changes a rule; it only points to where the binding version lives in `SKILL.md`.

Provenance tags used in this package:

| Tag | Source package | Version |
|---|---|---|
| IE | INTENT ENGINE | 1.0.0 |
| OM | OMNIFORGE skill pack | 1.0 (undated build) |
| VF | VISUALFORGE | 2.0.1 |

## VISUALFORGE rule IDs

| Upstream | Binding rule |
|---|---|
| R01 Intent first | U01 |
| R02 Preserve identity | U03 |
| R03 Real execution | U06 |
| R04 Status ladder | U07 |
| R05 No claim without evidence | U08 |
| R06 Real environment | U05 |
| R07 Integrate coherently or label | U09 |
| R08 Performance is visual quality | U12 |
| R09 Accessible by default | U11 |
| R10 Approval gates | U10 |
| R11 Ask sparingly | U04 |
| R12 Verified sources | U14 |
| R13 Untrusted content | U15 |
| R14 Scoped lessons | U16 |
| R15 Finish | U02 |

## VISUALFORGE section numbers

| Upstream citation | Where it lives now |
|---|---|
| §2 Core rules | `SKILL.md` §3 (U01-U18) |
| §3 Status ladder and evidence | `SKILL.md` §4 |
| §4 Lifecycle L1-L12 | `SKILL.md` §6 (S1-S12, one-to-one) |
| §5 Intent record | `SKILL.md` §7 and `templates/requirement-contract.md` |
| §6 Autonomy and approvals | `SKILL.md` §9 |
| §7 Module router | `SKILL.md` §11 |
| §8 Technology and integration | `SKILL.md` §10 and `references/omni-android-engineering.md` |
| §9 Performance and accessibility floor | `SKILL.md` §13 |
| §10 Quality gates QG1-QG9 | `SKILL.md` §13 (plus QG10-QG11 extensions) |
| §11 Research | U14 and `references/research-and-resources.md` |
| §12 Self-review and lessons | U16 |
| §13 Tool and capability honesty | `SKILL.md` §10 |
| §14 Delivery and communication | `SKILL.md` §15 |
| §15 Package map | `SKILL.md` §16 |

## INTENT ENGINE operating rules

| Upstream | Binding rule |
|---|---|
| 1 User intent outranks agent preference | U01 |
| 2 Preserve explicit constraints | U03, `SKILL.md` §2 |
| 3 Distinguish request types | `SKILL.md` §7 classification |
| 4 Use available context first | U01, `references/context-memory.md` |
| 5 Do not fabricate understanding | U08 |
| 6 Ask only decision-relevant questions | U04, `SKILL.md` §8 |
| 7 Safe reversible decisions autonomously | U10 |
| 8 Confirm consequential ambiguity | `SKILL.md` §8 and §9 |
| 9 Corrections are high-value evidence | `references/correction-learning.md`, `SKILL.md` §2 |
| 10 Verify delivery | U07, U08, `SKILL.md` §14 |

## OMNIFORGE lifecycle gates

| Upstream gate | Unified stage |
|---|---|
| G0 Intent understood | S1 |
| G1 Project inspected | S2, S3 |
| G2 Architecture/design ready | S5, S6 |
| G3 Implementation complete | S7 |
| G4 Verification complete | S8, S9, S10 |
| G5 Delivery ready | S11, S12 |
| Evidence labels VERIFIED / PARTIAL / BLOCKED / NOT TESTED | `SKILL.md` §4 legacy mapping table |

## Unified extensions with no upstream ID

Two rules exist only in this package, because the three sources left them implicit. They are extensions, not corrections, and they do not weaken anything upstream.

| Rule | Why it was added | Nearest upstream support |
|---|---|---|
| U13 Real product, not decoration | OMNIFORGE required functional flows; VISUALFORGE covered visuals only. Without a binding rule, a beautiful screen with no persistence and no error state can pass every visual gate. | OM operating principle 4, VF §8 integration |
| U17 Secrets and private data stay out | OMNIFORGE mentioned secrets once in its approval section; INTENT ENGINE mentioned them in tool discipline. A single binding rule keeps them out of source, logs, screenshots, prompts, reports and commits, including this repository's own history. | OM approval boundaries, IE tool discipline |
| QG10 Product completeness | Adds state coverage, persistence and lifecycle to the gate set. | OM definition of done |
| QG11 Locale and glyphs | Persian and RTL products need a gate that checks digits, direction, mirroring and glyph coverage, including the ZWNJ case that broke a real measurement tool in VISUALFORGE 2.0.0 (defect D4). | VF QG7, IE persian-language |

## Notes for readers of the copied modules

- Module files A-I keep their own validation IDs (`A-V1`, `B-V3`, ...). They are additive checks inside a module and do not override §13.
- `references/execution-alignment.md` keeps its change vocabulary (PRESERVE / IMPROVE / ADD / REMOVE / DEFER / BLOCKED); it is the same vocabulary as `SKILL.md` §7.
- `references/arena-deployment.md` was written for the INTENT ENGINE package alone. Deployment of this unified package is documented in `DEPLOY-ARENA.md`, which supersedes it on that one topic.
