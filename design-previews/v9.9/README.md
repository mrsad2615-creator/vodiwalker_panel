# HADAF · Preview v9.9 — the five-stage path

v9.8 settled the surface. v9.9 settles the **progression model**: an exercise is
no longer a free 1–10 "level" you can drag anywhere — it is a path of five
named stages that open one after another, and the fifth is a verification exam.

38 screenshots in this folder, captured from the live build at
`http://127.0.0.1:8080` (Chromium 390×844 @2×, Playwright). Numbers below come
from the tooling, not from estimates.

---

## 1. The model

| Stage | Persian | English | Engine load | Pass bar (acc · score) | Opens |
|---|---|---|---|---|---|
| ۱ | بنیاد | Foundation | `2 / 10` | `80% · 70%` | by default |
| ۲ | تثبیت | Consolidation | `4 / 10` | `82% · 74%` | stage 1 cleared |
| ۳ | تسریع | Acceleration | `6 / 10` | `84% · 78%` | stage 2 cleared |
| ۴ | ترکیب | Integration | `8 / 10` | `86% · 80%` | stage 3 cleared |
| ۵ | بررسی | Verification | `10 / 10` | `88% · 82%` | stage 4 cleared |

Rules that are now enforced in code, not in copy:

1. **Sequential unlock.** `stageOpen(id, n)` is `n <= cleared + 1`. A locked
   stage cannot be started by any path — row tap, deck button, arena peer dot
   or a typed call. The attempt returns a toast that names the exact bar
   («قفل است — برای باز شدن مرحلهٔ ۳، مرحلهٔ ۲ را با دقت ۸۴٪ تمام کنید»).
2. **Load always rises.** Each stage runs the engine at a fixed rung
   (`2, 4, 6, 8, 10`), so "harder" is a property of the stage, not of a slider.
   The manual 1–10 slider is gone; the only input is *which open stage*.
3. **One clean session clears a stage.** No more 2-down/1-up staircase with a
   hidden streak counter — the pass bar is printed on every stage row, and the
   result says exactly what was missed. There is no demotion: the frontier only
   moves forward. (The engines' internal load is still derived from the
   frontier, so the difficulty of a replay is stable.)
4. **Stage 5 is a check, not "more difficulty".** It re-runs the skill at the
   ceiling and, on pass, prints the distance travelled since the very first
   session of that protocol («از اولین جلسه ۸۹ ← ۹۴، ▲۵»). That is the answer to
   *did anything stick?* — a number the user earned, not a percentage of
   something they cannot see.
5. **Replays are honest.** Running a stage you already cleared logs
   `REPEAT` — «تثبیت ثبت شد» — and says the current stage is elsewhere, with a
   one-tap «برو به مرحلهٔ جاری».

State moved from `levels: {id: 1..10}` to `stages: {id: 0..5}` (cleared count),
with `levels` kept as the *derived* engine load. `migrateStages()` folds any
v9.8 state forward (`round((level − 2) / 2)`), so nobody loses progress.

---

## 2. What changed on each screen

**Briefing** — the 10-rung ladder strip, its slider and the `L4` chip are
replaced by `.spath`, a vertical path:

* a connector spine drawn through the mark column, solid behind cleared stages;
* per stage: mark (check / number / lock), name, one-line goal, `سختی ۴ از ۱۰`,
  a best-vs-bar meter with the pass bar as a tick, a state chip and the best
  score recorded on that stage;
* the exam is a **squircle**, never a circle, so it does not read as "one more
  stage";
* tapping an open stage selects it (`aria-pressed`), tapping a locked one
  explains the bar;
* footer: the protocol's difficulty axis and how many sessions are logged;
* CTA: «شروع مرحلهٔ تسریع» + `۸۴٪ · ۳ دقیقه`; when a cleared stage is selected a
  note offers «برو به مرحلهٔ جاری».

**Arena** — the bar chip carries `مرحله ۳ از ۵ · تسریع` (RTL-correct inside a
forced-LTR bar), and the engine's own difficulty chip shows the stage instead of
`L6`.

**Result** — the old ladder block is now a stage verdict: title, reason,
**five-segment stage track** (cleared ✓ / current ringed / locked),
a bar-vs-threshold strip when the stage failed, the growth strip on a passed
verification, and the next step («مرحلهٔ ترکیب باز شد — …»). The two actions are
«تکرار همین مرحله» and «همه تمرینها».

**Labs, deck, picks, corpus, top bar, monograph** — every `L4 / ۱۰ سطح` string
became `مرحله ۲`: five stage pips (filled / ringed / faint, exam squared) plus
`مرحله ۲ از ۵`. Deck cards gained «آمادهٔ بررسی» when the exam is unlocked and
«کامل» once it is passed.

---

## 3. Two bidi findings worth keeping

Both were caught by 3× crops, not by eyeballing the full screen:

* **`۳/۵` inverts.** Inside an RTL run, a slash fraction renders as `۵/۳`.
  Fixed with `stageFrac()` → «۳ از ۵» in Persian, `3 / 5` in English.
* **`۸۴٪` inverts too**, but only as bare text. Wrapped in
  `<span dir="rtl">` the sign sits after the digits (correct Persian order);
  inside sentences the word is used («دقت ۹۱ درصد»), which needs no bidi
  scaffolding at all. `pctCell()` now owns every inline percentage.

A third, older trap: `.ab-peer` is `direction: ltr` by design (field + peer
dots), so the stage chip inside it got its own `dir`.

---

## 4. Measured results

| Gate | Result |
|---|---|
| Smoke suite (150 steps incl. all 31 protocols, briefings, arenas) | **150 / 150 pass, 0 fail** |
| axe-core (24 surfaces, FA + EN + Pearl) | **0 violations** |
| eslint (app, engines, catalog-core) | **0 problems** |
| stylelint (single stylesheet) | **0 problems** |
| Console errors while driving every new surface | **none** |

One axe regression was introduced and fixed in the same pass:
`label-content-name-mismatch` — the stage button had an `aria-label` that did
not contain its visible text. The label was removed; the visible content is the
accessible name, and `aria-disabled` now marks locked stages.

Weight (gzip): `styles.min.css` 30,194 B · `app.min.js` 45,220 B ·
`catalog-core.min.js` 4,347 B. The stage path adds ~2.4 KB CSS and ~1.5 KB JS
gzipped; the whole progression model replaced the old ladder block rather than
sitting beside it.

---

## 5. Files

| # | File | Surface |
|---|---|---|
| 01–03 | `01_home_hero` … `03_home_journal_habits` | home |
| 04–05 | `04_labs_head`, `05_labs_list` | labs (stage pips in rows) |
| 06–11 | `06_checkin_streak` … `11_assess_result` | check-in + 4-stage baseline |
| 12–13 | `12_analytics_trajectory`, `13_analytics_divergence` | insights |
| 14–17 | `14_planner` … `17_settings` | plan / quests / library / settings |
| 18–21 | `18_studio_deck` … `21_result` | deck → briefing → arena → result |
| 22–29 | `22_pearl_home` … `29_pearl_result` | the same, Frosted Pearl |
| 30–34 | `30_en_home` … `34_en_quests` | the same, English / LTR |
| 35 | `35_stage_path` | the full path: 4 cleared + the exam as the current stage |
| 36 | `36_stage_cleared` | a cleared stage: track, unlock line |
| 37 | `37_verification_passed` | the exam passed: whole path, growth since session 1 |
| 38 | `38_en_stage_path` | the path in English |

The probe drives real sessions, so the numbers in 19–38 are the staircase
working (`score = round(prev × 0.65 + new × 0.35)`), not a mock.

---

## 6. Trade-offs

* The path is five rows tall (~500 px at 390 px). It is the point of the screen,
  so it may push the CTA below the fold on a short viewport; the CTA is still the
  last thing in the card and the arena is one tap from the stage rows.
* Locked stages stay fully legible (they are readable goals, not secrets) but
  are `aria-disabled` and never start a session.
* No demotion path: a failed session holds the frontier. The scientific
  argument for easing load exists, but a public "you dropped a stage" signal
  punishes an off day; the load itself is what eases.
