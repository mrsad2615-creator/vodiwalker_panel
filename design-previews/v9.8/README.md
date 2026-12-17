# HADAF · Preview v9.8 — whole-product visual rebuild

This round is not a component patch. Every screen and every sub-component of the
app was re-drawn against a single design brief derived from professional sources,
then re-verified surface by surface. 34 screenshots in this folder were captured
from the live build at `http://127.0.0.1:8080` (Chromium 390×844 @2×, Playwright);
every number below was produced by the tooling, not estimated.

---

## 1. The brief (what was researched, and what it changed)

| Source | Rule adopted | Where it landed |
|---|---|---|
| cleanchart.app — data-dashboard design | 5-second rule; one metric per card; sparkline under the KPI; always give context (target/period/trend) | hero card, studio mini-cards, arena result |
| opendatawr.ca — dashboard widgets 2026 | gauges are the first thing to cut, keep **one** health gauge per screen; sparkline-per-row is the quiet workhorse; right-align numbers | one dial on home / labs / result; every other screen uses bars |
| zoho analytics | three zones: 2–4 headline KPIs → context chart → detail table; **one** accent for the most important number | battery, insights, planner |
| designyourway — mobile | stack in strict priority order; consistent radius/shadow; hierarchy by size+weight+position, not colour | all cards |
| colorhero — UI trends 2025 | layered greys over borders; one accent; near-black not #000; glass only on floating docks; 4.5:1 | tokens, dock, sheets |
| NN/g — cognitive load | “one thing per page”, named progress, estimated time up front | the 4-stage baseline assessment |
| screensdesign — onboarding progress | show position as *named stage + count*, never a percentage that can stall | `.bat-step` «۱/۴ · میدان دید» + 4-segment track |
| micro-interactions (timing/INP) | CSS-only motion, 100–200 ms feedback, exits faster than entrances | all new transitions (`--ease-spring`, 0.16–0.22 s) |

Two hard rules that came out of the research and are now enforced everywhere:

1. **One gauge per screen.** Home, labs, quests and the arena result each own
   exactly one circular instrument; every other metric is a bar, a bullet, a
   sparkline or a numeral. (opendatawr, zoho)
2. **Colour is never the only signal.** Every state is paired with an icon, a
   word or a shape: `▲ ▼ ±` for deltas, `فتح / در جریان` for badges,
   a dashed rule + legend for the period mean. (WCAG 1.4.1)

---

## 2. What changed, screen by screen

### Home
* Hero card re-cut: 104 px orbital gauge with a 60-tick bezel, band pill
  («متعادل و پایدار» + `±0` delta), a 7-bar week ribbon (today last, RTL-safe
  `direction`), an LTR 3-up stat strip (sessions / streak / logged minutes) and
  a 3-up progress trio with bullet bars. Focus minutes live in the trio and in
  the start bar, so the fourth stat was cut instead of repeating a number.
* Studio grid: `.studio-mini-card.v98` — domain glyph, 44×16 sparkline with a
  zero-baseline and faint dashed midline, protocol count, and an 18-point
  delta chip. Averages caption sits in the section head («میانگین ۸۲%»).
* Board density: the orphan `BOARD` micro-cap and three loose pills became one
  segmented control (`.bb-seg`) — the label moved into the control, so nothing
  floats.
* Coach line, focus CTA bar, habits rail and journal were re-styled and the
  mood picker was replaced by a **5-stop scale** (`.ms-track`, one filled cell
  + `—/100` readout) instead of five grey buttons. Each stop is 44 px tall with
  its own label and, in LTR only, an `A–E` key cap; «انرژی پایین / ذهن شفاف»
  anchors the two ends so the direction of the scale is never in doubt.

### Labs (training hub)
* Head card: mean %, plus a **per-domain spread panel** — four labelled bars
  with numbers and a «بیشترین فاصله ۱۱» footer. This replaced a 76 px radar
  whose four points were unreadable at phone scale. The duplicate 4-pill filter
  rail above the list was deleted: the four field tiles directly above it are
  already the filter, so one control now does one job.
* Resume banner, then a **field rail inside the list card** (`t-field-rail`) so
  the filter lives with the thing it filters; the `همه` chip only appears when
  a filter is active.
* Training rows: name, field, 10-pip adaptive rung + `L{n}`, 44×16 sparkline
  and a numeric score chip (`77%`) that opens the protocol briefing.

### Check-in / assessment
* Streak hero: the numeral stacks **over** its unit («روز پیوسته») at 2.75 rem,
  so the eye reads one number, not a line of mixed-direction text. The calendar
  is a **GitHub-style grid rebuilt as four labelled week rows** — each row is
  `caption · 7 day cells · n/7`; captions are relative («این هفته / هفته پیش /
  ۲ هفته پیش / ۳ هفته پیش»), the current day is outlined, and the weekly-load
  footnote carries the «کم … زیاد» legend.
* `k-cta-bar` start button, 4-step calibration ladder, and today's session
  timeline.
* **The assessment itself was rebuilt** (stages 1–4 + result): one task per
  screen, named progress `۱/۴ · میدان دید` with a 4-segment track, a live
  decimal timer chip, an exit affordance, 56 px stimulus cells, a 3.1 rem
  stimulus numeral with rule chips, a passage card with A/B/C/D key caps, and a
  result screen with a 92 px dial, four domain bars and a “next step” card.
  Vertical centring is per-screen (`#app-viewport.run-mode`), so a short task
  sits in the optical middle instead of the top third.

### Insights
* Field rail (All / Vision / Type / Read / Brain) with icons, matching the labs.
* Legend chips: solid dot = session score, dashed rule = period mean, plus a
  «لمس یا کشیدن» hint; the mean rule is drawn inside the SVG with its `avg`
  label.
* Divergence card: each field's bar grows from a shared zero line, signed value
  on the right, plus a **legend** (`| میانگین ۸۲ · — بالاتر · — پایینتر`) and a
  `σ 4` in the section head, isolated LTR so the symbol never jumps to the far
  side of the header in Persian.

### Plan / Quests / Library / Settings
* Four-tab rail with icons (`more-rail`).
* Plan: focus field picker, days slider with 10 ticks, mastery ring on quests.
* Quests: 88 % mastery ring, latest-achievement chips, and the badge wall
  rebuilt from a uniform 2-column grid of grey trophy cards into **grouped
  rows** — «فتحشده ۷» first, «در جریان ۱» second (dashed), each row with its
  own glyph, name, one-line condition and state chip. HADAF has exactly 8
  achievements; a 2-col grid was wasting half its area on empty cells.
* Library: search, a 5-cell domain segment, count + evidence legend, and
  protocol rows carrying the paradigm citation, evidence dot and `L{n}`.
* Settings: theme previews (now rendering real mini-layouts), font chips with
  live samples, header-name field, font-scale slider with a scale preview, and
  the vault card with export/reset.

### Studio (deck → briefing → arena → result)
* Deck cards: index, name, numeric last score, 2-line description clamped,
  10-pip rung row with `L{n}/10`, and info/start actions on a hairline footer
  (was: a 38 px dial per card, i.e. nine gauges on one screen).
* Briefing: kicker line `QUEST+ · بینایی · L4`, name, citation in small caps,
  then a **two-line paradigm block** — the acronym sits as an eyebrow chip
  (`UFO` / `UFOV`) with the label «پارادایم مرجع», and the paradigm's plain name
  gets its own full-width LTR line. It replaces a single strip where the
  acronym and the name were fighting for the same baseline. Then the 3-stat
  row, the adaptive ladder (10 rungs, axis label, manual slider) and the scope
  note.
* Arena: the peer-protocol pill row was replaced by a **dot switcher**
  (`.ab-switch`, active dot stretches to 16 px) so the instrument owns the
  screen; the instrument card carries its own gradient plate and takes the
  optical centre of the free height via `margin-block: auto` (auto margins,
  not `justify-content`, so a tall instrument still scrolls from its top
  instead of clipping). The same applies to the result card.
* Result: verdict dial (270° sweep, animated with `dialIn`), tier chip
  (Excellent ≥ 90 / Clean ≥ 78 / Consolidating ≥ 60 / Weak), signed delta vs
  the previous session, a 3-up KPI row (accuracy, mean latency, personal peak),
  a 6-session bar trend **with a dashed 80-point target rule and value label**,
  and the ladder block ending in two stacked actions.

---

## 3. Measured results

### Gates (all green)

| Gate | Result |
|---|---|
| Smoke suite | **150 / 150 pass, 0 fail** |
| axe-core (24 surfaces: 5 tabs × states, 5 assessment stages, 4 more-tabs, deck/briefing/arena/result, pearl, EN) | **0 violations** |
| Lighthouse 13 — performance / a11y / best-practices / SEO | **100 / 100 / 100 / 100** on warm runs (repeated passes); a cold run on the shared sandbox scores 99 from a 1.7 s FCP. a11y, best-practices and SEO never drop below 100 |
| eslint 8 (app, engines, catalog-core) | **0 problems** |
| stylelint (single stylesheet) | **0 problems** |
| Console errors while driving all screens | **none** |

### Weight (gzipped transfer)

| Asset | Raw | gzip |
|---|---|---|
| `styles.min.css` | 163,519 B | 28,146 B |
| `app.min.js` | 150,939 B | 42,755 B |
| `catalog-core.min.js` | 17,415 B | 4,347 B |
| `catalog.min.js` | 44 KB | — |
| `engines.min.js` (lazy) | 52 KB | — |

Lighthouse no longer flags any rendering-blocking or layout-shift problem;
the remaining “unused CSS 28 KiB” line is the app's 792 classes split across
one stylesheet — the whole UI is client-rendered, so the first paint exercises
a small subset by definition. It costs 0 score points.

### Design-system counters

* 207 pearl-theme overrides (`html[data-theme="frosted-pearl"] …`) — every new
  v9.8 class has a light-theme twin; no screen was left “dark-on-light”.
* 40 keyframes, all CSS-only; every new animation runs on `transform`/`opacity`
  (compositor-friendly, INP-safe).
* 17 new v9.8 CSS blocks appended in reading order (home → labs → check-in →
  assessment → insights → plan/quests/library/settings → studio → arena →
  result), so the file still reads top-to-bottom as a system.

---

## 4. Files in this folder

| # | File | Surface |
|---|---|---|
| 01–03 | `01_home_hero` … `03_home_journal_habits` | home: hero, studios, journal + habits |
| 04–05 | `04_labs_head` … `05_labs_list` | labs: spread panel, field rail, rows |
| 06 | `06_checkin_streak` | 4-week calendar + stats |
| 07–11 | `07_assess_stage1` … `11_assess_result` | the four assessment stages + result |
| 12–13 | `12_analytics_trajectory` … `13_analytics_divergence` | insights |
| 14–17 | `14_planner` … `17_settings` | the four “more” tabs |
| 18–21 | `18_studio_deck` … `21_result` | deck → briefing → arena → result |
| 22–29 | `22_pearl_home` … `29_pearl_result` | the same surfaces in **Frosted Pearl** |
| 30–34 | `30_en_home` … `34_en_quests` | the same surfaces in **English / LTR** |

Parity pass (this cycle): the English canvas no longer inherits Persian-only
content — journal stamps («Yesterday · 09:40», «2 days ago · 18:10») and tag
chips («Clear mind», «Eye fatigue») are localised from the stored entry, the
`A–E` key caps appear only in LTR, and Pearl gained real `.journal-dot` stops
(previously white dots on a white card) and correct journal dividers.

Note on the parity shots: the numbers differ slightly from the Persian set
because the probe drives real interactions (a completed assessment shifts the
blended scores by design — `score = round(prev × 0.5 + new × 0.5)`). That is
the staircase doing its job, not a layout difference.

---

## 5. Known trade-offs

* The timed stage and the result card are centred with auto block margins, not
  `justify-content: center`: a centred flex container with overflowing content
  puts its first line above the scroll origin and clips it. On very short
  viewports (< 620 px) the card therefore starts at the top and scrolls —
  deliberate, because the stimulus must never be clipped.
* The 4-week calendar gets its weekday header from `new Date()`, so the header
  rotates with the real day (س for today). The Farsi single-letter labels are a
  fixed table, because `Intl.DateTimeFormat('fa-IR', {weekday:'narrow'})` slices
  to ~2 chars and mangles RTL.
* `rsBreakParts()` parses the arena breakdown string for the result KPI row and
  de-duplicates it against the accuracy figure, so a protocol that reports only
  one stat still renders three cells (the third is the personal peak).
