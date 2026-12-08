# HADAF · Preview v10.2 — 25 stages, 775 steps

Five named phases stayed; each was split into five measured steps.
**25 stages per protocol, 31 protocols = 775 stages, 155 gates.**

Design record: [`docs/STAGE_LADDER_25_FA.md`](../../docs/STAGE_LADDER_25_FA.md) ·
[`docs/FLAGSHIP_STANDARD_FA.md`](../../docs/FLAGSHIP_STANDARD_FA.md)

---

## 1. Why 25

Five stages described the *meaning* of the path but not its *difficulty*: three sessions
of «بنیاد» produced no visible movement, and the engine load only stepped at 2 / 4 / 6 / 8 / 10,
leaving nothing between the steps. Twenty-five stages give every session a place to land.

Difficulty is three dials, and at least one turns at every stage:

| dial | range | when it turns |
|---|---|---|
| engine load | 1–10 | in steps (25 stages over 10 rungs) |
| the protocol's own axis | 0–100 % | **every single stage** — shorter flash, nearer distractor, faster tempo |
| accuracy bar | 70–94 % | +1 per stage, +1 extra at every gate |

The bar ladder is monotone by construction: 70, 71, 72, 73, **75**, 75, 76 … 92, **94**.

### Gates
The fifth step of every phase is a gate: one point stricter, no help, no second attempt
in the same session. 155 gates in total; the twenty-fifth is the final verification
against the baseline the protocol started with.

---

## 2. What changed on screen

| Surface | Before | Now |
|---|---|---|
| the map | 155 nodes (31 × 5) | **775 stages** as 31 rows × 5 phase blocks of 5 ticks |
| a protocol's path | a flat list of 5 rows | **phase accordion**, only the phase you are in is open |
| anywhere progress is shown | 5 pips | a **25-cell rail** with a divider after every gate |
| the result screen | 5-node path | a **5 × 5 grid** of all 25 stages |
| tapping a stage | started it blindly | opens a **stage sheet**: load, bar, axis and what changes |

### The stage sheet
Five rows, one per step of the phase, each with its own number:
`بار ۶ · آستانه ۸۲٪ · محور ۵۰٪` and a sentence that says exactly what moved —
«همان بار و همان آستانه؛ محور پروتکل جلو می‌رود: ۵۴ درصد.»

### Data, not decoration
The home block, the deck, the map, the arena header and the result screen all read the
same three functions (`stageLoad`, `stageAxis`, `stageBar`), so no two screens can disagree
about how hard a stage is.

---

## 3. Migration

An existing user is not reset. `schemaVersion 1 → 2` maps **one old stage to one phase**
(cleared 3 → 15), lifts recorded session stages the same way, and recomputes engine loads.
A state that already speaks the 25-step scale is never multiplied twice.

---

## 4. Files

| # | File | What it shows |
|---|---|---|
| 01 | `01_map_775.png` | the map: 130 of 775, 22 gates passed, five blocks per row |
| 02 | `02_stage_sheet.png` | one phase opened: five steps, three dials each |
| 03 | `03_deck_rail.png` | the 25-cell rail inside the studio deck |
| 04 | `04_path_accordion.png` | a protocol's path, grouped by phase |
| 05 | `05_arena_chip.png` | the arena header chip on stage 13 |
| 06 | `06_result_grid.png` | the result screen: all 25 stages as a 5 × 5 grid |
| 07 | `07_map_pearl.png` | Frosted Pearl twin |
| 08 | `08_map_en.png` | English / LTR twin |
| 09 | `09_map_360.png` | 360 px, no overflow |

---

## 5. Gates

| Gate | Result |
|---|---|
| Smoke suite | **150 / 150** |
| axe-core, 24 existing surfaces | **0 violations** |
| axe-core, new surfaces (map FA/EN/pearl, stage sheet, accordion) | **0 / 0 / 0 / 0 / 0** |
| eslint / stylelint | **0 / 0** |
| Console, every state | **none** |
| Weight (gzip) | css 33,138 B (+1.1 KB) · app 50,987 B (+1.4 KB) |

2.5 KB gzip for twenty more stages per protocol, five new surfaces and a migration.

---

## 6. What the pixels caught again

1. The bar ladder dropped after a gate (75 → 74) → rebuilt so it is monotone by construction.
2. «آستانهٔ سخت‌تر: ۸۲ → ۸۲ درصد» on tied stages → the tie is now explained by the axis.
3. The phase header showed the phase's first stage instead of its range → `11–15 از ۲۵`.
4. The 25-cell rail stretched to full width inside list rows → a 104 px hairline with 3 px cells.
5. Finished protocols said «مرحله ۲۵» → they say «نگهداشت» (maintenance).
6. The map's call-to-action clipped its own subtitle at three segments → two.
