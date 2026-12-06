# HADAF · Preview v9.4 — qualité & design report

Measured, not estimated. Every number below comes from real tooling installed
from npm and run against the live preview (`http://127.0.0.1:8080`).

## Lighthouse (mobile 390×844, simulated throttling)

| Run | Performance | Accessibility | Best Practices | SEO |
|-----|------------:|--------------:|---------------:|----:|
| 1   | 100 | 100 | 100 | 100 |
| 2   | 100 | 100 | 100 | 100 |
| 3   | 100 | 100 | 100 | 100 |
| 4   | 100 | 100 | 100 | 100 |

Core metrics on the stored run: FCP 0.8 s · LCP 0.8 s · TBT 27 ms · CLS 0 ·
SI 1.2 s. Baseline before this pass was 78 / 95 / 100 / 90.

## axe-core (WCAG 2.1 A + AA + best practice)

| Screen | Violations |
|--------|-----------:|
| home | 0 |
| labs | 0 |
| battery (assessment) | 0 |
| analytics | 0 |
| more / planner | 0 |
| focus sheet | 0 |
| arena | 0 |
| pearl theme + English | 0 |

## Static analysis

| Tool | Result |
|------|--------|
| `html-validate` (recommended preset) | 0 errors |
| `stylelint` (+ `stylelint-config-standard`) | 0 errors |
| `eslint` 8 (`eslint:recommended`) | 0 errors, 0 warnings |
| functional smoke suite | 150 / 150 pass |
| behaviour verification suite | 23 / 23 pass |
| rendering audit suite | 10 / 10 pass |
| every one of the 31 protocols launches its stage | 31 / 31 |

## What changed technically

**Delivery.** The document now carries a hand-tuned ~10.5 KiB critical-CSS block
(shell, hero, metrics deck, dock) so first paint needs no stylesheet request;
the full design system loads asynchronously and is cached immutably. The three
defer scripts sit in `<head>` so the preload scanner finds them in the first
packet. Code is split into `catalog-core` (metadata, icons, chime), `catalog`
(31 protocols, deferred), `app` (shell/screens) and `engines` (14 arena engines,
fetched on first studio visit). Server adds gzip, ETag/304, immutable caching,
CSP and RFC 8297 Early Hints.

**Fonts.** Vazirmatn shipped as a 236 KiB TTF and sat in the default stack,
costing 236 KiB on *every* load. It is now an 81 KiB WOFF2 subset that loads
only when the reader picks that face. All ten faces use `font-display: optional`,
so a slow font never blocks first paint and never shifts layout. Only the two
above-the-fold faces are preloaded.

**Layout.** Hero recomposed for RTL reading order (gauge anchors the start edge,
numerals sit on its baseline). Metrics deck rebuilt as hairline cells with a
shared baseline. Completed tasks keep WCAG-compliant contrast instead of fading
to `--ink-3`. Arena chrome yields to the timed task (rail hidden, stage centred,
card halo). Section-header system applied to every card including the journal.

**Charts.** Studio sparklines gained a modal-safe gradient fill and an animated
`pathLength` draw; the trajectory chart has dashed grid lines, a luminous stroke
and a gradient mist area under the curve. All chart colour derives from theme
tokens, so the pearl theme renders with real contrast instead of white-on-white.

**Correctness fixes found during the audit.** A leftover hard-coded
`#app-root{background:#050507}` defeated the pearl theme (header text was
`#09090C` on near-black, unreadable). The studio deck rendered empty and showed
"undefined / 100" when opened before the deferred catalog merged — now guarded
with a loading state plus a catalog-ready event. Bidi defects turned "82%" into
"%82" in the studios header, the analytics headline and both session summaries;
numeric tokens are now wrapped in `<bdi>`. The `fx-canvas` particle layer was
resizing during the click that opens a protocol, causing a 1.0 CLS; the backing
store is now fixed and sized once outside the shift window.

## Screens in this folder

`01-home` · `02-labs` · `03-battery` · `04-analytics` · `05-planner` ·
`06-studio-deck` · `07-pearl-theme` · `08-english`

The preview itself runs from `.preview/` (git-ignored, synced to
`.local/preview/`). Rebuild assets with `node .preview/build.js` after editing
`styles.css` or any `app.js`/`engines.js`/`catalog*.js` — the server serves only
the `.min` artefacts.
