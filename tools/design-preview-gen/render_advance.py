"""Render the three states of the finish screen's advance bar.

    python3 tools/design-preview-gen/render_advance.py

English labels only: Pillow cannot shape Persian on this box, and a preview with broken Persian would
be worse evidence than no preview. The bilingual strings live in `StageAdvanceBar.kt`.
"""
import os

from PIL import Image, ImageDraw, ImageFont

OUT = os.path.join("design-previews", "v15.0")
SS = 2
FONTS = "/usr/share/fonts/truetype/dejavu"

BG = (11, 13, 16)
PANEL = (23, 27, 31)
RECESS = (17, 20, 24)
BORDER = (58, 64, 70)
INK = (234, 238, 242)
SECOND = (166, 176, 186)
MUTED = (120, 130, 140)
GOLD = (214, 178, 106)
MINT = (108, 226, 168)
CRIMSON = (214, 110, 120)
TEAL = (95, 203, 216)
TOTAL_STAGES = 36
STEPS_PER_PHASE = 6

PHASES = ["Foundation", "Consolidation", "Acceleration", "Integration", "Mastery", "Verification"]


def font(size, bold=False):
    name = "DejaVuSans-Bold.ttf" if bold else "DejaVuSans.ttf"
    return ImageFont.truetype(os.path.join(FONTS, name), int(size * SS))


def stage_name(stage):
    phase = PHASES[(stage - 1) // STEPS_PER_PHASE]
    step = (stage - 1) % STEPS_PER_PHASE + 1
    return f"{phase} gate" if step == STEPS_PER_PHASE else f"{phase} {step}"


def pass_bar(stage):
    return 70 + round(23 * (stage - 1) / (TOTAL_STAGES - 1)) + (1 if (stage - 1) % 6 == 5 else 0)


def draw_state(d, box, kind):
    """One finish-screen state: cleared, missed, or maintenance. All coordinates are logical dp."""
    left, top, right, bottom = box

    def px(v):
        return v * SS

    if kind == "cleared":
        cleared, stage, passed, acc = 7, 7, True, 78
        headline, accent, headline_colour = "Stage cleared", MINT, MINT
        state_label, next_stage = "Open stage", 8
    elif kind == "missed":
        cleared, stage, passed, acc = 6, 7, False, 64
        headline, accent = "Bar not reached", CRIMSON
        headline_colour, state_label, next_stage = CRIMSON, "The next stage stays closed", 7
    else:
        cleared, stage, passed, acc = 36, 36, True, 95
        headline, accent = "Path complete", GOLD
        headline_colour, state_label, next_stage = GOLD, "Path complete", 36

    d.rounded_rectangle([px(left), px(top), px(right), px(bottom)], radius=px(18),
                        fill=RECESS, outline=BORDER, width=SS)

    # ── outcome card (what happened) ────────────────────────────────────────────────
    d.text((px(left + 18), px(top + 14)), headline, font=font(13, True), fill=headline_colour)
    d.text((px(left + 18), px(top + 38)),
           f"{acc}% accuracy · stage {stage} bar: {pass_bar(stage)}%",
           font=font(10), fill=SECOND)
    d.text((px(left + 18), px(top + 58)),
           "Measured accuracy · a composite is never printed here", font=font(8.5), fill=MUTED)

    # ── the stage ahead ─────────────────────────────────────────────────────────────
    panel_top = top + 82
    panel_bottom = top + 200
    d.rounded_rectangle([px(left + 18), px(panel_top), px(right - 18), px(panel_bottom)],
                        radius=px(14), fill=PANEL, outline=BORDER, width=SS)

    d.text((px(left + 32), px(panel_top + 12)), state_label, font=font(9), fill=SECOND)
    frac = f"{next_stage} / {TOTAL_STAGES}"
    d.text((px(right - 32) - d.textlength(frac, font=font(9)), px(panel_top + 12)),
           frac, font=font(9), fill=MUTED)

    d.text((px(left + 32), px(panel_top + 30)), stage_name(next_stage), font=font(14, True),
           fill=INK if passed else SECOND)

    bar_y = panel_top + 58
    bar_x0, bar_x1 = left + 32, right - 32
    bar_w = bar_x1 - bar_x0
    d.rounded_rectangle([px(bar_x0), px(bar_y), px(bar_x1), px(bar_y + 5)],
                        radius=px(2.5), fill=(30, 34, 39))
    d.rounded_rectangle([px(bar_x0), px(bar_y), px(bar_x0 + bar_w * next_stage / TOTAL_STAGES), px(bar_y + 5)],
                        radius=px(2.5), fill=tuple(int(c * 0.32) for c in accent))
    d.rounded_rectangle([px(bar_x0), px(bar_y), px(bar_x0 + bar_w * cleared / TOTAL_STAGES), px(bar_y + 5)],
                        radius=px(2.5), fill=accent if passed else MUTED)
    for tick in range(1, 6):
        tx = px(bar_x0 + bar_w * tick * STEPS_PER_PHASE / TOTAL_STAGES)
        d.line([tx, px(bar_y - 3), tx, px(bar_y + 8)], fill=BORDER, width=SS)

    d.text((px(left + 32), px(bar_y + 12)),
           f"This stage asks for {pass_bar(next_stage)}% accuracy.", font=font(9), fill=SECOND)
    if not passed:
        d.text((px(left + 32), px(bar_y + 28)),
               f"{pass_bar(stage) - acc}% short — the same stage opens again.",
               font=font(9), fill=CRIMSON)
        d.text((px(left + 32), px(bar_y + 44)),
               "locked", font=font(8, True), fill=MUTED)
    else:
        # Why the next stage is harder, in one sentence — the same string StageLadder.delta returns.
        delta = (
            "All 36 stages cleared; everything from here is maintenance."
            if kind == "maintenance"
            else "Engine load 2 → 3, bar 75%, axis 20%."
        )
        d.text((px(left + 32), px(bar_y + 28)), delta, font=font(9), fill=MUTED)

    # ── actions ─────────────────────────────────────────────────────────────────────
    by = top + 210
    primary_label = (
        f"Next stage · {stage_name(next_stage)}" if passed and kind != "maintenance"
        else ("Retry this stage" if not passed else "Run maintenance")
    )
    primary_w = (right - left) * 0.56
    if passed:
        d.rounded_rectangle([px(left + 18), px(by), px(left + 18 + primary_w), px(by + 34)],
                            radius=px(10), fill=GOLD)
        d.text((px(left + 32), px(by + 10)), primary_label, font=font(10, True), fill=(22, 19, 14))
        d.rounded_rectangle([px(left + 28 + primary_w), px(by), px(right - 18), px(by + 34)],
                            radius=px(10), outline=BORDER, width=SS)
        d.text((px(left + 42 + primary_w), px(by + 11)), "Repeat", font=font(10), fill=SECOND)
    else:
        # A disabled primary is a hole, not a dimmed gold button: the shape says "not now".
        d.rounded_rectangle([px(left + 18), px(by), px(left + 18 + primary_w), px(by + 34)],
                            radius=px(10), fill=PANEL, outline=MUTED, width=SS)
        d.text((px(left + 32), px(by + 11)), primary_label, font=font(10), fill=MUTED)

    done = "Done"
    d.text((px((left + right) / 2) - d.textlength(done, font=font(9)) / 2, px(top + 248)),
           done, font=font(9), fill=MUTED)


def main():
    os.makedirs(OUT, exist_ok=True)
    w, h = 760, 900
    img = Image.new("RGB", (w * SS, h * SS), BG)
    d = ImageDraw.Draw(img)
    d.text((24 * SS, 16 * SS), "After the exercise: the stage that is now open", font=font(14, True), fill=INK)
    d.text((24 * SS, 40 * SS),
           "One bar, three states — cleared, missed, complete. Locked says so in words, not only in colour.",
           font=font(9), fill=MUTED)
    draw_state(d, (24, 62, w - 24, 326), "cleared")
    draw_state(d, (24, 336, w - 24, 600), "missed")
    draw_state(d, (24, 610, w - 24, 874), "maintenance")
    img.resize((w, h), Image.LANCZOS).save(os.path.join(OUT, "stage-advance.png"))
    print("wrote", os.path.join(OUT, "stage-advance.png"))


if __name__ == "__main__":
    main()
