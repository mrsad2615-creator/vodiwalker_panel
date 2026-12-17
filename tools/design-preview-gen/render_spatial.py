"""Render the 3D deck and the holographic orb for design review.

The maths is copied one-to-one from `SpatialStage3D` so what is approved here is what ships. Cards are
drawn as projected quadrilaterals (four corners through the same pinhole), which is the flat
equivalent of `graphicsLayer(rotationY = ...)`.

    python3 tools/design-preview-gen/render_spatial.py
"""
import math
import os

from PIL import Image, ImageDraw, ImageFont

OUT = os.path.join("design-previews", "v14.0")
SS = 2
FONTS = "/usr/share/fonts/truetype/dejavu"

BG = (11, 13, 16)
PANEL = (23, 27, 31)
PANEL_FAR = (17, 20, 24)
BORDER = (58, 64, 70)
INK = (234, 238, 242)
SECOND = (166, 176, 186)
MUTED = (120, 130, 140)
GOLD = (214, 178, 106)
MINT = (108, 226, 168)
TEAL = (95, 203, 216)
CAMERA = 7.6
ORB_CAMERA = 4.2
ORB_NORM = math.sqrt(ORB_CAMERA ** 2 - 1) / ORB_CAMERA
ORB_TILT = 0.385
TILT_SIN, TILT_COS = math.sin(ORB_TILT), math.cos(ORB_TILT)
RADIUS = 1.15
SPREAD = 30.0


def font(size, bold=False):
    name = "DejaVuSans-Bold.ttf" if bold else "DejaVuSans.ttf"
    return ImageFont.truetype(os.path.join(FONTS, name), int(size * SS))


def blend(base, top, alpha):
    return tuple(int(base[i] + (top[i] - base[i]) * alpha) for i in range(3))


def project(x, y, z, camera=CAMERA):
    denom = max(0.12, camera - z)
    scale = camera / denom
    return x * scale, y * scale, z, scale


def arc_poses(count, yaw, spread=SPREAD, radius=RADIUS, camera=CAMERA):
    mid = (count - 1) / 2
    poses = []
    for index in range(count):
        angle = math.radians(yaw + (index - mid) * spread)
        x, z = math.sin(angle) * radius, math.cos(angle) * radius
        px, py, pz, scale = project(x, 0.0, z, camera)
        poses.append(dict(index=index, angle=angle, x=x, z=z, px=px, py=py, scale=scale))
    depths = [p["z"] for p in poses]
    lo, hi = min(depths), max(depths)
    span = max(1e-4, hi - lo)
    for pose in poses:
        pose["depth"] = (pose["z"] - lo) / span
        pose["alpha"] = 0.55 + 0.45 * pose["depth"]
    return sorted(poses, key=lambda p: p["depth"])


def card_quad(pose, origin, card_w, card_h, scale_mul=1.0):
    """A card turned about Y, drawn as a near-rectangular quad in pixels.

    Horizontal span shrinks by cos(yaw) — that is the whole foreshortening — and the top edge slides
    by sin(yaw) so the card leans away from the viewer on the side it is turning towards.
    """
    a = pose["angle"]
    scale = pose["scale"] * scale_mul
    half_w = card_w * 0.5 * abs(math.cos(a)) * scale
    half_h = card_h * 0.5 * scale
    cx = origin[0] + pose["px"] * card_w * 0.92
    cy = origin[1] + pose["py"] * card_h * 0.92
    slant = math.sin(a) * card_h * 0.035 * scale
    return [
        (cx - half_w, cy - half_h + slant),
        (cx + half_w, cy - half_h - slant),
        (cx + half_w, cy + half_h - slant),
        (cx - half_w, cy + half_h + slant),
    ]


def between(a, b, t):
    return (a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t)


def draw_deck(path, size=(660, 430), yaw=0.0, count=5, focus=2):
    w, h = int(size[0]), int(size[1])
    canvas = (w * SS, h * SS)
    img = Image.new("RGB", canvas, BG)
    d = ImageDraw.Draw(img)
    origin = (canvas[0] / 2, canvas[1] / 2 - 8 * SS)
    card_w = canvas[0] * 0.29
    card_h = canvas[1] * 0.44

    for pose in arc_poses(count, yaw):
        alpha = pose["alpha"]
        focus_weight = math.exp(-abs(pose["index"] - focus) / 1.4)
        near = focus_weight > 0.5
        fill = blend(BG, PANEL if near else PANEL_FAR, alpha)
        border = blend(BG, BORDER, alpha)
        quad = card_quad(pose, origin, card_w, card_h, 0.94 + 0.06 * focus_weight)
        d.polygon(quad, fill=fill)
        d.line(quad + [quad[0]], fill=border, width=max(1, int(1.2 * SS)))

        # Tinted header band, then a title rule and two metric rules.
        tl, tr, br, bl = quad
        band = [tl, tr, between(tr, br, 0.26), between(tl, bl, 0.26)]
        d.polygon(band, fill=blend(fill, GOLD if pose["index"] % 2 == 0 else TEAL, 0.20 * alpha))

        x0 = min(p[0] for p in quad)
        x1 = max(p[0] for p in quad)
        y0 = min(p[1] for p in quad)
        y1 = max(p[1] for p in quad)
        span = max(1.0, x1 - x0)
        height = max(1.0, y1 - y0)
        pad = span * 0.11
        d.line([x0 + pad, y0 + height * 0.40, x0 + span * 0.66, y0 + height * 0.40],
               fill=blend(fill, INK, 0.78 * alpha), width=max(1, int(2 * SS)))
        d.line([x0 + pad, y0 + height * 0.50, x0 + span * 0.46, y0 + height * 0.50],
               fill=blend(fill, SECOND, 0.55 * alpha), width=max(1, SS))
        for row in range(3):
            yy = y0 + height * (0.68 + row * 0.09)
            d.line([x0 + pad, yy, x1 - pad, yy], fill=blend(fill, MUTED, 0.34 * alpha), width=SS)
        d.line([x0 + pad, y1 - height * 0.07, x0 + pad + span * 0.30, y1 - height * 0.07],
               fill=blend(fill, GOLD, 0.55 * alpha), width=max(1, int(2 * SS)))

    rail_y = canvas[1] - 22 * SS
    total = count * 14 * SS
    start = canvas[0] / 2 - total / 2
    for i in range(count):
        selected = i == focus
        wdt = 14 * SS if selected else 5 * SS
        col = GOLD if selected else MUTED
        d.rounded_rectangle([start, rail_y, start + wdt, rail_y + 3 * SS], radius=2 * SS,
                            fill=blend(BG, col, 1.0 if selected else 0.42))
        start += wdt + 5 * SS

    img.resize((w, h), Image.LANCZOS).save(path)
    return path


def draw_deck_filmstrip(path, frames=5, size=(300, 250)):
    """One card step, sampled. A deck is only ever asked to move by one position at a time, so the
    filmstrip shows the range it actually uses - 0 to 30 degrees - not a full revolution."""
    w, h = int(size[0]), int(size[1])
    strip = Image.new("RGB", (w * frames, h + 26), BG)
    for i in range(frames):
        yaw = SPREAD * i / (frames - 1)
        frame = Image.open(draw_deck("/tmp/_deck.png", size=size, yaw=yaw, focus=2))
        strip.paste(frame, (i * w, 0))
    strip.save(path)
    return path


def orb_project(x, y, z, camera=ORB_CAMERA):
    """Perspective normalised so the wireframe's widest point is exactly `radius`."""
    px, py, pz, scale = project(x, y, z, camera)
    return px * ORB_NORM, py * ORB_NORM, pz, scale


def orb_points(radius, yaw_deg, camera=ORB_CAMERA):
    yaw = math.radians(yaw_deg)
    meridians, latitudes = 8, 5
    segments = []
    for index in range(meridians):
        lon = yaw + index * (2 * math.pi / meridians)
        prev = None
        for step in range(25):
            phi = -math.pi / 2 + step * (math.pi / 24)
            x, y, z = math.cos(phi) * math.sin(lon), math.sin(phi), math.cos(phi) * math.cos(lon)
            px, py, pz, scale = orb_project(x, y * TILT_COS - z * TILT_SIN, y * TILT_SIN + z * TILT_COS, camera)
            point = (px * radius, py * radius)
            if prev:
                segments.append((prev[0], point, (prev[1] + pz) / 2, "meridian"))
            prev = (point, pz)
    for band in range(latitudes):
        phi = -math.pi / 2 + (band + 1) * (math.pi / (latitudes + 1))
        rr, yy = math.cos(phi), math.sin(phi)
        prev = None
        for step in range(37):
            theta = step * (2 * math.pi / 36)
            px, py, pz, scale = orb_project(
                math.cos(theta) * rr,
                yy * TILT_COS - math.sin(theta) * rr * TILT_SIN,
                yy * TILT_SIN + math.sin(theta) * rr * TILT_COS,
                camera)
            point = (px * radius, py * radius)
            if prev:
                segments.append((prev[0], point, (prev[1] + pz) / 2, "latitude"))
            prev = (point, pz)
    return segments


def draw_orb(path, size=(420, 420), value=0.68, yaw=22.0):
    w, h = int(size[0]), int(size[1])
    canvas = (w * SS, h * SS)
    img = Image.new("RGB", canvas, BG)
    d = ImageDraw.Draw(img)
    cx, cy = canvas[0] / 2, canvas[1] / 2
    radius = canvas[0] * 0.40

    for ring in range(3):
        rr = radius * (1.55 - ring * 0.18)
        halo = Image.new("RGB", (int(rr * 2), int(rr * 2)), BG)
        hd = ImageDraw.Draw(halo)
        hd.ellipse([0, 0, int(rr * 2) - 1, int(rr * 2) - 1], fill=blend(BG, GOLD, 0.035 + ring * 0.012))
        img.paste(halo, (int(cx - rr), int(cy - rr)), Image.new("L", halo.size, 46))

    # Limb: the silhouette the grid is normalised to.
    d.ellipse([cx - radius, cy - radius, cx + radius, cy + radius], outline=blend(BG, GOLD, 0.16), width=max(1, int(1.4 * SS)))
    d.ellipse([cx - radius * 1.16, cy - radius * 1.16, cx + radius * 1.16, cy + radius * 1.16],
              outline=blend(BG, MUTED, 0.06), width=SS)

    for start, end, depth, kind in orb_points(radius, yaw):
        if depth >= 0:
            alpha = (0.20 + 0.16 * depth) if kind == "meridian" else (0.16 + 0.14 * depth)
            colour = GOLD
        else:
            alpha = (0.10 + 0.08 * (depth + 1)) if kind == "meridian" else (0.08 + 0.06 * (depth + 1))
            colour = MUTED
        d.line([cx + start[0], cy + start[1], cx + end[0], cy + end[1]],
               fill=blend(BG, colour, alpha), width=max(1, int(1.2 * SS)))

    # Equator and value arc.
    yaw_rad = math.radians(yaw)
    for i in range(49):
        theta0 = 2 * math.pi * i / 48
        theta1 = 2 * math.pi * (i + 1) / 48
        p0 = orb_project(math.cos(theta0), -math.sin(theta0) * TILT_SIN, math.sin(theta0) * TILT_COS)
        p1 = orb_project(math.cos(theta1), -math.sin(theta1) * TILT_SIN, math.sin(theta1) * TILT_COS)
        d.line([cx + p0[0] * radius, cy + p0[1] * radius, cx + p1[0] * radius, cy + p1[1] * radius],
               fill=blend(BG, GOLD, 0.18), width=SS)

    sweep = 2 * math.pi * value
    steps = max(6, int(36 * value))
    prev = None
    for step in range(steps + 1):
        theta = -math.pi / 2 + sweep * step / steps
        x, z = math.cos(theta), math.sin(theta)
        sx = x * math.cos(yaw_rad) + z * math.sin(yaw_rad)
        sz = -x * math.sin(yaw_rad) + z * math.cos(yaw_rad)
        px, py, pz, scale = orb_project(
            sx * 1.04, -sz * TILT_SIN * 1.04, sz * TILT_COS * 1.04)
        point = (cx + px * radius, cy + py * radius)
        if prev:
            alpha = 0.95 if pz >= 0 else 0.34
            d.line([prev[0], prev[1], point[0], point[1]],
                   fill=blend(BG, GOLD, alpha), width=int((3 if pz >= 0 else 2) * SS))
        prev = point

    label = f"{int(round(value * 100))}"
    f = font(30, True)
    tw = d.textlength(label, font=f)
    d.text((cx - tw / 2, cy - 26 * SS), label, font=f, fill=INK)
    sub = font(10)
    cap = "COMPOSITE READINESS"
    cw = d.textlength(cap, font=sub)
    d.text((cx - cw / 2, cy + 14 * SS), cap, font=sub, fill=GOLD)

    img.resize((w, h), Image.LANCZOS).save(path)
    return path


def main():
    os.makedirs(OUT, exist_ok=True)
    print("wrote", draw_deck(os.path.join(OUT, "spatial-deck.png")))
    print("wrote", draw_deck(os.path.join(OUT, "spatial-deck-turned.png"), yaw=SPREAD, focus=1))
    print("wrote", draw_deck_filmstrip(os.path.join(OUT, "spatial-deck-filmstrip.png")))
    for yaw, name in ((22.0, "holo-orb.png"), (86.0, "holo-orb-turned.png")):
        print("wrote", draw_orb(os.path.join(OUT, name), yaw=yaw))


if __name__ == "__main__":
    main()
