#!/usr/bin/env python3
"""What a screenshot of the player actually contains.

## Why this exists

The evidence in `hgallery/evidence/` is the only proof this repository has that the app looks
the way it claims. Reviewing it by eye has three problems: it is slow, it is unreliable at the
edges of a 320 dp screen, and a reviewer can only say "looks fine" -- which is how a transport
row clipped off the right edge survived a review and was caught by a test assertion instead.

This turns each claim into a number. Given a player screenshot it reports:

  * the fraction of the frame that is not black, and whether the picture is letterboxed;
  * the horizontal extent of the bottom chrome, i.e. does the control row reach the edges;
  * whether anything is drawn inside the navigation-bar column on the right -- the only
    verdict this tool issues, because it is the one defect a pixel test can settle: on a
    320 dp phone in landscape the system navigation bar is ~40 dp of the right edge and the
    app should draw nothing there;
  * the mean luma of the status-bar strip and the letterbox sizes, as numbers.

The last two are measurements, not findings. A 16:9 clip in a 9:16 window is letterboxed by
design, and a dark scrim over black video reads as black; no threshold separates a correct
one from a broken one from pixels alone. The first version of this file called both of those
defects on every screenshot it was shown.

## Usage

    python3 tools/inspect_shot.py hgallery/evidence/15-video-player-ended.png
    python3 tools/inspect_shot.py --self-test

`--self-test` synthesises a clipped row and a correct one and asserts the measurement
separates them, so the numbers are known to mean something before they are quoted.
"""

from __future__ import annotations

import sys
from dataclasses import dataclass
from pathlib import Path

try:
    from PIL import Image
except ImportError:  # pragma: no cover - the message is the point
    print(
        "Pillow is needed for the pixel measurements: python3 -m pip install --user pillow",
        file=sys.stderr,
    )
    raise SystemExit(2)

BLACK = 18  # a channel value at or below this reads as "no picture here"


@dataclass
class ShotReport:
    path: str
    width: int
    height: int
    picture_fraction: float
    fill_fraction: float
    bars_top: int
    bars_bottom: int
    content_right_edge: int
    right_column_fraction: float
    status_strip_luma: float
    verdicts: list[str]
    observations: list[str]


def _is_content(pixel: tuple[int, ...]) -> bool:
    r, g, b = pixel[0], pixel[1], pixel[2]
    return r > BLACK or g > BLACK or b > BLACK


def analyze(path: Path) -> ShotReport:
    img = Image.open(path).convert("RGB")
    w, h = img.size
    px = img.load()

    total = w * h
    content = 0
    for y in range(h):
        for x in range(w):
            if _is_content(px[x, y]):
                content += 1

    # The middle band is where the picture is, if the picture is letterboxed.
    mid_y = h // 2
    left = next((x for x in range(w) if _is_content(px[x, mid_y])), None)
    right = next((x for x in range(w - 1, -1, -1) if _is_content(px[x, mid_y])), None)
    fill = 0 if left is None or right is None else (right - left + 1) / w

    # Letterbox size: how much of the top and bottom of the frame is empty at the centre column.
    mid_x = w // 2
    bars_top = next((y for y in range(h) if _is_content(px[mid_x, y])), h)
    bars_bottom = next((y for y in range(h - 1, -1, -1) if _is_content(px[mid_x, y])), h)
    bars_bottom = h - 1 - bars_bottom

    # The rightmost column that holds chrome. On a 320 dp phone in landscape the navigation
    # bar is ~40 dp of the right edge, and nothing the app draws should be inside it.
    bottom_band = range(int(h * 0.85), h)
    content_right_edge = 0
    for x in range(w - 1, -1, -1):
        if any(_is_content(px[x, y]) for y in bottom_band):
            content_right_edge = x
            break
    right_column = max(1, int(w * 0.06))
    right_hits = sum(
        1 for y in bottom_band for x in range(w - right_column, w) if _is_content(px[x, y])
    )
    right_column_fraction = right_hits / (right_column * len(bottom_band))

    # The top strip, where the status bar sits: a scrim applied under the inset leaves it black.
    top_strip = range(0, max(1, int(h * 0.03)))
    luma_values = [
        (px[x, y][0] + px[x, y][1] + px[x, y][2]) / 3 for y in top_strip for x in range(w)
    ]
    status_strip_luma = sum(luma_values) / len(luma_values)

    verdicts: list[str] = []
    if content / total < 0.05:
        verdicts.append("almost entirely black: no picture was drawn")
    # A clip whose aspect ratio does not match the window is letterboxed by design in
    # fit-centre mode: a 16:9 clip in a 2:1 landscape window fills 89% of the width and that
    # is correct. Reported as a measurement, not a finding, because calling it a defect would
    # train the reader to ignore this section.
    observations: list[str] = []
    if fill < 0.98:
        observations.append(
            f"picture fills {fill:.1%} of the width; the rest is fit-centre letterboxing"
        )
    if bars_top > h * 0.2 or bars_bottom > h * 0.2:
        observations.append(
            f"letterbox {bars_top} px top, {bars_bottom} px bottom "
            f"(expected when the clip's aspect ratio differs from the window's)"
        )
    # Large bars are not a finding. A 16:9 clip in a 9:16 portrait window fills the width and
    # leaves a third of the height black at each end, which is what fit-centre is for. The
    # numbers stay in the report; the verdict would be wrong on every single portrait shot.
    if right_column_fraction > 0.12:
        verdicts.append(
            f"{right_column_fraction:.0%} of the bottom-right column is drawn on: chrome may "
            f"be under the navigation bar"
        )
    # The status strip is reported as a number, not judged. A dark scrim over black video
    # reads as black, and so does a correctly scrimmed status bar; no threshold separates the
    # two from pixels alone. It is here because it is the value to look at when the scrim is
    # suspected, not because this tool can settle the question.

    return ShotReport(
        path=str(path),
        width=w,
        height=h,
        picture_fraction=content / total,
        fill_fraction=fill,
        bars_top=bars_top,
        bars_bottom=bars_bottom,
        content_right_edge=content_right_edge,
        right_column_fraction=right_column_fraction,
        status_strip_luma=status_strip_luma,
        verdicts=verdicts,
        observations=observations,
    )


def render(report: ShotReport) -> str:
    lines = [
        f"{report.path}",
        f"  size                 {report.width} x {report.height}",
        f"  non-black pixels     {report.picture_fraction:.1%} of the frame",
        f"  picture width fill   {report.fill_fraction:.1%}",
        f"  letterbox            {report.bars_top} px top, {report.bars_bottom} px bottom",
        f"  bottom-right column  {report.right_column_fraction:.1%} drawn",
        f"  status strip luma    {report.status_strip_luma:.1f} (0 = black)",
    ]
    if report.observations:
        lines.append("  measured:")
        lines.extend(f"    - {o}" for o in report.observations)
    if report.verdicts:
        lines.append("  findings:")
        lines.extend(f"    - {v}" for v in report.verdicts)
    else:
        lines.append("  findings: none")
    return "\n".join(lines)


def self_test() -> int:
    """Two synthetic shots: a correct row, and a row clipped by 8% of the width."""
    tmp = Path("/tmp/inspect_shot_self")
    tmp.mkdir(exist_ok=True)
    failures = 0

    def make(name: str, row_ends_at: int) -> Path:
        img = Image.new("RGB", (320, 640), (0, 0, 0))
        px = img.load()
        # picture: a grey band through the middle, full width
        for y in range(180, 460):
            for x in range(320):
                px[x, y] = (60, 70, 80)
        # chrome: a control row near the bottom, starting at the left
        for y in range(560, 600):
            for x in range(10, row_ends_at):
                px[x, y] = (255, 255, 255)
        # a scrim across the top strip
        for y in range(0, 30):
            for x in range(320):
                px[x, y] = (8, 8, 8)
        p = tmp / name
        img.save(p)
        return p

    # The row has to reach into the right column for the comparison to mean anything: a row
    # that stops at 300 px on a 320 px image never touches the column, so both variants
    # measured 0% and the first version of this self-test passed while proving nothing.
    ok = make("ok.png", 320)
    clipped = make("clipped.png", 240)

    ok_report = analyze(ok)
    clipped_report = analyze(clipped)
    if not (
        ok_report.right_column_fraction > 0.3
        and clipped_report.right_column_fraction < 0.01
        and any("bottom-right" in v for v in ok_report.verdicts)
        and not any("bottom-right" in v for v in clipped_report.verdicts)
    ):
        print(
            f"  SELF-TEST FAILED: the two shots are indistinguishable "
            f"(full {ok_report.right_column_fraction:.0%}, clipped "
            f"{clipped_report.right_column_fraction:.0%}, verdicts {ok_report.verdicts} / "
            f"{clipped_report.verdicts})"
        )
        failures += 1
    else:
        print(
            f"  self-test ok: full row {ok_report.right_column_fraction:.0%} vs clipped "
            f"{clipped_report.right_column_fraction:.0%} of the right column drawn"
        )
    if ok_report.status_strip_luma < 2.0 or clipped_report.status_strip_luma < 2.0:
        print("  SELF-TEST FAILED: a painted scrim measured as black")
        failures += 1
    else:
        print(f"  self-test ok: a painted scrim reads {ok_report.status_strip_luma:.0f}, not 0")
    return 1 if failures else 0


def main(argv: list[str]) -> int:
    if "--self-test" in argv:
        return self_test()
    paths = [Path(a) for a in argv if not a.startswith("-")]
    if not paths:
        print(__doc__)
        return 0
    missing = [p for p in paths if not p.exists()]
    for p in missing:
        print(f"{p}: not found")
    reports = [analyze(p) for p in paths if p.exists()]
    print("\n\n".join(render(r) for r in reports))
    return 1 if missing else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
