"""Render the 3D search field exactly as VisionSearchFieldDeck draws it.

The preview is not decoration: it is the only way to see this component without a Compose runtime,
and three separate review passes have already caught errors that no amount of reading the Kotlin
found (a marker that vanished on the far row, a gaze cone that read as a smudge). The projection,
the depth band and the grid spacing are copied from the Kotlin one-to-one.

    python3 tools/design-preview-gen/render_search_field.py
"""
import math
import os

from PIL import Image, ImageDraw

OUT = os.path.join("design-previews", "v13.1")
SS = 2
W, H = 620, int(620 / 1.55)
TILT = 0.62
CAMERA = 3.0
FIELD_RADIUS = 0.055
TAN_HALF_FOV = math.tan(math.radians(31.0))

BG = (12, 15, 18)
GRID = (120, 132, 140)
INK = (232, 236, 240)
ACCENT = (86, 214, 176)
GOLD = (214, 178, 106)
MINT = (108, 226, 168)


def blend(base, top, alpha):
    return tuple(int(base[i] + (top[i] - base[i]) * alpha) for i in range(3))


def project_floor(x, z):
    z = max(0.0, min(0.92, z))
    scale = CAMERA / (CAMERA + z * CAMERA)
    tilt = 0.65 + 0.35 * math.cos(TILT)
    return x * scale, (1 - z) * 0.9 * tilt * scale, z, scale


def scatter(count, seed, notched_share=0.35):
    golden, plastic = 0.7548776662466927, 0.5698402909980532
    state = (seed * 6364136223846793005 + 1442695040888963407) & ((1 << 64) - 1)
    out = []
    for index in range(count):
        state = (state * 6364136223846793005 + 1442695040888963407) & ((1 << 64) - 1)
        jitter = ((state >> 40) / 16777216.0) - 0.5
        u = (index * golden + jitter * 0.06) % 1.0
        v = (index * plastic + jitter * 0.045) % 1.0
        notched = (u * 7.31 + v * 3.17) % 1.0 < notched_share
        out.append([index, (u * 2 - 1) * 0.92, 0.05 + v * 0.87, "distractor", notched])
    return out


def place(targets):
    placed = []
    for row in targets:
        tid, lateral, depth, kind = row[0], row[1], row[2], row[3]
        notched = row[4] if len(row) > 4 else False
        x, y, z, s = project_floor(lateral, depth)
        ecc = math.degrees(math.atan(math.hypot(x, y) * TAN_HALF_FOV))
        placed.append(dict(id=tid, x=x, y=y, depth=z, scale=s, ecc=ecc, occluded=False, kind=kind,
                           notched=notched))
    for candidate in sorted(placed, key=lambda m: m["depth"]):
        for other in placed:
            if other is candidate or other["depth"] >= candidate["depth"]:
                continue
            if math.hypot(candidate["x"] - other["x"], candidate["y"] - other["y"]) < other["scale"] * FIELD_RADIUS * 0.85:
                candidate["occluded"] = True
    return placed


def scan_order(placed):
    remaining = [m for m in sorted(placed, key=lambda m: -m["depth"]) if not m["occluded"]]
    order, cx, cy = [], 0.0, 0.0
    while remaining:
        best = min(remaining, key=lambda m: math.hypot(m["x"] - cx, m["y"] - cy))
        remaining.remove(best)
        order.append(best)
        cx, cy = best["x"], best["y"]
    return order


def draw_field(placed, reveal=False, found=None, trace=False, size=(W, H)):
    w, h = int(size[0]), int(size[1])
    canvas = (w * SS, h * SS)
    img = Image.new("RGB", canvas, BG)
    d = ImageDraw.Draw(img)
    hx, hy = canvas[0] / 2, canvas[1] * 0.20
    unit = canvas[0] * 0.425

    def pt(x, y):
        return hx + x * unit, hy + y * unit

    # Ground: cross lines then depth lines, fading with distance.
    for depth in (0.06, 0.20, 0.36, 0.54, 0.74, 0.92):
        prev = None
        for i in range(17):
            lateral = -1 + i * 0.125
            x, y, _, _ = project_floor(lateral, depth)
            p = pt(x, y)
            if prev:
                fade = max(0.05, min(0.34, 0.34 - depth * 0.20))
                d.line([prev, p], fill=blend(BG, GRID, fade), width=SS)
            prev = p
    for lateral in (-1.0, -0.8, -0.4, 0.0, 0.4, 0.8, 1.0):
        prev = None
        for step in range(13):
            depth = 0.02 + step * 0.076
            x, y, _, _ = project_floor(lateral, depth)
            p = pt(x, y)
            if prev:
                fade = max(0.04, min(0.30, 0.30 - depth * 0.16))
                d.line([prev, p], fill=blend(BG, GRID, fade), width=SS)
            prev = p

    if trace:
        order = scan_order(placed)
        for a, b in zip(order, order[1:]):
            d.line([pt(a["x"], a["y"]), pt(b["x"], b["y"])], fill=blend(BG, ACCENT, 0.22), width=SS)

    for marker in sorted(placed, key=lambda m: -m["depth"]):
        px, py = pt(marker["x"], marker["y"])
        r = max(1.4, marker["scale"] * FIELD_RADIUS * unit)
        depth_alpha = max(0.42, min(1.0, (marker["scale"] - 0.52) / 0.65))
        alpha = depth_alpha * (0.28 if marker["occluded"] else 1.0)
        is_target = marker["kind"] == "target"

        if found and marker["id"] in found:
            _marker(d, px, py, r, MINT, is_target, 1.0, marker["notched"])
        elif is_target and reveal:
            _marker(d, px, py, r, ACCENT, True, 1.0, marker["notched"])
        else:
            # Shape is the task: a diamond among rings, drawn in one ink at one weight. The notch is
            # the conjunction cue, so a hard level is "plain diamond among notched rings".
            _marker(d, px, py, r, INK, is_target, alpha * 0.88, marker["notched"])

    # Horizon haze: a wide, very faint radial wash plus one hairline.
    for step in range(26, 0, -1):
        t = step / 26
        rx = canvas[0] * 0.55 * t
        ry = canvas[1] * 0.15 * t
        d.ellipse([hx - rx, hy - ry, hx + rx, hy + ry], fill=blend(BG, ACCENT, 0.006))
    d.line([canvas[0] * 0.18, hy, canvas[0] * 0.82, hy], fill=blend(BG, ACCENT, 0.10), width=SS)
    return img.resize((w, h), Image.LANCZOS)


def _marker(d, px, py, r, colour, is_target, alpha, notched=False):
    fill = blend(BG, colour, alpha)
    width = max(1, int(1.35 * SS))
    if is_target:
        half = r * 1.05
        gap = 0.34 if notched else 0.0
        d.polygon(
            [
                (px + half * gap, py - half * (1 - gap)),
                (px + half, py),
                (px, py + half),
                (px - half, py),
                (px - half * gap, py - half * (1 - gap)),
            ],
            outline=fill,
            width=width,
        )
    else:
        if notched:
            d.arc([px - r, py - r, px + r, py + r], start=235, end=125, fill=fill, width=width)
        else:
            d.ellipse([px - r, py - r, px + r, py + r], outline=fill, width=width)
        d.ellipse([px - r * 0.36, py - r * 0.36, px + r * 0.36, py + r * 0.36], fill=blend(BG, colour, alpha * 0.35))


def draw_bars(placed, items, size=(W, H)):
    """The laboratory trial field: oriented bars on the same ground plane.

    This mirrors SearchFieldStage, whose items carry an orientation and a colour variant. Depth
    scales the bar and its stroke; a hidden bar is dimmed but still drawn.
    """
    w, h = int(size[0]), int(size[1])
    canvas = (w * SS, h * SS)
    img = Image.new("RGB", canvas, BG)
    d = ImageDraw.Draw(img)
    hx, hy = canvas[0] / 2, canvas[1] * 0.20
    unit = canvas[0] * 0.425

    for depth in (0.06, 0.20, 0.36, 0.54, 0.74, 0.92):
        prev = None
        for i in range(17):
            lateral = -1 + i * 0.125
            x, y, _, _ = project_floor(lateral, depth)
            p = (hx + x * unit, hy + y * unit)
            if prev:
                fade = max(0.05, min(0.34, 0.34 - depth * 0.20))
                d.line([prev, p], fill=blend(BG, GRID, fade), width=SS)
            prev = p
    for lateral in (-1.0, -0.8, -0.4, 0.0, 0.4, 0.8, 1.0):
        prev = None
        for step in range(13):
            depth = 0.02 + step * 0.076
            x, y, _, _ = project_floor(lateral, depth)
            p = (hx + x * unit, hy + y * unit)
            if prev:
                fade = max(0.04, min(0.30, 0.30 - depth * 0.16))
                d.line([prev, p], fill=blend(BG, GRID, fade), width=SS)
            prev = p

    by_id = {m["id"]: m for m in placed}
    for item in sorted(items, key=lambda it: -by_id[it["id"]]["depth"]):
        marker = by_id[item["id"]]
        px, py = hx + marker["x"] * unit, hy + marker["y"] * unit
        ecc = min(1.0, marker["ecc"] / 31.0)
        half = 0.075 * unit * marker["scale"] * (1 + 0.18 * ecc)
        depth_alpha = max(0.45, min(1.0, (marker["scale"] - 0.52) / 0.65))
        alpha = depth_alpha * (0.30 if marker["occluded"] else 1.0)
        colour = ACCENT if item["variant"] == 0 else GOLD
        ang = math.radians(item["orientation"])
        dx, dy = math.cos(ang) * half, math.sin(ang) * half
        d.line([px - dx, py - dy, px + dx, py + dy],
               fill=blend(BG, colour, alpha), width=max(2, int(0.075 * 0.34 * unit * marker["scale"])))

    for step in range(26, 0, -1):
        t = step / 26
        d.ellipse([hx - canvas[0] * 0.55 * t, hy - canvas[1] * 0.15 * t,
                   hx + canvas[0] * 0.55 * t, hy + canvas[1] * 0.15 * t],
                  fill=blend(BG, ACCENT, 0.006))
    d.line([canvas[0] * 0.18, hy, canvas[0] * 0.82, hy], fill=blend(BG, ACCENT, 0.10), width=SS)
    return img.resize((w, h), Image.LANCZOS)


def main():
    os.makedirs(OUT, exist_ok=True)
    targets = scatter(14, 7)
    # One target, placed by hand into a gap in the lattice so the preview shows a fair trial.
    targets.append([-1, 0.34, 0.47, "target", False])
    placed = place(targets)

    draw_field(placed).save(os.path.join(OUT, "search-field.png"))
    print("wrote", os.path.join(OUT, "search-field.png"))

    reveal = draw_field(placed, reveal=True)
    reveal.save(os.path.join(OUT, "search-field-reveal.png"))
    print("wrote", os.path.join(OUT, "search-field-reveal.png"))

    found = {m["id"] for m in placed if m["kind"] == "target"}
    draw_field(placed, reveal=True, found=found, trace=True).save(os.path.join(OUT, "search-field-solved.png"))
    print("wrote", os.path.join(OUT, "search-field-solved.png"))

    # The trial surface: oriented bars, one target among distractors.
    bar_targets = []
    for row in scatter(11, 19):
        bar_targets.append([row[0], row[1], row[2], "distractor", False])
    bar_targets.append([-1, -0.42, 0.38, "target", False])
    bar_placed = place(bar_targets)
    bar_items = [
        dict(id=m["id"], orientation=(-18 if m["kind"] == "target" else (12 if m["id"] % 3 else -55)), variant=m["id"] % 2)
        for m in bar_placed
    ]
    draw_bars(bar_placed, bar_items).save(os.path.join(OUT, "search-bars.png"))
    print("wrote", os.path.join(OUT, "search-bars.png"))

    hidden = [m["id"] for m in placed if m["occluded"]]
    mean_ecc = sum(m["ecc"] for m in placed) / len(placed)
    print(f"markers={len(placed)} hidden={len(hidden)} mean_ecc={mean_ecc:.1f}deg")
    print("scan_length=%.3f" % sum(
        math.hypot(b["x"] - a["x"], b["y"] - a["y"]) for a, b in zip([dict(x=0, y=0)] + scan_order(placed), scan_order(placed))
    ))


if __name__ == "__main__":
    main()
