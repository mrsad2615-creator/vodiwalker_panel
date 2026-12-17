# HADAF · Preview v10.0 — the today block

This round answers one question the product never asked: **what should I do now?**
Eight screenshots, captured from the live build (390×844 @2×; the last one at 360 px).

The strategy behind it is in [`docs/FLAGSHIP_STANDARD_FA.md`](../../docs/FLAGSHIP_STANDARD_FA.md)
(ten axes, scored, with numbers) and [`docs/PRODUCT_DOCTRINE_FA.md`](../../docs/PRODUCT_DOCTRINE_FA.md).

---

## 1. What the block is

The first card on the home screen is no longer a read-out. It is a decision:

* **three protocols, three different fields**, ~10 minutes in total;
* **one reason per row**, always built from state — «دقت ۸۰ درصد — ۴ واحد تا عبور»,
  «هنوز اجرا نشده — اولین دادهٔ این قلمرو», «آزمون مرحلهٔ ۵ باز است», «این قلمرو ۵ واحد زیر میانگین است»,
  «۷ جلسه از آخرین تمرینش گذشته»;
* **one primary action** — «شروع بلوک» / «ادامهٔ بلوک», with the next field named on the left;
* **one escape hatch** — the swap button rebuilds the block and remembers what it excluded.

### How the pick is made

Urgency score per protocol, recomputed from real state:

| Signal | Weight |
|---|---|
| the stage-5 verification is unlocked and unpassed | +40 |
| last accuracy is within 6 points under the stage bar | +30 |
| the protocol has never been run | +26 |
| sessions since the last run (neglect) | up to +18 |
| the field sits below the composite mean | gap × 3 |
| path already complete (maintenance) | +4 |

Then a greedy pass that refuses to take two protocols from the same field. The
block is built **once per calendar day** and stored (`S.block`), so it does not
reshuffle underneath the user.

### The loop closes

* finishing a session ticks its row (`commitCompletedSession`),
* the result screen offers **«بعدی در بلوک امروز»** with the next protocol's stage and duration,
* when all three are done the card says so and offers a fresh block — no streak
  loss, no penalty, no counter of missed days.

---

## 2. Files

| # | File | Surface |
|---|---|---|
| 01 | `01_today_block.png` | the block at rest: three rows, three reasons, 10 minutes |
| 02 | `02_today_and_hero.png` | block → hero relationship after a scroll |
| 03 | `03_today_one_done.png` | one row ticked, «ادامهٔ بلوک», next field named |
| 04 | `04_result_handoff.png` | session result handing off to the rest of the block |
| 05 | `05_today_complete.png` | all three done: the day closes, a fresh block is offered |
| 06 | `06_today_pearl.png` | the same in Frosted Pearl |
| 07 | `07_today_en.png` | the same in English / LTR |
| 08 | `08_today_360.png` | 360 px: no overflow, reasons stay on one or two lines |

---

## 3. Gates

| Gate | Result |
|---|---|
| Smoke suite | **150 / 150**, 0 fail |
| axe-core (24 surfaces) | **0 violations** — one `label-content-name-mismatch` on the new rows was caught and fixed in the same pass |
| eslint / stylelint | **0 / 0** |
| Console errors on every new state | **none** |
| Weight (gzip) | `styles.min.css` 30,869 B · `app.min.js` 47,302 B (+4.5 KB for the block engine, card and CSS) |

The 4.5 KB is the first entry against the bundle budget written into the standard
(≤ 75 KB on the first path); at 78.2 KB the app is already over it, which is the
next engineering item, not the next design item.
