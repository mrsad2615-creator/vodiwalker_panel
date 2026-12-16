#!/usr/bin/env python3
"""Generate the REAL Shigure Ui character assets from the kami-dance source frames.

WHY THIS EXISTS
    The duet partner on the music stage is Shigure Ui — the dancing girl from the
    music video "Shukusei!! Loli Kami Requiem☆". The preview (`dynova-preview.html`)
    was authored against 8 atlas sheets that were never in this repository, so the
    app shipped an ORIGINAL 20x32 pixel sprite (`DuetGuestSprite.kt`) drawn at the
    preview's duet geometry. The user supplied the real source: the kami-dance repo
    (https://github.com/loilon504/kami-dance), whose `assets/png/f0000..f0417.png`
    are the music video's 418 drawings (12 a second, 168 x 192 RGBA, feet near the
    bottom). This script turns those into:

      - preview atlas sheets   assets/shigure/shigure_sheet_0..N.webp
        (the preview's loader reads `./assets/shigure/shigure_sheet_${t}.webp`)
      - Android frame files    DYNOVA/dynova/presentation/src/main/assets/shigure/frames/f0000.webp ..
        (one trimmed, lossless WebP per frame — the app decodes one at a time into
        an LRU, so the whole character never sits in RAM at once)
      - the frame table        (sheet, sx, sy, sw, sh, bx, by, pad) written into
        `DuetAtlas.kt` and `dynova-preview.html`, so the app and the preview agree.

GEOMETRY (keeps the preview's `go()` / `bo()` placement math intact)
    Each source frame is trimmed to its own alpha bounding box. The preview places a
    guest with `left = anchorX + (bx - 466) * scale`, `width = sw * scale` and draws
    the crop so its bottom lands at `floorY + (by - 677) * scale + sh * scale`. To
    make the real frames stand on the shared floor with their jump height preserved:

        bx = 466 - sw / 2      -> footX == anchorX (centred on the reserved lane)
        by = 485 + y0          -> bottom = floorY - (192 - y1) * scale, so the
                                   character's lowest pixel keeps its source height
                                   (airPx = max(0, 192 - y1) * scale, as before)

    The preview's old atlas was drawn at 1/0.54 of its crop pixels; the real frames
    are used at their natural resolution, so the script also rewrites the `0.54`
    crop factor in the preview's `go()` / `bo()` to `1`.

The frame timeline: 418 frames at 12 fps -> clip = 34833 ms, 871 slots of 40 ms
(the preview's own slot cadence). `IDLE_FRAME` is the lowest-motion frame (162),
which is a held standing pose (zero pixel difference to its neighbours).

usage: python3 tools/rig/gen_shigure_sheets.py <kami-dance assets/png dir>
"""
from __future__ import annotations

import os
import re
import sys
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(os.path.dirname(HERE))
ATLAS_KT = os.path.join(
    REPO, 'DYNOVA/dynova/domain/src/main/kotlin/com/dynova/domain/engine/DuetAtlas.kt'
)
PREVIEW_HTML = os.path.join(REPO, 'dynova-preview.html')
PREVIEW_OUT = os.path.join(REPO, 'assets/shigure')
APP_OUT = os.path.join(
    REPO, 'DYNOVA/dynova/presentation/src/main/assets/shigure/frames'
)

FPS = 12.0
SLOT_MS = 40
SHEET_W = 1024
CELL_PAD = 2
IDLE_FRAME = 162


def trim(frame: Image.Image):
    """Trim to the alpha bounding box; return (crop, x0, y0)."""
    bbox = frame.split()[-1].getbbox()
    if bbox is None:
        raise SystemExit('frame has no alpha')
    return frame.crop(bbox), bbox[0], bbox[1]


def main():
    if len(sys.argv) < 2:
        raise SystemExit(__doc__)
    src_dir = sys.argv[1]
    files = sorted(f for f in os.listdir(src_dir) if re.fullmatch(r'f\d{4}\.png', f))
    n = len(files)
    if n != 418:
        raise SystemExit(f'expected 418 source frames, found {n}')

    # ---- trim every frame, remember geometry -------------------------------
    crops = []
    for f in files:
        crop, x0, y0 = trim(Image.open(os.path.join(src_dir, f)).convert('RGBA'))
        crops.append((crop, x0, y0))

    max_w = max(c.width for c, _, _ in crops)
    max_h = max(c.height for c, _, _ in crops)
    cell_w = max_w + CELL_PAD
    cell_h = max_h + CELL_PAD
    per_row = max(1, SHEET_W // cell_w)
    sheet_w = per_row * cell_w
    rows_total = (n + per_row - 1) // per_row
    rows_per_sheet = 12
    sheet_count = (rows_total + rows_per_sheet - 1) // rows_per_sheet
    sheet_h = rows_per_sheet * cell_h

    # ---- pack into preview atlas sheets ------------------------------------
    os.makedirs(PREVIEW_OUT, exist_ok=True)
    sheets = [Image.new('RGBA', (sheet_w, sheet_h), (0, 0, 0, 0)) for _ in range(sheet_count)]
    rows = []  # [sheet, sx, sy, sw, sh, bx, by, pad]
    for i, (crop, x0, y0) in enumerate(crops):
        r, c = divmod(i, per_row)
        s = r // rows_per_sheet
        sx = c * cell_w + (cell_w - crop.width) // 2
        sy = (r % rows_per_sheet) * cell_h + (cell_h - crop.height)
        sheets[s].alpha_composite(crop, (sx, sy))
        sw, sh = crop.width, crop.height
        bx = 466 - sw / 2.0
        by = 485 + y0
        rows.append([s, sx, sy, sw, sh, int(round(bx)), int(by), 0])

    sheet_paths = []
    for idx, sheet in enumerate(sheets):
        path = os.path.join(PREVIEW_OUT, f'shigure_sheet_{idx}.webp')
        sheet.save(path, 'WEBP', lossless=True, quality=100, method=4)
        sheet_paths.append((path, sheet.width, sheet.height, os.path.getsize(path)))

    # ---- Android: one trimmed WebP per frame --------------------------------
    os.makedirs(APP_OUT, exist_ok=True)
    frame_sizes = []
    for i, (crop, _, _) in enumerate(crops):
        path = os.path.join(APP_OUT, f'f{i:04d}.webp')
        crop.save(path, 'WEBP', lossless=True, quality=100, method=4)
        frame_sizes.append(os.path.getsize(path))

    # ---- frame timeline: 418 frames at 12 fps, 40 ms slots ------------------
    clip_ms = int(round(n * 1000.0 / FPS))
    slot_count = (clip_ms + SLOT_MS - 1) // SLOT_MS
    frame_ms = 1000.0 / FPS
    order = []
    for i in range(slot_count):
        t = i * SLOT_MS
        order.append(min(n - 1, int(t // frame_ms) % n))
    # clip_ms must be a whole number of slots for the wrap to land on slot 0
    clip_ms = slot_count * SLOT_MS

    # ---- patch DuetAtlas.kt -------------------------------------------------
    kt = open(ATLAS_KT, encoding='utf-8').read()
    frames_kt = ',\n'.join(
        '        intArrayOf(%d, %d, %d, %d, %d, %d, %d, %d)' % tuple(r) for r in rows
    )
    order_kt = ', '.join(str(v) for v in order)
    heights_kt = ', '.join(str(sh) for _, _, sh, _ in sheet_paths)

    def sub_once(text, old, new, label):
        assert text.count(old) == 1, f'{label}: expected 1 occurrence, got {text.count(old)}'
        return text.replace(old, new)

    kt = sub_once(kt, 'const val IDLE_FRAME = 155', f'const val IDLE_FRAME = {IDLE_FRAME}', 'idle')
    kt = sub_once(kt, 'const val CLIP_MS = 24360', f'const val CLIP_MS = {clip_ms}', 'clip')
    kt = sub_once(kt, 'const val SHEET_COUNT = 8', f'const val SHEET_COUNT = {sheet_count}', 'sheet count')
    kt = sub_once(kt, 'const val SHEET_WIDTH = 1024', f'const val SHEET_WIDTH = {sheet_w}', 'sheet w')
    kt = sub_once(
        kt,
        'val SHEET_HEIGHTS: IntArray = intArrayOf(1920, 2016, 1920, 2048, 2032, 2048, 2016, 592)',
        f'val SHEET_HEIGHTS: IntArray = intArrayOf({heights_kt})',
        'sheet heights',
    )
    kt = sub_once(kt, 'const val FRAME_COUNT = 301', f'const val FRAME_COUNT = {n}', 'frame count')
    # replace the two big arrays (FRAMES then FRAME_ORDER)
    m = re.search(r'val FRAMES: Array<IntArray> = arrayOf\(\n(.*?)\n    \)\n', kt, re.S)
    assert m, 'FRAMES array not found'
    kt = kt[:m.start()] + 'val FRAMES: Array<IntArray> = arrayOf(\n' + frames_kt + '\n    )\n' + kt[m.end():]
    m = re.search(r'val FRAME_ORDER: IntArray = intArrayOf\(\n(.*?)\n    \)\n', kt, re.S)
    assert m, 'FRAME_ORDER array not found'
    kt = kt[:m.start()] + 'val FRAME_ORDER: IntArray = intArrayOf(\n        ' + order_kt + '\n    )\n' + kt[m.end():]
    open(ATLAS_KT, 'w', encoding='utf-8').write(kt)

    # ---- patch dynova-preview.html ------------------------------------------
    html = open(PREVIEW_HTML, encoding='utf-8', errors='replace').read()

    lo_js = ', '.join(
        '{w:%d,h:%d,bytes:%d}' % (w, h, b) for _, w, h, b in sheet_paths
    )
    at_js = ', '.join('[%d,%d,%d,%d,%d,%d,%d,%d]' % tuple(r) for r in rows)
    co_js = ', '.join(str(v) for v in order)
    iu_js = ', '.join(str(i * SLOT_MS) for i in range(slot_count))

    def sub_html(text, old, new, label, count=1):
        c = text.count(old)
        assert c == count, f'{label}: expected {count} occurrence(s), got {c}'
        return text.replace(old, new)

    # sheets metadata
    html = sub_html(
        html,
        re.search(r'lo=Object\.freeze\(\[.*?\]\)', html, re.S).group(0),
        f'lo=Object.freeze([{lo_js}])',
        'lo',
    )
    # atlas
    m = re.search(r'at=Object\.freeze\(\[.*?\]\]\.map\(Object\.freeze\)\)', html, re.S)
    assert m, 'at array not found'
    html = html.replace(m.group(0), f'at=Object.freeze([{at_js}].map(Object.freeze))')
    # frame order
    m = re.search(r'co=Object\.freeze\(\[.*?\]\)', html, re.S)
    assert m, 'co array not found'
    html = html.replace(m.group(0), f'co=Object.freeze([{co_js}])')
    # slot times (unused by the frame lookup, kept consistent)
    m = re.search(r'iu=Object\.freeze\(\[.*?\]\)', html, re.S)
    assert m, 'iu array not found'
    html = html.replace(m.group(0), f'iu=Object.freeze([{iu_js}])')
    # clip constant in the frame lookup and the guest clock
    html = sub_html(html, '%24360+24360)%24360', f'%{clip_ms}+{clip_ms})%{clip_ms}', 's0 clip', 1)
    html = sub_html(html, '(this.clipMs+A)%24360', f'(this.clipMs+A)%{clip_ms}', 'clock clip', 1)
    # crop factor 0.54 -> 1 in go() and bo()
    html = sub_html(html, 'c=a/.54,l=o/.54', 'c=a,l=o', 'go factor', 1)
    html = sub_html(html, 'w=a/.54,k=A*w,T=x*w', 'w=a,k=A*w,T=x*w', 'bo factor', 1)
    # idle frame 155 -> 162 (only the idle references, never the frame-order data)
    html = sub_html(html, 'if(!Number.isFinite(t))return 155;', 'if(!Number.isFinite(t))return 162;', 's0 idle', 1)
    html = sub_html(html, 'return co[i]??155}', 'return co[i]??162}', 's0 fallback', 1)
    html = sub_html(html, 'frameIndex:155,clipMs:0', 'frameIndex:162,clipMs:0', 'state idle', 4)
    html = sub_html(html, 'at[155]', 'at[162]', 'at idle', 4)
    html = sub_html(html, 'function l0(t=155,{ensure:e=!0}={})', 'function l0(t=162,{ensure:e=!0}={})', 'l0 idle', 1)
    html = sub_html(html, 'let i=at[t]?t:155,n=at[i]', 'let i=at[t]?t:162,n=at[i]', 'l0 fallback', 1)
    html = sub_html(html, 'i===155?mn(n[0]', 'i===162?mn(n[0]', 'l0 prefetch', 1)
    html = sub_html(html, 'function go(t=155,e=0,i=.21)', 'function go(t=162,e=0,i=.21)', 'go idle', 1)
    html = sub_html(html, 'function bo(t,{frameIndex:e=155,anchorX:i=0,floorY:n=0,css', 'function bo(t,{frameIndex:e=162,anchorX:i=0,floorY:n=0,css', 'bo idle', 1)
    open(PREVIEW_HTML, 'w', encoding='utf-8').write(html)

    # ---- summary -----------------------------------------------------------
    total_sheets = sum(b for _, _, _, b in sheet_paths)
    total_frames = sum(frame_sizes)
    print(f'frames           {n} (idle {IDLE_FRAME})')
    print(f'clip             {clip_ms} ms, {slot_count} slots, frame {frame_ms:.3f} ms')
    print(f'sheets           {sheet_count} x {sheet_w}x{sheet_h}  ({total_sheets/1024:.0f} KB webp)')
    for path, w, h, b in sheet_paths:
        print(f'  {os.path.relpath(path, REPO)}  {w}x{h}  {b} B')
    print(f'android frames   {len(frame_sizes)} files  ({total_frames/1024/1024:.1f} MB webp)')
    print(f'patched          DuetAtlas.kt + dynova-preview.html')


if __name__ == '__main__':
    main()
