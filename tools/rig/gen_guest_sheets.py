#!/usr/bin/env python3
"""Generate the preview's guest dance sheets (`assets/shigure/shigure_sheet_0..7.webp`).

WHY THIS EXISTS
    `dynova-preview.html` plays the duet partner from 8 webp atlases at
    `./assets/shigure/shigure_sheet_<n>.webp` using the frame table `at` (ported to
    `DuetAtlas.FRAMES` in the app). Those files are not in this repository, so the preview's
    stage draws the guest slot empty. The app already ships its own ORIGINAL 20x32 pixel
    guest sprite (`DuetGuestSprite.kt`), so this script paints that sprite into the exact
    atlas geometry the preview expects: same 1024 px sheet width, same sheet heights, same
    per-frame crop rectangles (`DuetAtlas.FRAMES`).

HONEST LIMIT
    This is our own sprite, not the licensed Shigure frames the preview was authored for.
    It fills the layout so the stage is complete; the artwork is ours.

The frame table is read from `DuetAtlas.kt` so the atlas and the app can never disagree.
"""
from __future__ import annotations

import os
import re
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(os.path.dirname(HERE))
ATLAS_KT = os.path.join(
    REPO, 'DYNOVA/dynova/domain/src/main/kotlin/com/dynova/domain/engine/DuetAtlas.kt'
)
SPRITE_KT = os.path.join(
    REPO,
    'DYNOVA/dynova/presentation/src/main/kotlin/com/dynova/presentation/DuetGuestSprite.kt',
)
OUT = os.path.join(REPO, 'assets/shigure')

SHEET_W = 1024
SHEET_HEIGHTS = [1920, 2016, 1920, 2048, 2032, 2048, 2016, 592]


def read_frames() -> list[list[int]]:
    s = open(ATLAS_KT, encoding='utf-8').read()
    m = re.search(r'val FRAMES: Array<IntArray> = arrayOf\((.*?)\n    \)', s, re.S)
    frames = []
    for mm in re.finditer(r'intArrayOf\(([^)]*)\)', m.group(1)):
        frames.append([int(v.strip()) for v in mm.group(1).split(',')])
    assert len(frames) == 301, len(frames)
    return frames


def read_pose(pose: int) -> Image.Image:
    """Rasterise `DuetGuestSprite.POSES[pose]` from the Kotlin source (single source of truth)."""
    s = open(SPRITE_KT, encoding='utf-8').read()
    palette_m = re.search(
        r'PALETTE: IntArray = intArrayOf\((.*?)\)\s*\n\s*private const val CHARS', s, re.S
    )
    palette = []
    for token in re.findall(r'0x[0-9A-Fa-f]+', palette_m.group(1)):
        v = int(token, 16)
        palette.append(((v >> 16) & 0xFF, (v >> 8) & 0xFF, v & 0xFF, (v >> 24) & 0xFF))
    chars = re.search(r'CHARS = "([^"]+)"', s).group(1)
    poses_m = re.search(r'val POSES: Array<Array<String>> = arrayOf\((.*?)\n    \)\n', s, re.S)
    blocks = re.findall(r'arrayOf\((.*?)\)', poses_m.group(1), re.S)
    rows = re.findall(r'"([^"]*)"', blocks[pose])
    assert len(rows) == 32 and all(len(r) == 20 for r in rows)
    im = Image.new('RGBA', (20, 32), (0, 0, 0, 0))
    px = im.load()
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            idx = chars.find(ch)
            if idx > 0:
                px[x, y] = palette[idx]
    return im


def main():
    os.makedirs(OUT, exist_ok=True)
    frames = read_frames()
    poses = [read_pose(i) for i in range(3)]

    sheets = [
        Image.new('RGBA', (SHEET_W, h), (0, 0, 0, 0)) for h in SHEET_HEIGHTS
    ]
    drawn = 0
    for i, (sheet, sx, sy, sw, sh, bx, by, pad) in enumerate(frames):
        assert 0 <= sheet < len(sheets)
        sheet_im = sheets[sheet]
        assert sx + sw <= SHEET_W and sy + sh <= sheet_im.height, (i, frames[i])
        src = poses[i % len(poses)]
        # Fit the 20x32 sprite inside the crop rectangle, preserving its aspect, bottom-aligned
        # and horizontally centred: the crop's bottom is the dancer's floor in the preview.
        scale = min(sw / src.width, sh / src.height)
        tw, th = max(1, int(src.width * scale)), max(1, int(src.height * scale))
        scaled = src.resize((tw, th), Image.NEAREST)
        ox = sx + (sw - tw) // 2
        oy = sy + (sh - th)
        sheet_im.alpha_composite(scaled, (ox, oy))
        drawn += 1

    for idx, sheet_im in enumerate(sheets):
        path = os.path.join(OUT, f'shigure_sheet_{idx}.webp')
        sheet_im.save(path, 'WEBP', lossless=True, quality=100, method=4)
        print(f'{path}  {sheet_im.width}x{sheet_im.height}  {os.path.getsize(path)} B')
    print(f'painted {drawn} frames from 3 guest poses')


if __name__ == '__main__':
    main()
