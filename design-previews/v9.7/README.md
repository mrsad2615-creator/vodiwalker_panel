# HADAF · Preview v9.7 — adaptive difficulty ladders (per protocol)

Every number here comes from real tooling installed from npm and run against the
live preview at `http://127.0.0.1:8080` (Chromium via Playwright, Lighthouse 13,
axe-core, stylelint, eslint 8). Nothing is estimated.

---

## 1. The problem this round solves

Until v9.6 the level was a single blunt number: every protocol stepped up by the
same amount on the same rule, and the arena looked identical at L1 and L9 for
most drills. That fails the actual training goal — *when a stage is cleared, the
next stage has to get harder **along the axis that this paradigm cares about***.

v9.7 replaces that with a per-protocol adaptive ladder.

## 2. The staircase rule (Levitt, 1971 — 2-down / 1-up)

`commitCompletedSession()` now runs a real staircase instead of a threshold bump:

| Session outcome | Effect on the rung |
|---|---|
| clean (accuracy ≥ 84 % **and** score ≥ 76) | `streak++` — the **second consecutive** clean session raises the rung by 1 |
| weak (accuracy < 58 %) | rung − 1 |
| anything else | hold, streak resets |

Properties this gives us:

* **Convergence, not drift.** 2-down/1-up converges on the load a trainee clears
  ~70 % of the time, which is the classic psychophysical target for training.
  A one-session bump overshoots and then yo-yos.
* **Peak memory.** `pad.peak` keeps the highest rung ever reached, so the `pace`
  value (`clamp((peak − 2) / 8, 0…1)`) never collapses when the trainee has a bad
  day.
* **Reps.** `pad.reps` counts executed sessions per protocol and is surfaced next
  to the rung badge (`×12`) so the ladder is auditable, not decorative.

Verified with a scripted probe driving `commitCompletedSession` on `b_flanker`:

```
L3 → clean #1  HOLD (streak 1)
   → clean #2  UP   4
   → clean #3  HOLD (streak 1)
   → clean #4  UP   5
   → weak      DOWN 4
   → mid       HOLD
diffOf('b_flanker') = { level: 4, reps: 6, pace: 0.375 }
```

### Rung names

`بسیار ساده · ساده · پایه · متعادل · چالشی · فشرده · پیشرفته · خبره · نخبه · حد نهایی`
(`very easy · easy · base · balanced · challenging · dense · advanced · expert · elite · ceiling`)

## 3. What actually changes at each rung — per protocol

`diffOf(exId)` is read once per arena (`const D = diffOf(ex.id)`) and each engine
maps it onto **its own** axis. This is the part that makes the escalation feel
designed rather than numeric:

| Protocol | Escalation axis |
|---|---|
| UFOV (v_ufov) | flash duration 185 → 45 ms, eccentricity ring widens with `pace` |
| MOT (v_mot) | 3 → 5 targets, 8 → 11 stimuli, drift speed rises |
| Visual search (v_search) | set size 4 → 7 columns, distractors crowd toward the target angle (108° → 30°) |
| Crowding (v_crowd) | same field, denser flankers, target loses contrast |
| Gabor (v_gabor) | orientation Δ 12° → 1.5° |
| Corsi (b_corsi) | span 3 → 8 cells |
| Typing sprint (t_sprint) | prompt length cap per rung |
| RSVP (r_rsvp) | 295 → 567 WPM presentation rate |
| Flanker / Go-No-Go (b_flanker) | incongruent rate, no-go rate and hold time all rise |
| Stroop (b_stroop) | share of incongruent trials rises |
| Rule switch (b_switch) | switch probability + clock speed |
| Chained math (b_math) | operand width rises, then 3-term expressions appear |
| N-Back (b_nback) | n-level from `level / 2.6` (1 → 3-back) + faster cadence |
| CPT (b_sustained) | event rate rises, target rarity rises, total trials 9 → 13 |

Every ladder is continuous across all ten rungs — no jumps, no dead rungs.

## 4. How the ladder is shown to the user

Nothing about the escalation is hidden behind a settings screen.

* **Briefing sheet — `.ladder` block.** An ascending 10-step staircase
  (`height: 7px → 26.8px`), with `done / now / next` states, the rung name, a
  `×reps` counter, a foot line that states the exact rule and — when the trainee
  is one clean session away — names the rung they will land on
  (*«یک جلسهٔ تمیز تا L8»*), plus an explicit **difficulty-axis** row
  (*«محور سختی این پروتکل: سهم ناهمخوان بیشتر»*) so each protocol's own escalation
  is legible. The manual slider is retained as an override and repaints the
  whole block live.
* **Arena header — `.diff-chip`.** Ten pips + `L7` + rung name, in a separate
  meta row under the instruction so it never squeezes the prompt (verified at
  390 px with a 3-line Persian instruction).
* **Result card — `.rl-climb`.** After a session the card shows either the
  two-slot climb meter (*1/2 to L8*), or, on a promotion, what just got harder
  (*«سخت‌تر شد: سهم ناهمخوان بیشتر»*). This closes the loop: the user sees the
  cause, not just a number.

## 5. Gates (re-run after every change in this round)

| Gate | Result |
|---|---|
| Lighthouse 13 (mobile 390×844), 4 runs | **100 / 100 / 100 / 100** every run |
| axe-core (7 screens + briefing dark / pearl / EN + 2 arenas) | **0 violations** |
| smoke suite | **150 / 150** |
| stylelint (standard config) | **0 problems** |
| eslint 8 (`no-undef`, `no-dupe-keys`, `no-unreachable`, `no-fallthrough`) | **0 errors** |
| `node --check` on every source file | pass |
| arena screenshots (both themes + EN), page errors | 12 / 12, **0 errors** |

Remaining non-perfect Lighthouse *audits* are informational only
(`unused-css-rules`, `unused-javascript` for the lazy engine chunk,
`max-potential-fid` 0.89) — the four category scores are 100.

## 6. Bugs found and fixed while verifying at high rungs

Screenshots were taken with every protocol forced to L1 and L9, not just L3, and
that exposed real defects:

* **Flanker no-go glyph** rendered as an invisible `■` character → replaced with
  an inline SVG square (same fix class as the v9.5 CPT glyph).
* **Arena header collision** — the difficulty chip stole width from the prompt,
  truncating Persian instructions to two clipped lines. Header now splits into
  instruction row + meta row.
* **Rung label overlap** in the chip (`L1بسیار ساده`) at narrow widths → the
  chip keeps a 24 px row, `nowrap` on the label, and the prompt gets the full
  line back.
* **7-column search grid overflowed the card** at L9 → chip height scales
  (41 → 34 px) and the grid is capped.
* **Result card showed the rung above the one just reached** (`to L9` right after
  promoting to L8), and the climb meter was empty on a promotion → promotion now
  shows the axis that just got harder.
* **Duplicate `border` declaration** on `.tr-start` (stylelint) → removed.

## 7. Files

* `.preview/app.js` — staircase in `commitCompletedSession`, `ladderOf`, `diffOf`,
  `nextRung`, `rungLabel`, `LADDER_AXIS` / `ladderAxis`, ladder briefing block,
  result-card climb meter.
* `.preview/engines.js` — `diffChip()`, two-row `arenaHead(…, exId)`, and
  per-engine difficulty seeding in all 14 engines (CPT rebuilt with SVG glyphs).
* `.preview/styles.css` — V9.7 blocks: `.diff-chip`, `.ladder*`, `.rl-climb*`,
  `.cpt-svg`, with full pearl-theme parity.
* `design-previews/v9.7/*.png` — 12 delivery screenshots at real ladder states.
