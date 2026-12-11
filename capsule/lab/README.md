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

## The graphite family (`official.html`)

`official.html` is the colourless system: no activity owns a hue. Identity is carried by
the mark (a dial, a fader, a cell rail, a badge) and by luminance only.

### Run

```bash
python3 tools/serve_preview.py 8002
# /capsule/lab/official.html
```

### Audit

```bash
LD_LIBRARY_PATH=/tmp/al2023/lib node capsule/lab/audit.mjs
```

It loads the page and asserts four things about the render, not the source:

| check | required |
|---|---|
| saturated colours anywhere inside a capsule | **0** |
| elements crossing the camera hole | **0** |
| elements outside the shell | **0** |
| visible text with a zero-width box | **0** |

Current result: `saturatedHits 0 · underSensor 0 · outsideShell 0 · zeroWidth 0`.

### What the layout actually is

Two absolutely-positioned lanes, one either side of the sensor, with both edges pinned
(`left` **and** `right`). Every mark fills its lane; no mark is sized by its own content,
because that is what made cells wrap onto a second row and the fader grow past the camera.

### Bugs this workbench caught, all of them real

1. `.rail` had **no base rule at all** — a bulk edit deleted it, so the cell rail was
   `display:block` and the six cells stacked vertically.
2. `inset:0` on a nested absolute box measured **10 px wider** than `left:0;right:0` in the
   same box. The shorthand is gone.
3. Three `.cap.<kind> .fader` rules from the first draft survived and forced
   `left:15px;width:96px`, dragging the fader under the camera.
4. `fill*()` ran both before and after the shell entered the document, so every mark was
   built twice — the first pass with `offsetWidth = 0`. All four builders are idempotent.

## The finding that changed the design

At six cells, `84% × 6 = 5.04`. The fifth cell computes to `1.000` — a full block —
so the meniscus is never drawn and the rail reads as a *count* (five of six), not
as a level. At four cells, `84% × 4 = 3.36`: three full cells and a fourth that is
visibly about a third full, with a 1 px liquid surface at 8.95 px of a 14 px cell.

**The cell count is the design decision**, and it was wrong until it was measured.
