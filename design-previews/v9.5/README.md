# HADAF · Preview v9.5 — instrument-grade training & chart system

Every number in this report comes from real tooling installed from npm and run
against the live preview at `http://127.0.0.1:8080` (Chromium via Playwright,
Lighthouse, axe-core, stylelint, eslint). Nothing is estimated.

---

## 1. What changed in v9.5

### 1.1 Arena instrument system (all 31 protocols)

Every drill now renders through one shared kit (`ARENA KIT` in `engines.js`)
instead of ad-hoc markup:

| Primitive | Purpose |
|---|---|
| `arenaHead(label, step, total, right)` | instruction line + live progress instrument |
| `arenaPips(step, total)` | 16-tick **sweep dial**: lit tick ring, arc that fills, `n/total` fraction — replaces the old row of dots |
| `instrFace(size, inner, cls)` | bezelled glass instrument face with rotating sweep |
| `tickRing`, `fieldRings`, `fixation` | calibrated reticles and fixation crosses |
| `metricStrip` | live readouts (word N/total · progress · effective WPM) |
| `flashNode`, `arenaFlash(host, ok)` | stimulus emit ring + answer feedback |

Rebuilt stimulus surfaces (before → after):

* **Stroop** — plain ghost buttons → stimulus card that *becomes* the light
  source for the ink colour (`--ink`, `--ink-rgb`), animated scan line, glowing
  word, colour-chip answer buttons with per-option radial wash.
* **Flanker / Go-NoGo** — text arrows → true SVG arrows in a glass stage,
  central arrow in a raised key cap, `■` no-go state, flanker congruency classes.
* **Rule Switch** — flat well → rule strip with a "switched" flash and rotate
  icon, twin-layer numeral plate (ghost numeral behind the live one).
* **Chained Math** — plain well → expression plate with scan sweep and numeric
  option keys in tabular figures.
* **Syllogism** — one grey well → premise/conclusion card with a hairline
  "therefore" divider, verdict badge, streak counter, two option cards with
  icon + label + sub-label, analysis panel.
* **CPT** — text pair → dual-channel stage (glyph ∘ separator ∘ digit), target
  state ignition, scan sweep, false-alarm line in the breakdown.
* **N-Back** — symbol characters → **vector marks** (diamond / triangle / circle
  / square), micro-dot idle cells, lit cell with radial gradient + emit ring,
  `1-back / 2-back / 3-back` segmented control, and a **run timeline** that
  records the glyph of each completed step.
* **RSVP reading** — rebuilt stream frame: focal guide, hairline, progress bar,
  WPM slider, effective-WPM metric strip.

### 1.2 Result card (session summary)

270° SVG gauge with tick ring and animated value arc, signed delta vs the
previous field score, a 6-slot history spark, breakdown well, and a QUEST+
adaptation strip with `UP / DOWN / HOLD` tag and icon buttons. All numerals are
`direction: ltr`; Persian text stays `rtl`; `L3 → L4` and `RESULT` are isolated
so they never reorder.

### 1.3 Training hub (تمرین) — one tap, no rabbit holes

Navigation used to be *hub → field → protocol deck → briefing → arena*: four
taps before a single rep. The training tab is now a **single screen**:

* **Continue banner** — the weakest/oldest drill, launched with one tap.
* **Field switch** — the four big field buttons *filter the list in place*
  instead of pushing a new screen. Default scope = your weakest field, so the
  list is 7–9 rows instead of 31 ("همه" expands it).
* **Protocol rows** — flat, text-led: play key starts the drill **immediately**,
  the score dial / info icon opens the briefing sheet (now optional, never on
  the critical path). Last-session score is drawn right on the row.
* **Today's picks** — five curated drills, each one tap.

Result: **1 tap** from the training tab to a running drill (was 4).
Every legacy entry point (home studio cards, result-card action, command
palette) now funnels into the same tab, so the old nested screens can no
longer be reached by accident.

* **Field band** — four proportional segments lit by each studio's score.
* **Studio cards** — engraved **micro-dial** (24 ticks + 270° arc, animated),
  medallion, area sparkline with gradient fill and endpoint node, honest delta
  (`new` until two scored sessions exist), drill count, arrow affordance.
* **Protocol deck** — numbered rows, description, per-protocol last-score dial
  (or `new` tag), a 10-segment difficulty ladder with lit cells, and
  `last / best` metadata with Spec + Start actions.
* **Briefing sheet** — emblem with dashed rotating ring, paradigm + tag row,
  three-stat split plate (sessions / level / field index), difficulty slider
  with a 10-cell scale, transfer-scope note, and a launch bar with duration.

### 1.4 Charts

* Trajectory chart: gradient stroke, gaussian glow, area mist, y-axis labels,
  larger hit targets, selection halo, live cursor.
* Domains: per-field **bespoke chart glyph** (rings / wave / area / radar).
* Analytics + home section heads now use the chart glyph family.

### 1.5 New icon family (12 bespoke chart glyphs)

Drawn to the same 24×24 grid and 1.75 px optical weight as the Lucide set so
they sit beside it without a change in voice:
`ch-spark`, `ch-gauge`, `ch-bars`, `ch-radar`, `ch-heat`, `ch-area`,
`ch-scatter`, `ch-rings`, `ch-stack`, `ch-step`, `ch-wave`, `ch-trend`.

---

### 1.6 Interaction ladder (measured with Playwright clicks)

| Path | Before | Now |
|---|---:|---:|
| Training tab → drill running | 4 taps | **1 tap** |
| Home studio card → drill | 4 taps | **2 taps** |
| Result card → next drill | 3 taps | **1 tap** |
| Switch field → see its drills | 3 taps | **1 tap** |

## 2. Lighthouse — mobile 390×844, simulated throttling

| Run | Performance | Accessibility | Best Practices | SEO |
|-----|------------:|--------------:|---------------:|----:|
| 1   | 100 | 100 | 100 | 100 |
| 2   | 100 | 100 | 100 | 100 |
| 3   | 100 | 100 | 100 | 100 |
| 4   | 100 | 100 | 100 | 100 |
| 5   | 100 | 100 | 100 | 100 |
| 6   | 100 | 100 | 100 | 100 |
| 7   | 100 | 100 | 100 | 100 |

Stored run: **FCP 1.5 s · LCP 1.5 s · TBT 30 ms · CLS 0 · SI 1.5 s**
(measured against the local dev server, which serves uncompressed-to-gzip
per-request; the production figures were 0.8 s in v9.4).

Remaining non-perfect audits are informational only (`unused-css-rules`,
`unused-javascript` — the lazily-loaded engine chunk, `max-potential-fid` 0.98).

## 3. axe-core (WCAG 2.1 A + AA + best practice)

| Screen | Violations |
|--------|-----------:|
| home | 0 |
| labs (v9.5 hub) | 0 |
| battery | 0 |
| analytics | 0 |
| more / planner | 0 |
| pearl theme + English | 0 |
| studio deck | 0 |
| briefing sheet | 0 |
| arena — stroop | 0 |
| arena — syllogism | 0 |
| arena — CPT | 0 |
| arena — N-Back | 0 |
| arena — RSVP | 0 |
| arena — UFOV | 0 |

**Total: 0 violations across 14 surfaces.**

## 4. Static analysis

| Tool | Result |
|---|---|
| stylelint (standard config) | **0 problems** |
| eslint 8 (`no-undef`, `no-dupe-keys`, `no-unreachable`, `no-fallthrough`, …) | **0 errors / 0 warnings** |
| html-validate | 0 errors on the app shell |
| `node --check` on every source file | pass |

## 5. Functional suite

| Suite | Result |
|---|---|
| smoke (navigation, state, controls, i18n, themes) | **150 / 150** |
| protocol launch (31 engines) | 31 / 31 |
| arena screenshots, both themes + EN | 16 / 16 with **0 page errors** |

## 6. Payload (gzip)

| Asset | Size |
|---|---:|
| `styles.min.css` | 16.5 KiB |
| `app.min.js` | 30.7 KiB |
| `engines.min.js` (lazy chunk) | 15.0 KiB |
| `catalog.min.js` | 14.9 KiB |
| `catalog-core.min.js` | 4.0 KiB |
| `index.html` | 4.6 KiB |

## 7. Bidirectional-text audit

Fixed this round: `2-گام` → `2 گام`, `Back-2 شروع` → `شروع 2-Back`,
`L3→L4` split across the tag, `RESULT · آزمایشگاه` order, `QUEST+ · سطح 3`
(now `سطح 3` + `QUEST+` chip), dial percentage mirroring (`direction: ltr`),
`512&nbsp;ms` non-breaking pairs, metric units split from their values.

## 7b. Superseded by v9.7

The single global difficulty bump described above is replaced by **per-protocol
adaptive ladders** (2-down/1-up staircase, each engine escalating along its own
axis). See `design-previews/v9.7/README.md`.

## 8. Files

* `.preview/engines.js` — ARENA KIT + 14 rebuilt engines
* `.preview/app.js` — hub, deck, briefing, result card, charts, icons
* `.preview/styles.css` — V9.5 blocks incl. full pearl-theme parity
* `.preview/catalog-core.js` — 12 bespoke chart glyphs in the icon map
* `design-previews/v9.5/*.png` — 16 delivery screenshots
