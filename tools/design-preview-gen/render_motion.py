#!/usr/bin/env python3
"""Render the motion previews for v13.0 as PNG filmstrips.

The orbit projection here is the *same* formula as OrbitGeometry.project() in
core/designsystem/motion/NexusMotionSpecs.kt — if the two ever disagree, one of them is a bug.

  ring point  (cos a, 0, sin a)
  spin about Y:  x1 = x0 cos s + z0 sin s ,  z1 = -x0 sin s + z0 cos s
  tilt about X:  y2 = -z1 sin t           ,  z2 =  z1 cos t
  perspective:   scale = camera / (camera - z2)   ->  (x1 * scale, y2 * scale)

Run: python3 tools/design-preview-gen/render_motion.py
"""
import math
import os
from PIL import Image, ImageDraw

OUT = os.path.join(os.path.dirname(__file__), "..", "..", "design-previews", "v13.0")

INK = (233, 238, 243)
SECOND = (180, 192, 204)
MUTED = (124, 139, 153)
BG = (14, 18, 22)
ACCENT = (127, 209, 193)
GOLD = (227, 184, 113)

TILT = 0.62          # radians, ~35 degrees: a three-quarter plate, not a coin seen edge-on
CAMERA = 3.0
GATE_EVERY = 6
TOTAL = 36
STAGE = 14
SS = 2               # supersample factor


def project(angle, spin, radius=1.0, camera=CAMERA, tilt=TILT):
    # Unit radius; callers multiply by their pixel radius. Camera is in ring radii.
    x0, z0 = math.cos(angle), math.sin(angle)
    x1 = x0 * math.cos(spin) + z0 * math.sin(spin)
    z1 = -x0 * math.sin(spin) + z0 * math.cos(spin)
    y2 = -z1 * math.sin(tilt)
    z2 = z1 * math.cos(tilt)
    # Camera at +Z: a larger z2 is nearer the eye, so the denominator shrinks.
    scale = camera / max(0.05, camera - z2)
    return x1 * scale * radius, y2 * scale * radius, scale


def frame(size, spin_deg, stage=STAGE, sweep=None):
    canvas = size * SS
    img = Image.new("RGB", (canvas, canvas), BG)
    d = ImageDraw.Draw(img)
    c = canvas / 2
    radius = canvas * 0.355
    spin = math.radians(spin_deg)

    def blend(base, top, alpha):
        return tuple(int(base[i] + (top[i] - base[i]) * alpha) for i in range(3))

    # A whisper of floor light: it should suggest a surface, not compete with the ring.
    for step in range(10, 0, -1):
        t = step / 10
        rr = radius * 0.95 * t
        d.ellipse(
            [c - rr, c + radius * 0.34 - rr * 0.16, c + rr, c + radius * 0.34 + rr * 0.16],
            fill=blend(BG, ACCENT, 0.010),
        )

    # Grounding: a wide, very faint ellipse under the plate, so it sits on a surface.
    for step in range(8, 0, -1):
        t = step / 8
        rr = radius * 1.06 * t
        d.ellipse(
            [c - rr, c + radius * 0.30 - rr * 0.10, c + rr, c + radius * 0.30 + rr * 0.10],
            fill=blend(BG, (0, 0, 0), 0.06),
        )

    # Track: drawn segment by segment, colour by depth. Two polyline runs would draw a chord across
    # the ring where the runs meet, which reads as an unwanted diameter.
    for i in range(96):
        a0 = 2 * math.pi * i / 96
        a1 = 2 * math.pi * (i + 1) / 96
        x0, y0, s0 = project(a0, spin, radius)
        x1, y1, s1 = project(a1, spin, radius)
        depth = max(0.0, min(1.0, ((s0 + s1) / 2 - 0.70) / 0.62))
        colour = blend(BG, MUTED, 0.22 + 0.45 * depth)
        d.line([c + x0, c + y0, c + x1, c + y1], fill=colour, width=SS + (1 if depth > 0.5 else 0))

    nodes = []
    for index in range(TOTAL):
        a = 2 * math.pi * index / TOTAL
        x, y, s = project(a, spin, radius)
        nodes.append((s, index, x, y))
    nodes.sort(key=lambda n: n[0])

    for s, index, x, y in nodes:
        px, py = c + x, c + y
        depth = max(0.62, min(1.48, s))
        alpha = max(0.22, min(1.0, (depth - 0.62) / 0.55))

        if index == stage:
            r = 6.0 * SS * depth
            d.ellipse([px - r * 2.2, py - r * 2.2, px + r * 2.2, py + r * 2.2], fill=blend(BG, ACCENT, 0.20))
            d.ellipse([px - r, py - r, px + r, py + r], fill=ACCENT)
        elif index < stage:
            r = 3.0 * SS * depth
            d.ellipse([px - r, py - r, px + r, py + r], fill=blend(BG, ACCENT, 0.85 * alpha))
        else:
            r = 2.6 * SS * depth
            d.ellipse([px - r, py - r, px + r, py + r], outline=blend(BG, MUTED, 0.85 * alpha), width=max(1, int(1.3 * SS)))

        if index % GATE_EVERY == 0:
            length = math.hypot(x, y) or 1.0
            ox, oy = x / length, y / length
            inner = 8.0 * SS * depth
            outer = 17.0 * SS * depth
            d.line([px + ox * inner, py + oy * inner, px + ox * outer, py + oy * outer],
                   fill=blend(BG, SECOND, 0.55 + 0.45 * alpha), width=max(2, int(2.0 * SS)))

    if sweep is not None:
        # A comet, not dust: sixteen points over a third of a radian, each already overlapping the
        # last, so the tail reads as one continuous stroke that fades.
        for k in range(16):
            a = sweep - k * 0.021
            x, y, s = project(a, spin, radius)
            alpha = 0.62 * (1 - k / 16) ** 1.4
            r = max(1.6, (6.2 - k * 0.30) * SS * s * 0.62)
            d.ellipse([c + x - r, c + y - r, c + x + r, c + y + r], fill=blend(BG, GOLD, alpha))
        hx, hy, hs = project(sweep, spin, radius)
        r = 6.4 * SS * hs * 0.7
        d.ellipse([c + hx - r, c + hy - r, c + hx + r, c + hy + r], fill=GOLD)

    return img.resize((size, size), Image.LANCZOS)


def filmstrip(path, frames=8, size=300, sweep_on_last=False):
    spin_step = 360 / frames
    strip = Image.new("RGB", (size * frames, size + 34), BG)
    labels = ImageDraw.Draw(strip)
    for i in range(frames):
        angle = i * spin_step
        sweep = math.radians(2 * math.pi * 0.85) if (sweep_on_last and i == frames - 1) else None
        strip.paste(frame(size, angle, sweep=sweep), (i * size, 0))
        labels.text((i * size + 10, size + 8), f"spin {int(angle)}°", fill=MUTED)
    strip.save(path)
    return path


def entrance_timeline(path, width=1200, height=330):
    """The orchestration ladder: four beats, drawn as they appear at four moments in time."""
    beats = [("headline", 0, 0.0, 26), ("card", 70, 0.10, 18), ("row", 130, 0.14, 12), ("footnote", 200, 0.10, 6)]
    moments = [0, 120, 240, 420]
    img = Image.new("RGB", (width, height), BG)
    d = ImageDraw.Draw(img)
    panel = width / len(moments)
    for m_index, t in enumerate(moments):
        x0 = m_index * panel
        d.rounded_rectangle([x0 + 10, 12, x0 + panel - 10, height - 12], radius=18, fill=(21, 27, 33))
        d.text((x0 + 24, 24), f"t = {t} ms", fill=MUTED)
        y = 70
        for name, start, duration, size_offset in beats:
            progress = 0.0 if t <= start else min(1.0, (t - start) / 260)
            eased = 1 - (1 - progress) ** 3  # matches LinearOutSlowInEasing closely
            block_h = 26
            alpha = eased
            colour = tuple(int((21, 27, 33)[i] + (INK[i] - (21, 27, 33)[i]) * (0.22 + 0.60 * alpha)) for i in range(3))
            offset = int((1 - eased) * 14)
            d.rounded_rectangle(
                [x0 + 26, y + offset, x0 + panel - 26 - size_offset, y + offset + block_h],
                radius=8,
                fill=colour,
            )
            d.text((x0 + 34, y + offset + 6), name, fill=BG if alpha > 0.6 else (30, 36, 42))
            y += block_h + 16
    d.text((18, height - 26), "orchestration ladder: enter 260 ms, stagger 24 ms per row, nothing overlaps",
           fill=MUTED)
    img.save(path)
    return path


def hero(path, size=520):
    """A single frame at review size, with the sweep caught mid-pass — the state a person sees when
    a gate opens."""
    img = frame(size, 32, sweep=math.radians(2 * math.pi * 0.62))
    img.save(path)
    return path


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    print("wrote", os.path.relpath(filmstrip(os.path.join(OUT, "orbit-filmstrip.png"), sweep_on_last=True)))
    print("wrote", os.path.relpath(hero(os.path.join(OUT, "orbit-hero.png"))))
    print("wrote", os.path.relpath(entrance_timeline(os.path.join(OUT, "entrance-timeline.png"))))
