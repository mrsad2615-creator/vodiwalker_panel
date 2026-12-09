# v11.0 — the ladder gets longer, the instrument gets a face

Nine shots at 390 px (except 09, at 360 px), taken from the running preview at `:8080`
with seed `v_ufov 16 · r_rsvp 10 · t_zwnj 4 · b_logic 7 · b_nback 16`.

| # | Shot | What it shows |
|---|---|---|
| 01 | `01_path_36.png` | the path map: 6 phase segments per protocol, 6 stages inside each, gate caps |
| 02 | `02_arena_nback.png` | Dual N-Back mid-run: accent-lit cell, corner-ticked board, symbol timeline |
| 03 | `03_arena_typing.png` | the typing keybed: two text runs, one caret, no broken Persian joins |
| 04 | `04_arena_ufov.png` | the arena shell at stage 17: plate, three dials, delta line, field, telemetry |
| 05 | `05_stage_sheet.png` | phase 3 sheet: five steps + the gate, each with its own delta sentence |
| 06 | `06_locked.png` | sequential lock: «مرحلهٔ ۹ هنوز قفل است — اول مرحلهٔ ۸ را کامل کنید» |
| 07 | `07_arena_pearl.png` | the same arena in Frosted Pearl |
| 08 | `08_path_en.png` | the path map in English |
| 09 | `09_arena_360.png` | the arena at 360 px |
| 10 | `10_arena_gabor.png` | Gabor orientation: real gratings, Δ badge, accent answer keys |
| 11 | `11_arena_math.png` | chained math with Persian digits and accent answer pads |
| 12 | `12_arena_corsi.png` | Corsi blocks on the shared accent surface |

## Before → after

| Element | v10.2 | v11.0 |
|---|---|---|
| Ladder | 25 stages (5 × 5), 775 total | **36 stages (6 × 6), 1116 total, 186 gates** |
| Phases | 5 | **6** — تسلط (Mastery) added before the verification |
| Path row | 25 loose dots in 5 boxes, names truncated | 6 phase segments × 6 hairlines, full names |
| Arena opening | a card floating behind 167 px of magic margin | **stage plate** — phase glyph, stage numeral, three dials, 36-cell rail |
| Stage context | one crowded chip overlapping the header | plate + a **one-sentence delta** of what changed |
| Instrument frame | flat grey card | accent-tinted glass, ruled top edge, corner marks, accent CTA |
| N-Back board | nine 56 px grey squares, `max-width:212px` | 68 px machined cells, corner ticks, accent fill + glow on the live cell |
| Typing prompt | one `<span>` per letter (broke Persian cursive, stray letter) | two text runs + a single caret at the boundary |
| Typing keybed | default focus ring on a bare textarea | inset field, accent caret, accent focus ring |
| Telemetry | none under the instrument | stage target · best score · runs |
| Answer surfaces | eight engines, eight different buttons | one accent language (edge, top rule, press physics) |
| Math numerals | Latin (4 + 10) | Persian (۴ + ۱۰), `bdi`-isolated |

## Gates

| Gate | Result |
|---|---|
| Smoke suite | 150 / 150 |
| axe — home, path, stage sheet, arena UFOV, arena N-Back, arena EN, arena pearl | 0 / 0 / 0 / 0 / 0 / 0 / 0 |
| eslint | 0 |
| stylelint | 0 |
| Console errors at 390 px | none |
| Migration v2 → v3 | `{schemaVersion:2, stages:{v_ufov:12}}` → `v_ufov 17`; 25 → 36; sessions rescaled |

## What the pixels caught

1. **The magic margin.** `.k-main > .k-card { margin-block: auto }` pushed the arena card 167 px
   down the screen — the "empty void" was a layout bug, not a design choice.
2. **A broken join.** Highlighting one Persian letter in its own span detaches it from its word:
   «ت» floated away from «مرکز». The prompt is now two runs, not one box per character.
3. **`[object Object]` in the footer.** `dg(runs)` on an array — now `dg(runs.length)`.
4. **A white CTA on an obsidian screen.** The accent gradient was layered over near-white; the
   action is now dark glass with the studio accent on its edge.
5. **Twelve cells per protocol, not six.** The rail CSS was pinned to `repeat(25, 1fr)`; the
   ladder is now 36 cells wide and still legible at 360 px.
