#!/usr/bin/env python3
"""Rasterise the v13.0 design decks to PNG with Pillow.

The SVG previews are the source of truth for geometry; this renderer exists because a raster image is
what a reviewer can open anywhere. Persian captions are intentionally left out of the raster: a
correct Persian line needs shaping, and a broken line in a design review is worse than no line.
"""
import math
import os
from PIL import Image, ImageDraw

OUT = os.path.join(os.path.dirname(__file__), "..", "..", "design-previews", "v13.0")
S = 900  # supersample, then downscale for clean edges

INK = (233, 238, 243)
SECOND = (180, 192, 204)
MUTED = (124, 139, 153)
BG = (14, 18, 22)
SURFACE = (21, 27, 33)
RECESS = (28, 36, 44)
ACCENT = (127, 209, 193)
MINT = (143, 227, 180)
CRIMSON = (232, 121, 138)


def lerp(a, b, t):
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3))


def ring(path, stage=14, total=36, gate_every=6, size=S):
    img = Image.new("RGB", (size, size), BG)
    d = ImageDraw.Draw(img)
    c = size / 2
    stroke = size * 0.059
    r = c - stroke * 1.3
    box = [c - r, c - r, c + r, c + r]

    d.arc(box, 0, 360, fill=RECESS, width=int(stroke))
    step = 360 / total
    progress = step * stage
    start = -90
    # Pillow arcs run clockwise from 3 o'clock; sweep counter-clockwise by drawing segments.
    for i in range(stage):
        a0 = start - step * i
        a1 = a0 - step
        colour = lerp(ACCENT, MINT, i / max(1, total - 1))
        d.arc(box, a1 + 0.6, a0 - 0.6, fill=colour, width=int(stroke))

    for i in range(total):
        a = math.radians(start - step * i)
        if i % gate_every == 0:
            r1, r2, w = r + stroke * 0.45, r + stroke * 1.05, int(stroke * 0.28)
            colour = SECOND
        else:
            r1, r2, w = r - stroke * 0.5, r + stroke * 0.5, max(2, int(stroke * 0.10))
            colour = MUTED
        d.line(
            [c + r1 * math.cos(a), c + r1 * math.sin(a), c + r2 * math.cos(a), c + r2 * math.sin(a)],
            fill=colour,
            width=w,
        )

    a = math.radians(start - step * stage)
    dx, dy = c + r * math.cos(a), c + r * math.sin(a)
    d.ellipse([dx - stroke * 1.15, dy - stroke * 1.15, dx + stroke * 1.15, dy + stroke * 1.15], fill=lerp(BG, ACCENT, 0.16))
    rad = stroke * 0.72
    d.ellipse([dx - rad, dy - rad, dx + rad, dy + rad], fill=ACCENT)

    inner = r - stroke * 2.4
    d.ellipse([c - inner, c - inner, c + inner, c + inner], outline=lerp(BG, MUTED, 0.35), width=max(1, int(size * 0.002)))

    text = str(stage)
    try:
        d.text((c, c - size * 0.045), text, fill=INK, anchor="mm", font_size=int(size * 0.15))
        d.text((c, c + size * 0.035), f"/ {total}", fill=MUTED, anchor="mm", font_size=int(size * 0.032))
    except TypeError:
        d.text((c - size * 0.05, c - size * 0.09), text, fill=INK)

    out = path
    img.resize((size // 2, size // 2), Image.LANCZOS).save(out)
    return out


def field(path, width=S, height=int(S * 0.68)):
    img = Image.new("RGB", (width, height), SURFACE)
    d = ImageDraw.Draw(img)
    pad = width * 0.07
    fw, fh = width - pad * 2, height - pad * 2
    nr = width * 0.034

    for cindex in range(1, 5):
        x = pad + fw * cindex / 5
        d.line([x, pad, x, pad + fh], fill=lerp(SURFACE, MUTED, 0.12), width=2)
    for rindex in range(1, 5):
        y = pad + fh * rindex / 5
        d.line([pad, y, pad + fw, y], fill=lerp(SURFACE, MUTED, 0.12), width=2)

    layout = [
        (0.10, 0.20, "idle"), (0.32, 0.10, "cued"), (0.55, 0.22, "idle"), (0.78, 0.14, "correct"),
        (0.18, 0.52, "correct"), (0.44, 0.44, "probed"), (0.70, 0.52, "idle"),
        (0.30, 0.80, "wrong"), (0.60, 0.78, "cued"), (0.86, 0.70, "idle"), (0.88, 0.38, "idle"),
    ]

    def circle(x, y, radius, **kwargs):
        d.ellipse([x - radius, y - radius, x + radius, y + radius], **kwargs)

    for nx, ny, state in layout:
        x, y = pad + fw * nx, pad + fh * ny
        if state == "idle":
            circle(x, y, nr * 0.95, outline=lerp(SURFACE, MUTED, 0.30), width=2)
            circle(x, y, nr * 0.22, fill=lerp(SURFACE, MUTED, 0.55))
        elif state == "cued":
            # A hairline halo: marked, not yet the answer. No fill, so it cannot compete with the probe.
            circle(x, y, nr * 1.25, fill=lerp(SURFACE, ACCENT, 0.10))
            circle(x, y, nr * 0.95, outline=ACCENT, width=4)
        elif state == "probed":
            # The only element allowed a strong glow in the whole field.
            circle(x, y, nr * 2.2, fill=lerp(SURFACE, ACCENT, 0.16))
            circle(x, y, nr * 0.72, fill=ACCENT)
        elif state == "correct":
            circle(x, y, nr * 0.95, outline=MINT, width=5)
            d.line([x - nr * 0.35, y, x - nr * 0.05, y + nr * 0.30], fill=MINT, width=5)
            d.line([x - nr * 0.05, y + nr * 0.30, x + nr * 0.40, y - nr * 0.28], fill=MINT, width=5)
        else:
            # Dashed ring plus a small cross: state reads without colour.
            for start in range(0, 360, 30):
                d.arc([x - nr * 0.95, y - nr * 0.95, x + nr * 0.95, y + nr * 0.95], start, start + 18, fill=CRIMSON, width=4)
            d.line([x - nr * 0.22, y - nr * 0.22, x + nr * 0.22, y + nr * 0.22], fill=CRIMSON, width=4)
            d.line([x - nr * 0.22, y + nr * 0.22, x + nr * 0.22, y - nr * 0.22], fill=CRIMSON, width=4)

    img.resize((width // 2, height // 2), Image.LANCZOS).save(path)
    return path


def ribbon(path, width=S, height=int(S * 0.25)):
    states = ["correct", "correct", "wrong", "cued", "idle", "idle", "idle"]
    head = 3
    img = Image.new("RGB", (width, height), SURFACE)
    d = ImageDraw.Draw(img)
    margin = width * 0.06
    track = width - margin * 2
    step = track / (len(states) - 1)
    y = height / 2
    r = width * 0.027

    d.line([margin, y, margin + track, y], fill=lerp(SURFACE, MUTED, 0.30), width=3)
    for index, state in enumerate(states):
        x = width - (margin + step * index)
        if state == "idle":
            d.ellipse([x - r * 0.6, y - r * 0.6, x + r * 0.6, y + r * 0.6], fill=lerp(SURFACE, MUTED, 0.7))
        elif state == "cued":
            d.ellipse([x - r * 0.95, y - r * 0.95, x + r * 0.95, y + r * 0.95], outline=ACCENT, width=4)
        elif state == "correct":
            d.ellipse([x - r * 0.85, y - r * 0.85, x + r * 0.85, y + r * 0.85], fill=MINT)
        else:
            for start in range(0, 360, 40):
                d.arc([x - r * 0.85, y - r * 0.85, x + r * 0.85, y + r * 0.85], start, start + 20, fill=CRIMSON, width=4)

    # The head is a caret above the track: it points at the item without covering it.
    hx = width - (margin + step * head)
    caret_top = y - height * 0.36
    caret_bottom = y - height * 0.20
    d.line([hx, caret_top, hx, caret_bottom], fill=ACCENT, width=4)
    d.polygon(
        [(hx - r * 0.55, caret_bottom), (hx + r * 0.55, caret_bottom), (hx, caret_bottom + r * 0.7)],
        fill=ACCENT,
    )
    img.resize((width // 2, height // 2), Image.LANCZOS).save(path)
    return path


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    for made in (
        ring(os.path.join(OUT, "stage-ring.png")),
        field(os.path.join(OUT, "memory-field.png")),
        ribbon(os.path.join(OUT, "sequence-ribbon.png")),
    ):
        print("wrote", os.path.relpath(made))
