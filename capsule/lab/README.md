# capsule/lab — design workbench

A side-by-side renderer for judging a capsule design against
`docs/dynova-island-specimen.png` **before** it goes into the app.

## Why this exists

The capsule is 36–44 dp tall. A design that looks considered at 8× can be
indistinguishable from a worse one at 1×, and a claim written in a caption can be
flatly untrue about what the browser actually drew. This workbench makes both
checkable.

## Run it

```bash
python3 tools/serve_preview.py 8001
# then open /capsule/lab/ab.html
```

## The rule

**No number goes in the copy that was not measured from the render.**
`verify-copy.mjs` loads the page, reads the real bounding boxes, and fails if the
caption disagrees with the DOM.

```bash
LD_LIBRARY_PATH=/tmp/al2023/lib node capsule/lab/verify-copy.mjs
# -> MEASURED {...} then "copy matches the render"
```

## What the current A/B establishes

| | A · 36 dp | B · 44 dp |
|---|---|---|
| cell | 10.5 × 14 | 13 × 17 |
| pitch | 13.5 | 16.4 |
| rail height | 14 px | 17 px |
| meniscus travel | 8.95 px | 10.88 px |
| width : height | 0.75 | 0.76 |
| clearance above rail | 11 px | 13.5 px |

Both are viable. B is closer to the specimen's proportion; A survives because the
rail is **four cells**, not six.

## The finding that changed the design

At six cells, `84% × 6 = 5.04`. The fifth cell computes to `1.000` — a full block —
so the meniscus is never drawn and the rail reads as a *count* (five of six), not
as a level. At four cells, `84% × 4 = 3.36`: three full cells and a fourth that is
visibly about a third full, with a 1 px liquid surface at 8.95 px of a 14 px cell.

**The cell count is the design decision**, and it was wrong until it was measured.
