# Stages and quality gates

The project was built in eleven stages with seven gates. Each row states what the stage produced and
whether its gate is satisfied **in this environment**.

| Stage | Scope | Output | Gate | Status here |
| --- | --- | --- | --- | --- |
| 0 | Environment and tooling audit | tool probe, network probe, font sourcing, syntax tool | A: toolchain known | met |
| 1 | Foundation | Gradle scaffold, manifest, resources, bilingual strings | B: resources consistent | met (177/177 string parity) |
| 2 | Design system | palette, typography, brand vectors, components | C: tokens centralized | met |
| 3 | Domain core | time, text, RNG, statistics, models, metric registry | C: no UI dependency | met |
| 4 | Exercise runtime | contracts, session engine, four laboratories | D: trial loop invariants | met by inspection and by unit-test source; not executed |
| 5 | Science registry | 19 references, catalog claims, reading library, seeder | E: no invented citation | met (citations cross-checked by script) |
| 6 | Persistence | 19 entities, DAOs, database, schema export config | F: append-only trial log | met in code |
| 7 | Security and backup | PBKDF2, AES-GCM, container, preview, merge | F: no plaintext secret | met in code |
| 8 | Measurement and adaptation | calculator, R0–R6, assessment comparability | D: explainable decisions | met in code, arithmetic verified independently |
| 9 | Presentation | theme, components, 11 screens, view models, navigation | G: usable flow | wired; never rendered |
| 10 | Documentation and release | 16 documents, tests, tools, release config | G: honest handover | met |

## Gate definitions

- **A — toolchain known.** The limits of the environment are written down before any code is written,
  so no later claim contradicts them.
- **B — resources consistent.** Every string exists in both languages; no hard-coded user-facing
  English in layout code where a resource exists.
- **C — tokens centralized.** Colours, type, spacing, and motion come from `ui/theme`. No screen
  defines a colour literal.
- **D — invariant preserved.** Raw events are immutable; one response per stimulus; a metric that
  cannot be computed is absent; a decision stores its rule id.
- **E — no invented citation.** Every cited id is defined in the asset, has a DOI or an ISBN, and the
  internal policy entry is never used as evidence.
- **F — data is protected.** No plaintext passphrase on disk, no destructive migration, no permission
  beyond what the platform needs.
- **G — honest handover.** The delivered state is described in `TEST_RESULTS.md` without a claim that
  was not executed.

## What the build machine has already done

The debug build and the unit tests ran on GitHub Actions and passed; see `TEST_RESULTS.md` for the run
identifier and for the seven findings of the first compile. Stage 8 and stage 9 therefore have an
empirical result, not only an inspection.

Still outstanding before this can be called finished: `lint`, the Room schema export committed, one
session of each laboratory completed on real hardware, and release signing.
