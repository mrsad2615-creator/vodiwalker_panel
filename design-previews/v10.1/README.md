# HADAF · Preview v10.1 — the map of the whole programme

v10.0 answered «what do I do now?». This one answers the question underneath it:
**where am I, and how much is left?** 31 protocols × 5 stages = **155 nodes**, on one
screen, in one glance.

The reasoning behind it: [`docs/FLAGSHIP_STANDARD_FA.md`](../../docs/FLAGSHIP_STANDARD_FA.md) ·
[`docs/PRODUCT_DOCTRINE_FA.md`](../../docs/PRODUCT_DOCTRINE_FA.md)

---

## 1. What was built

### The emblem
A ring of **31 ticks — one per protocol**. Its length and brightness are the number of
stages that protocol has cleared; the arc carries the overall percentage; the centre is
the one number the screen is about. It is the same data as the 155 rows, folded into
120 px, so the screen has a shape before it has words.

### The matrix
Four field groups (بینایی / تایپ / تندخوانی / ذهن), one row per protocol, five nodes per
row, read right → left:

| Node | Meaning |
|---|---|
| filled | the stage was cleared and recorded |
| ring + glyph | the frontier — playable today |
| faint dot | locked, with the exact bar that opens it in the tooltip |
| rounded square | stage five, the verification, with its own seal |

Tapping a node opens that stage. Tapping a locked node explains the bar instead of
silently doing nothing.

### Five bespoke glyphs
The stage icons are no longer borrowed Lucide shapes (`seed/layers/bolt/mesh/seal` were
never in the icon set and silently fell back to a house glyph):
`sprout` بنیاد · `anchor` تثبیت · `bolt` تسریع · `mesh` ترکیب · `seal` بررسی.
They are drawn on the same 24 px grid, 1.75 stroke, and they now also drive the stage
path inside a session — one vocabulary everywhere.

### The entry
A card on home, between the live coach and the focus CTA: emblem, «۳۵ از ۱۵۵ مرحله ·
۲۳ درصد», one tap. The map also owns the `تحلیل` dock slot while it is open, so the app
never shows a screen with nothing selected.

### Names, not noise
In Persian the Latin tag in brackets («(UFOV)») is dropped — it ate the width a name
needs at 360 px and added nothing a Persian reader wants. English keeps it.

---

## 2. Files

| # | File | What it shows |
|---|---|---|
| 01 | `01_path_overview.png` | header, emblem, the one CTA, the five-stage key, first group |
| 02 | `02_path_groups.png` | mid-scroll: groups keeping their own progress bars |
| 03 | `03_path_bottom.png` | the last group and the closing note |
| 04 | `04_path_fresh.png` | first run: 0 of 155, 31 doors open, nothing broken or empty |
| 05 | `05_path_pearl.png` | Frosted Pearl twin (light surface, inverted CTA) |
| 06 | `06_path_en.png` | English / LTR twin, short stage labels |
| 07 | `07_path_360.png` | 360 px: names still readable, no horizontal overflow |
| 08 | `08_home_entry.png` | the home card that leads here |

---

## 3. Gates

| Gate | Result |
|---|---|
| Smoke suite | **150 / 150** |
| axe-core, 24 existing surfaces | **0 violations** |
| axe-core, path screen (FA / pearl / EN) | **0 / 0 / 0 violations** |
| eslint / stylelint | **0 / 0** |
| Console on every new state | **none** |
| Weight (gzip) | css 32,043 B (+1.7 KB) · app 49,540 B (+2.2 KB) · icons 4,727 B (+0.4 KB) |

The whole map costs **4.3 KB gzipped** and zero dependencies: the emblem is generated
SVG, the icons are eight path strings, the layout is CSS grid.

---

## 4. What the screenshots caught

Six defects were only visible in the pixels, not in the code:

1. Persian digits inside an SVG `<text>` rotated in Chromium → the number is HTML now.
2. The legend collided at 390 px in English («Consolidation»/«Acceleration») → dedicated
   short labels.
3. Stage-5 nodes in the locked state stacked a dot on top of the seal → removed.
4. The dark CTA's white play glyph vanished on the pearl surface → theme-aware ink.
5. The 52 px emblem carried a «درصد» label that collided with the digits → dropped
   below 70 px.
6. Long Persian names truncated mid-parenthesis at 360 px → the Latin tag is stripped.
