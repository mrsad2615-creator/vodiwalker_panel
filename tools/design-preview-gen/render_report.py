"""Render the progress report page for design review.

Persian cannot be rasterised with Pillow in this sandbox (no shaping engine), so this preview uses
the English twin. The *layout* is what is being reviewed: hierarchy, the coverage meter, the strength
glyphs, row rhythm and the boxed boundary. Type sizes are the tokens from NexusTypeScale scaled to a
360 dp phone at 3x.
"""
import os

from PIL import Image, ImageDraw, ImageFont

OUT = os.path.join("design-previews", "v13.2")
SS = 3  # 360 dp wide phone at 3x
W, H = 360 * SS, 560 * SS
BG = (14, 17, 20)
PANEL = (22, 26, 30)
INK = (236, 240, 244)
SECOND = (168, 178, 188)
MUTED = (126, 136, 146)
GOLD = (214, 178, 106)
MINT = (108, 226, 168)
AMBER = (230, 176, 92)
CRIMSON = (226, 104, 104)

FONTS = "/usr/share/fonts/truetype/dejavu"


def font(size, bold=False):
    name = "DejaVuSans-Bold.ttf" if bold else "DejaVuSans.ttf"
    return ImageFont.truetype(os.path.join(FONTS, name), int(size * SS))


def blend(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))


ROWS = [
    ("●", "Path", "14", "of 36", "Attentional gate · 36-stage path", INK),
    ("◑", "Mean accuracy", "78", "%", "12 sessions on file", MINT),
    ("●", "Trend slope", "+1.40", "pp / session", "Inside the error band (±1.60): not a change yet", SECOND),
    ("◑", "Effort", "✓", "sufficient", "Long strings: 4% • fast guesses: 2%", MINT),
    ("◑", "Adherence", "3.0", "sessions / week", "1 day since the last session", INK),
]


def main():
    os.makedirs(OUT, exist_ok=True)
    img = Image.new("RGB", (W, H), BG)
    d = ImageDraw.Draw(img)
    pad = 16 * SS

    # Panel
    d.rounded_rectangle([pad, pad, W - pad, H - pad], radius=22 * SS, fill=PANEL)

    x = pad + 18 * SS
    y = pad + 18 * SS
    right = W - pad - 18 * SS

    d.text((x, y), "PROGRESS REPORT", font=font(11, True), fill=GOLD)
    y += 18 * SS
    d.text((x, y), "Stage cleared", font=font(26, True), fill=INK)
    y += 40 * SS

    # Coverage meter
    d.text((x, y), "Evidence coverage: 12 of 6 sessions", font=font(11), fill=SECOND)
    label = "trend allowed"
    tw = d.textlength(label, font=font(11))
    d.text((right - tw, y), label, font=font(11), fill=MINT)
    y += 18 * SS
    bar_w = right - x
    d.rounded_rectangle([x, y, x + bar_w, y + 5 * SS], radius=3 * SS, fill=(38, 44, 50))
    d.rounded_rectangle([x, y, x + bar_w, y + 5 * SS], radius=3 * SS, fill=GOLD)
    y += 14 * SS
    for line in ("12 sessions on file; the trend is reported only",
                 "with its error band."):
        d.text((x, y), line, font=font(11), fill=SECOND)
        y += 16 * SS
    y += 4 * SS
    d.text((x, y), "○ reading   ◔ one session   ◑ spread   ● trend", font=font(10), fill=MUTED)
    y += 26 * SS

    # Rows
    table_top = y
    row_h = 52 * SS
    d.rounded_rectangle([x - 6 * SS, table_top, right + 6 * SS, table_top + row_h * len(ROWS)],
                        radius=18 * SS, fill=(26, 30, 35))
    for i, (glyph, label, value, unit, detail, tone) in enumerate(ROWS):
        ry = table_top + i * row_h + 12 * SS
        d.text((x + 4 * SS, ry + 2 * SS), glyph, font=font(12), fill=GOLD)
        d.text((x + 24 * SS, ry), label, font=font(14), fill=INK)
        if detail:
            d.text((x + 24 * SS, ry + 19 * SS), detail, font=font(11), fill=MUTED)
        vw = d.textlength(value, font=font(13, True))
        uw = d.textlength(" " + unit, font=font(11)) if unit else 0
        d.text((right - vw - uw, ry + 2 * SS), value, font=font(13, True), fill=tone)
        if unit:
            d.text((right - uw + 2 * SS, ry + 4 * SS), unit, font=font(11), fill=MUTED)
        if i < len(ROWS) - 1:
            ly = table_top + (i + 1) * row_h
            d.line([x + 4 * SS, ly, right, ly], fill=blend(PANEL, (90, 98, 106), 0.35), width=1)

    y = table_top + row_h * len(ROWS) + 18 * SS

    # Watched labs
    chips = ["VISION: percentile 62", "TYPE: percentile 48"]
    cx = x
    for chip in chips:
        cw = d.textlength(chip, font=font(10)) + 16 * SS
        d.rounded_rectangle([cx, y, cx + cw, y + 20 * SS], radius=8 * SS, fill=(34, 39, 45))
        d.text((cx + 8 * SS, y + 5 * SS), chip, font=font(10), fill=SECOND)
        cx += cw + 6 * SS
    y += 34 * SS

    # Boundary
    box_h = 46 * SS
    d.rounded_rectangle([x - 2 * SS, y, right + 2 * SS, y + box_h], radius=12 * SS, fill=(30, 34, 39))
    d.text((x + 8 * SS, y + 10 * SS), "§", font=font(11), fill=MUTED)
    d.text((x + 24 * SS, y + 10 * SS),
           "This tool measures the trained skills; it says nothing\nabout intelligence, aptitude or a clinical diagnosis.",
           font=font(10), fill=MUTED, spacing=6)
    y += box_h

    img.save(os.path.join(OUT, "progress-report.png"))
    print("wrote", os.path.join(OUT, "progress-report.png"), "bottom", y / SS, "of", H / SS)


if __name__ == "__main__":
    main()
